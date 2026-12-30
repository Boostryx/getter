package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadGroupsTest {

    private fun task(
        id: String, group: String? = null, createdAt: Long = 0, status: DownloadStatus = DownloadStatus.PAUSED,
        total: Long = 100, done: Long = 0, speed: Long = 0
    ) = DownloadTask(
        id = id, title = id, url = "https://example.com/$id", totalBytes = total, downloadedBytes = done,
        speedBytesPerSec = speed, activeThreads = 0, status = status, category = DownloadCategory.VIDEO, mimeType = "",
        destinationPath = "/$id", createdAt = createdAt, groupId = group, groupName = group?.let { "Name of $it" }
    )

    private val newestFirst = listOf(
        task("new", createdAt = 9), task("p2", "p", 5), task("p1", "p", 4), task("old", createdAt = 1), task("p0", "p", 0)
    )

    private fun keys(open: Set<String>, shown: List<DownloadTask> = newestFirst, inAddedOrder: Boolean = true) =
        groupedList(shown, downloadGroups(newestFirst), open, inAddedOrder).map { it.key }

    @Test
    fun `a closed group is one line where its newest download would be`() {
        assertEquals(listOf("new", "group-p", "old"), keys(open = emptySet()))
    }

    @Test
    fun `an open group lists its downloads in the order they were added`() {
        assertEquals(listOf("new", "group-p", "p0", "p1", "p2", "old"), keys(open = setOf("p")))
        assertEquals(listOf("new", "group-p", "p2", "p1", "p0", "old"), keys(open = setOf("p"), inAddedOrder = false))
    }

    @Test
    fun `a filter hides downloads of a group but not what is left of it`() {
        val shown = newestFirst.filter { it.id == "p1" || it.id == "old" }
        assertEquals(listOf("group-p", "p1", "old"), keys(open = setOf("p"), shown = shown))
        val group = downloadGroups(newestFirst).getValue("p")
        assertEquals("the card is about the whole group", 3, group.tasks.size)
        assertEquals("Name of p", group.name)
    }

    @Test
    fun `a download that is alone in its group is shown like any other`() {
        val tasks = listOf(task("a", "x"), task("b"))
        assertTrue(downloadGroups(tasks).isEmpty())
        assertEquals(listOf("a", "b"), groupedList(tasks, downloadGroups(tasks), setOf("x"), true).map { it.key })
    }

    @Test
    fun `a group sums up its downloads`() {
        val group = DownloadGroup(
            "g", "G", listOf(
                task("a", status = DownloadStatus.COMPLETED, total = -1, done = 300),
                task("b", status = DownloadStatus.DOWNLOADING, done = 50, speed = 7),
                task("c", status = DownloadStatus.FAILED),
                task("d", status = DownloadStatus.QUEUED, total = -1)
            )
        )
        assertEquals(1, group.doneCount)
        assertEquals(1, group.failedCount)
        assertEquals(350L, group.savedBytes)
        assertEquals(7L, group.speedBytesPerSec)
        assertEquals(0.375f, group.progress, 0.001f)
        assertEquals(listOf("b", "d"), group.running.map { it.id })
        assertEquals(listOf("c"), group.stopped.map { it.id })
        assertFalse(group.isDone)
    }
}
