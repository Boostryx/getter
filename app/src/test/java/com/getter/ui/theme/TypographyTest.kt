package com.getter.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test

class TypographyTest {
    /** Letters pushed together cut off words in scripts that join them, such as Hindi. */
    @Test
    fun lettersAreNeverPushedTogether() {
        for (font in AppFontFamily.entries) with(buildTypography(font)) {
            val styles = listOf(
                displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium, headlineSmall,
                titleLarge, titleMedium, titleSmall, bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall
            )
            for (style in styles) assertTrue("$font: $style", style.letterSpacing.value.isNaN() || style.letterSpacing.value >= 0f)
        }
    }
}
