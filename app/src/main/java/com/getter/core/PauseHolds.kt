package com.getter.core

import java.util.concurrent.ConcurrentHashMap

/**
 * Tasks a pause is still working on. The queue must not start a held task: its PAUSED status may not be
 * in the database yet, so the queue would still read it as QUEUED. Holds are counted, so a task stays held
 * until every pause that took it (one task's own pause plus a Pause all, say) has finished.
 */
class PauseHolds {
    private val counts = ConcurrentHashMap<String, Int>()

    fun hold(id: String) {
        counts.merge(id, 1, Int::plus)
    }

    fun release(id: String) {
        counts.computeIfPresent(id) { _, n -> if (n <= 1) null else n - 1 }
    }

    fun isHeld(id: String): Boolean = counts.containsKey(id)
}
