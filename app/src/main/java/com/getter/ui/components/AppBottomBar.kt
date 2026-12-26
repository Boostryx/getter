package com.getter.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.getter.ui.navigation.AppDestination
import com.getter.ui.navigation.NavDestinationIcon

/** The tabs at the bottom of a phone held upright. */
@Composable
fun AppBottomBar(
    selected: AppDestination,
    onSelect: (AppDestination) -> Unit,
    windowInsets: WindowInsets = NavigationBarDefaults.windowInsets
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(windowInsets)
                .height(72.dp)
                .selectableGroup()
        ) {
            AppDestination.entries.forEach { destination ->
                val isSelected = destination == selected
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = isSelected,
                            role = Role.Tab,
                            interactionSource = null,
                            indication = null,
                            onClick = { onSelect(destination) }
                        )
                ) {
                    val background by animateColorAsState(tabBackground(destination, isSelected), label = "tab_background")
                    val tint by animateColorAsState(tabTint(destination, isSelected), label = "tab_tint")
                    val isSearch = destination == AppDestination.SEARCH
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(width = if (isSearch) 64.dp else 52.dp, height = if (isSearch) 42.dp else 34.dp)
                            .clip(CircleShape)
                            .background(background)
                    ) {
                        NavDestinationIcon(destination = destination, selected = isSelected, tint = tint)
                    }
                }
            }
        }
    }
}

/** Search keeps a quiet tile and a coloured icon while another tab is open, so it is easy to find. */
@Composable
internal fun tabBackground(destination: AppDestination, isSelected: Boolean): Color = when {
    isSelected -> MaterialTheme.colorScheme.primaryContainer
    destination == AppDestination.SEARCH -> MaterialTheme.colorScheme.surfaceContainerHighest
    else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0f)
}

@Composable
internal fun tabTint(destination: AppDestination, isSelected: Boolean): Color = when {
    isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
    destination == AppDestination.SEARCH -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}
