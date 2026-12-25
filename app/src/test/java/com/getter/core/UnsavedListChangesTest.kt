package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Test

class UnsavedListChangesTest {

    private var now = 1_000L
    private var uptime = 50_000L
    private val changes = UnsavedListChanges(nowMs = { now }, uptimeMs = { uptime })

    private fun task(id: String, status: DownloadStatus = DownloadStatus.QUEUED, createdAt: Long = 1) = DownloadTask(
        id = id, title = id, url = "https://example.com/$id", totalBytes = -1, downloadedBytes = 0,
        speedBytesPerSec = 0, activeThreads = 0, status = status, category = DownloadCategory.GENERAL,
        mimeType = "", destinationPath = "/$id", createdAt = createdAt
    )

    @Test
    fun `without changes the saved list is shown`() {
        val saved = listOf(task("a"), task("b"))
        assertEquals(saved, changes.merge(saved, mapOf("a" to 5L, "b" to 5L), shown = listOf(task("gone"))))
    }

    @Test
    fun `a new download stays in the list until it is saved`() {
        changes.added("new")
        val new = task("new", createdAt = 9)
        val old = task("old", createdAt = 3)
        assertEquals(listOf(new, old), changes.merge(listOf(old), mapOf("old" to 3L), listOf(new, old)))
        assertEquals(listOf(new, old), changes.merge(listOf(new, old), mapOf("old" to 3L, "new" to 9L), listOf(new, old)))
        // Once saved, the database decides again.
        assertEquals(listOf(old), changes.merge(listOf(old), mapOf("old" to 3L), listOf(new, old)))
    }

    @Test
    fun `an older saved status doesn't replace a newer one`() {
        changes.changed("a")
        val failed = listOf(task("a", DownloadStatus.FAILED))
        val queued = listOf(task("a", DownloadStatus.QUEUED))
        assertEquals(queued, changes.merge(failed, mapOf("a" to 999L), queued))
        val downloading = listOf(task("a", DownloadStatus.DOWNLOADING))
        assertEquals(downloading, changes.merge(downloading, mapOf("a" to 1_000L), queued))
    }

    @Test
    fun `a deleted download doesn't come back`() {
        changes.added("a")
        changes.removed(listOf("a"))
        val stale = listOf(task("a"), task("b"))
        assertEquals(listOf(task("b")), changes.merge(stale, mapOf("a" to 1L, "b" to 1L), listOf(task("b"))))
        assertEquals(listOf(task("b")), changes.merge(listOf(task("b")), mapOf("b" to 1L), listOf(task("b"))))
    }

    @Test
    fun `changes that were never saved are forgotten, even when the clock is moved`() {
        changes.changed("a")
        changes.removed(listOf("b"))
        now = 10L
        uptime += 10_001L
        val saved = listOf(task("a", DownloadStatus.PAUSED), task("b"))
        assertEquals(saved, changes.merge(saved, mapOf("a" to 10L, "b" to 10L), listOf(task("a"))))
    }
}
