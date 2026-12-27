package com.getter.ui.theme

/** The theme on the screen right now. */
data class ActiveTheme(val style: AppThemeStyle, val isDark: Boolean)

/**
 * What the person picked: one theme for always, or a light and a dark one that change with the phone.
 * [light] and [dark] are empty until they are picked; [lightStyle] and [darkStyle] then fall back to something fitting.
 */
data class ThemeChoice(
    val single: AppThemeStyle = AppThemeStyle.OBSIDIAN_OLED,
    /** Custom colours work on a light and a dark background; this is the one used with [single]. */
    val customIsDark: Boolean = true,
    val followsPhone: Boolean = false,
    val light: AppThemeStyle? = null,
    val dark: AppThemeStyle? = null
) {
    private val singleIsDark get() = isDark(single, customIsDark)

    val lightStyle: AppThemeStyle
        get() = light?.takeIf { it.fits(isDark = false) } ?: single.takeIf { !singleIsDark } ?: AppThemeStyle.DAYLIGHT_SLATE

    val darkStyle: AppThemeStyle
        get() = dark?.takeIf { it.fits(isDark = true) } ?: single.takeIf { singleIsDark } ?: AppThemeStyle.OBSIDIAN_OLED

    fun active(phoneIsDark: Boolean): ActiveTheme = when {
        !followsPhone -> ActiveTheme(single, singleIsDark)
        phoneIsDark -> ActiveTheme(darkStyle, true)
        else -> ActiveTheme(lightStyle, false)
    }

    /** Switching this off keeps the theme that is on the screen. */
    fun following(on: Boolean, phoneIsDark: Boolean): ThemeChoice {
        if (on) return copy(followsPhone = true, light = lightStyle, dark = darkStyle)
        val now = active(phoneIsDark)
        return copy(followsPhone = false, single = now.style, customIsDark = now.isDark)
    }

    private fun isDark(style: AppThemeStyle, customIsDark: Boolean) =
        if (style == AppThemeStyle.CUSTOM) customIsDark else style.isDark
}

/** Whether this theme can be used as the light or the dark one. */
fun AppThemeStyle.fits(isDark: Boolean): Boolean = this == AppThemeStyle.CUSTOM || this.isDark == isDark

/** Colours made from the wallpaper, see [WallpaperColors]. */
val AppThemeStyle.isMaterialYou: Boolean
    get() = this == AppThemeStyle.MATERIAL_YOU_LIGHT || this == AppThemeStyle.MATERIAL_YOU_DARK

/** The themes this phone can show, in the order they are offered. */
val availableThemes: List<AppThemeStyle>
    get() = AppThemeStyle.entries.filter { it.isMaterialYou && WallpaperColors.areAvailable } +
        AppThemeStyle.entries.filter { !it.isMaterialYou }
