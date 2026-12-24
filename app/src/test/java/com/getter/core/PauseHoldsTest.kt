package com.getter.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseHoldsTest {
    @Test
    fun heldUntilReleased() {
        val holds = PauseHolds()
        assertFalse(holds.isHeld("a"))
        holds.hold("a")
        assertTrue(holds.isHeld("a"))
        assertFalse(holds.isHeld("b"))
        holds.release("a")
        assertFalse(holds.isHeld("a"))
    }

    @Test
    fun pauseAllAndOwnPauseOverlap() {
        val holds = PauseHolds()
        // Pause all holds the task, then the task's own pause holds it too.
        holds.hold("a")
        holds.hold("a")
        // The task's own pause finishes first: Pause all is still going.
        holds.release("a")
        assertTrue(holds.isHeld("a"))
        holds.release("a")
        assertFalse(holds.isHeld("a"))
    }

    @Test
    fun extraReleaseIsHarmless() {
        val holds = PauseHolds()
        holds.release("a")
        assertFalse(holds.isHeld("a"))
        holds.hold("a")
        assertTrue(holds.isHeld("a"))
    }

    @Test
    fun concurrentHoldsBalance() {
        val holds = PauseHolds()
        val threads = (1..8).map {
            Thread {
                repeat(1_000) { holds.hold("a"); holds.release("a") }
            }
        }
        holds.hold("a")
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        assertTrue(holds.isHeld("a"))
        holds.release("a")
        assertFalse(holds.isHeld("a"))
    }
}
