package com.getter.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * One line of text that shrinks its font (down to [minFontSize]) instead of wrapping or clipping when the
 * space is narrow: small phones, large system font, or a wide font picked in Appearance.
 */
@Composable
fun SingleLineFitText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    minFontSize: TextUnit = 12.sp
) {
    BoxWithConstraints(modifier) {
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val base = if (fontWeight != null) style.copy(fontWeight = fontWeight) else style
        val maxWidthPx = constraints.maxWidth
        val fitted = remember(text, base, maxWidthPx, density) {
            val start = base.fontSize.takeIf { it.isSpecified } ?: 16.sp
            if (maxWidthPx == Constraints.Infinity) return@remember base
            var size = start.value
            val min = minFontSize.value
            while (size > min) {
                val width = measurer.measure(text, base.copy(fontSize = size.sp), maxLines = 1, softWrap = false).size.width
                if (width <= maxWidthPx) break
                size -= 1f
            }
            val scale = size / start.value
            base.copy(
                fontSize = size.sp,
                lineHeight = if (base.lineHeight.isSpecified) (base.lineHeight.value * scale).sp else base.lineHeight
            )
        }
        Text(
            text = text,
            style = fitted,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Buttons side by side with equal widths when every label fits; stacked full-width otherwise, so a label is
 * never cut in half on a narrow screen or with a large font.
 */
@Composable
fun AdaptiveButtonRow(
    modifier: Modifier = Modifier,
    spacing: Dp = 10.dp,
    content: @Composable () -> Unit
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        if (measurables.isEmpty()) return@Layout layout(constraints.minWidth, 0) {}
        val gap = spacing.roundToPx()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else
            measurables.sumOf { it.maxIntrinsicWidth(Constraints.Infinity) } + gap * (measurables.size - 1)
        val slot = (width - gap * (measurables.size - 1)) / measurables.size
        val sideBySide = slot > 0 && measurables.all { it.maxIntrinsicWidth(Constraints.Infinity) <= slot }

        if (sideBySide) {
            val placeables = measurables.map { it.measure(Constraints.fixedWidth(slot).copy(minHeight = 0, maxHeight = constraints.maxHeight)) }
            val height = placeables.maxOf { it.height }
            layout(width, height) {
                var x = 0
                placeables.forEach {
                    it.placeRelative(x, (height - it.height) / 2)
                    x += slot + gap
                }
            }
        } else {
            val placeables = measurables.map { it.measure(Constraints.fixedWidth(width).copy(minHeight = 0, maxHeight = Constraints.Infinity)) }
            val height = placeables.sumOf { it.height } + gap * (placeables.size - 1)
            layout(width, height) {
                var y = 0
                placeables.forEach {
                    it.placeRelative(0, y)
                    y += it.height + gap
                }
            }
        }
    }
}

/**
 * Text on the left and one button on the right. When the button would squeeze the text (narrow screens,
 * large fonts), the button moves under the text instead, so words never break mid-way.
 *
 * Expects exactly two children: the text block first, then the button.
 */
@Composable
fun InfoActionRow(
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    maxActionFraction: Float = 0.45f,
    content: @Composable () -> Unit
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        require(measurables.size == 2) { "InfoActionRow takes the text block and one button" }
        val (info, action) = measurables
        val gap = spacing.roundToPx()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else
            info.maxIntrinsicWidth(Constraints.Infinity) + gap + action.maxIntrinsicWidth(Constraints.Infinity)
        val actionWidth = action.maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(width)
        val loose = Constraints(minWidth = 0, maxWidth = width, minHeight = 0, maxHeight = Constraints.Infinity)

        if (actionWidth + gap <= width * maxActionFraction) {
            val a = action.measure(loose.copy(maxWidth = actionWidth))
            val i = info.measure(loose.copy(maxWidth = (width - a.width - gap).coerceAtLeast(0)))
            val height = maxOf(a.height, i.height)
            layout(width, height) {
                i.placeRelative(0, (height - i.height) / 2)
                a.placeRelative(width - a.width, (height - a.height) / 2)
            }
        } else {
            val i = info.measure(loose)
            val a = action.measure(loose)
            layout(width, i.height + gap + a.height) {
                i.placeRelative(0, 0)
                a.placeRelative(0, i.height + gap)
            }
        }
    }
}
