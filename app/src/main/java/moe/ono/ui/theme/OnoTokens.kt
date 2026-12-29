package moe.ono.ui.theme

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.ColorInt

/** Two visual identities ONO can render: the taffy skin and the TG-inspired blue skin. */
enum class OnoStyle(val label: String) {
    TAFFY("塔菲粉"),
    TG_BLUE("TG 蓝")
}

/**
 * Semantic colors shared by settings pages, dialogs and (from P2) chat surfaces.
 * Callers must ask for roles here instead of hard-coding a pink/blue literal.
 */
data class OnoPalette(
    val style: OnoStyle,
    val dark: Boolean,
    @ColorInt val background: Int,
    @ColorInt val surface: Int,
    @ColorInt val surfaceSubtle: Int,
    @ColorInt val surfacePressed: Int,
    @ColorInt val border: Int,
    @ColorInt val divider: Int,
    @ColorInt val textPrimary: Int,
    @ColorInt val textSecondary: Int,
    @ColorInt val textTertiary: Int,
    @ColorInt val accent: Int,
    @ColorInt val accentStrong: Int,
    @ColorInt val accentSoft: Int,
    @ColorInt val onAccent: Int,
    @ColorInt val warmAccent: Int,
    @ColorInt val danger: Int,
    @ColorInt val dangerSoft: Int,
    @ColorInt val scrim: Int,
    @ColorInt val dialogSurface: Int,
    @ColorInt val heroStart: Int,
    @ColorInt val heroEnd: Int,
    @ColorInt val heroText: Int,
    @ColorInt val iconTint: Int,
    @ColorInt val switchOff: Int,
    @ColorInt val switchOn: Int,
    @ColorInt val bubbleIn: Int,
    @ColorInt val bubbleOut: Int,
    @ColorInt val bubbleTextIn: Int,
    @ColorInt val bubbleTextOut: Int,
    @ColorInt val bubbleTimeIn: Int,
    @ColorInt val bubbleTimeOut: Int,
    @ColorInt val link: Int,
    @ColorInt val wallpaper: Int,
    @ColorInt val chatTopBar: Int
)

object OnoTokens {
    @JvmStatic
    fun isDark(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    @JvmStatic
    @JvmOverloads
    fun palette(context: Context, style: OnoStyle = OnoStyle.TAFFY): OnoPalette =
        palette(style, isDark(context))

    @JvmStatic
    fun palette(style: OnoStyle, dark: Boolean): OnoPalette = when (style) {
        OnoStyle.TAFFY -> if (dark) taffyDark else taffyLight
        OnoStyle.TG_BLUE -> if (dark) tgDark else tgLight
    }

    val taffyLight = OnoPalette(
        style = OnoStyle.TAFFY,
        dark = false,
        background = 0xFFFFF2F5.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        surfaceSubtle = 0xFFFFF8FA.toInt(),
        surfacePressed = 0xFFFFE4EE.toInt(),
        border = 0xFFF3D6DF.toInt(),
        divider = 0xFFF6E0E6.toInt(),
        textPrimary = 0xFF5D4B52.toInt(),
        textSecondary = 0xFFA08A92.toInt(),
        textTertiary = 0xFFCBB6BF.toInt(),
        accent = 0xFFF48FB1.toInt(),
        accentStrong = 0xFFF06292.toInt(),
        accentSoft = 0xFFFFE4EE.toInt(),
        onAccent = 0xFFFFFFFF.toInt(),
        warmAccent = 0xFFFFC000.toInt(),
        danger = 0xFFC94646.toInt(),
        dangerSoft = 0xFFFDF0F0.toInt(),
        scrim = 0x661A0F14,
        dialogSurface = 0xFFFFFFFF.toInt(),
        heroStart = 0xFFF8BBD0.toInt(),
        heroEnd = 0xFFF48FB1.toInt(),
        heroText = 0xFF5D4B52.toInt(),
        iconTint = 0xFFF06292.toInt(),
        switchOff = 0xFFD9C3CB.toInt(),
        switchOn = 0xFFF06292.toInt(),
        bubbleIn = 0xFFFFFFFF.toInt(),
        bubbleOut = 0xFFFFE4EE.toInt(),
        bubbleTextIn = 0xFF5D4B52.toInt(),
        bubbleTextOut = 0xFF4A2A36.toInt(),
        bubbleTimeIn = 0xFFB9A2AA.toInt(),
        bubbleTimeOut = 0xFFA8798B.toInt(),
        link = 0xFFC2185B.toInt(),
        wallpaper = 0xFFFFF2F5.toInt(),
        chatTopBar = 0xFFFFF8FA.toInt()
    )

    val taffyDark = OnoPalette(
        style = OnoStyle.TAFFY,
        dark = true,
        background = 0xFF171114.toInt(),
        surface = 0xFF21181C.toInt(),
        surfaceSubtle = 0xFF2A2025.toInt(),
        surfacePressed = 0xFF352831.toInt(),
        border = 0xFF3A2A31.toInt(),
        divider = 0xFF33252C.toInt(),
        textPrimary = 0xFFF7E9ED.toInt(),
        textSecondary = 0xFFD2B8C2.toInt(),
        textTertiary = 0xFFA58B94.toInt(),
        accent = 0xFFF48FB1.toInt(),
        accentStrong = 0xFFF8BBD0.toInt(),
        accentSoft = 0xFF3A2530.toInt(),
        onAccent = 0xFF311B24.toInt(),
        warmAccent = 0xFFFFD166.toInt(),
        danger = 0xFFF28B8B.toInt(),
        dangerSoft = 0xFF3A2224.toInt(),
        scrim = 0x99000000.toInt(),
        dialogSurface = 0xFF21181C.toInt(),
        heroStart = 0xFF5A3445.toInt(),
        heroEnd = 0xFF3A2630.toInt(),
        heroText = 0xFFFFF2F5.toInt(),
        iconTint = 0xFFF8BBD0.toInt(),
        switchOff = 0xFF4A3A42.toInt(),
        switchOn = 0xFFF48FB1.toInt(),
        bubbleIn = 0xFF2A2025.toInt(),
        bubbleOut = 0xFF4A2D3B.toInt(),
        bubbleTextIn = 0xFFF7E9ED.toInt(),
        bubbleTextOut = 0xFFFFF2F5.toInt(),
        bubbleTimeIn = 0xFFA58B94.toInt(),
        bubbleTimeOut = 0xFFD2B8C2.toInt(),
        link = 0xFFFF9FC7.toInt(),
        wallpaper = 0xFF171114.toInt(),
        chatTopBar = 0xFF21181C.toInt()
    )

    val tgLight = OnoPalette(
        style = OnoStyle.TG_BLUE,
        dark = false,
        background = 0xFFE3E8EC.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        surfaceSubtle = 0xFFF5F7F9.toInt(),
        surfacePressed = 0xFFE6EEF5.toInt(),
        border = 0xFFD9E2E8.toInt(),
        divider = 0xFFD9E2E8.toInt(),
        textPrimary = 0xFF000000.toInt(),
        textSecondary = 0xFF8A949E.toInt(),
        textTertiary = 0xFF9AA4AE.toInt(),
        accent = 0xFF229AF0.toInt(),
        accentStrong = 0xFF1B7FD0.toInt(),
        accentSoft = 0xFFE6F2FC.toInt(),
        onAccent = 0xFFFFFFFF.toInt(),
        warmAccent = 0xFFFFC000.toInt(),
        danger = 0xFFC94646.toInt(),
        dangerSoft = 0xFFFDF0F0.toInt(),
        scrim = 0x66000000,
        dialogSurface = 0xFFFFFFFF.toInt(),
        heroStart = 0xFFFFFFFF.toInt(),
        heroEnd = 0xFFEFF3F6.toInt(),
        heroText = 0xFF000000.toInt(),
        iconTint = 0xFF229AF0.toInt(),
        switchOff = 0xFFB8C4CF.toInt(),
        switchOn = 0xFF229AF0.toInt(),
        bubbleIn = 0xFFFFFFFF.toInt(),
        bubbleOut = 0xFFE6F2FC.toInt(),
        bubbleTextIn = 0xFF000000.toInt(),
        bubbleTextOut = 0xFF000000.toInt(),
        bubbleTimeIn = 0xFFA1AAB3.toInt(),
        bubbleTimeOut = 0xFFA1AAB3.toInt(),
        link = 0xFF127ACA.toInt(),
        wallpaper = 0xFF5390D1.toInt(),
        chatTopBar = 0xFFFFFFFF.toInt()
    )

    val tgDark = OnoPalette(
        style = OnoStyle.TG_BLUE,
        dark = true,
        background = 0xFF17212B.toInt(),
        surface = 0xFF232E3C.toInt(),
        surfaceSubtle = 0xFF1C2733.toInt(),
        surfacePressed = 0xFF2B3A4A.toInt(),
        border = 0xFF0F1720.toInt(),
        divider = 0xFF0F1720.toInt(),
        textPrimary = 0xFFFFFFFF.toInt(),
        textSecondary = 0xFF7D8B99.toInt(),
        textTertiary = 0xFF6C7883.toInt(),
        accent = 0xFF5288C1.toInt(),
        accentStrong = 0xFF6AB2F2.toInt(),
        accentSoft = 0xFF2B5278.toInt(),
        onAccent = 0xFFFFFFFF.toInt(),
        warmAccent = 0xFFFFC000.toInt(),
        danger = 0xFFC94646.toInt(),
        dangerSoft = 0xFF3A2224.toInt(),
        scrim = 0x99000000.toInt(),
        dialogSurface = 0xFF232E3C.toInt(),
        heroStart = 0xFF1C2733.toInt(),
        heroEnd = 0xFF17212B.toInt(),
        heroText = 0xFFFFFFFF.toInt(),
        iconTint = 0xFF6AB2F2.toInt(),
        switchOff = 0xFF3A4A5A.toInt(),
        switchOn = 0xFF5288C1.toInt(),
        bubbleIn = 0xFF1F2123.toInt(),
        bubbleOut = 0xFF366CAF.toInt(),
        bubbleTextIn = 0xFFFAFAFA.toInt(),
        bubbleTextOut = 0xFFFAFAFA.toInt(),
        bubbleTimeIn = 0xFF7D7F81.toInt(),
        bubbleTimeOut = 0xFF94D3F6.toInt(),
        link = 0xFF79C4FC.toInt(),
        wallpaper = 0xFF0F0F10.toInt(),
        chatTopBar = 0xFF1A1A1B.toInt()
    )
}
