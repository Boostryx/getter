package com.getter.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getter.AppDestination
import com.getter.NavDestinationIcon

/** Where the side bar puts its tabs, worked out from the height it has. */
internal data class RailLayout(val showLabels: Boolean, val headerHeight: Dp, val itemHeight: Dp, val gap: Dp) {
    /** Height of [count] tabs with the gaps between them. */
    fun tabsHeight(count: Int): Dp = itemHeight * count + gap * (count - 1)
}

/**
 * Tall screens get labelled tabs that spread out with the height; short ones (a phone on its side) get
 * icons only. The gap is capped so the tabs still read as one group.
 */
internal fun railLayout(height: Dp, count: Int, fontScale: Float): RailLayout {
    val labelled = 68.dp * fontScale.coerceIn(1f, 1.35f)
    val roomyHeader = 72.dp
    if (height >= roomyHeader * 2 + labelled * count + 8.dp * (count + 1)) {
        val free = height - roomyHeader * 2 - labelled * count
        return RailLayout(true, roomyHeader, labelled, (free / (count + 1)).coerceIn(8.dp, 56.dp))
    }
    val header = 60.dp
    val free = height - header - 48.dp * count
    return RailLayout(false, header, 48.dp, (free / (count + 1)).coerceIn(0.dp, 16.dp))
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
    val fontScale = LocalDensity.current.fontScale
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxHeight()) {
        BoxWithConstraints(
            modifier = Modifier
                .windowInsetsPadding(windowInsets)
                .fillMaxHeight()
                .width(92.dp)
        ) {
            val layout = railLayout(maxHeight, destinations.size, fontScale)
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
                if (layout.showLabels) Spacer(Modifier.height(layout.headerHeight))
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
    val shape = RoundedCornerShape(if (layout.showLabels) 22.dp else 24.dp)
    val itemWidth = if (layout.showLabels) 76.dp else 60.dp
    val highlightY by animateDpAsState(
        targetValue = (layout.itemHeight + layout.gap) * destinations.indexOf(selected),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "rail_highlight"
    )
    Box(modifier = Modifier.size(itemWidth, layout.tabsHeight(destinations.size))) {
        Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset(0, highlightY.roundToPx()) }
                .size(itemWidth, layout.itemHeight)
                .background(MaterialTheme.colorScheme.primaryContainer, shape)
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
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .size(itemWidth, layout.itemHeight)
                        .clip(shape)
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(destination) })
                        .padding(horizontal = 4.dp)
                ) {
                    NavDestinationIcon(destination = destination, selected = isSelected, tint = tint)
                    if (layout.showLabels) {
                        Spacer(Modifier.height(5.dp))
                        AutoFitText(
                            text = destination.label,
                            color = tint,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            style = MaterialTheme.typography.labelSmall,
                            minFontSize = 8.sp
                        )
                    }
                }
            }
        }
    }
}
