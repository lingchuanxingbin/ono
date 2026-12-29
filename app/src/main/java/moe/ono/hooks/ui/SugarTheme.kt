package moe.ono.hooks.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.Toolbar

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

    fun dp(c: Context, v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), c.resources.displayMetrics
    ).toInt()

    fun headerGradient(c: Context): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(PINK_LIGHT, PINK)
    ).apply {
        val r = dp(c, 20).toFloat()
        cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    }

    fun card(c: Context, radiusDp: Int = 18): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(CARD)
        cornerRadius = dp(c, radiusDp).toFloat()
        setStroke(dp(c, 1), ColorStateList.valueOf(0x22F48FB1))
    }

    fun bubble(c: Context, color: Int = PINK_LIGHT): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = dp(c, 34).toFloat()
    }

    /** 把设置页换成塔菲皮肤：浅粉底 + 渐变顶栏 + 白色圆角控件卡片。 */
    fun applyActivity(activity: android.app.Activity, toolbar: Toolbar, root: View, appBar: View) {
        root.setBackgroundColor(BG)
        toolbar.background = headerGradient(activity)
        appBar.background = headerGradient(activity)
        toolbar.setTitleTextColor(Color.WHITE)
        toolbar.setSubtitleTextColor(0xEEFFFFFF.toInt())
        toolbar.navigationIcon?.setTint(Color.WHITE)
        toolbar.overflowIcon?.setTint(Color.WHITE)
        val lp = toolbar.layoutParams
        lp?.let {
            val m = dp(activity, 10)
            if (it is ViewGroup.MarginLayoutParams) {
                it.setMargins(m, m, m, 0)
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
        if (root is ImageView) {
            root.imageTintList = ColorStateList.valueOf(PINK)
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) tintPreferences(root.getChildAt(i))
        }
    }
}
