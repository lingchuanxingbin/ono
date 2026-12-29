package moe.ono.hooks.item.beautify

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Telegram Android 聊天页真实实现（照搬，不估算）。
 *
 * 来源：DrKLO/Telegram master（GPL-2.0+），逐行对照：
 *  - 气泡 Path：TMessagesProj/src/main/java/org/telegram/ui/ActionBar/MessageDrawable.java
 *      draw() L589–658（rad/nearRad/smallRad/padding）、generatePath() L707–835（发出/接收尾巴与角）
 *  - 圆角默认值：messenger/SharedConfig.java L320  bubbleRadius = 17
 *  - 字号：ui/ActionBar/Theme.java L7780 chat_msgTextPaint = dp(SharedConfig.fontSize)=dp(16)；
 *      L7783–7784 name = dp((2*16+10)/3)=dp(14) bold；L8153 time = dp(12)
 *  - 调色板：assets/bluebubbles.attheme（浅）/ night.attheme（深），键名→ARGB 见 [TgPalette]
 *  - 昵称 7 色：Theme.java keys_avatar_nameInMessage + ThemeColors.java L184–190 / night.attheme
 *  - 分组：ChatActivity.java getView L39354–39459  pinnedBottom = next.isOutOwner()==msg.isOutOwner && |next.date-msg.date|<=5*60
 *  - 时间位置：ChatMessageCell.drawTimeInternal L21980 timeY = layoutHeight - dp(pinned?7.5f:6.5f) - timeH；onLayout L12342/12368 timeX
 *  - 内边距：ChatMessageCell.layoutTextXY L13822–13847  发出 dp(11)；接收 dp(17)(有尾巴)/dp(11)(pinnedBottom)；顶 dp(8)；底 dp(11.5)
 *  - 头像：ChatMessageCell L24434–24443 needDrawAvatar —— 发出消息永不显示头像；接收仅群聊；尺寸 dp(42)，x=dp(6)，气泡左偏 dp(48)
 *  - 发送键：ChatActivityEnterView.SendButton —— dp(38)×dp(38) 圆角 dp(19)，色 key_chat_messagePanelSend=#229AF0
 *
 * 本文件只做"Telegram 原样"的部分；QQ 宿主的结构适配（哪个 View 是气泡/昵称/头像、如何拿到 MsgRecord）
 * 全在 TgStyleItem 里，便于审计哪些是原样、哪些是适配。
 */
private val dpFactor get() = android.content.res.Resources.getSystem().displayMetrics.density
/** Telegram 的 AndroidUtilities.dp：density*value 向上取整为 int（TG 内部如此）。 */
internal fun tdp(v: Float): Int = if (v == 0f) 0 else ceil((dpFactor * v).toDouble()).toInt()
internal fun tdp(v: Int): Int = tdp(v.toFloat())
/** 浮点版：generatePath 里 dp(2.6f)/dp(8) 等参与 float 运算时用。 */
internal fun tdpf(v: Float): Float = dpFactor * v

// ───────────────────────── 调色板（.attheme 原值） ─────────────────────────

internal object TgPalette {
    var dark = false

    // ChatMessageCell 使用的键；浅色取 bluebubbles.attheme（即 Telegram 默认 "Blue" 浅色主题），深色取 night.attheme
    var inBubble = 0; var outBubble = 0
    var inBubbleSelected = 0; var outBubbleSelected = 0
    var inBubbleShadow = 0; var outBubbleShadow = 0
    var messageTextIn = 0; var messageTextOut = 0
    var inTimeText = 0; var outTimeText = 0
    var inReplyLine = 0; var outReplyLine = 0
    var inReplyNameText = 0; var outReplyNameText = 0
    var messageLinkIn = 0; var messageLinkOut = 0
    var wallpaper = 0
    var topPanelBackground = 0; var topPanelTitle = 0; var topPanelLine = 0
    var actionBarDefault = 0; var actionBarDefaultTitle = 0
    var messagePanelBackground = 0; var messagePanelHint = 0; var messagePanelSend = 0
    var messagePanelIcons = 0
    var inForwardedNameText = 0; var outForwardedNameText = 0
    var inViews = 0; var outViews = 0

    /** keys_avatar_nameInMessage[Red, Orange, Violet, Green, Cyan, Blue, Pink] */
    var nameColors = IntArray(7)

    fun apply(dark: Boolean) {
        this.dark = dark
        if (!dark) {
            // bluebubbles.attheme / ThemeColors.createDefaultColors() 浅色
            inBubble = 0xFFFFFFFF.toInt(); outBubble = 0xFFE6F2FC.toInt()
            inBubbleSelected = 0xFFE8F5FC.toInt(); outBubbleSelected = 0xFFD6F2FF.toInt()
            inBubbleShadow = 0x001D3753; outBubbleShadow = 0x0001304A
            messageTextIn = 0xFF000000.toInt(); messageTextOut = 0xFF000000.toInt()
            inTimeText = 0xFFA1AAB3.toInt(); outTimeText = 0xFFF78CAABD.toInt()
            inReplyLine = 0xFF3E91E0.toInt(); outReplyLine = 0xFFFFFFFF.toInt()
            inReplyNameText = 0xFF3186DF.toInt(); outReplyNameText = 0xFFFFFFFF.toInt()
            messageLinkIn = 0xFF127ACA.toInt(); messageLinkOut = 0xFFFFFFFF.toInt()
            wallpaper = 0xFF5390D1.toInt()
            topPanelBackground = 0xFFFFFFFF.toInt(); topPanelTitle = 0xFF4196E5.toInt(); topPanelLine = 0xEA47A1FE.toInt()
            actionBarDefault = 0xFFFFFFFF.toInt(); actionBarDefaultTitle = 0xFF333333.toInt()
            messagePanelBackground = 0xFFFFFFFF.toInt(); messagePanelHint = 0xFF999999.toInt(); messagePanelSend = 0xFF229AF0.toInt()
            messagePanelIcons = 0xFF999999.toInt()
            inForwardedNameText = 0xFF3083DA.toInt(); outForwardedNameText = 0xFFFFFFFF.toInt()
            inViews = 0xEF9DA0A3.toInt(); outViews = 0xFFFFFFFF.toInt()
            nameColors = intArrayOf(0xFFCC5049.toInt(), 0xFFD67722.toInt(), 0xFF806DCF.toInt(), 0xFF40A920.toInt(), 0xFF2FA3C9.toInt(), 0xFF208DD6.toInt(), 0xFFD26895.toInt())
        } else {
            // night.attheme
            inBubble = 0xFF1F2123.toInt(); outBubble = 0xFF366CAF.toInt()
            inBubbleSelected = 0xFF314A61.toInt(); outBubbleSelected = 0xFF4B7DAF.toInt()
            inBubbleShadow = 0x32000000; outBubbleShadow = 0x32000000
            messageTextIn = 0xFFFAFAFA.toInt(); messageTextOut = 0xFFFAFAFA.toInt()
            inTimeText = 0xFF7D7F81.toInt(); outTimeText = 0xFF94D3F6.toInt()
            inReplyLine = 0xFF79C4FC.toInt(); outReplyLine = 0xFF7ECEFF.toInt()
            inReplyNameText = 0xFF79C4FC.toInt(); outReplyNameText = 0xFF9FD9FF.toInt()
            messageLinkIn = 0xFF79C4FC.toInt(); messageLinkOut = 0xFFAEDFFF.toInt()
            wallpaper = 0xFF0F0F10.toInt()
            topPanelBackground = 0xFF1A1A1B.toInt(); topPanelTitle = 0xFF60AFF4.toInt(); topPanelLine = 0xFF5BA3E3.toInt()
            actionBarDefault = 0xFF232326.toInt(); actionBarDefaultTitle = 0xFFFFFFFF.toInt()
            messagePanelBackground = 0xFF1E1E1F.toInt(); messagePanelHint = 0x64FFFFFF; messagePanelSend = 0xFF229AF0.toInt()
            messagePanelIcons = 0x64FFFFFF
            inForwardedNameText = 0xFF77BCFC.toInt(); outForwardedNameText = 0xFFACDDFF.toInt()
            inViews = 0xFF787C80.toInt(); outViews = 0xFF8FBCDF.toInt()
            nameColors = intArrayOf(0xFFE88878.toInt(), 0xFFE8AB5A.toInt(), 0xFF8C8DEA.toInt(), 0xFF7DD071.toInt(), 0xFF53CCC6.toInt(), 0xFF5CADEA.toInt(), 0xFFE8749A.toInt())
        }
    }
}

// ───────────────────────── 气泡 Path（MessageDrawable 原样） ─────────────────────────

/**
 * 照搬 MessageDrawable.draw()/generatePath()（TYPE_TEXT，非 media）。
 * 参数语义与 TG 一致：[isOut] 发出；[topNear]/[bottomNear] 即 drawPinnedTop/drawPinnedBottom。
 */
internal class TgBubbleDrawable(private val isOut: Boolean, private var topNear: Boolean, private var bottomNear: Boolean) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.DEFAULT
        textAlign = Paint.Align.RIGHT
    }
    private val path = Path()
    private val rect = RectF()
    private var color = 0
    private var lastKey = ""
    private var timeText: String? = null
    private var timeColor = 0
    private var timePinned = false

    /** MessageDrawable.draw() L605–622 */
    private fun radii(bounds: Rect): Triple<Int, Int, Int> {
        val padding = tdp(2)
        val rad = tdp(BUBBLE_RADIUS_DP)
        val nearRad = tdp(minOf(6, BUBBLE_RADIUS_DP))
        var r = rad
        val heightHalf = (bounds.height() - padding) shr 1
        if (r > heightHalf) r = heightHalf
        return Triple(r, nearRad, padding)
    }

    fun setColor(c: Int) { color = c }

    /** TG 把时间画在气泡内右下角（drawTimeInternal）：timeY=底-dp(pinned?7.5:6.5)-timeH，timeX=右-dp(9)-timeW。 */
    fun setTime(text: String?, color: Int, pinned: Boolean) {
        timeText = text; timeColor = color; timePinned = pinned
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val (rad, nearRad, padding) = radii(b)
        paint.color = color
        paint.style = Paint.Style.FILL
        path.rewind()
        generatePath(path, b, padding, rad, tdp(6), nearRad)
        canvas.drawPath(path, paint)
        val t = timeText
        if (!t.isNullOrEmpty()) {
            timePaint.color = timeColor
            timePaint.textSize = tdpf(TgText.TIME_SIZE_DP.toFloat())
            val fm = timePaint.fontMetrics
            val baseline = b.bottom - padding - tdpf(if (timePinned) 7.5f else 6.5f) - fm.descent
            val x = (b.right - padding - tdp(9)).toFloat()
            canvas.drawText(t, x, baseline, timePaint)
        }
    }

    /** MessageDrawable.generatePath() L707–835，仅保留 TYPE_TEXT 分支（去掉 media / preview / cache）。 */
    private fun generatePath(path: Path, b: Rect, padding: Int, rad: Int, smallRad: Int, nearRad: Int) {
        val top = b.top
        val drawFullBottom = true
        val drawFullTop = true
        if (isOut) {
            // LEFT-BOTTOM <- RIGHT-BOTTOM
            if (drawFullBottom) {
                val radToUse = rad
                path.moveTo(b.right - tdpf(2.6f), (b.bottom - padding).toFloat())
                path.lineTo((b.left + padding + radToUse).toFloat(), (b.bottom - padding).toFloat())
                rect.set((b.left + padding).toFloat(), (b.bottom - padding - radToUse * 2).toFloat(), (b.left + padding + radToUse * 2).toFloat(), (b.bottom - padding).toFloat())
                path.arcTo(rect, 90f, 90f, false)
            } else {
                path.moveTo((b.right - tdp(8)).toFloat(), (top).toFloat())
                path.lineTo((b.left + padding).toFloat(), (top).toFloat())
            }
            if (drawFullTop) {
                // LEFT-BOTTOM -> LEFT-TOP
                path.lineTo((b.left + padding).toFloat(), (b.top + padding + rad).toFloat())
                rect.set((b.left + padding).toFloat(), (b.top + padding).toFloat(), (b.left + padding + rad * 2).toFloat(), (b.top + padding + rad * 2).toFloat())
                path.arcTo(rect, 180f, 90f, false)
                // LEFT-TOP -> RIGHT-TOP
                val radToUse = if (topNear) nearRad else rad
                path.lineTo((b.right - tdp(8) - radToUse).toFloat(), (b.top + padding).toFloat())
                rect.set((b.right - tdp(8) - radToUse * 2).toFloat(), (b.top + padding).toFloat(), (b.right - tdp(8)).toFloat(), (b.top + padding + radToUse * 2).toFloat())
                path.arcTo(rect, 270f, 90f, false)
            } else {
                path.lineTo((b.left + padding).toFloat(), (top - tdp(2)).toFloat())
                path.lineTo((b.right - tdp(8)).toFloat(), (top - tdp(2)).toFloat())
            }
            // RIGHT-TOP -> RIGHT-BOTTOM，带 83° 弧尾巴
            if (drawFullBottom) {
                val radToUse = if (bottomNear) nearRad else rad
                path.lineTo((b.right - tdp(8)).toFloat(), (b.bottom - padding - smallRad - tdp(3)).toFloat())
                rect.set((b.right - tdp(8)).toFloat(), (b.bottom - padding - smallRad * 2 - tdp(9)).toFloat(), (b.right - tdp(7) + smallRad * 2).toFloat(), (b.bottom - padding - tdp(1)).toFloat())
                path.arcTo(rect, 180f, -83f, false)
            } else {
                path.lineTo((b.right - tdp(8)).toFloat(), (top).toFloat())
            }
        } else {
            // 接收：镜像
            if (drawFullBottom) {
                val radToUse = rad
                path.moveTo(b.left + tdpf(2.6f), (b.bottom - padding).toFloat())
                path.lineTo((b.right - padding - radToUse).toFloat(), (b.bottom - padding).toFloat())
                rect.set((b.right - padding - radToUse * 2).toFloat(), (b.bottom - padding - radToUse * 2).toFloat(), (b.right - padding).toFloat(), (b.bottom - padding).toFloat())
                path.arcTo(rect, 90f, -90f, false)
            } else {
                path.moveTo((b.left + tdp(8)).toFloat(), (top).toFloat())
                path.lineTo((b.right - padding).toFloat(), (top).toFloat())
            }
            if (drawFullTop) {
                path.lineTo((b.right - padding).toFloat(), (b.top + padding + rad).toFloat())
                rect.set((b.right - padding - rad * 2).toFloat(), (b.top + padding).toFloat(), (b.right - padding).toFloat(), (b.top + padding + rad * 2).toFloat())
                path.arcTo(rect, 0f, -90f, false)
                val radToUse = if (topNear) nearRad else rad
                path.lineTo((b.left + padding + radToUse).toFloat(), (b.top + padding).toFloat())
                rect.set((b.left + padding).toFloat(), (b.top + padding).toFloat(), (b.left + padding + radToUse * 2).toFloat(), (b.top + padding + radToUse * 2).toFloat())
                path.arcTo(rect, 270f, 90f, false)
            } else {
                path.lineTo((b.right - padding).toFloat(), (top - tdp(2)).toFloat())
                path.lineTo((b.left + tdp(8)).toFloat(), (top - tdp(2)).toFloat())
            }
            if (drawFullBottom) {
                path.lineTo((b.left + tdp(8)).toFloat(), (b.bottom - padding - smallRad - tdp(3)).toFloat())
                rect.set((b.left + tdp(7) - smallRad * 2).toFloat(), (b.bottom - padding - smallRad * 2 - tdp(9)).toFloat(), (b.left + tdp(8)).toFloat(), (b.bottom - padding - tdp(1)).toFloat())
                path.arcTo(rect, 0f, 83f, false)
            } else {
                path.lineTo((b.left + tdp(8)).toFloat(), (top).toFloat())
            }
        }
        path.close()
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** SharedConfig.bubbleRadius 默认 17 */
        const val BUBBLE_RADIUS_DP = 17
    }
}

// ───────────────────────── 分组 / 头像 / 时间 规则（ChatActivity / ChatMessageCell 原样） ─────────────────────────

/** 一条消息的 Telegram 语义所需字段（由 QQ MsgRecord 映射而来）。 */
internal class TgMsg(val isOut: Boolean, val senderUin: Long, val date: Int /* 秒 */, val seq: Long = 0L)

internal object TgGrouping {
    /**
     * ChatActivity.java getView：
     *   pinnedBottom = nextMsg.isOutOwner()==msg.isOutOwner() && |nextMsg.date - msg.date| <= 5*60
     *   （群聊还要求同 from；私聊因 from 固定而省略）
     * pinnedTop 为镜像（与 prev 比较）。
     */
    const val GROUP_TIME_THRESHOLD_SEC = 5 * 60

    fun pinnedBottom(cur: TgMsg, next: TgMsg?): Boolean {
        if (next == null) return false
        return next.isOut == cur.isOut && abs(next.date - cur.date) <= GROUP_TIME_THRESHOLD_SEC &&
            (cur.isOut || next.senderUin == cur.senderUin)
    }

    fun pinnedTop(cur: TgMsg, prev: TgMsg?): Boolean = pinnedBottom(cur, prev)
}

// ───────────────────────── 文本度量常量（Theme.java 原值） ─────────────────────────

internal object TgText {
    const val FONT_SIZE_DP = 16          // SharedConfig.fontSize 默认 16
    const val NAME_SIZE_DP = 14f         // (2*16+10)/3
    const val TIME_SIZE_DP = 12f
    const val PADDING_OUT_X_DP = 11      // layoutTextXY：发出左内距
    const val PADDING_IN_X_DP = 17       // 接收有尾巴
    const val PADDING_IN_X_PINNED_DP = 11
    const val PADDING_TOP_DP = 8
    const val PADDING_BOTTOM_DP = 11.5f  // totalHeight = textHeight + dp(19.5f) ⇒ 底 11.5
    const val AVATAR_SIZE_DP = 42
    const val AVATAR_X_DP = 6
    const val BUBBLE_LEFT_IN_DP = 48f + 3f + 6f   // drawBackgroundInternal：dp(48)+dp(3)+dp(6 尾巴区)
    const val BUBBLE_RIGHT_OUT_INSET_DP = 3f + 6f
    const val MAX_WIDTH_MARGIN_NO_AVATAR_DP = 80
    const val MAX_WIDTH_MARGIN_AVATAR_DP = 122
    const val NAME_HEIGHT_EXTRA_DP = 5   // getNameHeight = dp(5) + namePaint.textSize
    const val SEND_BUTTON_DP = 38
    const val SEND_BUTTON_RADIUS_DP = 19f
}
