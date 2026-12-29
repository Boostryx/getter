package com.getter.torrent

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.getter.core.SystemFileIntegration
import com.getter.core.tr
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus

fun TorrentEngineManager.isPieceReady(infoHash: String, pieceIndex: Int): Boolean {
    val hash = infoHash.lowercase(Locale.ROOT)
    val sm = sessionManager
    if (sm != null && sm.isRunning) {
        val handle = findHandle(sm, hash)
        if (handle != null && handle.isValid) {
            return runCatching { handle.havePiece(pieceIndex) }.getOrDefault(false)
        }
    }
    val task = _torrents.value.firstOrNull { it.infoHash == hash } ?: return false
    return task.status == TorrentStatusState.COMPLETED || task.status == TorrentStatusState.SEEDING
}

fun TorrentEngineManager.isTorrentActiveForStreaming(infoHash: String): Boolean {
    val hash = infoHash.lowercase(Locale.ROOT)
    if (deletedHashes.contains(hash)) return false
    val sm = sessionManager
    if (sm != null && sm.isRunning) {
        val handle = findHandle(sm, hash)
        if (handle != null && handle.isValid) {
            val st = runCatching { handle.status() }.getOrNull()
            if (st != null) {
                val paused = st.flags().and_(TorrentFlags.PAUSED).non_zero()
                if (st.errorCode().value != 0) return false
                if (!paused) return true
                val tState = st.state()
                return st.isFinished || st.isSeeding || tState == TorrentStatus.State.FINISHED
            }
        }
    }
    val task = _torrents.value.firstOrNull { it.infoHash == hash } ?: return false
    return task.status.isActiveTransfer ||
        task.status == TorrentStatusState.COMPLETED ||
        task.status == TorrentStatusState.SEEDING
}

fun TorrentEngineManager.clearActiveStreamPlayhead(infoHash: String) {
    val hash = infoHash.lowercase(Locale.ROOT)
    activeStreamPieceByHash.remove(hash)
    activeStreamFileByHash.remove(hash)
    lastCriticalDeadlineMsByHash.remove(hash)
}

fun TorrentEngineManager.cancelStreamBuffering() {
    activeStreamForceOpen = null
    activeStreamLaunchCallback = null
    activeStreamBufferJob?.cancel()
    activeStreamBufferJob = null
    _streamBufferingState.value = null
}

fun TorrentEngineManager.forceLaunchBufferedStream() {
    activeStreamForceOpen?.set(true)
}

fun TorrentEngineManager.prioritizeStreamWindow(
    infoHash: String,
    currentPiece: Int,
    fileLastPiece: Int,
    fileFirstPiece: Int = 0,
    urgentWait: Boolean = false,
    fileIndex: Int? = null
) {
    if (currentPiece < 0 || fileLastPiece < 0) return
    val hash = infoHash.lowercase(Locale.ROOT)
    if (fileIndex != null && fileIndex >= 0) activeStreamFileByHash[hash] = fileIndex
    val sm = sessionManager ?: return
    if (!sm.isRunning) return
    val handle = findHandle(sm, hash) ?: return
    if (!handle.isValid) return

    runCatching {
        val ti = TorrentInfoCopies.of(hash) ?: return@runCatching
        val numPieces = ti.numPieces()
        if (numPieces <= 0) return@runCatching
        val pieceLen = ti.pieceLength().coerceAtLeast(16 * 1024)
        val maxValid = numPieces - 1
        val safeLast = fileLastPiece.coerceIn(0, maxValid)
        val safeFirst = fileFirstPiece.coerceIn(0, safeLast)
        val safeCurrent = currentPiece.coerceIn(safeFirst, safeLast)

        val tailPieces = ((4L * 1024L * 1024L + pieceLen.toLong() - 1L) / pieceLen.toLong()).toInt().coerceIn(1, 3)
        val isEofProbe = safeCurrent >= (safeLast - tailPieces)
        if (!isEofProbe) {
            activeStreamPieceByHash[hash] = safeCurrent
        }

        val entity = latestDbEntities.firstOrNull { it.infoHash == hash }
        reinforceSequentialHeaderAndTail(
            hash = hash,
            handle = handle,
            ti = ti,
            selectedIndices = parseSelectedCsv(entity?.selectedFileIndicesCsv),
            priorityMap = parseFilePrioritiesCsv(entity?.filePrioritiesCsv),
            urgentTargetPiece = if (urgentWait) safeCurrent else null
        )
    }
}

fun TorrentEngineManager.streamOrOpenTorrentFile(
    context: Context,
    infoHash: String,
    fileItem: TorrentFileItem,
    preferredPlayerPackage: String? = null
) {
    val hash = infoHash.lowercase(Locale.ROOT)
    val appCtx = context.applicationContext
    val guessedMime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(
        fileItem.name.substringAfterLast('.', "")
    )
    val mime = if (fileItem.isMediaFile && guessedMime == "application/octet-stream") {
        if (TorrentFileHelper.isVideoFileName(fileItem.name)) "video/*" else "audio/*"
    } else {
        guessedMime
    }

    scope.launch {
        val file = File(fileItem.fullPath)

        if (fileItem.progressPercent >= 100 && file.exists() && file.length() > 0L) {
            if (!preferredPlayerPackage.isNullOrBlank()) {
                val contentUri = runCatching {
                    val authority = "${appCtx.packageName}.fileprovider"
                    androidx.core.content.FileProvider.getUriForFile(appCtx, authority, file)
                }.getOrNull()
                if (contentUri != null) {
                    val targeted = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(contentUri, mime)
                        setPackage(preferredPlayerPackage)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val launched = withContext(Dispatchers.Main) {
                        runCatching { context.startActivity(targeted) }.isSuccess
                    }
                    if (launched) return@launch
                }
            }
            val directIntent = SystemFileIntegration.buildOpenFileChooserIntent(
                context = appCtx,
                filePath = file.absolutePath,
                mimeType = mime,
                title = fileItem.name
            )
            if (directIntent != null) {
                val opened = withContext(Dispatchers.Main) {
                    runCatching { context.startActivity(directIntent) }.isSuccess
                }
                if (opened) return@launch
            }
        }

        if (!fileItem.isMediaFile) {
            openTorrentFile(context, fileItem)
            return@launch
        }

        // Record the file first: resuming below already sets piece priorities, and they should
        // favour this file from the start.
        if (fileItem.index >= 0) activeStreamFileByHash[hash] = fileItem.index

        val task = _torrents.value.firstOrNull { it.infoHash == hash }
        if (task != null) {
            val needsResume = task.status == TorrentStatusState.PAUSED || task.status == TorrentStatusState.ERROR
            val needsSequential = !task.sequentialDownload
            if (needsResume || needsSequential) {
                operationMutex.withLock {
                    if (needsResume) {
                        resumeTorrentLocked(hash, bypassMobilePolicy = true)
                    }
                    if (needsSequential) {
                        setSequentialDownloadLocked(hash, true)
                    }
                }
            }
        }

        val sm = ensureSessionStarted() ?: sessionManager
        val handle = if (sm != null && sm.isRunning) findHandle(sm, hash) else null
        val entity = latestDbEntities.firstOrNull { it.infoHash == hash } ?: torrentDao?.getTorrentByHash(hash)
        val ti = TorrentInfoCopies.of(hash)
            ?: entity?.torrentFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() in 1L..MAX_TORRENT_FILE_BYTES }?.let {
                runCatching { TorrentInfo(it) }.getOrNull()?.takeIf { info -> info.isValid }
            }

        if (ti == null || !ti.isValid) {
            withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(
                    appCtx,
                    tr("Metadata is still loading… try playing again in a moment"),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            return@launch
        }

        val fs = ti.files()
        if (fileItem.index !in 0 until fs.numFiles()) {
            openTorrentFile(context, fileItem)
            return@launch
        }

        val numPieces = ti.numPieces().coerceAtLeast(1)
        val pieceLen = ti.pieceLength().coerceAtLeast(16 * 1024)
        val fileOffset = fs.fileOffset(fileItem.index).coerceAtLeast(0L)
        val firstPiece = fs.pieceIndexAtFile(fileItem.index).coerceIn(0, numPieces - 1)
        val lastPiece = fs.lastPieceIndexAtFile(fileItem.index).coerceIn(firstPiece, numPieces - 1)
        prioritizeStreamWindow(hash, firstPiece, lastPiece, firstPiece, urgentWait = true, fileIndex = fileItem.index)

        val liveSavePath = runCatching { handle?.savePath() }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: entity?.savePath?.takeIf { it.isNotBlank() }
        val resolvedFilePath = liveSavePath?.let { base ->
            File(base, fs.filePath(fileItem.index)).absolutePath
        } ?: fileItem.fullPath

        val streamUrl = TorrentStreamServer.registerAndGetUrl(
            infoHash = hash,
            fileIndex = fileItem.index,
            filePath = resolvedFilePath,
            fileName = fileItem.name,
            fileSize = fileItem.sizeBytes,
            mimeType = mime,
            fileOffsetInTorrent = fileOffset,
            pieceLength = pieceLen,
            firstPiece = firstPiece,
            lastPiece = lastPiece
        )

        if (streamUrl == null) {
            openTorrentFile(context, fileItem)
            return@launch
        }

        val headCount = ((8L * 1024L * 1024L + pieceLen.toLong() - 1L) / pieceLen.toLong()).toInt().coerceIn(1, 4)
        val headEnd = minOf(lastPiece, firstPiece + headCount - 1)
        val tailCount = ((4L * 1024L * 1024L + pieceLen.toLong() - 1L) / pieceLen.toLong()).toInt().coerceIn(1, 3)
        val tailStart = maxOf(firstPiece, lastPiece - tailCount + 1)

        fun collectBootstrapPieces(): List<Int> {
            val list = ArrayList<Int>(headCount + tailCount)
            for (p in firstPiece..headEnd) list.add(p)
            for (p in tailStart..lastPiece) {
                if (p !in firstPiece..headEnd) list.add(p)
            }
            return list
        }

        val bootstrapPieces = collectBootstrapPieces()
        val bootstrapReady = {
            val h = sessionManager?.takeIf { it.isRunning }?.let { findHandle(it, hash) }
            if (h != null && h.isValid) {
                bootstrapPieces.all { p -> runCatching { h.havePiece(p) }.getOrDefault(false) }
            } else {
                true
            }
        }

        suspend fun launchPlayerNow() {
            withContext(Dispatchers.Main) {
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(Uri.parse(streamUrl), mime)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra("title", fileItem.name)
                }
                val launchedTargeted = if (!preferredPlayerPackage.isNullOrBlank()) {
                    val targeted = Intent(viewIntent).setPackage(preferredPlayerPackage)
                    runCatching { context.startActivity(targeted) }.isSuccess
                } else {
                    false
                }
                if (!launchedTargeted) {
                    val chooser = Intent.createChooser(viewIntent, tr("Stream {0}", fileItem.name)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(SystemFileIntegration.downloadEntry(appCtx)))
                    }
                    val opened = runCatching { context.startActivity(chooser) }.isSuccess
                    if (!opened) {
                        android.widget.Toast.makeText(
                            appCtx,
                            tr("Install VLC Media Player to stream live torrents"),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }

        if (bootstrapReady()) {
            launchPlayerNow()
            return@launch
        }

        cancelStreamBuffering()
        val forceFlag = AtomicBoolean(false)
        activeStreamForceOpen = forceFlag
        activeStreamBufferJob = coroutineContext[Job]

        val totalBootstrapBytes = bootstrapPieces.sumOf { p ->
            runCatching { ti.pieceSize(p).toLong() }.getOrElse { pieceLen.toLong() }.coerceAtLeast(0L)
        }.coerceAtLeast(pieceLen.toLong())

        val startHandle = sessionManager?.takeIf { it.isRunning }?.let { findHandle(it, hash) }
        val baselinePayloadDown = runCatching { startHandle?.status()?.allTimeDownload() ?: 0L }.getOrDefault(0L)

        try {
            while (isActive && !deletedHashes.contains(hash)) {
                if (forceFlag.get() || bootstrapReady()) {
                    _streamBufferingState.value = null
                    launchPlayerNow()
                    return@launch
                }
                if (!isTorrentActiveForStreaming(hash)) {
                    _streamBufferingState.value = null
                    return@launch
                }
                val curHandle = sessionManager?.takeIf { it.isRunning }?.let { findHandle(it, hash) }
                val curSt = runCatching { curHandle?.status() }.getOrNull()
                val haveCount = if (curHandle != null && curHandle.isValid) {
                    bootstrapPieces.count { p -> runCatching { curHandle.havePiece(p) }.getOrDefault(false) }
                } else 0
                val finishedPieceBytes = if (curHandle != null && curHandle.isValid) {
                    bootstrapPieces.sumOf { p ->
                        if (runCatching { curHandle.havePiece(p) }.getOrDefault(false)) {
                            runCatching { ti.pieceSize(p).toLong() }.getOrElse { pieceLen.toLong() }
                        } else 0L
                    }
                } else 0L
                val rawDelta = ((curSt?.allTimeDownload() ?: baselinePayloadDown) - baselinePayloadDown).coerceAtLeast(0L)
                val estimatedBytes = maxOf(finishedPieceBytes, minOf(rawDelta, (totalBootstrapBytes * 95L) / 100L))
                val speedBps = curSt?.downloadPayloadRate()?.toLong()?.coerceAtLeast(0L) ?: 0L
                val seeds = curSt?.numSeeds() ?: 0
                val peers = curSt?.numPeers() ?: 0
                val missingStart = bootstrapPieces.any { p ->
                    p <= headEnd && !(curHandle != null && curHandle.isValid && runCatching { curHandle.havePiece(p) }.getOrDefault(false))
                }
                val missingTail = bootstrapPieces.any { p ->
                    p >= tailStart && !(curHandle != null && curHandle.isValid && runCatching { curHandle.havePiece(p) }.getOrDefault(false))
                }
                val stageText = when {
                    seeds == 0 && peers == 0 -> "Connecting to peers for start & index pieces…"
                    missingStart && missingTail -> "Buffering start & EOF index pieces ($haveCount/${bootstrapPieces.size})…"
                    missingStart -> "Finishing video start buffer ($haveCount/${bootstrapPieces.size})…"
                    else -> "Finishing video seek index ($haveCount/${bootstrapPieces.size})…"
                }
                _streamBufferingState.value = TorrentStreamBufferingState(
                    infoHash = hash,
                    fileName = fileItem.name,
                    completedBootstrapPieces = haveCount,
                    totalBootstrapPieces = bootstrapPieces.size,
                    downloadedBootstrapBytes = estimatedBytes.coerceIn(0L, totalBootstrapBytes),
                    totalBootstrapBytes = totalBootstrapBytes,
                    downloadSpeedBps = speedBps,
                    connectedSeeds = seeds,
                    connectedPeers = peers,
                    statusText = stageText
                )
                delay(250L)
            }
        } finally {
            if (activeStreamForceOpen === forceFlag) {
                activeStreamForceOpen = null
                activeStreamBufferJob = null
                if (_streamBufferingState.value?.infoHash == hash) {
                    _streamBufferingState.value = null
                }
            }
        }
    }
}
