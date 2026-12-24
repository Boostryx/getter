package com.getter.ui.components

import android.os.Build
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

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
        val widths = adaptiveRowWidths(width, gap, measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) })

        if (widths != null) {
            val placeables = measurables.mapIndexed { i, m ->
                m.measure(Constraints.fixedWidth(widths[i]).copy(minHeight = 0, maxHeight = constraints.maxHeight))
            }
            val height = placeables.maxOf { it.height }
            layout(width, height) {
                var x = 0
                placeables.forEach {
                    it.placeRelative(x, (height - it.height) / 2)
                    x += it.width + gap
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
 * Widths for buttons sharing one row of [available] pixels with [gap] between them, or null when they
 * must be stacked. Equal widths when every label fits its equal share; otherwise, when the labels fit
 * together, each gets its own width plus an even share of what is left over.
 */
internal fun adaptiveRowWidths(available: Int, gap: Int, wanted: List<Int>): List<Int>? {
    if (wanted.isEmpty()) return emptyList()
    val count = wanted.size
    val room = available - gap * (count - 1)
    val slot = room / count
    if (slot > 0 && wanted.all { it <= slot }) return List(count) { slot }
    val spare = room - wanted.sum()
    if (spare < 0) return null
    return wanted.mapIndexed { i, w -> w + spare / count + if (i < spare % count) 1 else 0 }
}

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

/**
 * One line of text that steps its font size down (no lower than [minFontSize]) until it fits the width
 * it is given, and only then ends in "…". Long translations stay readable in tight spots such as
 * segmented buttons and tabs. Unlike [SingleLineFitText] it is a plain layout, so it also works inside
 * rows that ask their children for intrinsic sizes (segmented button rows, [AdaptiveButtonRow]).
 * With [ellipsizeStart] the cut is made at the beginning instead ("…ycombinator.com"), for addresses
 * whose end matters most.
 */
@Composable
fun AutoFitText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    minFontSize: TextUnit = 10.sp,
    ellipsizeStart: Boolean = false
) {
    val label = text
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val contentColor = LocalContentColor.current
    val resolvedColor = color.takeOrElse { style.color.takeOrElse { contentColor } }
    val base = style.merge(TextStyle(color = resolvedColor, fontWeight = fontWeight))
    // Written while measuring and read while drawing, so a new fit is always the one on screen.
    val fitted = remember { mutableStateOf<TextLayoutResult?>(null) }
    val measurePolicy = remember(label, base, minFontSize, ellipsizeStart, measurer) {
        val startSize = (base.fontSize.takeIf { it.isSpecified } ?: 14.sp).value
        val smallest = minFontSize.value.coerceAtMost(startSize)
        fun lineAt(size: Float): TextLayoutResult =
            measurer.measure(label, base.copy(fontSize = size.sp), maxLines = 1, softWrap = false)

        object : MeasurePolicy {
            override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
                val full = lineAt(startSize)
                var chosen = full
                if (constraints.hasBoundedWidth && full.size.width > constraints.maxWidth) {
                    var size = startSize
                    while (size > smallest && chosen.size.width > constraints.maxWidth) {
                        size = (size - 0.5f).coerceAtLeast(smallest)
                        chosen = lineAt(size)
                    }
                    if (chosen.size.width > constraints.maxWidth && ellipsizeStart) {
                        val smallStyle = base.copy(fontSize = size.sp)
                        var cut = 1
                        while (cut < label.length && chosen.size.width > constraints.maxWidth) {
                            chosen = measurer.measure("…" + label.substring(cut).trimStart('.'), smallStyle, maxLines = 1, softWrap = false)
                            cut++
                        }
                    }
                    if (chosen.size.width > constraints.maxWidth) {
                        chosen = measurer.measure(
                            label,
                            base.copy(fontSize = size.sp),
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1,
                            constraints = Constraints(maxWidth = constraints.maxWidth)
                        )
                    }
                }
                fitted.value = chosen
                val width = constraints.constrainWidth(chosen.size.width)
                val height = constraints.constrainHeight(maxOf(full.size.height, chosen.size.height))
                return layout(width, height) {}
            }

            override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
                lineAt(startSize).size.width

            override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
                lineAt(smallest).size.width

            override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
                lineAt(startSize).size.height

            override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
                lineAt(startSize).size.height
        }
    }
    Layout(
        modifier = modifier
            .semantics { this.text = AnnotatedString(label) }
            .drawBehind {
                val result = fitted.value ?: return@drawBehind
                drawText(
                    result,
                    topLeft = Offset(
                        ((size.width - result.size.width) / 2f).coerceAtLeast(0f),
                        ((size.height - result.size.height) / 2f).coerceAtLeast(0f)
                    )
                )
            },
        measurePolicy = measurePolicy
    )
}

/**
 * Tallest a dropdown menu may be. Material keeps menus 48 dp from the top and bottom of the screen;
 * a menu taller than that space (a long menu on a phone in landscape) can't be placed and gets pinned
 * over the status bar. Capped at this height, it scrolls instead.
 */
@Composable
fun menuMaxHeight(): Dp {
    val density = LocalDensity.current
    var available = LocalConfiguration.current.screenHeightDp.dp
    // Apps targeting Android 15 get a screen height that includes the system bars.
    if (Build.VERSION.SDK_INT >= 35) {
        val bars = WindowInsets.systemBars
        available -= with(density) { (bars.getTop(density) + bars.getBottom(density)).toDp() }
    }
    return (available - 104.dp).coerceAtLeast(120.dp)
}
