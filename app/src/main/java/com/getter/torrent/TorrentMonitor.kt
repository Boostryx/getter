package com.getter.torrent

import android.util.Log
import com.getter.core.BandwidthCoordinator
import com.getter.core.FairShareAllocator
import com.getter.core.NetworkMonitor
import com.getter.core.SupportRequest
import com.getter.core.TransferPriority
import com.getter.core.UserPreferencesManager
import com.getter.data.TorrentTaskEntity
import com.getter.service.DownloadForegroundService
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.StorageMode
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentStatus

internal fun TorrentEngineManager.startMonitorLoopIfNeeded() {
    if (monitorJob?.isActive == true) return
    monitorJob = scope.launch {
        var consecutiveFailures = 0
        while (isActive) {
            val nextDelayMs = try {
                val d = runMonitorTick()
                consecutiveFailures = 0
                d
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                consecutiveFailures++
                android.util.Log.e("GetterTorrent", "Monitor tick failed (#$consecutiveFailures)", t)
                (2_000L * consecutiveFailures.coerceAtMost(5)).coerceAtLeast(2_000L)
            }
            delay(nextDelayMs)
        }
    }
}

private suspend fun TorrentEngineManager.runMonitorTick(): Long {
    val batterySaver = UserPreferencesManager.batterySaverEnabled.value
    val sm = sessionManager
    val entities = latestDbEntities

    if (sm != null && sm.isRunning) {
        val nodes = runCatching { sm.dhtNodes() }.getOrDefault(0L)
        _dhtNodeCount.value = nodes
        val now = System.currentTimeMillis()
        if (nodes > 0L && now - lastDhtSaveMs >= 60_000L) {
            saveDhtSessionState()
        }
    }

    if (sm != null && sm.isRunning) {
        val applied = appliedTransferTuning
        val desired = currentTransferTuning()
        if (applied != null && applied != desired) {
            if (applied.copy(downloadLimitKbps = desired.downloadLimitKbps) == desired) {
                if (BandwidthCoordinator.shouldApplyLimit(applied.downloadLimitKbps, desired.downloadLimitKbps)) {
                    val limitBytes = if (desired.downloadLimitKbps > 0) desired.downloadLimitKbps * 1024 else 0
                    runCatching { sm.applySettings(SettingsPack().downloadRateLimit(limitBytes)) }
                        .onSuccess { appliedTransferTuning = desired }
                }
            } else {
                runCatching { sm.applySettings(buildSettingsPack(isInitialStart = false)) }
            }
        }
    }

    if (sm == null || !sm.isRunning || entities.isEmpty()) {
        BandwidthCoordinator.reportTorrent(0, 0L, 0L)
        return if (batterySaver) 3_000L else 1_500L
    }

    // Torrents waiting for a session slot are stored as PAUSED + QUEUED_NOTICE. libtorrent
    // starts them on its own when a slot frees up, so keep polling to notice that.
    val hasActive = entities.any { TorrentStatusState.fromName(it.status).isActiveTransfer } ||
        liveRuntimeMap.values.any { it.statusOverride?.isActiveTransfer == true } ||
        entities.any { it.errorMessage == QUEUED_NOTICE } ||
        liveRuntimeMap.values.any { it.errorMessageOverride == QUEUED_NOTICE }

    if (!hasActive) {
        BandwidthCoordinator.reportTorrent(0, 0L, 0L)
        return if (batterySaver) 3_500L else 2_000L
    }

    pollActiveTorrents(sm, entities)
    return if (batterySaver) 2_000L else 1_000L
}

private suspend fun TorrentEngineManager.pollActiveTorrents(sm: SessionManager, entities: List<TorrentTaskEntity>) {
    val snap = NetworkMonitor.currentSnapshot(appContext)
    val isCellularMetered = snap.isConnected && snap.isCellular && !UserPreferencesManager.isInFreeNightDataWindow()
    val nowMs = System.currentTimeMillis()
    var anyStateChanged = false

    val queryFlags = TorrentHandle.QUERY_PIECES
        .or_(TorrentHandle.QUERY_ACCURATE_DOWNLOAD_COUNTERS)
        .or_(TorrentHandle.QUERY_NAME)

    val fairInputs = ArrayList<FairShareAllocator.Input>()
    val fairHandles = HashMap<String, TorrentHandle>()

    for (entity in entities) {
        try {
        val hash = entity.infoHash
        if (deletedHashes.contains(hash) || pendingMetadataFetchHashes.contains(hash)) continue
        val handle = findHandle(sm, hash) ?: continue
        if (!handle.isValid) continue

        val status = runCatching { handle.status(queryFlags) }.getOrNull() ?: continue
        if (deletedHashes.contains(hash)) continue
        val currentFlags = status.flags()
        val isPausedFlag = currentFlags.and_(TorrentFlags.PAUSED).non_zero()

        if (!isPausedFlag && (
                currentFlags.and_(TorrentFlags.UPLOAD_MODE).non_zero() ||
                    currentFlags.and_(TorrentFlags.STOP_WHEN_READY).non_zero()
                )
        ) {
            runCatching {
                handle.unsetFlags(TorrentFlags.UPLOAD_MODE.or_(TorrentFlags.STOP_WHEN_READY))
                handle.setFlags(TorrentFlags.AUTO_MANAGED)
                handle.resume()
            }
        }

        val ti = TorrentInfoCopies.of(hash)
        val hasMeta = status.hasMetadata() || (ti != null && ti.isValid)

        val selectedSetForPoll = if (hasMeta) parseSelectedCsv(entity.selectedFileIndicesCsv) else null
        val priorityMapForPoll = if (hasMeta) parseFilePrioritiesCsv(entity.filePrioritiesCsv) else emptyMap()
        val seqOn = isSequentialOn(entity)
        val numPiecesForPoll = if (hasMeta && ti != null && ti.isValid) ti.numPieces() else 0
        val haveSnapshot = if (numPiecesForPoll > 0) snapshotHavePieces(status, numPiecesForPoll) else null

        val isFinishedOrSeeding = status.state() == TorrentStatus.State.SEEDING ||
            status.isSeeding ||
            status.state() == TorrentStatus.State.FINISHED ||
            status.isFinished
        val prevState = TorrentStatusState.fromName(entity.status)

        val selectedHasRemaining = haveSnapshot != null && ti != null &&
            (isFinishedOrSeeding || seqOn || (isPausedFlag && prevState == TorrentStatusState.COMPLETED)) &&
            hasIncompleteSelectedPieces(haveSnapshot, ti, selectedSetForPoll, priorityMapForPoll)

        val mappedState = when {
            status.errorCode().value != 0 -> TorrentStatusState.ERROR
            isPausedFlag -> {
                val prev = prevState
                if (prev == TorrentStatusState.COMPLETED && !selectedHasRemaining) {
                    TorrentStatusState.COMPLETED
                } else {
                    TorrentStatusState.PAUSED
                }
            }
            status.state() == TorrentStatus.State.DOWNLOADING_METADATA && !hasMeta -> TorrentStatusState.FETCHING_METADATA
            status.state() == TorrentStatus.State.CHECKING_FILES ||
                status.state() == TorrentStatus.State.CHECKING_RESUME_DATA -> TorrentStatusState.CHECKING
            isFinishedOrSeeding && !selectedHasRemaining -> TorrentStatusState.SEEDING
            isFinishedOrSeeding && selectedHasRemaining -> TorrentStatusState.DOWNLOADING
            status.state() == TorrentStatus.State.DOWNLOADING || hasMeta -> TorrentStatusState.DOWNLOADING
            else -> TorrentStatusState.PAUSED
        }

        if (isFinishedOrSeeding && selectedHasRemaining && !isPausedFlag) {
            if (seqOn) {
                reinforceSequentialHeaderAndTail(
                    hash, handle, ti, selectedSetForPoll, priorityMapForPoll, have = haveSnapshot
                )
            } else if (nowMs - (lastPriorityRepairMsByHash[hash] ?: 0L) >= 10_000L) {
                lastPriorityRepairMsByHash[hash] = nowMs
                lastAppliedPrioritiesByHash.remove(hash)
                applyFilePrioritiesToHandle(handle, ti, selectedSetForPoll, priorityMapForPoll)
                Log.w(TAG, "Torrent [$hash] reported finished with selected pieces missing: piece priorities restored")
            }
            runCatching {
                handle.unsetFlags(TorrentFlags.UPLOAD_MODE.or_(TorrentFlags.STOP_WHEN_READY).or_(TorrentFlags.PAUSED))
                handle.setFlags(TorrentFlags.AUTO_MANAGED)
                handle.resume()
            }
        }

        val dlRate = if (isPausedFlag) 0L else status.downloadPayloadRate().toLong().coerceAtLeast(0L)
        // Rate limits count everything on the wire, so bandwidth control compares against that.
        val dlWireRate = if (isPausedFlag) 0L else status.downloadRate().toLong().coerceAtLeast(dlRate)
        val ulRate = if (isPausedFlag) 0L else status.uploadPayloadRate().toLong().coerceAtLeast(0L)
        val wantedDone = status.totalWantedDone().coerceAtLeast(0L)
        val allTimeUp = status.allTimeUpload().coerceAtLeast(status.totalPayloadUpload()).coerceAtLeast(entity.uploadedBytes)
        val allTimeDown = status.allTimeDownload().coerceAtLeast(wantedDone).coerceAtLeast(entity.downloadedBytes)

        if (deletedHashes.contains(hash)) continue
        val totalTransfer = allTimeDown + allTimeUp
        val prevSample = lastCellularSampledBytes.put(hash, totalTransfer)
        if (isCellularMetered && prevSample != null && totalTransfer > prevSample) {
            val delta = totalTransfer - prevSample
            UserPreferencesManager.recordCellularBytesTransferred(delta)
            cellularBytesByHash.merge(hash, delta) { a, b -> a + b }
        }

        val existingRuntime = liveRuntimeMap[hash]
        val canReusePausedSnapshot = isPausedFlag &&
            existingRuntime != null &&
            existingRuntime.statusOverride == mappedState &&
            existingRuntime.downloadedBytes == wantedDone &&
            existingRuntime.files.isNotEmpty()

        val totalPieces = ti?.numPieces() ?: entity.pieceCount
        val pieceLen = ti?.pieceLength() ?: entity.pieceLength
        val pieceMap = if (canReusePausedSnapshot) {
            existingRuntime?.pieceMap
        } else if (totalPieces > 0) {
            buildPieceMap(status, totalPieces, pieceLen, seqOn, haveSnapshot)
        } else null

        val fileListKey = "${entity.selectedFileIndicesCsv}|${entity.filePrioritiesCsv}"
        val fileListRefreshMs = if (UserPreferencesManager.batterySaverEnabled.value) 6_000L else 3_000L
        val canReuseRecentFileList = existingRuntime != null &&
            existingRuntime.files.isNotEmpty() &&
            lastFileListKeyByHash[hash] == fileListKey &&
            nowMs - (lastFileListBuildMsByHash[hash] ?: 0L) < fileListRefreshMs
        val liveFiles = if (canReusePausedSnapshot || canReuseRecentFileList) {
            existingRuntime?.files.orEmpty()
        } else if (hasMeta && ti != null) {
            val progressArr = runCatching { handle.fileProgress(TorrentHandle.PIECE_GRANULARITY) }.getOrNull()
            lastFileListKeyByHash[hash] = fileListKey
            lastFileListBuildMsByHash[hash] = nowMs
            buildFileItemsFromInfo(ti, entity.savePath, selectedSetForPoll, progressArr, priorityMapForPoll)
        } else {
            existingRuntime?.files.orEmpty()
        }

        val trueSelectedSize = if (liveFiles.isNotEmpty()) {
            liveFiles.filter { it.selected }.sumOf { it.sizeBytes }
        } else {
            entity.selectedSizeBytes
        }
        val wantedTotal = if (seqOn && trueSelectedSize > 0L) {
            trueSelectedSize
        } else {
            status.totalWanted().takeIf { it > 0L } ?: entity.selectedSizeBytes
        }

        val queuedBySession = mappedState == TorrentStatusState.PAUSED &&
            isPausedFlag &&
            currentFlags.and_(TorrentFlags.AUTO_MANAGED).non_zero()
        val errMsg = when {
            mappedState == TorrentStatusState.ERROR ->
                status.errorCode().message?.takeIf { it.isNotBlank() } ?: "Torrent error"
            queuedBySession -> QUEUED_NOTICE
            entity.errorMessage == QUEUED_NOTICE -> null
            else -> entity.errorMessage
        }

        if (deletedHashes.contains(hash) || latestDbEntities.none { it.infoHash == hash }) continue

        liveRuntimeMap.compute(hash) { _, prevRuntime ->
            LiveTorrentRuntime(
                downloadSpeedBps = dlRate,
                uploadSpeedBps = ulRate,
                connectedSeeds = status.numSeeds(),
                totalSeeds = maxOf(status.numSeeds(), status.listSeeds()),
                connectedPeers = status.numPeers(),
                totalPeers = maxOf(status.numPeers(), status.listPeers()),
                downloadedBytes = wantedDone,
                uploadedBytes = allTimeUp,
                selectedSizeBytes = wantedTotal,
                totalSizeBytes = ti?.totalSize() ?: entity.totalSizeBytes,
                pieceCount = totalPieces,
                pieceLength = pieceLen,
                statusOverride = mappedState,
                pieceMap = pieceMap,
                files = liveFiles,
                errorMessageOverride = errMsg,
                maxDownloadKbpsOverride = prevRuntime?.maxDownloadKbpsOverride,
                maxUploadKbpsOverride = prevRuntime?.maxUploadKbpsOverride,
                exportedToPublicOverride = prevRuntime?.exportedToPublicOverride,
                priorityOverride = prevRuntime?.priorityOverride
            )
        }
        anyStateChanged = true

        var finalStateToPersist = mappedState
        var stoppedSeeding = false
        if (mappedState != TorrentStatusState.SEEDING) {
            seedingSessionStartMs.remove(hash)
        }
        if (mappedState == TorrentStatusState.SEEDING) {
            stoppedSeeding = enforceSeedingRuleForHandle(
                handle = handle,
                hash = hash,
                entity = entity,
                downloadedBytesOverride = wantedDone,
                uploadedBytesOverride = allTimeUp,
                networkSnapOverride = snap
            )
            if (stoppedSeeding) {
                finalStateToPersist = TorrentStatusState.COMPLETED
            }
        } else if (mappedState == TorrentStatusState.DOWNLOADING || mappedState == TorrentStatusState.FETCHING_METADATA) {
            val dataBlock = evaluateTorrentPolicyBlock(
                hash,
                (status.totalWanted() - status.totalWantedDone()).coerceAtLeast(0L),
                snap
            )
            if (dataBlock != null) {
                pauseTorrent(hash, autoReason = dataBlock.first, notice = dataBlock.second)
                continue
            }
            if (mappedState == TorrentStatusState.DOWNLOADING) {
                // A torrent in allocate mode already holds the space for what's left, so the
                // free-space count would no longer include it; only sparse torrents need this check.
                val spaceReserved = runCatching { status.storageMode() == StorageMode.STORAGE_MODE_ALLOCATE }
                    .getOrDefault(false)
                if (!spaceReserved && nowMs - (lastStorageCheckMsByHash[hash] ?: 0L) >= 10_000L) {
                    lastStorageCheckMsByHash[hash] = nowMs
                    val remaining = (status.totalWanted() - status.totalWantedDone()).coerceAtLeast(0L)
                    val usable = runCatching { File(entity.savePath).usableSpace }.getOrDefault(0L)
                    if (remaining > 0L && usable > 0L && usable < remaining + STORAGE_RESERVE_BYTES) {
                        val needMb = (remaining + STORAGE_RESERVE_BYTES - usable) / (1024L * 1024L) + 1L
                        pauseTorrent(hash, notice = "Paused · Not enough storage (free up ~$needMb MB, then resume)")
                        continue
                    }
                }
                if (nowMs - (lastResumeSaveMsByHash[hash] ?: 0L) >= 60_000L) {
                    lastResumeSaveMsByHash[hash] = nowMs
                    val needsSave = runCatching { status.needSaveResumeData().non_zero() }.getOrDefault(true)
                    if (needsSave) runCatching { handle.saveResumeData() }
                }
            }
            if (mappedState == TorrentStatusState.DOWNLOADING &&
                seqOn &&
                ti != null && ti.isValid
            ) {
                reinforceSequentialHeaderAndTail(
                    hash = hash,
                    handle = handle,
                    ti = ti,
                    selectedIndices = selectedSetForPoll,
                    priorityMap = priorityMapForPoll,
                    have = haveSnapshot
                )
            }
        }

        if (deletedHashes.contains(hash)) continue

        if (finalStateToPersist == TorrentStatusState.DOWNLOADING && !isPausedFlag) {
            val priority = TransferPriority.fromCode(liveRuntimeMap[hash]?.priorityOverride ?: entity.priority)
            val streaming = activeStreamPieceByHash.containsKey(hash)
            fairInputs += FairShareAllocator.Input(
                id = hash,
                weight = priority.weight * (if (streaming) 2 else 1),
                measuredBps = dlWireRate,
                ownCapBps = userDownloadLimitKbps(hash).toLong() * 1024L
            )
            fairHandles[hash] = handle
        }

        if (prevState == TorrentStatusState.DOWNLOADING &&
            (finalStateToPersist == TorrentStatusState.SEEDING || finalStateToPersist == TorrentStatusState.COMPLETED) &&
            completionNotifiedHashes.add(hash)
        ) {
            notifyTorrentComplete(entity, liveFiles, wantedTotal)
        }

        val lastSave = lastDbPersistMs[hash] ?: 0L
        if (stoppedSeeding || (finalStateToPersist != TorrentStatusState.COMPLETED &&
                (nowMs - lastSave >= 4_000L || finalStateToPersist.name != entity.status))
        ) {
            lastDbPersistMs[hash] = nowMs
            torrentDao?.updateTorrentProgress(
                infoHash = hash,
                name = status.name()?.takeIf { it.isNotBlank() } ?: entity.name,
                totalSizeBytes = ti?.totalSize() ?: entity.totalSizeBytes,
                selectedSizeBytes = wantedTotal,
                downloadedBytes = wantedDone,
                uploadedBytes = allTimeUp,
                pieceCount = totalPieces,
                pieceLength = pieceLen,
                status = finalStateToPersist.name,
                errorMessage = if (stoppedSeeding) liveRuntimeMap[hash]?.errorMessageOverride else errMsg
            )
        }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            android.util.Log.w("GetterTorrent", "Poll failed for ${entity.infoHash}", t)
        }
    }

    runCatching { applyTorrentFairShares(sm, fairInputs, fairHandles) }
        .onFailure { Log.w(TAG, "Fair-share update failed", it) }
    reportTorrentDemand(fairInputs)

    if (anyStateChanged) {
        rebuildTorrentList()
    }
}

private fun TorrentEngineManager.buildPieceMap(
    status: TorrentStatus,
    totalPieces: Int,
    pieceLength: Int,
    isSequential: Boolean,
    have: BooleanArray? = null
): TorrentPieceMap {
    val bitfield = if (have == null) status.pieces() else null
    val bitCount = when {
        have != null -> minOf(have.size, totalPieces)
        bitfield != null && !bitfield.isEmpty -> minOf(bitfield.size(), totalPieces)
        else -> 0
    }
    val completedCount = status.numPieces().coerceIn(0, totalPieces)

    val bucketCount = minOf(totalPieces, PIECE_MAP_BUCKETS).coerceAtLeast(1)
    val buckets = ArrayList<Float>(bucketCount)
    var firstMissingBucket = -1

    if (bitCount > 0 && (have != null || bitfield != null)) {
        for (b in 0 until bucketCount) {
            val startIdx = (b.toLong() * bitCount / bucketCount).toInt()
            val endIdx = (((b + 1).toLong() * bitCount / bucketCount).toInt()).coerceAtLeast(startIdx + 1).coerceAtMost(bitCount)
            var haveInBucket = 0
            val span = (endIdx - startIdx).coerceAtLeast(1)
            for (p in startIdx until endIdx) {
                val done = if (have != null) have[p] else bitfield!!.getBit(p)
                if (done) haveInBucket++
            }
            val ratio = haveInBucket.toFloat() / span.toFloat()
            if (firstMissingBucket == -1 && ratio < 1f) {
                firstMissingBucket = b
            }
            buckets.add(ratio)
        }
    } else {
        val overallRatio = if (totalPieces > 0) completedCount.toFloat() / totalPieces.toFloat() else 0f
        val filledBuckets = (overallRatio * bucketCount).toInt()
        for (b in 0 until bucketCount) {
            buckets.add(if (b < filledBuckets) 1f else 0f)
        }
        if (filledBuckets < bucketCount) firstMissingBucket = filledBuckets
    }

    return TorrentPieceMap(
        totalPieces = totalPieces,
        completedPieces = completedCount,
        pieceLengthBytes = pieceLength,
        buckets = buckets,
        sequentialHeadBucket = if (isSequential) firstMissingBucket else -1
    )
}

private fun TorrentEngineManager.notifyTorrentComplete(entity: TorrentTaskEntity, files: List<TorrentFileItem>, sizeBytes: Long) {
    val ctx = appContext ?: return
    SupportRequest.countFinished(ctx)
    val single = files.filter { it.selected }.singleOrNull()
    val filePath = single?.fullPath?.takeIf { File(it).exists() }
    val mime = single?.name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)
        ?.let { android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
    DownloadForegroundService.postTorrentCompletionNotification(
        context = ctx,
        infoHash = entity.infoHash,
        title = entity.name,
        sizeBytes = sizeBytes,
        filePath = filePath,
        mimeType = mime
    )
}
