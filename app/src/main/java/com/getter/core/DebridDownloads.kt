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

/**
 * Adds a card that waits until [service] has the torrent of [magnet], and then turns into downloads of its files.
 * [torrentId] is the one whose files were picked: an account can have the same torrent more than once.
 */
fun DownloadManagerCore.enqueueDebridTorrent(context: Context, service: DebridService, torrentId: String, magnet: String, name: String) {
    init(context)
    val waiting = activeDownloads.value.filter { it.downloadMode == service.waitMode }
    waiting.firstOrNull { it.extractorSourceUrl == torrentId }?.let {
        resumeDownload(it.id)
        return
    }
    // The service lost the one an older card waited for.
    magnetHash(magnet)?.let { hash ->
        waiting.filter { it.status == DownloadStatus.FAILED && magnetHash(it.url) == hash }.forEach { deleteDownload(it.id, deleteFileFromDisk = false) }
    }
    val category = DownloadCategory.GENERAL
    // Nothing is saved here. It has an ending of its own so it can't be the name of a real file.
    val place = SaveFolders.placeFor(category)
    val file = resolveDestinationFile(sanitizeFileName(name).ifBlank { "torrent" } + ".waiting", place)
    addDebridTasks(
        listOf(
            newDebridTask(
                title = name.ifBlank { tr("Torrent") }, url = magnet, mode = service.waitMode, category = category,
                mimeType = "application/x-bittorrent", path = file.absolutePath, treeUri = null, createdAt = System.currentTimeMillis(), source = torrentId
            )
        )
    )
}

/** Downloads [files], which [service] has ready, as one group. */
fun DownloadManagerCore.enqueueDebridFiles(
    context: Context, service: DebridService, magnet: String, name: String, files: List<DebridFile>, inFolder: Boolean = files.size > 1
) {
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
            val place = if (inFolder) usual.subfolder(MediaPlaylists.folderName(name)) else usual
            val destination = resolveDestinationFile(title, place, extraReservedPaths = reserved)
            reserved.add(destination.absolutePath)
            newDebridTask(
                title = destination.name, url = file.link.orEmpty(), mode = service.fileMode, category = category, mimeType = mimeType,
                path = destination.absolutePath, treeUri = place.folder.treeUri, createdAt = now + i, source = file.link
            ).copy(
                totalBytes = file.size.takeIf { it > 0 } ?: -1L,
                groupId = group.id,
                groupName = group.name
            )
        }
    )
}

private fun newDebridTask(
    title: String, url: String, mode: String, category: DownloadCategory, mimeType: String, path: String, treeUri: String?, createdAt: Long, source: String?
) = DownloadTask(
    id = UUID.randomUUID().toString(), title = title, url = url, totalBytes = -1L, downloadedBytes = 0L, speedBytesPerSec = 0L,
    activeThreads = 0, status = DownloadStatus.QUEUED, category = category, mimeType = mimeType, destinationPath = path,
    requestedThreads = UserPreferencesManager.maxThreadsPerTask.value.coerceIn(1, 32), downloadMode = mode,
    // What the service calls it: the torrent of a waiting card, or the link of a file. It stays when a file gets its real address,
    // and no other server may see it.
    extractorSourceUrl = source, destinationTreeUri = treeUri, createdAt = createdAt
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

/**
 * How many bytes a file has that a service just gave an address for: what it [said] then, or else what its list of files says ([listed]).
 * Torrents packed into archives only have a size from then on.
 */
internal fun debridFileSize(said: Long, listed: Long): Long = if (said > 0) said else listed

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

    val id = task.extractorSourceUrl ?: throw DebridFailure("${service.label} no longer has this torrent. Open its link again.")
    var incomplete = 0
    var asked = 0
    var problems = 0
    while (true) {
        try {
            when (val torrent = torrents.look(id)) {
                // The missing links can come a moment later.
                is DebridTorrent.Ready -> if (torrent.missing == 0 || ++incomplete > 3) {
                    if (currentTaskEpoch(task.id) != epoch) return
                    // This card may have brought some of them before.
                    val there = activeDownloads.value.filter { it.createdAt >= task.createdAt }.mapNotNullTo(HashSet()) { it.extractorSourceUrl }
                    enqueueDebridFiles(
                        ctx, service, task.url, torrent.name.ifBlank { task.title }, torrent.files.filter { it.link !in there },
                        inFolder = torrent.files.size + torrent.missing > 1
                    )
                    if (torrent.missing > 0) throw DebridFailure("Files of this torrent that ${service.label} gives no link for: ${torrent.missing}")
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
