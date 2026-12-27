package com.getter.core

import com.getter.ui.theme.ActiveTheme
import com.getter.ui.theme.AppThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppIconTest {

    private val manifest = listOf("src/main", "app/src/main").map { File("$it/AndroidManifest.xml") }.first { it.isFile }.readText()

    @Test
    fun everyThemeHasALauncherEntryThatIsOffByDefault() {
        IconLook.all.forEach { style ->
            val name = AppIcon.entryFor(style).removePrefix("com.getter")
            val entry = manifest.substringAfter("android:name=\"$name\"", "").substringBefore("</activity-alias>")
            assertTrue("${style.name} has no launcher entry", "android.intent.category.LAUNCHER" in entry)
            assertTrue("${style.name} must be off by default", "android:enabled=\"false\"" in entry)
        }
    }

    @Test
    fun exactlyOneLauncherEntryIsOnByDefault() {
        val launchers = manifest.split("<activity").drop(1).filter { "android.intent.category.LAUNCHER" in it }
        assertEquals(1, launchers.count { "android:enabled=\"false\"" !in it })
        assertTrue("android:name=\".MainActivity\"" in launchers.single { "android:enabled=\"false\"" !in it })
    }

    @Test
    fun customColoursUseTheIconOfTheClosestHue() {
        fun custom(hex: String, isDark: Boolean) = AppIcon.lookFor(ActiveTheme(AppThemeStyle.CUSTOM, isDark), hex).name
        assertEquals("EMERALD_FOREST", custom("#12B57F", true))
        assertEquals("MINT_BREEZE", custom("#12B57F", false))
        assertEquals("CRIMSON_EMBER", custom("#F0405A", true))
        assertEquals("ORANGE", custom("#FF7A1A", true))
        assertEquals("OBSIDIAN_OLED", custom("not a colour", true))
        assertEquals("ROYAL_GOLD", AppIcon.lookFor(ActiveTheme(AppThemeStyle.ROYAL_GOLD, true), "#F0405A").name)
    }

    @Test
    fun wallpaperColoursOfAnyBrightnessFindTheirHue() {
        fun icon(color: Int) = IconLook.closest(color, isDark = true).name
        for (red in listOf(0xF01C0D, 0x350813, 0xFFB4A8, 0x8C1D12)) assertTrue(icon(red), icon(red) in listOf("RED", "CRIMSON_EMBER"))
        assertEquals("RED", icon(0xF01C0D))
        assertEquals("ORANGE", icon(0xC0622A))
        assertEquals("OBSIDIAN_OLED", icon(0x445E91))
        for (grey in listOf(0x0D0D19 and 0x0D0D0D, 0x504A54, 0xFFFFFF, 0x000000)) assertEquals("GREY", icon(grey))
    }

    @Test
    fun everyLogoStandsOutFromItsTileAndNoDarkThemeHasABlackTile() {
        IconLook.all.forEach { look ->
            assertTrue(look.name, IconLook.contrast(look.background, look.logo) >= 2.9)
            if (look.isDark) assertTrue(look.name, IconLook.contrast(look.background, 0x000000) >= 3.0)
        }
    }

    @Test
    fun theIconFilesHaveTheColoursShownInSettings() {
        val res = File(listOf("src/main/res", "app/src/main/res").first { File(it).isDirectory })
        val colors = File(res, "values/colors.xml").readText()
        IconLook.all.forEach { look ->
            val file = look.name.lowercase()
            assertTrue(look.name, "<color name=\"icon_$file\">#%06X</color>".format(look.background) in colors)
            val fills = Regex("fillColor=\"#..(\\w{6})\"").findAll(File(res, "drawable/ic_themed_$file.xml").readText()).map { it.groupValues[1] }.toSet()
            assertEquals(look.name, setOf("%06X".format(look.logo)), fills)
            assertTrue(look.name, "@drawable/ic_themed_$file" in File(res, "mipmap-anydpi-v26/ic_themed_$file.xml").readText())
        }
    }
}
