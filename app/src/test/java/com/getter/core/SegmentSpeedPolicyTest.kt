package com.getter.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentSpeedPolicyTest {
    private val kb = 1024L

    @Test
    fun evenSplitOnSlowLinkKeepsEveryConnection() {
        // 16 connections sharing 2 MB/s: each carries 128 KB/s, which used to look "slow".
        val total = 2048 * kb
        assertFalse(SegmentSpeedPolicy.shouldReconnect(windowBps = total / 16, overallBps = total, activeThreads = 16))
    }

    @Test
    fun evenSplitOnVerySlowLinkKeepsEveryConnection() {
        // 16 connections sharing 300 KB/s: each under 48 KB/s, the old "stalled" line.
        val total = 300 * kb
        assertFalse(SegmentSpeedPolicy.shouldReconnect(windowBps = total / 16, overallBps = total, activeThreads = 16))
    }

    @Test
    fun stalledConnectionAmongHealthyPeersIsReopened() {
        assertTrue(SegmentSpeedPolicy.shouldReconnect(windowBps = 2 * kb, overallBps = 4096 * kb, activeThreads = 16))
    }

    @Test
    fun stragglerFarBelowAverageIsReopened() {
        // Average 512 KB/s per connection; this one moves 100 KB/s.
        assertTrue(SegmentSpeedPolicy.shouldReconnect(windowBps = 100 * kb, overallBps = 8192 * kb, activeThreads = 16))
    }

    @Test
    fun slightlySlowerConnectionIsLeftAlone() {
        // Average 512 KB/s; 300 KB/s is within normal spread.
        assertFalse(SegmentSpeedPolicy.shouldReconnect(windowBps = 300 * kb, overallBps = 8192 * kb, activeThreads = 16))
    }

    @Test
    fun wholeLinkStalledDoesNotReconnect() {
        // Every connection is slow because the link is: reopening them would not help.
        assertFalse(SegmentSpeedPolicy.shouldReconnect(windowBps = 1 * kb, overallBps = 16 * kb, activeThreads = 16))
    }

    @Test
    fun unknownTotalSpeedDoesNotReconnect() {
        assertFalse(SegmentSpeedPolicy.shouldReconnect(windowBps = 0L, overallBps = 0L, activeThreads = 8))
    }

    @Test
    fun singleConnectionThatCollapsedIsReopened() {
        assertTrue(SegmentSpeedPolicy.shouldReconnect(windowBps = 200 * kb, overallBps = 3072 * kb, activeThreads = 1))
    }
}
