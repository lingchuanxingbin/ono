package moe.ono.hooks.item.tangren

import android.content.Context
import com.tencent.qqnt.kernel.nativeinterface.MsgElement
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import moe.ono.builder.MsgBuilder
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.util.HostInfo
import moe.ono.util.Logger
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Method
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 糖人 .pix 关键词 搜图（api.lolicon.app），移植自 top.tangren.module.PixivSearch。
 * 仅在 ONO 设置中打开本项开关后生效；发送 .pix <关键词> 会被拦截，原消息不发出去，
 * 改为把搜到的前 10 张图直接发到当前会话。
 */
@HookItem(path = "糖人/P站搜图 (.pix 关键词)", description = "在聊天框发送 .pix 关键词，自动搜索并发送 P 站图片（最多 10 张）")
class PixivSearchItem : BaseSwitchFunctionHookItem() {
    companion object {
        private const val API = "https://api.lolicon.app/setu/v2?r18=2&num=20&size=small"
        private const val UA = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36"
        private val skip = ThreadLocal.withInitial { false }
    }

    override fun entry(classLoader: ClassLoader) {
        val hook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (!configIsEnable() || skip.get()) return
                val elements = findElements(param.args) ?: return
                val text = extractText(elements)
                if (text.isEmpty()) return
                val kw = parseCommand(text) ?: return
                param.result = 0
                val thisObject = param.thisObject
                val method = param.method as Method
                val args = param.args.clone()
                Thread {
                    runSearch(kw, thisObject, method, args)
                }.start()
            }
        }
        try {
            val cls = classLoader.loadClass("com.tencent.qqnt.kernel.nativeinterface.IKernelMsgService\$CppProxy")
            var hooked = 0
            for (name in arrayOf("sendMsg", "addSendMsg")) {
                for (m in cls.declaredMethods) {
                    if (m.name == name && m.parameterTypes.any { ArrayList::class.java.isAssignableFrom(it) }) {
                        XposedBridge.hookMethod(m, hook)
                        hooked++
                    }
                }
            }
            Logger.d("PixivSearchItem: hooked=$hooked")
        } catch (t: Throwable) {
            Logger.e("PixivSearchItem hook failed", t)
        }
    }

    private fun parseCommand(text: String): String? {
        val s = text.trim()
        if (!s.startsWith(".pix") && !s.startsWith("．pix")) return null
        val kw = s.substring(4).trim()
        if (kw.isEmpty() || kw.length > 30) return null
        return kw
    }

    private fun findElements(args: Array<Any?>): ArrayList<*>? {
        for (a in args) if (a is ArrayList<*>) return a
        return null
    }

    private fun extractText(elements: ArrayList<*>): String {
        val sb = StringBuilder()
        for (e in elements) {
            val t = (e as? MsgElement)?.textElement?.content
            if (!t.isNullOrEmpty()) sb.append(t)
        }
        return sb.toString()
    }

    private fun runSearch(kw: String, thisObject: Any?, method: Method, args: Array<Any?>) {
        val ctx = HostInfo.getApplication()
        try {
            Toasts.info(ctx, "正在搜索 P站：「$kw」…")
            val urls = search(kw)
            val cacheDir = ctx.cacheDir
            var sent = 0
            for ((idx, u) in urls.withIndex()) {
                if (sent >= 10) break
                val file = File(cacheDir, "pixiv_${System.currentTimeMillis()}_$idx.jpg")
                if (download(u, file)) {
                    if (sendPicByPath(file.absolutePath, thisObject, method, args)) {
                        sent++
                        Thread.sleep(250)
                    }
                }
            }
            Toasts.success(ctx, "已发送 $sent 张 P站图片")
        } catch (t: Throwable) {
            Logger.e("PixivSearchItem search failed", t)
            Toasts.error(ctx, "P站搜索失败：${t.message ?: "未知错误"}")
        }
    }

    private fun search(kw: String): List<String> {
        val url = "$API&keyword=" + URLEncoder.encode(kw.trim(), "UTF-8")
        val text = httpGet(url) ?: throw RuntimeException("P站接口无响应")
        val obj = JSONObject(text)
        val err = obj.optString("error", "")
        if (err.isNotEmpty()) throw RuntimeException(err)
        val data = obj.optJSONArray("data")
        val urls = ArrayList<String>()
        if (data != null) {
            for (i in 0 until data.length()) {
                val small = data.optJSONObject(i)?.optJSONObject("urls")?.optString("small", "") ?: ""
                if (small.isNotEmpty()) urls.add(small)
            }
        }
        if (urls.isEmpty()) throw RuntimeException("没有找到相关图片")
        return urls
    }

    private fun httpGet(url: String): String? {
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            conn.setRequestProperty("User-Agent", UA)
            if (conn.responseCode != 200) return null
            conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    out.write(buf, 0, n)
                    if (out.size() > 4194304) return null
                }
                return out.toString("UTF-8")
            }
        } catch (t: Throwable) {
            Logger.e("PixivSearchItem http error", t)
            return null
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
        }
    }

    private fun download(url: String, outFile: File): Boolean {
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Referer", "https://www.pixiv.net/")
            if (conn.responseCode != 200) return false
            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { out ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = input.read(buf)
                        if (n == -1) break
                        out.write(buf, 0, n)
                    }
                }
            }
            return outFile.length() > 0
        } catch (t: Throwable) {
            Logger.e("PixivSearchItem download error", t)
            return false
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
        }
    }

    private fun replaceElements(args: Array<Any?>, newList: ArrayList<*>): Boolean {
        for (i in args.indices) {
            if (args[i] is ArrayList<*>) {
                args[i] = newList
                return true
            }
        }
        return false
    }

    private fun sendPicByPath(path: String, thisObject: Any?, method: Method, args: Array<Any?>): Boolean {
        return try {
            val list = arrayListOf(MsgBuilder.nt_build_pic(path))
            val newArgs = args.clone()
            if (!replaceElements(newArgs, list)) return false
            skip.set(true)
            try {
                method.isAccessible = true
                method.invoke(thisObject, *newArgs)
            } finally {
                skip.remove()
            }
            true
        } catch (t: Throwable) {
            Logger.e("PixivSearchItem sendPic failed", t)
            false
        }
    }
}
