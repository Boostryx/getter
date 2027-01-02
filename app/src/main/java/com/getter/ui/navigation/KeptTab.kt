package com.getter.ui.navigation

import android.app.ActivityManager
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.MemoryRelief

/** False in a tab that is kept ready behind another one. Windows and endless animations have to wait then. */
internal val LocalTabIsShown = compositionLocalOf { true }

/** For the windows of a tab: they must not lie over another one. */
@Composable
internal fun WhenTabIsShown(content: @Composable () -> Unit) {
    if (LocalTabIsShown.current) content()
}

/** What [content] reads makes only itself be built anew, not everything around it. */
@Composable
internal fun OwnScope(content: @Composable () -> Unit) = content()

private const val FADE_MS = 140

/**
 * A tab that stays as it is when another one is opened, as building it anew takes long enough to see.
 * Out of sight it gets no new values and doesn't answer the Back button.
 */
@Composable
internal fun KeptTab(isShown: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val canKeep = remember { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice != true }
    val reliefs by MemoryRelief.calls.collectAsStateWithLifecycle()
    var isBuilt by remember { mutableStateOf(false) }
    SideEffect { if (isShown) isBuilt = true else if (!canKeep) isBuilt = false }
    LaunchedEffect(reliefs) { if (reliefs > 0 && !isShown) isBuilt = false }
    if (!isShown && !isBuilt) return

    val lifecycle = rememberTabLifecycle(isShown)
    val focus = LocalFocusManager.current
    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(isShown) { if (!isShown && hasFocus) focus.clearFocus() }
    val opacity = animateFloatAsState(if (isShown) 1f else 0f, if (isShown) tween(FADE_MS) else snap(), label = "tab")
    CompositionLocalProvider(LocalLifecycleOwner provides lifecycle, LocalTabIsShown provides isShown) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .outOfSightUnless(isShown) { opacity.value }
                .onFocusChanged { hasFocus = it.hasFocus }
        ) { content() }
    }
}

/**
 * Moves what isn't shown far to the side as a finished picture, so that showing it again neither measures nor draws it
 * anew. Touches and screen readers don't find it there.
 */
@Composable
internal fun Modifier.outOfSightUnless(isShown: Boolean, opacity: () -> Float = { 1f }): Modifier {
    val lastSpace = remember { arrayOfNulls<Constraints>(1) }
    return layout { measurable, constraints ->
        // The space changes when the browser hides the app's bar. That doesn't matter to what isn't shown.
        val space = if (isShown) constraints else lastSpace[0] ?: constraints
        lastSpace[0] = space
        val placeable = measurable.measure(space)
        layout(constraints.constrainWidth(placeable.width), constraints.constrainHeight(placeable.height)) {
            placeable.placeWithLayer(0, 0) {
                translationX = if (isShown) 0f else 4f * size.width
                alpha = if (isShown) opacity() else 0f
            }
        }
    }
}

/** The lifecycle of the activity, but never more than "created" while the tab is hidden. */
@Composable
private fun rememberTabLifecycle(isShown: Boolean): LifecycleOwner {
    val parent = LocalLifecycleOwner.current.lifecycle
    val tab = remember(parent) { TabLifecycle(parent) }
    DisposableEffect(tab) {
        tab.follow()
        onDispose { tab.end() }
    }
    DisposableEffect(tab, isShown) {
        tab.isShown = isShown
        onDispose { }
    }
    return tab
}

private class TabLifecycle(private val parent: Lifecycle) : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    var isShown = false
        set(value) {
            field = value
            update()
        }

    private val observer = LifecycleEventObserver { _, _ -> update() }

    fun follow() = parent.addObserver(observer)

    fun end() {
        parent.removeObserver(observer)
        if (registry.currentState != Lifecycle.State.INITIALIZED) registry.currentState = Lifecycle.State.DESTROYED
    }

    private fun update() {
        val state = if (isShown) parent.currentState else minOf(parent.currentState, Lifecycle.State.CREATED)
        // It can't go straight from "initialized" to "destroyed".
        if (state == Lifecycle.State.DESTROYED && registry.currentState == Lifecycle.State.INITIALIZED) return
        registry.currentState = state
    }
}

/** Goes up and down between [from] and 1 while it [is moving][isMoving] and its tab is shown. */
@Composable
internal fun pulse(from: Float, millis: Int, isMoving: Boolean): State<Float> =
    if (isMoving && LocalTabIsShown.current) {
        rememberInfiniteTransition(label = "pulse").animateFloat(
            initialValue = from,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(millis, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "pulse"
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }
