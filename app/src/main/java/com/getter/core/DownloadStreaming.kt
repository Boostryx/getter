package com.getter.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.getter.media.MediaDownloadMode
import com.getter.torrent.TorrentFileHelper
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class StreamPlayheadHint(val byteOffset: Long, val updatedAtMs: Long)

fun DownloadManagerCore.isStreamableMediaTask(task: DownloadTask): Boolean {
    if (task.status == DownloadStatus.COMPLETED ||
        task.status == DownloadStatus.FAILED ||
        task.status == DownloadStatus.NEEDS_REFRESH
    ) {
        return false
    }
    if (task.mimeType.startsWith("image/", ignoreCase = true)) return false
    // Stream Now plays the growing ".part" file or the single source address. Playlist (HLS) and
    // yt-dlp downloads have neither, and split video+audio needs merging first, so they can't stream.
    if (task.downloadMode == MediaDownloadMode.HLS || task.downloadMode == MediaDownloadMode.YTDLP) return false
    if (task.downloadMode == MediaDownloadMode.HTTP && !task.companionAudioUrl.isNullOrBlank()) return false
    // It would play the whole video.
    if (task.downloadMode == MediaDownloadMode.HTTP && clipOf(task) != null) return false
    return task.category == DownloadCategory.VIDEO ||
        task.category == DownloadCategory.MUSIC ||
        TorrentFileHelper.isPlayableMediaName(task.title)
}

fun DownloadManagerCore.reportStreamPlayhead(taskId: String, trackType: String, byteOffset: Long) {
    if (byteOffset < 0L) return
    activeStreamPlayheads["$taskId:$trackType"] = StreamPlayheadHint(
        byteOffset = byteOffset,
        updatedAtMs = System.currentTimeMillis()
    )
}

fun DownloadManagerCore.canSteerSegmentsToPlayhead(taskId: String): Boolean = streamSteerableTasks.contains(taskId)

fun DownloadManagerCore.clearStreamPlayhead(taskId: String) {
    activeStreamPlayheads.remove("$taskId:MAIN")
    activeStreamPlayheads.remove("$taskId:VIDEO")
    activeStreamPlayheads.remove("$taskId:AUDIO")
}

fun DownloadManagerCore.isOffsetNearActiveWriteFrontier(
    taskId: String,
    trackType: String,
    targetOffset: Long,
    maxLagBytes: Long = 512L * 1024L
): Boolean {
    if (targetOffset < 0L) return false
    val liveTracks = when (trackType) {
        "AUDIO" -> activeAudioSegmentTracks[taskId]
        else -> activeSegmentTracks[taskId]
    } ?: return false
    return liveTracks.any { tr ->
        if (targetOffset !in tr.startByte..tr.endByte) return@any false
        val done = tr.counter.get().coerceIn(0L, (tr.endByte - tr.startByte + 1L).coerceAtLeast(0L))
        val writeFrontier = tr.startByte + done
        writeFrontier < targetOffset && (targetOffset - writeFrontier) <= maxLagBytes
    }
}

fun DownloadManagerCore.isTaskIncompleteForStreaming(taskId: String): Boolean {
    val t = _activeDownloads.value.firstOrNull { it.id == taskId } ?: return true
    return t.status != DownloadStatus.COMPLETED
}

fun DownloadManagerCore.getWrittenRangesSnapshot(taskId: String, trackType: String, stagingFile: File): List<LongRange> {
    val liveTracks = when (trackType) {
        "AUDIO" -> activeAudioSegmentTracks[taskId]
        else -> activeSegmentTracks[taskId]
    }
    if (!liveTracks.isNullOrEmpty()) {
        return liveTracks.mapNotNull { tr ->
            val done = tr.counter.get().coerceIn(0L, (tr.endByte - tr.startByte + 1L).coerceAtLeast(0L))
            if (done > 0L) tr.startByte..(tr.startByte + done - 1L) else null
        }
    }
    val dbSegments = runCatching {
        kotlinx.coroutines.runBlocking { downloadDao?.getSegmentsForTask(taskId, trackType).orEmpty() }
    }.getOrDefault(emptyList())
    if (dbSegments.isNotEmpty()) {
        return dbSegments.mapNotNull { seg ->
            val done = seg.downloadedBytes.coerceIn(0L, (seg.endByte - seg.startByte + 1L).coerceAtLeast(0L))
            if (done > 0L) seg.startByte..(seg.startByte + done - 1L) else null
        }
    }
    if (stagingFile.exists() && stagingFile.length() > 0L && !File("${stagingFile.absolutePath}.prealloc").exists()) {
        return listOf(0L until stagingFile.length())
    }
    return emptyList()
}

fun DownloadManagerCore.refreshSessionUrlsForStreaming(taskId: String): DirectStreamSession? {
    val ctx = appContext ?: return null
    val cur = _activeDownloads.value.firstOrNull { it.id == taskId } ?: return null
    val refreshedOk = runCatching {
        kotlinx.coroutines.runBlocking { tryAutoRefreshExpiredTask(cur) }
    }.getOrDefault(false)
    if (!refreshedOk) return null
    val updated = _activeDownloads.value.firstOrNull { it.id == taskId } ?: return null
    return buildDirectStreamSession(ctx, updated, tokenOverride = "")
}

fun DownloadManagerCore.cancelDirectStreamPrep() {
    activeDirectStreamPrepJob?.cancel()
    activeDirectStreamPrepJob = null
    _directStreamPrepState.value = null
}

fun DownloadManagerCore.streamMediaDownload(
    context: Context,
    taskId: String,
    preferredPlayerPackage: String? = null
) {
    val appCtx = context.applicationContext
    appContext = appCtx
    cancelDirectStreamPrep()

    val initial = _activeDownloads.value.firstOrNull { it.id == taskId } ?: return
    if (initial.status == DownloadStatus.COMPLETED) {
        SystemFileIntegration.openDownloadedFile(context, initial)
        return
    }

    val job = scope.launch {
        try {
            val target = _activeDownloads.value.firstOrNull { it.id == taskId } ?: return@launch
            val sessionSpec = buildDirectStreamSession(appCtx, target, tokenOverride = "")
            if (sessionSpec == null) {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(appCtx, tr("Unable to open live stream yet"), android.widget.Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            val registered = DirectMediaStreamServer.registerAndGetStreamTarget(appCtx, sessionSpec)

            if (registered == null) {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(appCtx, tr("Unable to start local stream bridge"), android.widget.Toast.LENGTH_SHORT).show()
                }
                return@launch
            }

            val (streamUrl, streamMime) = registered
            withContext(Dispatchers.Main) {
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(streamUrl), streamMime)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra("title", target.title)
                }
                val launchedTargeted = if (!preferredPlayerPackage.isNullOrBlank()) {
                    val targeted = Intent(viewIntent).setPackage(preferredPlayerPackage)
                    runCatching { context.startActivity(targeted) }.isSuccess
                } else {
                    false
                }
                if (!launchedTargeted) {
                    val chooser = Intent.createChooser(viewIntent, tr("Stream {0}", target.title)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(SystemFileIntegration.downloadEntry(appCtx)))
                    }
                    val opened = runCatching { context.startActivity(chooser) }.isSuccess
                    if (!opened) {
                        android.widget.Toast.makeText(
                            appCtx,
                            tr("Install VLC Media Player to stream live downloads"),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        } finally {
            if (activeDirectStreamPrepJob === coroutineContext[Job]) {
                activeDirectStreamPrepJob = null
                if (_directStreamPrepState.value?.taskId == taskId) {
                    _directStreamPrepState.value = null
                }
            }
        }
    }
    activeDirectStreamPrepJob = job
}

private fun DownloadManagerCore.buildDirectStreamSession(
    appCtx: Context,
    task: DownloadTask,
    tokenOverride: String
): DirectStreamSession? {
    if (!task.url.startsWith("http", true)) return null
    val streamMime = task.mimeType.takeIf {
        it.isNotBlank() && it != "application/octet-stream"
    } ?: MdmFileUtils.guessMimeTypeFromExtension(task.title.substringAfterLast('.', ""))

    return DirectStreamSession(
        token = tokenOverride,
        taskId = task.id,
        kind = DirectStreamKind.PROGRESSIVE,
        fileName = task.title,
        mimeType = streamMime,
        finalFilePath = task.destinationPath,
        videoUrl = task.url,
        videoPartPath = "${task.destinationPath}.part",
        videoTotalBytes = task.totalBytes,
        cookies = task.cookies,
        userAgent = task.userAgent,
        refererUrl = task.refererUrl,
        extraHeaders = decodeCustomHeadersMap(task.customHeadersJson)
    )
}
