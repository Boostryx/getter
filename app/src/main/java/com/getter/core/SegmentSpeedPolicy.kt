package com.getter.core

/**
 * Decides when one connection of a multi-connection download is worth dropping and reopening
 * because it is much slower than its peers.
 *
 * The comparison is against the average speed of one connection, not the whole download: with 16
 * connections each one carries about a sixteenth of the total, so comparing against the total
 * would mark every healthy connection as slow on any link under a few MB/s.
 */
object SegmentSpeedPolicy {
    /** A connection moving less than this while its peers do well has stalled. */
    const val STALLED_BPS = 8L * 1024L

    /** Peers must average at least this before a stall counts (otherwise the whole link is slow). */
    const val STALL_PEER_MIN_BPS = 32L * 1024L

    /** Below this average per connection, a connection that is merely slower is left alone. */
    const val STRAGGLER_PEER_MIN_BPS = 96L * 1024L

    /** A connection under this share of the average is a straggler. */
    const val STRAGGLER_DIVISOR = 3L

    fun shouldReconnect(windowBps: Long, overallBps: Long, activeThreads: Int): Boolean {
        if (windowBps < 0L || overallBps <= 0L) return false
        val avgThreadBps = overallBps / activeThreads.coerceAtLeast(1)
        val severelyStalled = windowBps < STALLED_BPS && avgThreadBps > STALL_PEER_MIN_BPS
        val straggler = avgThreadBps > STRAGGLER_PEER_MIN_BPS && windowBps < avgThreadBps / STRAGGLER_DIVISOR
        return severelyStalled || straggler
    }
}
