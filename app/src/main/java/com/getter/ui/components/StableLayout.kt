package com.getter.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Tabular (fixed-width) digits, so a counter such as "1.1 MB/s" -> "8.8 MB/s" keeps the same width.
 * Fonts without the feature simply ignore it.
 */
fun TextStyle.withTabularDigits(): TextStyle = copy(fontFeatureSettings = "tnum")

private class StableWidthHolder {
    var widestPx = 0
}

/**
 * Keeps a live-updating text slot at the widest size it has reached since [resetKey] last changed, and at
 * least as wide as [template] rendered in [style]. Neighbouring content then stops sliding sideways and
 * flow rows stop re-wrapping every time a speed or counter changes length.
 */
fun Modifier.stableWidth(
    resetKey: Any?,
    template: String? = null,
    style: TextStyle? = null,
    alignEnd: Boolean = false
): Modifier = composed {
    val holder = remember(resetKey) { StableWidthHolder() }
    val templateWidth = if (template != null && style != null) {
        val measurer = rememberTextMeasurer(cacheSize = 4)
        val density = LocalDensity.current
        remember(template, style, density) {
            measurer.measure(text = template, style = style, softWrap = false, maxLines = 1).size.width
        }
    } else {
        0
    }
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0))
        holder.widestPx = maxOf(holder.widestPx, placeable.width)
        val width = maxOf(holder.widestPx, templateWidth, constraints.minWidth)
            .coerceAtMost(constraints.maxWidth)
        layout(width, placeable.height) {
            placeable.placeRelative(if (alignEnd) width - placeable.width else 0, 0)
        }
    }
}

private class SplitRowHolder {
    var maxWidth = -1
    var startWidest = 0
    var endWidest = 0
    var wrapped = false
}

/**
 * A two-slot row: [start] on the left and [end] pinned to the right. If they don't fit side by side,
 * [end] moves to a second line and stays there until [resetKey] changes, so a card's height doesn't
 * flip between one and two lines as live numbers grow and shrink.
 */
@Composable
fun StableSplitRow(
    resetKey: Any?,
    modifier: Modifier = Modifier,
    gap: Dp = 10.dp,
    lineSpacing: Dp = 4.dp,
    start: @Composable () -> Unit,
    end: @Composable () -> Unit
) {
    val holder = remember(resetKey) { SplitRowHolder() }
    Layout(contents = listOf(start, end), modifier = modifier) { (startMeasurables, endMeasurables), constraints ->
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
        if (holder.maxWidth != maxWidth) {
            holder.maxWidth = maxWidth
            holder.startWidest = 0
            holder.endWidest = 0
            holder.wrapped = false
        }
        val gapPx = gap.roundToPx()
        val loose = Constraints(maxWidth = maxWidth)

        val endPlaceables = endMeasurables.map { it.measure(loose) }
        val endWidth = endPlaceables.maxOfOrNull { it.width } ?: 0
        val endHeight = endPlaceables.maxOfOrNull { it.height } ?: 0
        holder.endWidest = maxOf(holder.endWidest, endWidth)
        val hasEnd = endWidth > 0

        val startNatural = startMeasurables.maxOfOrNull { it.maxIntrinsicWidth(Constraints.Infinity) } ?: 0
        holder.startWidest = maxOf(holder.startWidest, startNatural)

        if (hasEnd && maxWidth != Constraints.Infinity &&
            holder.startWidest + gapPx + holder.endWidest > maxWidth
        ) {
            holder.wrapped = true
        }
        val sideBySide = !hasEnd || !holder.wrapped

        val startMax = if (sideBySide && hasEnd && maxWidth != Constraints.Infinity) {
            (maxWidth - gapPx - holder.endWidest).coerceAtLeast(0)
        } else {
            maxWidth
        }
        val startPlaceables = startMeasurables.map { it.measure(Constraints(maxWidth = startMax)) }
        val startWidth = startPlaceables.maxOfOrNull { it.width } ?: 0
        val startHeight = startPlaceables.maxOfOrNull { it.height } ?: 0

        val layoutWidth = if (maxWidth != Constraints.Infinity) {
            maxOf(maxWidth, constraints.minWidth)
        } else {
            startWidth + (if (hasEnd) gapPx + endWidth else 0)
        }
        val lineGapPx = lineSpacing.roundToPx()
        val layoutHeight = if (sideBySide) {
            maxOf(startHeight, endHeight)
        } else {
            startHeight + lineGapPx + endHeight
        }.coerceAtLeast(constraints.minHeight)

        layout(layoutWidth, layoutHeight) {
            if (sideBySide) {
                val rowHeight = maxOf(startHeight, endHeight)
                startPlaceables.forEach { it.placeRelative(0, (rowHeight - it.height) / 2) }
                endPlaceables.forEach { it.placeRelative(layoutWidth - it.width, (rowHeight - it.height) / 2) }
            } else {
                startPlaceables.forEach { it.placeRelative(0, 0) }
                endPlaceables.forEach { it.placeRelative(0, startHeight + lineGapPx) }
            }
        }
    }
}
