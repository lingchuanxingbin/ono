package moe.ono.hooks.item.beautify

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.api.QQMessageViewListener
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
        TgPalette.apply(isNightByUiMode())
        try {
            installTokenHooks(classLoader)
            installAttachHook()
            installEnforcerHooks()
            installConfigChangeHook()
            registerMsgListener()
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
            Tg.apply(d); TgPalette.apply(d)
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
            Tg.apply(d); TgPalette.apply(d)
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastRefresh < 400) return
        if (d == lastDark) return
        lastRefresh = now
        lastDark = d
        Tg.apply(d); TgPalette.apply(d)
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
                        hideBadgeIfNeeded(tv)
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
                        if (d != lastDark) { lastDark = d; Tg.apply(d); TgPalette.apply(d) }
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

    // ── 聊天页 AIO：Telegram 真实实现（TgChat.kt）+ QQ 宿主适配 ─────────────
    //
    // 适配原则：几何/颜色/字号/分组规则全部来自 TgChat.kt（Telegram 原样）；
    // 这里只负责"QQ 的哪个 View 对应 TG 的哪个角色"以及"从 MsgRecord 拿 isOut/date/sender"。

    /** QQ 消息项里各角色（profile 9.3.85 实测 + uiautomator 校验）。 */
    private object Q {
        const val ITEM_ROOT = "com.tencent.qqnt.aio.holder.template.TemplateLayout"
        const val MSG_TEXT = "AIOMsgTextView"          // id=mjv —— 既是正文也是气泡载体（QQ 9-patch 画在它身上）
        const val NICK_TEXT = "AIONickTextView"        // id=mjy
        const val AVATAR = "com.tencent.qqnt.aio.widget.AvatarContainer"  // id=mhh
        const val TIME_STANDALONE = "com.tencent.biz.qui.blend.QUIBlendTextView" // 气泡下方居中的独立时间行
        const val AIO_LIST = "AIORecycleView"
        const val AIO_TITLE = "com.tencent.mobileqq.aio.widget.AIOTitleRelativeLayout"
        const val INPUT_WRAPPER = "InterceptableRelativeLayout"
        const val PANEL_ICONS = "PanelIconLinearLayout"
        const val REPLY_CARD = "AIOReplyLinearLayout"
        const val INPUT_ID = "input"
        const val SEND_ID = "send_btn"
        const val MEMBER_COUNT_ID = "3vy"
    }

    // 每条消息的 Telegram 语义（由 ONO 的 MsgRecord 监听器填入），按根视图弱引用
    private val itemMeta = java.util.Collections.synchronizedMap(java.util.WeakHashMap<View, TgMsg>())
    // 已在 TemplateLayout 上处理过的 (root, msgSeq) —— 避免 RecyclerView 复用导致重复累加 padding
    private val itemDone = java.util.Collections.synchronizedMap(java.util.WeakHashMap<View, Long>())
    @Volatile private var currentUin: Long = 0

    /** 列表内按顺序缓存的 (root → TgMsg)，用于 pinnedTop/pinnedBottom 的相邻判断。 */
    private val ordered = java.util.Collections.synchronizedList(java.util.ArrayList<Pair<View, TgMsg>>())

    private fun registerMsgListener() {
        try {
            currentUin = try { moe.ono.util.QAppUtils.getCurrentUin().toLong() } catch (t: Throwable) { 0L }
            val cls = XposedHelpers.findClass("com.tencent.mobileqq.aio.msglist.holder.AIOBubbleMsgItemVB", qqClassLoader)
            // 一次性把方法签名打进日志，方便在 9.3.85 上确认真正的更新入口
            try {
                cls.declaredMethods.forEach { m ->
                    Logger.i("[TGStyle] m ${m.name}(${m.parameterTypes.joinToString(",") { it.simpleName }}) -> ${m.returnType.simpleName}")
                }
            } catch (t: Throwable) {
                Logger.e("[TGStyle] dump methods failed: $t")
            }
            val hookObj = object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    try {
                        val thisObject = param.thisObject ?: return
                        val msgView = moe.ono.reflex.FieldUtils.create(thisObject)
                            .fieldType(View::class.java)
                            .firstValue<View>(thisObject) ?: return
                        val aioMsgItem = moe.ono.reflex.FieldUtils.create(thisObject)
                            .fieldType(moe.ono.reflex.ClassUtils.findClass("com.tencent.mobileqq.aio.msg.AIOMsgItem"))
                            .firstValue<Any>(thisObject) ?: return
                        val msgRecord: Any? = moe.ono.reflex.MethodUtils.create(aioMsgItem.javaClass)
                            .methodName("getMsgRecord")
                            .callFirst<Any>(aioMsgItem)
                        val rec = msgRecord as? com.tencent.qqnt.kernel.nativeinterface.MsgRecord ?: return
                        onMessageView(msgView, rec)
                    } catch (t: Throwable) {
                        Logger.e("[TGStyle] msg metadata failed: $t")
                    }
                }
            }
            var n = 0
            for (name in arrayOf("handleUIState", "onMsgViewUpdate", "update")) {
                try { XposedBridge.hookAllMethods(cls, name, hookObj); n++ } catch (t: Throwable) { }
            }
            Logger.i("[TGStyle] msg hook installed on $n names")
        } catch (t: Throwable) {
            Logger.e("[TGStyle] registerMsgListener failed: $t")
        }
    }

    private fun onMessageView(msgView: View, rec: com.tencent.qqnt.kernel.nativeinterface.MsgRecord) {
        try {
            val isOut = rec.senderUin == currentUin && currentUin != 0L
            val m = TgMsg(isOut, rec.senderUin, rec.msgTime.toInt(), rec.msgSeq)
            itemMeta[msgView] = m
            itemDone.remove(msgView)
            synchronized(ordered) {
                ordered.removeAll { it.first === msgView }
                ordered.add(msgView to m)
            }
            Logger.i("[TGStyle] meta out=$isOut t=${rec.msgTime} seq=${rec.msgSeq}")
            styleChatItem(msgView)
            // 昵称/等级/时间子视图由子组件稍后 bind，首帧时文本可能还没到；补一次延迟样式
            msgView.postDelayed({
                try { styleChatItem(msgView) } catch (t: Throwable) { }
            }, 350L)
        } catch (t: Throwable) {
            Logger.e("[TGStyle] onMessageView failed: $t")
        }
    }

    /** 相邻消息（列表顺序）的 TgMsg，供 ChatActivity.getView 的分组规则使用。 */
    private fun neighbours(root: View): Pair<TgMsg?, TgMsg?> {
        synchronized(ordered) {
            // 更新回调是逆/乱序的（后绑定的先到）；按 msgSeq 重建真实会话顺序
            val sorted = ordered.sortedBy { it.second.seq }
            val idx = sorted.indexOfFirst { it.first === root }
            if (idx < 0) return null to null
            val prev = sorted.getOrNull(idx - 1)?.second
            val next = sorted.getOrNull(idx + 1)?.second
            return prev to next
        }
    }

    /** 页面底色：向上找 AIORecycleView，铺 Telegram 的纯色 wallpaper（默认主题无图案）。 */
    private fun applyChatBackground(root: View) {
        var p: View? = root.parent as? View
        var hops = 0
        while (p != null && hops < 12) {
            if (p.javaClass.name.contains(Q.AIO_LIST)) {
                if (!wantedBg.containsKey(p)) takeOverBackground(p, TgWallpaperDrawable())
                return
            }
            p = p.parent as? View
            hops++
        }
    }

    /**
     * 一条消息的完整 Telegram 化（ChatMessageCell 的 setMessageObject + onMeasure + draw 的 QQ 适配）。
     * 顺序：页面底色 → 分组判定 → 气泡（TgBubbleDrawable 原样 Path）→ 正文/内距/最大宽 → 昵称行 → 时间 → 头像。
     */
    private fun styleChatItem(root: View) {
        applyChatBackground(root)
        val meta = itemMeta[root] ?: return
        val (prev, next) = neighbours(root)
        val pinnedTop = TgGrouping.pinnedTop(meta, prev)
        val pinnedBottom = TgGrouping.pinnedBottom(meta, next)

        val tv = findDescendant(root) { it.javaClass.name.endsWith(Q.MSG_TEXT) } as? TextView ?: return
        val nick = findDescendant(root) { it.javaClass.name.endsWith(Q.NICK_TEXT) } as? TextView
        val avatar = findDescendant(root) { it.javaClass.name.contains("AvatarContainer") || it.javaClass.name.endsWith("FaceView") }

        // ── 气泡本体：QQ 把 9-patch 画在 AIOMsgTextView 自身 → 直接在该 TextView 上换成 TgBubbleDrawable
        val bubble = TgBubbleDrawable(meta.isOut, pinnedTop, pinnedBottom)
        bubble.setColor(if (meta.isOut) TgPalette.outBubble else TgPalette.inBubble)
        bubble.setTime(formatHHmm(meta.date), if (meta.isOut) TgPalette.outTimeText else TgPalette.inTimeText, pinnedTop || pinnedBottom)
        takeOverBackground(tv, bubble)

        // ── 内距（layoutTextXY）与最大宽（setMessageObject）
        val padX = if (meta.isOut) TgText.PADDING_OUT_X_DP else if (pinnedBottom) TgText.PADDING_IN_X_PINNED_DP else TgText.PADDING_IN_X_DP
        val density = tv.resources.displayMetrics.density
        // 右侧额外留出时间列（TG：时间画在气泡内右下角，文本让位）
        val timeWidth = tdp(46)
        guarded(true)
        try {
            tv.setPadding(tdp(padX), tdp(TgText.PADDING_TOP_DP), tdp(padX) + timeWidth, tdp(TgText.PADDING_BOTTOM_DP))
            // maxWidth = min(screenW, screenH) - dp(80 + (drawAvatar?42:0))
            val dm = tv.resources.displayMetrics
            val maxW = minOf(dm.widthPixels, dm.heightPixels) - tdp(TgText.MAX_WIDTH_MARGIN_NO_AVATAR_DP + if (!meta.isOut) 42 else 0)
            tv.maxWidth = maxW
            tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, TgText.FONT_SIZE_DP.toFloat())
            tv.setTextColor(if (meta.isOut) TgPalette.messageTextOut else TgPalette.messageTextIn)
            tv.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.NORMAL)
            recolorSpans(tv)
        } catch (t: Throwable) {
        } finally { guarded(false) }
        wantedText[tv] = { if (meta.isOut) TgPalette.messageTextOut else TgPalette.messageTextIn }

        // ── 昵称行：仅 !pinnedTop && 群聊 && 接收 才显示（isNeedAuthorName）；TG 不显示任何等级徽章
        if (nick != null) {
            if (meta.isOut || pinnedTop) {
                hideRow(nick)
            } else {
                showRow(nick)
                val col = TgPalette.nameColors[Math.floorMod(meta.senderUin.toInt(), 7)]
                remember(nick, col)
                guarded(true)
                try {
                    nick.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, TgText.NAME_SIZE_DP)
                    nick.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
                    nick.setPadding(0, 0, 0, 0)
                } catch (t: Throwable) {
                } finally { guarded(false) }
                // 同一行里的 LV/等级胶囊（id 为空、宽>100、文字含 LV）→ 隐藏；TG 无此元素
                (nick.parent as? ViewGroup)?.let { row ->
                    for (i in 0 until row.childCount) {
                        val c = row.getChildAt(i)
                        if (c !== nick && c is TextView && idName(c).isNullOrEmpty() && (c.text?.toString()?.contains("LV") == true || c.text?.toString()?.contains("等级") == true)) {
                            hideRow(c)
                        }
                    }
                }
            }
        }

        // ── 等级徽章（LVxx / 等级）在 TG 中不存在；整条消息里凡是正文以外的等级文本都隐藏
        hideLevelBadges(root, tv)

        // ── 头像：发出消息永不显示（needDrawAvatar 硬条件）；接收仅群聊显示，尺寸 dp(42)，x=dp(6)
        if (avatar != null) {
            if (meta.isOut) {
                hideRow(avatar)
            } else {
                showRow(avatar)
                avatar.layoutParams = avatar.layoutParams?.apply { width = tdp(TgText.AVATAR_SIZE_DP); height = tdp(TgText.AVATAR_SIZE_DP) }
                (avatar.parent as? View)?.setPadding(tdp(TgText.AVATAR_X_DP), (avatar.parent as View).paddingTop, (avatar.parent as View).paddingRight, (avatar.parent as View).paddingBottom)
            }
        }

        // ── 时间：QQ 独立居中时间行 → 隐藏；改由 TG 规则在气泡内右下角合成
        findDescendant(root) { it.javaClass.name == Q.TIME_STANDALONE && isChatTime(it as? TextView) }?.let { hideRow(it) }
        hideStandaloneTimeRows(root)

        // ── 分组间距（ChatMessageCell L10215–10232 的净效果）：分组时上下贴紧，未分组底留 ~dp(12)
        val topMargin = if (pinnedTop) 0 else tdp(10)
        val bottomMargin = if (pinnedBottom) tdp(1) else tdp(12)
        (root.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.topMargin = topMargin; lp.bottomMargin = bottomMargin
            root.layoutParams = lp
        }

        // 对齐：发出靠右（TG 发出消息右对齐，右侧留 dp(3)+dp(6) 尾巴区）
    }

    private fun hideLevelBadges(root: View, body: TextView) {
        fun walk(v: View) {
            if (v is TextView && v !== body) hideBadgeIfNeeded(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
    }

    /** 等级徽章（如 LV56 至尊主人）不是消息正文；TG 无此元素，setText 时立即处理，避免晚绑定/复用又显示。 */
    private fun hideBadgeIfNeeded(tv: TextView) {
        val t = tv.text?.toString()?.trim() ?: return
        val isBadge = Regex("^LV\\d+").containsMatchIn(t) || t.contains("等级")
        if (!isBadge) return
        if (idName(tv)?.endsWith("mjv") == true) return // 正文 id，防止把正文误当等级
        hideRow(tv)
        val p = tv.parent as? View
        if (p is ViewGroup && p.javaClass.name.endsWith("FrameLayout")) hideRow(p)
    }

    /** 同一会话里的整点独立时间行（如 21:06）在 TG 中不存在：时间已画进气泡。 */
    private fun hideStandaloneTimeRows(root: View) {
        var list: View? = root
        var hops = 0
        while (list != null && !list.javaClass.name.contains(Q.AIO_LIST) && hops < 12) {
            list = list.parent as? View; hops++
        }
        val container = list as? ViewGroup ?: return
        val pureTime = Regex("^\\d{1,2}:\\d{2}$")
        for (i in 0 until container.childCount) {
            val item = container.getChildAt(i)
            if (item === root || itemMeta.containsKey(item)) continue
            val tv = findDescendant(item) { it is TextView && pureTime.matches(it.text?.toString()?.trim() ?: "") } as? TextView ?: continue
            hideRow(tv)
            (tv.parent as? View)?.let { if (it !== container) hideRow(it) }
        }
    }

    /** 气泡内右下角的时间（drawTimeInternal：timeY = layoutHeight - dp(pinned?7.5f:6.5f) - timeH；timeX = bgWidth - dp(9) - timeW）。 */
    private fun ensureInlineTime(root: View, tv: TextView, meta: TgMsg, pinned: Boolean): TextView? {
        val existing = root.getTag(TAG_TIME_VIEW) as? TextView
        val timeText = formatHHmm(meta.date)
        val t = existing ?: TextView(tv.context).also { t ->
            t.id = View.NO_ID
            t.setTextColor(if (meta.isOut) TgPalette.outTimeText else TgPalette.inTimeText)
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, TgText.TIME_SIZE_DP)
            t.includeFontPadding = false
            // 叠在气泡右下角之上：用 tv 的父容器（FrameLayout/RelativeLayout 均可）做 overlay
            val tvParent = tv.parent as? ViewGroup
            val lp = when (tvParent) {
                is android.widget.FrameLayout -> android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = if (meta.isOut) Gravity.END else Gravity.START }
                is android.widget.LinearLayout -> android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                else -> ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            tvParent?.addView(t, lp)
            root.setTag(TAG_TIME_VIEW, t)
        }
        t.text = timeText
        t.setTextColor(if (meta.isOut) TgPalette.outTimeText else TgPalette.inTimeText)
        val d = tv.resources.displayMetrics.density
        (t.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            // 与文本基线对齐：tg 的 timeY 相对气泡底 -dp(6.5)；这里相对 tv 底部
            lp.bottomMargin = tdp(6.5f); lp.rightMargin = tdp(if (meta.isOut) 8 else 9); lp.leftMargin = tdp(if (meta.isOut) 8 else 9)
            t.layoutParams = lp
        }
        t.bringToFront()
        return t
    }

    private fun formatHHmm(epochSec: Int): String {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = epochSec * 1000L }
        return String.format(java.util.Locale.getDefault(), "%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
    }

    private fun hideRow(v: View) { guarded(true); try { v.visibility = View.GONE } catch (t: Throwable) { } finally { guarded(false) } }
    private fun showRow(v: View) { guarded(true); try { if (v.visibility != View.VISIBLE) v.visibility = View.VISIBLE } catch (t: Throwable) { } finally { guarded(false) } }

    private val CHAT_TIME = Regex("^(\\d{1,2}:\\d{2}(:\\d{2})?|昨天.*|今天.*|星期[一二三四五六日天]|上午.*|下午.*|凌晨.*|中午.*|晚上.*)$")
    private fun isChatTime(tv: TextView?): Boolean {
        val t = tv?.text?.toString()?.trim() ?: return false
        return t.length <= 12 && CHAT_TIME.matches(t)
    }

    /** 正文里的链接（ClickableSpan）→ key_chat_messageLinkIn/Out。 */
    private fun recolorSpans(v: TextView) {
        try {
            val text = v.text as? android.text.Spanned ?: return
            val sp = android.text.Spannable.Factory.getInstance().newSpannable(v.text)
            val link = if (itemMeta[v.parent?.parent ?: v]?.isOut == true) TgPalette.messageLinkOut else TgPalette.messageLinkIn
            for (s in sp.getSpans(0, sp.length, Any::class.java)) {
                if (s is android.text.style.ClickableSpan) {
                    sp.setSpan(android.text.style.ForegroundColorSpan(link), sp.getSpanStart(s), sp.getSpanEnd(s), sp.getSpanFlags(s))
                }
            }
            v.text = sp
        } catch (t: Throwable) {
        }
    }

    /** 节点级 chrome（顶栏 / 输入栏 / 快捷条 / 引用卡）—— 继续走发现路径。 */
    private fun styleAioNode(v: View) {
        val cls = v.javaClass.name
        val id = idName(v)
        when {
            cls == Q.AIO_TITLE -> styleTopBar(v)
            cls.endsWith(Q.INPUT_WRAPPER) -> styleInputSubtree(v)
            cls.endsWith(Q.PANEL_ICONS) -> {
                takeOverBackground(v, ColorDrawable(TgPalette.messagePanelBackground))
                tintIcons(v, TgPalette.messagePanelIcons)
            }
            id == Q.INPUT_ID || id == Q.SEND_ID -> styleInputSubtree(v)
            cls.endsWith(Q.REPLY_CARD) -> styleReplyCard(v)
        }
    }

    /** 顶栏：key_chat_topPanelBackground + title 色 + 成员数 inTimeText（TG 用 action_bar_default_title / chats_message）。 */
    private fun styleTopBar(title: View) {
        takeOverBackground(title, ColorDrawable(TgPalette.topPanelBackground))
        recolorTextTree(title, TgPalette.topPanelTitle)
        findDescendant(title) { idName(it) == Q.MEMBER_COUNT_ID && it is TextView }?.let { c ->
            remember(c as TextView, TgPalette.inTimeText)
        }
        var cur: View? = title
        var hops = 0
        while (cur != null && hops < 4) {
            if (cur.height in 1..420) takeOverBackground(cur, ColorDrawable(TgPalette.topPanelBackground))
            cur = cur.parent as? View
            hops++
        }
    }

    /** 输入栏：key_chat_messagePanelBackground；输入框 hint 色；发送键 = SendButton：dp(38) 圆角 dp(19)，色 key_chat_messagePanelSend。 */
    private fun styleInputSubtree(root: View) {
        val edit = findDescendant(root) { it is android.widget.EditText && idName(it) == Q.INPUT_ID } as? android.widget.EditText
            ?: root as? android.widget.EditText
        if (edit != null) {
            takeOverBackground(edit, roundedRect(TgPalette.inBubble, 18f))
            guarded(true)
            try {
                edit.hint = "Message"
                edit.setTextColor(TgPalette.messageTextIn)
                edit.setHintTextColor(TgPalette.messagePanelHint)
            } catch (t: Throwable) {
            } finally { guarded(false) }
            wantedText[edit] = { TgPalette.messageTextIn }
        }
        val send: View? = findDescendant(root) { idName(it) == Q.SEND_ID }
        if (send is TextView) {
            // TG SendButton：dp(38)×dp(38)，圆角 dp(19)，背景 #229AF0，图标白色 —— QQ 这里是文字「发送」，按 TG 尺寸裁成圆
            takeOverBackground(send, roundedRect(TgPalette.messagePanelSend, TgText.SEND_BUTTON_RADIUS_DP))
            remember(send, 0xFFFFFFFF.toInt())
            send.layoutParams = send.layoutParams?.apply { width = tdp(TgText.SEND_BUTTON_DP); height = tdp(TgText.SEND_BUTTON_DP) }
            send.setPadding(0, 0, 0, 0)
            send.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        (findDescendant(root) { it.javaClass.name.endsWith(Q.INPUT_WRAPPER) } ?: root).let { wrapper ->
            takeOverBackground(wrapper, ColorDrawable(TgPalette.messagePanelBackground))
            if (wrapper is ViewGroup) {
                for (i in 0 until wrapper.childCount) {
                    val c = wrapper.getChildAt(i)
                    if (c is ViewGroup && c !== edit && c !== send && findDescendant(c) { it === edit || it === send } == null) {
                        takeOverBackground(c, ColorDrawable(TgPalette.messagePanelBackground))
                    }
                }
            }
        }
    }

    /** 引用卡：key_chat_inReplyLine/outReplyLine 左竖条，名字 inReplyNameText。 */
    private fun styleReplyCard(v: View) {
        val isOut = itemMeta[v.parent?.parent?.parent ?: v]?.isOut == true
        takeOverBackground(v, ReplyCardDrawable(v.resources.displayMetrics.density, if (isOut) TgPalette.outReplyLine else TgPalette.inReplyLine, if (isOut) TgPalette.outBubble else TgPalette.inBubble))
        if (v is ViewGroup) styleReplyTexts(v)
    }

    private fun styleReplyTexts(v: View) {
        val cls = v.javaClass.name
        when {
            cls.endsWith("MosaicTextView") && v is TextView -> remember(v, TgPalette.inReplyNameText)
            cls.endsWith("QUIBlendTextView") && v is TextView -> remember(v, TgPalette.inTimeText)
            cls.endsWith(Q.MSG_TEXT) && v is TextView -> { remember(v, TgPalette.inTimeText); takeOverBackground(v, null) }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) styleReplyTexts(v.getChildAt(i))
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

    private fun roundedRect(color: Int, radiusDp: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = tdpf(radiusDp)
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

    /** Telegram 默认 wallpaper：纯色（key_chat_wallpaper），无图案。每帧读色板以跟随日夜。 */
    private class TgWallpaperDrawable : Drawable() {
        private val p = android.graphics.Paint()
        override fun draw(canvas: Canvas) {
            p.color = TgPalette.wallpaper
            canvas.drawRect(bounds, p)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    /** 引用卡背景：气泡同色圆角 + 左侧 dp(2) 竖条（TG 用 ReplyExtraLine，宽度 dp(2)）。 */
    private class ReplyCardDrawable(private val d: Float, private val line: Int, private val bg: Int) : Drawable() {
        private val base = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val bar = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            base.color = bg; bar.color = line
            val b = bounds
            canvas.drawRoundRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), 6 * d, 6 * d, base)
            canvas.drawRect(b.left.toFloat(), b.top.toFloat() + 4 * d, b.left + 2 * d, b.bottom.toFloat() - 4 * d, bar)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val TAG_TIME_VIEW = 0x7f0f0001
    }
}
