package com.getter.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import com.getter.R

private val MontserratFontFamily = FontFamily(
    Font(R.font.montserrat_regular, FontWeight.Normal),
    Font(R.font.montserrat_semibold, FontWeight.Medium),
    Font(R.font.montserrat_semibold, FontWeight.SemiBold),
    Font(R.font.montserrat_bold, FontWeight.Bold),
    Font(R.font.montserrat_bold, FontWeight.ExtraBold)
)

private val PoppinsBoldFontFamily = FontFamily(
    Font(R.font.poppins_medium, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_bold, FontWeight.SemiBold),
    Font(R.font.poppins_extrabold, FontWeight.Bold),
    Font(R.font.poppins_extrabold, FontWeight.ExtraBold)
)

private val BarlowHeavyFontFamily = FontFamily(
    Font(R.font.barlow_semibold, FontWeight.Normal),
    Font(R.font.barlow_semibold, FontWeight.Medium),
    Font(R.font.barlow_bold, FontWeight.SemiBold),
    Font(R.font.barlow_extrabold, FontWeight.Bold),
    Font(R.font.barlow_extrabold, FontWeight.ExtraBold)
)

private val ChakraPetchFontFamily = FontFamily(
    Font(R.font.chakra_petch_medium, FontWeight.Normal),
    Font(R.font.chakra_petch_medium, FontWeight.Medium),
    Font(R.font.chakra_petch_semibold, FontWeight.SemiBold),
    Font(R.font.chakra_petch_bold, FontWeight.Bold),
    Font(R.font.chakra_petch_bold, FontWeight.ExtraBold)
)

@OptIn(ExperimentalTextApi::class)
private val SpaceGroteskFontFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(450))),
    Font(R.font.space_grotesk, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.space_grotesk, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.space_grotesk, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.space_grotesk, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)

@OptIn(ExperimentalTextApi::class)
private val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(450))),
    Font(R.font.jetbrains_mono, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.jetbrains_mono, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.jetbrains_mono, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.jetbrains_mono, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800)))
)

@OptIn(ExperimentalTextApi::class)
private val OrbitronFontFamily = FontFamily(
    Font(R.font.orbitron, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.orbitron, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.orbitron, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    Font(R.font.orbitron, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(800))),
    Font(R.font.orbitron, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(900)))
)

fun fontFamilyForChoice(fontChoice: AppFontFamily): FontFamily {
    return when (fontChoice) {
        AppFontFamily.MODERN_SANS -> FontFamily.SansSerif
        AppFontFamily.ROUNDED_CLEAN -> FontFamily.Default
        AppFontFamily.MONTSERRAT -> MontserratFontFamily
        AppFontFamily.POPPINS_BOLD -> PoppinsBoldFontFamily
        AppFontFamily.BARLOW_HEAVY -> BarlowHeavyFontFamily
        AppFontFamily.EDITORIAL_SERIF -> FontFamily.Serif
        AppFontFamily.TECHNICAL_MONO -> FontFamily.Monospace
        AppFontFamily.CHAKRA_PETCH -> ChakraPetchFontFamily
        AppFontFamily.SPACE_GROTESK -> SpaceGroteskFontFamily
        AppFontFamily.JETBRAINS_MONO -> JetBrainsMonoFontFamily
        AppFontFamily.ORBITRON -> OrbitronFontFamily
    }
}

fun buildTypography(fontChoice: AppFontFamily): Typography {
    val primaryFamily = fontFamilyForChoice(fontChoice)
    val numericFamily = if (fontChoice == AppFontFamily.EDITORIAL_SERIF) {
        FontFamily.SansSerif
    } else {
        primaryFamily
    }
    val isBoldPreset = fontChoice == AppFontFamily.POPPINS_BOLD ||
        fontChoice == AppFontFamily.BARLOW_HEAVY ||
        fontChoice == AppFontFamily.CHAKRA_PETCH ||
        fontChoice == AppFontFamily.ORBITRON
    // Never below zero: joined letters, as in Hindi, then need more room than was measured, and short words end in "…".
    val titleTracking = if (fontChoice == AppFontFamily.ORBITRON) 0.4.sp else 0.sp
    // Styles not set below keep Material's sizes but must still use the chosen font: pop-up titles
    // use headlineSmall, for example.
    val base = Typography()
    val headingWeight = if (isBoldPreset) FontWeight.Bold else FontWeight.SemiBold
    fun heading(style: TextStyle) = style.copy(fontFamily = primaryFamily, fontWeight = headingWeight, letterSpacing = 0.sp)

    return Typography(
        displayLarge = heading(base.displayLarge),
        displayMedium = heading(base.displayMedium),
        displaySmall = heading(base.displaySmall),
        headlineLarge = heading(base.headlineLarge),
        headlineSmall = heading(base.headlineSmall),
        headlineMedium = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = if (isBoldPreset) FontWeight.ExtraBold else FontWeight.Bold,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            letterSpacing = if (fontChoice == AppFontFamily.ORBITRON) 0.3.sp else 0.sp
        ),
        titleLarge = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = if (isBoldPreset) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            letterSpacing = titleTracking
        ),
        titleMedium = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = if (isBoldPreset) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 15.sp,
            lineHeight = 21.sp,
            letterSpacing = 0.sp
        ),
        titleSmall = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = if (isBoldPreset) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 14.sp,
            lineHeight = 19.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = if (isBoldPreset) FontWeight.Medium else FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 22.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = if (isBoldPreset) FontWeight.Medium else FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 18.sp
        ),
        bodySmall = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp
        ),
        labelLarge = TextStyle(
            fontFamily = primaryFamily,
            fontWeight = if (isBoldPreset) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 18.sp
        ),
        labelMedium = TextStyle(
            fontFamily = numericFamily,
            fontWeight = if (isBoldPreset) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.1.sp
        ),
        labelSmall = TextStyle(
            fontFamily = numericFamily,
            fontWeight = if (isBoldPreset) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            letterSpacing = 0.1.sp
        )
    )
}

@Composable
private fun animColor(target: Color, label: String): Color {
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 240),
        label = label
    )
    return color
}

@Composable
private fun animatedColorScheme(target: ColorScheme): ColorScheme {
    return target.copy(
        primary = animColor(target.primary, "primary"),
        onPrimary = animColor(target.onPrimary, "onPrimary"),
        primaryContainer = animColor(target.primaryContainer, "primaryContainer"),
        onPrimaryContainer = animColor(target.onPrimaryContainer, "onPrimaryContainer"),
        secondary = animColor(target.secondary, "secondary"),
        secondaryContainer = animColor(target.secondaryContainer, "secondaryContainer"),
        onSecondaryContainer = animColor(target.onSecondaryContainer, "onSecondaryContainer"),
        tertiary = animColor(target.tertiary, "tertiary"),
        tertiaryContainer = animColor(target.tertiaryContainer, "tertiaryContainer"),
        onTertiaryContainer = animColor(target.onTertiaryContainer, "onTertiaryContainer"),
        background = animColor(target.background, "background"),
        onBackground = animColor(target.onBackground, "onBackground"),
        surface = animColor(target.surface, "surface"),
        onSurface = animColor(target.onSurface, "onSurface"),
        surfaceVariant = animColor(target.surfaceVariant, "surfaceVariant"),
        onSurfaceVariant = animColor(target.onSurfaceVariant, "onSurfaceVariant"),
        surfaceContainerLowest = animColor(target.surfaceContainerLowest, "surfaceContainerLowest"),
        surfaceContainerLow = animColor(target.surfaceContainerLow, "surfaceContainerLow"),
        surfaceContainer = animColor(target.surfaceContainer, "surfaceContainer"),
        surfaceContainerHigh = animColor(target.surfaceContainerHigh, "surfaceContainerHigh"),
        surfaceContainerHighest = animColor(target.surfaceContainerHighest, "surfaceContainerHighest"),
        outline = animColor(target.outline, "outline"),
        outlineVariant = animColor(target.outlineVariant, "outlineVariant"),
        error = animColor(target.error, "error"),
        errorContainer = animColor(target.errorContainer, "errorContainer"),
        onErrorContainer = animColor(target.onErrorContainer, "onErrorContainer")
    )
}

@Composable
fun GetterTheme(
    theme: ActiveTheme,
    fontChoice: AppFontFamily = AppFontFamily.DEFAULT,
    customPrimary: Color = Color(0xFFAB47BC),
    content: @Composable () -> Unit
) {
    val isDark = theme.isDark
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val usesWallpaper = theme.style.isMaterialYou
    val wallpaper by remember(usesWallpaper) {
        if (usesWallpaper) WallpaperColors.main(context) else MutableStateFlow(null)
    }.collectAsStateWithLifecycle()
    val targetScheme = remember(theme, customPrimary, configuration, wallpaper) {
        (if (theme.style.isMaterialYou) WallpaperColors.scheme(context, isDark) else null)
            ?: colorSchemeForStyle(theme.style, customPrimary, isDark)
    }
    val smoothColorScheme = animatedColorScheme(targetScheme)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.Transparent.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.Transparent.toArgb()
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !isDark
            insetsController.isAppearanceLightNavigationBars = !isDark
            // Websites with a light and a dark version read this.
            window.context.theme.applyStyle(if (isDark) R.style.DarkWebsites else R.style.LightWebsites, true)
        }
    }

    MaterialTheme(
        colorScheme = smoothColorScheme,
        typography = buildTypography(fontChoice),
        content = content
    )
}
