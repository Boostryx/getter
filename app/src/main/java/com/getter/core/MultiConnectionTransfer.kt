package com.getter.core

import com.getter.data.DownloadSegmentEntity
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class MutableSegmentState(
    val segmentIndex: Int,
    val startByte: Long,
    endByte: Long,
    initialDownloaded: Long,
    initialCompleted: Boolean,
    initialWorkerSlot: Int = segmentIndex
) {
    @Volatile
    var endByte: Long = endByte
    @Volatile
    var workerSlot: Int = initialWorkerSlot
    val downloaded = AtomicLong(initialDownloaded)
    @Volatile
    var isCompleted: Boolean = initialCompleted
    @Volatile
    var claimed: Boolean = initialCompleted
    @Volatile
    var claimedAtMs: Long = System.currentTimeMillis()

    fun capacityBytes(): Long = (endByte - startByte + 1L).coerceAtLeast(1L)
    fun resumeOffset(): Long = startByte + downloaded.get().coerceIn(0L, capacityBytes())

    fun toEntity(taskId: String, trackType: String = "MAIN"): DownloadSegmentEntity {
        val end = endByte
        val cap = (end - startByte + 1L).coerceAtLeast(1L)
        val dl = downloaded.get().coerceIn(0L, cap)
        return DownloadSegmentEntity(
            taskId = taskId,
            segmentIndex = segmentIndex,
            startByte = startByte,
            endByte = end,
            downloadedBytes = dl,
            isCompleted = isCompleted || dl >= cap,
            trackType = trackType
        )
    }
}

internal suspend fun DownloadManagerCore.executeMultiThreadedDownload(
    task: DownloadTask,
    stagingFile: File,
    totalBytes: Long,
    threadCount: Int,
    byteCounter: AtomicLong,
    segmentTaskId: String = task.id,
    trackType: String = "MAIN",
    publishSegmentsToUi: Boolean = true
) = withContext(Dispatchers.IO) {
    val dao = downloadDao
    val existingLen = if (stagingFile.exists()) stagingFile.length() else 0L
    val extraNeeded = (totalBytes - existingLen).coerceAtLeast(0L)
    if (extraNeeded > 0L) {
        verifySufficientStorage(stagingFile.parentFile, extraNeeded + 4L * 1024L * 1024L)
    }

    val baseThreadCount = if (UserPreferencesManager.bandwidthPriorityMode.value) {
        max(threadCount, min(24, threadCount * 2))
    } else {
        threadCount
    }
    val smartThreadCount = min(
        baseThreadCount.coerceIn(1, 32),
        (totalBytes / (384L * 1024L)).coerceIn(1L, 32L).toInt()
    )

    var segments = dao?.getSegmentsForTask(segmentTaskId, trackType).orEmpty()
    val segmentsValid = segments.isNotEmpty() &&
        segments.sumOf { (it.endByte - it.startByte + 1L) } == totalBytes

    if (!segmentsValid) {
        val chunkSize = totalBytes / smartThreadCount
        segments = (0 until smartThreadCount).map { index ->
            val startByte = index * chunkSize
            val endByte = if (index == smartThreadCount - 1) {
                totalBytes - 1L
            } else {
                startByte + chunkSize - 1L
            }
            DownloadSegmentEntity(
                taskId = segmentTaskId,
                segmentIndex = index,
                startByte = startByte,
                endByte = endByte,
                downloadedBytes = 0L,
                isCompleted = false,
                trackType = trackType
            )
        }
        runCatching { dao?.replaceSegmentsForTask(segmentTaskId, segments, trackType) }
    }

    val stealLock = Any()
    val workerPoolSize = smartThreadCount.coerceIn(1, 32)
    val segmentStates = segments.map { seg ->
        val cap = (seg.endByte - seg.startByte + 1L).coerceAtLeast(1L)
        val dl = seg.downloadedBytes.coerceIn(0L, cap)
        MutableSegmentState(
            segmentIndex = seg.segmentIndex,
            startByte = seg.startByte,
            endByte = seg.endByte,
            initialDownloaded = dl,
            initialCompleted = seg.isCompleted || dl >= cap,
            initialWorkerSlot = seg.segmentIndex % workerPoolSize
        )
    }.toMutableList()

    fun publishLiveSegmentTrackingLocked() {
        val mapped = segmentStates.map { state ->
            LiveSegmentTrack(
                segmentIndex = state.segmentIndex,
                workerSlot = state.workerSlot,
                startByte = state.startByte,
                endByte = state.endByte,
                counter = state.downloaded
            )
        }
        if (trackType == "AUDIO") {
            activeAudioSegmentTracks[task.id] = mapped
            return
        }
        if (!publishSegmentsToUi && trackType != "VIDEO") return
        if (publishSegmentsToUi) {
            activeSegmentTracks[task.id] = mapped
        }
    }

    synchronized(stealLock) {
        publishLiveSegmentTrackingLocked()
    }
    if (publishSegmentsToUi) {
        flushSegmentSnapshotsToState(task.id)
    }

    val initialTotalDownloaded = segmentStates.sumOf { state ->
        state.downloaded.get().coerceIn(0L, state.capacityBytes())
    }
    byteCounter.set(initialTotalDownloaded)

    val minStealRemainingBytes = (totalBytes / (workerPoolSize.toLong() * 2L))
        .coerceIn(1024L * 1024L, 4L * 1024L * 1024L)
    val minVictimKeepBytes = max(768L * 1024L, minStealRemainingBytes / 2L)
    val maxDynamicSegments = (workerPoolSize * 2).coerceAtMost(64)
    val playheadKey = "${task.id}:$trackType"

    val mib = 1024L * 1024L
    val streamWindowBytes = (totalBytes / 64L).coerceIn(32L * mib, 128L * mib)
    val streamGapToleranceBytes = mib
    val streamYieldMarginBytes = 256L * 1024L
    val maxStreamingSplits = (workerPoolSize * 6).coerceIn(32, 128)
    var streamingSplits = 0

    fun freshPlayhead(): Long? {
        val hint = activeStreamPlayheads[playheadKey] ?: return null
        if (System.currentTimeMillis() - hint.updatedAtMs > STREAM_PLAYHEAD_TTL_MS) return null
        return hint.byteOffset.takeIf { it in 0L until totalBytes }
    }

    fun nextSegmentIndexLocked(): Int = (segmentStates.maxOfOrNull { it.segmentIndex } ?: -1) + 1

    fun contiguousBytesAheadLocked(playhead: Long): Long {
        var pos = playhead
        while (pos < totalBytes) {
            val seg = segmentStates.firstOrNull { pos in it.startByte..it.endByte } ?: break
            val doneEnd = if (seg.isCompleted) seg.endByte else seg.resumeOffset() - 1L
            if (doneEnd < pos) break
            pos = doneEnd + 1L
        }
        return pos - playhead
    }

    fun streamWindowNeedsHelpLocked(playhead: Long): Boolean {
        val wanted = min(streamWindowBytes, totalBytes - playhead)
        return contiguousBytesAheadLocked(playhead) < wanted
    }

    fun claimForStreamWindowLocked(
        playhead: Long,
        workerSlot: Int
    ): Pair<MutableSegmentState, Pair<DownloadSegmentEntity, DownloadSegmentEntity>?>? {
        val windowEnd = playhead + streamWindowBytes
        val allowSplit = streamingSplits < maxStreamingSplits && streamWindowNeedsHelpLocked(playhead)
        val helpersWanted = if (allowSplit) (workerPoolSize / 2).coerceAtLeast(1) else 1
        val chunkBytes = (streamWindowBytes / helpersWanted).coerceIn(4L * mib, 16L * mib)

        var bestSeg: MutableSegmentState? = null
        var bestCut = -1L
        var bestScore = Long.MAX_VALUE
        for (seg in segmentStates) {
            if (seg.isCompleted || seg.endByte < playhead) continue
            val offset = seg.resumeOffset()
            if (offset > seg.endByte || offset >= windowEnd) continue
            if (offset >= playhead - streamGapToleranceBytes) {
                if (!seg.claimed) {
                    val score = max(offset, playhead)
                    if (score < bestScore) { bestSeg = seg; bestCut = -1L; bestScore = score }
                } else if (allowSplit) {
                    val cut = max(offset, playhead) + chunkBytes
                    if (cut < windowEnd && seg.endByte - cut + 1L >= chunkBytes && cut < bestScore) {
                        bestSeg = seg; bestCut = cut; bestScore = cut
                    }
                }
            } else if (allowSplit && playhead in seg.startByte..seg.endByte &&
                seg.endByte - playhead + 1L >= minVictimKeepBytes && playhead < bestScore
            ) {
                bestSeg = seg; bestCut = playhead; bestScore = playhead
            }
        }

        val picked = bestSeg ?: return null
        if (bestCut < 0L) {
            picked.claimed = true
            picked.workerSlot = workerSlot
            picked.claimedAtMs = System.currentTimeMillis()
            return picked to null
        }
        val oldEnd = picked.endByte
        picked.endByte = bestCut - 1L
        val fresh = MutableSegmentState(
            segmentIndex = nextSegmentIndexLocked(),
            startByte = bestCut,
            endByte = oldEnd,
            initialDownloaded = 0L,
            initialCompleted = false,
            initialWorkerSlot = workerSlot
        ).apply { claimed = true }
        segmentStates.add(fresh)
        streamingSplits++
        return fresh to (picked.toEntity(segmentTaskId, trackType) to fresh.toEntity(segmentTaskId, trackType))
    }

    suspend fun claimOrStealNextSegment(workerSlot: Int): MutableSegmentState? {
        var persistPair: Pair<DownloadSegmentEntity, DownloadSegmentEntity>? = null
        val claimed: MutableSegmentState? = synchronized(stealLock) {
            val activePlayhead = freshPlayhead()

            if (activePlayhead != null) {
                val windowClaim = claimForStreamWindowLocked(activePlayhead, workerSlot)
                if (windowClaim != null) {
                    persistPair = windowClaim.second
                    publishLiveSegmentTrackingLocked()
                    return@synchronized windowClaim.first
                }
                val playheadAhead = segmentStates
                    .filter { !it.claimed && !it.isCompleted && it.endByte >= activePlayhead }
                    .minByOrNull { it.startByte }
                if (playheadAhead != null) {
                    playheadAhead.claimed = true
                    playheadAhead.workerSlot = workerSlot
                    playheadAhead.claimedAtMs = System.currentTimeMillis()
                    publishLiveSegmentTrackingLocked()
                    return@synchronized playheadAhead
                }
            }

            val preferredUnclaimed = segmentStates.firstOrNull {
                !it.claimed && !it.isCompleted && it.workerSlot == workerSlot
            }
            val unclaimed = preferredUnclaimed ?: segmentStates.firstOrNull { !it.claimed && !it.isCompleted }
            if (unclaimed != null) {
                unclaimed.claimed = true
                unclaimed.workerSlot = workerSlot
                unclaimed.claimedAtMs = System.currentTimeMillis()
                publishLiveSegmentTrackingLocked()
                return@synchronized unclaimed
            }

            if (segmentStates.size >= maxDynamicSegments + streamingSplits) {
                return@synchronized null
            }

            var bestVictim: MutableSegmentState? = null
            var bestRemaining = 0L
            for (candidate in segmentStates) {
                if (candidate.isCompleted) continue
                val currentOffset = candidate.startByte + candidate.downloaded.get()
                val remaining = candidate.endByte - currentOffset + 1L
                if (remaining >= minStealRemainingBytes && remaining > bestRemaining) {
                    bestRemaining = remaining
                    bestVictim = candidate
                }
            }

            val victim = bestVictim ?: return@synchronized null
            val victimOffset = victim.startByte + victim.downloaded.get()
            val oldEnd = victim.endByte
            val remaining = oldEnd - victimOffset + 1L
            if (remaining < minStealRemainingBytes) return@synchronized null

            val keepBytes = max(minVictimKeepBytes, remaining / 2L)
            val newVictimEnd = victimOffset + keepBytes - 1L
            if (newVictimEnd >= oldEnd) return@synchronized null

            victim.endByte = newVictimEnd
            val nextIndex = (segmentStates.maxOfOrNull { it.segmentIndex } ?: -1) + 1
            val stolen = MutableSegmentState(
                segmentIndex = nextIndex,
                startByte = newVictimEnd + 1L,
                endByte = oldEnd,
                initialDownloaded = 0L,
                initialCompleted = false,
                initialWorkerSlot = workerSlot
            ).apply {
                this.claimed = true
            }
            segmentStates.add(stolen)
            publishLiveSegmentTrackingLocked()
            persistPair = victim.toEntity(segmentTaskId, trackType) to stolen.toEntity(segmentTaskId, trackType)
            stolen
        }

        persistPair?.let { (updatedVictim, newStolen) ->
            withContext(NonCancellable) {
                runCatching { dao?.upsertSegments(listOf(updatedVictim, newStolen)) }
            }
        }
        return claimed
    }

    val activeWorkers = AtomicInteger(workerPoolSize)
    val workerJobs = (0 until workerPoolSize).map { slotIndex ->
        launch(Dispatchers.IO) {
            adjustLiveSegmentConnections(task.id, +1)
            try {
                while (isActive) {
                    val segmentState = claimOrStealNextSegment(slotIndex) ?: break
                    downloadSegmentWithRetry(
                        task = task,
                        segmentTaskId = segmentTaskId,
                        trackType = trackType,
                        state = segmentState,
                        stagingFile = stagingFile,
                        byteCounter = byteCounter
                    )
                }
            } finally {
                adjustLiveSegmentConnections(task.id, -1)
                val remainingWorkers = activeWorkers.decrementAndGet().coerceAtLeast(0)
                if (publishSegmentsToUi) {
                    updateDownloadingOverlay(task.id) { it.copy(activeThreads = remainingWorkers) }
                }
            }
        }
    }

    val rebalancerJob = if (trackType == "MAIN" || trackType == "VIDEO") launch(Dispatchers.Default) {
        var lastYieldAtMs = 0L
        while (isActive && activeWorkers.get() > 0) {
            delay(400L)
            val toPersist = ArrayList<DownloadSegmentEntity>(4)
            synchronized(stealLock) {
                val playhead = freshPlayhead() ?: return@synchronized
                val now = System.currentTimeMillis()
                if (now - lastYieldAtMs < 1_000L) return@synchronized
                if (!streamWindowNeedsHelpLocked(playhead)) return@synchronized

                val windowStart = playhead - streamGapToleranceBytes
                val windowEnd = playhead + streamWindowBytes
                val wanted = min(streamWindowBytes, totalBytes - playhead)
                val ahead = contiguousBytesAheadLocked(playhead)
                val target = if (ahead < wanted / 4L) {
                    (workerPoolSize * 3 + 3) / 4
                } else {
                    (workerPoolSize + 1) / 2
                }.coerceIn(1, workerPoolSize)
                val feeding = segmentStates.count {
                    it.claimed && !it.isCompleted && it.resumeOffset() in windowStart until windowEnd
                }
                var need = min(target - feeding, maxStreamingSplits - streamingSplits)
                if (need <= 0) return@synchronized

                val donors = segmentStates
                    .filter {
                        it.claimed && !it.isCompleted &&
                            now - it.claimedAtMs >= 3_000L &&
                            it.resumeOffset() !in windowStart until windowEnd &&
                            it.endByte - (it.resumeOffset() + streamYieldMarginBytes) + 1L >= mib
                    }
                    .sortedByDescending { seg ->
                        val o = seg.resumeOffset()
                        if (o < windowStart) windowStart - o else o - windowEnd
                    }
                for (donor in donors) {
                    if (need <= 0) break
                    val cut = donor.resumeOffset() + streamYieldMarginBytes
                    val oldEnd = donor.endByte
                    if (oldEnd - cut + 1L < mib) continue
                    donor.endByte = cut - 1L
                    val remainder = MutableSegmentState(
                        segmentIndex = nextSegmentIndexLocked(),
                        startByte = cut,
                        endByte = oldEnd,
                        initialDownloaded = 0L,
                        initialCompleted = false,
                        initialWorkerSlot = donor.workerSlot
                    )
                    segmentStates.add(remainder)
                    streamingSplits++
                    need--
                    toPersist += donor.toEntity(segmentTaskId, trackType)
                    toPersist += remainder.toEntity(segmentTaskId, trackType)
                }
                if (toPersist.isNotEmpty()) {
                    lastYieldAtMs = now
                    publishLiveSegmentTrackingLocked()
                }
            }
            if (toPersist.isNotEmpty()) {
                withContext(NonCancellable) {
                    runCatching { dao?.upsertSegments(toPersist) }
                }
            }
        }
    } else null

    if (rebalancerJob != null) streamSteerableTasks.add(task.id)
    try {
        workerJobs.forEach { it.join() }
    } finally {
        if (rebalancerJob != null) streamSteerableTasks.remove(task.id)
        rebalancerJob?.cancel()
    }

    if (isActive) {
        val problem: String? = synchronized(stealLock) {
            var expectedStart = 0L
            var issue: String? = null
            for (seg in segmentStates.sortedBy { it.startByte }) {
                if (seg.startByte != expectedStart) {
                    issue = "gap/overlap at byte $expectedStart"
                    break
                }
                if (!seg.isCompleted && seg.downloaded.get() < seg.capacityBytes()) {
                    issue = "part ${seg.segmentIndex} incomplete (${seg.downloaded.get()}/${seg.capacityBytes()})"
                    break
                }
                expectedStart = seg.endByte + 1L
            }
            issue ?: if (expectedStart != totalBytes) "parts cover $expectedStart of $totalBytes bytes" else null
        }
        if (problem != null) {
            throw IllegalStateException("Download ended early: $problem")
        }
    }
}

/** Tries before giving up on parts while nothing arrived: one of several servers behind an address may be different. */
private const val MAX_IGNORED_RANGE_TRIES = 3

private suspend fun DownloadManagerCore.downloadSegmentWithRetry(
    task: DownloadTask,
    segmentTaskId: String,
    trackType: String = "MAIN",
    state: MutableSegmentState,
    stagingFile: File,
    byteCounter: AtomicLong
) = withContext(Dispatchers.IO) {
    val maxAttempts = 8
    val maxSlowReconnects = 8
    var attempt = 1
    var slowReconnects = 0
    var progressMark = state.downloaded.get()
    fun refundBudgetIfProgressed() {
        val now = state.downloaded.get()
        if (now - progressMark >= RETRY_BUDGET_REFUND_BYTES) {
            attempt = 1
            progressMark = now
        }
    }

    while (true) {
        try {
            downloadSegmentOnce(
                task = task,
                segmentTaskId = segmentTaskId,
                trackType = trackType,
                state = state,
                stagingFile = stagingFile,
                byteCounter = byteCounter,
                allowSlowSocketBreak = slowReconnects < maxSlowReconnects
            )
            return@withContext
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (expired: ExpiredDownloadUrlException) {
            throw expired
        } catch (perm: PermanentHttpException) {
            throw perm
        } catch (changed: RemoteFileChangedException) {
            throw changed
        } catch (dataLimitPaused: DataLimitPausedException) {
            throw dataLimitPaused
        } catch (slow: SlowSegmentSocketException) {
            if (!isActive || slowReconnects >= maxSlowReconnects) {
                slowReconnects = maxSlowReconnects
            } else {
                slowReconnects++
                delay(250L)
            }
        } catch (rateLimited: RetryableHttpException) {
            refundBudgetIfProgressed()
            if (attempt >= maxAttempts || !isActive) {
                throw rateLimited
            }
            delay(rateLimited.retryAfterMs)
            attempt++
        } catch (e: Exception) {
            if (NetworkMonitor.isLocalStorageError(e)) throw e
            refundBudgetIfProgressed()
            if (attempt >= maxAttempts || !isActive) {
                throw e
            }
            if (e is RangesIgnoredException && attempt >= MAX_IGNORED_RANGE_TRIES && byteCounter.get() == 0L) throw e
            val isTransient = NetworkMonitor.isTransientNetworkError(e)
            if (!isTransient) {
                delay(NetworkMonitor.computeBackoffWithJitterMs(attempt, baseMs = 800L, maxMs = 8_000L))
            } else {
                val offline = !NetworkMonitor.currentSnapshot(appContext).isConnected
                if (offline) {
                    transientStageMessages[task.id] = "Waiting for connection…"
                    updateInMemoryTask(task.id) { current ->
                        if (current.status == DownloadStatus.DOWNLOADING) {
                            current.copy(errorMessage = "Waiting for connection…")
                        } else current
                    }
                    val restored = NetworkMonitor.awaitConnectivity(45_000L)
                    if (!restored && !isActive) throw e
                    if (restored) {
                        transientStageMessages.remove(task.id)
                        updateInMemoryTask(task.id) { current ->
                            if (current.status == DownloadStatus.DOWNLOADING && current.errorMessage == "Waiting for connection…") {
                                current.copy(errorMessage = null)
                            } else current
                        }
                    }
                } else if (attempt >= 3) {
                    transientStageMessages[task.id] = "Reconnecting…"
                    updateInMemoryTask(task.id) { current ->
                        if (current.status == DownloadStatus.DOWNLOADING) {
                            current.copy(errorMessage = "Reconnecting…")
                        } else current
                    }
                }
                delay(NetworkMonitor.computeBackoffWithJitterMs(attempt, baseMs = 900L, maxMs = 16_000L))
            }
            attempt++
        }
    }
}

private suspend fun DownloadManagerCore.downloadSegmentOnce(
    task: DownloadTask,
    segmentTaskId: String,
    trackType: String = "MAIN",
    state: MutableSegmentState,
    stagingFile: File,
    byteCounter: AtomicLong,
    allowSlowSocketBreak: Boolean
) = withContext(Dispatchers.IO) {
    var segmentDownloaded = state.downloaded.get().coerceIn(0L, state.capacityBytes())
    state.downloaded.set(segmentDownloaded)

    if (state.isCompleted || state.startByte + segmentDownloaded > state.endByte) {
        state.isCompleted = true
        return@withContext
    }

    var currentOffset = state.startByte + segmentDownloaded
    if (currentOffset > state.endByte) {
        state.isCompleted = true
        return@withContext
    }

    val extraHeaders = decodeCustomHeadersMap(task.customHeadersJson)
    val maxSliceBytes = if (isThrottledMediaCdnHost(task.url)) 8L * 1024L * 1024L else Long.MAX_VALUE
    val dao = downloadDao
    var bytesSinceLastDbSync = 0L
    var lastDbSyncMs = System.currentTimeMillis()
    val isPriorityMode = UserPreferencesManager.bandwidthPriorityMode.value
    val buffer = ByteArray(if (isPriorityMode) 512 * 1024 else 256 * 1024)

    try {
        RandomAccessFile(stagingFile, "rw").use { raf ->
            while (isActive && currentOffset <= state.endByte) {
                val targetEndNow = state.endByte
                if (currentOffset > targetEndNow) break

                val sliceEnd = if (maxSliceBytes == Long.MAX_VALUE) {
                    targetEndNow
                } else {
                    min(targetEndNow, currentOffset + maxSliceBytes - 1L)
                }

                var connection: HttpURLConnection? = null
                try {
                    connection = NetworkConnectionFactory.openFollowingRedirects(
                        rawUrl = task.url,
                        method = "GET",
                        rangeHeader = "bytes=$currentOffset-$sliceEnd",
                        cookies = task.cookies,
                        userAgent = task.userAgent,
                        refererUrl = task.refererUrl,
                        readTimeoutMs = 15_000,
                        extraHeaders = extraHeaders,
                        redirectCache = NetworkConnectionFactory.RedirectCache.USE,
                        taskId = task.id
                    )
                    NetworkConnectionFactory.registerTaskConnection(task.id, connection)
                    val responseCode = connection.responseCode
                    if (responseCode == HttpURLConnection.HTTP_UNAUTHORIZED ||
                        responseCode == HttpURLConnection.HTTP_FORBIDDEN ||
                        responseCode == HttpURLConnection.HTTP_GONE
                    ) {
                        throw ExpiredDownloadUrlException(
                            httpCode = responseCode,
                            message = LoginNeeded.siteOf(connection)?.let(LoginNeeded::messageFor) ?: "HTTP $responseCode: Link expired"
                        )
                    }
                    if (responseCode in listOf(400, 404, 410, 416, 451)) {
                        throw PermanentHttpException(
                            httpCode = responseCode,
                            message = "Server returned HTTP $responseCode"
                        )
                    }
                    if (responseCode == 429 || responseCode == HttpURLConnection.HTTP_UNAVAILABLE) {
                        throw RetryableHttpException(
                            httpCode = responseCode,
                            retryAfterMs = NetworkConnectionFactory.parseRetryAfterMs(connection, 2_500L),
                            message = "HTTP $responseCode on segment ${state.segmentIndex}"
                        )
                    }
                    if (responseCode !in 200..299) {
                        throw IllegalStateException("HTTP $responseCode on segment ${state.segmentIndex}")
                    }
                    if (responseCode != HttpURLConnection.HTTP_PARTIAL) {
                        throw RangesIgnoredException("Server ignored Range header (HTTP $responseCode) on segment ${state.segmentIndex}")
                    }
                    val crHeader = connection.getHeaderField("Content-Range")?.trim()
                    if (!crHeader.isNullOrBlank()) {
                        val crStart = crHeader.removePrefix("bytes ").substringBefore("-").trim().toLongOrNull()
                        if (crStart != null && crStart != currentOffset) {
                            throw IOException("Server Content-Range offset mismatch ($crStart != $currentOffset)")
                        }
                        checkRemoteTotalUnchanged(crHeader, task.totalBytes)
                    }

                    raf.seek(currentOffset)
                    connection.inputStream.use { input ->
                        var bytesRead: Int
                        var speedWindowStartMs = System.currentTimeMillis()
                        var speedWindowBytes = 0L

                        while (isActive) {
                            val liveEnd = state.endByte
                            val effectiveSliceEnd = min(sliceEnd, liveEnd)
                            if (currentOffset > effectiveSliceEnd) break

                            val globalCap = globalTokenBucket.getRateKbps()
                            val taskCap = taskTokenBuckets[task.id]?.getRateKbps() ?: 0
                            val effectiveCap = when {
                                globalCap > 0 && taskCap > 0 -> min(globalCap, taskCap)
                                globalCap > 0 -> globalCap
                                else -> taskCap
                            }
                            val activeThreadsForTask = max(1, runtimeOverlays[task.id]?.activeThreads ?: task.requestedThreads)
                            val chunkCap = if (effectiveCap > 0) {
                                ((effectiveCap.toLong() * 1024L) / (activeThreadsForTask.toLong() * 16L))
                                    .coerceIn(2048L, buffer.size.toLong())
                            } else {
                                buffer.size.toLong()
                            }
                            val toRead = min(chunkCap, (effectiveSliceEnd - currentOffset + 1L)).toInt()
                            bytesRead = input.read(buffer, 0, toRead)
                            if (bytesRead == -1) break

                            val postReadEnd = state.endByte
                            val maxAllowed = (postReadEnd - currentOffset + 1L).coerceAtLeast(0L)
                            val writeLen = min(bytesRead.toLong(), maxAllowed).toInt()
                            if (writeLen <= 0) break

                            raf.write(buffer, 0, writeLen)
                            currentOffset += writeLen
                            segmentDownloaded += writeLen
                            bytesSinceLastDbSync += writeLen
                            speedWindowBytes += writeLen
                            state.downloaded.set(segmentDownloaded)
                            byteCounter.addAndGet(writeLen.toLong())
                            offlineRetryCountsByTaskId.remove(task.id)
                            transientStageMessages.remove(task.id)
                            trackTransferredBytes(task.id, writeLen.toLong())

                            TokenBucketLimiter.consumePair(
                                bytes = writeLen,
                                primary = globalTokenBucket,
                                secondary = taskTokenBuckets[task.id]
                            )

                            val nowSyncMs = System.currentTimeMillis()
                            if (bytesSinceLastDbSync >= DB_SEGMENT_SYNC_MIN_BYTES ||
                                (bytesSinceLastDbSync >= 512 * 1024L && (nowSyncMs - lastDbSyncMs) >= DB_SEGMENT_SYNC_INTERVAL_MS)
                            ) {
                                bytesSinceLastDbSync = 0L
                                lastDbSyncMs = nowSyncMs
                                runCatching { dao?.upsertSegment(state.toEntity(segmentTaskId, trackType)) }
                            }

                            if (writeLen < bytesRead || currentOffset > state.endByte) {
                                break
                            }

                            val shareKbpsNow = fairShareKbps[task.id] ?: 0
                            val pacedByLimit = globalCap > 0 || (userTaskLimitKbps[task.id] ?: 0) > 0 ||
                                (shareKbpsNow > 0 && (runtimeOverlays[task.id]?.speedBytesPerSec ?: 0L) >=
                                    shareKbpsNow.toLong() * 1024L * 7L / 10L)
                            if (allowSlowSocketBreak && !pacedByLimit) {
                                val elapsedMs = nowSyncMs - speedWindowStartMs
                                if (elapsedMs >= 2_500L) {
                                    val windowBps = (speedWindowBytes * 1000L) / max(1L, elapsedMs)
                                    val remainingAfter = state.endByte - currentOffset + 1L
                                    val overallBps = runtimeOverlays[task.id]?.speedBytesPerSec ?: 0L
                                    val slowSocket = SegmentSpeedPolicy.shouldReconnect(
                                        windowBps = windowBps,
                                        overallBps = overallBps,
                                        activeThreads = liveSegmentConnections[task.id] ?: activeThreadsForTask
                                    )
                                    if (remainingAfter > 128L * 1024L && slowSocket) {
                                        throw SlowSegmentSocketException(
                                            "Segment ${state.segmentIndex} throttled (${windowBps / 1024} KB/s)"
                                        )
                                    }
                                    speedWindowStartMs = nowSyncMs
                                    speedWindowBytes = 0L
                                }
                            }
                        }
                    }

                    val expectedSliceEnd = min(sliceEnd, state.endByte)
                    if (currentOffset <= expectedSliceEnd && isActive) {
                        throw IllegalStateException("Segment ${state.segmentIndex} slice ended early ($segmentDownloaded/${state.capacityBytes()})")
                    }
                } finally {
                    NetworkConnectionFactory.unregisterTaskConnection(task.id, connection)
                    connection?.disconnect()
                }
            }
        }
    } finally {
        val finalCap = state.capacityBytes()
        val clamped = segmentDownloaded.coerceIn(0L, finalCap)
        state.downloaded.set(clamped)
        if (clamped >= finalCap) {
            state.isCompleted = true
        }
        withContext(NonCancellable) {
            runCatching { dao?.upsertSegment(state.toEntity(segmentTaskId, trackType)) }
        }
    }

    val completed = state.downloaded.get() >= state.capacityBytes()
    if (completed) {
        state.isCompleted = true
    } else if (isActive) {
        throw IllegalStateException("Segment ${state.segmentIndex} ended early (${state.downloaded.get()}/${state.capacityBytes()})")
    }
}
