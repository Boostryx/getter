package com.getter.core

import android.content.Context
import com.getter.core.debrid.DebridBusy
import com.getter.core.debrid.DebridFailure
import com.getter.core.debrid.DebridFile
import com.getter.core.debrid.DebridService
import com.getter.core.debrid.DebridTorrent
import com.getter.core.debrid.DebridTorrents
import com.getter.core.debrid.magnetHash
import com.getter.media.MediaPlaylists
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Adds a card that waits until [service] has the torrent of [magnet], and then turns into downloads of its files. */
fun DownloadManagerCore.enqueueDebridTorrent(context: Context, service: DebridService, magnet: String, name: String) {
    init(context)
    val hash = magnetHash(magnet)
    val waiting = activeDownloads.value.firstOrNull { it.downloadMode == service.waitMode && magnetHash(it.url) == hash }
    if (waiting != null) {
        resumeDownload(waiting.id)
        return
    }
    val category = DownloadCategory.GENERAL
    // Nothing is saved here. It has an ending of its own so it can't be the name of a real file.
    val place = SaveFolders.placeFor(category)
    val file = resolveDestinationFile(sanitizeFileName(name).ifBlank { "torrent" } + ".waiting", place)
    addDebridTasks(
        listOf(
            newDebridTask(
                title = name.ifBlank { tr("Torrent") }, url = magnet, mode = service.waitMode, category = category,
                mimeType = "application/x-bittorrent", path = file.absolutePath, treeUri = null, createdAt = System.currentTimeMillis()
            )
        )
    )
}

/** Downloads [files], which [service] has ready, as one group. */
fun DownloadManagerCore.enqueueDebridFiles(context: Context, service: DebridService, magnet: String, name: String, files: List<DebridFile>) {
    init(context)
    // Files added later join the ones of the same torrent.
    val group = TaskGroup(UUID.nameUUIDFromBytes("debrid ${magnetHash(magnet) ?: magnet}".toByteArray()).toString(), name)
    val reserved = HashSet<String>()
    val now = System.currentTimeMillis()
    addDebridTasks(
        files.filter { it.link != null }.mapIndexed { i, file ->
            val title = resolveCleanFileName(file.name, file.name)
            val mimeType = inferMimeType(title, title)
            val category = MdmFileUtils.classifyCategory(title, title, mimeType)
            val usual = SaveFolders.placeFor(category)
            val place = if (files.size > 1) usual.subfolder(MediaPlaylists.folderName(name)) else usual
            val destination = resolveDestinationFile(title, place, extraReservedPaths = reserved)
            reserved.add(destination.absolutePath)
            newDebridTask(
                title = destination.name, url = file.link.orEmpty(), mode = service.fileMode, category = category, mimeType = mimeType,
                path = destination.absolutePath, treeUri = place.folder.treeUri, createdAt = now + i
            ).copy(
                // Stays when the address of the file itself takes the place of the link.
                refererUrl = file.link,
                totalBytes = file.size.takeIf { it > 0 } ?: -1L,
                groupId = group.id,
                groupName = group.name
            )
        }
    )
}

private fun newDebridTask(
    title: String, url: String, mode: String, category: DownloadCategory, mimeType: String, path: String, treeUri: String?, createdAt: Long
) = DownloadTask(
    id = UUID.randomUUID().toString(), title = title, url = url, totalBytes = -1L, downloadedBytes = 0L, speedBytesPerSec = 0L,
    activeThreads = 0, status = DownloadStatus.QUEUED, category = category, mimeType = mimeType, destinationPath = path,
    requestedThreads = UserPreferencesManager.maxThreadsPerTask.value.coerceIn(1, 32), downloadMode = mode,
    destinationTreeUri = treeUri, createdAt = createdAt
)

private fun DownloadManagerCore.addDebridTasks(tasks: List<DownloadTask>) {
    if (tasks.isEmpty()) return
    for (task in tasks) {
        taskByteCounters[task.id] = AtomicLong(0L)
        runtimeOverlays[task.id] = RuntimeTaskOverlay(statusOverride = DownloadStatus.QUEUED, liveDownloadedBytes = 0L)
    }
    showNewTasks(tasks.reversed())
    scope.launch {
        awaitInitialized()
        tasks.forEach { saveNewTask(it) }
        pumpQueue()
    }
}

/** Whether a download needs no place in the queue: it is live, or it only waits for a debrid service. */
internal fun runsBesideQueue(source: String?, mode: String?): Boolean = isLiveSource(source) || DebridService.waitingIn(mode) != null

/** Waits until [service] has the torrent of [task], and puts its files in the place of [task]. */
internal suspend fun DownloadManagerCore.waitForDebrid(task: DownloadTask, service: DebridService, epoch: Long) {
    val ctx = appContext ?: throw IllegalStateException("Download engine not ready")
    val torrents = DebridTorrents.of(service)
    var stage = ""
    fun show(text: String) {
        if (text == stage) return
        stage = text
        transientStageMessages[task.id] = text
        updateInMemoryTask(task.id) { if (it.status == DownloadStatus.DOWNLOADING) it.copy(errorMessage = text) else it }
    }
    setOverlayFromJob(task.id, epoch, RuntimeTaskOverlay(statusOverride = DownloadStatus.DOWNLOADING, liveDownloadedBytes = 0L))
    updateInMemoryTask(task.id) { it.copy(status = DownloadStatus.DOWNLOADING, errorCode = null) }
    show("Waiting for ${service.label}…")

    var id: String? = null
    var asked = 0
    var problems = 0
    while (true) {
        try {
            val known = id ?: torrents.find(task.url)
                ?: throw DebridFailure("${service.label} no longer has this torrent. Open its link again.")
            id = known
            when (val torrent = torrents.look(known)) {
                is DebridTorrent.Ready -> {
                    if (currentTaskEpoch(task.id) != epoch) return
                    enqueueDebridFiles(ctx, service, task.url, torrent.name.ifBlank { task.title }, torrent.files)
                    transientStageMessages.remove(task.id)
                    // Deleting waits for this job to end, so it can't be done from here.
                    deleteDownload(task.id, deleteFileFromDisk = false)
                    return
                }
                is DebridTorrent.NeedsFiles -> throw DebridFailure("No files are picked yet. Open the torrent's link again.")
                is DebridTorrent.Loading -> show("${service.label} loads the torrent · ${torrent.percent ?: 0}%")
            }
            problems = 0
        } catch (e: DebridBusy) {
            if (++problems >= MAX_PROBLEMS) throw DebridFailure(e.message.orEmpty())
        } catch (e: IOException) {
            // Without a connection the usual rules for downloads apply.
            if (++problems >= 3 || !NetworkMonitor.currentSnapshot(ctx).isConnected) throw e
        }
        asked++
        // Most torrents are there at once. The others can take hours.
        delay(if (asked <= 5) 2_000L else if (asked <= 20) 10_000L else 30_000L)
    }
}

private const val MAX_PROBLEMS = 10

/** Forgets a torrent at [service] that was only added to see its files. */
fun DownloadManagerCore.takeBackDebridTorrent(service: DebridService, id: String) {
    scope.launch { runCatching { DebridTorrents.of(service).takeBack(id) } }
}
