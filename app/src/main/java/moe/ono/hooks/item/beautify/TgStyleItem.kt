package moe.ono.hooks.item.beautify

import android.graphics.drawable.ColorDrawable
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
 * TGQQ 风格引擎（自 TGQQ 0.2.0 迁移）：Telegram 风格双板（深/浅）+ 主题跟随 QQ 日夜。
 * 本 item 是 TGQQ 功能在 ONO 框架内的第一个迁移项；后续会话列表卡片化、
 * 悬浮设置入口等继续按 HookItem 模式拆分。
 */
@HookItem(path = "美化/TG 风格", description = "聊天页与会话列表 Telegram 化：双色板跟随 QQ 夜间模式\n* 会话列表/顶栏/Tab/搜索胶囊统一配色")
class TgStyleItem : BaseSwitchFunctionHookItem() {

    // ---- palette (TGQQ 0.2.0 TgColors, verified on device) ----
    private var IS_DARK = true
    private var BG = 0xFF17212B.toInt()
    private var BG_ELEVATED = 0xFF1C2733.toInt()
    private var TEXT = 0xFFFFFFFF.toInt()
    private var TEXT_SECONDARY = 0xFF7D8B99.toInt()
    private var TIME = 0xFF6C7883.toInt()
    private var ACCENT = 0xFF5288C1.toInt()
    private var SURFACE = 0xFF232E3C.toInt()

    private fun applyPalette(dark: Boolean) {
        IS_DARK = dark
        if (dark) {
            BG = 0xFF17212B.toInt(); BG_ELEVATED = 0xFF1C2733.toInt()
            TEXT = 0xFFFFFFFF.toInt(); TEXT_SECONDARY = 0xFF7D8B99.toInt()
            TIME = 0xFF6C7883.toInt(); ACCENT = 0xFF5288C1.toInt()
            SURFACE = 0xFF232E3C.toInt()
        } else {
            BG = 0xFFE3E8EC.toInt(); BG_ELEVATED = 0xFFFFFFFF.toInt()
            TEXT = 0xFF000000.toInt(); TEXT_SECONDARY = 0xFF8A949E.toInt()
            TIME = 0xFF9AA4AE.toInt(); ACCENT = 0xFF229AF0.toInt()
            SURFACE = 0xFFEFF3F6.toInt()
        }
    }

    /** QQ 日夜状态：主线程 uiMode（TGQQ 0.2.0 验证过的兜底判定）。 */
    private fun isNight(v: View): Boolean {
        val uiMode = v.resources.configuration.uiMode
        return (uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    override fun entry(classLoader: ClassLoader) {
        applyPalette(false)
        try {
            // 通用 attach 兜底：TGQQ 0.2.0 验证过的策略——QQ 不会重放背景，
            // 所以每个视图挂载时按当前色板修一次（轻量，仅命中名单内节点）。
            XposedBridge.hookAllMethods(
                View::class.java, "onAttachedToWindow", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            val v = param.thisObject as? View ?: return
                            if (isInteresting(v)) paint(v)
                        } catch (t: Throwable) {
                        }
                    }
                }
            )
            Logger.i("[TGStyle] entry done")
        } catch (t: Throwable) {
            Logger.e("[TGStyle] entry failed: $t")
        }
    }

    private fun isInteresting(v: View): Boolean {
        val cls = v.javaClass.name
        return cls.endsWith("ListViewBackgroundView") ||
            cls.endsWith("SwipeMenuLayout") ||
            cls.endsWith("QQTabLayout") ||
            cls.endsWith("QUISearchBar") ||
            (cls == "android.widget.TextView" && v.id != View.NO_ID)
    }

    private fun paint(v: View) {
        applyPalette(isNight(v))
        when {
            v.javaClass.name.endsWith("ListViewBackgroundView") -> v.background = ColorDrawable(BG)
            v.javaClass.name.endsWith("QQTabLayout") -> v.background = ColorDrawable(BG_ELEVATED)
            v.javaClass.name.endsWith("QUISearchBar") -> v.background = ColorDrawable(BG_ELEVATED)
            v.javaClass.name.endsWith("SwipeMenuLayout") -> v.background = ColorDrawable(0x00000000)
        }
        if (v is TextView) {
            val id = try {
                v.resources.getResourceEntryName(v.id)
            } catch (t: Throwable) { "" }
            if (id == "title") {
                v.setTextColor(TEXT)
                if (v.textSize > 0f) v.textSize = 16f
            }
        }
    }
}
