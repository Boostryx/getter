package com.getter.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportRequestTest {
    private val day = 24 * 60 * 60 * 1000L
    private val start = 1_800_000_000_000L

    @Test
    fun asksAfterFiveDownloadsAndADay() {
        assertTrue(SupportRequest.isTime(5, start, start + day))
    }

    @Test
    fun aPlaylistOnTheFirstDayIsNotEnough() {
        assertFalse(SupportRequest.isTime(50, start, start + day / 2))
    }

    @Test
    fun fewDownloadsAreNotEnoughHoweverLongAgo() {
        assertFalse(SupportRequest.isTime(4, start, start + 300 * day))
        assertFalse(SupportRequest.isTime(0, 0, start))
    }

    @Test
    fun aClockThatWasSetBackDoesNotAsk() {
        assertFalse(SupportRequest.isTime(5, start, start - day))
    }
}
