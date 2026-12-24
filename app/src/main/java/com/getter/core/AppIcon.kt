package com.getter.core

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.getter.ui.theme.AppThemeStyle

/**
 * The home screen icon: Getter's own logo, or the logo in the colours of the chosen theme. Android can't
 * recolour an icon at run time, so the manifest has one launcher entry per theme and exactly one is on.
 */
object AppIcon {
    private const val TAG = "AppIcon"
    private const val DEFAULT_ENTRY = "com.getter.MainActivity"

    internal fun entryFor(style: AppThemeStyle): String = "com.getter.icon.${style.name}"

    /** The preset themes, which are the ones with an icon. */
    internal val presets: List<AppThemeStyle> = AppThemeStyle.entries.filter { it != AppThemeStyle.CUSTOM }

    /** The preset whose icon looks most like a custom theme with this colour (0xRRGGBB). */
    internal fun closestPreset(rgb: Int, isDark: Boolean): AppThemeStyle {
        fun part(color: Int, shift: Int) = (color shr shift) and 0xFF
        return presets.filter { it.isDark == isDark }.minBy { preset ->
            listOf(16, 8, 0).sumOf { shift ->
                val d = part(rgb, shift) - (((preset.previewPrimary.value shr 32).toLong().toInt() shr shift) and 0xFF)
                d * d
            }
        }
    }

    /** The preset whose colours the icon uses for the current theme. */
    fun styleFor(style: AppThemeStyle, customHex: String, customIsDark: Boolean): AppThemeStyle {
        if (style != AppThemeStyle.CUSTOM) return style
        val rgb = customHex.trim().removePrefix("#").takeLast(6).toIntOrNull(16) ?: return AppThemeStyle.OBSIDIAN_OLED
        return closestPreset(rgb, customIsDark)
    }

    /**
     * Switches the launcher entry to match the settings. Called when Getter leaves the screen: the home
     * screen redraws the icon then, and a few home screens would interrupt the open app otherwise.
     */
    fun sync(context: Context) {
        val wanted = if (UserPreferencesManager.appIconMatchesTheme.value) {
            entryFor(
                styleFor(
                    UserPreferencesManager.themeStyle.value,
                    UserPreferencesManager.customThemePrimaryHex.value,
                    UserPreferencesManager.customThemeIsDark.value
                )
            )
        } else {
            DEFAULT_ENTRY
        }
        val pm = context.packageManager
        fun set(entry: String, state: Int) {
            val component = ComponentName(context.packageName, entry)
            if (pm.getComponentEnabledSetting(component) != state) {
                pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            }
        }
        runCatching {
            // The new entry goes on before the others go off, so Getter always has an icon.
            val on = if (wanted == DEFAULT_ENTRY) {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            }
            set(wanted, on)
            (presets.map { entryFor(it) } + DEFAULT_ENTRY).filter { it != wanted }.forEach { entry ->
                val off = if (entry == DEFAULT_ENTRY) {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                }
                set(entry, off)
            }
        }.onFailure { Log.w(TAG, "Couldn't change the app icon", it) }
    }
}
