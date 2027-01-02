package com.getter.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportRequestTest {
    private val day = 24 * 60 * 60 * 1000L
    private val start = 1_800_000_000_000L

    @Test
    fun asksAfterTenDownloadsAndThreeDays() {
        assertTrue(SupportRequest.isTime(10, start, start + 3 * day))
    }

    @Test
    fun aPlaylistOnTheFirstDayIsNotEnough() {
        assertFalse(SupportRequest.isTime(10, start, start + day))
    }

    @Test
    fun fewDownloadsAreNotEnoughHoweverLongAgo() {
        assertFalse(SupportRequest.isTime(9, start, start + 300 * day))
        assertFalse(SupportRequest.isTime(0, 0, start))
    }

    @Test
    fun aClockThatWasSetBackDoesNotAsk() {
        assertFalse(SupportRequest.isTime(10, start, start - day))
    }
}
