package com.getter.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeChoiceTest {
    private fun shown(choice: ThemeChoice, phoneIsDark: Boolean) = choice.active(phoneIsDark).run { style to isDark }

    @Test
    fun `one theme stays the same when the phone changes`() {
        val choice = ThemeChoice(AppThemeStyle.MINT_BREEZE)
        for (phoneIsDark in listOf(true, false)) assertEquals(AppThemeStyle.MINT_BREEZE to false, shown(choice, phoneIsDark))
        assertEquals(AppThemeStyle.CUSTOM to false, shown(ThemeChoice(AppThemeStyle.CUSTOM, customIsDark = false), true))
    }

    @Test
    fun `following the phone starts with the theme people already have`() {
        val dark = ThemeChoice(AppThemeStyle.ROYAL_GOLD).following(true, phoneIsDark = true)
        assertEquals(AppThemeStyle.ROYAL_GOLD to true, shown(dark, true))
        assertEquals(AppThemeStyle.DAYLIGHT_SLATE to false, shown(dark, false))
        val light = ThemeChoice(AppThemeStyle.PAPER_SAND).following(true, phoneIsDark = true)
        assertEquals(AppThemeStyle.OBSIDIAN_OLED to true, shown(light, true))
        assertEquals(AppThemeStyle.PAPER_SAND to false, shown(light, false))
    }

    @Test
    fun `custom colours can be the light and the dark theme`() {
        val choice = ThemeChoice(followsPhone = true, light = AppThemeStyle.CUSTOM, dark = AppThemeStyle.CUSTOM)
        assertEquals(AppThemeStyle.CUSTOM to true, shown(choice, true))
        assertEquals(AppThemeStyle.CUSTOM to false, shown(choice, false))
    }

    @Test
    fun `switching it off keeps what is on the screen`() {
        val choice = ThemeChoice(AppThemeStyle.OBSIDIAN_OLED, followsPhone = true, light = AppThemeStyle.CUSTOM, dark = AppThemeStyle.CYBER_SYNTH)
        for (phoneIsDark in listOf(true, false)) {
            val after = choice.following(false, phoneIsDark)
            assertFalse(after.followsPhone)
            assertEquals(shown(choice, phoneIsDark), shown(after, !phoneIsDark))
            // The two themes are still there when it is switched on again.
            assertEquals(shown(choice, true) to shown(choice, false), after.following(true, phoneIsDark).let { shown(it, true) to shown(it, false) })
        }
    }

    @Test
    fun `a theme of the wrong brightness is not used`() {
        val choice = ThemeChoice(followsPhone = true, light = AppThemeStyle.PURE_AMOLED, dark = AppThemeStyle.MATERIAL_YOU_LIGHT)
        assertEquals(AppThemeStyle.DAYLIGHT_SLATE to false, shown(choice, false))
        assertEquals(AppThemeStyle.OBSIDIAN_OLED to true, shown(choice, true))
        assertTrue(AppThemeStyle.entries.all { it.fits(true) || it.fits(false) })
    }
}
