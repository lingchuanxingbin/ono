package moe.ono.ui.kit

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.method.LinkMovementMethod
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import moe.ono.R
import moe.ono.ui.theme.OnoPalette
import moe.ono.ui.theme.OnoTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

/**
 * Taffy design kit: plain Android views with explicit colors, so host Material
 * defaults (purple buttons, white dialogs, stock switches) cannot leak in.
 */
object TaffyUi {
    fun dp(context: Context, value: Int): Int =
        min(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt(), Int.MAX_VALUE).let { kotlin.math.max(0, it) }

    fun dpF(context: Context, value: Float): Float =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics
        )

    fun rounded(
        context: Context,
        fill: Int,
        radiusDp: Float,
        strokeDp: Float = 0f,
        strokeColor: Int = Color.TRANSPARENT
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fill)
        cornerRadius = dpF(context, radiusDp)
        if (strokeDp > 0f) setStroke(dp(context, strokeDp.toInt().coerceAtLeast(1)), strokeColor)
    }

    fun gradient(
        context: Context,
        start: Int,
        end: Int,
        radiusDp: Float
    ): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(start, end)
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dpF(context, radiusDp)
    }

    fun ripple(
        context: Context,
        fill: Int,
        pressed: Int,
        radiusDp: Float
    ): Drawable = RippleDrawable(
        ColorStateList.valueOf(pressed),
        rounded(context, fill, radiusDp),
        rounded(context, Color.WHITE, radiusDp)
    )

    fun text(
        context: Context,
        value: String,
        sp: Float,
        color: Int,
        bold: Boolean = false
    ): TextView = TextView(context).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        includeFontPadding = false
        typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
    }

    fun boundedColumn(context: Context, maxWidthDp: Int): LinearLayout {
        val maxPx = dp(context, maxWidthDp)
        return object : LinearLayout(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                var widthSpec = widthMeasureSpec
                if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) {
                    widthSpec = MeasureSpec.makeMeasureSpec(
                        min(MeasureSpec.getSize(widthSpec), maxPx),
                        MeasureSpec.getMode(widthSpec)
                    )
                }
                super.onMeasure(widthSpec, heightMeasureSpec)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
        }
    }

    fun card(context: Context, palette: OnoPalette): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(context, palette.surface, 20f, 1f, palette.border)
            setPadding(dp(context, 6), dp(context, 6), dp(context, 6), dp(context, 6))
        }

    fun sectionTitle(context: Context, palette: OnoPalette, title: String): TextView =
        text(context, title, 13f, palette.textSecondary, bold = true).apply {
            letterSpacing = 0.06f
        }

    fun divider(context: Context, palette: OnoPalette): View =
        View(context).apply {
            setBackgroundColor(palette.divider)
        }

    fun addSection(
        column: LinearLayout,
        context: Context,
        palette: OnoPalette,
        title: String
    ): LinearLayout {
        val heading = sectionTitle(context, palette, title)
        column.addView(heading, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(context, 22)
            bottomMargin = dp(context, 9)
            leftMargin = dp(context, 4)
        })
        val card = card(context, palette)
        column.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return card
    }

    private fun maybeDivider(card: LinearLayout, context: Context, palette: OnoPalette) {
        if (card.childCount > 0) {
            card.addView(divider(context, palette), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(context, 1)
            ).apply {
                leftMargin = dp(context, 12)
                rightMargin = dp(context, 12)
            })
        }
    }

    private data class RowSlots(
        val row: LinearLayout,
        val labels: LinearLayout,
        val tail: LinearLayout
    )

    private fun rowSlots(
        context: Context,
        palette: OnoPalette,
        @DrawableRes iconRes: Int?
    ): RowSlots {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(context, 56)
            setPadding(dp(context, 12), dp(context, 9), dp(context, 12), dp(context, 9))
        }
        if (iconRes != null) {
            row.addView(ImageView(context).apply {
                setImageResource(iconRes)
                imageTintList = ColorStateList.valueOf(palette.iconTint)
                background = rounded(context, palette.accentSoft, 12f)
                setPadding(dp(context, 8), dp(context, 8), dp(context, 8), dp(context, 8))
                layoutParams = LinearLayout.LayoutParams(dp(context, 38), dp(context, 38)).apply {
                    rightMargin = dp(context, 12)
                }
            })
        }
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(labels)
        val tail = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        row.addView(tail)
        return RowSlots(row, labels, tail)
    }

    fun addRow(
        card: LinearLayout,
        context: Context,
        palette: OnoPalette,
        title: String,
        summary: String? = null,
        @DrawableRes iconRes: Int? = null,
        trailing: String? = null,
        trailingColor: Int = palette.textSecondary,
        onClick: (() -> Unit)? = null
    ): LinearLayout {
        maybeDivider(card, context, palette)
        val slots = rowSlots(context, palette, iconRes)
        slots.labels.addView(text(context, title, 15f, palette.textPrimary, bold = true))
        if (!summary.isNullOrBlank()) {
            slots.labels.addView(text(context, summary, 12f, palette.textSecondary).apply {
                setLineSpacing(dpF(context, 2f), 1.08f)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 4) })
        }
        if (!trailing.isNullOrBlank()) {
            slots.tail.addView(text(
                context,
                trailing,
                if (trailing == "›") 22f else 13f,
                trailingColor,
                bold = trailing == "›"
            ).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(context, 10), dp(context, 4), dp(context, 2), dp(context, 4))
            })
        }
        if (onClick != null) {
            slots.row.background = ripple(context, Color.TRANSPARENT, palette.surfacePressed, 14f)
            slots.row.setOnClickListener { onClick() }
        }
        card.addView(slots.row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return slots.row
    }

    fun addToggleRow(
        card: LinearLayout,
        context: Context,
        palette: OnoPalette,
        title: String,
        summary: String? = null,
        checked: Boolean,
        @DrawableRes iconRes: Int? = null,
        onChange: (Boolean) -> Unit
    ): LinearLayout {
        maybeDivider(card, context, palette)
        val slots = rowSlots(context, palette, iconRes)
        slots.labels.addView(text(context, title, 15f, palette.textPrimary, bold = true))
        if (!summary.isNullOrBlank()) {
            slots.labels.addView(text(context, summary, 12f, palette.textSecondary).apply {
                setLineSpacing(dpF(context, 2f), 1.08f)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 4) })
        }
        var state = checked
        val pill = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            includeFontPadding = false
            gravity = Gravity.CENTER
            setPadding(dp(context, 11), dp(context, 5), dp(context, 11), dp(context, 5))
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        slots.tail.addView(pill)
        fun render() {
            pill.text = if (state) "已开启" else "关闭"
            pill.setTextColor(if (state) palette.accentStrong else palette.textSecondary)
            pill.background = rounded(
                context,
                if (state) palette.accentSoft else palette.surfaceSubtle,
                14f
            )
            pill.contentDescription = "$title，${pill.text}"
        }
        slots.row.setOnClickListener {
            val target = !state
            state = target
            render()
            onChange(target)
        }
        slots.row.background = ripple(context, Color.TRANSPARENT, palette.surfacePressed, 14f)
        render()
        card.addView(slots.row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return slots.row
    }

    fun circleImage(
        context: Context,
        @DrawableRes res: Int,
        sizeDp: Int
    ): ImageView = ImageView(context).apply {
        setImageResource(res)
        scaleType = ImageView.ScaleType.CENTER_CROP
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, view.width / 2f)
            }
        }
        layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
    }

    fun hero(
        context: Context,
        palette: OnoPalette,
        title: String,
        subtitle: String? = null,
        badge: String? = null,
        avatar: Boolean = false,
        showBack: Boolean = false,
        onBack: (() -> Unit)? = null
    ): LinearLayout {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = gradient(context, palette.heroStart, palette.heroEnd, 24f)
            setPadding(dp(context, 18), dp(context, 16), dp(context, 18), dp(context, 18))
        }
        if (showBack && onBack != null) {
            val back = text(context, "‹ 返回", 14f, palette.heroText, bold = true).apply {
                setPadding(dp(context, 10), dp(context, 6), dp(context, 12), dp(context, 6))
                background = rounded(context, Color.argb(36, 255, 255, 255), 15f)
                setOnClickListener { onBack() }
            }
            root.addView(back)
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (avatar) {
            body.addView(circleImage(context, R.drawable.taffy_face, 62), LinearLayout.LayoutParams(
                dp(context, 62), dp(context, 62)
            ).apply { rightMargin = dp(context, 14) })
        }
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        if (!badge.isNullOrBlank()) {
            labels.addView(text(context, badge, 11f, palette.heroText, bold = true).apply {
                alpha = 0.84f
                letterSpacing = 0.04f
            })
        }
        labels.addView(text(context, title, 23f, palette.heroText, bold = true).apply {
            setLineSpacing(dpF(context, 2f), 1.05f)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = if (badge.isNullOrBlank()) 0 else dp(context, 5) })
        if (!subtitle.isNullOrBlank()) {
            labels.addView(text(context, subtitle, 12.5f, palette.heroText).apply {
                alpha = 0.86f
                setLineSpacing(dpF(context, 2f), 1.1f)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 5) })
        }
        body.addView(labels)
        root.addView(body, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { if (showBack) topMargin = dp(context, 12) })
        return root
    }

    fun footer(context: Context, palette: OnoPalette, text: String): TextView =
        this.text(context, text, 11f, palette.textTertiary).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }

    // ── Dialogs ────────────────────────────────────────────────────────────

    private fun showCardDialog(activity: Activity, palette: OnoPalette, card: LinearLayout): Dialog {
        val dialog = Dialog(activity)
        dialog.setContentView(card)
        val metrics = activity.resources.displayMetrics
        val width = min((metrics.widthPixels * 0.88f).toInt(), dp(activity, 400))
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.window?.setDimAmount(if (palette.dark) 0.62f else 0.38f)
        dialog.setCanceledOnTouchOutside(true)
        dialog.show()
        return dialog
    }

    private fun dialogCard(activity: Activity, palette: OnoPalette): LinearLayout =
        LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(activity, palette.dialogSurface, 24f, 1f, palette.border)
            setPadding(dp(activity, 20), dp(activity, 21), dp(activity, 20), dp(activity, 17))
        }

    private fun dialogButton(
        activity: Activity,
        palette: OnoPalette,
        label: String,
        primary: Boolean
    ): TextView = text(
        activity,
        label,
        14f,
        if (primary) palette.onAccent else palette.textPrimary,
        bold = true
    ).apply {
        gravity = Gravity.CENTER
        setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12))
        background = ripple(
            activity,
            if (primary) palette.accentStrong else palette.surfaceSubtle,
            if (primary) palette.accent else palette.surfacePressed,
            16f
        )
    }

    fun sugarFortune(): Pair<Int, String> {
        val day = SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(Date())
        val seed = day.toLongOrNull() ?: 0L
        val sugar = 60 + ((seed * 7 + 13) % 41).toInt()
        val message = when {
            sugar >= 95 -> "甜度修炼满级：今天适合把喜欢的东西都贴贴一遍 🍬"
            sugar >= 85 -> "甜度超标：宜喝奶茶、看塔菲、给群友发糖。"
            sugar >= 70 -> "糖分充足：普通的好日子，也值得被记录。"
            else -> "糖分待补充：先吃一颗糖，再继续冲浪。"
        }
        return sugar to message
    }

    fun showSugarSign(activity: Activity, palette: OnoPalette = OnoTokens.palette(activity)) {
        val card = dialogCard(activity, palette)
        val avatar = circleImage(activity, R.drawable.taffy_face, 76)
        card.addView(avatar, LinearLayout.LayoutParams(
            dp(activity, 76), dp(activity, 76)
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(activity, 12)
        })
        card.addView(text(activity, "今日糖分签", 20f, palette.textPrimary, bold = true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        val (sugar, message) = sugarFortune()
        card.addView(text(activity, "甜度 $sugar%", 30f, palette.accentStrong, bold = true).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(activity, 8) })
        card.addView(text(activity, message, 14f, palette.textSecondary).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setLineSpacing(dpF(activity, 3f), 1.15f)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(activity, 10)
            bottomMargin = dp(activity, 18)
        })
        lateinit var dialog: Dialog
        val accept = dialogButton(activity, palette, "收下糖分", true)
        accept.setOnClickListener { dialog.dismiss() }
        card.addView(accept, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        dialog = showCardDialog(activity, palette, card)
    }

    fun confirm(
        activity: Activity,
        palette: OnoPalette,
        title: String,
        message: String,
        positive: String,
        negative: String = "取消",
        onConfirm: () -> Unit
    ) {
        val card = dialogCard(activity, palette)
        card.addView(text(activity, title, 19f, palette.textPrimary, bold = true))
        card.addView(text(activity, message, 14f, palette.textSecondary).apply {
            setLineSpacing(dpF(activity, 3f), 1.12f)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(activity, 10) })
        lateinit var dialog: Dialog
        val actions = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val cancel = dialogButton(activity, palette, negative, false)
        cancel.setOnClickListener { dialog.dismiss() }
        val ok = dialogButton(activity, palette, positive, true)
        ok.setOnClickListener {
            dialog.dismiss()
            onConfirm()
        }
        actions.addView(cancel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.addView(ok, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(activity, 10)
        })
        card.addView(actions, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(activity, 18) })
        dialog = showCardDialog(activity, palette, card)
    }

    fun choose(
        activity: Activity,
        palette: OnoPalette,
        title: String,
        entries: Array<String>,
        selectedIndex: Int,
        onChoose: (Int) -> Unit
    ) {
        val card = dialogCard(activity, palette)
        card.addView(text(activity, title, 19f, palette.textPrimary, bold = true))
        lateinit var dialog: Dialog
        for (index in entries.indices) {
            val selected = index == selectedIndex
            val option = text(
                activity,
                if (selected) "✓  ${entries[index]}" else entries[index],
                15f,
                if (selected) palette.accentStrong else palette.textPrimary,
                bold = selected
            ).apply {
                setPadding(dp(activity, 12), dp(activity, 13), dp(activity, 12), dp(activity, 13))
                background = ripple(
                    activity,
                    if (selected) palette.accentSoft else Color.TRANSPARENT,
                    palette.surfacePressed,
                    14f
                )
                setOnClickListener {
                    dialog.dismiss()
                    onChoose(index)
                }
            }
            card.addView(option, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = if (index == 0) dp(activity, 12) else dp(activity, 5) })
        }
        dialog = showCardDialog(activity, palette, card)
    }
}
