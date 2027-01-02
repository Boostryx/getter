@file:OptIn(kotlinx.coroutines.FlowPreview::class)

package com.getter.core

import android.content.Context
import android.content.Intent
import com.getter.data.AppDatabase
import com.getter.data.DownloadDao
import com.getter.data.DownloadSegmentEntity
import com.getter.data.DownloadTaskEntity
import com.getter.media.MediaClip
import com.getter.media.MediaPlaylistOptions
import com.getter.media.MediaPlaylists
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
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import com.getter.media.MediaDownloadMode
import com.getter.media.MediaDownloader
import kotlin.math.max

/**
 * The download engine: its shared state, the queue, and adding, pausing and deleting downloads.
 * The other parts are extension functions in the files next to this one; see CONTRIBUTING.md.
 */
object DownloadManagerCore {

    const val DEFERRED_QUEUE_MESSAGE = "Queued · Waiting to start"
    const val INTERRUPTED_MESSAGE = "Interrupted by Android · Resumes automatically"
    const val TIME_LIMIT_MESSAGE = "Paused by Android's time limit · Open Getter to resume"
    internal const val DB_SEGMENT_SYNC_INTERVAL_MS = 1_500L
    internal const val DB_SEGMENT_SYNC_MIN_BYTES = 2L * 1024L * 1024L

    private val unhandledCoroutineErrorHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            android.util.Log.e("GetterCore", "Uncaught coroutine error", throwable)
        }
    }

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + unhandledCoroutineErrorHandler)
    internal val queueMutex = Mutex()

    internal val _activeDownloads = MutableStateFlow<List<DownloadTask>>(emptyList())
    internal val unsavedListChanges = UnsavedListChanges()

    // New downloads are saved in the background. Until that's done there is no row to change or delete,
    // so anything else that writes to a download waits for it first.
    private val firstSaves = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    internal fun showNewTasks(tasks: List<DownloadTask>) {
        tasks.forEach { task ->
            unsavedListChanges.added(task.id)
            firstSaves[task.id] = CompletableDeferred()
        }
        _activeDownloads.update { current -> tasks + current }
    }

    internal suspend fun saveNewTask(task: DownloadTask) {
        try {
            downloadDao?.upsertTask(task.toEntity(task.createdAt))
        } finally {
            runtimeOverlays.remove(task.id)
            firstSaves.remove(task.id)?.complete(Unit)
        }
    }

    internal suspend fun awaitFirstSave(id: String) {
        firstSaves[id]?.await()
    }
    val activeDownloads: StateFlow<List<DownloadTask>> = _activeDownloads.asStateFlow()

    private val _liveSegments = MutableStateFlow<Map<String, List<SegmentSnapshot>>>(emptyMap())
    val liveSegments: StateFlow<Map<String, List<SegmentSnapshot>>> = _liveSegments.asStateFlow()

    internal val _refreshingTaskId = MutableStateFlow<String?>(null)
    val refreshingTaskId: StateFlow<String?> = _refreshingTaskId.asStateFlow()

    internal val _scheduleBannerText = MutableStateFlow<String?>(null)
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

    /**
     * Changes the live status of a download that is still running. Nothing happens once it was paused,
     * removed or finished, so a late update from its job can't bring "Downloading" back.
     */
    internal fun updateDownloadingOverlay(taskId: String, change: (RuntimeTaskOverlay) -> RuntimeTaskOverlay) {
        runtimeOverlays.computeIfPresent(taskId) { _, current ->
            if (current.statusOverride == DownloadStatus.DOWNLOADING) change(current) else current
        }
    }

    /** Sets the live status from the job started with [epoch], unless a newer action took the download over. */
    internal fun setOverlayFromJob(taskId: String, epoch: Long, overlay: RuntimeTaskOverlay) {
        runtimeOverlays.compute(taskId) { _, current ->
            if (currentTaskEpoch(taskId) == epoch) overlay else current
        }
    }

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
    internal val fairShareAllocator = FairShareAllocator()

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

                        entity.toDomainTask().copy(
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
                            errorMessage = transientStageMessages[entity.id] ?: entity.errorMessage
                        )
                    }
                    val savedAt = entities.associate { it.id to it.updatedAt }
                    _activeDownloads.update { shown -> unsavedListChanges.merge(mapped, savedAt, shown) }
                    _activeDownloads.value.forEach { task ->
                        if ((userTaskLimitKbps[task.id] ?: 0) != task.speedLimitKbps.coerceAtLeast(0)) {
                            setUserTaskLimit(task.id, task.speedLimitKbps)
                        }
                    }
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
            // Links from the browser always say which browser it was.
            val session = if (cookies == null && userAgent == null) BrowserSession.forLink(appContext, effectiveUrl) else null
            val effectiveCookies = if (debridResult != null) null else cookies ?: session?.cookies

            val probe = probeRemoteResource(
                url = effectiveUrl,
                cookies = effectiveCookies,
                userAgent = userAgent ?: session?.userAgent,
                refererUrl = if (debridResult != null) null else refererUrl
            )
            val hasFile = probe.responseCode in 200..299 && probe.loginSite == null
            val givenName = resolveCleanFileName(
                url = effectiveUrl,
                customTitle = probe.dispositionFileName?.takeIf { it.isNotBlank() }
                    ?: debridResult?.fileName?.takeIf { it.isNotBlank() }
                    ?: fallbackName
            )
            // Without the file, the answer only describes the error.
            val resolvedName = (if (hasFile && !probe.detectedHtmlPage) nameWithServerExtension(givenName, probe.mimeType) else null) ?: givenName
            val rawMime = probe.mimeType?.takeIf { it.isNotBlank() && hasFile }
                ?: inferMimeType(resolvedName, effectiveUrl)
            val isHtml = hasFile && probe.detectedHtmlPage && !isWebPageName(resolvedName)
            val ext = resolvedName.substringAfterLast('.', "").uppercase(Locale.ROOT)
                .ifBlank { MdmFileUtils.extractMatchedMdmExtension(effectiveUrl)?.uppercase(Locale.ROOT) ?: "FILE" }
            val suggestedCat = MdmFileUtils.classifyCategory(resolvedName, effectiveUrl, rawMime)
            val resolvedLength = if (probe.contentLength > 0L && hasFile) {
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
                debridProvider = debridResult?.providerName,
                loginSite = probe.loginSite,
                isStorageOff = probe.isStorageOff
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
                currentList.firstOrNull { isRenewedLinkOf(it, cleanCaptured, newUrl, refererUrl) }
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
        val cleanCustomTree = customTreeUri?.trim()?.takeIf { it.isNotBlank() }
        val place = if (cleanCustomDir == null && cleanCustomTree == null) {
            SaveFolders.placeFor(category)
        } else {
            SavePlace(SaveFolder(cleanCustomDir, cleanCustomTree))
        }
        val destinationFile = resolveDestinationFile(resolvedTitle, place)
        val now = System.currentTimeMillis()
        val initialStatus = if (startImmediately) DownloadStatus.QUEUED else DownloadStatus.PAUSED
        val initialMessage = if (startImmediately) null else DEFERRED_QUEUE_MESSAGE
        val session = if (cookies == null && userAgent == null) BrowserSession.forLink(appContext, url) else null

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
            cookies = cookies ?: session?.cookies,
            userAgent = userAgent ?: session?.userAgent,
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
            destinationTreeUri = place.folder.treeUri,
            createdAt = now
        )

        taskByteCounters[taskId] = AtomicLong(0L)
        runtimeOverlays[taskId] = RuntimeTaskOverlay(
            statusOverride = initialStatus,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            liveDownloadedBytes = 0L
        )
        showNewTasks(listOf(initialTask))

        scope.launch {
            awaitInitialized()
            saveNewTask(initialTask)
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
        context: Context? = null,
        // How to save the videos behind links to video pages. Without it, every link is taken for a file.
        videoOptions: MediaPlaylistOptions? = null,
        // The links come from an Incognito tab, so the sign-ins of the normal browser stay out of it.
        fromIncognito: Boolean = false,
        // The page the links are on. Some servers only send a file to someone who comes from it.
        refererUrl: String? = null,
        // Better names than the addresses have, by address.
        names: Map<String, String> = emptyMap()
    ): Int {
        context?.let { init(it) }
        val (videoUrls, cleanUrls) = urls
            .map { it.trim() }
            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .distinct()
            .partition { context != null && videoOptions != null && isVideoLink(it) }
        // A playlist gets a group of its own.
        val group = if (cleanUrls.size + videoUrls.count { !MediaPlaylists.isPlaylistOnly(it) } > 1) {
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date())
            TaskGroup(UUID.randomUUID().toString(), tr("Batch, {0}", date))
        } else {
            null
        }
        val videoCount = if (context == null || videoOptions == null || videoUrls.isEmpty()) {
            0
        } else {
            enqueueVideoLinks(context, videoUrls, videoOptions, overrideCategory, startImmediately, group, fromIncognito)
        }
        val clip = videoOptions?.clip
        val (toCut, wholeFiles) = cleanUrls.partition { clip != null && context != null && MediaClip.canCut(resolveCleanFileName(it, null)) }
        if (clip != null && context != null) for (url in toCut) {
            val part = filePartRequest(url, resolveCleanFileName(url, null), clip, null, null, null, fromIncognito)
            enqueueMediaDownload(context, part, startImmediately, overrideCategory?.let(SaveFolders::placeFor), group)
        }
        val otherCount = videoCount + toCut.size
        if (wholeFiles.isEmpty()) return otherCount

        val sanitizedThreads = threads.coerceIn(1, 32)
        val newTasks = mutableListOf<DownloadTask>()
        val reservedPaths = HashSet<String>(wholeFiles.size)
        val baseTime = System.currentTimeMillis()
        val initialStatus = if (startImmediately) DownloadStatus.QUEUED else DownloadStatus.PAUSED
        wholeFiles.forEachIndexed { idx, rawUrl ->
            val taskId = UUID.randomUUID().toString()
            val taskTime = baseTime + idx
            // A name with a stand-in ending gets the right one from the server.
            hasExplicitTitle[taskId] = overrideCategory != null || names[rawUrl]?.endsWith(".bin") == false
            val resolvedTitle = names[rawUrl] ?: resolveCleanFileName(rawUrl, null)
            val mimeType = inferMimeType(resolvedTitle, rawUrl)
            val category = overrideCategory ?: MdmFileUtils.classifyCategory(resolvedTitle, rawUrl, mimeType)
            val place = SaveFolders.placeFor(category)
            val destinationFile = resolveDestinationFile(resolvedTitle, place, extraReservedPaths = reservedPaths)
            reservedPaths.add(destinationFile.absolutePath)
            val initialMessage = if (startImmediately) null else DEFERRED_QUEUE_MESSAGE
            val session = if (fromIncognito) null else BrowserSession.forLink(appContext, rawUrl)

            val task = DownloadTask(
                id = taskId,
                title = destinationFile.name,
                url = rawUrl,
                refererUrl = refererUrl,
                totalBytes = -1L,
                downloadedBytes = 0L,
                speedBytesPerSec = 0L,
                activeThreads = 0,
                status = initialStatus,
                category = category,
                mimeType = mimeType,
                destinationPath = destinationFile.absolutePath,
                cookies = session?.cookies,
                userAgent = session?.userAgent,
                requestedThreads = sanitizedThreads,
                supportsRanges = false,
                errorMessage = initialMessage,
                destinationTreeUri = place.folder.treeUri,
                createdAt = taskTime,
                groupId = group?.id,
                groupName = group?.name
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

        showNewTasks(newTasks.reversed())

        scope.launch {
            awaitInitialized()
            newTasks.forEach { saveNewTask(it) }
            if (startImmediately) {
                pumpQueue()
            } else {
                notifyServiceStateChanged()
            }
        }
        return newTasks.size + otherCount
    }

    fun hasActiveDirectDownloads(): Boolean =
        _activeDownloads.value.any { it.status == DownloadStatus.DOWNLOADING }

    fun setTaskPriority(taskIds: Collection<String>, priority: TransferPriority) {
        val ids = taskIds.toList()
        if (ids.isEmpty()) return
        ids.forEach { id -> updateInMemoryTask(id) { it.copy(priority = priority) } }
        scope.launch {
            val now = System.currentTimeMillis()
            ids.forEach { id ->
                awaitFirstSave(id)
                downloadDao?.updateTaskPriority(id, priority.code, now)
            }
            if (priority == TransferPriority.HIGH) pumpQueue()
        }
    }

    private const val SCHEDULER_PREFS = "getter_scheduler_state"
    private const val KEY_SCHEDULER_PAUSED_IDS = "scheduler_paused_task_ids"

    @Synchronized
    internal fun readSchedulerPausedIds(): Set<String> {
        val prefs = appContext?.getSharedPreferences(SCHEDULER_PREFS, Context.MODE_PRIVATE) ?: return emptySet()
        return prefs.getStringSet(KEY_SCHEDULER_PAUSED_IDS, emptySet())?.toSet().orEmpty()
    }

    @Synchronized
    internal fun writeSchedulerPausedIds(ids: Set<String>) {
        val prefs = appContext?.getSharedPreferences(SCHEDULER_PREFS, Context.MODE_PRIVATE) ?: return
        prefs.edit().putStringSet(KEY_SCHEDULER_PAUSED_IDS, HashSet(ids)).apply()
    }

    private fun forgetSchedulerPausedId(id: String) {
        val current = readSchedulerPausedIds()
        if (id in current) writeSchedulerPausedIds(current - id)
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
            awaitFirstSave(id)
            // Under queueMutex so a queue pass that already read this task as QUEUED can't
            // write DOWNLOADING over the PAUSED status afterwards.
            if (dao != null && currentTaskEpoch(id) == pauseEpoch) queueMutex.withLock {
                val existing = dao.getTaskById(id)
                // It may have finished just before the tap.
                val finished = existing?.status == DownloadStatus.COMPLETED.name
                if (existing != null && !finished && currentTaskEpoch(id) == pauseEpoch) {
                    val safeBytes = max(existing.downloadedBytes, max(taskByteCounters[id]?.get() ?: 0L, frozenBytes))
                    dao.updateTaskStatusAndBytes(id, DownloadStatus.PAUSED.name, safeBytes)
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
            awaitFirstSave(id)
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
            awaitFirstSave(id)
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
        forgetSchedulerPausedId(id)
        autoResumeReasons.remove(id)
        if (task.scheduledStartTime != null) cancelTaskSchedule(id)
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

        // A finished file in a folder picked by the user is a document, which can't be downloaded into:
        // go through a normal file again, it is moved to that folder when it's done.
        val newPath = if (task.destinationPath.startsWith("content://", ignoreCase = true)) {
            resolveDestinationFile(task.title, SaveFolders.placeOfFinished(task)).absolutePath
        } else {
            task.destinationPath
        }

        runtimeOverlays[id] = RuntimeTaskOverlay(
            statusOverride = DownloadStatus.QUEUED,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            liveDownloadedBytes = 0L
        )
        updateInMemoryTask(id) {
            it.copy(
                status = DownloadStatus.QUEUED,
                destinationPath = newPath,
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
                awaitFirstSave(id)
                deleteDownloadArtifacts(task.destinationPath)
                if (newPath != task.destinationPath) {
                    downloadDao?.updateTaskDestinationMetadata(
                        taskId = id,
                        title = task.title,
                        category = task.category.name,
                        mimeType = task.mimeType,
                        destinationPath = newPath
                    )
                }
                downloadDao?.deleteSegmentsForTask(id)
                downloadDao?.deleteSegmentsForTask("${id}_aud")
                appContext?.let { MediaDownloader.cleanup(it, id) }
                downloadDao?.updateTaskStatusAndBytes(id, DownloadStatus.QUEUED.name, 0L)
                runtimeOverlays.remove(id)
            }
            pumpQueue()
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
            // With only a part of it there, getting the whole file makes sense.
            (it.url.equals(cleanUrl, ignoreCase = true) || taskMatchesNormalizedUrl(it, normalizedUrl)) && clipOf(it) == null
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
        appContext?.let { FailureLog.forget(it, listOf(id)) }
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

        unsavedListChanges.removed(listOf(id))
        _activeDownloads.update { list -> list.filterNot { it.id == id } }

        awaitInitialized()
        withContext(NonCancellable) {
            runCatching { oldJob?.join() }
            awaitFirstSave(id)
            val dbEntity = downloadDao?.getTaskById(id)
            downloadDao?.deleteSegmentsForTask(id)
            downloadDao?.deleteSegmentsForTask("${id}_aud")
            downloadDao?.deleteTaskById(id)
            appContext?.let { MediaDownloader.cleanup(it, id) }

            if (deleteFileFromDisk) {
                val pathToRemove = task?.destinationPath ?: dbEntity?.destinationPath
                pathToRemove?.let { path ->
                    if (!deleteDownloadArtifacts(path)) {
                        toastOnMain(tr("Couldn't delete the file. Remove it manually from your file manager."))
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
        unsavedListChanges.removed(completedIds)
        _activeDownloads.update { list -> list.filterNot { it.id in completedIds } }
        _liveSegments.update { map -> map - completedIds }
        scope.launch {
            downloadDao?.deleteCompletedTasks()
        }
    }

    fun deleteAllDownloads(deleteFilesFromStorage: Boolean = true) {
        val tasksSnapshot = _activeDownloads.value.toList()
        val taskIds = tasksSnapshot.map { it.id }.toSet()
        appContext?.let { FailureLog.forget(it, taskIds) }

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
        unsavedListChanges.removed(taskIds)
        _activeDownloads.value = emptyList()

        scope.launch {
            awaitInitialized()
            withContext(NonCancellable) {
                withTimeoutOrNull(10_000L) { inFlightJobs.forEach { runCatching { it.join() } } }

                taskIds.forEach { awaitFirstSave(it) }
                // Not what was added since the tap: waiting for the running downloads to stop takes a while.
                val addedSince = _activeDownloads.value.mapTo(HashSet()) { it.id } - taskIds
                val dbTasks = runCatching { downloadDao?.getAllTasksOnce() }.getOrNull().orEmpty()
                    .filter { it.id !in addedSince }
                if (addedSince.isEmpty()) {
                    downloadDao?.deleteAllTasks()
                    downloadDao?.deleteAllSegments()
                } else {
                    (taskIds + dbTasks.map { it.id }).forEach { id ->
                        downloadDao?.deleteSegmentsForTask(id)
                        downloadDao?.deleteSegmentsForTask("${id}_aud")
                        downloadDao?.deleteTaskById(id)
                    }
                }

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

            // What is live can't wait, so recordings neither need nor take a place in the queue. Waiting for a debrid service takes none either.
            var activeSlots = runningJobs.size - allEntities.count { runningJobs.containsKey(it.id) && runsBesideQueue(it.extractorSourceUrl, it.downloadMode) }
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

                val needsNoSlot = runsBesideQueue(entity.extractorSourceUrl, entity.downloadMode)
                if (activeSlots >= maxConcurrent && !needsNoSlot) {
                    if (queuedOldestFirst.none { runsBesideQueue(it.extractorSourceUrl, it.downloadMode) }) break
                    continue
                }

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
                if (!needsNoSlot) activeSlots++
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
        val place = SaveFolders.placeFor(category)
        val destination = resolveDestinationFile(cleanName, place)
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
            destinationTreeUri = place.folder.treeUri,
            createdAt = now
        )
        unsavedListChanges.added(taskId)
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
                if (task.id != id) return@map task
                val changed = transform(task)
                if (changed.status != task.status || changed.title != task.title ||
                    changed.speedLimitKbps != task.speedLimitKbps || changed.priority != task.priority ||
                    changed.scheduledStartTime != task.scheduledStartTime
                ) {
                    unsavedListChanges.changed(id)
                }
                changed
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

        if (hasDownloading) {
            ForegroundServiceLauncher.start(ctx, DownloadForegroundService.ACTION_SYNC_STATE)
        } else if (DownloadForegroundService.isRunning || DownloadForegroundService.isNotificationShown(ctx)) {
            // Also without the service: it updates or removes what an earlier one left in the notification bar.
            runCatching {
                ctx.startService(Intent(ctx, DownloadForegroundService::class.java).apply {
                    action = DownloadForegroundService.ACTION_STOP_IF_IDLE
                })
            }
        }
    }
}
