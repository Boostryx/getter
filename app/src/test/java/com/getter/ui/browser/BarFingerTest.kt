package com.getter.ui.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarFingerTest {
    private val finger = BarFinger(flingFrom = 900f).apply { range = 150f }
    private var now = 1_000L
    private var screenY = 1_000f

    private fun down() = finger.down(screenY, pageY = screenY - 200f, now)

    /** Returns where the page sees the finger. */
    private fun up(by: Float, inMs: Long = 16, canHide: Boolean = true): Float {
        screenY -= by
        now += inMs
        return screenY + finger.move(screenY, now, canHide)
    }

    @Test
    fun theBarsTakeTheMovementAndThePageTheRest() {
        down()
        assertEquals(790f, up(10f), 0.01f)
        finger.pageMoved()
        assertEquals(790f, up(100f), 0.01f)
        assertEquals(100f, finger.slid, 0.01f)
        // 50 are left for the bars, and 30 for the page.
        assertEquals(760f, up(80f), 0.01f)
        assertEquals(150f, finger.slid, 0.01f)
        // Back down: the bars come first again.
        assertEquals(760f, up(-60f), 0.01f)
        assertEquals(90f, finger.slid, 0.01f)
    }

    @Test
    fun theBarsStayWhenThePageUsesTheFingerItself() {
        down()
        assertEquals(600f, up(200f), 0.01f)
        assertEquals(0f, finger.slid, 0.01f)
    }

    @Test
    fun zoomingAndPagesWithoutRoomKeepTheBars() {
        down()
        finger.pageMoved()
        up(100f, canHide = false)
        assertEquals(0f, finger.slid, 0.01f)
        finger.secondFinger()
        up(100f)
        assertEquals(0f, finger.slid, 0.01f)
    }

    @Test
    fun aQuickMovementDecidesWhereTheBarsGoAndThePageGlidesOn() {
        down()
        finger.pageMoved()
        repeat(3) { up(20f) }
        assertTrue(finger.isLeaving(now))
        assertNotNull(finger.missingFling(now))
        // The finger stood still before it left.
        now += 200
        assertFalse(finger.isLeaving(now))
        assertNull(finger.missingFling(now))
    }

    @Test
    fun aSlowMovementGoesToTheNearerSide() {
        down()
        finger.pageMoved()
        repeat(10) { up(5f, inMs = 50) }
        assertFalse(finger.isLeaving(now))
        repeat(10) { up(5f, inMs = 50) }
        assertTrue(finger.isLeaving(now))
    }

    @Test
    fun aGlideThePageSawItselfIsNotStartedTwice() {
        down()
        finger.pageMoved()
        up(150f)
        repeat(10) { up(30f) }
        assertNull(finger.missingFling(now))
        assertTrue(finger.isLeaving(now))
    }
}
