package com.getter.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.ui.screens.SettingsQuickSwitchRow
import com.getter.ui.theme.AppThemeStyle
import com.getter.ui.theme.ThemeChoice
import com.getter.ui.theme.WallpaperColors
import com.getter.ui.theme.availableThemes
import com.getter.ui.theme.fits
import com.getter.ui.theme.isMaterialYou
import com.getter.ui.theme.parseHexColor

/** True while the phone itself is in dark mode, whatever Getter's theme is. */
@Composable
internal fun phoneIsDark(): Boolean =
    LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

/** The name of the chosen theme for the line under "Appearance". */
@Composable
internal fun themeSummary(): String {
    val choice by UserPreferencesManager.themeChoice.collectAsStateWithLifecycle()
    return if (choice.followsPhone) tr("Automatic") else choice.single.displayName
}

/** Chooses one theme, or a light and a dark one that change with the phone. */
@Composable
internal fun ThemePicker() {
    val choice by UserPreferencesManager.themeChoice.collectAsStateWithLifecycle()
    val phoneIsDark = phoneIsDark()
    fun set(new: ThemeChoice) = UserPreferencesManager.setThemeChoice(new)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsQuickSwitchRow(
            title = tr("Match phone's light & dark mode"),
            subtitle = tr("Getter turns light or dark together with your phone"),
            checked = choice.followsPhone,
            onCheckedChange = { set(choice.following(it, phoneIsDark)) }
        )
        if (choice.followsPhone) {
            PaletteRow(tr("Light theme"), choice.lightStyle, brightness = false, customIsDark = false) { style, _ ->
                set(choice.copy(light = style))
            }
            PaletteRow(tr("Dark theme"), choice.darkStyle, brightness = true, customIsDark = true) { style, _ ->
                set(choice.copy(dark = style))
            }
        } else {
            PaletteRow(tr("Color Palette"), choice.single, brightness = null, customIsDark = choice.customIsDark) { style, isDark ->
                set(choice.copy(single = style, customIsDark = isDark))
            }
        }
    }
}

/** [brightness] limits the row to dark or light themes; null shows them all. */
@Composable
private fun PaletteRow(
    title: String,
    selected: AppThemeStyle,
    brightness: Boolean?,
    customIsDark: Boolean,
    onPick: (style: AppThemeStyle, customIsDark: Boolean) -> Unit
) {
    val customHex by UserPreferencesManager.customThemePrimaryHex.collectAsStateWithLifecycle()
    var customizing by rememberSaveable { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (selected == AppThemeStyle.CUSTOM) {
                CustomizeButton { customizing = true }
            } else {
                Text(
                    text = selected.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .selectableGroup()
                .padding(vertical = 4.dp)
        ) {
            availableThemes.filter { brightness == null || it.fits(brightness) }.forEach { style ->
                ThemeSwatch(style, selected == style, customHex, customIsDark) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onPick(style, customIsDark)
                    if (style == AppThemeStyle.CUSTOM) customizing = true
                }
            }
        }
    }

    if (customizing) {
        CustomColorPaletteDialog(
            initialHex = customHex,
            initialIsDark = customIsDark,
            canChooseBrightness = brightness == null,
            onDismiss = { customizing = false },
            onApply = { hex, isDark ->
                UserPreferencesManager.setCustomThemePrimaryHex(hex)
                onPick(AppThemeStyle.CUSTOM, isDark)
                customizing = false
            }
        )
    }
}

@Composable
private fun CustomizeButton(onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(14.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(tr("Customize"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ThemeSwatch(
    style: AppThemeStyle,
    selected: Boolean,
    customHex: String,
    customIsDark: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val wallpaper by remember { WallpaperColors.main(context) }.collectAsStateWithLifecycle()
    val phoneColors = remember(style, configuration, wallpaper) {
        if (style.isMaterialYou) WallpaperColors.scheme(context, style.isDark) else null
    }
    val accent = when {
        phoneColors != null -> phoneColors.primary
        style == AppThemeStyle.CUSTOM -> parseHexColor(customHex)
        else -> style.previewPrimary
    }
    val background = when {
        phoneColors != null -> phoneColors.background
        style == AppThemeStyle.CUSTOM -> if (customIsDark) Color(0xFF090C10) else Color(0xFFF8FAFC)
        else -> style.previewBackground
    }
    val sign = when {
        style == AppThemeStyle.CUSTOM -> Icons.Default.Palette
        style.isMaterialYou -> Icons.Default.Wallpaper
        selected -> Icons.Default.Check
        else -> null
    }
    val name = style.displayName
    val scheme = MaterialTheme.colorScheme

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(if (selected) scheme.primary.copy(alpha = 0.15f) else Color.Transparent)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.5f),
                shape = CircleShape
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(background)
                .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.25f), CircleShape)
        ) {
            val isLarge = style == AppThemeStyle.CUSTOM || style.isMaterialYou
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(if (isLarge) 20.dp else 16.dp)
                    .clip(CircleShape)
                    .background(accent)
            ) {
                if (sign != null) {
                    Icon(
                        imageVector = sign,
                        contentDescription = null,
                        tint = phoneColors?.onPrimary ?: Color.White,
                        modifier = Modifier.size(if (isLarge) 12.dp else 10.dp)
                    )
                }
            }
        }
    }
}
