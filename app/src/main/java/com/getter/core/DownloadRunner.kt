package com.getter.core

import com.getter.core.debrid.DebridFailure
import com.getter.core.debrid.DebridService
import android.content.Context
import com.getter.media.MediaDownloadMode
import com.getter.service.DownloadForegroundService
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val MAX_OFFLINE_AUTO_RETRIES = 5

internal fun DownloadManagerCore.startDownloadExecution(task: DownloadTask, expectedEpoch: Long? = null) {
    val oldRunning = runningJobs.remove(task.id)
    if (oldRunning != null) {
        terminatingJobs[task.id] = oldRunning
        oldRunning.cancel()
    }
    // With expectedEpoch, a pause/delete that lands from here on makes the job exit at once.
    val execEpoch = expectedEpoch ?: currentTaskEpoch(task.id)

    val job = scope.launch(start = CoroutineStart.LAZY) {
        val currentJob = coroutineContext[Job]
        val pendingStop = terminatingJobs[task.id]
        if (pendingStop != null && pendingStop != currentJob) {
            runCatching { withTimeoutOrNull(4_000L) { pendingStop.join() } }
            terminatingJobs.remove(task.id, pendingStop)
        }
        if (!isActive || currentTaskEpoch(task.id) != execEpoch) {
            return@launch
        }
        val dao = downloadDao
        val counter = taskByteCounters.getOrPut(task.id) { AtomicLong(task.downloadedBytes) }
        counter.set(task.downloadedBytes)

        val speedReporterJob = launch {
            var previousBytes = counter.get()
            var previousTimeMs = System.currentTimeMillis()
            var smoothedSpeedDouble = 0.0
            var idleTicks = 0
            var tickCount = 0

            while (isActive) {
                val isBatterySaver = UserPreferencesManager.batterySaverEnabled.value
                delay(if (isBatterySaver) 1000L else 500L)
                val nowMs = System.currentTimeMillis()
                val currentBytes = counter.get()
                val elapsedMs = max(1L, nowMs - previousTimeMs)
                val deltaBytes = max(0L, currentBytes - previousBytes)
                val instantSpeed = (deltaBytes * 1000.0) / elapsedMs.toDouble()

                previousBytes = currentBytes
                previousTimeMs = nowMs

                if (deltaBytes == 0L) {
                    idleTicks++
                } else {
                    idleTicks = 0
                }

                smoothedSpeedDouble = when {
                    smoothedSpeedDouble <= 0.0 -> instantSpeed
                    idleTicks >= 6 -> smoothedSpeedDouble * 0.5
                    else -> (smoothedSpeedDouble * 0.65) + (instantSpeed * 0.35)
                }
                val smoothedSpeed = if (idleTicks >= 12 && smoothedSpeedDouble < 256.0) {
                    0L
                } else {
                    smoothedSpeedDouble.toLong().coerceAtLeast(0L)
                }

                val existingOverlay = runtimeOverlays[task.id]
                if (existingOverlay?.statusOverride == DownloadStatus.PAUSED) {
                    break
                }

                val currentThreads = existingOverlay?.activeThreads ?: task.requestedThreads
                runtimeOverlays.compute(task.id) { _, latest ->
                    val stillOurs = isActive && currentTaskEpoch(task.id) == execEpoch &&
                        (latest == null || latest.statusOverride == DownloadStatus.DOWNLOADING)
                    if (stillOurs) {
                        RuntimeTaskOverlay(
                            statusOverride = DownloadStatus.DOWNLOADING,
                            speedBytesPerSec = smoothedSpeed,
                            activeThreads = currentThreads,
                            liveDownloadedBytes = currentBytes
                        )
                    } else {
                        latest
                    }
                }

                updateInMemoryTask(task.id) { current ->
                    if (current.status == DownloadStatus.DOWNLOADING) {
                        current.copy(
                            downloadedBytes = if (current.totalBytes > 0L) {
                                currentBytes.coerceAtMost(current.totalBytes)
                            } else {
                                currentBytes
                            },
                            speedBytesPerSec = smoothedSpeed,
                            activeThreads = currentThreads
                        )
                    } else {
                        current
                    }
                }

                flushSegmentSnapshotsToState(task.id)

                tickCount++
                val dbFlushTicks = if (isBatterySaver) 4 else 8
                if (tickCount % dbFlushTicks == 0) {
                    refreshDynamicRateLimits()
                    dao?.updateTaskDownloadedBytes(task.id, currentBytes, nowMs)
                }
            }
        }

        var activeTask = task
        try {
            refreshDynamicRateLimits()
            if (activeTask.speedLimitKbps > 0) {
                setUserTaskLimit(activeTask.id, activeTask.speedLimitKbps)
            }

            if (MediaDownloadMode.isMedia(activeTask.downloadMode)) {
                executeMediaTask(activeTask, counter, speedReporterJob, execEpoch)
                return@launch
            }

            DebridService.waitingIn(activeTask.downloadMode)?.let { service ->
                waitForDebrid(activeTask, service, execEpoch)
                return@launch
            }

            // A file of a torrent at a debrid service. Its link stays in extractorSourceUrl, to get a new address when this one expires.
            val debridService = DebridService.ofFile(activeTask.downloadMode)
            var unlocked: DebridUnrestrictResult? = null
            if (debridService != null && activeTask.url == activeTask.extractorSourceUrl) {
                unlocked = DebridClient.unlock(debridService, activeTask.url)
                activeTask = activeTask.copy(url = unlocked.directUrl)
                updateInMemoryTask(activeTask.id) { it.copy(url = unlocked.directUrl) }
                dao?.updateTaskUrlForRefresh(
                    taskId = activeTask.id,
                    newUrl = unlocked.directUrl,
                    refererUrl = null,
                    cookies = null,
                    userAgent = activeTask.userAgent,
                    status = DownloadStatus.DOWNLOADING.name
                )
            }

            if (debridService == null && DebridClient.isSupportedDebridHost(activeTask.url) && DebridClient.hasAnyConfiguredKey()) {
                val debridAttempt = DebridClient.unrestrictIfApplicable(activeTask.url)
                if (debridAttempt.isFailure) {
                    throw debridAttempt.exceptionOrNull() ?: IllegalStateException("Debrid unlock failed")
                }
                val debridRes = debridAttempt.getOrNull()
                if (debridRes != null) {
                    activeTask = activeTask.copy(
                        url = debridRes.directUrl,
                        cookies = null,
                        refererUrl = null
                    )
                    updateInMemoryTask(activeTask.id) { it.copy(url = debridRes.directUrl) }
                    dao?.updateTaskUrlForRefresh(
                        taskId = activeTask.id,
                        newUrl = debridRes.directUrl,
                        refererUrl = null,
                        cookies = null,
                        userAgent = activeTask.userAgent,
                        status = DownloadStatus.DOWNLOADING.name
                    )
                }
            }

            val extraHeaders = decodeCustomHeadersMap(activeTask.customHeadersJson)
            val probe = probeRemoteResourceWithRetry(
                url = activeTask.url,
                cookies = activeTask.cookies,
                userAgent = activeTask.userAgent,
                refererUrl = activeTask.refererUrl,
                taskId = activeTask.id,
                extraHeaders = extraHeaders
            )

            val debridSize = if (debridService == null) -1L else debridFileSize(unlocked?.fileSize ?: -1L, activeTask.totalBytes)
            val lengthChanged = activeTask.totalBytes > 0L && probe.contentLength > 0L && activeTask.totalBytes != probe.contentLength
            val eTagChanged = ResumeValidator.eTagChanged(
                previous = activeTask.serverETag,
                current = probe.eTag,
                sizeKnownAndUnchanged = activeTask.totalBytes > 0L && probe.contentLength == activeTask.totalBytes
            )

            dao?.updateTaskServerTelemetry(
                taskId = activeTask.id,
                latencyMs = probe.latencyMs,
                detectedCdn = probe.detectedCdn,
                httpStatusLine = probe.httpStatusLine,
                rawResponseHeaders = probe.rawHeaders,
                serverETag = probe.eTag
            )
            updateInMemoryTask(activeTask.id) { current ->
                current.copy(
                    serverLatencyMs = probe.latencyMs,
                    detectedCdn = probe.detectedCdn,
                    httpStatusLine = probe.httpStatusLine,
                    rawResponseHeaders = probe.rawHeaders,
                    serverETag = probe.eTag
                )
            }

            if (probe.isStorageOff) throw IllegalStateException(StorageRefusal.MESSAGE)
            if (probe.responseCode == HttpURLConnection.HTTP_UNAUTHORIZED ||
                probe.responseCode == HttpURLConnection.HTTP_FORBIDDEN ||
                probe.responseCode == HttpURLConnection.HTTP_GONE ||
                (debridService != null && unlocked == null && probe.responseCode == HttpURLConnection.HTTP_NOT_FOUND)
            ) {
                throw ExpiredDownloadUrlException(
                    httpCode = probe.responseCode,
                    message = probe.loginSite?.let(LoginNeeded::messageFor) ?: "HTTP ${probe.responseCode}: Download link expired."
                )
            }

            if (probe.responseCode == HttpURLConnection.HTTP_NO_CONTENT || probe.responseCode == HttpURLConnection.HTTP_RESET) {
                throw IllegalStateException("The server sent nothing: there is no file at this link.")
            }
            if (probe.responseCode !in 200..299) {
                throw IllegalStateException("Server returned HTTP ${probe.responseCode}")
            }

            val isHtmlTarget = activeTask.title.endsWith(".html", ignoreCase = true) ||
                activeTask.title.endsWith(".htm", ignoreCase = true)
            if (probe.detectedHtmlPage && !isHtmlTarget) {
                throw IllegalStateException(
                    "URL returned an HTML webpage instead of a downloadable file. Open it in the Browser and start the download from the page."
                )
            }

            if (debridService != null && debridSize > 0L && probe.contentLength > 0L && probe.contentLength != debridSize) {
                // An address from before can have become another file. One that is new should be right.
                if (unlocked == null) throw ExpiredDownloadUrlException(httpCode = probe.responseCode, message = "Download link expired.")
                throw DebridFailure("${debridService.label} sent a file of the wrong size. Try again later.")
            }

            val cdName = unlocked?.fileName?.takeIf { it.isNotBlank() }
                ?: probe.dispositionFileName?.takeIf { it.isNotBlank() }
                ?: nameWithServerExtension(activeTask.title, probe.mimeType)
            val userProvidedTitle = hasExplicitTitle[activeTask.id] ?: (debridService == null && looksNamedByUser(task))
            if (!cdName.isNullOrBlank() && !userProvidedTitle && activeTask.downloadedBytes == 0L) {
                val sanitizedCdName = sanitizeFileName(cdName)
                if (sanitizedCdName.isNotBlank() && sanitizedCdName != activeTask.title) {
                    val updatedMime = probe.mimeType ?: inferMimeType(sanitizedCdName, activeTask.url)
                    val updatedCategory = MdmFileUtils.classifyCategory(sanitizedCdName, activeTask.url, updatedMime)
                    // In the usual folder of its type, it moves along to the one of the new type.
                    val place = if (isSavedIn(SaveFolders.placeFor(activeTask.category), activeTask)) {
                        SaveFolders.placeFor(updatedCategory)
                    } else {
                        SavePlace(SaveFolder(File(activeTask.destinationPath).parent, activeTask.destinationTreeUri))
                    }
                    val updatedDest = resolveDestinationFile(sanitizedCdName, place)
                    activeTask = activeTask.copy(
                        title = updatedDest.name,
                        category = updatedCategory,
                        mimeType = updatedMime,
                        destinationPath = updatedDest.absolutePath,
                        destinationTreeUri = place.folder.treeUri
                    )
                    dao?.updateTaskTree(activeTask.id, place.folder.treeUri)
                    updateInMemoryTask(activeTask.id) { current ->
                        current.copy(
                            destinationTreeUri = activeTask.destinationTreeUri,
                            title = activeTask.title,
                            category = activeTask.category,
                            mimeType = activeTask.mimeType,
                            destinationPath = activeTask.destinationPath
                        )
                    }
                    dao?.updateTaskDestinationMetadata(
                        taskId = activeTask.id,
                        title = activeTask.title,
                        category = activeTask.category.name,
                        mimeType = activeTask.mimeType,
                        destinationPath = activeTask.destinationPath
                    )
                }
            }

            val finalFile = File(activeTask.destinationPath)
            finalFile.parentFile?.mkdirs()

            val partFile = File("${finalFile.absolutePath}.part")
            val stagingFile = if (!partFile.exists() && finalFile.exists() && activeTask.downloadedBytes > 0L) {
                finalFile
            } else {
                partFile
            }

            if ((eTagChanged || lengthChanged) && (counter.get() > 0L || stagingFile.exists())) {
                dao?.deleteSegmentsForTask(activeTask.id)
                counter.set(0L)
                runCatching {
                    if (stagingFile.exists()) stagingFile.delete()
                    File("${stagingFile.absolutePath}.prealloc").delete()
                }
                dao?.updateTaskDownloadedBytes(activeTask.id, 0L)
            }

            // Saved progress only means something if the bytes are still on disk. If the partial file was
            // deleted or cut short (cleaner app, SD card swap), start over instead of finishing a file
            // full of zeros and marking it complete.
            val savedSegments = dao?.getSegmentsForTask(activeTask.id, "MAIN").orEmpty()
            if (!PartialFileCheck.progressStillOnDisk(
                    fileExists = stagingFile.exists(),
                    fileLength = if (stagingFile.exists()) stagingFile.length() else 0L,
                    savedBytes = counter.get(),
                    writtenEnds = savedSegments.filter { it.downloadedBytes > 0L }.map { it.startByte + it.downloadedBytes }
                )
            ) {
                android.util.Log.w("GetterCore", "Partial file for ${activeTask.id} is missing or short; restarting")
                dao?.deleteSegmentsForTask(activeTask.id)
                counter.set(0L)
                runCatching {
                    if (stagingFile.exists()) stagingFile.delete()
                    File("${stagingFile.absolutePath}.prealloc").delete()
                }
                dao?.updateTaskDownloadedBytes(activeTask.id, 0L)
            }

            val totalBytes = if (probe.contentLength > 0L) probe.contentLength else if (debridSize > 0L) debridSize else activeTask.totalBytes
            evaluateDataPolicyBlockReason(totalBytes, activeTask.id)?.let { (reason, msg) ->
                throw DataLimitPausedException(reason, msg)
            }
            // A server can promise to resume and then not do it. Once that showed, progress saved without
            // resuming only counts if the server answers with a part of the file now.
            val knownNotToResume = activeTask.downloadedBytes > 0L && !activeTask.supportsRanges &&
                probe.responseCode != HttpURLConnection.HTTP_PARTIAL
            var supportsRanges = (probe.supportsRanges && !knownNotToResume) ||
                (activeTask.supportsRanges && totalBytes > 0L)
            val existingMainSegs = dao?.getSegmentsForTask(activeTask.id, "MAIN").orEmpty()
            val effectiveThreads = if (supportsRanges && totalBytes > 1024 * 1024L) {
                if (UserPreferencesManager.batterySaverEnabled.value) {
                    min(2, activeTask.requestedThreads)
                } else {
                    activeTask.requestedThreads
                }
            } else {
                1
            }
            val resolvedMime = probe.mimeType ?: activeTask.mimeType

            setOverlayFromJob(
                activeTask.id,
                execEpoch,
                RuntimeTaskOverlay(
                    statusOverride = DownloadStatus.DOWNLOADING,
                    speedBytesPerSec = 0L,
                    activeThreads = effectiveThreads,
                    liveDownloadedBytes = counter.get()
                )
            )

            updateInMemoryTask(activeTask.id) { current ->
                current.copy(
                    totalBytes = totalBytes,
                    activeThreads = effectiveThreads,
                    mimeType = resolvedMime,
                    supportsRanges = supportsRanges
                )
            }

            dao?.updateTaskProgressAndState(
                taskId = activeTask.id,
                downloadedBytes = counter.get(),
                totalBytes = totalBytes,
                status = DownloadStatus.DOWNLOADING.name,
                supportsRanges = supportsRanges,
                mimeType = resolvedMime,
                errorCode = null,
                errorMessage = null
            )

            // Claim the whole size before writing, so a full disk stops the task now instead of
            // halfway. Filesystems without fallocate (FAT/exFAT cards) keep growing the file as before.
            if (UserPreferencesManager.preallocateDiskSpace.value && totalBytes > 0L && stagingFile == partFile) {
                val reservation = withContext(Dispatchers.IO) { FilePreallocator.reserve(stagingFile, totalBytes) }
                if (reservation == FilePreallocator.Result.NOT_ENOUGH_SPACE) {
                    throw IOException("Not enough storage space available")
                }
            }

            var usedMultiPart = (effectiveThreads > 1 || (supportsRanges && existingMainSegs.size > 1)) && totalBytes > 0L
            if (usedMultiPart) {
                try {
                    executeMultiThreadedDownload(
                        task = activeTask.copy(totalBytes = totalBytes, supportsRanges = true, mimeType = resolvedMime),
                        stagingFile = stagingFile,
                        totalBytes = totalBytes,
                        threadCount = effectiveThreads,
                        byteCounter = counter
                    )
                } catch (ignored: RangesIgnoredException) {
                    if (counter.get() > 0L) throw ignored
                    // The server only sends whole files, whatever it says: get it in one go instead.
                    usedMultiPart = false
                    supportsRanges = false
                    dao?.deleteSegmentsForTask(activeTask.id)
                    updateDownloadingOverlay(activeTask.id) { it.copy(activeThreads = 1) }
                    updateInMemoryTask(activeTask.id) { it.copy(activeThreads = 1, supportsRanges = false) }
                    dao?.updateTaskProgressAndState(
                        taskId = activeTask.id,
                        downloadedBytes = 0L,
                        totalBytes = totalBytes,
                        status = DownloadStatus.DOWNLOADING.name,
                        supportsRanges = false,
                        mimeType = resolvedMime,
                        errorCode = null,
                        errorMessage = null
                    )
                }
            }
            if (!usedMultiPart) {
                executeSingleStreamDownload(
                    task = activeTask.copy(totalBytes = totalBytes, supportsRanges = supportsRanges, mimeType = resolvedMime),
                    stagingFile = stagingFile,
                    totalBytes = totalBytes,
                    supportsRange = supportsRanges,
                    byteCounter = counter
                )
            }

            val transferredBytes = counter.get()
            if (totalBytes > 0L && transferredBytes < totalBytes) {
                throw IllegalStateException("Transfer incomplete ($transferredBytes / $totalBytes bytes)")
            }

            if (totalBytes > 0L && stagingFile.exists()) {
                val onDisk = stagingFile.length()
                if (onDisk > totalBytes && usedMultiPart) {
                    RandomAccessFile(stagingFile, "rw").use { it.setLength(totalBytes) }
                } else if (onDisk < totalBytes) {
                    throw IllegalStateException("Download ended early ($onDisk / $totalBytes bytes on disk)")
                }
            }

            if (stagingFile != finalFile) {
                commitStagingFile(stagingFile, finalFile, totalBytes)
            }

            speedReporterJob.cancel()
            val finalBytes = if (totalBytes > 0L) totalBytes else transferredBytes
            markAllLiveSegmentsCompleted(activeTask.id)
            activeSegmentTracks.remove(activeTask.id)
            runtimeOverlays.remove(activeTask.id)

            updateInMemoryTask(activeTask.id) { current ->
                current.copy(
                    downloadedBytes = finalBytes,
                    totalBytes = if (current.totalBytes <= 0L) finalBytes else current.totalBytes,
                    speedBytesPerSec = 0L,
                    activeThreads = 0,
                    status = DownloadStatus.COMPLETED,
                    errorCode = null,
                    errorMessage = null
                )
            }

            dao?.updateTaskProgressAndState(
                taskId = activeTask.id,
                downloadedBytes = finalBytes,
                totalBytes = if (totalBytes <= 0L) finalBytes else totalBytes,
                status = DownloadStatus.COMPLETED.name,
                supportsRanges = supportsRanges,
                mimeType = resolvedMime,
                errorCode = null,
                errorMessage = null
            )

            appContext?.let { ctx ->
                val completedTask = activeTask.copy(
                    downloadedBytes = finalBytes,
                    totalBytes = if (totalBytes <= 0L) finalBytes else totalBytes,
                    speedBytesPerSec = 0L,
                    activeThreads = 0,
                    mimeType = resolvedMime,
                    status = DownloadStatus.COMPLETED,
                    errorCode = null,
                    errorMessage = null
                )
                onTaskCompletedCleanly(ctx, completedTask, finalFile, resolvedMime)
            }
        } catch (cancelled: CancellationException) {
            speedReporterJob.cancel()
            flushSegmentSnapshotsToState(task.id)
            activeSegmentTracks.remove(task.id)
            UserPreferencesManager.flushDailyCellularUsage()
            throw cancelled
        } catch (dataLimitPaused: DataLimitPausedException) {
            speedReporterJob.cancel()
            flushSegmentSnapshotsToState(task.id)
            activeSegmentTracks.remove(task.id)
            UserPreferencesManager.flushDailyCellularUsage()
            if (currentTaskEpoch(task.id) == execEpoch) {
                runtimeOverlays.remove(task.id)
                val savedBytes = counter.get()
                autoResumeReasons[task.id] = dataLimitPaused.reason
                updateInMemoryTask(task.id) { current ->
                    current.copy(
                        downloadedBytes = savedBytes,
                        speedBytesPerSec = 0L,
                        activeThreads = 0,
                        status = DownloadStatus.PAUSED,
                        errorCode = null,
                        errorMessage = dataLimitPaused.reasonMessage
                    )
                }
                dao?.updateTaskStatusAndBytes(
                    taskId = task.id,
                    status = DownloadStatus.PAUSED.name,
                    downloadedBytes = savedBytes,
                    errorCode = null,
                    errorMessage = dataLimitPaused.reasonMessage
                )
            }
        } catch (expired: ExpiredDownloadUrlException) {
            speedReporterJob.cancel()
            flushSegmentSnapshotsToState(task.id)
            activeSegmentTracks.remove(task.id)
            transientStageMessages.remove(task.id)
            UserPreferencesManager.flushDailyCellularUsage()
            if (currentTaskEpoch(task.id) == execEpoch) {
                runtimeOverlays.remove(task.id)
                val savedBytes = counter.get()
                dao?.updateTaskDownloadedBytes(task.id, savedBytes)

                val autoRefreshed = if (isActive && UserPreferencesManager.autoRefreshExpiredLinks.value) {
                    tryAutoRefreshExpiredTask(activeTask.copy(downloadedBytes = savedBytes))
                } else {
                    false
                }

                if (!autoRefreshed && isActive && !saveLostRecording(activeTask.copy(downloadedBytes = savedBytes))) {
                    appContext?.let { FailureLog.record(it, task, expired.message, expired) }
                    updateInMemoryTask(task.id) { current ->
                        current.copy(
                            downloadedBytes = savedBytes,
                            speedBytesPerSec = 0L,
                            activeThreads = 0,
                            status = DownloadStatus.NEEDS_REFRESH,
                            errorCode = expired.httpCode,
                            errorMessage = expired.message
                        )
                    }
                    dao?.updateTaskStatus(
                        taskId = task.id,
                        status = DownloadStatus.NEEDS_REFRESH.name,
                        errorCode = expired.httpCode,
                        errorMessage = expired.message
                    )
                }
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            speedReporterJob.cancel()
            flushSegmentSnapshotsToState(task.id)
            activeSegmentTracks.remove(task.id)
            transientStageMessages.remove(task.id)
            UserPreferencesManager.flushDailyCellularUsage()
            if (isActive && currentTaskEpoch(task.id) == execEpoch) {
                runtimeOverlays.remove(task.id)
                if (e is RemoteFileChangedException) {
                    runCatching { dao?.deleteSegmentsForTask(task.id) }
                    counter.set(0L)
                    runCatching { File("${activeTask.destinationPath}.part").delete() }
                    FilePreallocator.release(File("${activeTask.destinationPath}.part"))
                }
                val savedBytes = counter.get()
                val isTransient = e is Exception && NetworkMonitor.isTransientNetworkError(e)
                val connectedNow = NetworkMonitor.currentSnapshot(appContext).isConnected
                val retriesUsed = offlineRetryCountsByTaskId[task.id] ?: 0
                val withinAutoRetryCap = !connectedNow || retriesUsed < MAX_OFFLINE_AUTO_RETRIES
                val shouldAutoResume = isTransient &&
                    UserPreferencesManager.autoResumeOnReconnect.value &&
                    withinAutoRetryCap

                if (shouldAutoResume) {
                    if (connectedNow) {
                        offlineRetryCountsByTaskId[task.id] = retriesUsed + 1
                    } else {
                        offlineRetryCountsByTaskId.remove(task.id)
                    }
                    val friendlyWaitMsg = if (connectedNow) {
                        "Connection dropped · Auto-resuming…"
                    } else {
                        "Waiting for connection"
                    }
                    autoResumeReasons[task.id] = AutoPauseReason.OFFLINE
                    updateInMemoryTask(task.id) { current ->
                        current.copy(
                            downloadedBytes = savedBytes,
                            speedBytesPerSec = 0L,
                            activeThreads = 0,
                            status = DownloadStatus.PAUSED,
                            errorCode = null,
                            errorMessage = friendlyWaitMsg
                        )
                    }
                    dao?.updateTaskStatusAndBytes(
                        taskId = task.id,
                        status = DownloadStatus.PAUSED.name,
                        downloadedBytes = savedBytes,
                        errorCode = null,
                        errorMessage = friendlyWaitMsg
                    )
                    if (connectedNow) {
                        val retryAttempt = retriesUsed + 1
                        scope.launch {
                            delay(NetworkMonitor.computeBackoffWithJitterMs(retryAttempt + 1, baseMs = 2_500L, maxMs = 15_000L))
                            enforceNetworkAndDataPolicy()
                        }
                    }
                } else {
                    val errMsg = when (e) {
                        is OutOfMemoryError -> "Low device memory during download · Try lowering threads or retrying"
                        is UnsatisfiedLinkError -> "A required system component isn't available on this device"
                        else -> DownloadProblem.reasonOf(e)
                    }
                    appContext?.let { FailureLog.record(it, task, errMsg, e) }
                    updateInMemoryTask(task.id) { current ->
                        current.copy(
                            downloadedBytes = savedBytes,
                            speedBytesPerSec = 0L,
                            activeThreads = 0,
                            status = DownloadStatus.FAILED,
                            errorMessage = errMsg
                        )
                    }
                    dao?.updateTaskStatusAndBytes(
                        taskId = task.id,
                        status = DownloadStatus.FAILED.name,
                        downloadedBytes = savedBytes,
                        errorCode = null,
                        errorMessage = errMsg
                    )
                }
            }
        } finally {
            if (currentJob != null) {
                runningJobs.remove(task.id, currentJob)
            } else {
                runningJobs.remove(task.id)
            }
            scope.launch { pumpQueue() }
        }
    }

    runningJobs[task.id] = job
    job.start()
}

/**
 * Moves [files], which are named after [mainFile], to where that file went. They take the name it got there:
 * players only find them if it is the same, and a taken name gets a number. Returns whether all of them got there.
 */
internal suspend fun exportSideFiles(ctx: Context, task: DownloadTask, mainFile: File, files: List<File>): Boolean {
    val exportedTo = task.destinationPath.takeIf { it.startsWith("content://") } ?: return true
    return withContext(Dispatchers.IO) {
        val finalName = SystemFileIntegration.displayNameOf(ctx, exportedTo) ?: mainFile.name
        val treeUri = task.destinationTreeUri?.takeIf { it.isNotBlank() }
        val inside = foldersInStaging(ctx, mainFile)
        files.map { file ->
            val name = sideFileName(file.name, mainFile.name, finalName)
            val mime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(file.extension)
            val exported = if (treeUri != null) {
                SystemFileIntegration.exportFileToSafTree(ctx, file, treeUri, name, mime, inside)
            } else {
                SystemFileIntegration.exportFileToPublicDownloads(ctx, file, name, mime, "Getter/$inside".trimEnd('/'))
            }
            // Without its video it would only take up space where nobody finds it.
            runCatching { file.delete() }
            exported != null
        }.all { it }
    }
}

/** The folders that a file waiting in Getter's own storage belongs in. */
private fun foldersInStaging(ctx: Context, file: File): String =
    ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)?.let { SaveFolders.foldersBetween(it, file) }.orEmpty()

/** "Film.en.srt" of "Film.mp4" becomes "Film (1).en.srt" when the video was saved as "Film (1).mp4". */
internal fun sideFileName(name: String, mainName: String, finalMainName: String): String {
    val base = mainName.substringBeforeLast('.')
    return if (name.startsWith("$base.")) finalMainName.substringBeforeLast('.') + name.removePrefix(base) else name
}

/** Returns the task with the place its file ended up in. */
internal suspend fun DownloadManagerCore.onTaskCompletedCleanly(
    ctx: Context,
    completedTask: DownloadTask,
    finalFile: File,
    resolvedMime: String
): DownloadTask {
    autoResumeReasons.remove(completedTask.id)
    bypassDataLimitsTaskIds.remove(completedTask.id)
    autoRefreshAttemptsByTaskId.remove(completedTask.id)
    offlineRetryCountsByTaskId.remove(completedTask.id)
    taskCellularUsedBytes.remove(completedTask.id)
    transientStageMessages.remove(completedTask.id)
    UserPreferencesManager.flushDailyCellularUsage()
    if (completedTask.errorMessage == null) SupportRequest.countFinished(ctx)

    var updatedTaskForNotify = completedTask
    val treeUri = completedTask.destinationTreeUri?.takeIf { it.isNotBlank() }
    val appFallbackRoot = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)?.absolutePath
    val wasStagedInAppFallback = !appFallbackRoot.isNullOrBlank() &&
        finalFile.absolutePath.startsWith(appFallbackRoot)
    val exportToTree = treeUri != null && wasStagedInAppFallback && finalFile.exists()
    val exportToDownloads = !exportToTree && wasStagedInAppFallback && finalFile.exists() &&
        !UserPreferencesManager.downloadDirectory.value.startsWith(appFallbackRoot.orEmpty())

    if (UserPreferencesManager.nativeSafetyScanEnabled.value) {
        if (exportToTree || exportToDownloads) {
            // The app-storage copy is deleted once it's copied out, so scan it before that happens.
            runCatching {
                FileSafetyScanner.scanFileNow(
                    context = ctx,
                    key = FileSafetyScanner.downloadKey(completedTask.id),
                    file = finalFile,
                    displayName = completedTask.title,
                    mimeType = resolvedMime
                )
            }.onFailure { if (it is CancellationException) throw it }
        } else {
            FileSafetyScanner.scanDownloadAsync(
                context = ctx,
                taskId = completedTask.id,
                file = finalFile,
                displayTitle = completedTask.title,
                mimeType = resolvedMime
            )
        }
    }

    if (exportToTree) {
        val exportedUri = withContext(Dispatchers.IO) {
            SystemFileIntegration.exportFileToSafTree(
                context = ctx,
                sourceFile = finalFile,
                treeUriString = treeUri,
                displayName = finalFile.name,
                mimeType = resolvedMime,
                inside = foldersInStaging(ctx, finalFile)
            )
        }
        if (exportedUri != null) {
            val exportedPathStr = exportedUri.toString()
            withContext(Dispatchers.IO) { runCatching { finalFile.delete() } }
            updatedTaskForNotify = completedTask.copy(destinationPath = exportedPathStr)
            updateInMemoryTask(completedTask.id) { it.copy(destinationPath = exportedPathStr) }
            downloadDao?.updateTaskDestinationMetadata(
                taskId = completedTask.id,
                title = completedTask.title,
                category = completedTask.category.name,
                mimeType = resolvedMime,
                destinationPath = exportedPathStr
            )
        } else {
            SystemFileIntegration.scanMediaFile(ctx, finalFile, resolvedMime)
            warnExportFailed(completedTask.title)
        }
    } else if (exportToDownloads) {
        val exportedUri = withContext(Dispatchers.IO) {
            SystemFileIntegration.exportFileToPublicDownloads(
                context = ctx,
                sourceFile = finalFile,
                displayName = finalFile.name,
                mimeType = resolvedMime,
                subFolder = "Getter/${foldersInStaging(ctx, finalFile)}".trimEnd('/')
            )
        }
        if (exportedUri != null) {
            val exportedPathStr = exportedUri.toString()
            withContext(Dispatchers.IO) { runCatching { finalFile.delete() } }
            updatedTaskForNotify = completedTask.copy(destinationPath = exportedPathStr)
            updateInMemoryTask(completedTask.id) { it.copy(destinationPath = exportedPathStr) }
            downloadDao?.updateTaskDestinationMetadata(
                taskId = completedTask.id,
                title = completedTask.title,
                category = completedTask.category.name,
                mimeType = resolvedMime,
                destinationPath = exportedPathStr
            )
        } else {
            SystemFileIntegration.scanMediaFile(ctx, finalFile, resolvedMime)
            warnExportFailed(completedTask.title)
        }
    } else {
        SystemFileIntegration.scanMediaFile(ctx, finalFile, resolvedMime)
    }

    DownloadForegroundService.postCompletionNotification(ctx, updatedTaskForNotify)
    return updatedTaskForNotify
}

private suspend fun DownloadManagerCore.probeRemoteResourceWithRetry(
    url: String,
    cookies: String?,
    userAgent: String?,
    refererUrl: String?,
    maxAttempts: Int = 5,
    taskId: String? = null,
    extraHeaders: Map<String, String> = emptyMap()
): RemoteResourceProbe {
    var attempt = 1
    while (true) {
        try {
            return probeRemoteResource(url, cookies, userAgent, refererUrl, extraHeaders, taskId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (retryHttp: RetryableHttpException) {
            if (attempt >= maxAttempts) throw retryHttp
            delay(retryHttp.retryAfterMs)
            attempt++
        } catch (e: IOException) {
            if (attempt >= maxAttempts) throw e
            if (NetworkMonitor.isTransientNetworkError(e) && !NetworkMonitor.currentSnapshot(appContext).isConnected) {
                if (taskId != null) {
                    transientStageMessages[taskId] = "Waiting for connection…"
                    updateInMemoryTask(taskId) { current ->
                        if (current.status == DownloadStatus.DOWNLOADING) {
                            current.copy(errorMessage = "Waiting for connection…")
                        } else current
                    }
                }
                NetworkMonitor.awaitConnectivity(45_000L)
                if (taskId != null) {
                    transientStageMessages.remove(taskId)
                }
            }
            delay(NetworkMonitor.computeBackoffWithJitterMs(attempt, baseMs = 900L, maxMs = 12_000L))
            attempt++
        }
    }
}

private const val MAX_AUTO_LINK_REFRESH_ATTEMPTS = 2

internal suspend fun DownloadManagerCore.tryAutoRefreshExpiredTask(task: DownloadTask): Boolean {
    val ctx = appContext ?: return false
    val dao = downloadDao ?: return false
    val priorAttempts = autoRefreshAttemptsByTaskId[task.id] ?: 0
    if (priorAttempts >= MAX_AUTO_LINK_REFRESH_ATTEMPTS) {
        return false
    }
    autoRefreshAttemptsByTaskId[task.id] = priorAttempts + 1

    updateInMemoryTask(task.id) { current ->
        current.copy(
            status = DownloadStatus.DOWNLOADING,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            errorCode = null,
            errorMessage = "Refreshing expired link…"
        )
    }

    if (task.extractorSourceUrl != null && DebridService.ofFile(task.downloadMode) != null) {
        // Starting with the link again asks the service for a new address.
        dao.updateTaskUrlForRefresh(
            taskId = task.id, newUrl = task.extractorSourceUrl, refererUrl = null, cookies = null, userAgent = task.userAgent,
            status = DownloadStatus.QUEUED.name
        )
        updateInMemoryTask(task.id) {
            it.copy(url = task.extractorSourceUrl, status = DownloadStatus.QUEUED, errorCode = null, errorMessage = "Link refreshed · Resuming…")
        }
        return true
    }

    if (task.extractorSourceUrl != null) {
        if (tryRefreshMediaTask(task)) return true
    }

    val debridCandidate = listOfNotNull(task.refererUrl, task.url)
        .firstOrNull { DebridClient.isSupportedDebridHost(it) }
    if (debridCandidate != null && DebridClient.hasAnyConfiguredKey()) {
        val debridRes = runCatching { DebridClient.unrestrictIfApplicable(debridCandidate).getOrNull() }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()
        if (debridRes != null && debridRes.directUrl.startsWith("http", ignoreCase = true)) {
            val probe = runCatching {
                probeRemoteResource(
                    url = debridRes.directUrl,
                    cookies = null,
                    userAgent = task.userAgent,
                    refererUrl = null
                )
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()
            if (probe != null && probe.responseCode in 200..299) {
                val sizeMatches = task.totalBytes <= 0L || probe.contentLength <= 0L || task.totalBytes == probe.contentLength
                if (!sizeMatches) {
                    dao.deleteSegmentsForTask(task.id)
                    taskByteCounters[task.id]?.set(0L)
                    dao.updateTaskDownloadedBytes(task.id, 0L)
                }
                dao.updateTaskUrlForRefresh(
                    taskId = task.id,
                    newUrl = debridRes.directUrl,
                    refererUrl = task.refererUrl,
                    cookies = null,
                    userAgent = task.userAgent,
                    status = DownloadStatus.QUEUED.name
                )
                updateInMemoryTask(task.id) {
                    it.copy(
                        url = debridRes.directUrl,
                        status = DownloadStatus.QUEUED,
                        errorCode = null,
                        errorMessage = "Link refreshed · Resuming…"
                    )
                }
                return true
            }
        }
    }

    return false
}
