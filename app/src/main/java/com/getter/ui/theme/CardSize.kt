package com.getter.ui.theme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.getter.core.tr

/**
 * Size preset for download and torrent cards.
 *
 * A card is drawn at [scale] by giving its content a scaled [Density], so text, icons,
 * thumbnails, spacing and touch targets all grow or shrink together and keep the layout
 * the card has at Medium. MEDIUM is the original layout and is drawn without any change.
 * SMALL also uses a compact layout in the cards themselves: a one-line title, a smaller
 * header and no secondary rows, so many more cards fit on a screen.
 */
enum class TransferCardSize(
    private val displayNameSource: String,
    val scale: Float,
    val contentPaddingHorizontal: Dp,
    val contentPaddingVertical: Dp,
    val listSpacing: Dp
) {
    SMALL("Small", 0.9f, 10.dp, 8.dp, 6.dp),
    MEDIUM("Medium", 1f, 16.dp, 14.dp, 12.dp),
    LARGE("Large", 1.12f, 18.dp, 16.dp, 14.dp);

    val displayName: String get() = tr(displayNameSource)

    /** Number of card columns for a screen [screenWidthDp] wide. Medium keeps the original rule. */
    fun columnsFor(screenWidthDp: Int): Int = when {
        this == SMALL && screenWidthDp >= THREE_COLUMN_WIDTH_DP * scale -> 3
        screenWidthDp >= TWO_COLUMN_WIDTH_DP * scale -> 2
        else -> 1
    }

    companion object {
        private const val TWO_COLUMN_WIDTH_DP = 640
        private const val THREE_COLUMN_WIDTH_DP = 1000

        /** Narrowest layout width a Large card is allowed to shrink to, in Medium dp. */
        internal val MIN_LARGE_LAYOUT_WIDTH = 300.dp

        fun fromName(raw: String?): TransferCardSize {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
        }
    }
}

val LocalTransferCardSize = staticCompositionLocalOf { TransferCardSize.MEDIUM }

/**
 * Draws [content] at the scale of the current [LocalTransferCardSize].
 *
 * Large is scaled down toward 1x on narrow screens so a card never lays out narrower than
 * [TransferCardSize.MIN_LARGE_LAYOUT_WIDTH], which keeps it from truncating or colliding.
 */
@Composable
fun TransferCardScale(content: @Composable () -> Unit) {
    when (val size = LocalTransferCardSize.current) {
        TransferCardSize.MEDIUM -> content()
        TransferCardSize.SMALL -> ScaledDensity(size.scale, content)
        TransferCardSize.LARGE -> BoxWithConstraints {
            val fitScale = maxWidth / TransferCardSize.MIN_LARGE_LAYOUT_WIDTH
            val scale = fitScale.coerceIn(1f, size.scale)
            ScaledDensity(scale, content)
        }
    }
}

@Composable
private fun ScaledDensity(scale: Float, content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val scaled = remember(base, scale) { CardScaledDensity(base, scale) }
    CompositionLocalProvider(LocalDensity provides scaled, content = content)
}

/**
 * Multiplies every dp and sp by [scale] while keeping the system's font scaling,
 * including Android 14's nonlinear curve for large font sizes.
 */
private class CardScaledDensity(
    private val base: Density,
    private val scale: Float
) : Density {
    override val density: Float get() = base.density * scale
    override val fontScale: Float get() = base.fontScale

    override fun TextUnit.toDp(): Dp {
        val unscaled = with(base) { this@toDp.toDp() }
        return unscaled * scale
    }

    override fun Dp.toSp(): TextUnit {
        val unscaled = this / scale
        return with(base) { unscaled.toSp() }
    }

    override fun equals(other: Any?): Boolean =
        other is CardScaledDensity && other.base == base && other.scale == scale

    override fun hashCode(): Int = 31 * base.hashCode() + scale.hashCode()
}
