package com.getter.core

import kotlinx.coroutines.launch

/** Downloads that belong together, such as the videos of a playlist or the links of a batch. */
data class TaskGroup(val id: String, val name: String)

/** A group with all its downloads, in the order they were added. */
data class DownloadGroup(val id: String, val name: String, val tasks: List<DownloadTask>) {
    val doneCount: Int = tasks.count { it.status == DownloadStatus.COMPLETED }
    val failedCount: Int = tasks.count { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.NEEDS_REFRESH }
    val isDone: Boolean get() = doneCount == tasks.size

    val running: List<DownloadTask>
        get() = tasks.filter {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.MERGING
        }

    /** What "Resume" goes on with, failed downloads included. */
    val stopped: List<DownloadTask>
        get() = tasks.filter {
            it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED || it.status == DownloadStatus.NEEDS_REFRESH
        }

    val speedBytesPerSec: Long get() = tasks.sumOf { if (it.status == DownloadStatus.DOWNLOADING) it.speedBytesPerSec else 0L }

    /** What is on the phone so far. */
    val savedBytes: Long
        get() = tasks.sumOf { if (it.status == DownloadStatus.COMPLETED) maxOf(it.totalBytes, it.downloadedBytes, 0L) else maxOf(it.downloadedBytes, 0L) }

    /** Every download counts the same, as the size of a video is only known once it starts. */
    val progress: Float
        get() = tasks.sumOf { if (it.status == DownloadStatus.COMPLETED) 100 else it.progressPercent } / (100f * tasks.size)
}

/** A line of the downloads list. */
sealed interface DownloadListItem {
    val key: String

    data class Single(val task: DownloadTask, val isInGroup: Boolean) : DownloadListItem {
        override val key get() = task.id
    }

    data class Group(val group: DownloadGroup) : DownloadListItem {
        override val key get() = "group-" + group.id
    }
}

/** The groups among [all] downloads. A download that is alone in its group is shown like any other. */
fun downloadGroups(all: List<DownloadTask>): Map<String, DownloadGroup> =
    all.filter { it.groupId != null }.groupBy { it.groupId.orEmpty() }.filterValues { it.size > 1 }.mapValues { (id, tasks) ->
        DownloadGroup(id, tasks.firstNotNullOfOrNull { it.groupName?.ifBlank { null } }.orEmpty(), tasks.sortedWith(addedOrder))
    }

/**
 * Puts the downloads of a group behind one line, where the first of them would be. [shown] is what is left after
 * filtering, already sorted; the downloads of a group are only listed when it is in [openGroups].
 */
fun groupedList(
    shown: List<DownloadTask>,
    groups: Map<String, DownloadGroup>,
    openGroups: Set<String>,
    inAddedOrder: Boolean
): List<DownloadListItem> {
    if (groups.isEmpty()) return shown.map { DownloadListItem.Single(it, isInGroup = false) }
    val members = shown.filter { it.groupId in groups }.groupBy { it.groupId }
    val listed = HashSet<String>()
    return buildList {
        for (task in shown) {
            val group = groups[task.groupId]
            if (group == null) {
                add(DownloadListItem.Single(task, isInGroup = false))
            } else if (listed.add(group.id)) {
                add(DownloadListItem.Group(group))
                if (group.id in openGroups) {
                    val tasks = members[group.id].orEmpty()
                    (if (inAddedOrder) tasks.sortedWith(addedOrder) else tasks).forEach { add(DownloadListItem.Single(it, isInGroup = true)) }
                }
            }
        }
    }
}

// Several can be added in the same millisecond; the videos of a playlist mostly have numbers then.
private val addedOrder = compareBy<DownloadTask> { it.createdAt }.thenBy { it.title }

/** Puts downloads into [group], or takes them out of theirs. */
fun DownloadManagerCore.setTaskGroup(taskIds: Collection<String>, group: TaskGroup?) {
    val ids = taskIds.toList()
    ids.forEach { id -> updateInMemoryTask(id) { it.copy(groupId = group?.id, groupName = group?.name) } }
    scope.launch {
        val now = System.currentTimeMillis()
        ids.forEach { id ->
            awaitFirstSave(id)
            downloadDao?.updateTaskGroup(id, group?.id, group?.name, now)
        }
    }
}
