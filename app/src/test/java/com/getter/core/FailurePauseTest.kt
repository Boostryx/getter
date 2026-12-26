package com.getter.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FailurePauseTest {
    private val pause = FailurePause<String>(failures = 2, pauseMs = 1_000L)

    @Test
    fun oneFailureIsNoReasonToStop() {
        pause.onFailure("a", 0L)
        assertFalse(pause.isPaused("a", 0L))
        pause.onAnswer("a")
        pause.onFailure("a", 10L)
        assertFalse(pause.isPaused("a", 10L))
    }

    @Test
    fun pausesForAWhileAndOnlyWhatFailed() {
        repeat(2) { pause.onFailure("a", 0L) }
        assertTrue(pause.isPaused("a", 999L))
        assertFalse(pause.isPaused("b", 0L))
        assertFalse(pause.isPaused("a", 1_000L))
        // Still blocked: one more failure is enough.
        pause.onFailure("a", 1_000L)
        assertTrue(pause.isPaused("a", 1_500L))
    }

    @Test
    fun anotherNetworkStartsAfresh() {
        repeat(2) { pause.onFailure("a", 0L) }
        pause.clear()
        assertFalse(pause.isPaused("a", 0L))
    }
}
