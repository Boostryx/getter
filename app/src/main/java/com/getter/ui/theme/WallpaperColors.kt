package com.getter.ui.theme

import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Material You: colours that fit the wallpaper. Android has them ready since version 12, but some phones only
 * hand out its standard blue there. Then, and on older versions, Getter makes them from the wallpaper's main colour.
 */
object WallpaperColors {
    private const val TAG = "WallpaperColors"

    /** Since Android 8.1 an app can ask for the wallpaper's main colours, without any permission. */
    val areAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1

    /** system_accent1_600 on phones that don't fill it in: Android 12 to 14, 15, and its answer when it knows no wallpaper. */
    private val standardBlues = setOf(0xFF00668B.toInt(), 0xFF475D92.toInt(), 0xFF445E91.toInt())

    private val _main = MutableStateFlow<Int?>(null)
    private var isListening = false

    /** The wallpaper's main colour, which changes together with the wallpaper. */
    fun main(context: Context): StateFlow<Int?> {
        if (areAvailable) listen(context.applicationContext)
        return _main.asStateFlow()
    }

    @RequiresApi(Build.VERSION_CODES.O_MR1)
    @Synchronized
    private fun listen(context: Context) {
        if (isListening) return
        isListening = true
        runCatching {
            val manager = WallpaperManager.getInstance(context)
            _main.value = manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.let(::mainOf)
            manager.addOnColorsChangedListener({ colors, which ->
                if (which and WallpaperManager.FLAG_SYSTEM != 0) _main.value = colors?.let(::mainOf)
            }, Handler(Looper.getMainLooper()))
        }.onFailure { Log.w(TAG, "Can't read the wallpaper's colours", it) }
    }

    /** The first real colour. A grey wallpaper has none and gives its grey. */
    @RequiresApi(Build.VERSION_CODES.O_MR1)
    private fun mainOf(colors: android.app.WallpaperColors): Int {
        val all = listOfNotNull(colors.primaryColor, colors.secondaryColor, colors.tertiaryColor).map { it.toArgb() }
        return all.firstOrNull { chromaOf(it) >= LEAST_CHROMA } ?: all.first()
    }

    private fun hasStandardBlue(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context.getColor(android.R.color.system_accent1_600) in standardBlues

    fun scheme(context: Context, isDark: Boolean): ColorScheme? {
        val main = main(context).value
        return when {
            main != null && hasStandardBlue(context) -> schemeFrom(main, isDark)
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> null
            isDark -> dynamicDarkColorScheme(context)
            else -> dynamicLightColorScheme(context)
        }
    }

    /** The strong colour behind [scheme], for the app icon. */
    fun accent(context: Context): Int? {
        val main = main(context).value
        return when {
            main != null && hasStandardBlue(context) -> main
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> null
            else -> context.getColor(android.R.color.system_accent1_500)
        }
    }

    private const val LEAST_CHROMA = 8f

    private fun chromaOf(color: Int): Float = FloatArray(3).also { ColorUtils.colorToM3HCT(color, it) }[1]

    /** Shades of one colour. A tone goes from 0, black, to 100, white, and decides how well text can be read on it. */
    private class Shades(private val hue: Float, private val chroma: Float) {
        operator fun get(tone: Int): Color = Color(ColorUtils.M3HCTToColor(hue, chroma, tone.toFloat()))
    }

    /** The colour roles as Material Design sets them. */
    internal fun schemeFrom(main: Int, isDark: Boolean): ColorScheme {
        val hct = FloatArray(3).also { ColorUtils.colorToM3HCT(main, it) }
        val hue = hct[0]
        val isGrey = hct[1] < LEAST_CHROMA
        fun shades(chroma: Float, turn: Float = 0f) = Shades((hue + turn) % 360f, if (isGrey) 0f else chroma)
        val first = shades(48f)
        val second = shades(16f)
        val third = shades(24f, turn = 60f)
        val surface = shades(6f)
        val variant = shades(8f)
        return if (isDark) {
            darkColorScheme(
                primary = first[80], onPrimary = first[20], primaryContainer = first[30], onPrimaryContainer = first[90],
                inversePrimary = first[40],
                secondary = second[80], onSecondary = second[20], secondaryContainer = second[30], onSecondaryContainer = second[90],
                tertiary = third[80], onTertiary = third[20], tertiaryContainer = third[30], onTertiaryContainer = third[90],
                background = surface[6], onBackground = surface[90], surface = surface[6], onSurface = surface[90],
                surfaceVariant = variant[30], onSurfaceVariant = variant[80], surfaceTint = first[80],
                inverseSurface = surface[90], inverseOnSurface = surface[20],
                outline = variant[60], outlineVariant = variant[30],
                surfaceDim = surface[6], surfaceBright = surface[24],
                surfaceContainerLowest = surface[4], surfaceContainerLow = surface[10], surfaceContainer = surface[12],
                surfaceContainerHigh = surface[17], surfaceContainerHighest = surface[22]
            )
        } else {
            lightColorScheme(
                primary = first[40], onPrimary = first[100], primaryContainer = first[90], onPrimaryContainer = first[10],
                inversePrimary = first[80],
                secondary = second[40], onSecondary = second[100], secondaryContainer = second[90], onSecondaryContainer = second[10],
                tertiary = third[40], onTertiary = third[100], tertiaryContainer = third[90], onTertiaryContainer = third[10],
                background = surface[98], onBackground = surface[10], surface = surface[98], onSurface = surface[10],
                surfaceVariant = variant[90], onSurfaceVariant = variant[30], surfaceTint = first[40],
                inverseSurface = surface[20], inverseOnSurface = surface[95],
                outline = variant[50], outlineVariant = variant[80],
                surfaceDim = surface[87], surfaceBright = surface[98],
                surfaceContainerLowest = surface[100], surfaceContainerLow = surface[96], surfaceContainer = surface[94],
                surfaceContainerHigh = surface[92], surfaceContainerHighest = surface[90]
            )
        }
    }
}
