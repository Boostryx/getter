package com.getter.core

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.getter.ui.theme.ActiveTheme
import com.getter.ui.theme.AppThemeStyle
import com.getter.ui.theme.ThemeChoice
import com.getter.ui.theme.WallpaperColors
import com.getter.ui.theme.isMaterialYou

/**
 * The home screen icon: Getter's own logo, or the logo in the colours of the chosen theme. Android can't
 * recolour an icon at run time, so the manifest has one launcher entry per theme and exactly one is on.
 */
object AppIcon {
    private const val TAG = "AppIcon"
    private const val DEFAULT_ENTRY = "com.getter.MainActivity"

    internal fun entryFor(look: IconLook): String = "com.getter.icon.${look.name}"

    /**
     * The icon that fits the chosen theme. With a light and a dark theme it is always the dark one's: some home
     * screens move an icon when it changes, so it must not change every evening.
     */
    internal fun lookFor(context: Context, choice: ThemeChoice, customHex: String): IconLook {
        val theme = choice.active(phoneIsDark = true)
        return if (theme.style.isMaterialYou) {
            WallpaperColors.accent(context)?.let { IconLook.closest(it, isDark = true) } ?: IconLook.of(AppThemeStyle.OBSIDIAN_OLED)
        } else {
            lookFor(theme, customHex)
        }
    }

    internal fun lookFor(theme: ActiveTheme, customHex: String): IconLook {
        if (theme.style != AppThemeStyle.CUSTOM) return IconLook.of(theme.style)
        val rgb = customHex.trim().removePrefix("#").takeLast(6).toIntOrNull(16) ?: return IconLook.of(AppThemeStyle.OBSIDIAN_OLED)
        return IconLook.closest(rgb, theme.isDark)
    }

    /**
     * Switches the launcher entry to match the settings. Called when Getter leaves the screen: the home
     * screen redraws the icon then, and a few home screens would interrupt the open app otherwise.
     */
    fun sync(context: Context) {
        val wanted = if (UserPreferencesManager.appIconMatchesTheme.value) {
            entryFor(
                lookFor(context, UserPreferencesManager.themeChoice.value, UserPreferencesManager.customThemePrimaryHex.value)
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
            (IconLook.all.map { entryFor(it) } + DEFAULT_ENTRY).filter { it != wanted }.forEach { entry ->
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
