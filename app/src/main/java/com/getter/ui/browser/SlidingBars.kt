package com.getter.ui.browser

import android.os.SystemClock
import android.webkit.WebView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.getter.browser.ScrollCollapseTracker
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private const val SLIDE_MS = 200
private const val QUIET_MS = 250L
private const val DRAW_LIMIT_MS = 500L
private const val KEYBOARD_LIMIT_MS = 1000L
private val AddressBarEnd = HorizontalAlignmentLine(::maxOf)

/**
 * Slides the browser's bars away while a page is read, and back.
 *
 * Nothing moves while a finger is on the page, so a tap always lands on what was under it. A big page can need more than
 * a second to arrange itself again when its height changes, so that happens as rarely as possible, never on every frame:
 * the page becomes taller once, when it has loaded. While the bars are there they simply cover its lower end. Only a page
 * with something in that place, such as a menu or a cookie notice, is made shorter for them.
 */
@Stable
class SlidingBars internal constructor(
    private val scope: CoroutineScope,
    private val tracker: ScrollCollapseTracker,
    private val density: Density,
    private val systemBar: WindowInsets,
    private val keyboard: WindowInsets
) {
    private val slide = Animatable(0f)
    private var isTouched = false
    private var lastMoveMs = 0L
    private var job: Job? = null
    private var isJobHiding = false

    private var isPageTall by mutableStateOf(false)

    /** Runs until the taller page is drawn. The finger doesn't stop it. */
    private var drawing: Job? = null
    private var preparing: Job? = null
    private var addressHeight by mutableIntStateOf(0)
    private var toolbarHeight by mutableIntStateOf(0)
    private var tabsHeight by mutableIntStateOf(0)

    /** The page on screen. */
    internal var page: () -> GetterWebView? = { null }

    /** False while the keyboard is for something else than the page, which then needn't make room for it. */
    private var isPageInUse by mutableStateOf(false)
    private val keyboardHeight: Int get() = if (isPageInUse) keyboard.getBottom(density) else 0

    /** True while something is typed into the page. The bars stay then. */
    internal val isTypingInPage: Boolean by derivedStateOf { keyboardHeight > 0 }

    private val coveredHeight: Int get() = addressHeight + toolbarHeight + (tabsHeight - systemBar.getBottom(density)).coerceAtLeast(0)
    private val upOffset: Int get() = -(slide.value * addressHeight).roundToInt()
    private val downOffset: Int get() = (slide.value * (toolbarHeight + tabsHeight)).roundToInt()

    internal fun onFingerDown() {
        isTouched = true
        job?.cancel()
        tracker.onFingerDown()
    }

    /** [isInUse] is false while something else is on screen or being typed into. */
    internal suspend fun usePage(isInUse: Boolean) {
        isPageInUse = false
        if (!isInUse) return
        // The keyboard that is just leaving wasn't for the page.
        withTimeoutOrNull(KEYBOARD_LIMIT_MS) { snapshotFlow { keyboard.getBottom(density) }.first { it == 0 } }
        isPageInUse = true
    }

    /** Zooming moves the page too, but isn't reading on. */
    internal fun onSecondFinger() = tracker.onSecondFinger()

    internal fun onFingerUp() {
        isTouched = false
        lastMoveMs = SystemClock.uptimeMillis()
        tracker.onFingerUp(lastMoveMs)
        move()
    }

    internal fun onScroll(dy: Int, atTop: Boolean, roomBelow: Int) {
        lastMoveMs = SystemClock.uptimeMillis()
        val below = when {
            isPageTall -> if (roomBelow <= 0) ScrollCollapseTracker.Below.COVERED_END else ScrollCollapseTracker.Below.ROOM
            // Near its end, a page that becomes taller would have to jump back.
            else -> if (roomBelow > coveredHeight) ScrollCollapseTracker.Below.ROOM else ScrollCollapseTracker.Below.NO_ROOM
        }
        if (tracker.onScroll(dy, atTop, below, lastMoveMs)) move()
    }

    /** Brings the bars back: another page or tab, typing, an error, … */
    internal fun show(isNewPage: Boolean = false) {
        isTouched = false
        tracker.reset()
        // Nobody knows yet what the new page has at its lower end.
        if (isNewPage) {
            preparing?.cancel()
            makePageShort()
        }
        job?.cancel()
        isJobHiding = false
        job = scope.launch { comeBack() }
    }

    /** Makes the page tall while it is busy anyway, so that it is ready when the bars leave. */
    internal fun onPageLoaded() {
        preparing?.cancel()
        preparing = scope.launch {
            while (isTouched || job?.isActive == true) delay(100)
            val page = page() ?: return@launch
            if (!isPageTall && !page.needsItsEnd() && page.roomBelow > coveredHeight) makePageTall()
        }
    }

    private fun move() {
        val hide = tracker.collapsed
        if (isTouched || (job?.isActive == true && isJobHiding == hide)) return
        if (hide && slide.value == 1f || !hide && slide.value == 0f && !isPageTall) return
        job?.cancel()
        isJobHiding = hide
        job = scope.launch { if (hide) hide() else comeBack() }
    }

    private suspend fun hide() {
        makePageTall()
        val isDrawn = withTimeoutOrNull(DRAW_LIMIT_MS) {
            drawing?.join()
            true
        } ?: false
        if (isDrawn) {
            slide.animateTo(1f, tween(SLIDE_MS))
        } else {
            // Too late to still belong to the movement. The next one finds the page ready.
            tracker.reset()
            isJobHiding = false
            comeBack()
        }
    }

    private suspend fun comeBack() {
        slide.animateTo(0f, tween(SLIDE_MS))
        while (true) {
            val left = lastMoveMs + QUIET_MS - SystemClock.uptimeMillis()
            if (left <= 0) break
            delay(left)
        }
        if (isPageTall && page()?.needsItsEnd() != false) makePageShort()
    }

    private suspend fun WebView.needsItsEnd(): Boolean = needsItsEnd((coveredHeight / density.density).roundToInt(), isPageTall)

    private fun makePageTall() {
        if (isPageTall) return
        isPageTall = true
        drawing = scope.launch { page()?.awaitDrawn() }
    }

    private fun makePageShort() {
        drawing?.cancel()
        isPageTall = false
    }

    // ---- Where each part goes ---------------------------------------------------------------------------------------

    /** The address bar: slides up by the height of its [addressRow]. What comes after its [addressBarEnd] lies over the page. */
    internal fun Modifier.addressBar(): Modifier = layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val end = placeable[AddressBarEnd]
        layout(placeable.width, if (end == AlignmentLine.Unspecified) placeable.height else end) { placeable.place(0, upOffset) }
    }

    internal fun Modifier.addressBarEnd(): Modifier = layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height, mapOf(AddressBarEnd to placeable.height)) { placeable.place(0, 0) }
    }

    internal fun Modifier.addressRow(): Modifier = onSizeChanged { addressHeight = it.height }

    /** The page follows the address bar up and reaches under the bars below. It ends above the keyboard. */
    internal fun Modifier.page(): Modifier = layout { measurable, constraints ->
        var height = constraints.maxHeight + if (isPageTall) coveredHeight else 0
        if (keyboardHeight > 0) height = height.coerceAtMost(constraints.maxHeight + toolbarHeight + tabsHeight - keyboardHeight)
        val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height.coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeWithLayer(0, upOffset) }
    }

    internal fun Modifier.pageTop(): Modifier = offset { IntOffset(0, upOffset) }

    /** Buttons over the lower end of the page. */
    internal fun Modifier.abovePageEnd(): Modifier = offset { IntOffset(0, downOffset) }

    /** Around all of the browser: keeps the address bar from sliding over the system's status bar. */
    internal fun Modifier.browserFrame(): Modifier = drawWithContent {
        clipRect(bottom = size.height + coveredHeight) { this@drawWithContent.drawContent() }
    }

    @Composable
    internal fun Toolbar(content: @Composable () -> Unit) {
        DisposableEffect(Unit) { onDispose { toolbarHeight = 0 } }
        Box(Modifier.offset { IntOffset(0, downOffset) }.onSizeChanged { toolbarHeight = it.height }) { content() }
    }

    /** The app's own tabs, below the browser. */
    @Composable
    internal fun Tabs(content: @Composable () -> Unit) {
        DisposableEffect(Unit) { onDispose { tabsHeight = 0 } }
        Box(Modifier.offset { IntOffset(0, downOffset) }.onSizeChanged { tabsHeight = it.height }) { content() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberSlidingBars(): SlidingBars {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val systemBar = WindowInsets.navigationBars
    // Where the keyboard is going to be, so that the page changes once and not all the way up.
    val keyboard = WindowInsets.imeAnimationTarget
    return remember(density, systemBar, keyboard) {
        val tracker = with(density) { ScrollCollapseTracker(hideAfterPx = 32.dp.toPx(), showAfterPx = 20.dp.toPx()) }
        SlidingBars(scope, tracker, density, systemBar, keyboard)
    }
}

/** Waits until the page is drawn at the size it was just given. */
private suspend fun WebView.awaitDrawn() {
    repeat(2) { withFrameNanos { } }
    suspendCancellableCoroutine { waiting ->
        postVisualStateCallback(0, object : WebView.VisualStateCallback() {
            override fun onComplete(requestId: Long) {
                if (waiting.isActive) waiting.resume(Unit)
            }
        })
    }
}

/** True when something is fixed in the lowest [covered] points of the page, or when the page is too short to scroll them into view. */
private suspend fun WebView.needsItsEnd(covered: Int, isTall: Boolean): Boolean = suspendCancellableCoroutine { waiting ->
    evaluateJavascript(
        """
        (function(covered) {
          var page = document.scrollingElement || document.documentElement;
          if (page.scrollHeight <= innerHeight + ${if (isTall) 1 else covered}) return true;
          return [8, 45, covered / 2, covered - 8].some(function(up) {
            return [0.1, 0.5, 0.9].some(function(across) {
              for (var e = document.elementFromPoint(innerWidth * across, innerHeight - up); e; e = e.parentElement) {
                var style = getComputedStyle(e);
                if (style.position === 'fixed' || (style.position === 'sticky' && style.bottom !== 'auto')) return true;
              }
              return false;
            });
          });
        })($covered)
        """.trimIndent()
    ) { if (waiting.isActive) waiting.resume(it != "false") }
}
