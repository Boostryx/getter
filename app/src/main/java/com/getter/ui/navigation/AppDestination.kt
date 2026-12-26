package com.getter.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.getter.core.tr

enum class AppDestination(
    private val labelSource: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val iconSize: Dp = 24.dp
) {
    DOWNLOADS("Downloads", Icons.Filled.Download, Icons.Outlined.Download, 24.dp),
    TORRENTS("Torrents", Icons.Filled.Hub, Icons.Outlined.Hub, 20.dp),
    SEARCH("Search", Icons.Filled.Search, Icons.Outlined.Search, 26.dp),
    BROWSER("Browser", Icons.Filled.Language, Icons.Outlined.Language, 24.dp),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, 24.dp);

    val label: String get() = tr(labelSource)
}

/**
 * Material 3 sizes the selected-tab pill from the icon slot, so every destination gets the same 24dp slot
 * and smaller glyphs are centred inside it. Without this the Torrents pill came out smaller than the rest.
 */
@Composable
internal fun NavDestinationIcon(destination: AppDestination, selected: Boolean, tint: Color = LocalContentColor.current) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(NAV_ICON_SLOT)
    ) {
        Icon(
            imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
            contentDescription = destination.label,
            tint = tint,
            modifier = Modifier.size(destination.iconSize)
        )
    }
}

private val NAV_ICON_SLOT = 24.dp
