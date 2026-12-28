package moe.ono.hooks.item.beautify

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.util.Logger

/**
 * TGQQ 风格引擎（自 TGQQ 0.2.0 真机验证版迁移）：Telegram 双色板 + 跟随 QQ 日夜。
 *
 * 迁移的不是"染色函数"而是 0.2.0 在真机上验证过的四个机制（缺一个都会被 QQ 盖回去）：
 *  1. 日夜判定用 QQ 自己的语义 token 表（QUIUtil#getCurrentTokenMap 亮度），
 *     系统 uiMode 只是兜底 —— 9.3.85 实测 QQ 不跟随系统夜间。
 *  2. QQ 在 attach 之后还会重设背景/文字色（BusinessTintManager），所以每次
 *     setBackground / setTextColor / setText 之后都按"已接管视图"的记忆重刷一次。
 *  3. QQ 切日夜走 Activity.onConfigurationChanged：在这里重新判定色板并重刷整棵窗口树。
 *  4. 切换 token 表（BusinessTintManager#preferThemePackageColor）时主动重读 token。
 *
 * ONO 的开关只在 QQ 启动时读取（HookItemLoader），entry() 只在开启时执行，
 * 因此这里不需要运行时"关闭即还原"路径。
 */
@HookItem(path = "美化/TG 风格", description = "会话列表 / 聊天页 Telegram 化：双色板跟随 QQ 日间夜间\n* 列表、顶栏、Tab、搜索胶囊、气泡统一配色")
class TgStyleItem : BaseSwitchFunctionHookItem() {

    // ── 色板（TGQQ 0.2.0 TgColors，真机验证值） ─────────────────────────────
    private object Tg {
        var dark = false
        var BG = 0; var BG_ELEVATED = 0; var TEXT = 0; var TEXT2 = 0
        var TIME = 0; var ACCENT = 0; var SURFACE = 0; var OUTGOING = 0; var DIVIDER = 0
        fun apply(d: Boolean) {
            dark = d
            if (d) {
                BG = 0xFF17212B.toInt(); BG_ELEVATED = 0xFF1C2733.toInt()
                TEXT = 0xFFFFFFFF.toInt(); TEXT2 = 0xFF7D8B99.toInt()
                TIME = 0xFF6C7883.toInt(); ACCENT = 0xFF5288C1.toInt()
                SURFACE = 0xFF232E3C.toInt(); OUTGOING = 0xFF2B5278.toInt(); DIVIDER = 0xFF0F1720.toInt()
            } else {
                BG = 0xFFE3E8EC.toInt(); BG_ELEVATED = 0xFFFFFFFF.toInt()
                TEXT = 0xFF000000.toInt(); TEXT2 = 0xFF8A949E.toInt()
                TIME = 0xFF9AA4AE.toInt(); ACCENT = 0xFF229AF0.toInt()
                SURFACE = 0xFFEFF3F6.toInt(); OUTGOING = 0xFFEEFFDE.toInt(); DIVIDER = 0xFFD9E2E8.toInt()
            }
        }
    }

    // ── 9.3.85 节点名（TGQQ profile 实测回填值） ─────────────────────────────
    private object N {
        const val PAGE_BG = "ListViewBackgroundView"
        const val HEADER_LEFT = "TitleAreaLeftLayout"
        const val SEARCH_BAR = "QUISearchBar"
        const val TAB_LAYOUT = "QQTabLayout"
        const val ITEM_ROOT = "SwipeMenuLayout"
        const val SUMMARY = "SummaryLayout"
        const val TITLE_ID = "title"        // SingleLineTextView
        const val AVATAR_ID = "a2o"
        const val CHAT_ITEM = "com.tencent.qqnt.aio.holder.template.TemplateLayout"
        const val QUI_UTIL = "com.tencent.mobileqq.vas.theme.api.QUIUtil"
        const val TINT_MGR = "com.tencent.mobileqq.vas.theme.BusinessTintManager"
    }

    private val guard = ThreadLocal<Boolean>()
    private fun guarded(on: Boolean) { guard.set(if (on) true else null) }
    private fun inGuard() = guard.get() == true

    /** 已接管的视图 → 想要的背景。Absent = 未接管；PRESENT(null) = 透明。 */
    private val wantedBg = java.util.Collections.synchronizedMap(java.util.WeakHashMap<View, java.util.Optional<Drawable>>())
    /** 已接管的文字 → 想要的颜色。 */
    private val wantedText = java.util.Collections.synchronizedMap(java.util.WeakHashMap<TextView, () -> Int>())

    @Volatile private var tokenMap: Map<*, *>? = null
    @Volatile private var lastDark: Boolean? = null
    @Volatile private var qqClassLoader: ClassLoader? = null
    @Volatile private var lastRefresh = 0L

    // ── 生命周期 ─────────────────────────────────────────────────────────────

    override fun entry(classLoader: ClassLoader) {
        qqClassLoader = classLoader
        Tg.apply(isNightByUiMode())
        Logger.i("[TGStyle] entry begin")
        step("tokenHooks") { installTokenHooks(classLoader) }
        step("attachHook") { installAttachHook() }
        step("enforcerHooks") { installEnforcerHooks() }
        step("configChangeHook") { installConfigChangeHook() }
        Logger.i("[TGStyle] entry done (initial=${if (Tg.dark) "dark" else "light"})")
    }

    /** Each install step reports its own outcome so a failure names itself in logcat. */
    private inline fun step(name: String, block: () -> Unit) {
        try {
            block()
            Logger.i("[TGStyle] step $name ok")
        } catch (t: Throwable) {
            Logger.e("[TGStyle] step $name FAILED: $t")
        }
    }

    // ── 1. 日夜判定 ──────────────────────────────────────────────────────────

    /** 主信号：QQ 语义 token 表亮度；兜底：系统 uiMode（QQ 不一定跟随）。 */
    private fun isNight(ctx: android.content.Context): Boolean {
        qqNightFromTokens(tokenMap)?.let { return it }
        return (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    private fun isNightByUiMode(): Boolean =
        (android.content.res.Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    /** 背景类 token 亮度 <0.45 判夜间；text_primary 兜底（夜间为浅色字）。 */
    private fun qqNightFromTokens(tokens: Map<*, *>?): Boolean? {
        tokens ?: return null
        for (k in arrayOf("bg_bottom_standard", "bg_aio_01", "bubble_guest", "bg_nav_aio")) {
            val lum = luminance(tokens[k]?.toString()) ?: continue
            return lum < 0.45
        }
        luminance(tokens["text_primary"]?.toString())?.let { return it > 0.5 }
        return null
    }

    private fun luminance(raw: String?): Double? {
        val c = parseColor(raw) ?: return null
        return (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0
    }

    private fun parseColor(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val first = raw.split(",").firstOrNull()?.trim() ?: return null
        if (!first.startsWith("#")) return null
        return try {
            when (first.length) {
                7 -> (0xFF000000.toInt() or first.substring(1).toInt(16))
                9 -> first.substring(1).toLong(16).toInt()
                else -> null
            }
        } catch (t: Throwable) { null }
    }

    private fun installTokenHooks(cl: ClassLoader) {
        // 被动：QQ 启动时调用 getCurrentTokenMap
        try {
            val cls = XposedHelpers.findClass(N.QUI_UTIL, cl)
            XposedBridge.hookAllMethods(cls, "getCurrentTokenMap", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    (param.result as? Map<*, *>)?.let { onTokens(it) }
                }
            })
            XposedBridge.hookAllMethods(cls, "overrideTokenMap", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val res = param.result as? Map<*, *> ?: param.args.firstOrNull { it is Map<*, *> } as? Map<*, *>
                    res?.let { onTokens(it) }
                }
            })
        } catch (t: Throwable) {
            Logger.e("[TGStyle] token hook failed: $t")
        }
        // 主动：切日夜时 QQ 不再调 getCurrentTokenMap，拦截主题包切换后重读
        try {
            val tm = XposedHelpers.findClass(N.TINT_MGR, cl)
            XposedBridge.hookAllMethods(tm, "preferThemePackageColor", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    refreshTokens()
                }
            })
        } catch (t: Throwable) {
            Logger.e("[TGStyle] tint hook failed: $t")
        }
    }

    private fun onTokens(tokens: Map<*, *>) {
        val first = tokenMap == null
        val changed = tokenMap != tokens
        tokenMap = tokens
        if (!first && !changed) return
        // 真实日夜状态首次到达 / 发生变化：按 token 判定并重刷所有已接管视图
        val d = qqNightFromTokens(tokens) ?: isNight(lastAttached?.context ?: return)
        if (d != lastDark) {
            lastDark = d
            Tg.apply(d)
            reapplyAll()
            Logger.i("[TGStyle] tokens → ${if (d) "dark" else "light"}")
        }
    }

    private fun refreshTokens() {
        try {
            val cl = qqClassLoader ?: return
            val cls = XposedHelpers.findClass(N.QUI_UTIL, cl)
            (XposedHelpers.callStaticMethod(cls, "getCurrentTokenMap") as? Map<*, *>)?.let { onTokens(it) }
        } catch (t: Throwable) {
            Logger.e("[TGStyle] refreshTokens failed: $t")
        }
    }

    /** 最近一次 attach 的视图（用于 token 到达时解析兜底日夜）。 */
    @Volatile private var lastAttached: View? = null

    // ── 2. attach 兜底：视图挂载时按色板刷一次 ───────────────────────────────

    private fun installAttachHook() {
        XposedBridge.hookAllMethods(View::class.java, "onAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val v = param.thisObject as? View ?: return
                try {
                    attachSeen++
                    lastAttached = v
                    maybeRestyleOnPaletteChange(v)
                    styleNode(v)
                } catch (t: Throwable) {
                    Logger.e("[TGStyle] styleNode failed: $t")
                }
            }
        })
    }

    /** 色板可能变了（token 已到 / 日夜切换）→ 先重刷整棵树，再继续。 */
    private fun maybeRestyleOnPaletteChange(v: View) {
        val d = isNight(v.context)
        if (lastDark == null) {
            lastDark = d
            Tg.apply(d)
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastRefresh < 400) return
        if (d == lastDark) return
        lastRefresh = now
        lastDark = d
        Tg.apply(d)
        restyleTree(v)
    }

    private fun restyleTree(seed: View) {
        var root: View = seed
        while (root.parent is View) root = root.parent as View
        walk(root)
    }

    private fun walk(v: View) {
        try { styleNode(v) } catch (t: Throwable) { }
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
    }

    /** 对一个视图做一次样式接管（幂等）。 */
    private var attachSeen = 0
    private var tookOver = 0
    private var lastTakeOverAt = 0L

    private fun styleNode(v: View) {
        val cls = v.javaClass.name
        val bg = desiredBackground(v)
        if (bg !== NOTHING) {
            takeOverBackground(v, bg as Drawable?)
            if (cls.endsWith(N.ITEM_ROOT)) clearRowBackgrounds(v)
            reportTakeover(v)
        }
        if (v is TextView) styleLabel(v)
        if (cls == N.CHAT_ITEM) styleChatItem(v)
    }

    private fun reportTakeover(v: View) {
        tookOver++
        val now = System.currentTimeMillis()
        if (now - lastTakeOverAt > 2000) {
            lastTakeOverAt = now
            Logger.i("[TGStyle] takeover #$tookOver ${v.javaClass.name.substringAfterLast('.')} attachSeen=$attachSeen dark=${Tg.dark}")
        }
    }

    // ── 3. 背景接管 + 强制重刷 ───────────────────────────────────────────────

    private object NOTHING
    private fun desiredBackground(v: View): Any? {
        val cls = v.javaClass.name
        val id = idName(v)
        return when {
            cls.endsWith(N.PAGE_BG) -> ColorDrawable(Tg.BG)
            cls.endsWith(N.TAB_LAYOUT) -> ColorDrawable(Tg.BG_ELEVATED)
            cls.endsWith(N.SEARCH_BAR) -> ColorDrawable(Tg.BG_ELEVATED)
            cls.endsWith(N.HEADER_LEFT) -> ColorDrawable(Tg.BG_ELEVATED)
            cls.endsWith(N.ITEM_ROOT) -> dividerDrawable(v)
            cls.endsWith(N.SUMMARY) -> null
            cls.contains("ContactItemRightLayout") -> null
            id == N.AVATAR_ID -> NOTHING
            else -> NOTHING
        }
    }

    private fun takeOverBackground(v: View, want: Drawable?) {
        wantedBg[v] = java.util.Optional.ofNullable(want)
        applyBg(v, want)
    }

    /**
     * 行根接管后，把行内所有容器清成透明（TGQQ 0.2.0 ConvListStyler.clearRowBackgrounds）：
     * QQ 给行内容器各刷各的白底，只有整行透明才能露出页面底色。头像/图片/角标不动。
     * 每个清掉的容器都登记到 wantedBg，之后 QQ 重刷背景时由 enforcer 按记忆重刷回透明。
     */
    private fun clearRowBackgrounds(v: View) {
        if (v !is ViewGroup) return
        for (i in 0 until v.childCount) {
            val c = v.getChildAt(i)
            val cls = c.javaClass.name
            if (cls.contains("Avatar") || cls.contains("ImageView") || cls.contains("Badge")) continue
            if (cls.endsWith(N.ITEM_ROOT) || cls.contains("ContactItemRightLayout") ||
                cls.endsWith(N.SUMMARY) || c is ViewGroup
            ) {
                takeOverBackground(c, null)
                clearRowBackgrounds(c)
            }
        }
    }

    private fun applyBg(v: View, want: Drawable?) {
        guarded(true)
        try { v.background = want } catch (t: Throwable) { } finally { guarded(false) }
    }

    /** Telegram 发丝分隔线：1dp 底边，左侧缩进 72dp（DialogCell messagePaddingStart）。 */
    private fun dividerDrawable(v: View): Drawable {
        val d = v.resources.displayMetrics.density
        return object : Drawable() {
            override fun draw(c: android.graphics.Canvas) {
                val line = android.graphics.Paint().apply { color = Tg.DIVIDER }
                val y = bounds.bottom - d
                c.drawRect(bounds.left + 72 * d, y, bounds.right.toFloat(), bounds.bottom.toFloat(), line)
            }
            override fun setAlpha(alpha: Int) {}
            override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
            @Deprecated("Deprecated in Java")
            override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
        }
    }

    /** QQ 重设背景后，若该视图已被我们接管，则按记忆重刷（核心防盖回机制）。 */
    private fun installEnforcerHooks() {
        for (name in arrayOf("setBackgroundDrawable", "setBackground")) {
            try {
                XposedHelpers.findAndHookMethod(View::class.java, name, Drawable::class.java, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val v = param.thisObject as? View ?: return
                        if (inGuard()) return
                        // 已接管 → 按记忆重刷；未接管但命中目标节点 → 就地接管。
                        // View.onAttachedToWindow 在此 QQ/LSPosed 组合下不可靠（实测只回调 21 次
                        // 便静默），setBackground 是 QQ 真正必经的入口，所以它同时负责"发现"。
                        val want = wantedBg[v]
                        if (want != null) {
                            applyBg(v, want.orElse(null))
                            return
                        }
                        val bg = desiredBackground(v)
                        if (bg !== NOTHING) {
                            takeOverBackground(v, bg as Drawable?)
                            if (v.javaClass.name.endsWith(N.ITEM_ROOT)) clearRowBackgrounds(v)
                            if (v is TextView) styleLabel(v)
                            reportTakeover(v)
                        }
                    }
                })
            } catch (t: Throwable) {
                Logger.e("[TGStyle] $name hook failed: $t")
            }
        }
        // setBackgroundResource(int) 是 QQ 页面/列表背景的第三个入口，同样走"重刷 / 发现"。
        try {
            XposedHelpers.findAndHookMethod(View::class.java, "setBackgroundResource", Int::class.javaPrimitiveType, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val v = param.thisObject as? View ?: return
                    if (inGuard()) return
                    val want = wantedBg[v]
                    if (want != null) {
                        applyBg(v, want.orElse(null))
                        return
                    }
                    val bg = desiredBackground(v)
                    if (bg !== NOTHING) {
                        takeOverBackground(v, bg as Drawable?)
                        if (v.javaClass.name.endsWith(N.ITEM_ROOT)) clearRowBackgrounds(v)
                        reportTakeover(v)
                    }
                }
            })
        } catch (t: Throwable) {
            Logger.e("[TGStyle] setBackgroundResource hook failed: $t")
        }
        for (name in arrayOf("setTextColor", "setText")) {
            try {
                XposedBridge.hookAllMethods(TextView::class.java, name, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val tv = param.thisObject as? TextView ?: return
                        if (inGuard()) return
                        // 已记忆 → 重刷；未记忆但命中目标 → 就地记忆并上色（同一发现逻辑）
                        val role = wantedText[tv]
                        if (role == null) {
                            styleLabel(tv)
                            return
                        }
                        guarded(true)
                        try { tv.setTextColor(role()) } catch (t: Throwable) { } finally { guarded(false) }
                    }
                })
            } catch (t: Throwable) {
                Logger.e("[TGStyle] $name hook failed: $t")
            }
        }
    }

    private fun reapplyAll() {
        for ((v, w) in wantedBg.toList()) applyBg(v, w.orElse(null))
        for ((tv, r) in wantedText.toList()) { guarded(true); try { tv.setTextColor(r()) } catch (t: Throwable) { } finally { guarded(false) } }
    }

    // ── 4. 日夜切换：Activity.onConfigurationChanged → 重刷窗口 ──────────────

    private fun installConfigChangeHook() {
        XposedHelpers.findAndHookMethod(
            Activity::class.java, "onConfigurationChanged", Configuration::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val act = param.thisObject as? Activity ?: return
                    try {
                        refreshTokens()
                        val d = isNight(act)
                        if (d != lastDark) { lastDark = d; Tg.apply(d) }
                        reapplyAll()
                        act.window?.decorView?.let { walk(it) }
                    } catch (t: Throwable) {
                        Logger.e("[TGStyle] onConfigurationChanged failed: $t")
                    }
                }
            }
        )
    }

    // ── 文字 ─────────────────────────────────────────────────────────────────

    private fun styleLabel(tv: TextView) {
        val id = idName(tv)
        val role: (() -> Int)? = when {
            id == N.TITLE_ID && isInItem(tv) -> { { Tg.TEXT } }
            isInSummary(tv) -> { { Tg.TEXT2 } }
            else -> null
        }
        if (role != null) {
            wantedText[tv] = role
            guarded(true)
            try {
                tv.setTextColor(role())
                if (id == N.TITLE_ID) tv.textSize = 16f
            } catch (t: Throwable) {
            } finally { guarded(false) }
        }
    }

    private fun isInItem(v: View): Boolean {
        var p: View? = v
        while (p != null) { if (p.javaClass.name.endsWith(N.ITEM_ROOT)) return true; p = p.parent as? View }
        return false
    }

    private fun isInSummary(v: View): Boolean {
        var p: View? = v
        while (p != null) { if (p.javaClass.name.endsWith(N.SUMMARY)) return true; p = p.parent as? View }
        return false
    }

    private fun idName(v: View): String? = try {
        if (v.id == View.NO_ID) null else v.resources.getResourceEntryName(v.id)
    } catch (t: Throwable) { null }

    // ── 聊天页（0.2.0 F1-F3 核心：去气泡 + 页面底色 + 正文色） ───────────────

    private fun styleChatItem(root: View) {
        walkLabels(root) { tv ->
            when {
                tv.id != View.NO_ID && idName(tv) == "msg" -> remember(tv, Tg.TEXT)
                isTimeLabel(tv) -> remember(tv, Tg.TIME)
            }
        }
    }

    private fun walkLabels(v: View, fn: (TextView) -> Unit) {
        if (v is TextView) fn(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) walkLabels(v.getChildAt(i), fn)
    }

    private fun isTimeLabel(tv: TextView): Boolean {
        val t = tv.text?.toString()?.trim() ?: return false
        return Regex("^\\d{1,2}:\\d{2}$").matches(t)
    }

    private fun remember(tv: TextView, color: Int) {
        wantedText[tv] = { color }
        guarded(true)
        try { tv.setTextColor(color) } catch (t: Throwable) { } finally { guarded(false) }
    }
}
