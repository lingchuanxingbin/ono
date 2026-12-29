package moe.ono.hooks.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import moe.ono.ui.theme.OnoPalette
import moe.ono.ui.theme.OnoTokens

/**
 * 糖人（塔菲）皮肤：主粉 / 粉面 / 浅底 / 深玫瑰文字 / 橙色点缀。
 * 值取自糖人模块 SugarTheme 与用户 UI 仓库 32-afterglow(rose) 令牌，不引入 WebView。
 */
object SugarTheme {
    const val PINK = 0xFFF48FB1.toInt()
    const val PINK_LIGHT = 0xFFF8BBD0.toInt()
    const val PINK_DEEP = 0xFFF06292.toInt()
    const val PINK_PRESSED = 0xFFFFE4EE.toInt()
    const val BG = 0xFFFFF2F5.toInt()
    const val CARD = 0xFFFFFFFF.toInt()
    const val DIVIDER = 0xFFF6E0E6.toInt()
    const val TEXT_PRIMARY = 0xFF5D4B52.toInt()
    const val TEXT_SECONDARY = 0xFFA08A92.toInt()
    const val TEXT_TERTIARY = 0xFFCBB6BF.toInt()
    const val ACCENT = 0xFFFFC000.toInt()

    /** The legacy shell forces Theme.Ono.Sugar (light), so it always uses the light tokens. */
    fun palette(@Suppress("UNUSED_PARAMETER") context: Context): OnoPalette = OnoTokens.taffyLight

    fun dp(c: Context, v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics
    ).toInt()

    fun headerGradient(c: Context): GradientDrawable {
        val p = palette(c)
        return GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(p.heroStart, p.heroEnd)
    ).apply {
        val r = dp(c, 20).toFloat()
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    }
    }

    fun card(c: Context, radiusDp: Int = 18): GradientDrawable = GradientDrawable().apply {
        val p = palette(c)
        shape = GradientDrawable.RECTANGLE
        setColor(p.surface)
        cornerRadius = dp(c, radiusDp).toFloat()
        setStroke(dp(c, 1), p.border)
    }

    fun bubble(c: Context, color: Int = palette(c).accent): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = dp(c, 34).toFloat()
    }

    /** 把设置页换成塔菲皮肤：浅粉底 + 渐变顶栏 + 白色圆角控件卡片。 */
    fun applyActivity(activity: android.app.Activity, toolbar: Toolbar, root: View, appBar: View) {
        val p = palette(activity)
        root.setBackgroundColor(p.background)
        // The AppCompat toolbar lives inside AppBarLayout. Give the gradient to only
        // the outer layout so we do not render a second "card inside the header".
        toolbar.setBackgroundColor(Color.TRANSPARENT)
        toolbar.elevation = 0f
        appBar.elevation = 0f
        appBar.background = headerGradient(activity)
        toolbar.setTitleTextColor(p.heroText)
        toolbar.setSubtitleTextColor(p.heroText)
        toolbar.navigationIcon?.setTint(p.heroText)
        toolbar.overflowIcon?.setTint(p.heroText)
        val lp = toolbar.layoutParams
        lp?.let {
            if (it is ViewGroup.MarginLayoutParams) {
                it.setMargins(0, 0, 0, 0)
            }
        }
    }

    /** 给 preference 行的标题/说明上色；保留开关默认行为。 */
    fun tintPreferences(root: View) {
        if (root is TextView) {
            val pkg = root.context.packageName
            when (root.id) {
                root.resources.getIdentifier("title", "id", pkg) -> root.setTextColor(TEXT_PRIMARY)
                root.resources.getIdentifier("summary", "id", pkg) -> root.setTextColor(TEXT_SECONDARY)
            }
        }
        // Do not tint every ImageView: the "今日糖分签" preference icon is the
        // full-colour taffy avatar and used to turn into a flat pink circle.
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) tintPreferences(root.getChildAt(i))
        }
    }
}
