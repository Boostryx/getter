package com.getter.core

/**
 * Notices a download that has all but stopped while its connections still look alive. A server can keep
 * a connection open and send a few bytes now and then: no read ever times out, and no single connection
 * looks slower than the others, so only the download as a whole shows it. Reopening the connections is
 * what pausing and resuming does by hand.
 */
class DownloadStallDetector {

    private class State(var windowStartMs: Long, var windowStartBytes: Long) {
        var peakBps = 0L
        var reconnects = 0
        var lastTickMs = windowStartMs
        var lastTickBytes = windowStartBytes
    }

    private val states = HashMap<String, State>()

    fun retainOnly(ids: Set<String>) {
        states.keys.retainAll(ids)
    }

    /** Starts over, for time in which no progress is expected (offline, for example). */
    fun reset(id: String) {
        states.remove(id)
    }

    /**
     * Reports the bytes a running download has so far; true means its connections should be reopened now.
     * [limitBps] is the speed limit the user set, or 0.
     */
    fun shouldReconnect(id: String, totalBytes: Long, limitBps: Long, nowMs: Long): Boolean {
        val st = states.getOrPut(id) { State(nowMs, totalBytes) }
        if (totalBytes < st.lastTickBytes || nowMs < st.lastTickMs) {
            states[id] = State(nowMs, totalBytes)
            return false
        }
        val tickMs = nowMs - st.lastTickMs
        if (tickMs > 0L) {
            st.peakBps = maxOf(st.peakBps, (totalBytes - st.lastTickBytes) * 1000L / maxOf(tickMs, MIN_RATE_TICK_MS))
        }
        st.lastTickMs = nowMs
        st.lastTickBytes = totalBytes

        val elapsedMs = nowMs - st.windowStartMs
        val moved = totalBytes - st.windowStartBytes
        // A link that was never fast is left alone unless it really stops.
        var minBps = if (st.peakBps >= FAST_ENOUGH_BPS) STALLED_AFTER_FAST_BPS else STALLED_ALWAYS_SLOW_BPS
        if (limitBps > 0L) minBps = minOf(minBps, limitBps / 4L)
        if (moved >= minBps * WINDOW_MS / 1000L) {
            st.windowStartMs = nowMs
            st.windowStartBytes = totalBytes
            if (moved >= RECOVERED_BYTES) st.reconnects = 0
            return false
        }
        // Wait longer each time it doesn't help, so a server that is down isn't hammered.
        val patienceMs = (WINDOW_MS shl st.reconnects.coerceAtMost(2)).coerceAtMost(MAX_WINDOW_MS)
        if (elapsedMs < patienceMs) return false
        st.reconnects++
        st.windowStartMs = nowMs
        st.windowStartBytes = totalBytes
        return true
    }

    companion object {
        const val WINDOW_MS = 20_000L
        const val MAX_WINDOW_MS = 60_000L
        private const val MIN_RATE_TICK_MS = 400L
        private const val FAST_ENOUGH_BPS = 32L * 1024L
        private const val STALLED_AFTER_FAST_BPS = 4L * 1024L
        private const val STALLED_ALWAYS_SLOW_BPS = 512L
        private const val RECOVERED_BYTES = 64L * 1024L
    }
}
