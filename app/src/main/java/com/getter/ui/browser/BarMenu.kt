package com.getter.ui.browser

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.getter.ui.components.menuMaxHeight

/**
 * The menu of a button in one of the browser's bars. It touches the bar; Android's own menu stays 48 dp away from
 * the end of the screen, so it would float above the lower bar.
 */
@Composable
internal fun BarMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = expanded
    if (!visible.currentState && !visible.targetState) return
    val density = LocalDensity.current
    val place = remember(density) { with(density) { NextToBar(gap = 4.dp.roundToPx(), margin = 8.dp.roundToPx()) } }
    Popup(popupPositionProvider = place, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        AnimatedVisibility(visible, enter = fadeIn(tween(120)), exit = fadeOut(tween(75))) {
            Surface(
                shape = MenuDefaults.shape,
                color = MenuDefaults.containerColor,
                tonalElevation = MenuDefaults.TonalElevation,
                shadowElevation = MenuDefaults.ShadowElevation
            ) {
                Column(
                    modifier = Modifier
                        .heightIn(max = menuMaxHeight())
                        .padding(vertical = 8.dp)
                        .width(IntrinsicSize.Max)
                        .verticalScroll(rememberScrollState()),
                    content = content
                )
            }
        }
    }
}

/** Above a button in the lower half of the window, below one in the upper half, and in line with its outer side. */
internal class NextToBar(private val gap: Int, private val margin: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val left = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val isLow = anchorBounds.center.y > windowSize.height / 2
        val top = if (isLow) anchorBounds.top - gap - popupContentSize.height else anchorBounds.bottom + gap
        return IntOffset(
            left.coerceIn(margin, maxOf(margin, windowSize.width - margin - popupContentSize.width)),
            top.coerceAtLeast(0)
        )
    }
}
