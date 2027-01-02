package com.getter.ui.browser

import android.os.SystemClock
import android.view.MotionEvent
import android.webkit.WebView
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

private const val SLIDE_MS = 180
/** The page has to be done with the finger, or it stops what is started now. */
private const val AFTER_TOUCH_MS = 20L
private const val LATE_SCROLL_MS = 250L
private const val QUIET_MS = 250L
private const val LATE_PARTS_MS = 2_000L
private const val KEYBOARD_LIMIT_MS = 1000L
private val TopBarEnd = HorizontalAlignmentLine(::maxOf)

/**
 * The browser's two bars, which leave while a page is read and come back with the finger.
 *
 * A big page can need more than a second to arrange itself again when its height changes. So it has the height of the
 * whole screen from the start, and the bars only push it and cover its lower end. Only a page with something in that
 * place, such as a menu or a cookie notice, is made shorter while the bars are there.
 */
@Stable
internal class SlidingBars(
    private val scope: CoroutineScope,
    private val density: Density,
    private val systemBar: WindowInsets,
    private val keyboard: WindowInsets
) {
    private val flingFrom = with(density) { 300.dp.toPx() }
    private val finger = BarFinger(flingFrom)
    private var isTouched = false
    private var lastMoveMs = 0L

    /** The speed of a flick that was over before the page began to move, and when. */
    private var quickFlick = 0f
    private var quickFlickMs = 0L
    private var slide: Job? = null
    private var check: Job? = null

    private var isPageTall by mutableStateOf(true)
    private var topHeight by mutableIntStateOf(0)
    private var toolbarHeight by mutableIntStateOf(0)
    private val coveredHeight: Int get() = topHeight + toolbarHeight

    /** The page on screen, or null while the bars have to stay. */
    var page: () -> GetterWebView? = { null }

    /** False while the keyboard is for something else than the page, which then needn't make room for it. */
    private var isPageInUse by mutableStateOf(false)

    /** Without the system's bar, which the keyboard covers too. */
    private val keyboardHeight: Int
        get() = if (isPageInUse) (keyboard.getBottom(density) - systemBar.getBottom(density)).coerceAtLeast(0) else 0

    /** True while something is typed into the page. The bars stay then. */
    val isTypingInPage: Boolean by derivedStateOf { keyboardHeight > 0 }

    /** [isInUse] is false while something else is on screen or being typed into. */
    suspend fun usePage(isInUse: Boolean) {
        isPageInUse = false
        if (!isInUse) return
        // The keyboard that is just leaving wasn't for the page.
        withTimeoutOrNull(KEYBOARD_LIMIT_MS) { snapshotFlow { keyboard.getBottom(density) }.first { it == 0 } }
        isPageInUse = true
    }

    /** Gives [event] to [page] with [deliver], less what the bars take of it. */
    fun onTouch(page: GetterWebView, event: MotionEvent, deliver: (MotionEvent) -> Boolean): Boolean {
        val now = event.eventTime
        lastMoveMs = SystemClock.uptimeMillis()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isTouched = true
                slide?.cancel()
                check?.cancel()
                finger.down(event.rawY, event.y, now)
            }
            MotionEvent.ACTION_POINTER_DOWN -> finger.secondFinger()
        }
        if (!isTouched) return deliver(event)
        val before = finger.slid
        val shift = finger.move(event.rawY, now, canHide = isPageTall || page.roomBelow > coveredHeight)
        if (finger.slid > before) isPageTall = true
        event.offsetLocation(0f, event.rawY + shift - event.y)
        val isTaken = deliver(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            isTouched = false
            val isUp = event.actionMasked == MotionEvent.ACTION_UP
            if (isUp) finger.missingFling(now)?.let { speed -> page.postDelayed({ if (!isTouched) page.flingScroll(0, speed.roundToInt()) }, AFTER_TOUCH_MS) }
            quickFlick = if (isUp && finger.isPageSilent) finger.speed(now) else 0f
            quickFlickMs = lastMoveMs
            settle(isLeaving = finger.isLeaving(now))
        }
        return isTaken
    }

    fun onScroll(atTop: Boolean) {
        lastMoveMs = SystemClock.uptimeMillis()
        val flick = quickFlick
        quickFlick = 0f
        when {
            isTouched -> finger.pageMoved()
            atTop && finger.slid > 0f -> settle(isLeaving = false)
            abs(flick) >= flingFrom && lastMoveMs - quickFlickMs < LATE_SCROLL_MS -> {
                val page = page()
                if (flick < 0) settle(isLeaving = false)
                else if (page != null && (isPageTall || page.roomBelow > coveredHeight)) {
                    isPageTall = true
                    settle(isLeaving = true)
                }
            }
        }
    }

    /** The finger pulls at the end of a page that can't go further. What the bars cover comes out then. */
    fun onEndPulled() {
        if (isTouched) finger.pageMoved()
    }

    /** Brings the bars back: another page or tab, typing, an error, … */
    fun show() {
        isTouched = false
        settle(isLeaving = false)
    }

    /** What a page has at its lower end is known only now, and some of it comes even later. */
    fun onPageLoaded() {
        check?.cancel()
        check = scope.launch {
            makeRoomIfNeeded()
            delay(LATE_PARTS_MS)
            makeRoomIfNeeded()
        }
    }

    private fun settle(isLeaving: Boolean) {
        slide?.cancel()
        slide = scope.launch {
            val atTop = page()?.canScrollVertically(-1) == false
            val target = if (isLeaving && !atTop) finger.range else 0f
            if (finger.slid != target) {
                animate(finger.slid, target, animationSpec = tween(SLIDE_MS, easing = FastOutSlowInEasing)) { value, _ -> finger.slid = value }
            }
            if (target == 0f) makeRoomIfNeeded()
        }
    }

    private suspend fun makeRoomIfNeeded() {
        while (true) {
            val left = lastMoveMs + QUIET_MS - SystemClock.uptimeMillis()
            if (left <= 0 && !isTouched) break
            delay(left.coerceAtLeast(50))
        }
        val page = page() ?: return
        if (finger.slid > 0f || isTypingInPage) return
        val isAtItsEnd = isPageTall && page.canScrollVertically(-1) && page.roomBelow <= 0
        val needsIt = isAtItsEnd || page.needsItsEnd((coveredHeight / density.density).roundToInt(), isPageTall)
        // Near its end, a page that becomes taller would have to jump back.
        if (!isTouched && finger.slid == 0f && (needsIt || isPageTall || page.roomBelow > coveredHeight)) isPageTall = !needsIt
    }

    // ---- Where each part goes ---------------------------------------------------------------------------------------

    // Places and not only drawings: screen readers have to find the buttons too.
    private val pushedUp: Int get() = -finger.slid.roundToInt()
    private val pushedDown: Int get() = if (topHeight == 0) 0 else (finger.slid / topHeight * toolbarHeight).roundToInt()

    /** What comes after its [topBarEnd], such as the suggestions, lies over the page. */
    fun Modifier.topBar(): Modifier = offset { IntOffset(0, pushedUp) }.onSizeChanged { onTopBarMeasured(it.height) }.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val end = placeable[TopBarEnd]
        layout(placeable.width, if (end == AlignmentLine.Unspecified) placeable.height else end) { placeable.place(0, 0) }
    }

    private fun onTopBarMeasured(height: Int) {
        topHeight = height
        finger.range = height.toFloat()
        finger.slid = finger.slid.coerceAtMost(finger.range)
    }

    fun Modifier.topBarEnd(): Modifier = layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height, mapOf(TopBarEnd to placeable.height)) { placeable.place(0, 0) }
    }

    /** The page follows the top bar and reaches under the toolbar. It ends above the keyboard. */
    fun Modifier.page(): Modifier = layout { measurable, constraints ->
        var height = constraints.maxHeight + if (isPageTall) coveredHeight else 0
        if (keyboardHeight > 0) height = height.coerceAtMost(constraints.maxHeight + toolbarHeight - keyboardHeight)
        val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height.coerceAtLeast(0)))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.placeWithLayer(0, pushedUp) }
    }

    fun Modifier.pageTop(): Modifier = offset { IntOffset(0, pushedUp) }

    /** Buttons over the lower end of the page. */
    fun Modifier.abovePageEnd(): Modifier = offset { IntOffset(0, pushedDown) }

    @Composable
    fun Toolbar(content: @Composable () -> Unit) {
        DisposableEffect(Unit) { onDispose { toolbarHeight = 0 } }
        Box(Modifier.zIndex(1f).offset { IntOffset(0, pushedDown) }.onSizeChanged { toolbarHeight = it.height }) { content() }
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
    return remember(density, systemBar, keyboard) { SlidingBars(scope, density, systemBar, keyboard) }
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
