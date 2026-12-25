@file:OptIn(kotlinx.coroutines.FlowPreview::class)

package com.getter.core

import android.content.Context
import android.content.Intent
import com.getter.data.AppDatabase
import com.getter.data.DownloadDao
import com.getter.data.DownloadSegmentEntity
import com.getter.data.DownloadTaskEntity
import com.getter.service.DownloadForegroundService
import com.getter.service.ForegroundServiceLauncher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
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
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import com.getter.media.MediaDownloadMode
import com.getter.media.MediaDownloader
import kotlin.math.max
import kotlin.math.min

object DownloadManagerCore {

    const val DEFERRED_QUEUE_MESSAGE = "Queued · Waiting to start"
    const val INTERRUPTED_MESSAGE = "Interrupted by Android · Resumes automatically"
    const val TIME_LIMIT_MESSAGE = "Paused by Android's time limit · Open Getter to resume"
    const val LIVE_BROADCAST_MESSAGE = "Live broadcasts can't be downloaded. Try again after the stream ends."
    internal const val DB_SEGMENT_SYNC_INTERVAL_MS = 1_500L
    internal const val DB_SEGMENT_SYNC_MIN_BYTES = 2L * 1024L * 1024L

    private val unhandledCoroutineErrorHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            android.util.Log.e("GetterCore", "Uncaught coroutine error", throwable)
        }
    }

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + unhandledCoroutineErrorHandler)
    private val queueMutex = Mutex()

    internal val _activeDownloads = MutableStateFlow<List<DownloadTask>>(emptyList())
    val activeDownloads: StateFlow<List<DownloadTask>> = _activeDownloads.asStateFlow()

    private val _liveSegments = MutableStateFlow<Map<String, List<SegmentSnapshot>>>(emptyMap())
    val liveSegments: StateFlow<Map<String, List<SegmentSnapshot>>> = _liveSegments.asStateFlow()

    internal val _refreshingTaskId = MutableStateFlow<String?>(null)
    val refreshingTaskId: StateFlow<String?> = _refreshingTaskId.asStateFlow()

    private val _scheduleBannerText = MutableStateFlow<String?>(null)
    val scheduleBannerText: StateFlow<String?> = _scheduleBannerText.asStateFlow()

    internal val _directStreamPrepState = MutableStateFlow<DirectStreamPrepState?>(null)
    val directStreamPrepState: StateFlow<DirectStreamPrepState?> = _directStreamPrepState.asStateFlow()

    @Volatile
    internal var activeDirectStreamPrepJob: Job? = null

    val networkState: StateFlow<NetworkSnapshot>
        get() = NetworkMonitor.networkState

    internal val runningJobs = ConcurrentHashMap<String, Job>()
    internal val taskByteCounters = ConcurrentHashMap<String, AtomicLong>()
    internal val runtimeOverlays = ConcurrentHashMap<String, RuntimeTaskOverlay>()

    // Connections currently open for each task, across all its tracks (video and audio download at
    // the same time), so one connection can be compared with the average of its peers.
    internal val liveSegmentConnections = ConcurrentHashMap<String, Int>()

    internal fun adjustLiveSegmentConnections(taskId: String, delta: Int) {
        liveSegmentConnections.compute(taskId) { _, current ->
            val next = (current ?: 0) + delta
            if (next <= 0) null else next
        }
    }
    internal val hasExplicitTitle = ConcurrentHashMap<String, Boolean>()
    internal val activeSegmentTracks = ConcurrentHashMap<String, List<LiveSegmentTrack>>()
    internal val activeAudioSegmentTracks = ConcurrentHashMap<String, List<LiveSegmentTrack>>()
    internal val autoResumeReasons = PersistentReasonMap<AutoPauseReason>(
        prefsName = "getter_auto_resume_state",
        key = "http_auto_pause_reasons"
    ) { name -> AutoPauseReason.entries.firstOrNull { it.name == name } }
    internal val bypassDataLimitsTaskIds = ConcurrentHashMap.newKeySet<String>()
    internal val autoRefreshAttemptsByTaskId = ConcurrentHashMap<String, Int>()
    private val mediaWorkSwept = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile
    var tasksLoaded = false
        private set
    internal val offlineRetryCountsByTaskId = ConcurrentHashMap<String, Int>()
    internal val taskCellularUsedBytes = ConcurrentHashMap<String, AtomicLong>()
    internal val transientStageMessages = ConcurrentHashMap<String, String>()
    internal val writableDirCache = ConcurrentHashMap<String, Pair<Long, Boolean>>()
    private val taskControlEpochs = ConcurrentHashMap<String, AtomicLong>()
    internal val terminatingJobs = ConcurrentHashMap<String, Job>()
    private val pauseHolds = PauseHolds()
    internal val activeStreamPlayheads = ConcurrentHashMap<String, StreamPlayheadHint>()
    internal val streamSteerableTasks: MutableSet<String> = ConcurrentHashMap.newKeySet()
    internal const val STREAM_PLAYHEAD_TTL_MS = 20_000L
    internal const val RETRY_BUDGET_REFUND_BYTES = 1L * 1024L * 1024L

    internal fun currentTaskEpoch(taskId: String): Long =
        taskControlEpochs[taskId]?.get() ?: 0L

    private fun bumpTaskEpoch(taskId: String): Long =
        taskControlEpochs.computeIfAbsent(taskId) { AtomicLong(0L) }.incrementAndGet()

    /** Stops a task's running job the same way pause does: invalidate it, cancel it, drop its sockets. */
    internal fun stopRunningJob(taskId: String) {
        bumpTaskEpoch(taskId)
        val oldJob = runningJobs.remove(taskId)
        if (oldJob != null) {
            terminatingJobs[taskId] = oldJob
            oldJob.cancel()
        }
        NetworkConnectionFactory.cancelTaskConnections(taskId)
    }

    internal val globalTokenBucket = TokenBucketLimiter(0)
    internal val taskTokenBuckets = ConcurrentHashMap<String, TokenBucketLimiter>()
    internal val userTaskLimitKbps = ConcurrentHashMap<String, Int>()
    internal val fairShareKbps = ConcurrentHashMap<String, Int>()
    private val fairShareAllocator = FairShareAllocator()

    private val initialized = AtomicBoolean(false)
    private val initRecoveryDeferred = CompletableDeferred<Unit>()

    @Volatile
    internal var appContext: Context? = null

    @Volatile
    internal var downloadDao: DownloadDao? = null

    suspend fun awaitInitialized() {
        initRecoveryDeferred.await()
    }

    private val firstTaskListLoaded = CompletableDeferred<Unit>()

    /** Waits until the in-memory task list has been read from the database at least once. */
    suspend fun awaitTaskListLoaded() {
        initRecoveryDeferred.await()
        firstTaskListLoaded.await()
    }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        UserPreferencesManager.init(appCtx)
        I18n.init(appCtx)
        NetworkMonitor.init(appCtx)
        refreshDynamicRateLimits()
        refreshSchedulerState()

        if (initialized.get()) return
        synchronized(this) {
            if (initialized.get()) return
            val db = AppDatabase.getInstance(appCtx)
            val dao = db.downloadDao()
            downloadDao = dao
            autoResumeReasons.attach(appCtx)
            DownloadScheduler.syncScheduleAlarms(appCtx)
            initialized.set(true)

            scope.launch {
                try {
                    val interruptedIds = runCatching { dao.getInterruptedTaskIds() }.getOrDefault(emptyList())
                    dao.recoverInterruptedDownloadsToPaused()
                    runCatching { restoreAutoResumeStateAfterStart(dao, interruptedIds) }
                } finally {
                    initRecoveryDeferred.complete(Unit)
                }

                launch {
                    var lastGen = -1L
                    NetworkMonitor.networkState.collectLatest { snap ->
                        if (lastGen != -1L && snap.networkGeneration != lastGen) {
                            DnsOverHttpsResolver.clearCache()
                            BandwidthCoordinator.reset()
                            if (snap.isConnected) {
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

                launch { runFairShareLoop() }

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
                    firstTaskListLoaded.complete(Unit)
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
                        it.downloadMode != MediaDownloadMode.HLS && it.downloadMode != MediaDownloadMode.YTDLP &&
                        (it.title.equals(cleanCaptured, ignoreCase = true) ||
                            it.title.substringBeforeLast(".").equals(cleanCaptured.substringBeforeLast("."), ignoreCase = true))
                }
            }
        } ?: return false
        // A stream (HLS) or yt-dlp download can't take a plain file link in place of its stream; it is
        // refreshed through "Download video" instead (refreshMediaTaskFromPicker).
        if (candidateTask.downloadMode == MediaDownloadMode.HLS || candidateTask.downloadMode == MediaDownloadMode.YTDLP) {
            return false
        }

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
        stopRunningJob(taskId)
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
        // From the pre-flight dialog: whether the user typed the name. A name it only pre-filled from the
        // address can still be replaced by the server's file name once the download starts.
        nameChosenByUser: Boolean? = null,
        context: Context? = null
    ): String {
        context?.let { init(it) }

        val taskId = UUID.randomUUID().toString()
        val sanitizedThreads = threads.coerceIn(1, 32)
        val explicitNameProvided = nameChosenByUser ?: (!customTitle.isNullOrBlank() || overrideCategory != null)
        hasExplicitTitle[taskId] = explicitNameProvided

        val resolvedTitle = resolveCleanFileName(url, customTitle ?: preFlight?.resolvedFileName, preFlight?.mimeType)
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
        // Same as a single download: a save folder picked through the system picker gets the finished files.
        val treeUri = UserPreferencesManager.downloadDirectoryTreeUri.value?.takeIf { it.isNotBlank() }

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
                destinationTreeUri = treeUri,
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
        val torrentsActive = effectiveKbps > 0 &&
            runCatching { com.getter.torrent.TorrentEngineManager.hasActiveTorrentDownloads() }.getOrDefault(false)
        val target = BandwidthCoordinator.directLimitKbps(effectiveKbps, torrentsActive)
        val current = globalTokenBucket.getRateKbps()
        if (BandwidthCoordinator.shouldApplyLimit(current, target)) {
            globalTokenBucket.setRateKbps(target, keepPacing = current > 0)
        }
    }

    fun onNetworkOrPolicyChanged() {
        refreshDynamicRateLimits()
        refreshSchedulerState()
        scope.launch {
            enforceNetworkAndDataPolicy()
        }
        com.getter.torrent.TorrentEngineManager.onNetworkOrPolicyChanged()
    }

    fun isStreamUpstreamAllowed(taskId: String): Boolean {
        val task = _activeDownloads.value.firstOrNull { it.id == taskId } ?: return true
        if (task.status == DownloadStatus.COMPLETED) return true
        return evaluateDataPolicyBlockReason(task.totalBytes, taskId) == null
    }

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

    fun hasAutoResumePending(): Boolean {
        return _activeDownloads.value.any { task ->
            if (task.status != DownloadStatus.PAUSED) return@any false
            when (autoResumeReasons[task.id]) {
                null -> false
                AutoPauseReason.OFFLINE -> UserPreferencesManager.autoResumeOnReconnect.value
                // Neither resumes while the service waits in standby: they need the app opened or a
                // fresh service start (see resumeDeferredSuspend).
                AutoPauseReason.TIME_LIMIT, AutoPauseReason.INTERRUPTED -> false
                else -> true
            }
        }
    }

    /**
     * @param resumeInterrupted also restart transfers the last process left running (only when a
     *   foreground service can run: the app is open or the service just started).
     * @param resumeTimeLimited also restart transfers paused by Android's dataSync time limit (only when
     *   the user opened the app, which resets that limit).
     */
    fun resumePendingBackgroundWork(resumeInterrupted: Boolean = false, resumeTimeLimited: Boolean = false) {
        scope.launch {
            awaitInitialized()
            val inScheduleWindow = UserPreferencesManager.schedulerEnabled.value &&
                DownloadScheduler.isWithinScheduleWindow(
                    UserPreferencesManager.schedulerStartMinute.value,
                    UserPreferencesManager.schedulerEndMinute.value
                )
            if (inScheduleWindow) {
                resumeScheduledQueueSuspend()
            }
            checkAndStartScheduledTasksSuspend()
            if (resumeInterrupted || resumeTimeLimited) {
                resumeDeferredSuspend(resumeInterrupted, resumeTimeLimited)
            }
            enforceNetworkAndDataPolicy()
            pumpQueue()
        }
    }

    fun hasInterruptedWork(): Boolean {
        if (!UserPreferencesManager.resumeInterruptedTransfers.value) return false
        return _activeDownloads.value.any {
            it.status == DownloadStatus.PAUSED && autoResumeReasons[it.id] == AutoPauseReason.INTERRUPTED
        }
    }

    /**
     * Runs once per process start, after interrupted tasks were rewritten to PAUSED. Keeps saved auto-pause
     * reasons only for tasks that are still paused, and marks the tasks the last process left running as
     * interrupted so they resume. Tasks the user paused were PAUSED already, so they are never touched.
     */
    private suspend fun restoreAutoResumeStateAfterStart(dao: DownloadDao, interruptedIds: List<String>) {
        val pausedIds = dao.getAllTasksOnce()
            .filter { it.status == DownloadStatus.PAUSED.name }
            .mapTo(HashSet()) { it.id }
        autoResumeReasons.retainOnly(pausedIds)
        if (interruptedIds.isEmpty() || !UserPreferencesManager.resumeInterruptedTransfers.value) return
        for (id in interruptedIds) {
            if (id !in pausedIds) continue
            autoResumeReasons[id] = AutoPauseReason.INTERRUPTED
            dao.updateTaskStatus(id, DownloadStatus.PAUSED.name, null, INTERRUPTED_MESSAGE)
        }
    }

    /** Requeues tasks paused by the time limit or by process death. The queue re-checks data rules. */
    private suspend fun resumeDeferredSuspend(resumeInterrupted: Boolean, resumeTimeLimited: Boolean) {
        val dao = downloadDao ?: return
        val schedulerOn = UserPreferencesManager.schedulerEnabled.value
        val outsideScheduleWindow = schedulerOn && !DownloadScheduler.isWithinScheduleWindow(
            UserPreferencesManager.schedulerStartMinute.value,
            UserPreferencesManager.schedulerEndMinute.value
        )
        val resumeInterruptedAllowed = UserPreferencesManager.resumeInterruptedTransfers.value
        val heldForSchedule = mutableListOf<String>()
        for (task in _activeDownloads.value) {
            if (task.status != DownloadStatus.PAUSED) continue
            val reason = autoResumeReasons[task.id] ?: continue
            if (reason != AutoPauseReason.INTERRUPTED && reason != AutoPauseReason.TIME_LIMIT) continue
            if (reason == AutoPauseReason.INTERRUPTED && !resumeInterruptedAllowed) {
                // The setting was turned off after the interruption: leave it as a normal paused task.
                autoResumeReasons.remove(task.id)
                updateInMemoryTask(task.id) { it.copy(errorMessage = null) }
                dao.updateTaskStatus(task.id, DownloadStatus.PAUSED.name, null, null)
                continue
            }
            val eligible = (reason == AutoPauseReason.INTERRUPTED && resumeInterrupted) ||
                (reason == AutoPauseReason.TIME_LIMIT && resumeTimeLimited)
            if (!eligible) continue
            autoResumeReasons.remove(task.id)
            if (outsideScheduleWindow) {
                // It was running inside the download window; hand it to the scheduler instead of
                // starting it outside the window.
                heldForSchedule += task.id
                val resumesAt = DownloadScheduler.formatMinuteOfDay(UserPreferencesManager.schedulerStartMinute.value)
                val notice = "Paused by schedule · Resumes at $resumesAt"
                updateInMemoryTask(task.id) { it.copy(errorMessage = notice) }
                dao.updateTaskStatus(task.id, DownloadStatus.PAUSED.name, null, notice)
                continue
            }
            requeueTaskSilently(dao, task)
        }
        if (heldForSchedule.isNotEmpty()) {
            writeSchedulerPausedIds(readSchedulerPausedIds() + heldForSchedule)
        }
    }

    /**
     * Android's dataSync time limit ran out: stop every running task the same way a pause does, and wait
     * until each one has saved its progress. They are marked so they resume when the user opens Getter.
     */
    suspend fun pauseForTimeLimitSuspend() {
        awaitInitialized()
        val active = _activeDownloads.value.filter {
            it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.MERGING
        }
        if (active.isEmpty()) return
        // Queued tasks first, so pausing a running task can't hand its slot to one of them.
        val ordered = active.sortedBy { if (it.status == DownloadStatus.QUEUED) 0 else 1 }
        for (task in ordered) {
            // Sockets close at once either way; not waiting keeps the queued-first order quick.
            pauseDownloadSuspend(task.id, awaitStop = false)
            autoResumeReasons[task.id] = AutoPauseReason.TIME_LIMIT
            updateInMemoryTask(task.id) { it.copy(errorMessage = TIME_LIMIT_MESSAGE) }
            downloadDao?.updateTaskStatus(task.id, DownloadStatus.PAUSED.name, null, TIME_LIMIT_MESSAGE)
        }
    }

    /** [onNetworkOrPolicyChanged] for callers that must wait for the work, such as a broadcast receiver. */
    suspend fun onNetworkOrPolicyChangedSuspend() {
        refreshDynamicRateLimits()
        refreshSchedulerState()
        enforceNetworkAndDataPolicy()
        com.getter.torrent.TorrentEngineManager.onNetworkOrPolicyChangedSuspend()
    }

    internal fun evaluateDataPolicyBlockReason(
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

    internal suspend fun enforceNetworkAndDataPolicy() {
        val dao = downloadDao ?: return
        val snap = NetworkMonitor.currentSnapshot(appContext)
        val currentTasks = _activeDownloads.value

        for (task in currentTasks) {
            if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED) {
                val block = evaluateDataPolicyBlockReason(task.totalBytes, task.id)
                if (block != null) {
                    autoPauseTaskForPolicy(task.id, block.first, block.second)
                }
            }
        }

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
                // Resumed by resumeDeferredSuspend only, when a foreground service is allowed again.
                AutoPauseReason.TIME_LIMIT,
                AutoPauseReason.INTERRUPTED -> Unit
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
        // Same stop as a manual pause: invalidate the job, cancel it and close its sockets at once,
        // so no more data is used after a Wi-Fi-only or data-cap pause.
        stopRunningJob(id)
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

    internal fun trackTransferredBytes(taskId: String, deltaBytes: Long) {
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

    fun setTaskSpeedLimit(taskId: String, kbps: Int) {
        val sanitized = kbps.coerceAtLeast(0)
        setUserTaskLimit(taskId, sanitized)
        updateInMemoryTask(taskId) { it.copy(speedLimitKbps = sanitized) }
        scope.launch {
            downloadDao?.updateTaskSpeedLimit(taskId, sanitized, System.currentTimeMillis())
        }
    }

    fun setTaskPriority(taskIds: Collection<String>, priority: TransferPriority) {
        val ids = taskIds.toList()
        if (ids.isEmpty()) return
        ids.forEach { id -> updateInMemoryTask(id) { it.copy(priority = priority) } }
        scope.launch {
            val now = System.currentTimeMillis()
            ids.forEach { id -> downloadDao?.updateTaskPriority(id, priority.code, now) }
            if (priority == TransferPriority.HIGH) pumpQueue()
        }
    }

    internal fun setUserTaskLimit(taskId: String, kbps: Int) {
        val sanitized = kbps.coerceAtLeast(0)
        if (sanitized > 0) userTaskLimitKbps[taskId] = sanitized else userTaskLimitKbps.remove(taskId)
        applyTaskBucketRate(taskId, keepPacing = false)
    }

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

    private val stallDetector = DownloadStallDetector()

    /** Reopens the connections of a download that has all but stopped; its workers carry on where they were. */
    private fun reconnectIfStalled(task: DownloadTask, totalBytes: Long) {
        if (!NetworkMonitor.currentSnapshot(appContext).isConnected) {
            stallDetector.reset(task.id)
            return
        }
        val limits = listOf(globalTokenBucket.getRateKbps(), userTaskLimitKbps[task.id] ?: 0).filter { it > 0 }
        val limitBps = (limits.minOrNull() ?: 0).toLong() * 1024L
        // elapsedRealtime: changing the phone's clock must not look like a stall.
        if (!stallDetector.shouldReconnect(task.id, totalBytes, limitBps, android.os.SystemClock.elapsedRealtime())) return
        android.util.Log.w("GetterCore", "Download stalled, reopening its connections")
        transientStageMessages[task.id] = "Reconnecting…"
        updateInMemoryTask(task.id) { current ->
            if (current.status == DownloadStatus.DOWNLOADING) current.copy(errorMessage = "Reconnecting…") else current
        }
        NetworkConnectionFactory.forgetResolvedTarget(task.url)
        NetworkConnectionFactory.cancelTaskConnections(task.id)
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
            reconnectIfStalled(task, total)
            val measured = if (previous == null || total < previous) {
                0L
            } else {
                ((total - previous).toDouble() * 1_000_000_000.0 / elapsedNanos.toDouble()).toLong()
            }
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
        stallDetector.retainOnly(activeIds)

        val directGroup = if (inputs.isEmpty()) {
            null
        } else {
            BandwidthCoordinator.Group(
                weight = inputs.sumOf { it.weight.coerceAtLeast(1) },
                measuredBps = inputs.sumOf { it.measuredBps },
                ownCapBps = if (inputs.all { it.ownCapBps > 0L }) inputs.sumOf { it.ownCapBps } else 0L
            )
        }
        val globalCapBps = effectiveGlobalSpeedLimitKbps().toLong() * 1024L
        if (BandwidthCoordinator.tick(directGroup, globalCapBps)) {
            refreshDynamicRateLimits()
        }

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
        runCatching { com.getter.torrent.TorrentEngineManager.resumeAfterSchedule() }
        val dao = downloadDao
        if (dao != null) {
            val schedulerPausedIds = readSchedulerPausedIds()
            val pausedEntities = dao.getAllTasksOnce().filter { entity ->
                entity.status == DownloadStatus.PAUSED.name && (
                    entity.id in schedulerPausedIds ||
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

    /**
     * Pauses [id]. With [awaitStop] (the default) it returns only once the transfer has really stopped
     * (at most about 5 seconds), so callers like the scheduler know no more bytes are coming.
     */
    suspend fun pauseDownloadSuspend(id: String, awaitStop: Boolean = true, pumpAfter: Boolean = true) {
        // Held until PAUSED is in the database, so a queue pass can't start this task meanwhile.
        pauseHolds.hold(id)
        try {
            pauseDownloadHeld(id, awaitStop)
        } finally {
            pauseHolds.release(id)
        }
        if (pumpAfter) pumpQueue()
    }

    private suspend fun pauseDownloadHeld(id: String, awaitStop: Boolean) {
        val pauseEpoch = bumpTaskEpoch(id)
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
            // Under queueMutex so a queue pass that already read this task as QUEUED can't
            // write DOWNLOADING over the PAUSED status afterwards.
            if (dao != null && currentTaskEpoch(id) == pauseEpoch) queueMutex.withLock {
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
            val stopped = scope.launch(NonCancellable) {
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
            if (awaitStop) withContext(NonCancellable) { stopped.join() }
        }
    }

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

    /**
     * Renames a download and its file. Returns the name actually used (unsafe characters replaced),
     * or null when nothing was renamed: the name is unusable, another file already has it, the task
     * is transferring right now, or storage refused the rename.
     */
    fun renameTask(id: String, newTitle: String): String? {
        val cleanTitle = cleanRenameTitle(newTitle) ?: return null
        val task = _activeDownloads.value.find { it.id == id } ?: return null
        if (task.title == cleanTitle) return cleanTitle
        // The running transfer writes to the current path; renaming under it would split the file.
        if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.MERGING) return null

        val newCat = MdmFileUtils.classifyCategory(cleanTitle, task.url, task.mimeType)
        val newMime = MdmFileUtils.guessMimeTypeFromUrl(cleanTitle).takeUnless { it == "application/octet-stream" } ?: task.mimeType
        val newDestPath = renameFileOnStorage(task, cleanTitle) ?: return null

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
        return cleanTitle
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
            stopRunningJob(id)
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

    fun findExistingDuplicate(
        url: String,
        fileNameHint: String? = null,
        customDirectoryPath: String? = null,
        overrideCategory: DownloadCategory? = null
    ): DuplicateMatch? {
        val cleanUrl = url.trim()
        val normalizedUrl = normalizeComparableUrl(cleanUrl)
        val currentTasks = _activeDownloads.value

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

    @Volatile
    internal var lastStorageFallbackWarningMs = 0L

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
                withTimeoutOrNull(10_000L) { inFlightJobs.forEach { runCatching { it.join() } } }

                val dbTasks = runCatching { downloadDao?.getAllTasksOnce() }.getOrNull().orEmpty()
                downloadDao?.deleteAllTasks()
                downloadDao?.deleteAllSegments()

                // Video work folders (pieces, temp merges) belong to the records just removed; nothing reuses them.
                appContext?.let { ctx ->
                    (taskIds + dbTasks.map { it.id }).toSet().forEach { id -> MediaDownloader.cleanup(ctx, id) }
                }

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
        // Also what the database still has as running or queued, in case the list on screen lags behind it.
        val storedIds = downloadDao?.getAllTasksOnce().orEmpty()
            .filter {
                it.status == DownloadStatus.DOWNLOADING.name ||
                    it.status == DownloadStatus.QUEUED.name ||
                    it.status == DownloadStatus.MERGING.name
            }
            .map { it.id }
        val ids = (activeIds + storedIds).distinct()
        if (ids.isEmpty()) return
        // Hold every task first: otherwise a running task that stops early lets the queue start the
        // queued tasks whose pause hasn't reached the database yet.
        ids.forEach { pauseHolds.hold(it) }
        try {
            // All at once, so waiting for each transfer to stop doesn't add up.
            coroutineScope { ids.forEach { id -> launch { pauseDownloadSuspend(id, pumpAfter = false) } } }
        } finally {
            ids.forEach { pauseHolds.release(it) }
        }
        pumpQueue()
    }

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

    internal suspend fun pumpQueue() {
        awaitInitialized()
        queueMutex.withLock {
            val dao = downloadDao ?: return
            val isBatterySaver = UserPreferencesManager.batterySaverEnabled.value
            val maxConcurrent = if (isBatterySaver) 1 else UserPreferencesManager.maxConcurrentDownloads.value

            runningJobs.entries.removeIf { !it.value.isActive }

            val now = System.currentTimeMillis()
            // Pause/delete/schedule bump a task's epoch. Remember the epochs before reading the
            // list so tasks changed after the read are skipped instead of restarted.
            val epochsBeforeRead = HashMap<String, Long>(taskControlEpochs.size).apply {
                taskControlEpochs.forEach { (taskId, epoch) -> put(taskId, epoch.get()) }
            }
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
            val ctxForFgs = appContext
            var foregroundReady = ctxForFgs == null || DownloadForegroundService.isForeground
            for (entity in queuedOldestFirst) {
                if (runningJobs.containsKey(entity.id)) continue
                // Being paused: its PAUSED status isn't in the database yet.
                if (pauseHolds.isHeld(entity.id)) continue
                val listedEpoch = epochsBeforeRead[entity.id] ?: 0L
                if (currentTaskEpoch(entity.id) != listedEpoch) continue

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
                dao.updateTaskStatus(
                    taskId = entity.id,
                    status = DownloadStatus.DOWNLOADING.name,
                    errorCode = null,
                    errorMessage = null
                )
                // Paused or deleted while the status was being written: leave it to that action
                // (a pause rewrites PAUSED once this pass releases queueMutex).
                if (currentTaskEpoch(entity.id) != listedEpoch || pauseHolds.isHeld(entity.id)) continue
                runtimeOverlays[entity.id] = RuntimeTaskOverlay(
                    statusOverride = DownloadStatus.DOWNLOADING,
                    speedBytesPerSec = 0L,
                    activeThreads = entity.requestedThreads,
                    liveDownloadedBytes = entity.downloadedBytes
                )
                startDownloadExecution(domainTask, expectedEpoch = listedEpoch)
                activeSlots++
            }
            notifyServiceStateChanged()
        }
    }

    /**
     * Adds a file the browser wrote itself (from a data: or blob: link) as a finished download: it
     * moves [stagedFile] into the download folder and then runs the normal completion steps (copy to
     * a picked folder or public Downloads, media scan, safety scan, notification).
     * [sourceUrl] is only a label for the list; these links can't be fetched again.
     */
    suspend fun importCompletedWebFile(
        context: Context,
        stagedFile: File,
        fileName: String,
        mimeType: String,
        sourceUrl: String,
        refererUrl: String?
    ): DownloadTask {
        init(context)
        awaitInitialized()
        val cleanName = resolveCleanFileName("", fileName)
        val resolvedMime = mimeType.substringBefore(';').trim()
            .takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: inferMimeType(cleanName, "")
        val category = MdmFileUtils.classifyCategory(cleanName, "", resolvedMime)
        val treeUri = UserPreferencesManager.downloadDirectoryTreeUri.value
        val destination = resolveDestinationFile(cleanFileName = cleanName, category = category)
        val size = stagedFile.length()
        withContext(Dispatchers.IO) {
            destination.parentFile?.mkdirs()
            commitStagingFile(stagedFile, destination, size)
        }
        val taskId = UUID.randomUUID().toString()
        hasExplicitTitle[taskId] = true
        val now = System.currentTimeMillis()
        val task = DownloadTask(
            id = taskId,
            title = destination.name,
            url = sourceUrl,
            refererUrl = refererUrl?.takeIf { it.isNotBlank() },
            totalBytes = size,
            downloadedBytes = size,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            status = DownloadStatus.COMPLETED,
            category = category,
            mimeType = resolvedMime,
            destinationPath = destination.absolutePath,
            requestedThreads = 1,
            destinationTreeUri = treeUri,
            createdAt = now
        )
        _activeDownloads.update { current -> listOf(task) + current }
        downloadDao?.upsertTask(task.toEntity(now))
        onTaskCompletedCleanly(context.applicationContext, task, destination, resolvedMime)
        return _activeDownloads.value.firstOrNull { it.id == taskId } ?: task
    }

    internal fun flushSegmentSnapshotsToState(taskId: String) {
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

    internal fun markAllLiveSegmentsCompleted(taskId: String) {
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

    internal fun updateInMemoryTask(id: String, transform: (DownloadTask) -> DownloadTask) {
        _activeDownloads.update { currentList ->
            currentList.map { task ->
                if (task.id == id) transform(task) else task
            }
        }
    }

    internal fun notifyServiceStateChanged() {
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
