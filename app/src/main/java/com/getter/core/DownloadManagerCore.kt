@file:OptIn(kotlinx.coroutines.FlowPreview::class)

package com.getter.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import com.getter.data.AppDatabase
import com.getter.data.DownloadDao
import com.getter.data.DownloadSegmentEntity
import com.getter.data.DownloadTaskEntity
import com.getter.service.DownloadForegroundService
import com.getter.service.ForegroundServiceLauncher
import com.getter.torrent.TorrentFileHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.UnknownHostException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException
import com.getter.media.MediaDownloadMode
import com.getter.media.MediaDownloadRequest
import com.getter.media.MediaDownloader
import com.getter.media.MediaExtractor
import com.getter.media.MediaHttp
import com.getter.media.MediaJob
import com.getter.media.MediaFailure
import com.getter.media.MediaLinkExpiredException
import com.getter.media.MediaSniffer
import com.getter.media.MediaPreferences
import com.getter.media.MediaSourceRef
import com.getter.media.MediaTransferHost
import kotlin.math.max
import kotlin.math.min

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    MERGING,
    PAUSED,
    COMPLETED,
    FAILED,
    NEEDS_REFRESH;

    companion object {
        fun fromName(raw: String?): DownloadStatus {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PAUSED
        }
    }
}

class ExpiredDownloadUrlException(
    val httpCode: Int,
    override val message: String
) : Exception(message)

data class SegmentSnapshot(
    val taskId: String,
    val segmentIndex: Int,
    val startByte: Long,
    val endByte: Long,
    val downloadedBytes: Long,
    val isCompleted: Boolean,
    val workerSlot: Int = segmentIndex
) {
    val capacityBytes: Long
        get() = (endByte - startByte + 1L).coerceAtLeast(1L)

    val progressFraction: Float
        get() = (downloadedBytes.toFloat() / capacityBytes.toFloat()).coerceIn(0f, 1f)
}

data class PreFlightProbeResult(
    val url: String,
    val resolvedFileName: String,
    val fileExtension: String,
    val mimeType: String,
    val suggestedCategory: DownloadCategory,
    val contentLength: Long,
    val supportsRanges: Boolean,
    val latencyMs: Long,
    val responseCode: Int,
    val detectedCdn: String?,
    val httpStatusLine: String?,
    val rawResponseHeaders: String,
    val eTag: String?,
    val isHtmlWarning: Boolean,
    val debridProvider: String? = null
)

enum class DuplicateMatchType {
    SAME_URL,
    SAME_FILE_NAME,
    FILE_ON_DISK
}

data class DuplicateMatch(
    val matchType: DuplicateMatchType,
    val matchedTask: DownloadTask? = null,
    val matchedFilePath: String? = null,
    val matchedFileName: String
)

data class DownloadTask(
    val id: String,
    val title: String,
    val url: String,
    val refererUrl: String? = null,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val speedBytesPerSec: Long,
    val activeThreads: Int,
    val status: DownloadStatus,
    val category: DownloadCategory,
    val mimeType: String,
    val destinationPath: String,
    val cookies: String? = null,
    val userAgent: String? = null,
    val requestedThreads: Int = 8,
    val supportsRanges: Boolean = false,
    val speedLimitKbps: Int = 0,
    val errorCode: Int? = null,
    val errorMessage: String? = null,
    val serverLatencyMs: Long = -1L,
    val detectedCdn: String? = null,
    val httpStatusLine: String? = null,
    val rawResponseHeaders: String? = null,
    val serverETag: String? = null,
    val companionAudioUrl: String? = null,
    val mergeContainer: String? = null,
    val extractorSourceUrl: String? = null,
    val downloadMode: String? = null,
    val thumbnailUrl: String? = null,
    val destinationTreeUri: String? = null,
    val scheduledStartTime: Long? = null,
    val customHeadersJson: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val priority: TransferPriority = TransferPriority.NORMAL
) {
    val progressPercent: Int
        get() = if (totalBytes > 0L) {
            ((downloadedBytes.toDouble() / totalBytes.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else {
            0
        }

    val remainingSeconds: Long
        get() = if (speedBytesPerSec > 0L && totalBytes > downloadedBytes) {
            (totalBytes - downloadedBytes) / speedBytesPerSec
        } else {
            -1L
        }
}

private data class RuntimeTaskOverlay(
    val statusOverride: DownloadStatus? = null,
    val speedBytesPerSec: Long = 0L,
    val activeThreads: Int = 0,
    val liveDownloadedBytes: Long? = null
)

private data class LiveSegmentTrack(
    val segmentIndex: Int,
    val workerSlot: Int,
    val startByte: Long,
    val endByte: Long,
    val counter: AtomicLong
)

data class DirectStreamPrepState(
    val taskId: String,
    val fileName: String,
    val statusText: String
)

private enum class AutoPauseReason {
    OFFLINE,
    WIFI_ONLY,
    METERED_DATA,
    DAILY_CAP,
    TASK_CAP
}

private class DataLimitPausedException(
    val reason: AutoPauseReason,
    val reasonMessage: String
) : Exception(reasonMessage)

object DownloadManagerCore {

    const val DEFERRED_QUEUE_MESSAGE = "Queued · Waiting to start"
    private const val MAX_AUTO_LINK_REFRESH_ATTEMPTS = 2
    private const val DB_SEGMENT_SYNC_INTERVAL_MS = 1_500L
    private const val DB_SEGMENT_SYNC_MIN_BYTES = 2L * 1024L * 1024L

    private val unhandledCoroutineErrorHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            android.util.Log.e("GetterCore", "Uncaught coroutine error", throwable)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + unhandledCoroutineErrorHandler)
    private val queueMutex = Mutex()

    private val _activeDownloads = MutableStateFlow<List<DownloadTask>>(emptyList())
    val activeDownloads: StateFlow<List<DownloadTask>> = _activeDownloads.asStateFlow()

    private val _liveSegments = MutableStateFlow<Map<String, List<SegmentSnapshot>>>(emptyMap())
    val liveSegments: StateFlow<Map<String, List<SegmentSnapshot>>> = _liveSegments.asStateFlow()

    private val _refreshingTaskId = MutableStateFlow<String?>(null)
    val refreshingTaskId: StateFlow<String?> = _refreshingTaskId.asStateFlow()

    private val _scheduleBannerText = MutableStateFlow<String?>(null)
    val scheduleBannerText: StateFlow<String?> = _scheduleBannerText.asStateFlow()

    private val _directStreamPrepState = MutableStateFlow<DirectStreamPrepState?>(null)
    val directStreamPrepState: StateFlow<DirectStreamPrepState?> = _directStreamPrepState.asStateFlow()

    @Volatile
    private var activeDirectStreamPrepJob: Job? = null

    val networkState: StateFlow<NetworkSnapshot>
        get() = NetworkMonitor.networkState

    private val runningJobs = ConcurrentHashMap<String, Job>()
    private val taskByteCounters = ConcurrentHashMap<String, AtomicLong>()
    private val runtimeOverlays = ConcurrentHashMap<String, RuntimeTaskOverlay>()
    private val hasExplicitTitle = ConcurrentHashMap<String, Boolean>()
    private val activeSegmentTracks = ConcurrentHashMap<String, List<LiveSegmentTrack>>()
    private val activeAudioSegmentTracks = ConcurrentHashMap<String, List<LiveSegmentTrack>>()
    private val autoResumeReasons = ConcurrentHashMap<String, AutoPauseReason>()
    private val bypassDataLimitsTaskIds = ConcurrentHashMap.newKeySet<String>()
    private val autoRefreshAttemptsByTaskId = ConcurrentHashMap<String, Int>()
    private val mediaWorkSwept = java.util.concurrent.atomic.AtomicBoolean(false)
    /** True once the saved downloads list has been read, so [activeDownloads] is complete. */
    @Volatile
    var tasksLoaded = false
        private set
    private val offlineRetryCountsByTaskId = ConcurrentHashMap<String, Int>()
    private val taskCellularUsedBytes = ConcurrentHashMap<String, AtomicLong>()
    private val transientStageMessages = ConcurrentHashMap<String, String>()
    private val writableDirCache = ConcurrentHashMap<String, Pair<Long, Boolean>>()
    private val taskControlEpochs = ConcurrentHashMap<String, AtomicLong>()
    private val terminatingJobs = ConcurrentHashMap<String, Job>()
    private data class StreamPlayheadHint(val byteOffset: Long, val updatedAtMs: Long)
    private val activeStreamPlayheads = ConcurrentHashMap<String, StreamPlayheadHint>()
    /** Tasks whose segment workers are running and will be steered toward a streaming playhead. */
    private val streamSteerableTasks: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private const val STREAM_PLAYHEAD_TTL_MS = 20_000L
    private const val MAX_OFFLINE_AUTO_RETRIES = 5
    /** Whole words only: "age" / "bot" must not match "page", "storage", "both"… */
    private val BLOCKED_WORDS = Regex("""\b(age|age-restricted|bot|captcha)\b""")
    // Progress after which a part's / stream's consecutive-failure budget starts over
    private const val RETRY_BUDGET_REFUND_BYTES = 1L * 1024L * 1024L

    private fun currentTaskEpoch(taskId: String): Long =
        taskControlEpochs[taskId]?.get() ?: 0L

    private fun bumpTaskEpoch(taskId: String): Long =
        taskControlEpochs.computeIfAbsent(taskId) { AtomicLong(0L) }.incrementAndGet()

    private val globalTokenBucket = TokenBucketLimiter(0)
    private val taskTokenBuckets = ConcurrentHashMap<String, TokenBucketLimiter>()
    /** The user's own per-download limit (KB/s); the task bucket runs at the lower of this and the fair share */
    private val userTaskLimitKbps = ConcurrentHashMap<String, Int>()
    /** Fair share (KB/s) per running download while two or more run at once, by priority weight */
    private val fairShareKbps = ConcurrentHashMap<String, Int>()
    private val fairShareAllocator = FairShareAllocator()

    private val initialized = AtomicBoolean(false)
    private val initRecoveryDeferred = CompletableDeferred<Unit>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var downloadDao: DownloadDao? = null

    suspend fun awaitInitialized() {
        initRecoveryDeferred.await()
    }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        UserPreferencesManager.init(appCtx)
        NetworkMonitor.init(appCtx)
        refreshDynamicRateLimits()
        refreshSchedulerState()

        if (initialized.get()) return
        synchronized(this) {
            if (initialized.get()) return
            val db = AppDatabase.getInstance(appCtx)
            val dao = db.downloadDao()
            downloadDao = dao
            DownloadScheduler.syncScheduleAlarms(appCtx)
            initialized.set(true)

            scope.launch {
                // Crash / Reboot Recovery: transition interrupted active/queued tasks to PAUSED
                try {
                    dao.recoverInterruptedDownloadsToPaused()
                } finally {
                    initRecoveryDeferred.complete(Unit)
                }

                // Live network transition observer (Wi-Fi <-> Mobile Data / dead zones / reconnects)
                launch {
                    var lastGen = -1L
                    NetworkMonitor.networkState.collectLatest { snap ->
                        if (lastGen != -1L && snap.networkGeneration != lastGen) {
                            DnsOverHttpsResolver.clearCache()
                            if (snap.isConnected) {
                                // The default network changed (Wi-Fi <-> mobile, VPN, new Wi-Fi). Open sockets stay
                                // bound to the old one and would stall until their read timeout (15-20 s). Drop
                                // them so every part reconnects over the new network right away; the retry loops
                                // resume each part from its saved offset.
                                runningJobs.keys.toList().forEach { id ->
                                    NetworkConnectionFactory.cancelTaskConnections(id)
                                }
                            }
                        }
                        lastGen = snap.networkGeneration
                        refreshDynamicRateLimits()
                        refreshSchedulerState()
                        enforceNetworkAndDataPolicy()
                    }
                }

                launch {
                    // Every segment write re-emits the whole table, and each emission regroups the segments of
                    // *all* tasks. Sampling once per second keeps the per-segment map fresh enough for the UI
                    // while removing that O(all segments) work from the hot download path.
                    dao.observeAllSegments().sample(1_000L).collectLatest { entities ->
                        val grouped = entities.groupBy { it.taskId }.mapValues { (taskId, segList) ->
                            segList.map { seg ->
                                SegmentSnapshot(
                                    taskId = taskId,
                                    segmentIndex = seg.segmentIndex,
                                    startByte = seg.startByte,
                                    endByte = seg.endByte,
                                    downloadedBytes = seg.downloadedBytes,
                                    isCompleted = seg.isCompleted
                                )
                            }
                        }
                        _liveSegments.update { current ->
                            val merged = HashMap<String, List<SegmentSnapshot>>(grouped.size + activeSegmentTracks.size)
                            for ((tid, segs) in grouped) {
                                if (!activeSegmentTracks.containsKey(tid)) {
                                    merged[tid] = segs
                                } else {
                                    current[tid]?.let { merged[tid] = it } ?: run { merged[tid] = segs }
                                }
                            }
                            for ((tid, segs) in current) {
                                if (activeSegmentTracks.containsKey(tid) && !merged.containsKey(tid)) {
                                    merged[tid] = segs
                                }
                            }
                            merged
                        }
                    }
                }

                // Fair bandwidth sharing between running downloads (by priority)
                launch { runFairShareLoop() }

                // Background watcher for Night Scheduler, Free Night Data boundaries & daily cellular usage rollover
                launch {
                    var wasEnabled = UserPreferencesManager.schedulerEnabled.value
                    var wasInWindow = wasEnabled && DownloadScheduler.isWithinScheduleWindow(
                        UserPreferencesManager.schedulerStartMinute.value,
                        UserPreferencesManager.schedulerEndMinute.value
                    )
                    var wasInFreeNight = UserPreferencesManager.isInFreeNightDataWindow()
                    while (isActive) {
                        delay(15_000L)
                        val beforeDailyUsed = UserPreferencesManager.dailyCellularUsedBytes.value
                        val afterDailyUsed = UserPreferencesManager.checkAndRolloverDailyCellularUsageIfNeeded()
                        val rolledOver = beforeDailyUsed > 0L && afterDailyUsed == 0L
                        UserPreferencesManager.flushDailyCellularUsage()
                        refreshDynamicRateLimits()
                        refreshSchedulerState()

                        val nowFreeNight = UserPreferencesManager.isInFreeNightDataWindow()
                        if (rolledOver || nowFreeNight != wasInFreeNight) {
                            wasInFreeNight = nowFreeNight
                            enforceNetworkAndDataPolicy()
                        }

                        val enabled = UserPreferencesManager.schedulerEnabled.value
                        if (enabled) {
                            val inNow = DownloadScheduler.isWithinScheduleWindow(
                                UserPreferencesManager.schedulerStartMinute.value,
                                UserPreferencesManager.schedulerEndMinute.value
                            )
                            if (wasEnabled) {
                                if (!wasInWindow && inNow) {
                                    resumeScheduledQueue()
                                } else if (wasInWindow && !inNow) {
                                    pauseAllForSchedule()
                                }
                            }
                            wasInWindow = inNow
                        } else {
                            wasInWindow = false
                        }
                        wasEnabled = enabled
                    }
                }

                dao.observeAllTasks().collectLatest { entities ->
                    if (mediaWorkSwept.compareAndSet(false, true)) {
                        val ctx = appContext
                        val keep = entities.map { it.id }.toSet()
                        if (ctx != null) scope.launch(Dispatchers.IO) {
                            delay(15_000L)
                            MediaDownloader.sweepOrphans(ctx, keep + _activeDownloads.value.map { it.id })
                            StorageCleaner.dropOldUpdateFiles(ctx)
                        }
                    }
                    val mapped = entities.map { entity ->
                        if ((userTaskLimitKbps[entity.id] ?: 0) != entity.speedLimitKbps.coerceAtLeast(0)) {
                            setUserTaskLimit(entity.id, entity.speedLimitKbps)
                        }

                        val overlay = runtimeOverlays[entity.id]
                        val dbStatus = DownloadStatus.fromName(entity.status)
                        val effectiveStatus = overlay?.statusOverride ?: dbStatus
                        val liveBytes = if (effectiveStatus == DownloadStatus.DOWNLOADING) {
                            overlay?.liveDownloadedBytes
                                ?: taskByteCounters[entity.id]?.get()
                                ?: entity.downloadedBytes
                        } else {
                            entity.downloadedBytes
                        }

                        DownloadTask(
                            id = entity.id,
                            title = entity.title,
                            url = entity.url,
                            refererUrl = entity.refererUrl,
                            totalBytes = entity.totalBytes,
                            downloadedBytes = if (entity.totalBytes > 0L) {
                                max(entity.downloadedBytes, liveBytes).coerceAtMost(entity.totalBytes)
                            } else {
                                max(entity.downloadedBytes, liveBytes)
                            },
                            speedBytesPerSec = if (effectiveStatus == DownloadStatus.DOWNLOADING) {
                                overlay?.speedBytesPerSec ?: 0L
                            } else {
                                0L
                            },
                            activeThreads = if (effectiveStatus == DownloadStatus.DOWNLOADING) {
                                overlay?.activeThreads ?: entity.requestedThreads
                            } else {
                                0
                            },
                            status = effectiveStatus,
                            category = DownloadCategory.fromName(entity.category),
                            mimeType = entity.mimeType,
                            destinationPath = entity.destinationPath,
                            cookies = entity.cookies,
                            userAgent = entity.userAgent,
                            requestedThreads = entity.requestedThreads,
                            supportsRanges = entity.supportsRanges,
                            speedLimitKbps = entity.speedLimitKbps,
                            errorCode = entity.errorCode,
                            errorMessage = transientStageMessages[entity.id] ?: entity.errorMessage,
                            serverLatencyMs = entity.serverLatencyMs,
                            detectedCdn = entity.detectedCdn,
                            httpStatusLine = entity.httpStatusLine,
                            rawResponseHeaders = entity.rawResponseHeaders,
                            serverETag = entity.serverETag,
                            companionAudioUrl = entity.companionAudioUrl,
                            mergeContainer = entity.mergeContainer,
                            extractorSourceUrl = entity.extractorSourceUrl,
                            downloadMode = entity.downloadMode,
                            thumbnailUrl = entity.thumbnailUrl,
                            destinationTreeUri = entity.destinationTreeUri,
                            scheduledStartTime = entity.scheduledStartTime,
                            customHeadersJson = entity.customHeadersJson,
                            createdAt = entity.createdAt,
                            priority = TransferPriority.fromCode(entity.priority)
                        )
                    }
                    _activeDownloads.value = mapped
                    tasksLoaded = true
                }
            }
        }
    }

    fun observeSegments(taskId: String): Flow<List<DownloadSegmentEntity>> {
        return downloadDao?.observeSegmentsForTask(taskId) ?: emptyFlow()
    }

    fun setPendingRefreshTask(taskId: String?) {
        _refreshingTaskId.value = taskId
    }

    fun getTaskById(taskId: String): DownloadTask? {
        return _activeDownloads.value.firstOrNull { it.id == taskId }
    }

    suspend fun probeForPreFlight(
        url: String,
        cookies: String? = null,
        userAgent: String? = null,
        refererUrl: String? = null,
        fallbackName: String? = null
    ): Result<PreFlightProbeResult> = withContext(Dispatchers.IO) {
        runCatching {
            val debridAttempt = DebridClient.unrestrictIfApplicable(url)
            if (debridAttempt.isFailure && DebridClient.isSupportedDebridHost(url) && DebridClient.hasAnyConfiguredKey()) {
                throw debridAttempt.exceptionOrNull() ?: IllegalStateException("Debrid unlock failed")
            }
            val debridResult = debridAttempt.getOrNull()
            val effectiveUrl = debridResult?.directUrl ?: url
            val effectiveCookies = if (debridResult != null) null else cookies

            val probe = probeRemoteResource(
                url = effectiveUrl,
                cookies = effectiveCookies,
                userAgent = userAgent,
                refererUrl = if (debridResult != null) null else refererUrl
            )
            val resolvedName = resolveCleanFileName(
                url = effectiveUrl,
                customTitle = probe.dispositionFileName?.takeIf { it.isNotBlank() }
                    ?: debridResult?.fileName?.takeIf { it.isNotBlank() }
                    ?: fallbackName
            )
            val rawMime = probe.mimeType?.takeIf { it.isNotBlank() } ?: inferMimeType(resolvedName, effectiveUrl)
            val isHtml = rawMime.startsWith("text/html", ignoreCase = true) &&
                !resolvedName.endsWith(".html", ignoreCase = true) &&
                !resolvedName.endsWith(".htm", ignoreCase = true)
            val ext = resolvedName.substringAfterLast('.', "").uppercase(Locale.ROOT)
                .ifBlank { MdmFileUtils.extractMatchedMdmExtension(effectiveUrl)?.uppercase(Locale.ROOT) ?: "FILE" }
            val suggestedCat = MdmFileUtils.classifyCategory(resolvedName, effectiveUrl, rawMime)
            val resolvedLength = if (probe.contentLength > 0L) {
                probe.contentLength
            } else {
                debridResult?.fileSize ?: -1L
            }

            PreFlightProbeResult(
                url = effectiveUrl,
                resolvedFileName = resolvedName,
                fileExtension = ext,
                mimeType = rawMime,
                suggestedCategory = suggestedCat,
                contentLength = resolvedLength,
                supportsRanges = probe.supportsRanges,
                latencyMs = probe.latencyMs,
                responseCode = probe.responseCode,
                detectedCdn = probe.detectedCdn,
                httpStatusLine = probe.httpStatusLine,
                rawResponseHeaders = probe.rawHeaders,
                eTag = probe.eTag,
                isHtmlWarning = isHtml,
                debridProvider = debridResult?.providerName
            )
        }
    }

    fun tryRefreshOrMatchExpiredTask(
        explicitTaskId: String?,
        capturedFileName: String,
        newUrl: String,
        refererUrl: String?,
        cookies: String?,
        userAgent: String?
    ): Boolean {
        val currentList = _activeDownloads.value
        val candidateTask = when {
            !explicitTaskId.isNullOrBlank() -> currentList.firstOrNull { it.id == explicitTaskId }
            else -> {
                val cleanCaptured = resolveCleanFileName(newUrl, capturedFileName)
                currentList.firstOrNull {
                    (it.status == DownloadStatus.NEEDS_REFRESH || it.status == DownloadStatus.FAILED || it.status == DownloadStatus.PAUSED) &&
                        (it.title.equals(cleanCaptured, ignoreCase = true) ||
                            it.title.substringBeforeLast(".").equals(cleanCaptured.substringBeforeLast("."), ignoreCase = true))
                }
            }
        } ?: return false

        _refreshingTaskId.value = null
        refreshTaskDownloadUrl(
            taskId = candidateTask.id,
            newUrl = newUrl,
            refererUrl = refererUrl ?: candidateTask.refererUrl,
            cookies = cookies,
            userAgent = userAgent
        )
        return true
    }

    fun refreshTaskDownloadUrl(
        taskId: String,
        newUrl: String,
        refererUrl: String? = null,
        cookies: String? = null,
        userAgent: String? = null
    ) {
        runningJobs.remove(taskId)?.cancel()
        runtimeOverlays[taskId] = RuntimeTaskOverlay(statusOverride = DownloadStatus.QUEUED)

        scope.launch {
            val dao = downloadDao ?: return@launch
            val existing = dao.getTaskById(taskId) ?: return@launch

            val probe = runCatching {
                probeRemoteResource(
                    url = newUrl,
                    cookies = cookies ?: existing.cookies,
                    userAgent = userAgent ?: existing.userAgent,
                    refererUrl = refererUrl ?: existing.refererUrl
                )
            }.getOrNull()

            if (probe != null) {
                dao.updateTaskServerTelemetry(
                    taskId = taskId,
                    latencyMs = probe.latencyMs,
                    detectedCdn = probe.detectedCdn,
                    httpStatusLine = probe.httpStatusLine,
                    rawResponseHeaders = probe.rawHeaders,
                    serverETag = probe.eTag
                )
            }

            val sizeMatches = probe == null ||
                existing.totalBytes <= 0L ||
                probe.contentLength <= 0L ||
                existing.totalBytes == probe.contentLength

            if (!sizeMatches) {
                dao.deleteSegmentsForTask(taskId)
                dao.deleteSegmentsForTask("${taskId}_aud")
                taskByteCounters[taskId]?.set(0L)
                dao.updateTaskDownloadedBytes(taskId, 0L)
            }

            dao.updateTaskUrlForRefresh(
                taskId = taskId,
                newUrl = newUrl,
                refererUrl = refererUrl ?: existing.refererUrl,
                cookies = cookies ?: existing.cookies,
                userAgent = userAgent ?: existing.userAgent,
                status = DownloadStatus.QUEUED.name
            )
            runtimeOverlays.remove(taskId)
            pumpQueue()
        }
    }

    fun enqueueDownload(
        url: String,
        customTitle: String?,
        threads: Int = UserPreferencesManager.maxThreadsPerTask.value,
        cookies: String? = null,
        userAgent: String? = null,
        refererUrl: String? = null,
        overrideCategory: DownloadCategory? = null,
        startImmediately: Boolean = true,
        preFlight: PreFlightProbeResult? = null,
        customDirectoryPath: String? = null,
        customTreeUri: String? = null,
        thumbnailUrl: String? = null,
        context: Context? = null
    ): String {
        context?.let { init(it) }

        val taskId = UUID.randomUUID().toString()
        val sanitizedThreads = threads.coerceIn(1, 32)
        val explicitNameProvided = !customTitle.isNullOrBlank() || overrideCategory != null
        hasExplicitTitle[taskId] = explicitNameProvided

        val resolvedTitle = resolveCleanFileName(url, customTitle ?: preFlight?.resolvedFileName)
        val mimeType = preFlight?.mimeType?.takeIf { it.isNotBlank() } ?: inferMimeType(resolvedTitle, url)
        val category = overrideCategory ?: MdmFileUtils.classifyCategory(resolvedTitle, url, mimeType)
        val cleanCustomDir = customDirectoryPath?.trim()?.takeIf { it.isNotBlank() }
        val effectiveTreeUri = customTreeUri?.trim()?.takeIf { it.isNotBlank() }
            ?: if (cleanCustomDir == null) UserPreferencesManager.downloadDirectoryTreeUri.value else null
        val destinationFile = resolveDestinationFile(
            cleanFileName = resolvedTitle,
            category = category,
            customDirectoryPath = cleanCustomDir,
            useCategorySubfolder = cleanCustomDir == null
        )
        val now = System.currentTimeMillis()
        val initialStatus = if (startImmediately) DownloadStatus.QUEUED else DownloadStatus.PAUSED
        val initialMessage = if (startImmediately) null else DEFERRED_QUEUE_MESSAGE

        val initialTask = DownloadTask(
            id = taskId,
            title = destinationFile.name,
            url = url,
            refererUrl = refererUrl,
            totalBytes = preFlight?.contentLength ?: -1L,
            downloadedBytes = 0L,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            status = initialStatus,
            category = category,
            mimeType = mimeType,
            destinationPath = destinationFile.absolutePath,
            cookies = cookies,
            userAgent = userAgent,
            requestedThreads = sanitizedThreads,
            supportsRanges = preFlight?.supportsRanges ?: false,
            errorCode = null,
            errorMessage = initialMessage,
            serverLatencyMs = preFlight?.latencyMs ?: -1L,
            detectedCdn = preFlight?.detectedCdn,
            httpStatusLine = preFlight?.httpStatusLine,
            rawResponseHeaders = preFlight?.rawResponseHeaders,
            serverETag = preFlight?.eTag,
            thumbnailUrl = thumbnailUrl?.takeIf { it.isNotBlank() },
            destinationTreeUri = effectiveTreeUri,
            createdAt = now
        )

        taskByteCounters[taskId] = AtomicLong(0L)
        runtimeOverlays[taskId] = RuntimeTaskOverlay(
            statusOverride = initialStatus,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            liveDownloadedBytes = 0L
        )
        _activeDownloads.update { current -> listOf(initialTask) + current }

        scope.launch {
            awaitInitialized()
            downloadDao?.upsertTask(initialTask.toEntity(now))
            runtimeOverlays.remove(taskId)
            if (startImmediately) {
                pumpQueue()
            } else {
                notifyServiceStateChanged()
            }
        }

        return taskId
    }

    private fun encodeCustomHeadersJson(headers: Map<String, String>): String? {
        val filtered = headers.filter { (k, v) ->
            val lower = k.trim().lowercase(Locale.ROOT)
            lower.isNotBlank() && v.isNotBlank() &&
                lower !in setOf("cookie", "user-agent", "referer", "host", "connection", "content-length", "range", "accept-encoding")
        }
        if (filtered.isEmpty()) return null
        return runCatching {
            val obj = org.json.JSONObject()
            filtered.forEach { (k, v) -> obj.put(k, v) }
            obj.toString()
        }.getOrNull()
    }

    private fun decodeCustomHeadersMap(rawJson: String?): Map<String, String> {
        if (rawJson.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = org.json.JSONObject(rawJson)
            buildMap<String, String> {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val valStr = obj.optString(key, "").trim()
                    if (key.isNotBlank() && valStr.isNotBlank()) {
                        put(key, valStr)
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun enqueueBatch(
        urls: List<String>,
        overrideCategory: DownloadCategory?,
        threads: Int,
        startImmediately: Boolean,
        context: Context? = null
    ): Int {
        context?.let { init(it) }
        val cleanUrls = urls
            .map { it.trim() }
            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .distinct()
        if (cleanUrls.isEmpty()) return 0

        val sanitizedThreads = threads.coerceIn(1, 32)
        val newTasks = mutableListOf<DownloadTask>()
        val reservedPaths = HashSet<String>(cleanUrls.size)
        val baseTime = System.currentTimeMillis()
        val initialStatus = if (startImmediately) DownloadStatus.QUEUED else DownloadStatus.PAUSED

        cleanUrls.forEachIndexed { idx, rawUrl ->
            val taskId = UUID.randomUUID().toString()
            val taskTime = baseTime + idx
            hasExplicitTitle[taskId] = overrideCategory != null
            val resolvedTitle = resolveCleanFileName(rawUrl, null)
            val mimeType = inferMimeType(resolvedTitle, rawUrl)
            val category = overrideCategory ?: MdmFileUtils.classifyCategory(resolvedTitle, rawUrl, mimeType)
            val destinationFile = resolveDestinationFile(
                cleanFileName = resolvedTitle,
                category = category,
                extraReservedPaths = reservedPaths
            )
            reservedPaths.add(destinationFile.absolutePath)
            val initialMessage = if (startImmediately) null else DEFERRED_QUEUE_MESSAGE

            val task = DownloadTask(
                id = taskId,
                title = destinationFile.name,
                url = rawUrl,
                totalBytes = -1L,
                downloadedBytes = 0L,
                speedBytesPerSec = 0L,
                activeThreads = 0,
                status = initialStatus,
                category = category,
                mimeType = mimeType,
                destinationPath = destinationFile.absolutePath,
                requestedThreads = sanitizedThreads,
                supportsRanges = false,
                errorMessage = initialMessage,
                createdAt = taskTime
            )
            taskByteCounters[taskId] = AtomicLong(0L)
            runtimeOverlays[taskId] = RuntimeTaskOverlay(
                statusOverride = initialStatus,
                speedBytesPerSec = 0L,
                activeThreads = 0,
                liveDownloadedBytes = 0L
            )
            newTasks.add(task)
        }

        _activeDownloads.update { current -> newTasks.reversed() + current }

        scope.launch {
            awaitInitialized()
            newTasks.forEach { t ->
                downloadDao?.upsertTask(t.toEntity(t.createdAt))
                runtimeOverlays.remove(t.id)
            }
            if (startImmediately) {
                pumpQueue()
            } else {
                notifyServiceStateChanged()
            }
        }
        return newTasks.size
    }

    /** The global speed limit in force right now (0 = none), honouring "Mobile / metered data only". */
    fun effectiveGlobalSpeedLimitKbps(): Int {
        val configuredKbps = UserPreferencesManager.globalSpeedLimitKbps.value
        val onlyMetered = UserPreferencesManager.throttleOnlyOnMetered.value
        val ctx = appContext
        return when {
            configuredKbps <= 0 -> 0
            onlyMetered && UserPreferencesManager.isInFreeNightDataWindow() -> 0
            onlyMetered && ctx != null && !SystemFileIntegration.isConnectionMetered(ctx) -> 0
            else -> configuredKbps
        }
    }

    fun hasActiveDirectDownloads(): Boolean =
        _activeDownloads.value.any { it.status == DownloadStatus.DOWNLOADING }

    fun refreshDynamicRateLimits() {
        val effectiveKbps = effectiveGlobalSpeedLimitKbps()
        // The limit caps COMBINED bandwidth: while torrents download too, each engine gets half of it
        val torrentsActive = effectiveKbps > 0 &&
            runCatching { com.getter.torrent.TorrentEngineManager.hasActiveTorrentDownloads() }.getOrDefault(false)
        globalTokenBucket.setRateKbps(if (torrentsActive) (effectiveKbps / 2).coerceAtLeast(1) else effectiveKbps)
    }

    fun onNetworkOrPolicyChanged() {
        refreshDynamicRateLimits()
        refreshSchedulerState()
        scope.launch {
            enforceNetworkAndDataPolicy()
        }
        com.getter.torrent.TorrentEngineManager.onNetworkOrPolicyChanged()
    }

    /**
     * Whether the live-stream proxy may fetch not-yet-downloaded bytes from the network for [taskId].
     * The proxy used to bypass every data rule, so a Wi-Fi-only / capped task could still pull data over
     * cellular just by being streamed.
     */
    fun isStreamUpstreamAllowed(taskId: String): Boolean {
        val task = _activeDownloads.value.firstOrNull { it.id == taskId } ?: return true
        if (task.status == DownloadStatus.COMPLETED) return true
        return evaluateDataPolicyBlockReason(task.totalBytes, taskId) == null
    }

    /**
     * Accounts for [bytes] the stream proxy pulled upstream (they count toward the cellular usage and
     * per-task / daily caps, exactly like the downloader's own bytes) and applies the same global /
     * per-task speed limits. Blocking: called from the proxy's worker threads.
     *
     * @return `false` once a data cap has been reached; the caller must stop fetching upstream.
     */
    fun accountStreamUpstreamBytes(taskId: String, bytes: Int): Boolean {
        if (bytes <= 0) return true
        try {
            trackTransferredBytes(taskId, bytes.toLong())
        } catch (limit: DataLimitPausedException) {
            val status = _activeDownloads.value.firstOrNull { it.id == taskId }?.status
            if (status == DownloadStatus.DOWNLOADING || status == DownloadStatus.QUEUED) {
                scope.launch { autoPauseTaskForPolicy(taskId, limit.reason, limit.reasonMessage) }
            }
            return false
        }
        runCatching {
            kotlinx.coroutines.runBlocking {
                TokenBucketLimiter.consumePair(bytes, globalTokenBucket, taskTokenBuckets[taskId])
            }
        }
        return true
    }

    /** True while at least one paused task will be resumed automatically (reconnect, Wi-Fi, caps rolling over). */
    fun hasAutoResumePending(): Boolean {
        return _activeDownloads.value.any { task ->
            if (task.status != DownloadStatus.PAUSED) return@any false
            when (autoResumeReasons[task.id]) {
                null -> false
                AutoPauseReason.OFFLINE -> UserPreferencesManager.autoResumeOnReconnect.value
                else -> true
            }
        }
    }

    /**
     * Re-runs resume work that could not start while Android would not let the app run a foreground
     * service (reconnect, scheduler alarm, boot). Called once the service is foreground again, either
     * because the user tapped the "Downloads are waiting" notification or opened the app.
     */
    fun resumePendingBackgroundWork() {
        scope.launch {
            awaitInitialized()
            val inScheduleWindow = UserPreferencesManager.schedulerEnabled.value &&
                DownloadScheduler.isWithinScheduleWindow(
                    UserPreferencesManager.schedulerStartMinute.value,
                    UserPreferencesManager.schedulerEndMinute.value
                )
            if (inScheduleWindow) {
                // Also picks up torrents the schedule paused (their list is kept by the torrent engine)
                resumeScheduledQueueSuspend()
            }
            checkAndStartScheduledTasksSuspend()
            enforceNetworkAndDataPolicy()
            pumpQueue()
        }
    }

    private fun evaluateDataPolicyBlockReason(
        taskSizeBytes: Long,
        taskId: String
    ): Pair<AutoPauseReason, String>? {
        if (taskId in bypassDataLimitsTaskIds) return null
        if (!UserPreferencesManager.isAnyMobileDataLimitEnabled()) return null
        if (UserPreferencesManager.isInFreeNightDataWindow()) return null

        val snap = NetworkMonitor.currentSnapshot(appContext)
        if (!snap.isConnected) return null

        if (UserPreferencesManager.wifiOnlyDownloads.value && !snap.isWifi && !snap.isEthernet) {
            return AutoPauseReason.WIFI_ONLY to "Waiting for Wi-Fi"
        }

        if (UserPreferencesManager.pauseOnMeteredData.value && snap.isMetered) {
            return AutoPauseReason.METERED_DATA to "Paused · Metered connection"
        }

        if (snap.isCellular) {
            UserPreferencesManager.checkAndRolloverDailyCellularUsageIfNeeded()
            val dailyCapMb = UserPreferencesManager.dailyCellularCapMb.value
            if (dailyCapMb > 0) {
                val dailyCapBytes = dailyCapMb.toLong() * 1024L * 1024L
                if (UserPreferencesManager.dailyCellularUsedBytes.value >= dailyCapBytes) {
                    return AutoPauseReason.DAILY_CAP to "Daily mobile data limit reached"
                }
            }
            val taskCapMb = UserPreferencesManager.perTaskCellularCapMb.value
            if (taskCapMb > 0 && taskSizeBytes > 0L) {
                val taskCapBytes = taskCapMb.toLong() * 1024L * 1024L
                if (taskSizeBytes > taskCapBytes) {
                    return AutoPauseReason.TASK_CAP to "Waiting for Wi-Fi · File exceeds mobile limit"
                }
            }
        }

        return null
    }

    private suspend fun enforceNetworkAndDataPolicy() {
        val dao = downloadDao ?: return
        val snap = NetworkMonitor.currentSnapshot(appContext)
        val currentTasks = _activeDownloads.value

        // 1. Pause active tasks if a mobile data saver rule now blocks them
        for (task in currentTasks) {
            if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED) {
                val block = evaluateDataPolicyBlockReason(task.totalBytes, task.id)
                if (block != null) {
                    autoPauseTaskForPolicy(task.id, block.first, block.second)
                }
            }
        }

        // 2. Auto-resume tasks that were paused automatically due to signal loss or data saver rules
        var resumedAny = false
        for (task in currentTasks) {
            if (task.status != DownloadStatus.PAUSED) continue
            val reason = autoResumeReasons[task.id] ?: continue

            when (reason) {
                AutoPauseReason.OFFLINE -> {
                    if (snap.isConnected && UserPreferencesManager.autoResumeOnReconnect.value) {
                        val dataBlock = evaluateDataPolicyBlockReason(task.totalBytes, task.id)
                        if (dataBlock == null) {
                            autoResumeReasons.remove(task.id)
                            requeueTaskSilently(dao, task)
                            resumedAny = true
                        } else {
                            autoResumeReasons[task.id] = dataBlock.first
                            updateInMemoryTask(task.id) { it.copy(errorMessage = dataBlock.second) }
                            dao.updateTaskStatus(task.id, DownloadStatus.PAUSED.name, null, dataBlock.second)
                        }
                    }
                }
                AutoPauseReason.WIFI_ONLY,
                AutoPauseReason.METERED_DATA,
                AutoPauseReason.DAILY_CAP,
                AutoPauseReason.TASK_CAP -> {
                    if (snap.isConnected) {
                        val stillBlocked = evaluateDataPolicyBlockReason(task.totalBytes, task.id)
                        if (stillBlocked == null) {
                            autoResumeReasons.remove(task.id)
                            requeueTaskSilently(dao, task)
                            resumedAny = true
                        } else if (stillBlocked.first != reason) {
                            autoResumeReasons[task.id] = stillBlocked.first
                            updateInMemoryTask(task.id) { it.copy(errorMessage = stillBlocked.second) }
                            dao.updateTaskStatus(task.id, DownloadStatus.PAUSED.name, null, stillBlocked.second)
                        }
                    }
                }
            }
        }

        if (resumedAny) {
            pumpQueue()
        }
    }

    private suspend fun requeueTaskSilently(dao: DownloadDao, task: DownloadTask) {
        runtimeOverlays[task.id] = RuntimeTaskOverlay(
            statusOverride = DownloadStatus.QUEUED,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            liveDownloadedBytes = task.downloadedBytes
        )
        updateInMemoryTask(task.id) {
            it.copy(
                status = DownloadStatus.QUEUED,
                speedBytesPerSec = 0L,
                activeThreads = 0,
                errorCode = null,
                errorMessage = null
            )
        }
        dao.updateTaskStatus(
            taskId = task.id,
            status = DownloadStatus.QUEUED.name,
            errorCode = null,
            errorMessage = null
        )
        runtimeOverlays.remove(task.id)
    }

    private suspend fun autoPauseTaskForPolicy(
        id: String,
        reason: AutoPauseReason,
        reasonMessage: String
    ) {
        autoResumeReasons[id] = reason
        val frozenBytes = max(
            taskByteCounters[id]?.get() ?: 0L,
            _activeDownloads.value.firstOrNull { it.id == id }?.downloadedBytes ?: 0L
        )
        runtimeOverlays[id] = RuntimeTaskOverlay(
            statusOverride = DownloadStatus.PAUSED,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            liveDownloadedBytes = frozenBytes
        )
        flushSegmentSnapshotsToState(id)
        activeSegmentTracks.remove(id)
        runningJobs.remove(id)?.cancel()
        UserPreferencesManager.flushDailyCellularUsage()

        updateInMemoryTask(id) { current ->
            if (current.status == DownloadStatus.DOWNLOADING ||
                current.status == DownloadStatus.QUEUED ||
                current.status == DownloadStatus.MERGING
            ) {
                current.copy(
                    downloadedBytes = max(current.downloadedBytes, frozenBytes),
                    status = DownloadStatus.PAUSED,
                    speedBytesPerSec = 0L,
                    activeThreads = 0,
                    errorCode = null,
                    errorMessage = reasonMessage
                )
            } else {
                current
            }
        }

        val dao = downloadDao
        if (dao != null) {
            val existing = dao.getTaskById(id)
            if (existing != null) {
                val safeBytes = max(existing.downloadedBytes, frozenBytes)
                dao.updateTaskDownloadedBytes(id, safeBytes)
                dao.updateTaskStatus(
                    taskId = id,
                    status = DownloadStatus.PAUSED.name,
                    errorCode = null,
                    errorMessage = reasonMessage
                )
            }
        }
        runtimeOverlays.remove(id)
        notifyServiceStateChanged()
    }

    private fun trackTransferredBytes(taskId: String, deltaBytes: Long) {
        if (deltaBytes <= 0L) return
        val snap = NetworkMonitor.networkState.value
        if (!snap.isCellular) return
        if (UserPreferencesManager.isInFreeNightDataWindow()) return
        val bypass = taskId in bypassDataLimitsTaskIds
        val updatedDaily = UserPreferencesManager.recordCellularBytesTransferred(deltaBytes)
        val taskCellBytes = taskCellularUsedBytes.getOrPut(taskId) { AtomicLong(0L) }.addAndGet(deltaBytes)
        if (!bypass) {
            val taskCapMb = UserPreferencesManager.perTaskCellularCapMb.value
            if (taskCapMb > 0) {
                val taskCapBytes = taskCapMb.toLong() * 1024L * 1024L
                if (taskCellBytes >= taskCapBytes) {
                    throw DataLimitPausedException(
                        reason = AutoPauseReason.TASK_CAP,
                        reasonMessage = "Per-task mobile data limit reached"
                    )
                }
            }
            val dailyCapMb = UserPreferencesManager.dailyCellularCapMb.value
            if (dailyCapMb > 0) {
                val capBytes = dailyCapMb.toLong() * 1024L * 1024L
                if (updatedDaily >= capBytes) {
                    throw DataLimitPausedException(
                        reason = AutoPauseReason.DAILY_CAP,
                        reasonMessage = "Daily mobile data limit reached"
                    )
                }
            }
        }
    }

    private suspend fun onTaskCompletedCleanly(
        ctx: Context,
        completedTask: DownloadTask,
        finalFile: File,
        resolvedMime: String
    ) {
        autoResumeReasons.remove(completedTask.id)
        bypassDataLimitsTaskIds.remove(completedTask.id)
        autoRefreshAttemptsByTaskId.remove(completedTask.id)
        offlineRetryCountsByTaskId.remove(completedTask.id)
        taskCellularUsedBytes.remove(completedTask.id)
        transientStageMessages.remove(completedTask.id)
        UserPreferencesManager.flushDailyCellularUsage()

        if (UserPreferencesManager.nativeSafetyScanEnabled.value) {
            FileSafetyScanner.scanDownloadAsync(
                context = ctx,
                taskId = completedTask.id,
                file = finalFile,
                displayTitle = completedTask.title,
                mimeType = resolvedMime
            )
        }

        var updatedTaskForNotify = completedTask
        val treeUri = completedTask.destinationTreeUri?.takeIf { it.isNotBlank() }
        val appFallbackRoot = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)?.absolutePath
        val wasStagedInAppFallback = !appFallbackRoot.isNullOrBlank() &&
            finalFile.absolutePath.startsWith(appFallbackRoot)

        if (treeUri != null && wasStagedInAppFallback && finalFile.exists()) {
            val exportedUri = withContext(Dispatchers.IO) {
                SystemFileIntegration.exportFileToSafTree(
                    context = ctx,
                    sourceFile = finalFile,
                    treeUriString = treeUri,
                    displayName = finalFile.name,
                    mimeType = resolvedMime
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
            }
        } else if (wasStagedInAppFallback && finalFile.exists() &&
            // not when the user deliberately chose an app-private folder as the download directory
            !UserPreferencesManager.downloadDirectory.value.startsWith(appFallbackRoot.orEmpty())
        ) {
            // The configured download folder was not writable, so this file was saved in app-private
            // storage (`Android/data/com.getter/…`): hidden from most file managers on Android 11+ and
            // deleted on uninstall. Copy it into the public Download/Getter folder so the user can find it.
            val exportedUri = withContext(Dispatchers.IO) {
                SystemFileIntegration.exportFileToPublicDownloads(
                    context = ctx,
                    sourceFile = finalFile,
                    displayName = finalFile.name,
                    mimeType = resolvedMime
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
            }
        } else {
            SystemFileIntegration.scanMediaFile(ctx, finalFile, resolvedMime)
        }

        DownloadForegroundService.postCompletionNotification(ctx, updatedTaskForNotify)
    }

    fun setTaskSpeedLimit(taskId: String, kbps: Int) {
        val sanitized = kbps.coerceAtLeast(0)
        setUserTaskLimit(taskId, sanitized)
        updateInMemoryTask(taskId) { it.copy(speedLimitKbps = sanitized) }
        scope.launch {
            downloadDao?.updateTaskSpeedLimit(taskId, sanitized, System.currentTimeMillis())
        }
    }

    /** Sets the bandwidth priority of one or more downloads; takes effect within a second. */
    fun setTaskPriority(taskIds: Collection<String>, priority: TransferPriority) {
        val ids = taskIds.toList()
        if (ids.isEmpty()) return
        ids.forEach { id -> updateInMemoryTask(id) { it.copy(priority = priority) } }
        scope.launch {
            val now = System.currentTimeMillis()
            ids.forEach { id -> downloadDao?.updateTaskPriority(id, priority.code, now) }
            // A queued High download should take the next free slot
            if (priority == TransferPriority.HIGH) pumpQueue()
        }
    }

    private fun setUserTaskLimit(taskId: String, kbps: Int) {
        val sanitized = kbps.coerceAtLeast(0)
        if (sanitized > 0) userTaskLimitKbps[taskId] = sanitized else userTaskLimitKbps.remove(taskId)
        applyTaskBucketRate(taskId, keepPacing = false)
    }

    /** The task bucket enforces the lower of the user's per-download limit and the fair share. */
    private fun applyTaskBucketRate(taskId: String, keepPacing: Boolean) {
        val user = userTaskLimitKbps[taskId] ?: 0
        val share = fairShareKbps[taskId] ?: 0
        val effective = when {
            user > 0 && share > 0 -> min(user, share)
            user > 0 -> user
            else -> share
        }
        if (effective > 0) {
            taskTokenBuckets.getOrPut(taskId) { TokenBucketLimiter(effective) }.setRateKbps(effective, keepPacing)
        } else {
            taskTokenBuckets[taskId]?.setRateKbps(0)
        }
    }

    /**
     * Every 500 ms (1 s in battery saver): measures each running download, asks the allocator for weighted
     * fair shares and applies them to the per-download limiters. With one download running, no share applies.
     */
    private suspend fun runFairShareLoop() {
        val lastBytes = HashMap<String, Long>()
        var lastTickNanos = System.nanoTime()
        while (currentCoroutineContext().isActive) {
            delay(if (UserPreferencesManager.batterySaverEnabled.value) 1_000L else 500L)
            val nowNanos = System.nanoTime()
            val elapsedNanos = (nowNanos - lastTickNanos).coerceAtLeast(1L)
            lastTickNanos = nowNanos
            try {
                fairShareTick(lastBytes, elapsedNanos)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                android.util.Log.w("GetterCore", "Fair-share tick failed", t)
            }
        }
    }

    private fun fairShareTick(lastBytes: HashMap<String, Long>, elapsedNanos: Long) {
        val tasksById = _activeDownloads.value.associateBy { it.id }
        val nowMs = System.currentTimeMillis()
        val inputs = ArrayList<FairShareAllocator.Input>()
        for (id in runningJobs.keys) {
            val task = tasksById[id] ?: continue
            if (task.status != DownloadStatus.DOWNLOADING) continue
            val total = taskByteCounters[id]?.get() ?: continue
            val previous = lastBytes.put(id, total)
            val measured = if (previous == null || total < previous) {
                0L
            } else {
                ((total - previous).toDouble() * 1_000_000_000.0 / elapsedNanos.toDouble()).toLong()
            }
            // A download being played while it downloads gets twice its normal weight, so playback keeps up
            val streaming = activeStreamPlayheads[id]?.let { nowMs - it.updatedAtMs < STREAM_PLAYHEAD_TTL_MS } == true
            inputs += FairShareAllocator.Input(
                id = id,
                weight = task.priority.weight * (if (streaming) 2 else 1),
                measuredBps = measured,
                ownCapBps = (userTaskLimitKbps[id] ?: 0).toLong() * 1024L
            )
        }
        val activeIds = inputs.mapTo(HashSet()) { it.id }
        lastBytes.keys.retainAll(activeIds)

        val shares = fairShareAllocator.allocate(inputs, hardCapacityBps = globalTokenBucket.getRateKbps().toLong() * 1024L)
        for (id in fairShareKbps.keys.toList()) {
            if (!shares.containsKey(id)) {
                fairShareKbps.remove(id)
                applyTaskBucketRate(id, keepPacing = false)
            }
        }
        for ((id, bps) in shares) {
            val kbps = FairShareAllocator.toKbps(bps)
            val old = fairShareKbps[id] ?: 0
            if (FairShareAllocator.isMeaningfulChange(old, kbps)) {
                fairShareKbps[id] = kbps
                applyTaskBucketRate(id, keepPacing = old > 0)
            }
        }
    }

    fun refreshSchedulerState() {
        _scheduleBannerText.value = DownloadScheduler.describeScheduleStatus()
    }

    fun resumeScheduledQueue() {
        scope.launch {
            resumeScheduledQueueSuspend()
        }
    }

    // ---- Night Scheduler bookkeeping -------------------------------------------------------------
    // The scheduler must only resume what *it* paused (plus tasks the user explicitly parked with
    // "start later"), never downloads the user paused on purpose. The ids are persisted because the
    // stop alarm and the start alarm can be handled by different processes.

    private const val SCHEDULER_PREFS = "getter_scheduler_state"
    private const val KEY_SCHEDULER_PAUSED_IDS = "scheduler_paused_task_ids"

    @Synchronized
    private fun readSchedulerPausedIds(): Set<String> {
        val prefs = appContext?.getSharedPreferences(SCHEDULER_PREFS, Context.MODE_PRIVATE) ?: return emptySet()
        return prefs.getStringSet(KEY_SCHEDULER_PAUSED_IDS, emptySet())?.toSet().orEmpty()
    }

    @Synchronized
    private fun writeSchedulerPausedIds(ids: Set<String>) {
        val prefs = appContext?.getSharedPreferences(SCHEDULER_PREFS, Context.MODE_PRIVATE) ?: return
        prefs.edit().putStringSet(KEY_SCHEDULER_PAUSED_IDS, HashSet(ids)).apply()
    }

    private fun forgetSchedulerPausedId(id: String) {
        val current = readSchedulerPausedIds()
        if (id in current) writeSchedulerPausedIds(current - id)
    }

    suspend fun resumeScheduledQueueSuspend() {
        awaitInitialized()
        // Torrents follow the same overnight schedule (only the ones the schedule paused)
        runCatching { com.getter.torrent.TorrentEngineManager.resumeAfterSchedule() }
        val dao = downloadDao
        if (dao != null) {
            val schedulerPausedIds = readSchedulerPausedIds()
            val pausedEntities = dao.getAllTasksOnce().filter { entity ->
                entity.status == DownloadStatus.PAUSED.name && (
                    entity.id in schedulerPausedIds ||
                        // "Add without starting": the user explicitly queued it for the schedule
                        (entity.errorMessage == DEFERRED_QUEUE_MESSAGE && entity.scheduledStartTime == null)
                    )
            }
            pausedEntities.forEach { entity ->
                runtimeOverlays[entity.id] = RuntimeTaskOverlay(
                    statusOverride = DownloadStatus.QUEUED,
                    speedBytesPerSec = 0L,
                    activeThreads = 0,
                    liveDownloadedBytes = entity.downloadedBytes
                )
                updateInMemoryTask(entity.id) {
                    it.copy(
                        status = DownloadStatus.QUEUED,
                        speedBytesPerSec = 0L,
                        activeThreads = 0,
                        errorCode = null,
                        errorMessage = null
                    )
                }
                dao.updateTaskStatus(
                    taskId = entity.id,
                    status = DownloadStatus.QUEUED.name,
                    errorCode = null,
                    errorMessage = null
                )
                runtimeOverlays.remove(entity.id)
            }
            if (pausedEntities.isNotEmpty()) {
                pumpQueue()
            }
            // Keep tracking anything that could not start yet (e.g. Android blocked the background
            // service start) so it is still picked up later; forget everything that actually started.
            val stillWaiting = _activeDownloads.value
                .filter { it.id in schedulerPausedIds && it.status == DownloadStatus.QUEUED }
                .map { it.id }
                .toSet()
            writeSchedulerPausedIds(stillWaiting)
        } else {
            val schedulerPausedIds = readSchedulerPausedIds()
            val targetIds = _activeDownloads.value
                .filter { it.status == DownloadStatus.PAUSED && it.id in schedulerPausedIds }
                .map { it.id }
            targetIds.forEach { resumeDownload(it, overrideDataLimits = false) }
        }
    }

    fun pauseAllForSchedule() {
        scope.launch {
            pauseAllForScheduleSuspend()
        }
    }

    suspend fun pauseAllForScheduleSuspend() {
        awaitInitialized()
        // Remember exactly what the scheduler is about to pause so the next start resumes only those.
        val activeIds = _activeDownloads.value
            .filter {
                it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.MERGING
            }
            .map { it.id }
        if (activeIds.isNotEmpty()) {
            writeSchedulerPausedIds(readSchedulerPausedIds() + activeIds)
        }
        pauseAllActiveSuspend()
        // Torrents follow the same overnight schedule
        runCatching { com.getter.torrent.TorrentEngineManager.pauseDownloadingForSchedule() }
        val ctx = appContext ?: return
        if (DownloadForegroundService.isRunning) {
            runCatching {
                val sleepIntent = Intent(ctx, DownloadForegroundService::class.java).apply {
                    action = DownloadForegroundService.ACTION_SLEEP_STOP
                }
                ctx.startService(sleepIntent)
            }
        }
    }

    fun pauseDownload(id: String) {
        scope.launch {
            pauseDownloadSuspend(id)
        }
    }

    suspend fun pauseDownloadSuspend(id: String) {
        val pauseEpoch = bumpTaskEpoch(id)
        // Explicit user pause clears automatic resume markers so it stays paused until resumed
        autoResumeReasons.remove(id)
        offlineRetryCountsByTaskId.remove(id)
        transientStageMessages.remove(id)
        val frozenBytes = max(
            taskByteCounters[id]?.get() ?: 0L,
            _activeDownloads.value.firstOrNull { it.id == id }?.downloadedBytes ?: 0L
        )

        runtimeOverlays[id] = RuntimeTaskOverlay(
            statusOverride = DownloadStatus.PAUSED,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            liveDownloadedBytes = frozenBytes
        )
        flushSegmentSnapshotsToState(id)
        activeSegmentTracks.remove(id)
        val oldJob = runningJobs.remove(id)
        if (oldJob != null) {
            terminatingJobs[id] = oldJob
        }
        oldJob?.cancel()
        NetworkConnectionFactory.cancelTaskConnections(id)
        UserPreferencesManager.flushDailyCellularUsage()

        updateInMemoryTask(id) { current ->
            if (current.status == DownloadStatus.DOWNLOADING ||
                current.status == DownloadStatus.QUEUED ||
                current.status == DownloadStatus.MERGING
            ) {
                current.copy(
                    downloadedBytes = max(current.downloadedBytes, frozenBytes),
                    status = DownloadStatus.PAUSED,
                    speedBytesPerSec = 0L,
                    activeThreads = 0,
                    errorCode = null,
                    errorMessage = null
                )
            } else {
                current
            }
        }

        withContext(NonCancellable) {
            val dao = downloadDao
            if (dao != null && currentTaskEpoch(id) == pauseEpoch) {
                val existing = dao.getTaskById(id)
                if (existing != null && currentTaskEpoch(id) == pauseEpoch) {
                    val safeBytes = max(existing.downloadedBytes, max(taskByteCounters[id]?.get() ?: 0L, frozenBytes))
                    dao.updateTaskDownloadedBytes(id, safeBytes)
                    dao.updateTaskStatus(id, DownloadStatus.PAUSED.name)
                }
            }
            if (currentTaskEpoch(id) == pauseEpoch) {
                runtimeOverlays.remove(id)
            }
        }
        if (oldJob != null) {
            scope.launch(NonCancellable) {
                try {
                    withTimeoutOrNull(5_000L) { oldJob.join() }
                } finally {
                    terminatingJobs.remove(id, oldJob)
                    val dao = downloadDao
                    if (dao != null && currentTaskEpoch(id) == pauseEpoch) {
                        val finalFrozen = max(taskByteCounters[id]?.get() ?: 0L, frozenBytes)
                        dao.updateTaskDownloadedBytes(id, finalFrozen)
                    }
                }
            }
        }
        pumpQueue()
    }

    /**
     * @param overrideDataLimits `true` for an explicit, single-task user action (tapping Resume on one
     * download in the app): the user knowingly overrides Wi-Fi-only / metered / cap rules for that task.
     * `false` for bulk and notification-driven resumes, which must never push tasks over cellular past
     * the user's limits; blocked tasks simply go back to waiting with the reason shown.
     */
    fun resumeDownload(id: String, overrideDataLimits: Boolean = true) {
        val task = _activeDownloads.value.find { it.id == id } ?: return
        if (task.status == DownloadStatus.DOWNLOADING ||
            task.status == DownloadStatus.MERGING ||
            task.status == DownloadStatus.COMPLETED ||
            task.status == DownloadStatus.QUEUED
        ) return

        val resumeEpoch = bumpTaskEpoch(id)
        forgetSchedulerPausedId(id)
        val previousAutoReason = autoResumeReasons.remove(id)
        autoRefreshAttemptsByTaskId.remove(id)
        offlineRetryCountsByTaskId.remove(id)
        transientStageMessages.remove(id)
        // If user manually resumes a task paused by a mobile data limit, respect the user's explicit override
        if (overrideDataLimits && (
                previousAutoReason in setOf(
                    AutoPauseReason.WIFI_ONLY,
                    AutoPauseReason.METERED_DATA,
                    AutoPauseReason.DAILY_CAP,
                    AutoPauseReason.TASK_CAP
                ) || evaluateDataPolicyBlockReason(task.totalBytes, id) != null
                )
        ) {
            bypassDataLimitsTaskIds.add(id)
        }

        if (task.scheduledStartTime != null) {
            cancelTaskSchedule(id)
        }

        runtimeOverlays[id] = RuntimeTaskOverlay(
            statusOverride = DownloadStatus.QUEUED,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            liveDownloadedBytes = task.downloadedBytes
        )
        updateInMemoryTask(id) {
            it.copy(
                status = DownloadStatus.QUEUED,
                speedBytesPerSec = 0L,
                activeThreads = 0,
                errorCode = null,
                errorMessage = null
            )
        }

        scope.launch {
            awaitInitialized()
            if (currentTaskEpoch(id) != resumeEpoch) return@launch
            downloadDao?.updateTaskStatus(
                taskId = id,
                status = DownloadStatus.QUEUED.name,
                errorCode = null,
                errorMessage = null
            )
            if (currentTaskEpoch(id) == resumeEpoch) {
                runtimeOverlays.remove(id)
                pumpQueue()
            }
        }
    }

    fun renameTask(id: String, newTitle: String): Boolean {
        val cleanTitle = newTitle.trim()
        if (cleanTitle.isBlank()) return false
        val task = _activeDownloads.value.find { it.id == id } ?: return false
        if (task.title == cleanTitle) return true

        val newCat = MdmFileUtils.classifyCategory(cleanTitle, task.url, task.mimeType)
        val newMime = MdmFileUtils.guessMimeTypeFromUrl(cleanTitle).takeUnless { it == "application/octet-stream" } ?: task.mimeType
        var newDestPath = task.destinationPath

        val oldFile = File(task.destinationPath)
        if (oldFile.exists() && oldFile.isFile) {
            val parent = oldFile.parentFile
            if (parent != null) {
                val targetFile = File(parent, cleanTitle)
                if (!targetFile.exists() && oldFile.renameTo(targetFile)) {
                    newDestPath = targetFile.absolutePath
                }
            }
        }

        hasExplicitTitle[id] = true
        updateInMemoryTask(id) {
            it.copy(
                title = cleanTitle,
                category = newCat,
                mimeType = newMime,
                destinationPath = newDestPath
            )
        }

        scope.launch {
            downloadDao?.updateTaskDestinationMetadata(
                taskId = id,
                title = cleanTitle,
                category = newCat.name,
                mimeType = newMime,
                destinationPath = newDestPath
            )
        }
        return true
    }

    fun redownloadTask(id: String) {
        val task = _activeDownloads.value.find { it.id == id } ?: return
        bumpTaskEpoch(id)
        DirectMediaStreamServer.unregisterTask(id)
        val oldJob = runningJobs.remove(id)
        oldJob?.cancel()
        NetworkConnectionFactory.cancelTaskConnections(id)
        taskByteCounters.remove(id)
        taskTokenBuckets.remove(id)
        offlineRetryCountsByTaskId.remove(id)
        taskCellularUsedBytes.remove(id)
        transientStageMessages.remove(id)
        activeSegmentTracks.remove(id)
        activeAudioSegmentTracks.remove(id)
        clearStreamPlayhead(id)
        _liveSegments.update { map -> map - id }

        runtimeOverlays[id] = RuntimeTaskOverlay(
            statusOverride = DownloadStatus.QUEUED,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            liveDownloadedBytes = 0L
        )
        updateInMemoryTask(id) {
            it.copy(
                status = DownloadStatus.QUEUED,
                downloadedBytes = 0L,
                speedBytesPerSec = 0L,
                activeThreads = 0,
                errorCode = null,
                errorMessage = null
            )
        }

        scope.launch {
            awaitInitialized()
            withContext(NonCancellable) {
                runCatching { oldJob?.join() }
                runCatching {
                    val path = task.destinationPath
                    if (!path.startsWith("content://", ignoreCase = true)) {
                        val file = File(path)
                        if (file.exists()) file.delete()
                        listOf(
                            File("$path.part"),
                            File("$path.part.prealloc"),
                            File("$path.vpart"),
                            File("$path.vpart.ok"),
                            File("$path.apart"),
                            File("$path.apart.ok")
                        ).forEach { if (it.exists()) it.delete() }
                    }
                }
                downloadDao?.deleteSegmentsForTask(id)
                downloadDao?.deleteSegmentsForTask("${id}_aud")
                // A media download starts over too: drop its saved pieces (otherwise it would reuse them)
                appContext?.let { MediaDownloader.cleanup(it, id) }
                downloadDao?.updateTaskDownloadedBytes(id, 0L)
                downloadDao?.updateTaskStatus(id, DownloadStatus.QUEUED.name, null, null)
                runtimeOverlays.remove(id)
            }
            pumpQueue()
        }
    }

    fun scheduleTasks(taskIds: Collection<String>, triggerEpochMs: Long, context: Context? = null) {
        val ctx = context ?: appContext
        val formattedTime = DownloadScheduler.formatScheduledEpoch(triggerEpochMs)
        val statusMessage = "Scheduled for $formattedTime"

        taskIds.forEach { id ->
            runningJobs.remove(id)?.cancel()
            runtimeOverlays[id] = RuntimeTaskOverlay(
                statusOverride = DownloadStatus.PAUSED,
                speedBytesPerSec = 0L,
                activeThreads = 0
            )
            updateInMemoryTask(id) {
                it.copy(
                    status = DownloadStatus.PAUSED,
                    scheduledStartTime = triggerEpochMs,
                    errorMessage = statusMessage,
                    speedBytesPerSec = 0L,
                    activeThreads = 0
                )
            }
            scope.launch {
                downloadDao?.updateTaskScheduledStartTime(id, triggerEpochMs)
                downloadDao?.updateTaskStatus(id, DownloadStatus.PAUSED.name, null, statusMessage)
                runtimeOverlays.remove(id)
            }
            if (ctx != null) {
                DownloadScheduler.scheduleTaskAlarm(ctx, id, triggerEpochMs)
            }
        }
        notifyServiceStateChanged()
    }

    fun cancelTaskSchedule(taskId: String, context: Context? = null) {
        val ctx = context ?: appContext
        updateInMemoryTask(taskId) {
            it.copy(
                scheduledStartTime = null,
                errorMessage = if (it.errorMessage?.startsWith("Scheduled for") == true) null else it.errorMessage
            )
        }
        scope.launch {
            downloadDao?.updateTaskScheduledStartTime(taskId, null)
            val current = _activeDownloads.value.find { it.id == taskId }
            if (current?.errorMessage?.startsWith("Scheduled for") == true) {
                downloadDao?.updateTaskStatus(taskId, current.status.name, null, null)
            }
        }
        if (ctx != null) {
            DownloadScheduler.cancelTaskAlarm(ctx, taskId)
        }
    }

    fun startScheduledTask(taskId: String) {
        scope.launch {
            startScheduledTaskSuspend(taskId)
        }
    }

    suspend fun startScheduledTaskSuspend(taskId: String) {
        awaitInitialized()
        _activeDownloads.value.find { it.id == taskId } ?: downloadDao?.getTaskById(taskId)?.toDomainTask() ?: return
        cancelTaskSchedule(taskId)
        // Automatic (alarm-driven) start: never override Wi-Fi-only / metered / cap rules
        resumeDownload(taskId, overrideDataLimits = false)
    }

    fun checkAndStartScheduledTasks() {
        scope.launch {
            checkAndStartScheduledTasksSuspend()
        }
    }

    suspend fun checkAndStartScheduledTasksSuspend() {
        awaitInitialized()
        runCatching { com.getter.torrent.TorrentEngineManager.checkAndStartScheduledTorrents() }
        val now = System.currentTimeMillis()
        val dueTasks = _activeDownloads.value.filter {
            val sched = it.scheduledStartTime
            sched != null && sched <= now && it.status != DownloadStatus.COMPLETED
        }
        if (dueTasks.isNotEmpty()) {
            dueTasks.forEach { task ->
                cancelTaskSchedule(task.id)
                resumeDownload(task.id, overrideDataLimits = false)
            }
        }
    }

    private fun normalizeComparableUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().substringBefore("#").trim()
        if (trimmed.isBlank()) return ""
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return trimmed.lowercase(Locale.ROOT)
        val rawHost = parsed.host?.lowercase(Locale.ROOT).orEmpty()
        if (rawHost.isBlank()) return trimmed.lowercase(Locale.ROOT)

        val scheme = parsed.scheme?.lowercase(Locale.ROOT)?.ifBlank { "https" } ?: "https"
        val normalizedHost = rawHost.removePrefix("www.").removePrefix("m.")
        val rawPath = parsed.encodedPath.orEmpty()
        val normalizedPath = if (rawPath.length > 1) rawPath.trimEnd('/') else rawPath
        val ignoredParams = setOf(
            "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
            "fbclid", "gclid", "si", "feature", "pp", "t", "ref_src", "ref_url", "igshid", "igsh", "s"
        )
        val queryPart = runCatching {
            parsed.queryParameterNames
                .filter { it.lowercase(Locale.ROOT) !in ignoredParams }
                .sorted()
                .flatMap { name ->
                    parsed.getQueryParameters(name).map { value -> "$name=$value" }
                }
                .joinToString("&")
        }.getOrDefault("")

        return buildString {
            append(scheme).append("://").append(normalizedHost).append(normalizedPath)
            if (queryPart.isNotEmpty()) append('?').append(queryPart)
        }
    }

    private fun taskMatchesNormalizedUrl(task: DownloadTask, normalizedCandidate: String): Boolean {
        if (normalizedCandidate.isBlank()) return false
        return normalizeComparableUrl(task.url) == normalizedCandidate
    }

    private fun findExistingFileOnStorage(
        cleanFileName: String,
        category: DownloadCategory,
        customDirectoryPath: String? = null
    ): File? {
        val cleanCustom = customDirectoryPath?.trim()?.takeIf { it.isNotBlank() }
        val configuredRoot = File(cleanCustom ?: UserPreferencesManager.downloadDirectory.value)
        val appFallbackRoot = appContext?.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
        val candidates = linkedSetOf<File>().apply {
            if (cleanCustom != null) {
                add(File(configuredRoot, cleanFileName))
                add(File(File(configuredRoot, category.folderName), cleanFileName))
            } else {
                add(File(File(configuredRoot, category.folderName), cleanFileName))
                add(File(configuredRoot, cleanFileName))
            }
            if (appFallbackRoot != null && appFallbackRoot.absolutePath != configuredRoot.absolutePath) {
                add(File(File(appFallbackRoot, category.folderName), cleanFileName))
                add(File(appFallbackRoot, cleanFileName))
            }
        }
        return candidates.firstOrNull { it.exists() && it.isFile && it.length() > 0L }
    }

    fun findExistingDuplicate(
        url: String,
        fileNameHint: String? = null,
        customDirectoryPath: String? = null,
        overrideCategory: DownloadCategory? = null
    ): DuplicateMatch? {
        val cleanUrl = url.trim()
        val normalizedUrl = normalizeComparableUrl(cleanUrl)
        val currentTasks = _activeDownloads.value

        // 1. Check same exact / canonical URL
        val urlMatch = currentTasks.firstOrNull {
            it.url.equals(cleanUrl, ignoreCase = true) || taskMatchesNormalizedUrl(it, normalizedUrl)
        }
        if (urlMatch != null) {
            return DuplicateMatch(
                matchType = DuplicateMatchType.SAME_URL,
                matchedTask = urlMatch,
                matchedFileName = urlMatch.title
            )
        }

        // 2. Check resolved file name against task title and destination filename
        val cleanName = resolveCleanFileName(cleanUrl, fileNameHint)
        val nameMatch = currentTasks.firstOrNull { task ->
            task.title.equals(cleanName, ignoreCase = true) ||
                (!task.destinationPath.startsWith("content://", ignoreCase = true) &&
                    File(task.destinationPath).name.equals(cleanName, ignoreCase = true))
        }
        if (nameMatch != null) {
            return DuplicateMatch(
                matchType = DuplicateMatchType.SAME_FILE_NAME,
                matchedTask = nameMatch,
                matchedFileName = nameMatch.title
            )
        }

        // 3. Check physical file on storage
        val category = overrideCategory ?: MdmFileUtils.classifyCategory(cleanName, cleanUrl)
        val existingFile = findExistingFileOnStorage(
            cleanFileName = cleanName,
            category = category,
            customDirectoryPath = customDirectoryPath
        )
        if (existingFile != null) {
            return DuplicateMatch(
                matchType = DuplicateMatchType.FILE_ON_DISK,
                matchedFilePath = existingFile.absolutePath,
                matchedFileName = cleanName
            )
        }

        return null
    }

    fun deleteDownload(id: String, deleteFileFromDisk: Boolean) {
        scope.launch {
            deleteDownloadSuspend(id, deleteFileFromDisk)
        }
    }

    suspend fun deleteDownloadSuspend(id: String, deleteFileFromDisk: Boolean) {
        bumpTaskEpoch(id)
        forgetSchedulerPausedId(id)
        DirectMediaStreamServer.unregisterTask(id)
        val task = _activeDownloads.value.find { it.id == id }
        val oldJob = runningJobs.remove(id)
        oldJob?.cancel()
        NetworkConnectionFactory.cancelTaskConnections(id)
        taskByteCounters.remove(id)
        taskTokenBuckets.remove(id)
        runtimeOverlays.remove(id)
        hasExplicitTitle.remove(id)
        autoResumeReasons.remove(id)
        bypassDataLimitsTaskIds.remove(id)
        autoRefreshAttemptsByTaskId.remove(id)
        offlineRetryCountsByTaskId.remove(id)
        taskCellularUsedBytes.remove(id)
        transientStageMessages.remove(id)
        activeSegmentTracks.remove(id)
        activeAudioSegmentTracks.remove(id)
        clearStreamPlayhead(id)
        _liveSegments.update { map -> map - id }
        FileSafetyScanner.removeReport(FileSafetyScanner.downloadKey(id))
        if (_refreshingTaskId.value == id) {
            _refreshingTaskId.value = null
        }

        _activeDownloads.update { list -> list.filterNot { it.id == id } }

        awaitInitialized()
        withContext(NonCancellable) {
            runCatching { oldJob?.join() }
            val dbEntity = downloadDao?.getTaskById(id)
            downloadDao?.deleteSegmentsForTask(id)
            downloadDao?.deleteSegmentsForTask("${id}_aud")
            downloadDao?.deleteTaskById(id)
            appContext?.let { MediaDownloader.cleanup(it, id) }

            if (deleteFileFromDisk) {
                val pathToRemove = task?.destinationPath ?: dbEntity?.destinationPath
                pathToRemove?.let { path ->
                    if (!deleteDownloadArtifacts(path)) {
                        toastOnMain("Couldn't delete the file. Remove it manually from your file manager.")
                    }
                }
            }
        }
        pumpQueue()
    }

    /**
     * Removes the finished file (plain path or SAF `content://` document) together with every partial /
     * pre-allocation sidecar a download can leave next to it. Failures are logged, never silent: a file
     * that cannot be removed (for example one an earlier install owned) is reported so it is not forgotten.
     */
    private fun deleteDownloadArtifacts(path: String): Boolean {
        if (path.isBlank()) return true
        var allRemoved = true
        runCatching {
            if (path.startsWith("content://", ignoreCase = true)) {
                val resolver = appContext?.contentResolver ?: return false
                val uri = Uri.parse(path)
                val deleted = runCatching {
                    if (uri.authority == android.provider.MediaStore.AUTHORITY) {
                        // Public Download/Getter copy created through MediaStore
                        resolver.delete(uri, null, null) > 0
                    } else {
                        android.provider.DocumentsContract.deleteDocument(resolver, uri)
                    }
                }.getOrDefault(false)
                if (!deleted) {
                    android.util.Log.w("GetterCore", "Could not delete document $path")
                    allRemoved = false
                }
                return allRemoved
            }
            val file = File(path)
            if (file.exists() && !file.delete()) {
                // e.g. a file in Android/data/com.getter left by a previous install that this install
                // no longer owns. Report it instead of pretending it was removed.
                android.util.Log.w("GetterCore", "Could not delete file ${file.absolutePath}")
                allRemoved = false
            }
            listOf(
                File("$path.part"),
                File("$path.part.prealloc"),
                File("$path.vpart"),
                File("$path.vpart.ok"),
                File("$path.apart"),
                File("$path.apart.ok")
            ).forEach { sidecar ->
                if (sidecar.exists() && !sidecar.delete()) {
                    android.util.Log.w("GetterCore", "Could not delete ${sidecar.absolutePath}")
                    allRemoved = false
                }
            }
            file.parentFile?.listFiles { f ->
                f.isFile && (f.name.startsWith("${file.nameWithoutExtension}.mux_tmp.") ||
                    f.name.startsWith("${file.nameWithoutExtension}.native_mux_tmp."))
            }?.forEach { it.delete() }
        }
        return allRemoved
    }

    private fun toastOnMain(message: String) {
        val ctx = appContext ?: return
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(ctx, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    @Volatile
    private var lastStorageFallbackWarningMs = 0L

    /** Tell the user (rarely) that a download is being saved in app-private storage instead of silently doing it. */
    private fun warnStorageFallback(configuredRoot: File) {
        val now = System.currentTimeMillis()
        if (now - lastStorageFallbackWarningMs < 10 * 60 * 1000L) return
        lastStorageFallbackWarningMs = now
        toastOnMain(
            "${configuredRoot.name} isn't writable. Saving in app storage; finished files are copied to Downloads/Getter."
        )
    }

    fun clearCompletedTasks() {
        val completedIds = _activeDownloads.value
            .filter { it.status == DownloadStatus.COMPLETED }
            .map { it.id }
            .toSet()
        if (completedIds.isEmpty()) return

        completedIds.forEach { id ->
            DirectMediaStreamServer.unregisterTask(id)
            taskByteCounters.remove(id)
            taskTokenBuckets.remove(id)
            runtimeOverlays.remove(id)
            hasExplicitTitle.remove(id)
            autoResumeReasons.remove(id)
            bypassDataLimitsTaskIds.remove(id)
            autoRefreshAttemptsByTaskId.remove(id)
            activeSegmentTracks.remove(id)
            activeAudioSegmentTracks.remove(id)
            FileSafetyScanner.removeReport(FileSafetyScanner.downloadKey(id))
        }
        _activeDownloads.update { list -> list.filterNot { it.id in completedIds } }
        _liveSegments.update { map -> map - completedIds }
        scope.launch {
            downloadDao?.deleteCompletedTasks()
        }
    }

    fun deleteAllDownloads(deleteFilesFromStorage: Boolean = true) {
        val tasksSnapshot = _activeDownloads.value.toList()
        val taskIds = tasksSnapshot.map { it.id }.toSet()

        // 1. Invalidate every task first so nothing in flight can write progress, finish, or notify
        //    after the wipe, then cut their connections and cancel their jobs.
        val inFlightJobs = ArrayList<Job>()
        taskIds.forEach { id ->
            bumpTaskEpoch(id)
            DirectMediaStreamServer.unregisterTask(id)
            NetworkConnectionFactory.cancelTaskConnections(id)
            clearStreamPlayhead(id)
            FileSafetyScanner.removeReport(FileSafetyScanner.downloadKey(id))
            runningJobs.remove(id)?.let { job -> job.cancel(); inFlightJobs.add(job) }
            terminatingJobs.remove(id)?.let { job -> job.cancel(); inFlightJobs.add(job) }
        }
        taskByteCounters.clear()
        taskTokenBuckets.clear()
        runtimeOverlays.clear()
        hasExplicitTitle.clear()
        autoResumeReasons.clear()
        bypassDataLimitsTaskIds.clear()
        autoRefreshAttemptsByTaskId.clear()
        offlineRetryCountsByTaskId.clear()
        taskCellularUsedBytes.clear()
        transientStageMessages.clear()
        activeSegmentTracks.clear()
        activeAudioSegmentTracks.clear()
        writeSchedulerPausedIds(emptySet())
        _liveSegments.value = emptyMap()
        _refreshingTaskId.value = null
        _activeDownloads.value = emptyList()

        scope.launch {
            awaitInitialized()
            withContext(NonCancellable) {
                // 2. Wait for the cancelled jobs to really stop so files are not recreated or half-written
                //    underneath the cleanup below.
                withTimeoutOrNull(10_000L) { inFlightJobs.forEach { runCatching { it.join() } } }

                val dbTasks = runCatching { downloadDao?.getAllTasksOnce() }.getOrNull().orEmpty()
                downloadDao?.deleteAllTasks()
                downloadDao?.deleteAllSegments()

                // 3. Remove files: plain paths, SAF documents (`content://`) and every sidecar
                //    (.part, .part.prealloc, .vpart/.apart, ...), via the same helper as single deletes.
                if (deleteFilesFromStorage) {
                    (tasksSnapshot.map { it.destinationPath } + dbTasks.map { it.destinationPath })
                        .filter { it.isNotBlank() }
                        .toSet()
                        .forEach { path -> deleteDownloadArtifacts(path) }
                }
            }
            pumpQueue()
        }
    }

    fun cancelDownload(id: String) {
        deleteDownload(id, deleteFileFromDisk = true)
    }

    suspend fun cancelDownloadSuspend(id: String) {
        deleteDownloadSuspend(id, deleteFileFromDisk = true)
    }

    fun pauseAllActive() {
        scope.launch {
            pauseAllActiveSuspend()
        }
    }

    suspend fun pauseAllActiveSuspend() {
        awaitInitialized()
        val activeIds = _activeDownloads.value
            .filter {
                it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.MERGING
            }
            .map { it.id }
        activeIds.forEach { pauseDownloadSuspend(it) }
    }

    /**
     * Bulk resume. Never overrides Wi-Fi-only / metered / daily / per-task caps by default: tasks that
     * the rules still block go straight back to waiting (with the reason) instead of silently
     * downloading over cellular.
     */
    fun resumeAllPaused(overrideDataLimits: Boolean = false) {
        val pausedIds = _activeDownloads.value
            .filter { it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED }
            .map { it.id }
        pausedIds.forEach { resumeDownload(it, overrideDataLimits) }
    }

    fun cancelAllActive() {
        scope.launch {
            cancelAllActiveSuspend()
        }
    }

    /**
     * Deletes every transfer that is actively running or queued, together with its data.
     * Paused tasks are intentionally left alone: they are not "active" and the user parked them.
     * Only call this after the user explicitly confirmed the deletion.
     */
    suspend fun cancelAllActiveSuspend() {
        awaitInitialized()
        val allIds = _activeDownloads.value
            .filter {
                it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.MERGING
            }
            .map { it.id }
        allIds.forEach { cancelDownloadSuspend(it) }
    }

    private suspend fun pumpQueue() {
        awaitInitialized()
        queueMutex.withLock {
            val dao = downloadDao ?: return
            val isBatterySaver = UserPreferencesManager.batterySaverEnabled.value
            val maxConcurrent = if (isBatterySaver) 1 else UserPreferencesManager.maxConcurrentDownloads.value

            runningJobs.entries.removeIf { !it.value.isActive }

            val now = System.currentTimeMillis()
            val allEntities = dao.getAllTasksOnce()
            allEntities.forEach { entity ->
                val sched = entity.scheduledStartTime
                if (sched != null && sched <= now && entity.status == DownloadStatus.PAUSED.name) {
                    dao.updateTaskScheduledStartTime(entity.id, null)
                    dao.updateTaskStatus(entity.id, DownloadStatus.QUEUED.name, null, null)
                    updateInMemoryTask(entity.id) {
                        it.copy(scheduledStartTime = null, status = DownloadStatus.QUEUED, errorMessage = null)
                    }
                }
            }

            val queuedOldestFirst = allEntities
                .filter { entity ->
                    entity.status == DownloadStatus.QUEUED.name &&
                        (entity.scheduledStartTime == null || entity.scheduledStartTime <= now)
                }
                .sortedWith(compareByDescending<DownloadTaskEntity> { it.priority }.thenBy { it.createdAt })

            var activeSlots = runningJobs.size
            // Downloads must only start while the process is protected by the foreground service.
            // Background triggers (reconnect, alarms, boot) are subject to Android's start restrictions;
            // when the start is refused we leave the tasks queued and tell the user (the launcher posts a
            // "tap to continue" notification) instead of running unprotected until the process is killed.
            val ctxForFgs = appContext
            var foregroundReady = ctxForFgs == null || DownloadForegroundService.isForeground
            for (entity in queuedOldestFirst) {
                if (runningJobs.containsKey(entity.id)) continue

                val dataBlock = evaluateDataPolicyBlockReason(entity.totalBytes, entity.id)
                if (dataBlock != null) {
                    autoResumeReasons[entity.id] = dataBlock.first
                    updateInMemoryTask(entity.id) {
                        it.copy(
                            status = DownloadStatus.PAUSED,
                            speedBytesPerSec = 0L,
                            activeThreads = 0,
                            errorCode = null,
                            errorMessage = dataBlock.second
                        )
                    }
                    dao.updateTaskStatus(
                        taskId = entity.id,
                        status = DownloadStatus.PAUSED.name,
                        errorCode = null,
                        errorMessage = dataBlock.second
                    )
                    continue
                }

                if (activeSlots >= maxConcurrent) break

                if (!foregroundReady && ctxForFgs != null) {
                    foregroundReady = ForegroundServiceLauncher.start(
                        ctxForFgs,
                        DownloadForegroundService.ACTION_ENSURE_FOREGROUND
                    )
                    if (!foregroundReady) {
                        queuedOldestFirst
                            .filter { !runningJobs.containsKey(it.id) }
                            .forEach { waiting ->
                                updateInMemoryTask(waiting.id) {
                                    it.copy(errorMessage = "Waiting · tap the notification to continue")
                                }
                            }
                        break
                    }
                }

                val domainTask = entity.toDomainTask().copy(
                    status = DownloadStatus.DOWNLOADING,
                    activeThreads = entity.requestedThreads,
                    errorCode = null,
                    errorMessage = null
                )
                runtimeOverlays[entity.id] = RuntimeTaskOverlay(
                    statusOverride = DownloadStatus.DOWNLOADING,
                    speedBytesPerSec = 0L,
                    activeThreads = entity.requestedThreads,
                    liveDownloadedBytes = entity.downloadedBytes
                )
                dao.updateTaskStatus(
                    taskId = entity.id,
                    status = DownloadStatus.DOWNLOADING.name,
                    errorCode = null,
                    errorMessage = null
                )
                startDownloadExecution(domainTask)
                activeSlots++
            }
            notifyServiceStateChanged()
        }
    }

    private fun startDownloadExecution(task: DownloadTask) {
        val oldRunning = runningJobs.remove(task.id)
        if (oldRunning != null) {
            terminatingJobs[task.id] = oldRunning
            oldRunning.cancel()
        }
        val execEpoch = currentTaskEpoch(task.id)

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
                    // 500 ms keeps the UI lively but halves the state emissions, list re-mapping and Compose
                    // recompositions that a 250 ms tick per running task used to cause.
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
                    runtimeOverlays[task.id] = RuntimeTaskOverlay(
                        statusOverride = DownloadStatus.DOWNLOADING,
                        speedBytesPerSec = smoothedSpeed,
                        activeThreads = currentThreads,
                        liveDownloadedBytes = currentBytes
                    )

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
                    // Ticks are now 500 ms (1 s in battery saver): keep the DB flush at roughly the same ~4 s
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

                // Media streams (HLS, separate video + audio, yt-dlp): their own engine, the same
                // pause / retry / expired-link / data-limit handling below
                if (MediaDownloadMode.isMedia(activeTask.downloadMode)) {
                    executeMediaTask(activeTask, counter, speedReporterJob)
                    return@launch
                }

                if (DebridClient.isSupportedDebridHost(activeTask.url) && DebridClient.hasAnyConfiguredKey()) {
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

                val prevETag = activeTask.serverETag?.trim().orEmpty()
                val newETag = probe.eTag?.trim().orEmpty()
                val eTagChanged = prevETag.isNotEmpty() && newETag.isNotEmpty() && prevETag != newETag
                val lengthChanged = activeTask.totalBytes > 0L && probe.contentLength > 0L && activeTask.totalBytes != probe.contentLength

                // Persist server telemetry (latency, CDN, raw HTTP headers)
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

                if (probe.responseCode == HttpURLConnection.HTTP_UNAUTHORIZED ||
                    probe.responseCode == HttpURLConnection.HTTP_FORBIDDEN ||
                    probe.responseCode == HttpURLConnection.HTTP_GONE
                ) {
                    throw ExpiredDownloadUrlException(
                        httpCode = probe.responseCode,
                        message = "HTTP ${probe.responseCode}: Download link expired."
                    )
                }

                if (probe.responseCode !in 200..299) {
                    throw IllegalStateException("Server returned HTTP ${probe.responseCode}")
                }

                val isHtmlTarget = activeTask.title.endsWith(".html", ignoreCase = true) ||
                    activeTask.title.endsWith(".htm", ignoreCase = true)
                if ((probe.detectedHtmlPage || probe.mimeType?.startsWith("text/html", ignoreCase = true) == true) &&
                    !isHtmlTarget
                ) {
                    throw IllegalStateException(
                        "URL returned an HTML webpage instead of a downloadable file. Open it in the Browser and start the download from the page."
                    )
                }

                val cdName = probe.dispositionFileName
                val userProvidedTitle = hasExplicitTitle[activeTask.id] == true
                if (!cdName.isNullOrBlank() && !userProvidedTitle && activeTask.downloadedBytes == 0L) {
                    val sanitizedCdName = sanitizeFileName(cdName)
                    if (sanitizedCdName.isNotBlank() && sanitizedCdName != activeTask.title) {
                        val updatedMime = probe.mimeType ?: inferMimeType(sanitizedCdName, activeTask.url)
                        val updatedCategory = MdmFileUtils.classifyCategory(sanitizedCdName, activeTask.url, updatedMime)
                        val curParent = File(activeTask.destinationPath).parentFile?.absolutePath
                        val defaultCatDir = File(
                            UserPreferencesManager.downloadDirectory.value,
                            activeTask.category.folderName
                        ).absolutePath
                        val preservedDir = curParent?.takeIf { !it.equals(defaultCatDir, ignoreCase = true) }
                        val updatedDest = resolveDestinationFile(
                            cleanFileName = sanitizedCdName,
                            category = updatedCategory,
                            customDirectoryPath = preservedDir,
                            useCategorySubfolder = preservedDir == null
                        )
                        activeTask = activeTask.copy(
                            title = updatedDest.name,
                            category = updatedCategory,
                            mimeType = updatedMime,
                            destinationPath = updatedDest.absolutePath
                        )
                        updateInMemoryTask(activeTask.id) { current ->
                            current.copy(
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

                // In-progress data lives in ".part". Only fall back to resuming into the final name for legacy
                // tasks that have no ".part" (a ".part" next to an existing final file means an earlier
                // finalize was interrupted, and the final file must not be trusted).
                val partFile = File("${finalFile.absolutePath}.part")
                val stagingFile = if (!partFile.exists() && finalFile.exists() && activeTask.downloadedBytes > 0L) {
                    finalFile
                } else {
                    partFile
                }

                // If server ETag or file length changed since pause, restart clean instead of corrupting
                if ((eTagChanged || lengthChanged) && (counter.get() > 0L || stagingFile.exists())) {
                    dao?.deleteSegmentsForTask(activeTask.id)
                    counter.set(0L)
                    runCatching {
                        if (stagingFile.exists()) stagingFile.delete()
                        File("${stagingFile.absolutePath}.prealloc").delete()
                    }
                    dao?.updateTaskDownloadedBytes(activeTask.id, 0L)
                }

                val totalBytes = if (probe.contentLength > 0L) probe.contentLength else activeTask.totalBytes
                evaluateDataPolicyBlockReason(totalBytes, activeTask.id)?.let { (reason, msg) ->
                    throw DataLimitPausedException(reason, msg)
                }
                val supportsRanges = probe.supportsRanges || (activeTask.supportsRanges && totalBytes > 0L)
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

                runtimeOverlays[activeTask.id] = RuntimeTaskOverlay(
                    statusOverride = DownloadStatus.DOWNLOADING,
                    speedBytesPerSec = 0L,
                    activeThreads = effectiveThreads,
                    liveDownloadedBytes = counter.get()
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

                val usedMultiPart = (effectiveThreads > 1 || (supportsRanges && existingMainSegs.size > 1)) && totalBytes > 0L
                if (usedMultiPart) {
                    executeMultiThreadedDownload(
                        task = activeTask.copy(totalBytes = totalBytes, supportsRanges = true, mimeType = resolvedMime),
                        stagingFile = stagingFile,
                        totalBytes = totalBytes,
                        threadCount = effectiveThreads,
                        byteCounter = counter
                    )
                } else {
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

                // The bytes on disk must match the announced size exactly before the file is published
                if (totalBytes > 0L && stagingFile.exists()) {
                    val onDisk = stagingFile.length()
                    if (onDisk > totalBytes && usedMultiPart) {
                        // Parts only ever write inside [0, totalBytes): anything past it is a stale tail
                        // from an older, longer copy of the file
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
                    dao?.updateTaskDownloadedBytes(task.id, savedBytes)
                    dao?.updateTaskStatus(
                        taskId = task.id,
                        status = DownloadStatus.PAUSED.name,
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

                    if (!autoRefreshed && isActive) {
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
                        // The saved parts belong to the old file: the next attempt must start from scratch
                        runCatching { dao?.deleteSegmentsForTask(task.id) }
                        counter.set(0L)
                        runCatching { File("${activeTask.destinationPath}.part").delete() }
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
                        dao?.updateTaskDownloadedBytes(task.id, savedBytes)
                        dao?.updateTaskStatus(
                            taskId = task.id,
                            status = DownloadStatus.PAUSED.name,
                            errorCode = null,
                            errorMessage = friendlyWaitMsg
                        )
                        if (connectedNow) {
                            val retryAttempt = retriesUsed + 1
                            // Signal flickered or temporary 5xx/429: schedule backoff auto-resume up to cap
                            scope.launch {
                                delay(NetworkMonitor.computeBackoffWithJitterMs(retryAttempt + 1, baseMs = 2_500L, maxMs = 15_000L))
                                enforceNetworkAndDataPolicy()
                            }
                        }
                    } else {
                        val errMsg = when (e) {
                            is OutOfMemoryError -> "Low device memory during download · Try lowering threads or retrying"
                            is UnsatisfiedLinkError -> "A required system component isn't available on this device"
                            is Exception -> formatFriendlyError(e)
                            else -> e.message?.take(140)?.ifBlank { null } ?: "Download failed unexpectedly"
                        }
                        updateInMemoryTask(task.id) { current ->
                            current.copy(
                                downloadedBytes = savedBytes,
                                speedBytesPerSec = 0L,
                                activeThreads = 0,
                                status = DownloadStatus.FAILED,
                                errorMessage = errMsg
                            )
                        }
                        dao?.updateTaskDownloadedBytes(task.id, savedBytes)
                        dao?.updateTaskStatus(
                            taskId = task.id,
                            status = DownloadStatus.FAILED.name,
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
     * Runs a media task (see [MediaDownloadMode]) through [MediaDownloader]: the bytes go through the same
     * data-limit accounting and speed limiters (global cap, per-task cap, fair share) as every download,
     * and the finished file takes the same completion path (safety scan, export, notification).
     */
    private suspend fun executeMediaTask(task: DownloadTask, counter: AtomicLong, speedReporterJob: Job) {
        val ctx = appContext ?: throw IllegalStateException("Download engine not ready")
        val dao = downloadDao
        val source = MediaSourceRef.decode(task.extractorSourceUrl)
        val session = MediaHttp.Session(
            cookies = task.cookies,
            cookieHost = MediaHttp.hostOf(source?.pageUrl ?: task.refererUrl ?: task.url),
            userAgent = task.userAgent,
            referer = task.refererUrl,
            headers = decodeCustomHeadersMap(task.customHeadersJson)
        )
        val job = MediaJob(
            mode = task.downloadMode.orEmpty(),
            url = task.url,
            audioUrl = task.companionAudioUrl,
            output = File(task.destinationPath),
            session = session,
            connections = task.requestedThreads.coerceIn(1, 16),
            source = source
        )
        runtimeOverlays[task.id] = RuntimeTaskOverlay(
            statusOverride = DownloadStatus.DOWNLOADING,
            speedBytesPerSec = 0L,
            activeThreads = job.connections,
            liveDownloadedBytes = counter.get()
        )
        updateInMemoryTask(task.id) { it.copy(status = DownloadStatus.DOWNLOADING, errorCode = null, errorMessage = null) }
        dao?.updateTaskStatus(taskId = task.id, status = DownloadStatus.DOWNLOADING.name, errorCode = null, errorMessage = null)

        val host = object : MediaTransferHost {
            override val context: Context = ctx
            override val taskId: String = task.id
            override val counter: AtomicLong = counter
            @Volatile private var lastTotal = task.totalBytes
            @Volatile private var lastTotalSavedAt = 0L

            override suspend fun onBytes(bytes: Int) {
                trackTransferredBytes(task.id, bytes.toLong())
                offlineRetryCountsByTaskId.remove(task.id)
                TokenBucketLimiter.consumePair(bytes, globalTokenBucket, taskTokenBuckets[task.id])
            }

            override fun accountOnly(bytes: Long) {
                trackTransferredBytes(task.id, bytes)
                offlineRetryCountsByTaskId.remove(task.id)
            }

            override fun setTotalBytes(bytes: Long) {
                if (bytes <= 0L || bytes == lastTotal) return
                lastTotal = bytes
                updateInMemoryTask(task.id) { it.copy(totalBytes = bytes) }
                // Saved now and then, so a paused or restarted download still shows its size and progress
                val now = System.currentTimeMillis()
                if (now - lastTotalSavedAt >= 5_000L) {
                    lastTotalSavedAt = now
                    scope.launch { runCatching { dao?.updateTaskTotalBytes(task.id, bytes) } }
                }
            }

            override fun setStage(message: String?) {
                if (message == null) transientStageMessages.remove(task.id) else transientStageMessages[task.id] = message
                updateInMemoryTask(task.id) { cur ->
                    if (cur.status == DownloadStatus.DOWNLOADING && cur.errorMessage != message) cur.copy(errorMessage = message) else cur
                }
            }

            override fun setConnections(count: Int) {
                runtimeOverlays[task.id]?.let { runtimeOverlays[task.id] = it.copy(activeThreads = count) }
                updateInMemoryTask(task.id) { it.copy(activeThreads = count) }
            }

            override fun onFinalizing(message: String) {
                speedReporterJob.cancel()
                transientStageMessages.remove(task.id)
                runtimeOverlays[task.id] = RuntimeTaskOverlay(
                    statusOverride = DownloadStatus.MERGING,
                    speedBytesPerSec = 0L,
                    activeThreads = 0,
                    liveDownloadedBytes = counter.get()
                )
                updateInMemoryTask(task.id) {
                    it.copy(
                        status = DownloadStatus.MERGING,
                        speedBytesPerSec = 0L,
                        activeThreads = 0,
                        downloadedBytes = counter.get(),
                        totalBytes = maxOf(it.totalBytes, counter.get()),
                        errorMessage = message
                    )
                }
            }

            override fun currentLimitKbps(): Int {
                val g = globalTokenBucket.getRateKbps()
                val t = taskTokenBuckets[task.id]?.getRateKbps() ?: 0
                return when {
                    g > 0 && t > 0 -> min(g, t)
                    g > 0 -> g
                    else -> t
                }
            }

            override suspend fun awaitNetwork() {
                if (!NetworkMonitor.currentSnapshot(appContext).isConnected) {
                    setStage("Waiting for connection…")
                    NetworkMonitor.awaitConnectivity(45_000L)
                    setStage(null)
                }
            }
        }

        val result = try {
            MediaDownloader.run(job, host)
        } catch (expired: MediaLinkExpiredException) {
            throw ExpiredDownloadUrlException(expired.httpCode, expired.message ?: "HTTP ${expired.httpCode}: link expired")
        }
        speedReporterJob.cancel()

        val finalBytes = result.length()
        val resolvedMime = inferMimeType(result.name, result.absolutePath)
        val category = MdmFileUtils.classifyCategory(result.name, task.url, resolvedMime)
        if (result.absolutePath != task.destinationPath) {
            updateInMemoryTask(task.id) { it.copy(title = result.name, destinationPath = result.absolutePath, mimeType = resolvedMime, category = category) }
            dao?.updateTaskDestinationMetadata(
                taskId = task.id,
                title = result.name,
                category = category.name,
                mimeType = resolvedMime,
                destinationPath = result.absolutePath
            )
        }
        runtimeOverlays.remove(task.id)
        transientStageMessages.remove(task.id)
        updateInMemoryTask(task.id) { current ->
            current.copy(
                downloadedBytes = finalBytes,
                totalBytes = finalBytes,
                speedBytesPerSec = 0L,
                activeThreads = 0,
                status = DownloadStatus.COMPLETED,
                mimeType = resolvedMime,
                errorCode = null,
                errorMessage = null
            )
        }
        dao?.updateTaskProgressAndState(
            taskId = task.id,
            downloadedBytes = finalBytes,
            totalBytes = finalBytes,
            status = DownloadStatus.COMPLETED.name,
            supportsRanges = true,
            mimeType = resolvedMime,
            errorCode = null,
            errorMessage = null
        )
        val completedTask = task.copy(
            title = result.name,
            destinationPath = result.absolutePath,
            downloadedBytes = finalBytes,
            totalBytes = finalBytes,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            mimeType = resolvedMime,
            category = category,
            status = DownloadStatus.COMPLETED,
            errorCode = null,
            errorMessage = null
        )
        onTaskCompletedCleanly(ctx, completedTask, result, resolvedMime)
    }

    /**
     * Queues a video / audio chosen in the media format list. Streams that need assembling go to the media
     * engine; a plain file goes through the normal engine (with the page's headers). Returns the task id.
     */
    fun enqueueMediaDownload(context: Context, request: MediaDownloadRequest, startImmediately: Boolean = true): String {
        init(context)
        MediaPreferences.init(context)
        val format = request.format
        val taskId = UUID.randomUUID().toString()
        hasExplicitTitle[taskId] = true
        val ext = request.container.lowercase(Locale.ROOT).ifBlank { format.ext }
        val baseName = cleanMediaTitle(request.title).ifBlank { "video" }
        val fileName = "$baseName.$ext"
        val mimeType = inferMimeType(fileName, format.url)
        val category = MdmFileUtils.classifyCategory(fileName, format.url, mimeType)
        val treeUri = UserPreferencesManager.downloadDirectoryTreeUri.value
        val destinationFile = resolveDestinationFile(cleanFileName = fileName, category = category)
        val headers = format.headers
        val userAgent = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: request.userAgent
        val referer = headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
            ?: request.refererUrl ?: request.item.pageUrl.takeIf { it != format.url }
        val source = MediaSourceRef(
            pageUrl = request.item.pageUrl,
            selector = format.ytdlpSelector,
            height = format.height,
            audioOnly = format.isAudioOnly,
            streamUrl = format.url
        )
        val now = System.currentTimeMillis()
        val initialStatus = if (startImmediately) DownloadStatus.QUEUED else DownloadStatus.PAUSED
        val task = DownloadTask(
            id = taskId,
            title = destinationFile.name,
            url = format.url,
            refererUrl = referer,
            totalBytes = format.sizeBytes.takeIf { it > 0 && !format.sizeIsEstimate } ?: -1L,
            downloadedBytes = 0L,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            status = initialStatus,
            category = category,
            mimeType = mimeType,
            destinationPath = destinationFile.absolutePath,
            cookies = request.cookies,
            userAgent = userAgent,
            requestedThreads = MediaPreferences.segmentConnections.value,
            supportsRanges = format.mode != null,
            errorMessage = if (startImmediately) null else DEFERRED_QUEUE_MESSAGE,
            companionAudioUrl = format.audioUrl,
            mergeContainer = ext,
            extractorSourceUrl = source.encode(),
            downloadMode = format.mode,
            thumbnailUrl = request.item.thumbnailUrl,
            destinationTreeUri = treeUri,
            customHeadersJson = encodeCustomHeadersJson(headers),
            createdAt = now
        )
        taskByteCounters[taskId] = AtomicLong(0L)
        runtimeOverlays[taskId] = RuntimeTaskOverlay(statusOverride = initialStatus, liveDownloadedBytes = 0L)
        _activeDownloads.update { current -> listOf(task) + current }
        scope.launch {
            awaitInitialized()
            downloadDao?.upsertTask(task.toEntity(now))
            runtimeOverlays.remove(taskId)
            if (startImmediately) pumpQueue() else notifyServiceStateChanged()
        }
        return taskId
    }

    /** A video title as a file name: keeps spaces and letters, drops what file systems refuse. */
    private fun cleanMediaTitle(raw: String): String {
        val cleaned = raw
            .replace(Regex("[\\u0000-\\u001F\\u007F\\u202A-\\u202E\\u2066-\\u2069]"), "")
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '.', '-')
        var out = if (cleaned.length <= 120) cleaned else cleaned.take(120).trimEnd(' ', '.', '-')
        // File names are limited to 255 bytes: non-Latin titles take 3 bytes per letter, and room is
        // needed for " (1)", the extension and the work-file suffixes
        while (out.toByteArray(Charsets.UTF_8).size > 180 && out.isNotEmpty()) {
            out = out.dropLast(1)
            if (out.isNotEmpty() && Character.isHighSurrogate(out.last())) out = out.dropLast(1)
        }
        return out.trimEnd(' ', '.', '-')
    }

    /** Finds an expired media stream again on its page, in the same quality. */
    private suspend fun tryRefreshMediaTask(task: DownloadTask): Boolean {
        val ctx = appContext ?: return false
        val dao = downloadDao ?: return false
        val source = MediaSourceRef.decode(task.extractorSourceUrl) ?: return false
        val refreshedMsg = "Link refreshed · Resuming…"
        // yt-dlp reads the page again on every start: just run it again
        if (task.downloadMode == MediaDownloadMode.YTDLP) {
            dao.updateTaskStatus(taskId = task.id, status = DownloadStatus.QUEUED.name, errorCode = null, errorMessage = refreshedMsg)
            updateInMemoryTask(task.id) { it.copy(status = DownloadStatus.QUEUED, errorCode = null, errorMessage = refreshedMsg) }
            return true
        }
        val outcome = runCatching {
            withTimeoutOrNull(90_000L) {
                MediaExtractor.extract(
                    ctx,
                    MediaExtractor.Request(
                        pageUrl = source.pageUrl,
                        // Fresh stream addresses, when the page is still open in a browser tab
                        sniffed = MediaSniffer.streamsForPage(source.pageUrl),
                        cookies = task.cookies,
                        userAgent = task.userAgent,
                        referer = null
                    )
                )
            }
        }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return false
        val formats = outcome.items.flatMap { it.formats }
        val match = formats.firstOrNull { source.selector != null && it.ytdlpSelector == source.selector }
            ?: formats.filter { it.isAudioOnly == source.audioOnly && it.height == source.height }
                .firstOrNull { it.mode == task.downloadMode }
            ?: return false
        if (match.mode != task.downloadMode) return false
        dao.updateResolvedMediaTask(
            taskId = task.id,
            title = task.title,
            url = match.url,
            refererUrl = task.refererUrl,
            totalBytes = task.totalBytes,
            category = task.category.name,
            mimeType = task.mimeType,
            destinationPath = task.destinationPath,
            cookies = task.cookies,
            userAgent = match.headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: task.userAgent,
            supportsRanges = task.supportsRanges,
            companionAudioUrl = match.audioUrl,
            mergeContainer = task.mergeContainer,
            extractorSourceUrl = source.copy(streamUrl = match.url).encode(),
            downloadMode = match.mode,
            errorMessage = refreshedMsg
        )
        dao.updateTaskStatus(taskId = task.id, status = DownloadStatus.QUEUED.name, errorCode = null, errorMessage = refreshedMsg)
        updateInMemoryTask(task.id) {
            it.copy(
                url = match.url,
                companionAudioUrl = match.audioUrl,
                status = DownloadStatus.QUEUED,
                errorCode = null,
                errorMessage = refreshedMsg
            )
        }
        return true
    }

    /**
     * Publishes the finished ".part" under its final name. A rename is atomic; when the storage refuses it
     * (some FUSE / SD-card mounts) the data is copied, the copy's size verified, and only then is the ".part"
     * removed. A failed copy never leaves a truncated file under the final name, and the ".part" survives so a
     * retry can finalize again without downloading anything.
     */
    private fun commitStagingFile(staging: File, target: File, expectedBytes: Long) {
        if (target.exists()) target.delete()
        if (staging.renameTo(target)) return
        try {
            staging.copyTo(target, overwrite = true)
            if (expectedBytes > 0L && target.length() != expectedBytes) {
                throw IOException("Couldn't finalize the file (wrote ${target.length()} of $expectedBytes bytes)")
            }
        } catch (t: Throwable) {
            runCatching { target.delete() }
            throw t
        }
        staging.delete()
    }

    private fun flushSegmentSnapshotsToState(taskId: String) {
        val tracks = activeSegmentTracks[taskId] ?: return
        val snapshots = tracks.map { track ->
            val cap = (track.endByte - track.startByte + 1L).coerceAtLeast(1L)
            val dl = track.counter.get().coerceIn(0L, cap)
            SegmentSnapshot(
                taskId = taskId,
                segmentIndex = track.segmentIndex,
                startByte = track.startByte,
                endByte = track.endByte,
                downloadedBytes = dl,
                isCompleted = dl >= cap,
                workerSlot = track.workerSlot
            )
        }
        _liveSegments.update { map -> map + (taskId to snapshots) }
    }

    private fun markAllLiveSegmentsCompleted(taskId: String) {
        val tracks = activeSegmentTracks[taskId] ?: return
        val snapshots = tracks.map { track ->
            val cap = (track.endByte - track.startByte + 1L).coerceAtLeast(1L)
            SegmentSnapshot(
                taskId = taskId,
                segmentIndex = track.segmentIndex,
                startByte = track.startByte,
                endByte = track.endByte,
                downloadedBytes = cap,
                isCompleted = true,
                workerSlot = track.workerSlot
            )
        }
        _liveSegments.update { map -> map + (taskId to snapshots) }
    }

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
        /** When a worker last took this segment; the streaming rebalancer never moves a worker that just started. */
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

    private class SlowSegmentSocketException(message: String) : IOException(message)

    /** The server now reports a different total size: mixing old and new bytes would corrupt the file. */
    private class RemoteFileChangedException(message: String) : IllegalStateException(message)

    private class PermanentHttpException(val httpCode: Int, message: String) : IllegalStateException(message)

    private class RetryableHttpException(
        val httpCode: Int,
        val retryAfterMs: Long,
        message: String
    ) : IOException(message)

    private fun verifySufficientStorage(parentDir: File?, requiredBytes: Long) {
        if (parentDir == null || requiredBytes <= 0L) return
        val usable = runCatching { parentDir.usableSpace }.getOrDefault(0L)
        if (usable in 1L until requiredBytes) {
            throw IOException("Not enough storage space available")
        }
    }

    private suspend fun executeMultiThreadedDownload(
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

        // Avoid spawning excessive tiny segments for small files; in Bandwidth Priority Mode, scale streams aggressively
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
        // Allow scaling up to full smartThreadCount even when resuming a task originally started with 1-2 threads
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

        // ---- Playback-aware scheduling (an external player is streaming this file through the local bridge) ----
        // "Window" = the bytes the player needs next. While the data buffered contiguously ahead of the
        // playhead is shorter than the window, workers are steered onto it. Every worker keeps downloading
        // the whole time, so overall throughput stays the same: only the order of the bytes changes.
        val mib = 1024L * 1024L
        val streamWindowBytes = (totalBytes / 64L).coerceIn(32L * mib, 128L * mib)
        // A writer this close behind the playhead counts as feeding the player.
        val streamGapToleranceBytes = mib
        // Workers that yield their segment stop this far past their current position (finishing the bytes already in flight).
        val streamYieldMarginBytes = 256L * 1024L
        // Splits made for streaming get their own budget, so the normal straggler stealing near the end of the
        // download keeps its full allowance.
        val maxStreamingSplits = (workerPoolSize * 6).coerceIn(32, 128)
        var streamingSplits = 0

        fun freshPlayhead(): Long? {
            val hint = activeStreamPlayheads[playheadKey] ?: return null
            if (System.currentTimeMillis() - hint.updatedAtMs > STREAM_PLAYHEAD_TTL_MS) return null
            return hint.byteOffset.takeIf { it in 0L until totalBytes }
        }

        fun nextSegmentIndexLocked(): Int = (segmentStates.maxOfOrNull { it.segmentIndex } ?: -1) + 1

        /** Bytes downloaded contiguously from [playhead] onward (what the player can read without waiting). */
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

        /**
         * Picks work for [workerSlot] that serves the player: an idle segment whose next byte is inside the
         * window, or (when the buffer is short) a split that starts a new range at the playhead after a seek,
         * or just behind the leading writer. Returns the segment plus the rows to persist.
         */
        fun claimForStreamWindowLocked(
            playhead: Long,
            workerSlot: Int
        ): Pair<MutableSegmentState, Pair<DownloadSegmentEntity, DownloadSegmentEntity>?>? {
            val windowEnd = playhead + streamWindowBytes
            val allowSplit = streamingSplits < maxStreamingSplits && streamWindowNeedsHelpLocked(playhead)
            val helpersWanted = if (allowSplit) (workerPoolSize / 2).coerceAtLeast(1) else 1
            val chunkBytes = (streamWindowBytes / helpersWanted).coerceIn(4L * mib, 16L * mib)

            var bestSeg: MutableSegmentState? = null
            var bestCut = -1L // -1 = claim the idle segment as-is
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
                        // Pipeline: let the current writer finish one chunk, take over right after it.
                        val cut = max(offset, playhead) + chunkBytes
                        if (cut < windowEnd && seg.endByte - cut + 1L >= chunkBytes && cut < bestScore) {
                            bestSeg = seg; bestCut = cut; bestScore = cut
                        }
                    }
                } else if (allowSplit && playhead in seg.startByte..seg.endByte &&
                    seg.endByte - playhead + 1L >= minVictimKeepBytes && playhead < bestScore
                ) {
                    // The player jumped ahead of this segment's writer (a seek): start a new range at the playhead.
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
                    // Nothing useful inside the window: next-most-needed idle range is the nearest one ahead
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

                // Cap total dynamic splits so Room and network sockets never churn micro-segments
                if (segmentStates.size >= maxDynamicSegments + streamingSplits) {
                    return@synchronized null
                }

                // Dynamic Work-Stealing: split the slowest remaining active segment in half
                // so finished workers immediately reuse their existing thread slot to clear straggler tails.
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
                    val remainingWorkers = activeWorkers.decrementAndGet().coerceAtLeast(0)
                    if (publishSegmentsToUi) {
                        runtimeOverlays[task.id]?.let { existing ->
                            if (existing.statusOverride == DownloadStatus.DOWNLOADING) {
                                runtimeOverlays[task.id] = existing.copy(activeThreads = remainingWorkers)
                            }
                        }
                    }
                }
            }
        }

        // Streaming rebalancer: workers only pick new work when they finish a segment, which for evenly split
        // files happens near the very end. While a player is reading and its buffer is short, ask the workers
        // that are farthest from the playhead to wrap up (their segment is cut just past their current
        // position, the rest goes back to the pool unclaimed). They then claim work inside the playback window.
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
                    // Nearly dry: three quarters of the workers; otherwise half. The rest keep filling the file.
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
                            initialCompleted = false, // unclaimed: back in the pool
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

        // Assembly check before the file may be finalized: the parts must tile [0, totalBytes) exactly, with
        // every one complete. The byte counter alone can't prove that (racing splits can over-count).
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
                // "ended early" keeps it on the transient auto-resume path; a resume re-checks the saved parts
                throw IllegalStateException("Download ended early: $problem")
            }
        }
    }

    /** `Content-Range: bytes a-b/TOTAL` where TOTAL differs from the size we are assembling → file was replaced. */
    private fun checkRemoteTotalUnchanged(contentRange: String, expectedTotal: Long) {
        if (expectedTotal <= 0L) return
        val remoteTotal = contentRange.substringAfterLast('/', "").trim().toLongOrNull() ?: return
        if (remoteTotal != expectedTotal) {
            throw RemoteFileChangedException(
                "The file changed on the server ($remoteTotal bytes, was $expectedTotal) · Tap Resume to download it again"
            )
        }
    }

    private fun isThrottledMediaCdnHost(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return lower.contains("googlevideo.com") ||
            lower.contains("gvt1.com") ||
            lower.contains("fbcdn.net") ||
            lower.contains("cdninstagram.com") ||
            lower.contains("tiktokcdn") ||
            lower.contains("ttwstatic.com")
    }

    private suspend fun downloadSegmentWithRetry(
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
        // The retry budget is per stretch without progress, not per segment lifetime: a long part on a flaky
        // network may drop many times over an hour, and each drop it recovers from should not count forever.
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
                    // Continue without breaking if we already tried reconnecting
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
                // Device full / storage gone: retrying the network can't fix it
                if (NetworkMonitor.isLocalStorageError(e)) throw e
                refundBudgetIfProgressed()
                if (attempt >= maxAttempts || !isActive) {
                    throw e
                }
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

    private suspend fun downloadSegmentOnce(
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
        // Slice long HTTP Range requests on throttled media CDNs into <= 4 MB requests
        // so servers (e.g. googlevideo.com) never throttle a long-lived socket down to ~25 KB/s
        // while keeping HTTP request overhead minimal.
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
                            redirectCache = NetworkConnectionFactory.RedirectCache.USE
                        )
                        NetworkConnectionFactory.registerTaskConnection(task.id, connection)
                        val responseCode = connection.responseCode
                        if (responseCode == HttpURLConnection.HTTP_UNAUTHORIZED ||
                            responseCode == HttpURLConnection.HTTP_FORBIDDEN ||
                            responseCode == HttpURLConnection.HTTP_GONE
                        ) {
                            throw ExpiredDownloadUrlException(
                                httpCode = responseCode,
                                message = "HTTP $responseCode: Link expired"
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
                            throw IOException("Server ignored Range header (HTTP $responseCode) on segment ${state.segmentIndex}")
                        }
                        // Verify Content-Range start byte matches our requested currentOffset, and that the
                        // file on the server still has the size the other parts were downloaded against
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

                                // Re-check volatile endByte in case work-stealing shrunk our upper bound during read()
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

                                // If work-stealing truncated this segment right inside this read, exit cleanly
                                if (writeLen < bytesRead || currentOffset > state.endByte) {
                                    break
                                }

                                // Slow-straggler socket breaker: reconnect throttled/congested sockets quickly.
                                // Not while a speed limit (or a fair share that is holding this download back)
                                // paces the sockets: they are slow on purpose.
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
                                        val severelyStalled = windowBps < 48L * 1024L
                                        val stragglerSocket = windowBps < 192L * 1024L && overallBps > windowBps * 3L
                                        if (remainingAfter > 128L * 1024L && (severelyStalled || stragglerSocket)) {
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

    private suspend fun executeSingleStreamDownload(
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
            } catch (rateLimited: RetryableHttpException) {
                // Each stretch of real progress (>= 1 MiB) gets a fresh retry budget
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

    private suspend fun executeSingleStreamOnce(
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
                            }
                        )
                        NetworkConnectionFactory.registerTaskConnection(task.id, connection)
                        val responseCode = connection.responseCode
                        if (responseCode == HttpURLConnection.HTTP_UNAUTHORIZED ||
                            responseCode == HttpURLConnection.HTTP_FORBIDDEN ||
                            responseCode == HttpURLConnection.HTTP_GONE
                        ) {
                            throw ExpiredDownloadUrlException(
                                httpCode = responseCode,
                                message = "HTTP $responseCode: Link expired"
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

                        val contentType = connection.contentType?.lowercase(Locale.ROOT).orEmpty()
                        if (contentType.startsWith("text/html") && !stagingFile.name.removeSuffix(".part").endsWith(".html", ignoreCase = true)) {
                            throw IllegalStateException("Server returned HTML webpage instead of file")
                        }

                        val isPartialResponse = responseCode == HttpURLConnection.HTTP_PARTIAL
                        if (isPartialResponse) {
                            // Same guards as the multi-part path: the bytes must start where we resume,
                            // and belong to a file of the size we are assembling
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
                            if (raf.length() > 0L) {
                                raf.setLength(0L)
                            }
                        }

                        raf.seek(currentOffset)
                        connection.inputStream.use { input ->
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
                                    ((effectiveCap.toLong() * 1024L) / 16L)
                                        .coerceIn(2048L, maxAllowed)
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

    private data class RemoteResourceProbe(
        val responseCode: Int,
        val contentLength: Long,
        val supportsRanges: Boolean,
        val mimeType: String?,
        val dispositionFileName: String?,
        val latencyMs: Long,
        val detectedCdn: String?,
        val httpStatusLine: String?,
        val rawHeaders: String,
        val eTag: String?,
        val detectedManifestKind: String? = null,
        val detectedHtmlPage: Boolean = false
    )

    private fun formatFriendlyError(error: Throwable): String {
        val raw = error.message?.trim().orEmpty()
        // Media engine messages are already written for the user
        if (error is MediaFailure && raw.isNotBlank()) return raw.take(200)
        if (UserPreferencesManager.nerdModeEnabled.value && raw.isNotBlank()) {
            return raw.take(180)
        }
        val lower = raw.lowercase(Locale.ROOT)
        if (NetworkMonitor.isLocalStorageError(error)) {
            val fullDisk = generateSequence(error) { it.cause?.takeIf { c -> c !== it } }.take(6).any { t ->
                val m = t.message?.lowercase(Locale.ROOT).orEmpty()
                m.contains("enospc") || m.contains("no space left") || m.contains("not enough storage") ||
                    m.contains("edquot") || m.contains("quota")
            }
            return if (fullDisk) {
                "Storage full · Free up space, then tap Resume"
            } else {
                "Can't write to the download folder · Check the storage, then tap Resume"
            }
        }
        return when {
            error is UnknownHostException -> "Host unreachable · Check connection or DNS"
            error is SocketTimeoutException || lower.contains("timed out") || lower.contains("timeout") ->
                "Request timed out · Tap Resume to retry"
            error is SSLException -> "Secure connection failed"
            lower.contains("403") || lower.contains("forbidden") || lower.contains("sign in") ||
                lower.contains("login") || BLOCKED_WORDS.containsMatchIn(lower) || lower.contains("private") ||
                lower.contains("confirm you") ->
                "Site blocked access · Open in Browser and sign in, then retry"
            lower.contains("404") || lower.contains("unavailable") || lower.contains("removed") ->
                "File unavailable or removed"
            raw.isNotBlank() -> raw.take(120)
            else -> "Network error · Tap Resume to retry"
        }
    }

    private suspend fun tryAutoRefreshExpiredTask(task: DownloadTask): Boolean {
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

        // Media found on a web page: look it up on the page again (yt-dlp / playlist)
        if (task.extractorSourceUrl != null) {
            if (tryRefreshMediaTask(task)) return true
        }

        // Strategy 1: Re-unlock Debrid hoster link if original referer or URL is a Debrid link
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

    private suspend fun probeRemoteResourceWithRetry(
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
                return probeRemoteResource(url, cookies, userAgent, refererUrl, extraHeaders)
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

    private fun probeRemoteResource(
        url: String,
        cookies: String?,
        userAgent: String?,
        refererUrl: String?,
        extraHeaders: Map<String, String> = emptyMap()
    ): RemoteResourceProbe {
        var connection: HttpURLConnection? = null
        try {
            val startNano = System.nanoTime()
            connection = NetworkConnectionFactory.openFollowingRedirects(
                rawUrl = url,
                method = "GET",
                rangeHeader = "bytes=0-511",
                cookies = cookies,
                userAgent = userAgent,
                refererUrl = refererUrl,
                readTimeoutMs = 15_000,
                extraHeaders = extraHeaders,
                // Always walks the full chain (validates the link), then lets the parts start at its end
                redirectCache = NetworkConnectionFactory.RedirectCache.REFRESH
            )

            var code = connection.responseCode
            var latencyMs = ((System.nanoTime() - startNano) / 1_000_000L).coerceAtLeast(1L)
            var usedHeadFallback = false

            if (code == 416 || code == HttpURLConnection.HTTP_BAD_METHOD || code == HttpURLConnection.HTTP_NOT_IMPLEMENTED) {
                connection.disconnect()
                val retryStartNano = System.nanoTime()
                connection = NetworkConnectionFactory.openFollowingRedirects(
                    rawUrl = url,
                    method = "HEAD",
                    rangeHeader = null,
                    cookies = cookies,
                    userAgent = userAgent,
                    refererUrl = refererUrl,
                    readTimeoutMs = 15_000,
                    extraHeaders = extraHeaders
                )
                code = connection.responseCode
                latencyMs = ((System.nanoTime() - retryStartNano) / 1_000_000L).coerceAtLeast(1L)
                usedHeadFallback = true
            }
            if (code == 429 || code == HttpURLConnection.HTTP_UNAVAILABLE) {
                throw RetryableHttpException(
                    httpCode = code,
                    retryAfterMs = NetworkConnectionFactory.parseRetryAfterMs(connection, 2_500L),
                    message = "HTTP $code during probe"
                )
            }

            val acceptRanges = connection.getHeaderField("Accept-Ranges")
            val contentRange = connection.getHeaderField("Content-Range")
            val supportsRange = code == HttpURLConnection.HTTP_PARTIAL ||
                acceptRanges?.contains("bytes", ignoreCase = true) == true ||
                contentRange != null

            val totalLength = when {
                contentRange != null && contentRange.contains("/") -> {
                    contentRange.substringAfterLast("/").trim().toLongOrNull() ?: -1L
                }
                else -> connection.contentLengthLong
            }

            val contentType = connection.contentType?.substringBefore(";")?.trim()
            val dispositionName = MdmFileUtils.parseContentDispositionFileName(
                connection.getHeaderField("Content-Disposition")
            )
            val headerFields = connection.headerFields
            val (statusLine, formattedHeaders) = MdmFileUtils.formatResponseHeaders(headerFields)
            val finalUrlStr = NetworkConnectionFactory.finalUrlOf(connection) ?: url
            val detectedCdn = MdmFileUtils.detectCdnFromHeaders(headerFields, finalUrlStr)
            val eTag = connection.getHeaderField("ETag")?.trim()

            // Sniff up to 512 magic bytes from the single-packet Range response to catch
            // disguised HLS/DASH manifests (.txt/.png/extensionless) and HTTP-200 HTML block pages.
            var detectedManifestKind: String? = null
            var detectedHtmlPage = contentType?.startsWith("text/html", ignoreCase = true) == true

            if (!usedHeadFallback && code in 200..299 && detectedManifestKind == null) {
                runCatching {
                    val buf = ByteArray(512)
                    val input = connection.inputStream
                    var totalRead = 0
                    while (totalRead < buf.size) {
                        val n = input.read(buf, totalRead, buf.size - totalRead)
                        if (n <= 0) break
                        totalRead += n
                    }
                    if (totalRead > 0) {
                        val headText = String(buf, 0, totalRead, Charsets.UTF_8)
                            .removePrefix("\uFEFF")
                            .trimStart()
                        val headUpper = headText.uppercase(Locale.ROOT)
                        val headLower = headText.lowercase(Locale.ROOT)
                        when {
                            headUpper.startsWith("#EXTM3U") ||
                                headUpper.contains("#EXT-X-TARGETDURATION") ||
                                headUpper.contains("#EXT-X-STREAM-INF") ||
                                headUpper.contains("#EXT-X-VERSION") -> {
                                detectedManifestKind = "HLS"
                            }
                            headUpper.startsWith("<MPD") ||
                                (headUpper.contains("<MPD") && headLower.contains("urn:mpeg:dash")) -> {
                                detectedManifestKind = "DASH"
                            }
                            headLower.startsWith("<!doctype html") ||
                                headLower.startsWith("<html") ||
                                headLower.startsWith("<head") ||
                                headLower.startsWith("<body") ||
                                headLower.startsWith("<script") ||
                                headLower.contains("just a moment...") ||
                                headLower.contains("attention required! | cloudflare") ||
                                headLower.contains("cf-browser-verification") -> {
                                detectedHtmlPage = true
                            }
                        }
                    }
                }
            }

            return RemoteResourceProbe(
                responseCode = code,
                contentLength = totalLength,
                supportsRanges = supportsRange,
                mimeType = contentType,
                dispositionFileName = dispositionName,
                latencyMs = latencyMs,
                detectedCdn = detectedCdn,
                httpStatusLine = statusLine,
                rawHeaders = formattedHeaders,
                eTag = eTag,
                detectedManifestKind = detectedManifestKind,
                detectedHtmlPage = detectedHtmlPage
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun isDirectoryWritable(dir: File): Boolean {
        val now = System.currentTimeMillis()
        val key = dir.absolutePath
        writableDirCache[key]?.let { (cachedAt, ok) ->
            if (now - cachedAt < 30_000L && dir.exists()) return ok
        }
        val ok = runCatching {
            if (!dir.exists() && !dir.mkdirs()) return@runCatching false
            val probe = File(dir, ".opd_write_probe_${System.nanoTime()}")
            if (probe.createNewFile()) {
                probe.delete()
                true
            } else {
                false
            }
        }.getOrDefault(false)
        writableDirCache[key] = now to ok
        return ok
    }

    private fun resolveDestinationFile(
        cleanFileName: String,
        category: DownloadCategory,
        customDirectoryPath: String? = null,
        useCategorySubfolder: Boolean = true,
        extraReservedPaths: Set<String> = emptySet()
    ): File {
        val cleanCustom = customDirectoryPath?.trim()?.takeIf { it.isNotBlank() }
        val configuredRoot = File(cleanCustom ?: UserPreferencesManager.downloadDirectory.value)
        val appFallbackRoot = appContext?.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
            ?: configuredRoot

        val targetDir = if (!useCategorySubfolder) {
            when {
                isDirectoryWritable(configuredRoot) -> configuredRoot
                else -> {
                    if (appFallbackRoot.absolutePath != configuredRoot.absolutePath) warnStorageFallback(configuredRoot)
                    val categoryUnderApp = File(appFallbackRoot, category.folderName)
                    if (isDirectoryWritable(categoryUnderApp)) categoryUnderApp else appFallbackRoot
                }
            }
        } else {
            val categoryUnderConfigured = File(configuredRoot, category.folderName)
            when {
                isDirectoryWritable(categoryUnderConfigured) -> categoryUnderConfigured
                isDirectoryWritable(configuredRoot) -> configuredRoot
                else -> {
                    if (appFallbackRoot.absolutePath != configuredRoot.absolutePath) warnStorageFallback(configuredRoot)
                    val categoryUnderApp = File(appFallbackRoot, category.folderName)
                    if (isDirectoryWritable(categoryUnderApp)) categoryUnderApp else appFallbackRoot
                }
            }
        }
        val baseName = cleanFileName.substringBeforeLast(".", cleanFileName)
        val extension = cleanFileName.substringAfterLast(".", "")
        var candidate = File(targetDir, cleanFileName)
        var counter = 1

        val activePaths = _activeDownloads.value.map { it.destinationPath }.toHashSet()
        while (candidate.exists() ||
            File("${candidate.absolutePath}.part").exists() ||
            File("${candidate.absolutePath}.vpart").exists() ||
            File("${candidate.absolutePath}.apart").exists() ||
            candidate.absolutePath in activePaths ||
            candidate.absolutePath in extraReservedPaths
        ) {
            val numberedName = if (extension.isNotEmpty() && extension != cleanFileName) {
                "${baseName}_($counter).$extension"
            } else {
                "${baseName}_($counter)"
            }
            candidate = File(targetDir, numberedName)
            counter++
        }
        return candidate
    }

    private fun sanitizeFileName(rawName: String): String {
        val stripped = rawName
            .replace(Regex("[\u0000-\u001F\u007F\u202A-\u202E\u2066-\u2069]"), "")
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), "_")
            .trim('_', '.', ' ')
        if (stripped.isEmpty()) return ""

        // Enforce <= 210 UTF-8 bytes so appending ".part" / ".apart.ok" never exceeds 255-byte FS limit (ENAMETOOLONG)
        if (stripped.toByteArray(Charsets.UTF_8).size <= 210) return stripped
        val dotIdx = stripped.lastIndexOf('.')
        val ext = if (dotIdx > 0 && stripped.length - dotIdx <= 12) stripped.substring(dotIdx) else ""
        val stem = if (ext.isNotEmpty()) stripped.substring(0, dotIdx) else stripped
        val extBytes = ext.toByteArray(Charsets.UTF_8).size
        val maxStemBytes = (210 - extBytes).coerceAtLeast(16)
        val sb = StringBuilder()
        var used = 0
        for (ch in stem) {
            val b = ch.toString().toByteArray(Charsets.UTF_8).size
            if (used + b > maxStemBytes) break
            sb.append(ch)
            used += b
        }
        return (sb.toString().trim('_', '.') + ext).ifBlank { stripped.take(64) }
    }

    private fun decodePercentSequencesSafe(raw: String): String {
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '%' && i + 2 < raw.length) {
                val hex = raw.substring(i + 1, i + 3)
                val code = hex.toIntOrNull(16)
                if (code != null) {
                    val bytes = mutableListOf(code.toByte())
                    var j = i + 3
                    while (j + 2 < raw.length && raw[j] == '%') {
                        val nextCode = raw.substring(j + 1, j + 3).toIntOrNull(16) ?: break
                        bytes.add(nextCode.toByte())
                        j += 3
                    }
                    out.append(String(bytes.toByteArray(), Charsets.UTF_8))
                    i = j
                    continue
                }
            }
            out.append(ch)
            i++
        }
        return out.toString()
    }

    private fun resolveCleanFileName(url: String, customTitle: String?): String {
        val rawCandidate = customTitle?.takeIf { it.isNotBlank() } ?: run {
            val pathPart = url.substringBefore("?").substringBefore("#")
            val decoded = runCatching { decodePercentSequencesSafe(pathPart) }.getOrDefault(pathPart)
            decoded.substringAfterLast("/").ifBlank { "getter_download_${System.currentTimeMillis()}.bin" }
        }

        val sanitized = sanitizeFileName(rawCandidate)
            .ifBlank { "getter_download_${System.currentTimeMillis()}.bin" }

        return if (sanitized.contains(".")) {
            sanitized
        } else {
            val ext = MdmFileUtils.extractMatchedMdmExtension(url) ?: "bin"
            "$sanitized.$ext"
        }
    }

    private fun inferMimeType(fileName: String, url: String): String {
        val ext = fileName.substringAfterLast(".", "").lowercase(Locale.ROOT)
        val fromExt = if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: MdmFileUtils.guessMimeTypeFromExtension(ext)
        } else {
            null
        }
        if (!fromExt.isNullOrBlank() && fromExt != "application/octet-stream") return fromExt
        return MdmFileUtils.guessMimeTypeFromUrl(url)
    }

    private fun updateInMemoryTask(id: String, transform: (DownloadTask) -> DownloadTask) {
        _activeDownloads.update { currentList ->
            currentList.map { task ->
                if (task.id == id) transform(task) else task
            }
        }
    }

    private fun DownloadTask.toEntity(updatedAt: Long = System.currentTimeMillis()): DownloadTaskEntity {
        return DownloadTaskEntity(
            id = id,
            title = title,
            url = url,
            refererUrl = refererUrl,
            totalBytes = totalBytes,
            downloadedBytes = downloadedBytes,
            status = status.name,
            category = category.name,
            mimeType = mimeType,
            destinationPath = destinationPath,
            cookies = cookies,
            userAgent = userAgent,
            requestedThreads = requestedThreads,
            supportsRanges = supportsRanges,
            speedLimitKbps = speedLimitKbps,
            errorCode = errorCode,
            errorMessage = errorMessage,
            serverLatencyMs = serverLatencyMs,
            detectedCdn = detectedCdn,
            httpStatusLine = httpStatusLine,
            rawResponseHeaders = rawResponseHeaders,
            serverETag = serverETag,
            companionAudioUrl = companionAudioUrl,
            mergeContainer = mergeContainer,
            extractorSourceUrl = extractorSourceUrl,
            downloadMode = downloadMode,
            thumbnailUrl = thumbnailUrl,
            destinationTreeUri = destinationTreeUri,
            scheduledStartTime = scheduledStartTime,
            customHeadersJson = customHeadersJson,
            createdAt = createdAt,
            updatedAt = updatedAt,
            priority = priority.code
        )
    }

    private fun DownloadTaskEntity.toDomainTask(): DownloadTask {
        return DownloadTask(
            id = id,
            title = title,
            url = url,
            refererUrl = refererUrl,
            totalBytes = totalBytes,
            downloadedBytes = downloadedBytes,
            speedBytesPerSec = 0L,
            activeThreads = requestedThreads,
            status = DownloadStatus.fromName(status),
            category = DownloadCategory.fromName(category),
            mimeType = mimeType,
            destinationPath = destinationPath,
            cookies = cookies,
            userAgent = userAgent,
            requestedThreads = requestedThreads,
            supportsRanges = supportsRanges,
            speedLimitKbps = speedLimitKbps,
            errorCode = errorCode,
            errorMessage = errorMessage,
            serverLatencyMs = serverLatencyMs,
            detectedCdn = detectedCdn,
            httpStatusLine = httpStatusLine,
            rawResponseHeaders = rawResponseHeaders,
            serverETag = serverETag,
            companionAudioUrl = companionAudioUrl,
            mergeContainer = mergeContainer,
            extractorSourceUrl = extractorSourceUrl,
            downloadMode = downloadMode,
            thumbnailUrl = thumbnailUrl,
            destinationTreeUri = destinationTreeUri,
            scheduledStartTime = scheduledStartTime,
            customHeadersJson = customHeadersJson,
            createdAt = createdAt,
            priority = TransferPriority.fromCode(priority)
        )
    }

    fun isStreamableMediaTask(task: DownloadTask): Boolean {
        if (task.status == DownloadStatus.COMPLETED ||
            task.status == DownloadStatus.FAILED ||
            task.status == DownloadStatus.NEEDS_REFRESH
        ) {
            return false
        }
        if (task.mimeType.startsWith("image/", ignoreCase = true)) return false
        return task.category == DownloadCategory.VIDEO ||
            task.category == DownloadCategory.MUSIC ||
            TorrentFileHelper.isPlayableMediaName(task.title)
    }

    fun reportStreamPlayhead(taskId: String, trackType: String, byteOffset: Long) {
        if (byteOffset < 0L) return
        activeStreamPlayheads["$taskId:$trackType"] = StreamPlayheadHint(
            byteOffset = byteOffset,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    /**
     * True while this task's segment workers are running and the scheduler moves them to whatever the
     * player reads next. The stream bridge then waits briefly for those bytes to land on disk instead of
     * fetching them a second time over a separate upstream connection.
     */
    fun canSteerSegmentsToPlayhead(taskId: String): Boolean = streamSteerableTasks.contains(taskId)

    fun clearStreamPlayhead(taskId: String) {
        activeStreamPlayheads.remove("$taskId:MAIN")
        activeStreamPlayheads.remove("$taskId:VIDEO")
        activeStreamPlayheads.remove("$taskId:AUDIO")
    }

    fun isOffsetNearActiveWriteFrontier(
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

    fun isTaskIncompleteForStreaming(taskId: String): Boolean {
        val t = _activeDownloads.value.firstOrNull { it.id == taskId } ?: return true
        return t.status != DownloadStatus.COMPLETED
    }

    fun getWrittenRangesSnapshot(taskId: String, trackType: String, stagingFile: File): List<LongRange> {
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

    fun refreshSessionUrlsForStreaming(taskId: String): DirectStreamSession? {
        val ctx = appContext ?: return null
        val cur = _activeDownloads.value.firstOrNull { it.id == taskId } ?: return null
        val refreshedOk = runCatching {
            kotlinx.coroutines.runBlocking { tryAutoRefreshExpiredTask(cur) }
        }.getOrDefault(false)
        if (!refreshedOk) return null
        val updated = _activeDownloads.value.firstOrNull { it.id == taskId } ?: return null
        return buildDirectStreamSession(ctx, updated, tokenOverride = "")
    }

    fun cancelDirectStreamPrep() {
        activeDirectStreamPrepJob?.cancel()
        activeDirectStreamPrepJob = null
        _directStreamPrepState.value = null
    }

    fun streamMediaDownload(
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
                        android.widget.Toast.makeText(appCtx, "Unable to open live stream yet", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }

                val registered = DirectMediaStreamServer.registerAndGetStreamTarget(appCtx, sessionSpec)

                if (registered == null) {
                    withContext(Dispatchers.Main) {
                        android.widget.Toast.makeText(appCtx, "Unable to start local stream bridge", android.widget.Toast.LENGTH_SHORT).show()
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
                        val chooser = Intent.createChooser(viewIntent, "Stream ${target.title}").apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        val opened = runCatching { context.startActivity(chooser) }.isSuccess
                        if (!opened) {
                            android.widget.Toast.makeText(
                                appCtx,
                                "Install VLC Media Player to stream live downloads",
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

    private fun buildDirectStreamSession(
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

    private fun notifyServiceStateChanged() {
        val ctx = appContext ?: return
        val hasDownloading = _activeDownloads.value.any {
            it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.MERGING
        }
        val hasPaused = _activeDownloads.value.any { it.status == DownloadStatus.PAUSED }

        val serviceAction = when {
            hasDownloading || hasPaused -> DownloadForegroundService.ACTION_SYNC_STATE
            else -> DownloadForegroundService.ACTION_STOP_IF_IDLE
        }

        if (hasDownloading) {
            // Reports a blocked background start to the user instead of swallowing it
            ForegroundServiceLauncher.start(ctx, serviceAction)
        } else if (DownloadForegroundService.isRunning) {
            runCatching {
                ctx.startService(Intent(ctx, DownloadForegroundService::class.java).apply {
                    action = serviceAction
                })
            }
        }
    }
}
