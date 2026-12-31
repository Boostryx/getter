package com.getter.core

import com.getter.data.DownloadSegmentEntity
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

internal suspend fun DownloadManagerCore.executeSingleStreamDownload(
    task: DownloadTask,
    stagingFile: File,
    totalBytes: Long,
    supportsRange: Boolean,
    byteCounter: AtomicLong,
    persistTaskDownloadedBytes: Boolean = true,
    persistSegmentRecords: Boolean = true
) = withContext(Dispatchers.IO) {
    val maxAttempts = 6
    var attempt = 1
    var progressMark = byteCounter.get()
    while (true) {
        try {
            executeSingleStreamOnce(
                task = task,
                stagingFile = stagingFile,
                totalBytes = totalBytes,
                supportsRange = supportsRange,
                byteCounter = byteCounter,
                persistTaskDownloadedBytes = persistTaskDownloadedBytes,
                persistSegmentRecords = persistSegmentRecords
            )
            return@withContext
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (expired: ExpiredDownloadUrlException) {
            throw expired
        } catch (dataLimitPaused: DataLimitPausedException) {
            throw dataLimitPaused
        } catch (changed: RemoteFileChangedException) {
            throw changed
        } catch (permanent: PermanentHttpException) {
            throw permanent
        } catch (rateLimited: RetryableHttpException) {
            val nowBytes = byteCounter.get()
            if (nowBytes - progressMark >= RETRY_BUDGET_REFUND_BYTES || nowBytes < progressMark) {
                attempt = 1
                progressMark = nowBytes
            }
            if (attempt >= maxAttempts || !isActive) {
                throw rateLimited
            }
            delay(rateLimited.retryAfterMs)
            attempt++
        } catch (e: Exception) {
            if (NetworkMonitor.isLocalStorageError(e)) throw e
            val nowBytes = byteCounter.get()
            if (nowBytes - progressMark >= RETRY_BUDGET_REFUND_BYTES || nowBytes < progressMark) {
                attempt = 1
                progressMark = nowBytes
            }
            if (attempt >= maxAttempts || !isActive || (!supportsRange && byteCounter.get() > 0L)) {
                throw e
            }
            if (NetworkMonitor.isTransientNetworkError(e)) {
                if (!NetworkMonitor.currentSnapshot(appContext).isConnected) {
                    updateInMemoryTask(task.id) { current ->
                        if (current.status == DownloadStatus.DOWNLOADING) {
                            current.copy(errorMessage = "Waiting for connection…")
                        } else current
                    }
                    NetworkMonitor.awaitConnectivity(45_000L)
                }
                delay(NetworkMonitor.computeBackoffWithJitterMs(attempt, baseMs = 900L, maxMs = 16_000L))
            } else {
                delay(NetworkMonitor.computeBackoffWithJitterMs(attempt, baseMs = 800L, maxMs = 8_000L))
            }
            attempt++
        }
    }
}

private suspend fun DownloadManagerCore.executeSingleStreamOnce(
    task: DownloadTask,
    stagingFile: File,
    totalBytes: Long,
    supportsRange: Boolean,
    byteCounter: AtomicLong,
    persistTaskDownloadedBytes: Boolean = true,
    persistSegmentRecords: Boolean = true
) = withContext(Dispatchers.IO) {
    var resumeOffset = if (supportsRange && stagingFile.exists()) {
        min(byteCounter.get(), stagingFile.length()).coerceAtLeast(0L)
    } else {
        0L
    }
    if (totalBytes > 0L && resumeOffset >= totalBytes) {
        resumeOffset = totalBytes
        byteCounter.set(totalBytes)
        return@withContext
    }

    byteCounter.set(resumeOffset)

    val dao = downloadDao
    val singleCounter = if (persistSegmentRecords && totalBytes > 0L) {
        val segEntity = DownloadSegmentEntity(
            taskId = task.id,
            segmentIndex = 0,
            startByte = 0L,
            endByte = totalBytes - 1L,
            downloadedBytes = resumeOffset,
            isCompleted = false
        )
        dao?.replaceSegmentsForTask(task.id, listOf(segEntity))
        val c = AtomicLong(resumeOffset)
        activeSegmentTracks[task.id] = listOf(
            LiveSegmentTrack(
                segmentIndex = 0,
                workerSlot = 0,
                startByte = 0L,
                endByte = totalBytes - 1L,
                counter = c
            )
        )
        flushSegmentSnapshotsToState(task.id)
        c
    } else {
        null
    }

    val maxSliceBytes = when {
        !supportsRange || totalBytes <= 0L -> Long.MAX_VALUE
        isThrottledMediaCdnHost(task.url) -> 2L * 1024L * 1024L
        else -> 8L * 1024L * 1024L
    }
    var currentOffset = resumeOffset
    var bytesSinceSync = 0L

    var lastSingleDbSyncMs = System.currentTimeMillis()
    val extraHeaders = decodeCustomHeadersMap(task.customHeadersJson)
    val isSinglePriorityMode = UserPreferencesManager.bandwidthPriorityMode.value
    val singleBuffer = ByteArray(if (isSinglePriorityMode) 512 * 1024 else 256 * 1024)
    try {
        RandomAccessFile(stagingFile, "rw").use { raf ->
            while (isActive && (totalBytes <= 0L || currentOffset < totalBytes)) {
                val sliceEnd = if (totalBytes > 0L && supportsRange) {
                    if (maxSliceBytes == Long.MAX_VALUE) {
                        totalBytes - 1L
                    } else {
                        min(totalBytes - 1L, currentOffset + maxSliceBytes - 1L)
                    }
                } else {
                    -1L
                }
                val rangeHeaderValue = when {
                    supportsRange && sliceEnd >= currentOffset -> "bytes=$currentOffset-$sliceEnd"
                    currentOffset > 0L -> "bytes=$currentOffset-"
                    else -> null
                }

                var connection: HttpURLConnection? = null
                var receivedFull200 = false
                try {
                    connection = NetworkConnectionFactory.openFollowingRedirects(
                        rawUrl = task.url,
                        method = "GET",
                        rangeHeader = rangeHeaderValue,
                        cookies = task.cookies,
                        userAgent = task.userAgent,
                        refererUrl = task.refererUrl,
                        readTimeoutMs = 20_000,
                        extraHeaders = extraHeaders,
                        redirectCache = if (rangeHeaderValue != null) {
                            NetworkConnectionFactory.RedirectCache.USE
                        } else {
                            NetworkConnectionFactory.RedirectCache.OFF
                        },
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
                            message = "HTTP $responseCode while downloading"
                        )
                    }
                    if (responseCode !in 200..299) {
                        throw IllegalStateException("HTTP $responseCode while downloading")
                    }

                    val isPartialResponse = responseCode == HttpURLConnection.HTTP_PARTIAL
                    val body = BufferedInputStream(connection.inputStream)
                    // The middle of a file doesn't show what it is, but its beginning was checked before.
                    val isBeginning = !isPartialResponse || currentOffset == 0L
                    if (isBeginning && PageCheck.saysPage(connection.contentType) &&
                        !isWebPageName(stagingFile.name.removeSuffix(".part")) &&
                        PageCheck.isPage(
                            url = NetworkConnectionFactory.finalUrlOf(connection) ?: task.url,
                            contentType = connection.contentType,
                            contentEncoding = connection.contentEncoding,
                            fileName = MdmFileUtils.parseContentDispositionFileName(connection.getHeaderField("Content-Disposition")),
                            head = PageCheck.peek(body)
                        )
                    ) {
                        throw IllegalStateException("Server returned HTML webpage instead of file")
                    }

                    if (isPartialResponse) {
                        val crHeader = connection.getHeaderField("Content-Range")?.trim()
                        if (!crHeader.isNullOrBlank()) {
                            val crStart = crHeader.removePrefix("bytes ").substringBefore("-").trim().toLongOrNull()
                            if (crStart != null && crStart != currentOffset) {
                                throw IOException("Server Content-Range offset mismatch ($crStart != $currentOffset)")
                            }
                            checkRemoteTotalUnchanged(crHeader, totalBytes)
                        }
                    }
                    if (!isPartialResponse) {
                        receivedFull200 = true
                        if (currentOffset > 0L) {
                            currentOffset = 0L
                            byteCounter.set(0L)
                            singleCounter?.set(0L)
                        }
                        // A reserved file is simply rewritten from offset 0; truncating it would
                        // hand the reservation back.
                        if (raf.length() > 0L && !FilePreallocator.isReserved(stagingFile, totalBytes)) {
                            raf.setLength(0L)
                        }
                    }

                    raf.seek(currentOffset)
                    body.use { input ->
                        var bytesRead: Int
                        while (isActive) {
                            val globalCap = globalTokenBucket.getRateKbps()
                            val taskCap = taskTokenBuckets[task.id]?.getRateKbps() ?: 0
                            val effectiveCap = when {
                                globalCap > 0 && taskCap > 0 -> min(globalCap, taskCap)
                                globalCap > 0 -> globalCap
                                else -> taskCap
                            }
                            val maxAllowed = if (!receivedFull200 && sliceEnd >= currentOffset) {
                                (sliceEnd - currentOffset + 1L).coerceAtMost(singleBuffer.size.toLong())
                            } else {
                                singleBuffer.size.toLong()
                            }
                            val toRead = if (effectiveCap > 0) {
                                // Never more than what is left: the last piece can be smaller than 2 KB.
                                ((effectiveCap.toLong() * 1024L) / 16L)
                                    .coerceAtLeast(2048L)
                                    .coerceAtMost(maxAllowed)
                                    .toInt()
                            } else {
                                maxAllowed.toInt()
                            }
                            if (toRead <= 0) break
                            bytesRead = input.read(singleBuffer, 0, toRead)
                            if (bytesRead == -1) break
                            raf.write(singleBuffer, 0, bytesRead)
                            currentOffset += bytesRead
                            val updatedTotal = byteCounter.addAndGet(bytesRead.toLong())
                            singleCounter?.set(updatedTotal)
                            bytesSinceSync += bytesRead
                            offlineRetryCountsByTaskId.remove(task.id)
                            trackTransferredBytes(task.id, bytesRead.toLong())

                            TokenBucketLimiter.consumePair(
                                bytes = bytesRead,
                                primary = globalTokenBucket,
                                secondary = taskTokenBuckets[task.id]
                            )

                            val nowMs = System.currentTimeMillis()
                            if (bytesSinceSync >= DB_SEGMENT_SYNC_MIN_BYTES ||
                                (bytesSinceSync >= 256 * 1024L && (nowMs - lastSingleDbSyncMs) >= DB_SEGMENT_SYNC_INTERVAL_MS)
                            ) {
                                bytesSinceSync = 0L
                                lastSingleDbSyncMs = nowMs
                                if (persistTaskDownloadedBytes) {
                                    dao?.updateTaskDownloadedBytes(task.id, updatedTotal)
                                }
                                if (persistSegmentRecords && totalBytes > 0L) {
                                    dao?.updateSegmentProgress(task.id, 0, updatedTotal, updatedTotal >= totalBytes)
                                }
                            }
                        }
                    }

                    if (receivedFull200 || totalBytes <= 0L) {
                        break
                    }
                    if (currentOffset <= sliceEnd && isActive) {
                        throw IllegalStateException("Stream slice ended early ($currentOffset/${sliceEnd + 1})")
                    }
                } finally {
                    NetworkConnectionFactory.unregisterTaskConnection(task.id, connection)
                    connection?.disconnect()
                }
            }
        }
    } finally {
        val latest = byteCounter.get()
        withContext(NonCancellable) {
            if (persistTaskDownloadedBytes) {
                dao?.updateTaskDownloadedBytes(task.id, latest)
            }
            if (persistSegmentRecords && totalBytes > 0L) {
                dao?.updateSegmentProgress(task.id, 0, latest, latest >= totalBytes)
            }
        }
    }
}
