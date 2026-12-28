package moe.ono.hooks.item.beautify

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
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
        // 聊天页（0.2.0 TgColors 同源值）
        var LINK = 0; var SURFACE_CHAT = 0; var BUBBLE_STROKE = 0
        var DOODLE_LINE = 0; var DOODLE_FILL = 0
        fun apply(d: Boolean) {
            dark = d
            if (d) {
                BG = 0xFF17212B.toInt(); BG_ELEVATED = 0xFF1C2733.toInt()
                TEXT = 0xFFFFFFFF.toInt(); TEXT2 = 0xFF7D8B99.toInt()
                TIME = 0xFF6C7883.toInt(); ACCENT = 0xFF5288C1.toInt()
                SURFACE = 0xFF232E3C.toInt(); OUTGOING = 0xFF2B5278.toInt(); DIVIDER = 0xFF0F1720.toInt()
                LINK = 0xFF6AB2F2.toInt(); SURFACE_CHAT = 0xFF1E2A38.toInt(); BUBBLE_STROKE = 0x22FFFFFF.toInt()
                DOODLE_LINE = 0x12FFFFFF; DOODLE_FILL = 0x0CFFFFFF
            } else {
                BG = 0xFFE3E8EC.toInt(); BG_ELEVATED = 0xFFFFFFFF.toInt()
                TEXT = 0xFF000000.toInt(); TEXT2 = 0xFF8A949E.toInt()
                TIME = 0xFF9AA4AE.toInt(); ACCENT = 0xFF229AF0.toInt()
                SURFACE = 0xFFEFF3F6.toInt(); OUTGOING = 0xFFEEFFDE.toInt(); DIVIDER = 0xFFD9E2E8.toInt()
                LINK = 0xFF229AF0.toInt(); SURFACE_CHAT = 0xFFFFFFFF.toInt(); BUBBLE_STROKE = 0x14000000
                DOODLE_LINE = 0x1A000000; DOODLE_FILL = 0x14000000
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
        // 聊天页（AIO）节点：页面根 / 顶栏 / 输入栏 / 快捷条 / 气泡 / 正文 / 昵称 / 引用卡
        const val AIO_LIST = "AIORecycleView"
        const val AIO_TITLE = "com.tencent.mobileqq.aio.widget.AIOTitleRelativeLayout"
        const val INPUT_WRAPPER = "InterceptableRelativeLayout"
        const val PANEL_ICONS = "PanelIconLinearLayout"
        const val MSG_TEXT = "AIOMsgTextView"
        const val NICK_TEXT = "AIONickTextView"
        const val REPLY_CARD = "AIOReplyLinearLayout"
        const val BUBBLE_A = "BubbleLayoutCompatPress"
        const val BUBBLE_B = "SelectableRoundBubbleImageView"
        const val QUI_UTIL = "com.tencent.mobileqq.vas.theme.api.QUIUtil"
        const val TINT_MGR = "com.tencent.mobileqq.vas.theme.BusinessTintManager"
        const val INPUT_ID = "input"
        const val SEND_ID = "send_btn"
        const val MEMBER_COUNT_ID = "3vy"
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
        try {
            installTokenHooks(classLoader)
            installAttachHook()
            installEnforcerHooks()
            installConfigChangeHook()
            Logger.i("[TGStyle] entry done (initial=${if (Tg.dark) "dark" else "light"})")
        } catch (t: Throwable) {
            Logger.e("[TGStyle] entry failed: $t")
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
        styleAioNode(v)
    }

    private fun reportTakeover(v: View) {
        tookOver++
        val now = System.currentTimeMillis()
        if (now - lastTakeOverAt > 10000) {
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

    // ── 聊天页 AIO（0.2.0 PageStylers + ChatItemStyler 迁移） ─────────────────

    private val CHAT_TIME = Regex("^(\\d{1,2}:\\d{2}(:\\d{2})?|昨天.*|今天.*|星期[一二三四五六日天]|上午.*|下午.*|凌晨.*|中午.*|晚上.*)$")
    private val NICK_COLORS = intArrayOf(
        0xFFE17076.toInt(), 0xFFC86BE0.toInt(), 0xFF7BC862.toInt(), 0xFFE5CA77.toInt(), 0xFF6E8CE5.toInt(),
        0xFF65AADD.toInt(), 0xFFFF885C.toInt(), 0xFFA695E7.toInt(), 0xFF7ED6A5.toInt(), 0xFFF6A46A.toInt()
    )

    private fun nickColor(name: String): Int {
        var h = 0
        for (c in name) h = 31 * h + c.code
        return NICK_COLORS[Math.floorMod(h, NICK_COLORS.size)]
    }

    /** 节点级：AIO 页面 chrome（顶栏 / 输入栏 / 快捷条 / 引用卡 / 正文 / 昵称）。 */
    private fun styleAioNode(v: View) {
        val cls = v.javaClass.name
        val id = idName(v)
        when {
            cls == N.AIO_TITLE -> styleTopBar(v)
            cls.endsWith(N.INPUT_WRAPPER) -> styleInputSubtree(v)
            cls.endsWith(N.PANEL_ICONS) -> {
                takeOverBackground(v, ColorDrawable(Tg.BG_ELEVATED))
                tintIcons(v, Tg.TEXT)
            }
            id == N.INPUT_ID || id == N.SEND_ID -> styleInputSubtree(v)
            cls.endsWith(N.REPLY_CARD) -> styleReplyCard(v)
            cls.endsWith(N.MSG_TEXT) -> {
                if (inReplyCard(v)) {
                    takeOverBackground(v, null)
                    if (v is TextView) remember(v, Tg.TEXT2)
                } else {
                    styleMsgContent(v)
                }
            }
            cls.endsWith(N.NICK_TEXT) && v is TextView -> {
                val col = nickColor(v.text?.toString()?.trim().orEmpty())
                remember(v, col)
                guarded(true); try { v.textSize = 12.5f } catch (t: Throwable) { } finally { guarded(false) }
            }
        }
    }

    /** 条目级：一个 TemplateLayout = 一条消息（气泡 / 正文 / 时间 / 页面底色）。 */
    private fun styleChatItem(root: View) {
        applyChatBackground(root)
        val isSelf = isSelfMessage(root)
        walkLabels(root) { tv ->
            when {
                tv.javaClass.name.endsWith(N.MSG_TEXT) && !inReplyCard(tv) -> styleMsgContent(tv)
                tv.javaClass.name.endsWith(N.NICK_TEXT) -> {
                    remember(tv, nickColor(tv.text?.toString()?.trim().orEmpty()))
                }
                isChatTime(tv) -> remember(tv, Tg.TIME)
            }
        }
        // 气泡容器：两态卡片（自己 OUTGOING / 对方 SURFACE_CHAT），圆角 14dp + 1dp 柔边
        findDescendant(root) { it.javaClass.name.endsWith(N.BUBBLE_A) || it.javaClass.name.endsWith(N.BUBBLE_B) }
            ?.let { styleBubble(it, isSelf) }
    }

    /** 页面底色：向上找 AIORecycleView（消息列表根）铺涂鸦壁纸。 */
    private fun applyChatBackground(root: View) {
        var p: View? = root.parent as? View
        var hops = 0
        while (p != null && hops < 12) {
            if (p.javaClass.name.contains(N.AIO_LIST)) {
                if (!wantedBg.containsKey(p)) takeOverBackground(p, WallpaperDrawable())
                return
            }
            p = p.parent as? View
            hops++
        }
    }

    private fun styleBubble(bubble: View, isSelf: Boolean) {
        val d = bubble.resources.displayMetrics.density
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14 * d
            setColor(if (isSelf) Tg.OUTGOING else Tg.SURFACE_CHAT)
            setStroke(1, Tg.BUBBLE_STROKE)
        }
        takeOverBackground(bubble, bg)
        guarded(true); try { bubble.clipToOutline = true } catch (t: Throwable) { } finally { guarded(false) }
    }

    /** 正文：TEXT 15sp，链接转 TG 蓝。 */
    private fun styleMsgContent(v: View) {
        if (v !is TextView) return
        remember(v, Tg.TEXT)
        guarded(true)
        try {
            if (v.textSize > 0f) v.textSize = 15f
            recolorSpans(v)
        } catch (t: Throwable) {
        } finally { guarded(false) }
    }

    private fun recolorSpans(v: TextView) {
        try {
            val text = v.text as? android.text.Spanned ?: return
            val sp = android.text.Spannable.Factory.getInstance().newSpannable(v.text)
            for (s in sp.getSpans(0, sp.length, Any::class.java)) {
                if (s is android.text.style.ClickableSpan) {
                    sp.setSpan(
                        android.text.style.ForegroundColorSpan(Tg.LINK),
                        sp.getSpanStart(s), sp.getSpanEnd(s),
                        sp.getSpanFlags(s)
                    )
                }
            }
            v.text = sp
        } catch (t: Throwable) {
        }
    }

    /** 顶栏：BG_ELEVATED 底 + 标题 TEXT + 成员数 TEXT2 13sp；向上把包裹容器一并刷色。 */
    private fun styleTopBar(title: View) {
        takeOverBackground(title, ColorDrawable(Tg.BG_ELEVATED))
        recolorTextTree(title, Tg.TEXT)
        findDescendant(title) { idName(it) == N.MEMBER_COUNT_ID && it is TextView }?.let { c ->
            remember(c as TextView, Tg.TEXT2)
        }
        var cur: View? = title
        var hops = 0
        while (cur != null && hops < 4) {
            if (cur.height in 1..420) takeOverBackground(cur, ColorDrawable(Tg.BG_ELEVATED))
            cur = cur.parent as? View
            hops++
        }
    }

    /** 输入栏：输入框胶囊 + "Message" 占位 + 发送键蓝胶囊；整栏 BG_ELEVATED。 */
    private fun styleInputSubtree(root: View) {
        val edit = findDescendant(root) { it is android.widget.EditText && idName(it) == N.INPUT_ID } as? android.widget.EditText
            ?: root as? android.widget.EditText
        if (edit != null) {
            takeOverBackground(edit, capsule(Tg.SURFACE))
            guarded(true)
            try {
                edit.hint = "Message"
                edit.setTextColor(Tg.TEXT)
                edit.setHintTextColor(Tg.TEXT2)
            } catch (t: Throwable) {
            } finally { guarded(false) }
            wantedText[edit] = { Tg.TEXT }
        }
        val send: View? = findDescendant(root) { idName(it) == N.SEND_ID }
        if (send is TextView) {
                takeOverBackground(send, capsule(Tg.ACCENT))
                remember(send, Tg.TEXT)
        }
        (findDescendant(root) { it.javaClass.name.endsWith(N.INPUT_WRAPPER) } ?: root).let { wrapper ->
            takeOverBackground(wrapper, ColorDrawable(Tg.BG_ELEVATED))
            if (wrapper is ViewGroup) {
                for (i in 0 until wrapper.childCount) {
                    val c = wrapper.getChildAt(i)
                    if (c is ViewGroup && c !== edit && c !== send && findDescendant(c) { it === edit || it === send } == null) {
                        takeOverBackground(c, ColorDrawable(Tg.BG_ELEVATED))
                    }
                }
            }
        }
    }

    /** 引用卡：圆角 SURFACE + 左侧强调竖条；卡内名字 ACCENT、摘要 TEXT2。 */
    private fun styleReplyCard(v: View) {
        takeOverBackground(v, ReplyCardDrawable(v.resources.displayMetrics.density))
        guarded(true); try { v.clipToOutline = true } catch (t: Throwable) { } finally { guarded(false) }
        if (v is ViewGroup) styleReplyTexts(v)
    }

    private fun styleReplyTexts(v: View) {
        val cls = v.javaClass.name
        when {
            cls.endsWith("MosaicTextView") && v is TextView -> remember(v, Tg.ACCENT)
            cls.endsWith("QUIBlendTextView") && v is TextView -> remember(v, Tg.TEXT2)
            cls.endsWith(N.MSG_TEXT) && v is TextView -> { remember(v, Tg.TEXT2); takeOverBackground(v, null) }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) styleReplyTexts(v.getChildAt(i))
    }

    private fun inReplyCard(v: View): Boolean {
        var cur: View? = v
        var hops = 0
        while (cur != null && hops < 8) {
            if (cur.javaClass.name.endsWith(N.REPLY_CARD)) return true
            cur = cur.parent as? View
            hops++
        }
        return false
    }

    /** QQ 把自己的消息右对齐：头像或气泡中心落在屏幕右半边即判为自己。 */
    private fun isSelfMessage(root: View): Boolean = try {
        val w = root.width.takeIf { it > 0 } ?: return false
        val rootLoc = IntArray(2); root.getLocationOnScreen(rootLoc)
        val bubble = findDescendant(root) { it.javaClass.name.endsWith(N.BUBBLE_A) || it.javaClass.name.endsWith(N.BUBBLE_B) }
            ?: findDescendant(root) { it.javaClass.name.endsWith(N.MSG_TEXT) } ?: return false
        val bl = IntArray(2); bubble.getLocationOnScreen(bl)
        bl[0] + bubble.width / 2 - rootLoc[0] > w / 2
    } catch (t: Throwable) { false }

    private fun isChatTime(tv: TextView): Boolean {
        val t = tv.text?.toString()?.trim() ?: return false
        return t.length <= 12 && CHAT_TIME.matches(t)
    }

    private fun walkLabels(v: View, fn: (TextView) -> Unit) {
        if (v is TextView) fn(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) walkLabels(v.getChildAt(i), fn)
    }

    private fun recolorTextTree(v: View, color: Int) {
        if (v is TextView && !v.text.isNullOrBlank()) remember(v, color)
        if (v is ViewGroup) for (i in 0 until v.childCount) recolorTextTree(v.getChildAt(i), color)
    }

    private fun tintIcons(v: View, color: Int) {
        if (v is android.widget.ImageView) {
            guarded(true)
            try { v.setColorFilter(color) } catch (t: Throwable) { } finally { guarded(false) }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) tintIcons(v.getChildAt(i), color)
    }

    private fun capsule(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 22 * android.content.res.Resources.getSystem().displayMetrics.density
        setColor(color)
    }

    private fun findDescendant(root: View, pred: (View) -> Boolean): View? {
        if (pred(root)) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) findDescendant(root.getChildAt(i), pred)?.let { return it }
        return null
    }

    private fun remember(tv: TextView, color: Int) {
        wantedText[tv] = { color }
        guarded(true)
        try { tv.setTextColor(color) } catch (t: Throwable) { } finally { guarded(false) }
    }

    /** TG 风格涂鸦壁纸：页面底色 + 极淡图案（圆 / 圆角矩形 / 十字 / 弧），纯代码无图片资源，每帧读色板。 */
    private class WallpaperDrawable : Drawable() {
        private val base = android.graphics.Paint()
        private val line = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE; strokeWidth = 2f
        }
        private val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.FILL }
        private val cell = 96f
        private val seedPattern = intArrayOf(0, 1, 2, 0, 3, 1, 2, 1, 0, 3, 2, 0, 1, 3, 0, 2)
        override fun draw(canvas: android.graphics.Canvas) {
            base.color = Tg.BG; line.color = Tg.DOODLE_LINE; fill.color = Tg.DOODLE_FILL
            val b = bounds
            canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), base)
            val cols = (b.width() / cell).toInt() + 2
            val rows = (b.height() / cell).toInt() + 2
            for (r in 0 until rows) for (c in 0 until cols) {
                val p = seedPattern[(r * 7 + c * 3) % seedPattern.size]
                val cx = b.left + c * cell + cell / 2f
                val cy = b.top + r * cell + cell / 2f + ((c * 37 + r * 53) % 21 - 10)
                when (p) {
                    0 -> canvas.drawCircle(cx, cy, 13f, line)
                    1 -> {
                        canvas.drawRoundRect(cx - 15f, cy - 10f, cx + 15f, cy + 10f, 6f, 6f, line)
                        canvas.drawCircle(cx - 5f, cy, 2.5f, fill); canvas.drawCircle(cx + 5f, cy, 2.5f, fill)
                    }
                    2 -> { canvas.drawLine(cx - 10f, cy, cx + 10f, cy, line); canvas.drawLine(cx, cy - 10f, cx, cy + 10f, line) }
                    else -> {
                        val path = android.graphics.Path()
                        path.moveTo(cx - 12f, cy + 6f); path.quadTo(cx - 2f, cy - 14f, cx + 12f, cy + 6f)
                        canvas.drawPath(path, line)
                    }
                }
            }
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    /** 引用卡背景：圆角 SURFACE + 左侧 3dp 强调色竖条。 */
    private class ReplyCardDrawable(private val d: Float) : Drawable() {
        private val base = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val bar = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: android.graphics.Canvas) {
            base.color = Tg.SURFACE; bar.color = Tg.ACCENT
            val b = bounds
            canvas.drawRoundRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), 10 * d, 10 * d, base)
            canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.left + 3 * d, b.bottom.toFloat(), bar)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
}
