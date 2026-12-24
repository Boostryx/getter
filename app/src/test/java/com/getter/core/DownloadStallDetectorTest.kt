package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadStallDetectorTest {

    private val mb = 1024L * 1024L

    /** Runs a download at [bps] (by second) for [seconds]; returns the seconds at which it was told to reconnect. */
    private fun reconnects(
        seconds: Int,
        limitBps: Long = 0L,
        detector: DownloadStallDetector = DownloadStallDetector(),
        bps: (Double) -> Long
    ): List<Double> {
        var bytes = 0.0
        val at = ArrayList<Double>()
        for (tick in 0..seconds * 2) {
            val second = tick / 2.0
            if (tick > 0) bytes += bps(second) / 2.0
            if (detector.shouldReconnect("a", bytes.toLong(), limitBps, tick * 500L)) at += second
        }
        return at
    }

    @Test
    fun aDownloadThatDropsToATrickleIsReconnectedWithinHalfAMinute() {
        val at = reconnects(70) { if (it < 30) 5 * mb else 4L }
        assertTrue("reconnected at $at", at.isNotEmpty() && at.first() in 45.0..60.0)
    }

    @Test
    fun healthyAndMerelySlowDownloadsAreLeftAlone() {
        assertEquals(emptyList<Double>(), reconnects(300) { 5 * mb })
        assertEquals(emptyList<Double>(), reconnects(300) { 20L * 1024L })
        assertEquals("always slow", emptyList<Double>(), reconnects(300) { 2L * 1024L })
        assertEquals("bursts", emptyList<Double>(), reconnects(300) { if (it.toInt() % 10 == 0) 200L * 1024L else 0L })
    }

    @Test
    fun aLowSpeedLimitIsNotAStall() {
        assertEquals(emptyList<Double>(), reconnects(300, limitBps = 1024L) { if (it < 20) 5 * mb else 1024L })
    }

    @Test
    fun itWaitsLongerWhenReconnectingDoesNotHelp() {
        val at = reconnects(300) { if (it < 10) 5 * mb else 0L }
        val gaps = at.zipWithNext { a, b -> b - a }
        assertEquals(40.0, gaps[0], 1.0)
        assertTrue("gaps $gaps", gaps.drop(1).all { it in 59.0..61.0 })
    }

    @Test
    fun recoveringStartsOver() {
        val at = reconnects(200) { if (it < 10 || it in 60.0..120.0) 5 * mb else 0L }
        val second = at.first { it > 120.0 }
        assertTrue("reconnected at $at", second <= 150.0)
    }

    @Test
    fun startingAgainFromZeroIsNotAStall() {
        val detector = DownloadStallDetector()
        assertEquals(false, detector.shouldReconnect("a", 50 * mb, 0L, 0L))
        assertEquals(false, detector.shouldReconnect("a", 0L, 0L, 60_000L))
    }
}
