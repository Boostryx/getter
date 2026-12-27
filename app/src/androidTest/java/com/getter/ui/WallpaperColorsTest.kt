package com.getter.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.test.platform.app.InstrumentationRegistry
import com.getter.ui.theme.WallpaperColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperColorsTest {
    private fun hct(color: Color) = FloatArray(3).also { ColorUtils.colorToM3HCT(color.toArgb(), it) }

    @Test
    fun coloursKeepTheHueAndTextCanBeRead() {
        for (main in listOf(0xFFF01C0D, 0xFF350813, 0xFFC0622A, 0xFFF3C13C, 0xFF84CC16, 0xFF0B57D0, 0xFFB388FF, 0xFFFFFFFF, 0xFF000000, 0xFF504A54)) {
            for (isDark in listOf(true, false)) {
                val scheme = WallpaperColors.schemeFrom(main.toInt(), isDark)
                listOf(
                    scheme.onPrimary to scheme.primary, scheme.onPrimaryContainer to scheme.primaryContainer,
                    scheme.onSecondaryContainer to scheme.secondaryContainer, scheme.onTertiaryContainer to scheme.tertiaryContainer,
                    scheme.onSurface to scheme.surfaceContainerHighest, scheme.onSurfaceVariant to scheme.surfaceContainerHigh,
                    scheme.primary to scheme.background, scheme.primary to scheme.surfaceContainer
                ).forEachIndexed { index, (text, behind) ->
                    val contrast = ColorUtils.calculateContrast(text.toArgb(), behind.toArgb())
                    assertTrue("%08X dark=$isDark pair $index: $contrast".format(main), contrast >= 4.5)
                }
            }
        }
        val red = hct(WallpaperColors.schemeFrom(0xFFF01C0D.toInt(), true).primary)
        assertEquals(28f, red[0], 8f)
        assertTrue(red[1] > 25f)
        assertTrue(hct(WallpaperColors.schemeFrom(0xFF777777.toInt(), true).primary)[1] < 4f)
    }

    @Test
    fun theWallpaperOfThisPhoneGivesColours() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val started = System.nanoTime()
        val main = WallpaperColors.main(context).value
        val ms = (System.nanoTime() - started) / 1_000_000
        android.util.Log.i("WPROBE", "main=${main?.let { "%08X".format(it) }} in ${ms}ms, accent=${WallpaperColors.accent(context)?.let { "%08X".format(it) }}, dark primary=${WallpaperColors.scheme(context, true)?.primary?.let { "%08X".format(it.toArgb()) }}")
        assertTrue(ms < 1_000)
    }
}
