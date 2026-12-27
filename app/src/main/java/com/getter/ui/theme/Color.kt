package com.getter.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.getter.core.tr

enum class AppThemeStyle(
    private val displayNameSource: String,
    val isDark: Boolean,
    val previewPrimary: Color,
    val previewBackground: Color
) {
    OBSIDIAN_OLED("Obsidian", true, Color(0xFF388BFD), Color(0xFF090C10)),
    MIDNIGHT_INDIGO("Midnight", true, Color(0xFF818CF8), Color(0xFF0B0E17)),
    EMERALD_FOREST("Emerald", true, Color(0xFF10B981), Color(0xFF07110D)),
    CRIMSON_EMBER("Crimson", true, Color(0xFFF43F5E), Color(0xFF110A0C)),
    DAYLIGHT_SLATE("Daylight", false, Color(0xFF0969DA), Color(0xFFF8FAFC)),
    PAPER_SAND("Sand", false, Color(0xFFB45309), Color(0xFFFAF7F2)),
    MINT_BREEZE("Mint", false, Color(0xFF047857), Color(0xFFF0F9F5)),
    ROSE_QUARTZ("Rose", false, Color(0xFFBE185D), Color(0xFFFFF5F8)),
    LAVENDER_MIST("Lavender", false, Color(0xFF6D28D9), Color(0xFFF7F4FF)),
    PURE_AMOLED("Pure AMOLED", true, Color(0xFF00E5FF), Color(0xFF000000)),
    ROYAL_GOLD("24K Gold", true, Color(0xFFFFB300), Color(0xFF080705)),
    CYBER_SYNTH("Cyber Synth", true, Color(0xFFFF2E93), Color(0xFF070514)),
    ROYAL_AMETHYST("Amethyst", true, Color(0xFFB388FF), Color(0xFF0B0714)),
    MATERIAL_YOU_LIGHT("Material You (light)", false, Color(0xFF0969DA), Color(0xFFF8FAFC)),
    MATERIAL_YOU_DARK("Material You (dark)", true, Color(0xFF388BFD), Color(0xFF090C10)),
    CUSTOM("Custom", true, Color(0xFFAB47BC), Color(0xFF090C10));

    val displayName: String get() = tr(displayNameSource)

    companion object {
        fun fromName(raw: String?): AppThemeStyle {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OBSIDIAN_OLED
        }
    }
}

enum class AppFontFamily(
    private val displayNameSource: String
) {
    MODERN_SANS("Sans"),
    ROUNDED_CLEAN("System"),
    MONTSERRAT("Montserrat"),
    POPPINS_BOLD("Bold Sans"),
    BARLOW_HEAVY("Heavy Tech"),
    EDITORIAL_SERIF("Serif"),
    TECHNICAL_MONO("Mono"),
    CHAKRA_PETCH("Chakra Tech"),
    SPACE_GROTESK("Space Grotesk"),
    JETBRAINS_MONO("JetBrains"),
    ORBITRON("Orbitron");

    val displayName: String get() = tr(displayNameSource)

    companion object {
        val DEFAULT = CHAKRA_PETCH

        fun fromName(raw: String?): AppFontFamily {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DEFAULT
        }
    }
}

private val ObsidianColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF388BFD),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF132C4E),
    onPrimaryContainer = Color(0xFFCAE3FF),
    secondary = Color(0xFF8B949E),
    onSecondary = Color(0xFF0D1117),
    secondaryContainer = Color(0xFF1B212A),
    onSecondaryContainer = Color(0xFFD0D7DE),
    tertiary = Color(0xFF3FB950),
    onTertiary = Color(0xFF05200B),
    tertiaryContainer = Color(0xFF0F2D18),
    onTertiaryContainer = Color(0xFF7EE787),
    background = Color(0xFF090C10),
    onBackground = Color(0xFFF0F6FC),
    surface = Color(0xFF10151C),
    onSurface = Color(0xFFF0F6FC),
    surfaceVariant = Color(0xFF181F28),
    onSurfaceVariant = Color(0xFF8B949E),
    surfaceDim = Color(0xFF090C10),
    surfaceBright = Color(0xFF1E2631),
    surfaceContainerLowest = Color(0xFF070A0D),
    surfaceContainerLow = Color(0xFF0D1218),
    surfaceContainer = Color(0xFF131921),
    surfaceContainerHigh = Color(0xFF1A222C),
    surfaceContainerHighest = Color(0xFF232B36),
    outline = Color(0xFF2B333F),
    outlineVariant = Color(0xFF1C232C),
    error = Color(0xFFF85149),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF3D1418),
    onErrorContainer = Color(0xFFFFB4AB)
)

private val MidnightIndigoColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF818CF8),
    onPrimary = Color(0xFF0F1028),
    primaryContainer = Color(0xFF232752),
    onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF1B2036),
    onSecondaryContainer = Color(0xFFCBD5E1),
    tertiary = Color(0xFF22D3EE),
    onTertiary = Color(0xFF06252B),
    tertiaryContainer = Color(0xFF0E333E),
    onTertiaryContainer = Color(0xFFA5F3FC),
    background = Color(0xFF0A0D16),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF121725),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1B2235),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceDim = Color(0xFF090C14),
    surfaceBright = Color(0xFF212940),
    surfaceContainerLowest = Color(0xFF070A11),
    surfaceContainerLow = Color(0xFF0F1420),
    surfaceContainer = Color(0xFF151C2C),
    surfaceContainerHigh = Color(0xFF1D253A),
    surfaceContainerHighest = Color(0xFF262F48),
    outline = Color(0xFF2B344E),
    outlineVariant = Color(0xFF1D2437),
    error = Color(0xFFFB7185),
    onError = Color(0xFF2B070E),
    errorContainer = Color(0xFF42121D),
    onErrorContainer = Color(0xFFFFCCD4)
)

private val EmeraldForestColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF10B981),
    onPrimary = Color(0xFF032016),
    primaryContainer = Color(0xFF0D3829),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = Color(0xFF8CA39A),
    onSecondary = Color(0xFF081410),
    secondaryContainer = Color(0xFF15251F),
    onSecondaryContainer = Color(0xFFD1E2DB),
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF032317),
    tertiaryContainer = Color(0xFF0C3627),
    onTertiaryContainer = Color(0xFF6EE7B7),
    background = Color(0xFF06100C),
    onBackground = Color(0xFFECFDF5),
    surface = Color(0xFF0D1A15),
    onSurface = Color(0xFFECFDF5),
    surfaceVariant = Color(0xFF152720),
    onSurfaceVariant = Color(0xFF8CA39A),
    surfaceDim = Color(0xFF050D0A),
    surfaceBright = Color(0xFF1B3027),
    surfaceContainerLowest = Color(0xFF040A08),
    surfaceContainerLow = Color(0xFF0A1510),
    surfaceContainer = Color(0xFF101F19),
    surfaceContainerHigh = Color(0xFF172B23),
    surfaceContainerHighest = Color(0xFF1E362C),
    outline = Color(0xFF243C32),
    outlineVariant = Color(0xFF172921),
    error = Color(0xFFF87171),
    onError = Color(0xFF2B0808),
    errorContainer = Color(0xFF441616),
    onErrorContainer = Color(0xFFFECACA)
)

private val CrimsonEmberColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFF43F5E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF4A1421),
    onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = Color(0xFFA69396),
    onSecondary = Color(0xFF191012),
    secondaryContainer = Color(0xFF271A1D),
    onSecondaryContainer = Color(0xFFE5D4D7),
    tertiary = Color(0xFFFB923C),
    onTertiary = Color(0xFF2D1403),
    tertiaryContainer = Color(0xFF46220B),
    onTertiaryContainer = Color(0xFFFED7AA),
    background = Color(0xFF10090B),
    onBackground = Color(0xFFFAF2F4),
    surface = Color(0xFF181013),
    onSurface = Color(0xFFFAF2F4),
    surfaceVariant = Color(0xFF24171B),
    onSurfaceVariant = Color(0xFFA69396),
    surfaceDim = Color(0xFF0D0709),
    surfaceBright = Color(0xFF2E1E23),
    surfaceContainerLowest = Color(0xFF0A0507),
    surfaceContainerLow = Color(0xFF140D0F),
    surfaceContainer = Color(0xFF1C1316),
    surfaceContainerHigh = Color(0xFF261A1E),
    surfaceContainerHighest = Color(0xFF322227),
    outline = Color(0xFF3C292F),
    outlineVariant = Color(0xFF2A1C20),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2E0808),
    errorContainer = Color(0xFF4A1616),
    onErrorContainer = Color(0xFFFFD6D6)
)

private val DaylightSlateColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF0969DA),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDF4FF),
    onPrimaryContainer = Color(0xFF0550AE),
    secondary = Color(0xFF475569),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF1A7F37),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDAFBE1),
    onTertiaryContainer = Color(0xFF0F5323),
    background = Color(0xFFF4F7FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEDF2F7),
    onSurfaceVariant = Color(0xFF5A6779),
    surfaceDim = Color(0xFFE6ECF3),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE8EEF5),
    surfaceContainerHighest = Color(0xFFE0E7F0),
    outline = Color(0xFFD6DFEA),
    outlineVariant = Color(0xFFEAF0F6),
    error = Color(0xFFCF222E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFEBE9),
    onErrorContainer = Color(0xFF82071E)
)

private val PaperSandColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFFB45309),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFEF3C7),
    onPrimaryContainer = Color(0xFF78350F),
    secondary = Color(0xFF57534E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE7E2DA),
    onSecondaryContainer = Color(0xFF292524),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCCFBF1),
    onTertiaryContainer = Color(0xFF115E59),
    background = Color(0xFFF7F3EC),
    onBackground = Color(0xFF1C1917),
    surface = Color(0xFFFFFDF9),
    onSurface = Color(0xFF1C1917),
    surfaceVariant = Color(0xFFF1ECE3),
    onSurfaceVariant = Color(0xFF736B65),
    surfaceDim = Color(0xFFEBE4D8),
    surfaceBright = Color(0xFFFFFEFC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAF7F1),
    surfaceContainer = Color(0xFFF3EEE5),
    surfaceContainerHigh = Color(0xFFECE5DA),
    surfaceContainerHighest = Color(0xFFE5DDD0),
    outline = Color(0xFFE0D7C9),
    outlineVariant = Color(0xFFEEE8DC),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val MintBreezeColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF047857),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD1FAE5),
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = Color(0xFF4B6359),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDEBE4),
    onSecondaryContainer = Color(0xFF14261F),
    tertiary = Color(0xFF0E7490),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCFFAFE),
    onTertiaryContainer = Color(0xFF164E63),
    background = Color(0xFFF0F7F3),
    onBackground = Color(0xFF10211A),
    surface = Color(0xFFFCFFFD),
    onSurface = Color(0xFF10211A),
    surfaceVariant = Color(0xFFE6F0EB),
    onSurfaceVariant = Color(0xFF586A62),
    surfaceDim = Color(0xFFDCE8E1),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5FAF7),
    surfaceContainer = Color(0xFFEBF4EF),
    surfaceContainerHigh = Color(0xFFE2EEE8),
    surfaceContainerHighest = Color(0xFFD9E7DF),
    outline = Color(0xFFCCDDD4),
    outlineVariant = Color(0xFFE2EEE8),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val RoseQuartzColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFFBE185D),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFCE7F3),
    onPrimaryContainer = Color(0xFF831843),
    secondary = Color(0xFF6B5560),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF3E4EA),
    onSecondaryContainer = Color(0xFF2B1822),
    tertiary = Color(0xFF9A3412),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFEDD5),
    onTertiaryContainer = Color(0xFF7C2D12),
    background = Color(0xFFFFF5F8),
    onBackground = Color(0xFF26151C),
    surface = Color(0xFFFFFCFD),
    onSurface = Color(0xFF26151C),
    surfaceVariant = Color(0xFFF8E9EF),
    onSurfaceVariant = Color(0xFF75626A),
    surfaceDim = Color(0xFFF0DDE5),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF9FB),
    surfaceContainer = Color(0xFFFCEFF4),
    surfaceContainerHigh = Color(0xFFF7E5ED),
    surfaceContainerHighest = Color(0xFFF1DBE5),
    outline = Color(0xFFEBD3DD),
    outlineVariant = Color(0xFFF6E6EC),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val LavenderMistColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF6D28D9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF4C1D95),
    secondary = Color(0xFF5E5873),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8E3F3),
    onSecondaryContainer = Color(0xFF211C33),
    tertiary = Color(0xFF0F766E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCCFBF1),
    onTertiaryContainer = Color(0xFF115E59),
    background = Color(0xFFF6F3FD),
    onBackground = Color(0xFF1B1630),
    surface = Color(0xFFFDFCFF),
    onSurface = Color(0xFF1B1630),
    surfaceVariant = Color(0xFFEEEAF8),
    onSurfaceVariant = Color(0xFF665F7C),
    surfaceDim = Color(0xFFE3DEF1),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAF8FE),
    surfaceContainer = Color(0xFFF1EDFA),
    surfaceContainerHigh = Color(0xFFE9E4F5),
    surfaceContainerHighest = Color(0xFFE0DAF0),
    outline = Color(0xFFD7CFEA),
    outlineVariant = Color(0xFFEAE5F6),
    error = Color(0xFFDC2626),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val PureAmoledColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF00E5FF),
    onPrimary = Color(0xFF001418),
    primaryContainer = Color(0xFF042B34),
    onPrimaryContainer = Color(0xFF9AF3FF),
    secondary = Color(0xFF8CA3B8),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF0D141C),
    onSecondaryContainer = Color(0xFFD6E4F0),
    tertiary = Color(0xFF00E676),
    onTertiary = Color(0xFF001B0D),
    tertiaryContainer = Color(0xFF032917),
    onTertiaryContainer = Color(0xFF9EFFCA),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5FAFF),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF5FAFF),
    surfaceVariant = Color(0xFF0A1017),
    onSurfaceVariant = Color(0xFF8BA0B5),
    surfaceDim = Color(0xFF000000),
    surfaceBright = Color(0xFF101822),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF000000),
    surfaceContainer = Color(0xFF060A0F),
    surfaceContainerHigh = Color(0xFF0B1118),
    surfaceContainerHighest = Color(0xFF111A24),
    outline = Color(0xFF1C2C3D),
    outlineVariant = Color(0xFF121C27),
    error = Color(0xFFFF5252),
    onError = Color(0xFF1A0000),
    errorContainer = Color(0xFF2D0707),
    onErrorContainer = Color(0xFFFFB4AB)
)

private val RoyalGoldColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFFFB300),
    onPrimary = Color(0xFF1C1200),
    primaryContainer = Color(0xFF3E2A02),
    onPrimaryContainer = Color(0xFFFFE082),
    secondary = Color(0xFFD7C6A5),
    onSecondary = Color(0xFF141008),
    secondaryContainer = Color(0xFF221C11),
    onSecondaryContainer = Color(0xFFEDE2CC),
    tertiary = Color(0xFFFFD54F),
    onTertiary = Color(0xFF1E1600),
    tertiaryContainer = Color(0xFF332604),
    onTertiaryContainer = Color(0xFFFFECB3),
    background = Color(0xFF080705),
    onBackground = Color(0xFFFCF7EC),
    surface = Color(0xFF110F0A),
    onSurface = Color(0xFFFCF7EC),
    surfaceVariant = Color(0xFF1C170E),
    onSurfaceVariant = Color(0xFFB4A78F),
    surfaceDim = Color(0xFF060503),
    surfaceBright = Color(0xFF262014),
    surfaceContainerLowest = Color(0xFF050402),
    surfaceContainerLow = Color(0xFF0E0C08),
    surfaceContainer = Color(0xFF16130C),
    surfaceContainerHigh = Color(0xFF1F1A11),
    surfaceContainerHighest = Color(0xFF2A2317),
    outline = Color(0xFF423620),
    outlineVariant = Color(0xFF282114),
    error = Color(0xFFF87171),
    onError = Color(0xFF2A0707),
    errorContainer = Color(0xFF421414),
    onErrorContainer = Color(0xFFFECACA)
)

private val CyberSynthColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFFF2E93),
    onPrimary = Color(0xFF260013),
    primaryContainer = Color(0xFF4A072A),
    onPrimaryContainer = Color(0xFFFFC1E3),
    secondary = Color(0xFF9F96C9),
    onSecondary = Color(0xFF0F0B22),
    secondaryContainer = Color(0xFF191336),
    onSecondaryContainer = Color(0xFFE0DBFA),
    tertiary = Color(0xFF00F5D4),
    onTertiary = Color(0xFF00211C),
    tertiaryContainer = Color(0xFF03362F),
    onTertiaryContainer = Color(0xFFA2FFF0),
    background = Color(0xFF070514),
    onBackground = Color(0xFFF6F2FF),
    surface = Color(0xFF0E0A21),
    onSurface = Color(0xFFF6F2FF),
    surfaceVariant = Color(0xFF171133),
    onSurfaceVariant = Color(0xFFA197C8),
    surfaceDim = Color(0xFF05030E),
    surfaceBright = Color(0xFF221A45),
    surfaceContainerLowest = Color(0xFF04020C),
    surfaceContainerLow = Color(0xFF0B081B),
    surfaceContainer = Color(0xFF120D29),
    surfaceContainerHigh = Color(0xFF1A1438),
    surfaceContainerHighest = Color(0xFF231C4A),
    outline = Color(0xFF362A63),
    outlineVariant = Color(0xFF221A40),
    error = Color(0xFFFF5E7E),
    onError = Color(0xFF2B000A),
    errorContainer = Color(0xFF450D1A),
    onErrorContainer = Color(0xFFFFC9D4)
)

private val RoyalAmethystColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFB388FF),
    onPrimary = Color(0xFF1D0A42),
    primaryContainer = Color(0xFF311B61),
    onPrimaryContainer = Color(0xFFE8DCFF),
    secondary = Color(0xFFACA2C4),
    onSecondary = Color(0xFF151022),
    secondaryContainer = Color(0xFF211A33),
    onSecondaryContainer = Color(0xFFE3DCF2),
    tertiary = Color(0xFFF472B6),
    onTertiary = Color(0xFF2B071B),
    tertiaryContainer = Color(0xFF471230),
    onTertiaryContainer = Color(0xFFFBCFE8),
    background = Color(0xFF0B0714),
    onBackground = Color(0xFFF7F2FF),
    surface = Color(0xFF120C20),
    onSurface = Color(0xFFF7F2FF),
    surfaceVariant = Color(0xFF1C1430),
    onSurfaceVariant = Color(0xFFA99BC7),
    surfaceDim = Color(0xFF08050F),
    surfaceBright = Color(0xFF271D40),
    surfaceContainerLowest = Color(0xFF06040C),
    surfaceContainerLow = Color(0xFF0F0A1B),
    surfaceContainer = Color(0xFF171028),
    surfaceContainerHigh = Color(0xFF201736),
    surfaceContainerHighest = Color(0xFF2A1F45),
    outline = Color(0xFF3A2B5C),
    outlineVariant = Color(0xFF251B3B),
    error = Color(0xFFF87171),
    onError = Color(0xFF2A0707),
    errorContainer = Color(0xFF421414),
    onErrorContainer = Color(0xFFFECACA)
)

fun parseHexColor(hex: String, defaultColor: Color = Color(0xFFAB47BC)): Color {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6 && clean.length != 8) return defaultColor
    return try {
        Color(android.graphics.Color.parseColor("#$clean"))
    } catch (_: Exception) {
        defaultColor
    }
}

fun Color.toHexRgb(): String {
    val r = (red * 255f).toInt().coerceIn(0, 255)
    val g = (green * 255f).toInt().coerceIn(0, 255)
    val b = (blue * 255f).toInt().coerceIn(0, 255)
    return String.format("#%02X%02X%02X", r, g, b)
}

fun buildCustomColorScheme(primary: Color, isDark: Boolean): ColorScheme {
    return if (isDark) {
        darkColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primary.copy(alpha = 0.28f),
            onPrimaryContainer = Color.White,
            secondary = primary.copy(alpha = 0.75f),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFF1C2129),
            onSecondaryContainer = Color(0xFFD0D7DE),
            tertiary = primary,
            onTertiary = Color.White,
            tertiaryContainer = primary.copy(alpha = 0.18f),
            onTertiaryContainer = Color.White,
            background = Color(0xFF090C10),
            onBackground = Color(0xFFF0F6FC),
            surface = Color(0xFF10151C),
            onSurface = Color(0xFFF0F6FC),
            surfaceVariant = Color(0xFF181F28),
            onSurfaceVariant = Color(0xFF8B949E),
            surfaceDim = Color(0xFF090C10),
            surfaceBright = Color(0xFF1E2631),
            surfaceContainerLowest = Color(0xFF070A0D),
            surfaceContainerLow = Color(0xFF0D1218),
            surfaceContainer = Color(0xFF131921),
            surfaceContainerHigh = Color(0xFF1A222C),
            surfaceContainerHighest = Color(0xFF232B36),
            outline = Color(0xFF2B333F),
            outlineVariant = Color(0xFF1C232C),
            error = Color(0xFFF85149),
            onError = Color.White,
            errorContainer = Color(0xFF3D1418),
            onErrorContainer = Color(0xFFFFB4AB)
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primary.copy(alpha = 0.18f),
            onPrimaryContainer = primary,
            secondary = Color(0xFF57606A),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFF1F5F9),
            onSecondaryContainer = Color(0xFF1E293B),
            tertiary = primary,
            onTertiary = Color.White,
            tertiaryContainer = primary.copy(alpha = 0.14f),
            onTertiaryContainer = primary,
            background = Color(0xFFF8FAFC),
            onBackground = Color(0xFF0F172A),
            surface = Color.White,
            onSurface = Color(0xFF0F172A),
            surfaceVariant = Color(0xFFF1F5F9),
            onSurfaceVariant = Color(0xFF64748B),
            surfaceDim = Color(0xFFE2E8F0),
            surfaceBright = Color.White,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF8FAFC),
            surfaceContainer = Color(0xFFF1F5F9),
            surfaceContainerHigh = Color(0xFFE2E8F0),
            surfaceContainerHighest = Color(0xFFCBD5E1),
            outline = Color(0xFFCBD5E1),
            outlineVariant = Color(0xFFE2E8F0),
            error = Color(0xFFDC2626),
            onError = Color.White,
            errorContainer = Color(0xFFFEE2E2),
            onErrorContainer = Color(0xFF991B1B)
        )
    }
}

fun colorSchemeForStyle(
    style: AppThemeStyle,
    customPrimary: Color = Color(0xFFAB47BC),
    customIsDark: Boolean = true
): ColorScheme {
    return when (style) {
        AppThemeStyle.OBSIDIAN_OLED -> ObsidianColorScheme
        AppThemeStyle.MIDNIGHT_INDIGO -> MidnightIndigoColorScheme
        AppThemeStyle.EMERALD_FOREST -> EmeraldForestColorScheme
        AppThemeStyle.CRIMSON_EMBER -> CrimsonEmberColorScheme
        AppThemeStyle.DAYLIGHT_SLATE -> DaylightSlateColorScheme
        AppThemeStyle.PAPER_SAND -> PaperSandColorScheme
        AppThemeStyle.MINT_BREEZE -> MintBreezeColorScheme
        AppThemeStyle.ROSE_QUARTZ -> RoseQuartzColorScheme
        AppThemeStyle.LAVENDER_MIST -> LavenderMistColorScheme
        AppThemeStyle.PURE_AMOLED -> PureAmoledColorScheme
        AppThemeStyle.ROYAL_GOLD -> RoyalGoldColorScheme
        AppThemeStyle.CYBER_SYNTH -> CyberSynthColorScheme
        AppThemeStyle.ROYAL_AMETHYST -> RoyalAmethystColorScheme
        // Only seen where Android has no colours of its own to give.
        AppThemeStyle.MATERIAL_YOU_LIGHT -> DaylightSlateColorScheme
        AppThemeStyle.MATERIAL_YOU_DARK -> ObsidianColorScheme
        AppThemeStyle.CUSTOM -> buildCustomColorScheme(customPrimary, customIsDark)
    }
}
