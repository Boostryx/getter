package com.getter.core

import com.getter.ui.theme.AppThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppIconTest {

    private val manifest = listOf("src/main", "app/src/main").map { File("$it/AndroidManifest.xml") }.first { it.isFile }.readText()

    @Test
    fun everyThemeHasALauncherEntryThatIsOffByDefault() {
        AppIcon.presets.forEach { style ->
            val name = AppIcon.entryFor(style).removePrefix("com.getter")
            val entry = manifest.substringAfter("android:name=\"$name\"", "").substringBefore("</activity-alias>")
            assertTrue("$style has no launcher entry", "android.intent.category.LAUNCHER" in entry)
            assertTrue("$style must be off by default", "android:enabled=\"false\"" in entry)
        }
    }

    @Test
    fun exactlyOneLauncherEntryIsOnByDefault() {
        val launchers = manifest.split("<activity").drop(1).filter { "android.intent.category.LAUNCHER" in it }
        assertEquals(1, launchers.count { "android:enabled=\"false\"" !in it })
        assertTrue("android:name=\".MainActivity\"" in launchers.single { "android:enabled=\"false\"" !in it })
    }

    @Test
    fun customColoursUseTheClosestPresetOfTheSameBrightness() {
        assertEquals(AppThemeStyle.EMERALD_FOREST, AppIcon.closestPreset(0x12B57F, isDark = true))
        assertEquals(AppThemeStyle.MINT_BREEZE, AppIcon.closestPreset(0x12B57F, isDark = false))
        assertEquals(AppThemeStyle.CRIMSON_EMBER, AppIcon.styleFor(AppThemeStyle.CUSTOM, "#F0405A", true))
        assertEquals(AppThemeStyle.ROYAL_GOLD, AppIcon.styleFor(AppThemeStyle.ROYAL_GOLD, "#F0405A", true))
        assertEquals(AppThemeStyle.OBSIDIAN_OLED, AppIcon.styleFor(AppThemeStyle.CUSTOM, "not a colour", true))
    }
}
