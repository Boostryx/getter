package com.getter.ui.browser

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

/**
 * Lets the browser's bars follow the finger on a page. They take its movement first and the page the rest, so what is
 * on screen always moves exactly with the finger. All heights are in pixels, and up is how far a finger went up.
 */
internal class BarFinger(private val flingFrom: Float) {
    /** How far the top bar has left the screen: 0 is all there, [range] all gone. */
    var slid by mutableFloatStateOf(0f)
    var range = 0f

    private class Sample(val at: Long, val y: Float)

    private val samples = ArrayDeque<Sample>()
    private var lastY = 0f
    private var shift = 0f
    private var isFollowing = false
    private var isZooming = false
    private var tookAt = Long.MIN_VALUE

    /** A flick can be over before the page says that it moves. */
    val isPageSilent: Boolean get() = !isFollowing

    /** [screenY] is the finger's place on the screen, [pageY] the one on the page. */
    fun down(screenY: Float, pageY: Float, now: Long) {
        lastY = screenY
        shift = pageY - screenY
        isFollowing = false
        isZooming = false
        tookAt = Long.MIN_VALUE
        samples.clear()
        samples += Sample(now, screenY)
    }

    /** Zooming moves the page too, but isn't reading on. */
    fun secondFinger() {
        isZooming = true
    }

    /** The page scrolls under the finger. Maps, games and lists inside a page use it for themselves, and the bars stay. */
    fun pageMoved() {
        isFollowing = true
    }

    /** Returns what has to be added to a place on the screen to get the one on the page. */
    fun move(screenY: Float, now: Long, canHide: Boolean): Float {
        val up = lastY - screenY
        lastY = screenY
        samples += Sample(now, screenY)
        while (samples.size > 2 && now - samples.first().at > SPEED_OVER_MS) samples.removeFirst()
        if (!isFollowing || isZooming || (up > 0 && !canHide)) return shift
        val next = (slid + up).coerceIn(0f, range)
        if (next != slid) {
            // The page moved by as much itself, so for it the finger stands still.
            shift += next - slid
            slid = next
            tookAt = now
        }
        return shift
    }

    /** In pixels per second. */
    fun speed(now: Long): Float {
        val first = samples.firstOrNull() ?: return 0f
        val last = samples.last()
        if (last.at - first.at < 5 || now - last.at > STANDS_AFTER_MS || isZooming) return 0f
        return (first.y - last.y) * 1000f / (last.at - first.at)
    }

    /** The speed the page needs to glide on, when it saw less of the finger than there was. */
    fun missingFling(now: Long): Float? =
        speed(now).takeIf { isFollowing && abs(it) >= flingFrom && tookAt != Long.MIN_VALUE && now - tookAt <= SPEED_OVER_MS }

    /** Where the bars go once the finger has left. */
    fun isLeaving(now: Long): Boolean {
        val speed = speed(now)
        return if (isFollowing && abs(speed) >= flingFrom) speed > 0 else slid > range / 2
    }

    private companion object {
        const val SPEED_OVER_MS = 100L
        const val STANDS_AFTER_MS = 60L
    }
}
