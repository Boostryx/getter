package com.getter.core

import com.getter.ui.theme.AppThemeStyle
import com.getter.ui.theme.isMaterialYou
import kotlin.math.abs
import kotlin.math.pow

/** One of the coloured home screen icons. Colours are 0xRRGGBB. */
internal data class IconLook(val name: String, val background: Int, val logo: Int, val accent: Int, val isDark: Boolean) {
    companion object {
        private const val WHITE = 0xFFFFFF

        /**
         * Dark themes get a tile in their accent colour: a black one can't be seen on a dark wallpaper.
         * The logo is white, or as dark as the theme where white would be hard to see.
         */
        private fun filled(name: String, accent: Int, dark: Int) =
            IconLook(name, accent, if (contrast(accent, WHITE) >= 2.9) WHITE else dark, accent, isDark = true)

        private fun rgb(color: androidx.compose.ui.graphics.Color) = (color.value shr 32).toInt() and WHITE

        private val ofThemes = AppThemeStyle.entries.filter { it != AppThemeStyle.CUSTOM && !it.isMaterialYou }.associateWith { style ->
            val accent = rgb(style.previewPrimary)
            val background = rgb(style.previewBackground)
            if (style.isDark) filled(style.name, accent, background) else IconLook(style.name, background, accent, accent, isDark = false)
        }

        private val grey = filled("GREY", 0x6B7280, 0x111318)

        /** Colours no theme has, for wallpapers and custom colours. */
        private val extra = listOf(filled("RED", 0xE5281B, 0x160605), filled("ORANGE", 0xF97316, 0x160B04), filled("LIME", 0x84CC16, 0x0B1203), grey)

        val all: List<IconLook> = ofThemes.values + extra

        fun of(style: AppThemeStyle): IconLook = ofThemes.getValue(style)

        /** The icon whose hue is closest to [color]. How light the colour is doesn't matter. */
        fun closest(color: Int, isDark: Boolean): IconLook {
            val hue = hueOf(color) ?: return if (isDark) grey else of(AppThemeStyle.DAYLIGHT_SLATE)
            return all.filter { it.isDark == isDark && it != grey }.minBy { look ->
                val distance = abs(hue - (hueOf(look.accent) ?: 0.0))
                minOf(distance, 360 - distance)
            }
        }

        /** 0 to 360, or null for a grey. */
        private fun hueOf(color: Int): Double? {
            val (r, g, b) = listOf(16, 8, 0).map { ((color shr it) and 0xFF).toDouble() }
            val most = maxOf(r, g, b)
            val range = most - minOf(r, g, b)
            if (range < 24) return null
            val sixth = when (most) {
                r -> (g - b) / range
                g -> (b - r) / range + 2
                else -> (r - g) / range + 4
            }
            return (sixth * 60 + 360) % 360
        }

        /** 1 for two equal colours up to 21 for black on white. */
        internal fun contrast(one: Int, other: Int): Double {
            fun light(color: Int): Double {
                val (r, g, b) = listOf(16, 8, 0).map { shift ->
                    val part = ((color shr shift) and 0xFF) / 255.0
                    if (part <= 0.04045) part / 12.92 else ((part + 0.055) / 1.055).pow(2.4)
                }
                return 0.2126 * r + 0.7152 * g + 0.0722 * b
            }
            val (dark, bright) = listOf(light(one), light(other)).sorted()
            return (bright + 0.05) / (dark + 0.05)
        }
    }
}
