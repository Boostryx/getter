package com.getter.core

import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers changes to the downloads list that the database may not have caught up with.
 *
 * The list shown in the app changes at once, and is also rebuilt each time the database changes. Such a
 * rebuild can come from just before the latest change, and used to undo it for a moment: a new download
 * disappeared, a deleted one came back, or a resumed one said "Failed" again.
 */
internal class UnsavedListChanges(
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val uptimeMs: () -> Long = SystemClock::elapsedRealtime
) {
    /** [at] is compared with a saved row's updatedAt; [uptime] can't be moved by changing the clock. */
    private class Change(val at: Long, val uptime: Long)

    private val edited = ConcurrentHashMap<String, Change>()
    private val added = ConcurrentHashMap<String, Change>()
    private val removed = ConcurrentHashMap<String, Change>()

    fun changed(id: String) {
        edited[id] = Change(nowMs(), uptimeMs())
    }

    fun added(id: String) {
        added[id] = Change(nowMs(), uptimeMs())
    }

    fun removed(ids: Collection<String>) {
        val change = Change(nowMs(), uptimeMs())
        ids.forEach { id ->
            removed[id] = change
            added.remove(id)
            edited.remove(id)
        }
    }

    /**
     * The list to show: [saved] from the database, except where [shown] is newer. [savedAt] is when each
     * saved download was last written.
     */
    fun merge(saved: List<DownloadTask>, savedAt: Map<String, Long>, shown: List<DownloadTask>): List<DownloadTask> {
        forgetOldChanges()
        added.keys.removeAll(savedAt.keys)
        removed.keys.retainAll(savedAt.keys)

        val shownById = shown.associateBy { it.id }
        val upToDate = saved.mapNotNull { task ->
            val change = edited[task.id]
            when {
                removed.containsKey(task.id) -> null
                change != null && savedAt.getValue(task.id) < change.at -> shownById[task.id] ?: task
                else -> task
            }
        }
        val notSavedYet = shown.filter { added.containsKey(it.id) }
        if (notSavedYet.isEmpty()) return upToDate
        return (notSavedYet + upToDate).sortedByDescending { it.createdAt }
    }

    // A change that never reached the database must not hide what is really saved.
    private fun forgetOldChanges() {
        val oldest = uptimeMs() - KEEP_MS
        listOf(edited, added, removed).forEach { changes -> changes.values.removeAll { it.uptime < oldest } }
    }

    private companion object {
        const val KEEP_MS = 10_000L
    }
}
