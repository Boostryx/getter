package com.getter.ui.components

import com.getter.ui.navigation.AppDestination
import com.getter.ui.navigation.NavDestinationIcon
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/** Where the side bar puts its tabs, worked out from the height it has. */
internal data class RailLayout(val roomy: Boolean, val headerHeight: Dp, val itemHeight: Dp, val gap: Dp) {
    /** Height of [count] tabs with the gaps between them. */
    fun tabsHeight(count: Int): Dp = itemHeight * count + gap * (count - 1)
}

/**
 * Tall screens get tall tabs that spread out with the height; short ones (a phone on its side) get
 * smaller, closer ones. The gap is capped so the tabs still read as one group.
 */
internal fun railLayout(height: Dp, count: Int): RailLayout {
    val header = 72.dp
    val tall = 76.dp
    // The header's height is kept free at the bottom too, which centres the tabs on the screen.
    val free = height - header * 2 - tall * count
    if (free >= 8.dp * (count + 1)) {
        return RailLayout(true, header, tall, (free / (count + 1)).coerceAtMost(48.dp))
    }
    val smallHeader = 60.dp
    val small = ((height - smallHeader) / count - 8.dp).coerceIn(48.dp, 60.dp)
    val smallFree = height - smallHeader - small * count
    return RailLayout(false, smallHeader, small, (smallFree / (count + 1)).coerceIn(0.dp, 16.dp))
}

/** The side bar on tablets and in landscape. One highlight glides between the tabs, which never move. */
@Composable
fun AppNavigationRail(
    selected: AppDestination,
    onSelect: (AppDestination) -> Unit,
    windowInsets: WindowInsets,
    showAction: Boolean,
    action: @Composable () -> Unit
) {
    val destinations = AppDestination.entries
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxHeight()) {
        BoxWithConstraints(
            modifier = Modifier
                .windowInsetsPadding(windowInsets)
                .fillMaxHeight()
                .width(80.dp)
        ) {
            val layout = railLayout(maxHeight, destinations.size)
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxHeight()) {
                // The space stays reserved when the button is hidden, so the tabs keep their place.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(layout.headerHeight)
                        .fillMaxWidth()
                ) {
                    // Qualified call: inside Column the ColumnScope overload would be picked.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showAction,
                        enter = fadeIn() + scaleIn(initialScale = 0.7f),
                        exit = fadeOut() + scaleOut(targetScale = 0.7f)
                    ) { action() }
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    RailTabs(destinations, selected, onSelect, layout)
                }
                if (layout.roomy) Spacer(Modifier.height(layout.headerHeight))
            }
        }
    }
}

@Composable
private fun RailTabs(
    destinations: List<AppDestination>,
    selected: AppDestination,
    onSelect: (AppDestination) -> Unit,
    layout: RailLayout
) {
    val itemWidth = if (layout.roomy) 48.dp else 40.dp
    val highlightY by animateDpAsState(
        targetValue = (layout.itemHeight + layout.gap) * destinations.indexOf(selected),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "rail_highlight"
    )
    Box(modifier = Modifier.size(itemWidth, layout.tabsHeight(destinations.size))) {
        Box(
            Modifier
                .offset { IntOffset(0, highlightY.roundToPx()) }
                .size(itemWidth, layout.itemHeight)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(layout.gap),
            modifier = Modifier.selectableGroup()
        ) {
            destinations.forEach { destination ->
                val isSelected = destination == selected
                val tint by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    label = "rail_tint"
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(itemWidth, layout.itemHeight)
                        .clip(CircleShape)
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(destination) })
                ) {
                    NavDestinationIcon(destination = destination, selected = isSelected, tint = tint)
                }
            }
        }
    }
}
