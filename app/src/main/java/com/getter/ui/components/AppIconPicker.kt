package com.getter.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.R
import com.getter.core.AppIcon
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.ui.theme.WallpaperColors

/** Chooses the home screen icon: Getter's logo, or the logo in the colours of the current theme. */
@Composable
fun AppIconPicker() {
    val matchesTheme by UserPreferencesManager.appIconMatchesTheme.collectAsStateWithLifecycle()
    val theme by UserPreferencesManager.themeChoice.collectAsStateWithLifecycle()
    val customHex by UserPreferencesManager.customThemePrimaryHex.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val wallpaper by remember { WallpaperColors.main(context) }.collectAsStateWithLifecycle()
    val look = remember(theme, customHex, wallpaper) { AppIcon.lookFor(context, theme, customHex) }

    Text(
        text = tr("App Icon"),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Text(
        text = tr("Your home screen updates when you leave Getter"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(10.dp))
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup()
    ) {
        IconChoice(
            label = tr("Getter logo"),
            selected = !matchesTheme,
            background = colorResource(R.color.ic_launcher_background),
            logo = R.drawable.ic_launcher_foreground,
            tint = null,
            onClick = { UserPreferencesManager.setAppIconMatchesTheme(false) },
            modifier = Modifier.weight(1f)
        )
        IconChoice(
            label = tr("Match theme"),
            selected = matchesTheme,
            background = Color(0xFF000000 or look.background.toLong()),
            logo = R.drawable.ic_launcher_monochrome,
            tint = Color(0xFF000000 or look.logo.toLong()),
            onClick = { UserPreferencesManager.setAppIconMatchesTheme(true) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun IconChoice(
    label: String,
    selected: Boolean,
    background: Color,
    logo: Int,
    tint: Color?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    val outline by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        label = "icon_choice_outline"
    )
    val fill by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
        label = "icon_choice_fill"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(shape)
            .background(fill)
            .border(if (selected) 2.dp else 1.dp, outline, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 14.dp)
    ) {
        val iconShape = RoundedCornerShape(16.dp)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .clip(iconShape)
                .background(background)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), iconShape)
        ) {
            // Icon artwork is 108 units wide and home screens show the middle 72.
            Image(
                painter = painterResource(logo),
                contentDescription = null,
                colorFilter = tint?.let { ColorFilter.tint(it) },
                modifier = Modifier.requiredSize(84.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        AutoFitText(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
