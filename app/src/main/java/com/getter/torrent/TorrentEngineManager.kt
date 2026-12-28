package com.getter.torrent

import android.content.Context
import android.content.Intent
import android.util.Log
import com.getter.core.DownloadManagerCore
import com.getter.core.TorrentShareLimiter
import com.getter.core.TransferPriority
import com.getter.core.NetworkMonitor
import com.getter.core.FileSafetyScanner
import com.getter.core.SystemFileIntegration
import com.getter.core.UserPreferencesManager
import com.getter.data.AppDatabase
import com.getter.data.TorrentDao
import com.getter.data.TorrentTaskEntity
import com.getter.service.DownloadForegroundService
import com.getter.service.ForegroundServiceLauncher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.StorageMode
import org.libtorrent4j.AlertListener
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.Vectors
import org.libtorrent4j.alerts.Alert
import org.libtorrent4j.alerts.AlertType
import org.libtorrent4j.alerts.FileErrorAlert
import org.libtorrent4j.alerts.ListenFailedAlert
import org.libtorrent4j.alerts.MetadataFailedAlert
import org.libtorrent4j.alerts.MetadataReceivedAlert
import org.libtorrent4j.alerts.SaveResumeDataAlert
import org.libtorrent4j.alerts.SaveResumeDataFailedAlert
import org.libtorrent4j.alerts.TorrentErrorAlert
import org.libtorrent4j.alerts.TorrentFinishedAlert
import org.libtorrent4j.swig.error_code
import org.libtorrent4j.swig.libtorrent
import org.libtorrent4j.swig.load_torrent_limits
import org.libtorrent4j.swig.torrent_flags_t
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

object TorrentEngineManager {

    internal const val TAG = "OPTorrentEngine"
    internal const val CONNECTION_LIMIT_REFRESH_TICKS = 30
    const val SCHEDULE_ID_PREFIX = "torrent:"
    private const val USE_POSIX_DISK_IO = false
    internal const val STORAGE_RESERVE_BYTES = 128L * 1024L * 1024L
    internal const val DHT_BOOTSTRAP_NODES =
        "router.bittorrent.com:6881,dht.transmissionbt.com:6881,router.utorrent.com:6881,dht.aelitis.com:6881"
    internal const val PIECE_MAP_BUCKETS = 128
    internal const val MAX_TORRENT_FILE_BYTES = 25L * 1024L * 1024L
    internal const val MAX_PEER_GEO_CACHE = 1000
    internal const val SELECTED_NONE_SENTINEL = "NONE"

    internal val PUBLIC_TRACKER_FEED_URLS = listOf(
        "https://raw.githubusercontent.com/ngosang/trackerslist/master/trackers_best.txt",
        "https://cf.trackerslist.com/best.txt",
        "https://cdn.jsdelivr.net/gh/ngosang/trackerslist@master/trackers_best.txt"
    )

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            Log.e(TAG, "Unhandled torrent engine error", throwable)
        }
    }

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private val sessionLock = Any()
    internal val operationMutex = Mutex()
    internal val initialized = AtomicBoolean(false)
    private val initComplete = CompletableDeferred<Unit>()

    @Volatile
    internal var appContext: Context? = null

    @Volatile
    internal var torrentDao: TorrentDao? = null

    @Volatile
    internal var sessionManager: SessionManager? = null

    @Volatile
    private var nativeEngineAvailable: Boolean = true

    internal val _torrents = MutableStateFlow<List<TorrentTask>>(emptyList())
    val torrents: StateFlow<List<TorrentTask>> = _torrents.asStateFlow()

    internal val _engineError = MutableStateFlow<String?>(null)
    val engineError: StateFlow<String?> = _engineError.asStateFlow()

    internal val _dhtNodeCount = MutableStateFlow(0L)
    val dhtNodeCount: StateFlow<Long> = _dhtNodeCount.asStateFlow()

    private val _hasSavedDhtState = MutableStateFlow(false)
    val hasSavedDhtState: StateFlow<Boolean> = _hasSavedDhtState.asStateFlow()

    internal val liveRuntimeMap = ConcurrentHashMap<String, LiveTorrentRuntime>()
    internal val fairShareKbpsByHash = ConcurrentHashMap<String, Int>()
    internal val torrentShareLimiter = TorrentShareLimiter()
    internal val connectionLimitByHash = ConcurrentHashMap<String, Int>()
    @Volatile
    internal var connectionLimitRefreshTicks = 0
    internal val lastCellularSampledBytes = ConcurrentHashMap<String, Long>()
    internal val autoPausedReasons = com.getter.core.PersistentReasonMap<TorrentAutoPauseReason>(
        prefsName = "getter_auto_resume_state",
        key = "torrent_auto_pause_reasons"
    ) { name -> TorrentAutoPauseReason.entries.firstOrNull { it.name == name } }

    // Pause/resume run as launched jobs; a broadcast receiver waits for them before it lets the process go.
    private val pendingOperations: MutableSet<Job> = ConcurrentHashMap.newKeySet()

    private fun launchTracked(block: suspend CoroutineScope.() -> Unit): Job {
        val job = scope.launch(block = block)
        pendingOperations += job
        job.invokeOnCompletion { pendingOperations.remove(job) }
        if (job.isCompleted) pendingOperations.remove(job)
        return job
    }

    /** Waits until pause/resume operations started so far have finished, at most [timeoutMs]. */
    suspend fun awaitPendingOperations(timeoutMs: Long) {
        withTimeoutOrNull(timeoutMs) {
            while (true) {
                val running = pendingOperations.filter { it.isActive }
                if (running.isEmpty()) break
                running.forEach { it.join() }
            }
        }
    }
    internal val lastDbPersistMs = ConcurrentHashMap<String, Long>()

    internal val seedingSessionStartMs = ConcurrentHashMap<String, Long>()
    internal val lastFileListKeyByHash = ConcurrentHashMap<String, String>()
    internal val lastFileListBuildMsByHash = ConcurrentHashMap<String, Long>()
    internal const val SEEDING_MAX_SESSION_MS = 4L * 60L * 60L * 1000L
    internal val pendingMetadataFetchHashes = ConcurrentHashMap.newKeySet<String>()
    internal val deletedHashes = ConcurrentHashMap.newKeySet<String>()
    internal val pendingMetadataSaveMap = ConcurrentHashMap<String, CompletableDeferred<ByteArray?>>()
    internal val exportingHashes = ConcurrentHashMap.newKeySet<String>()
    internal val activeStreamPieceByHash = ConcurrentHashMap<String, Int>()
    // Which file of the torrent the player is reading, so streaming favours that file and not
    // simply the largest unfinished video (an episode picked from a season pack, say).
    internal val activeStreamFileByHash = ConcurrentHashMap<String, Int>()
    internal val lastCriticalDeadlineMsByHash = ConcurrentHashMap<String, Pair<Int, Long>>()
    internal val lastAppliedPrioritiesByHash = ConcurrentHashMap<String, Array<Priority>>()
    internal val piecePriorityLock = Any()
    internal val sequentialModeByHash = ConcurrentHashMap<String, Boolean>()
    internal val lastPriorityRepairMsByHash = ConcurrentHashMap<String, Long>()
    internal val lastResumeSaveMsByHash = ConcurrentHashMap<String, Long>()
    internal val lastStorageCheckMsByHash = ConcurrentHashMap<String, Long>()
    internal val policyBypassHashes: MutableSet<String> = ConcurrentHashMap.newKeySet()
    internal val cellularBytesByHash = ConcurrentHashMap<String, Long>()
    internal val completionNotifiedHashes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    internal fun isSequentialOn(entity: TorrentTaskEntity): Boolean =
        sequentialModeByHash[entity.infoHash] ?: entity.sequentialDownload
    internal val peerCountryCache = ConcurrentHashMap<String, String>()
    internal val pendingGeoIpSet = ConcurrentHashMap.newKeySet<String>()

    internal val _streamBufferingState = MutableStateFlow<TorrentStreamBufferingState?>(null)
    val streamBufferingState: StateFlow<TorrentStreamBufferingState?> = _streamBufferingState.asStateFlow()

    @Volatile
    internal var activeStreamBufferJob: Job? = null

    @Volatile
    internal var activeStreamForceOpen: AtomicBoolean? = null

    @Volatile
    internal var activeStreamLaunchCallback: (() -> Unit)? = null

    @Volatile
    internal var latestDbEntities: List<TorrentTaskEntity> = emptyList()

    @Volatile
    internal var lastDhtSaveMs: Long = 0L

    internal var monitorJob: Job? = null

    suspend fun awaitInitialized() {
        initComplete.await()
    }

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        UserPreferencesManager.init(ctx)
        com.getter.core.I18n.init(ctx)
        NetworkMonitor.init(ctx)

        if (!initialized.compareAndSet(false, true)) return

        val dao = AppDatabase.getInstance(ctx).torrentDao()
        torrentDao = dao
        autoPausedReasons.attach(ctx)
        _hasSavedDhtState.value = runCatching {
            val f = dhtStateFile()
            f.exists() && f.length() > 0L
        }.getOrDefault(false)

        scope.launch {
            launch {
                dao.observeAllTorrents().collectLatest { entities ->
                    latestDbEntities = entities
                    rebuildTorrentList()
                }
            }

            launch {
                var lastGen = -1L
                NetworkMonitor.networkState.collectLatest { snap ->
                    if (lastGen != -1L && snap.networkGeneration != lastGen) {
                        runCatching { sessionManager?.reopenNetworkSockets() }
                    }
                    lastGen = snap.networkGeneration
                    enforceNetworkAndSeedingPolicies()
                }
            }

            try {
                operationMutex.withLock {
                    val stored = dao.getAllTorrentsOnce()
                    autoPausedReasons.retainOnly(stored.mapTo(HashSet()) { it.infoHash })
                    val markInterrupted = UserPreferencesManager.resumeInterruptedTransfers.value
                    if (stored.isNotEmpty()) {
                        for (entity in stored) {
                            val prevStatus = TorrentStatusState.fromName(entity.status)
                            if (prevStatus.isActiveTransfer) {
                                // The last process died while this torrent ran: it was not paused by the user.
                                if (markInterrupted) {
                                    autoPausedReasons[entity.infoHash] = TorrentAutoPauseReason.INTERRUPTED
                                }
                                dao.updateTorrentStatus(
                                    entity.infoHash,
                                    TorrentStatusState.PAUSED.name,
                                    if (markInterrupted) INTERRUPTED_MESSAGE else null
                                )
                            }
                            val cachedFile = entity.torrentFilePath?.let { File(it) }
                            if (cachedFile != null && cachedFile.exists() && cachedFile.length() in 1L..MAX_TORRENT_FILE_BYTES) {
                                runCatching {
                                    val ti = TorrentInfo(cachedFile)
                                    val selectedSet = parseSelectedCsv(entity.selectedFileIndicesCsv)
                                    val priorityMap = parseFilePrioritiesCsv(entity.filePrioritiesCsv)
                                    val files = buildFileItemsFromInfo(ti, entity.savePath, selectedSet, null, priorityMap)
                                    liveRuntimeMap[entity.infoHash] = LiveTorrentRuntime(files = files)
                                }
                            }
                        }
                        latestDbEntities = dao.getAllTorrentsOnce()
                        rebuildTorrentList()
                    }
                }
            } finally {
                initComplete.complete(Unit)
            }

            launch {
                delay(300L)
                ensureSessionStarted()
            }
        }
    }

    internal fun metaDir(): File {
        val ctx = requireNotNull(appContext) { "TorrentEngineManager not initialized" }
        return File(ctx.filesDir, "torrents_meta").apply { mkdirs() }
    }

    private fun dhtStateFile(): File = File(metaDir(), "dht_session.state")

    internal fun tempFetchDir(): File {
        val ctx = requireNotNull(appContext) { "TorrentEngineManager not initialized" }
        return File(ctx.cacheDir, "torrent_magnet_fetch").apply { mkdirs() }
    }

    fun saveDhtSessionState() {
        val sm = sessionManager ?: return
        if (!sm.isRunning) return
        if (appContext == null) return
        runCatching {
            val stateBytes = sm.saveState()
            if (stateBytes != null && stateBytes.isNotEmpty()) {
                val target = dhtStateFile()
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeBytes(stateBytes)
                if (!tmp.renameTo(target)) {
                    target.writeBytes(stateBytes)
                    tmp.delete()
                }
                lastDhtSaveMs = System.currentTimeMillis()
                _hasSavedDhtState.value = true
                _dhtNodeCount.value = runCatching { sm.dhtNodes() }.getOrDefault(_dhtNodeCount.value)
                Log.d(TAG, "Saved persistent DHT state (${stateBytes.size} bytes, ${_dhtNodeCount.value} nodes)")
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to save DHT session state", err)
        }
    }

    fun clearDhtSessionState() {
        runCatching {
            if (appContext != null) {
                dhtStateFile().delete()
            }
            _hasSavedDhtState.value = false
        }
    }

    private fun SessionParams.applyDiskBackend() {
        if (USE_POSIX_DISK_IO) setPosixDiskIO() else setDefaultDiskIO()
    }

    internal fun ensureSessionStarted(): SessionManager? {
        synchronized(sessionLock) {
            val existing = sessionManager
            if (existing != null && existing.isRunning) {
                return existing
            }
            return runCatching {
                val sp = buildSettingsPack(isInitialStart = true)
                val savedDht = runCatching {
                    val f = dhtStateFile()
                    if (f.exists() && f.length() > 0L) f.readBytes() else null
                }.getOrNull()

                val sessionParams = if (savedDht != null && savedDht.isNotEmpty()) {
                    runCatching {
                        SessionParams(savedDht).apply {
                            setSettings(sp)
                            applyDiskBackend()
                        }
                    }.getOrElse { err ->
                        Log.w(TAG, "Saved DHT state corrupted; starting fresh", err)
                        runCatching { dhtStateFile().delete() }
                        _hasSavedDhtState.value = false
                        SessionParams(sp).apply { applyDiskBackend() }
                    }
                } else {
                    SessionParams(sp).apply { applyDiskBackend() }
                }

                val sm = SessionManager()
                sm.addListener(alertListener)
                sm.start(sessionParams)
                sessionManager = sm
                nativeEngineAvailable = true
                _engineError.value = null
                _dhtNodeCount.value = runCatching { sm.dhtNodes() }.getOrDefault(0L)
                startMonitorLoopIfNeeded()
                sm
            }.onFailure { err ->
                nativeEngineAvailable = false
                _engineError.value = "Torrent core unavailable on this ABI: ${err.message ?: err.javaClass.simpleName}"
                Log.e(TAG, "Failed to start libtorrent4j SessionManager", err)
            }.getOrNull()
        }
    }

    internal val deviceClass: DeviceClass by lazy {
        val ctx = appContext
        val am = ctx?.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val totalRam = runCatching {
            android.app.ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }.totalMem
        }.getOrDefault(0L)
        val cores = Runtime.getRuntime().availableProcessors()
        val gib = 1024L * 1024L * 1024L
        when {
            am?.isLowRamDevice == true || (totalRam in 1L until 3L * gib) -> DeviceClass.LOW
            totalRam >= 6L * gib && cores >= 8 -> DeviceClass.HIGH
            else -> DeviceClass.MID
        }
    }

    @Volatile
    internal var appliedTransferTuning: TransferTuning? = null

    private val alertListener = object : AlertListener {
        override fun types(): IntArray = intArrayOf(
            AlertType.METADATA_RECEIVED.swig(),
            AlertType.METADATA_FAILED.swig(),
            AlertType.TORRENT_FINISHED.swig(),
            AlertType.TORRENT_ERROR.swig(),
            AlertType.FILE_ERROR.swig(),
            AlertType.LISTEN_FAILED.swig(),
            AlertType.SAVE_RESUME_DATA.swig(),
            AlertType.SAVE_RESUME_DATA_FAILED.swig()
        )

        override fun alert(alert: Alert<*>) {
            when (alert.type()) {
                AlertType.METADATA_RECEIVED -> {
                    val a = alert as? MetadataReceivedAlert ?: return
                    val handle = a.handle()
                    val hash = runCatching {
                        if (handle != null && handle.isValid) handle.infoHash().toHex().lowercase(Locale.ROOT) else null
                    }.getOrNull() ?: return
                    onMetadataReceived(hash)
                }
                AlertType.METADATA_FAILED -> {
                    val a = alert as? MetadataFailedAlert ?: return
                    val handle = a.handle()
                    val hash = runCatching { handle?.infoHash()?.toHex()?.lowercase(Locale.ROOT) }.getOrNull()
                        ?: return
                    if (deletedHashes.contains(hash) || pendingMetadataFetchHashes.contains(hash)) return
                    val errText = runCatching { a.error?.message }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: "Metadata lookup failed"
                    Log.w(TAG, "Metadata failed [$hash]: $errText")
                }
                AlertType.TORRENT_FINISHED -> {
                    val a = alert as? TorrentFinishedAlert ?: return
                    val handle = a.handle()
                    val hash = runCatching {
                        if (handle != null && handle.isValid) handle.infoHash().toHex().lowercase(Locale.ROOT) else null
                    }.getOrNull() ?: return
                    onTorrentFinished(hash)
                }
                AlertType.TORRENT_ERROR -> {
                    val a = alert as? TorrentErrorAlert ?: return
                    val handle = a.handle()
                    val hash = runCatching { handle?.infoHash()?.toHex()?.lowercase(Locale.ROOT) }.getOrNull()
                    if (!hash.isNullOrBlank() &&
                        !pendingMetadataFetchHashes.contains(hash) &&
                        !deletedHashes.contains(hash)
                    ) {
                        val msg = a.error()?.message?.takeIf { it.isNotBlank() } ?: "Torrent I/O or tracker error"
                        Log.e(TAG, "Torrent error [$hash]: $msg")
                        scope.launch {
                            if (deletedHashes.contains(hash)) return@launch
                            liveRuntimeMap.compute(hash) { _, prev ->
                                (prev ?: LiveTorrentRuntime()).copy(
                                    statusOverride = TorrentStatusState.ERROR,
                                    errorMessageOverride = msg,
                                    downloadSpeedBps = 0L,
                                    uploadSpeedBps = 0L
                                )
                            }
                            torrentDao?.updateTorrentStatus(hash, TorrentStatusState.ERROR.name, msg)
                            rebuildTorrentList()
                        }
                    }
                }
                AlertType.FILE_ERROR -> {
                    val a = alert as? FileErrorAlert ?: return
                    val handle = a.handle()
                    val hash = runCatching { handle?.infoHash()?.toHex()?.lowercase(Locale.ROOT) }.getOrNull()
                    val errText = a.error()?.message?.takeIf { it.isNotBlank() } ?: "File write error"
                    val fileName = runCatching { a.filename() }.getOrNull().orEmpty()
                    Log.e(TAG, "File I/O error [$hash] on $fileName: $errText")
                    if (!hash.isNullOrBlank() &&
                        !pendingMetadataFetchHashes.contains(hash) &&
                        !deletedHashes.contains(hash)
                    ) {
                        val displayMsg = "Storage error: $errText"
                        scope.launch {
                            if (deletedHashes.contains(hash)) return@launch
                            liveRuntimeMap.compute(hash) { _, prev ->
                                (prev ?: LiveTorrentRuntime()).copy(
                                    statusOverride = TorrentStatusState.ERROR,
                                    errorMessageOverride = displayMsg,
                                    downloadSpeedBps = 0L,
                                    uploadSpeedBps = 0L
                                )
                            }
                            torrentDao?.updateTorrentStatus(hash, TorrentStatusState.ERROR.name, displayMsg)
                            rebuildTorrentList()
                        }
                    }
                }
                AlertType.LISTEN_FAILED -> {
                    val a = alert as? ListenFailedAlert ?: return
                    Log.w(TAG, "Listen interface failed (${a.listenInterface()}): ${a.error()?.message}")
                }
                AlertType.SAVE_RESUME_DATA -> {
                    val a = alert as? SaveResumeDataAlert ?: return
                    val handle = a.handle()
                    val hash = runCatching { handle?.infoHash()?.toHex()?.lowercase(Locale.ROOT) }.getOrNull()
                        ?: return

                    val pendingDeferred = pendingMetadataSaveMap.remove(hash)
                    if (pendingDeferred != null) {
                        val torrentBytes = runCatching {
                            val vec = libtorrent.write_torrent_file_buf_ex(a.params().swig())
                            Vectors.byte_vector2bytes(vec)?.takeIf { it.isNotEmpty() }
                        }.getOrNull()
                        pendingDeferred.complete(torrentBytes)
                        return
                    }

                    if (pendingMetadataFetchHashes.contains(hash) || deletedHashes.contains(hash)) return

                    val resumeBuf = runCatching {
                        AddTorrentParams.writeResumeDataBuf(a.params())
                    }.getOrNull()
                    val torrentFile = File(metaDir(), "$hash.torrent")
                    val tBytes = if (!torrentFile.exists()) {
                        runCatching {
                            val vec = libtorrent.write_torrent_file_buf_ex(a.params().swig())
                            Vectors.byte_vector2bytes(vec)?.takeIf { it.isNotEmpty() }
                        }.getOrNull()
                    } else null

                    if ((resumeBuf != null && resumeBuf.isNotEmpty()) || (tBytes != null && tBytes.isNotEmpty())) {
                        scope.launch {
                            if (deletedHashes.contains(hash)) return@launch
                            var savedTorrentPath: String? = null
                            if (tBytes != null && tBytes.isNotEmpty() && !torrentFile.exists()) {
                                runCatching {
                                    torrentFile.writeBytes(tBytes)
                                    savedTorrentPath = torrentFile.absolutePath
                                }
                            }
                            var savedResumePath: String? = null
                            if (resumeBuf != null && resumeBuf.isNotEmpty()) {
                                runCatching {
                                    val resumeFile = File(metaDir(), "$hash.resume")
                                    val tmp = File(metaDir(), "$hash.resume.tmp")
                                    tmp.writeBytes(resumeBuf)
                                    if (!tmp.renameTo(resumeFile)) {
                                        resumeFile.writeBytes(resumeBuf)
                                        tmp.delete()
                                    }
                                    savedResumePath = resumeFile.absolutePath
                                }
                            }
                            if (savedTorrentPath != null || savedResumePath != null) {
                                torrentDao?.updateMetadataPaths(
                                    infoHash = hash,
                                    torrentFilePath = savedTorrentPath,
                                    resumeDataPath = savedResumePath
                                )
                            }
                        }
                    }
                }
                AlertType.SAVE_RESUME_DATA_FAILED -> {
                    val a = alert as? SaveResumeDataFailedAlert ?: return
                    val handle = a.handle()
                    val hash = runCatching { handle?.infoHash()?.toHex()?.lowercase(Locale.ROOT) }.getOrNull()
                        ?: return
                    pendingMetadataSaveMap.remove(hash)?.complete(null)
                    Log.w(TAG, "Save resume data failed [$hash]: ${runCatching { a.error()?.message }.getOrNull()}")
                }
                else -> Unit
            }
        }
    }

    private fun onMetadataReceived(hash: String) {
        if (pendingMetadataFetchHashes.contains(hash) || deletedHashes.contains(hash)) return

        scope.launch {
            runCatching {
                if (pendingMetadataFetchHashes.contains(hash) || deletedHashes.contains(hash)) return@launch
                val entity = torrentDao?.getTorrentByHash(hash) ?: return@launch
                val sm = sessionManager?.takeIf { it.isRunning } ?: return@launch
                val handle = findHandle(sm, hash) ?: return@launch
                if (!handle.isValid) return@launch
                val ti = TorrentInfoCopies.of(hash) ?: return@launch
                if (!ti.isValid) return@launch

                val selectedSet = parseSelectedCsv(entity.selectedFileIndicesCsv)
                val priorityMap = parseFilePrioritiesCsv(entity.filePrioritiesCsv)
                val files = buildFileItemsFromInfo(ti, entity.savePath, selectedSet, null, priorityMap)
                if (selectedSet != null || priorityMap.isNotEmpty()) {
                    applyFilePrioritiesToHandle(handle, ti, selectedSet, priorityMap)
                }
                if (isSequentialOn(entity)) {
                    applySequentialStreamingHints(handle, ti, selectedSet, priorityMap, key = hash)
                }
                applyPerTorrentSpeedLimitsToHandle(handle, entity.maxDownloadKbps, entity.maxUploadKbps)

                val currentStatus = TorrentStatusState.fromName(entity.status)
                if (currentStatus != TorrentStatusState.PAUSED) {
                    handle.unsetFlags(TorrentFlags.UPLOAD_MODE.or_(TorrentFlags.STOP_WHEN_READY))
                    handle.setFlags(TorrentFlags.AUTO_MANAGED)
                    handle.resume()
                }

                val selectedBytes = files.filter { it.selected }.sumOf { it.sizeBytes }
                val targetState = if (currentStatus == TorrentStatusState.PAUSED) {
                    TorrentStatusState.PAUSED
                } else {
                    TorrentStatusState.DOWNLOADING
                }

                torrentDao?.updateTorrentProgress(
                    infoHash = hash,
                    name = ti.name().ifBlank { entity.name },
                    totalSizeBytes = ti.totalSize(),
                    selectedSizeBytes = selectedBytes.takeIf { it > 0L } ?: ti.totalSize(),
                    downloadedBytes = entity.downloadedBytes,
                    uploadedBytes = entity.uploadedBytes,
                    pieceCount = ti.numPieces(),
                    pieceLength = ti.pieceLength(),
                    status = targetState.name,
                    errorMessage = null
                )
                liveRuntimeMap.compute(hash) { _, prev ->
                    (prev ?: LiveTorrentRuntime()).copy(
                        totalSizeBytes = ti.totalSize(),
                        selectedSizeBytes = selectedBytes.takeIf { it > 0L } ?: ti.totalSize(),
                        pieceCount = ti.numPieces(),
                        pieceLength = ti.pieceLength(),
                        statusOverride = targetState,
                        files = files,
                        errorMessageOverride = null
                    )
                }
                runCatching { handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT) }
                rebuildTorrentList()
            }
        }
    }

    private fun onTorrentFinished(hash: String) {
        if (deletedHashes.contains(hash)) return
        scope.launch {
            runCatching {
                if (deletedHashes.contains(hash)) return@runCatching
                val entity = torrentDao?.getTorrentByHash(hash)
                if (deletedHashes.contains(hash)) return@runCatching
                val sm = sessionManager?.takeIf { it.isRunning } ?: return@runCatching
                val handle = findHandle(sm, hash) ?: return@runCatching
                if (!handle.isValid) return@runCatching
                val ti = TorrentInfoCopies.of(hash)
                if (entity != null && ti != null && ti.isValid) {
                    val selectedSet = parseSelectedCsv(entity.selectedFileIndicesCsv)
                    val priorityMap = parseFilePrioritiesCsv(entity.filePrioritiesCsv)
                    if (hasIncompleteSelectedPieces(handle, ti, selectedSet, priorityMap)) {
                        if (isSequentialOn(entity)) {
                            reinforceSequentialHeaderAndTail(hash, handle, ti, selectedSet, priorityMap)
                        } else {
                            lastAppliedPrioritiesByHash.remove(hash)
                            applyFilePrioritiesToHandle(handle, ti, selectedSet, priorityMap)
                        }
                        runCatching {
                            handle.unsetFlags(TorrentFlags.UPLOAD_MODE.or_(TorrentFlags.STOP_WHEN_READY).or_(TorrentFlags.PAUSED))
                            handle.setFlags(TorrentFlags.AUTO_MANAGED)
                            handle.resume()
                        }
                        return@runCatching
                    }
                }
                handle.saveResumeData()
                saveDhtSessionState()
                val ctx = appContext
                if (ctx != null && entity != null) {
                    val savedInAppPrivateStorage = isInAppPrivateStorage(ctx, entity.savePath)
                    val shouldExport = !entity.exportedToPublic && (
                        UserPreferencesManager.torrentAutoExportToPublicDownloads.value ||
                            !entity.destinationTreeUri.isNullOrBlank() ||
                            savedInAppPrivateStorage
                        )
                    if (shouldExport) {
                        performExportToPublicDownloads(ctx, entity, ti)
                    } else if (ti != null) {
                        val fs = ti.files()
                        for (i in 0 until fs.numFiles()) {
                            if (fs.padFileAt(i)) continue
                            val f = File(entity.savePath, fs.filePath(i))
                            if (f.exists() && f.isFile) {
                                val mime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(f.extension)
                                SystemFileIntegration.scanMediaFile(ctx, f, mime)
                            }
                        }
                    }
                }
                if (ctx != null && entity != null && UserPreferencesManager.nativeSafetyScanEnabled.value) {
                    val downloadedFilePaths = buildList {
                        if (ti != null) {
                            val fs = ti.files()
                            for (i in 0 until fs.numFiles()) {
                                if (fs.padFileAt(i)) continue
                                val f = File(entity.savePath, fs.filePath(i))
                                if (f.exists() && f.isFile) add(f.absolutePath)
                            }
                        }
                    }
                    FileSafetyScanner.scanTorrentAsync(
                        context = ctx,
                        infoHash = hash,
                        savePath = entity.savePath,
                        torrentName = entity.name,
                        explicitFilePaths = downloadedFilePaths
                    )
                }
                // Whether it may seed is decided by the next look at the torrents (TorrentMonitor), within a second or
                // two. Stopping it here would leave out its final size and files, and the "finished" notification.
            }
        }
    }

    private suspend fun addTorrentSync(
        sm: SessionManager,
        hash: String,
        saveDir: File,
        torrentFile: File?,
        resumeFile: File?,
        magnetUri: String?,
        selectedFileIndices: Set<Int>?,
        priorityMap: Map<Int, TorrentFilePriority> = emptyMap(),
        maxDownloadKbps: Int = 0,
        maxUploadKbps: Int = 0,
        sequentialDownload: Boolean,
        startPaused: Boolean
    ): TorrentHandle? {
        pendingMetadataFetchHashes.remove(hash)
        lastAppliedPrioritiesByHash.remove(hash)
        val existing = findHandle(sm, hash)
        if (existing != null && existing.isValid) {
            runCatching { TorrentInfoCopies.whileRemoving(hash) { sm.swig().remove_torrent(existing.swig()) } }
            val waitUntil = System.currentTimeMillis() + 500L
            while (System.currentTimeMillis() < waitUntil) {
                if (findHandle(sm, hash) == null) break
                delay(40L)
            }
        }

        val validTorrentFile = torrentFile?.takeIf { it.exists() && it.length() in 1L..MAX_TORRENT_FILE_BYTES }
        val ownedTi: TorrentInfo? = validTorrentFile?.let { f ->
            runCatching { TorrentInfo(f) }.getOrNull()?.takeIf { info -> info.isValid }
        }

        val torrentParams: AddTorrentParams? = validTorrentFile?.let { f ->
            runCatching {
                val loadEc = error_code()
                val raw = libtorrent.load_torrent_file(f.absolutePath, loadEc, load_torrent_limits())
                if (!loadEc.failed()) {
                    AddTorrentParams(raw)
                } else {
                    null
                }
            }.getOrNull()
        }

        var restoredFromResume = false
        val atp: AddTorrentParams = when {
            ownedTi != null -> {
                var loadedFromResume: AddTorrentParams? = null
                if (resumeFile != null && resumeFile.exists() && resumeFile.length() > 0L) {
                    val rBytes = runCatching { resumeFile.readBytes() }.getOrNull()
                    if (rBytes != null && rBytes.isNotEmpty()) {
                        val rec = error_code()
                        val rawResume = libtorrent.read_resume_data_ex(Vectors.bytes2byte_vector(rBytes), rec)
                        if (!rec.failed()) {
                            loadedFromResume = AddTorrentParams(rawResume)
                        }
                    }
                }
                if (loadedFromResume != null) {
                    restoredFromResume = true
                    loadedFromResume.apply {
                        torrentInfo = ownedTi
                        val fromTorrentTrackers = runCatching { torrentParams?.trackers.orEmpty() }.getOrDefault(emptyList())
                        if (fromTorrentTrackers.isNotEmpty()) {
                            val currentTrackers = runCatching { trackers.orEmpty() }.getOrDefault(emptyList())
                            val combined = LinkedHashSet<String>(currentTrackers).apply { addAll(fromTorrentTrackers) }
                            if (combined.size > currentTrackers.size) {
                                trackers = combined.toList()
                            }
                        }
                        val fromTorrentSeeds = runCatching { torrentParams?.urlSeeds.orEmpty() }.getOrDefault(emptyList())
                        if (fromTorrentSeeds.isNotEmpty() && runCatching { urlSeeds.isNullOrEmpty() }.getOrDefault(true)) {
                            urlSeeds = fromTorrentSeeds
                        }
                    }
                } else if (torrentParams != null) {
                    torrentParams
                } else {
                    AddTorrentParams().apply {
                        torrentInfo = ownedTi
                    }
                }
            }
            !magnetUri.isNullOrBlank() -> {
                val mec = error_code()
                val rawMagnet = libtorrent.parse_magnet_uri(magnetUri, mec)
                if (mec.failed()) {
                    throw IllegalStateException("Invalid magnet link: ${mec.message()}")
                }
                AddTorrentParams(rawMagnet)
            }
            else -> throw IllegalStateException("No torrent metadata or magnet URI available")
        }

        atp.savePath = saveDir.absolutePath
        // New torrents claim their selected files' full size up front (files set to "skip" aren't
        // created). Torrents restored from resume data keep the mode they were started with.
        if (!restoredFromResume && UserPreferencesManager.preallocateDiskSpace.value) {
            atp.storageMode = StorageMode.STORAGE_MODE_ALLOCATE
        }

        val isPrivate = ownedTi?.isPrivate() == true
        val existingTrackers = runCatching { atp.trackers.orEmpty() }.getOrDefault(emptyList())
        val mergedTrackers = mergeTrackersList(
            existingTrackers = existingTrackers,
            magnetUri = magnetUri,
            includePublicFallbacks = !isPrivate
        )
        // Always assign, so a torrent whose only trackers were WebTorrent ones ends up with none of them.
        if (mergedTrackers != existingTrackers) {
            atp.trackers = mergedTrackers
        }

        if (ownedTi != null && (selectedFileIndices != null || priorityMap.isNotEmpty())) {
            val priorities = buildPriorityArray(ownedTi, selectedFileIndices, priorityMap)
            if (priorities.isNotEmpty()) {
                atp.filePriorities(priorities)
            }
        }

        atp.flags = buildTorrentFlags(sequential = sequentialDownload, startPaused = startPaused)

        val addEc = error_code()
        val swigHandle = sm.swig().add_torrent(atp.swig(), addEc)
        if (addEc.failed() || !swigHandle.is_valid()) {
            throw IllegalStateException("Engine failed to add torrent: ${addEc.message()}")
        }

        val handle = TorrentHandle(swigHandle)

        if (!isPrivate && mergedTrackers.isNotEmpty()) {
            for (trackerUrl in mergedTrackers) {
                runCatching { handle.addTracker(AnnounceEntry(trackerUrl)) }
            }
        }
        stripWebTorrentTrackers(handle)

        val liveTi = TorrentInfoCopies.of(hash) ?: ownedTi
        if (liveTi != null) {
            if (selectedFileIndices != null || priorityMap.isNotEmpty()) {
                applyFilePrioritiesToHandle(handle, liveTi, selectedFileIndices, priorityMap)
            }
            if (sequentialDownload) {
                applySequentialStreamingHints(handle, liveTi, selectedFileIndices, priorityMap, key = hash)
            }
        }

        applyPerTorrentSpeedLimitsToHandle(handle, maxDownloadKbps, maxUploadKbps)

        runCatching {
            handle.unsetFlags(TorrentFlags.UPLOAD_MODE.or_(TorrentFlags.STOP_WHEN_READY))
            if (sequentialDownload) {
                handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
            } else {
                handle.unsetFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
            }
            if (!UserPreferencesManager.torrentEnablePex.value) {
                handle.setFlags(TorrentFlags.DISABLE_PEX)
            } else {
                handle.unsetFlags(TorrentFlags.DISABLE_PEX)
            }
            if (startPaused) {
                handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
                handle.pause()
            } else {
                handle.unsetFlags(TorrentFlags.PAUSED)
                handle.setFlags(TorrentFlags.AUTO_MANAGED)
                handle.resume()
                handle.forceReannounce()
                handle.forceDHTAnnounce()
            }
        }

        return handle
    }

    fun addTorrent(
        preview: TorrentMetadataPreview,
        selectedFileIndices: Set<Int>?,
        saveDirectoryPath: String?,
        sequentialDownload: Boolean,
        startImmediately: Boolean = true,
        context: Context? = null,
        destinationTreeUri: String? = null
    ) {
        context?.let { init(it) }
        scope.launch {
            operationMutex.withLock {
                val dao = torrentDao ?: return@withLock
                val sm = ensureSessionStarted() ?: return@withLock

                val effectiveTreeUri = destinationTreeUri?.takeIf { it.startsWith("content://", ignoreCase = true) }
                    ?: saveDirectoryPath?.takeIf { it.startsWith("content://", ignoreCase = true) }
                val targetSaveDir = resolveWritableTorrentDir(saveDirectoryPath)

                val hash = preview.infoHash.lowercase(Locale.ROOT)
                deletedHashes.remove(hash)
                pendingMetadataFetchHashes.remove(hash)
                var savedTorrentFile: File? = null
                if (preview.torrentBytes != null && preview.torrentBytes.isNotEmpty()) {
                    savedTorrentFile = File(metaDir(), "$hash.torrent").apply {
                        writeBytes(preview.torrentBytes)
                    }
                }

                val selectedCsv = when {
                    selectedFileIndices == null -> null
                    preview.files.isNotEmpty() && selectedFileIndices.isEmpty() -> SELECTED_NONE_SENTINEL
                    preview.files.isNotEmpty() && selectedFileIndices.size < preview.files.size ->
                        selectedFileIndices.sorted().joinToString(",")
                    else -> null
                }

                val selectedBytes = if (preview.files.isNotEmpty()) {
                    preview.files
                        .filter { selectedFileIndices == null || it.index in selectedFileIndices }
                        .sumOf { it.sizeBytes }
                } else {
                    preview.totalSizeBytes
                }

                val policyBlock = if (startImmediately) evaluateTorrentPolicyBlock(hash, selectedBytes) else null
                val shouldStartRunning = startImmediately && policyBlock == null
                val initialStatus = when {
                    !startImmediately -> TorrentStatusState.PAUSED
                    policyBlock != null -> TorrentStatusState.PAUSED
                    savedTorrentFile == null -> TorrentStatusState.FETCHING_METADATA
                    else -> TorrentStatusState.DOWNLOADING
                }

                val resumeFile = File(metaDir(), "$hash.resume").takeIf { it.exists() }
                val now = System.currentTimeMillis()
                val entity = TorrentTaskEntity(
                    infoHash = hash,
                    name = preview.name,
                    magnetUri = preview.magnetUri,
                    torrentFilePath = savedTorrentFile?.absolutePath,
                    resumeDataPath = resumeFile?.absolutePath,
                    savePath = targetSaveDir.absolutePath,
                    totalSizeBytes = preview.totalSizeBytes,
                    selectedSizeBytes = selectedBytes,
                    downloadedBytes = 0L,
                    uploadedBytes = 0L,
                    pieceCount = preview.pieceCount,
                    pieceLength = preview.pieceLength,
                    status = initialStatus.name,
                    sequentialDownload = sequentialDownload,
                    selectedFileIndicesCsv = selectedCsv,
                    destinationTreeUri = effectiveTreeUri,
                    errorMessage = policyBlock?.second,
                    createdAt = now,
                    updatedAt = now
                )
                dao.upsertTorrent(entity)

                if (policyBlock != null) {
                    autoPausedReasons[hash] = policyBlock.first
                } else {
                    autoPausedReasons.remove(hash)
                }

                var addError: String? = null
                runCatching {
                    addTorrentSync(
                        sm = sm,
                        hash = hash,
                        saveDir = targetSaveDir,
                        torrentFile = savedTorrentFile,
                        resumeFile = resumeFile,
                        magnetUri = preview.magnetUri,
                        selectedFileIndices = selectedFileIndices,
                        sequentialDownload = sequentialDownload,
                        startPaused = !shouldStartRunning
                    )
                }.onFailure { err ->
                    Log.e(TAG, "Error adding torrent $hash", err)
                    addError = err.message ?: "Failed to add torrent"
                    dao.updateTorrentStatus(hash, TorrentStatusState.ERROR.name, addError)
                }

                liveRuntimeMap[hash] = LiveTorrentRuntime(
                    statusOverride = if (addError != null) TorrentStatusState.ERROR else initialStatus,
                    files = preview.files.map { f ->
                        f.copy(
                            fullPath = File(targetSaveDir, f.relativePath).absolutePath,
                            selected = selectedFileIndices == null || f.index in selectedFileIndices
                        )
                    },
                    errorMessageOverride = addError ?: policyBlock?.second
                )
                rebuildTorrentList()
                syncForegroundService()
            }
        }
    }

    fun addMagnetDirectly(
        magnetUri: String,
        saveDirectoryPath: String? = null,
        sequentialDownload: Boolean = UserPreferencesManager.torrentDefaultSequential.value,
        context: Context? = null,
        // A save folder picked through the system picker, as the add dialog uses by default.
        destinationTreeUri: String? = UserPreferencesManager.downloadDirectoryTreeUri.value
    ) {
        val hash = TorrentFileHelper.extractInfoHashFromMagnet(magnetUri) ?: return
        val name = TorrentFileHelper.extractDisplayNameFromMagnet(magnetUri)
        val preview = TorrentMetadataPreview(
            infoHash = hash,
            name = name,
            totalSizeBytes = 0L,
            pieceCount = 0,
            pieceLength = 0,
            files = emptyList(),
            torrentBytes = null,
            magnetUri = magnetUri,
            sourceLabel = "Magnet Link"
        )
        addTorrent(
            preview = preview,
            selectedFileIndices = null,
            saveDirectoryPath = saveDirectoryPath,
            sequentialDownload = sequentialDownload,
            startImmediately = true,
            context = context,
            destinationTreeUri = destinationTreeUri
        )
    }

    fun pauseTorrent(infoHash: String, autoReason: TorrentAutoPauseReason? = null, notice: String? = null) {
        launchTracked {
            pauseTorrentSuspend(infoHash, autoReason, notice)
        }
    }

    suspend fun pauseTorrentSuspend(infoHash: String, autoReason: TorrentAutoPauseReason? = null, notice: String? = null) {
        run {
            operationMutex.withLock {
                val hash = infoHash.lowercase(Locale.ROOT)
                if (autoReason == null) {
                    policyBypassHashes.remove(hash)
                    forgetSchedulePausedHash(hash)
                }
                val sm = sessionManager
                if (sm != null && sm.isRunning) {
                    val handle = findHandle(sm, hash)
                    if (handle != null && handle.isValid) {
                        runCatching {
                            handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
                            handle.pause()
                            handle.saveResumeData()
                        }
                    }
                }
                if (autoReason != null) {
                    autoPausedReasons[hash] = autoReason
                } else {
                    autoPausedReasons.remove(hash)
                }
                liveRuntimeMap.compute(hash) { _, prev ->
                    (prev ?: LiveTorrentRuntime()).copy(
                        statusOverride = TorrentStatusState.PAUSED,
                        downloadSpeedBps = 0L,
                        uploadSpeedBps = 0L,
                        errorMessageOverride = notice
                    )
                }
                torrentDao?.updateTorrentStatus(hash, TorrentStatusState.PAUSED.name, notice)
                rebuildTorrentList()
                syncForegroundService()
            }
        }
    }

    fun resumeTorrent(infoHash: String, bypassMobilePolicy: Boolean = false) {
        if (bypassMobilePolicy) {
            val hash = infoHash.lowercase(Locale.ROOT)
            cancelTorrentSchedule(hash)
            forgetSchedulePausedHash(hash)
        }
        launchTracked {
            operationMutex.withLock {
                resumeTorrentLocked(infoHash, bypassMobilePolicy)
            }
        }
    }

    internal suspend fun resumeTorrentLocked(infoHash: String, bypassMobilePolicy: Boolean = false) {
        val hash = infoHash.lowercase(Locale.ROOT)
        if (deletedHashes.contains(hash)) return
        val dao = torrentDao ?: return
        val entity = dao.getTorrentByHash(hash) ?: return
        lastAppliedPrioritiesByHash.remove(hash)

        val remainingForPolicy = (entity.selectedSizeBytes - entity.downloadedBytes).coerceAtLeast(0L)
        if (bypassMobilePolicy) {
            val blocking = evaluateTorrentPolicyBlock(hash, remainingForPolicy)
            if (blocking != null && blocking.first != TorrentAutoPauseReason.OFFLINE) policyBypassHashes.add(hash)
        }
        if (!bypassMobilePolicy) {
            val block = evaluateTorrentPolicyBlock(hash, remainingForPolicy)
            if (block != null) {
                autoPausedReasons[hash] = block.first
                liveRuntimeMap.compute(hash) { _, prev ->
                    (prev ?: LiveTorrentRuntime()).copy(
                        statusOverride = TorrentStatusState.PAUSED,
                        errorMessageOverride = block.second
                    )
                }
                dao.updateTorrentStatus(hash, TorrentStatusState.PAUSED.name, block.second)
                rebuildTorrentList()
                return
            }
        }

        autoPausedReasons.remove(hash)
        val sm = ensureSessionStarted() ?: return
        var handle = findHandle(sm, hash)
        if (handle == null || !handle.isValid) {
            handle = reattachEntityToSession(sm, entity, startPaused = false)
        }

        if (handle != null && handle.isValid) {
            runCatching {
                handle.swig().clear_error()
                handle.unsetFlags(TorrentFlags.UPLOAD_MODE.or_(TorrentFlags.STOP_WHEN_READY).or_(TorrentFlags.PAUSED))
                if (isSequentialOn(entity)) {
                    handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
                    val ti = TorrentInfoCopies.of(hash)
                    if (ti != null && ti.isValid) {
                        applySequentialStreamingHints(
                            key = hash,
                            handle = handle,
                            ti = ti,
                            selectedIndices = parseSelectedCsv(entity.selectedFileIndicesCsv),
                            priorityMap = parseFilePrioritiesCsv(entity.filePrioritiesCsv)
                        )
                    }
                } else {
                    handle.unsetFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
                    val ti = TorrentInfoCopies.of(hash)
                    if (ti != null && ti.isValid) {
                        applyFilePrioritiesToHandle(
                            handle,
                            ti,
                            parseSelectedCsv(entity.selectedFileIndicesCsv),
                            parseFilePrioritiesCsv(entity.filePrioritiesCsv)
                        )
                    }
                }
                if (!UserPreferencesManager.torrentEnablePex.value) {
                    handle.setFlags(TorrentFlags.DISABLE_PEX)
                } else {
                    handle.unsetFlags(TorrentFlags.DISABLE_PEX)
                }
                handle.setFlags(TorrentFlags.AUTO_MANAGED)
                handle.resume()
                handle.forceReannounce()
                handle.forceDHTAnnounce()
            }
        }

        if (deletedHashes.contains(hash)) {
            if (handle != null && handle.isValid) {
                runCatching { TorrentInfoCopies.whileRemoving(hash) { sm.remove(handle) } }
            }
            return
        }

        if (handle == null || !handle.isValid) {
            liveRuntimeMap.compute(hash) { _, prev ->
                (prev ?: LiveTorrentRuntime()).copy(
                    statusOverride = TorrentStatusState.ERROR,
                    downloadSpeedBps = 0L,
                    uploadSpeedBps = 0L,
                    errorMessageOverride = LOAD_FAILED_MESSAGE
                )
            }
            dao.updateTorrentStatus(hash, TorrentStatusState.ERROR.name, LOAD_FAILED_MESSAGE)
            rebuildTorrentList()
            syncForegroundService()
            return
        }

        val targetState = if (entity.pieceCount > 0 && entity.downloadedBytes >= entity.selectedSizeBytes && entity.selectedSizeBytes > 0L) {
            TorrentStatusState.SEEDING
        } else if (entity.pieceCount == 0 && entity.torrentFilePath.isNullOrBlank()) {
            TorrentStatusState.FETCHING_METADATA
        } else {
            TorrentStatusState.DOWNLOADING
        }

        liveRuntimeMap.compute(hash) { _, prev ->
            (prev ?: LiveTorrentRuntime()).copy(
                statusOverride = targetState,
                errorMessageOverride = null
            )
        }
        dao.updateTorrentStatus(hash, targetState.name, null)
        rebuildTorrentList()
        syncForegroundService()
    }

    fun toggleSequentialDownload(infoHash: String, enabled: Boolean) {
        scope.launch {
            operationMutex.withLock {
                setSequentialDownloadLocked(infoHash, enabled)
            }
        }
    }

    internal suspend fun setSequentialDownloadLocked(infoHash: String, enabled: Boolean) {
        val hash = infoHash.lowercase(Locale.ROOT)
        val dao = torrentDao ?: return
        val entity = dao.getTorrentByHash(hash) ?: return
        sequentialModeByHash[hash] = enabled
        dao.updateSequentialDownload(hash, enabled)

        val sm = sessionManager
        if (sm != null && sm.isRunning) {
            val handle = findHandle(sm, hash)
            if (handle != null && handle.isValid) {
                runCatching {
                    val ti = TorrentInfoCopies.of(hash)
                    val selectedSet = parseSelectedCsv(entity.selectedFileIndicesCsv)
                    val priorityMap = parseFilePrioritiesCsv(entity.filePrioritiesCsv)
                    synchronized(piecePriorityLock) {
                        lastAppliedPrioritiesByHash.remove(hash)
                        if (enabled) {
                            handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
                            if (ti != null && ti.isValid) {
                                applySequentialStreamingHints(
                                    key = hash,
                                    handle = handle,
                                    ti = ti,
                                    selectedIndices = selectedSet,
                                    priorityMap = priorityMap
                                )
                            }
                        } else {
                            activeStreamPieceByHash.remove(hash)
                            activeStreamFileByHash.remove(hash)
                            lastCriticalDeadlineMsByHash.remove(hash)
                            handle.unsetFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)
                            handle.clearPieceDeadlines()
                            if (ti != null && ti.isValid) {
                                applyFilePrioritiesToHandle(handle, ti, selectedSet, priorityMap)
                            }
                            if (TorrentStatusState.fromName(entity.status) != TorrentStatusState.PAUSED) {
                                handle.unsetFlags(TorrentFlags.UPLOAD_MODE.or_(TorrentFlags.STOP_WHEN_READY))
                                handle.setFlags(TorrentFlags.AUTO_MANAGED)
                                handle.resume()
                            }
                        }
                    }
                }
            }
        }
        rebuildTorrentList()
    }

    fun updateFileSelection(infoHash: String, selectedIndices: Set<Int>) {
        scope.launch {
            operationMutex.withLock {
                val hash = infoHash.lowercase(Locale.ROOT)
                lastAppliedPrioritiesByHash.remove(hash)
                val dao = torrentDao ?: return@withLock
                val entity = dao.getTorrentByHash(hash) ?: return@withLock

                val sm = sessionManager
                val handle = if (sm != null && sm.isRunning) findHandle(sm, hash) else null
                val ti = TorrentInfoCopies.of(hash)
                    ?: entity.torrentFilePath?.let { File(it) }?.takeIf { it.exists() }?.let { runCatching { TorrentInfo(it) }.getOrNull() }

                if (ti != null && ti.isValid) {
                    val existingMap = parseFilePrioritiesCsv(entity.filePrioritiesCsv).toMutableMap()
                    for (i in 0 until ti.numFiles()) {
                        if (i in selectedIndices) {
                            if (existingMap[i] == TorrentFilePriority.SKIP) {
                                existingMap[i] = TorrentFilePriority.NORMAL
                            }
                        } else {
                            existingMap[i] = TorrentFilePriority.SKIP
                        }
                    }
                    if (handle != null && handle.isValid) {
                        applyFilePrioritiesToHandle(handle, ti, selectedIndices, existingMap)
                        if (isSequentialOn(entity)) {
                            applySequentialStreamingHints(handle, ti, selectedIndices, existingMap, key = hash)
                        }
                        runCatching { handle.saveResumeData() }
                    }
                    val fileProgress = runCatching { handle?.fileProgress(TorrentHandle.PIECE_GRANULARITY) }.getOrNull()
                    val updatedFiles = buildFileItemsFromInfo(ti, entity.savePath, selectedIndices, fileProgress, existingMap)
                    val selectedBytes = updatedFiles.filter { it.selected }.sumOf { it.sizeBytes }
                    val csv = when {
                        updatedFiles.isNotEmpty() && selectedIndices.isEmpty() -> SELECTED_NONE_SENTINEL
                        selectedIndices.size >= updatedFiles.size -> null
                        else -> selectedIndices.sorted().joinToString(",")
                    }
                    dao.updateFilePriorities(hash, csv, encodeFilePrioritiesCsv(existingMap), selectedBytes)
                    liveRuntimeMap.compute(hash) { _, prev ->
                        (prev ?: LiveTorrentRuntime()).copy(
                            selectedSizeBytes = selectedBytes,
                            files = updatedFiles
                        )
                    }
                    rebuildTorrentList()
                }
            }
        }
    }

    fun updateFilePriority(infoHash: String, fileIndex: Int, priority: TorrentFilePriority) {
        scope.launch {
            operationMutex.withLock {
                val hash = infoHash.lowercase(Locale.ROOT)
                lastAppliedPrioritiesByHash.remove(hash)
                val dao = torrentDao ?: return@withLock
                val entity = dao.getTorrentByHash(hash) ?: return@withLock

                val sm = sessionManager
                val handle = if (sm != null && sm.isRunning) findHandle(sm, hash) else null
                val ti = TorrentInfoCopies.of(hash)
                    ?: entity.torrentFilePath?.let { File(it) }?.takeIf { it.exists() }?.let { runCatching { TorrentInfo(it) }.getOrNull() }

                if (ti != null && ti.isValid) {
                    val currentSelected = parseSelectedCsv(entity.selectedFileIndicesCsv)?.toMutableSet()
                        ?: (0 until ti.numFiles()).toMutableSet()
                    val priorityMap = parseFilePrioritiesCsv(entity.filePrioritiesCsv).toMutableMap()
                    priorityMap[fileIndex] = priority
                    if (priority.isWanted) {
                        currentSelected.add(fileIndex)
                    } else {
                        currentSelected.remove(fileIndex)
                    }

                    if (handle != null && handle.isValid) {
                        applyFilePrioritiesToHandle(handle, ti, currentSelected, priorityMap)
                        if (isSequentialOn(entity)) {
                            applySequentialStreamingHints(handle, ti, currentSelected, priorityMap, key = hash)
                        }
                        runCatching { handle.saveResumeData() }
                    }

                    val fileProgress = runCatching { handle?.fileProgress(TorrentHandle.PIECE_GRANULARITY) }.getOrNull()
                    val updatedFiles = buildFileItemsFromInfo(ti, entity.savePath, currentSelected, fileProgress, priorityMap)
                    val selectedBytes = updatedFiles.filter { it.selected }.sumOf { it.sizeBytes }
                    val csv = when {
                        updatedFiles.isNotEmpty() && currentSelected.isEmpty() -> SELECTED_NONE_SENTINEL
                        currentSelected.size >= updatedFiles.size -> null
                        else -> currentSelected.sorted().joinToString(",")
                    }
                    dao.updateFilePriorities(hash, csv, encodeFilePrioritiesCsv(priorityMap), selectedBytes)

                    liveRuntimeMap.compute(hash) { _, prev ->
                        (prev ?: LiveTorrentRuntime()).copy(
                            selectedSizeBytes = selectedBytes,
                            files = updatedFiles
                        )
                    }
                    rebuildTorrentList()
                }
            }
        }
    }

    fun forceRecheck(infoHash: String) {
        scope.launch {
            val hash = infoHash.lowercase(Locale.ROOT)
            lastAppliedPrioritiesByHash.remove(hash)
            val sm = sessionManager ?: return@launch
            if (!sm.isRunning) return@launch
            val handle = findHandle(sm, hash)
            if (handle != null && handle.isValid) {
                runCatching { handle.forceRecheck() }
            }
        }
    }

    fun deleteTorrent(infoHash: String, deleteFilesFromDisk: Boolean) {
        val hash = infoHash.lowercase(Locale.ROOT)
        deletedHashes.add(hash)
        pendingMetadataFetchHashes.remove(hash)
        pendingMetadataSaveMap.remove(hash)?.cancel()
        TorrentStreamServer.unregisterTorrent(hash)
        liveRuntimeMap.remove(hash)
        lastCellularSampledBytes.remove(hash)
        autoPausedReasons.remove(hash)
        lastDbPersistMs.remove(hash)
        seedingSessionStartMs.remove(hash)
        lastFileListKeyByHash.remove(hash)
        lastFileListBuildMsByHash.remove(hash)
        exportingHashes.remove(hash)
        activeStreamPieceByHash.remove(hash)
        activeStreamFileByHash.remove(hash)
        lastCriticalDeadlineMsByHash.remove(hash)
        lastAppliedPrioritiesByHash.remove(hash)
        sequentialModeByHash.remove(hash)
        lastPriorityRepairMsByHash.remove(hash)
        lastResumeSaveMsByHash.remove(hash)
        lastStorageCheckMsByHash.remove(hash)
        policyBypassHashes.remove(hash)
        cellularBytesByHash.remove(hash)
        forgetSchedulePausedHash(hash)
        cancelTorrentSchedule(hash)
        if (_streamBufferingState.value?.infoHash == hash) {
            cancelStreamBuffering()
        }
        FileSafetyScanner.removeReport(FileSafetyScanner.torrentKey(hash))
        rebuildTorrentList()

        scope.launch {
            val dao = torrentDao
            val entity = dao?.getTorrentByHash(hash)
            if (dao != null) {
                runCatching { dao.deleteTorrentByHash(hash) }
            }
            rebuildTorrentList()
            syncForegroundService()

            val performEngineAndDiskCleanup: () -> Unit = {
                // Copies made in Downloads or a picked folder are separate from the torrent's own files,
                // so the engine won't remove them: delete them while the file list is still known.
                if (deleteFilesFromDisk && entity != null) {
                    runCatching { deleteExportedCopies(entity) }
                        .onFailure { Log.w(TAG, "Couldn't delete exported copies of $hash", it) }
                }
                val sm = sessionManager
                if (sm != null && sm.isRunning) {
                    val handle = findHandle(sm, hash)
                    if (handle != null && handle.isValid) {
                        runCatching {
                            if (deleteFilesFromDisk) {
                                TorrentInfoCopies.whileRemoving(hash) { sm.remove(handle, SessionHandle.DELETE_FILES) }
                            } else {
                                TorrentInfoCopies.whileRemoving(hash) { sm.remove(handle) }
                            }
                        }
                    } else if (deleteFilesFromDisk && entity != null) {
                        deleteTorrentDataFromDiskFallback(entity)
                    }
                } else if (deleteFilesFromDisk && entity != null) {
                    deleteTorrentDataFromDiskFallback(entity)
                }

                entity?.torrentFilePath?.let { runCatching { File(it).delete() } }
                entity?.resumeDataPath?.let { runCatching { File(it).delete() } }
                runCatching { File(metaDir(), "$hash.torrent").delete() }
                runCatching { File(metaDir(), "$hash.resume").delete() }
            }

            val acquired = withTimeoutOrNull(3_000L) {
                operationMutex.withLock {
                    performEngineAndDiskCleanup()
                }
                true
            } ?: false
            if (!acquired) {
                performEngineAndDiskCleanup()
            }
        }
    }

    fun pauseTorrents(hashes: Collection<String>) {
        hashes.distinct().forEach { pauseTorrent(it) }
    }

    fun resumeTorrents(hashes: Collection<String>) {
        hashes.distinct().forEach { resumeTorrent(it) }
    }

    fun deleteTorrents(hashes: Collection<String>, deleteFilesFromDisk: Boolean) {
        hashes.distinct().forEach { deleteTorrent(it, deleteFilesFromDisk) }
    }

    fun forceRecheckTorrents(hashes: Collection<String>) {
        hashes.distinct().forEach { forceRecheck(it) }
    }

    fun setSequentialForTorrents(hashes: Collection<String>, enabled: Boolean) {
        hashes.distinct().forEach { toggleSequentialDownload(it, enabled) }
    }

    internal fun isQueued(task: TorrentTask): Boolean =
        task.status == TorrentStatusState.PAUSED && task.errorMessage == QUEUED_NOTICE

    fun pauseAllActive() {
        val activeHashes = _torrents.value
            .filter { it.status.isActiveTransfer || isQueued(it) }
            .map { it.infoHash }
        activeHashes.forEach { pauseTorrent(it) }
    }

    suspend fun pauseAllActiveSuspend() {
        awaitInitialized()
        val activeHashes = _torrents.value
            .filter { it.status.isActiveTransfer || isQueued(it) }
            .map { it.infoHash }
        activeHashes.forEach { pauseTorrentSuspend(it) }
    }

    /**
     * Android's dataSync time limit ran out: pause every running or queued torrent, ask libtorrent to save
     * resume data, then save the DHT state. They resume when the user opens Getter.
     */
    suspend fun pauseForTimeLimitSuspend() {
        awaitInitialized()
        val activeHashes = _torrents.value
            .filter { it.status.isActiveTransfer || isQueued(it) }
            .map { it.infoHash }
        activeHashes.forEach {
            pauseTorrentSuspend(it, autoReason = TorrentAutoPauseReason.TIME_LIMIT, notice = TIME_LIMIT_MESSAGE)
        }
        saveDhtSessionState()
    }

    fun hasInterruptedWork(): Boolean {
        if (!UserPreferencesManager.resumeInterruptedTransfers.value) return false
        return _torrents.value.any {
            it.status == TorrentStatusState.PAUSED &&
                autoPausedReasons[it.infoHash] == TorrentAutoPauseReason.INTERRUPTED
        }
    }

    /**
     * Restarts torrents paused by process death ([resumeInterrupted]) or by Android's time limit
     * ([resumeTimeLimited]). Outside the download schedule they are handed to the scheduler instead.
     */
    fun resumeDeferred(resumeInterrupted: Boolean, resumeTimeLimited: Boolean) {
        if (!resumeInterrupted && !resumeTimeLimited) return
        launchTracked {
            awaitInitialized()
            val resumeInterruptedAllowed = UserPreferencesManager.resumeInterruptedTransfers.value
            val insideWindow = isInsideScheduleWindowOrOff()
            val toResume = mutableListOf<String>()
            val heldForSchedule = mutableListOf<String>()
            for (task in _torrents.value) {
                if (task.status != TorrentStatusState.PAUSED) continue
                val reason = autoPausedReasons[task.infoHash] ?: continue
                if (reason != TorrentAutoPauseReason.INTERRUPTED && reason != TorrentAutoPauseReason.TIME_LIMIT) continue
                if (reason == TorrentAutoPauseReason.INTERRUPTED && !resumeInterruptedAllowed) {
                    autoPausedReasons.remove(task.infoHash)
                    liveRuntimeMap.computeIfPresent(task.infoHash) { _, prev -> prev.copy(errorMessageOverride = null) }
                    torrentDao?.updateTorrentStatus(task.infoHash, TorrentStatusState.PAUSED.name, null)
                    continue
                }
                val eligible = (reason == TorrentAutoPauseReason.INTERRUPTED && resumeInterrupted) ||
                    (reason == TorrentAutoPauseReason.TIME_LIMIT && resumeTimeLimited)
                if (!eligible) continue
                if (insideWindow) toResume += task.infoHash else heldForSchedule += task.infoHash
            }
            if (heldForSchedule.isNotEmpty()) {
                writeSchedulePausedHashes(readSchedulePausedHashes() + heldForSchedule)
                val resumesAt = com.getter.core.DownloadScheduler.formatMinuteOfDay(UserPreferencesManager.schedulerStartMinute.value)
                heldForSchedule.forEach { hash ->
                    pauseTorrentSuspend(hash, autoReason = TorrentAutoPauseReason.SCHEDULE, notice = "Paused by schedule · Resumes at $resumesAt")
                }
            }
            toResume.forEach { hash ->
                autoPausedReasons.remove(hash)
                operationMutex.withLock { resumeTorrentLocked(hash, bypassMobilePolicy = false) }
            }
        }
    }

    fun resumeAllPaused() {
        val pausedHashes = _torrents.value
            .filter { it.status == TorrentStatusState.PAUSED || it.status == TorrentStatusState.ERROR }
            .map { it.infoHash }
        pausedHashes.forEach { resumeTorrent(it) }
    }

    fun hasAnyActiveTorrents(): Boolean {
        return _torrents.value.any { it.status.isActiveTransfer }
    }

    fun hasAutoResumePending(): Boolean {
        return _torrents.value.any { task ->
            if (task.status != TorrentStatusState.PAUSED) return@any false
            when (autoPausedReasons[task.infoHash]) {
                null, TorrentAutoPauseReason.MOBILE_SEEDING, TorrentAutoPauseReason.SCHEDULE,
                TorrentAutoPauseReason.TIME_LIMIT, TorrentAutoPauseReason.INTERRUPTED -> false
                TorrentAutoPauseReason.OFFLINE -> UserPreferencesManager.autoResumeOnReconnect.value
                else -> true
            }
        }
    }

    private suspend fun reattachEntityToSession(
        sm: SessionManager,
        entity: TorrentTaskEntity,
        startPaused: Boolean
    ): TorrentHandle? {
        val saveDir = resolveWritableTorrentDir(entity.savePath)
        if (saveDir.absolutePath != entity.savePath) {
            runCatching {
                torrentDao?.upsertTorrent(entity.copy(savePath = saveDir.absolutePath))
            }
        }
        val torrentFile = entity.torrentFilePath?.let { File(it) }?.takeIf { it.exists() }
            ?: File(metaDir(), "${entity.infoHash}.torrent").takeIf { it.exists() }
        val resumeFile = entity.resumeDataPath?.let { File(it) }?.takeIf { it.exists() }
            ?: File(metaDir(), "${entity.infoHash}.resume").takeIf { it.exists() }
        val selectedSet = parseSelectedCsv(entity.selectedFileIndicesCsv)
        val priorityMap = parseFilePrioritiesCsv(entity.filePrioritiesCsv)

        return runCatching {
            addTorrentSync(
                sm = sm,
                hash = entity.infoHash,
                saveDir = saveDir,
                torrentFile = torrentFile,
                resumeFile = resumeFile,
                magnetUri = entity.magnetUri,
                selectedFileIndices = selectedSet,
                priorityMap = priorityMap,
                maxDownloadKbps = entity.maxDownloadKbps,
                maxUploadKbps = entity.maxUploadKbps,
                sequentialDownload = entity.sequentialDownload,
                startPaused = startPaused
            )
        }.onFailure {
            Log.e(TAG, "Failed to reattach torrent ${entity.infoHash}", it)
        }.getOrNull()
    }

    private fun buildTorrentFlags(sequential: Boolean, startPaused: Boolean): torrent_flags_t {
        var flags = TorrentFlags.NEED_SAVE_RESUME.or_(TorrentFlags.UPDATE_SUBSCRIBE)
        flags = if (startPaused) {
            flags.or_(TorrentFlags.PAUSED)
        } else {
            flags.or_(TorrentFlags.AUTO_MANAGED)
        }
        if (sequential) {
            flags = flags.or_(TorrentFlags.SEQUENTIAL_DOWNLOAD)
        }
        if (!UserPreferencesManager.torrentEnablePex.value) {
            flags = flags.or_(TorrentFlags.DISABLE_PEX)
        }
        return flags
    }

    internal fun findHandle(sm: SessionManager, hexHash: String): TorrentHandle? {
        return runCatching {
            val h = sm.find(Sha1Hash.parseHex(hexHash))
            if (h != null && h.isValid) h else null
        }.getOrNull()
    }

    internal const val QUEUED_NOTICE = "Queued · Starts when a download slot is free"
    private const val LOAD_FAILED_MESSAGE = "Couldn't load this torrent · Tap Resume to try again"
    private const val INTERRUPTED_MESSAGE = com.getter.core.DownloadManagerCore.INTERRUPTED_MESSAGE
    private const val TIME_LIMIT_MESSAGE = com.getter.core.DownloadManagerCore.TIME_LIMIT_MESSAGE

    fun hasActiveTorrentDownloads(): Boolean = _torrents.value.any {
        it.status == TorrentStatusState.DOWNLOADING || it.status == TorrentStatusState.FETCHING_METADATA
    }

    fun findTorrent(infoHash: String?): TorrentTask? {
        val hash = infoHash?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return _torrents.value.firstOrNull { it.infoHash == hash }
    }

    private const val SCHEDULE_PREFS = "getter_torrent_schedule"
    private const val KEY_SCHEDULE_PAUSED = "schedule_paused_hashes"
    private const val KEY_START_AT = "start_at_entries"

    private fun schedulePrefs() = appContext?.getSharedPreferences(SCHEDULE_PREFS, Context.MODE_PRIVATE)

    @Synchronized
    internal fun readSchedulePausedHashes(): Set<String> =
        schedulePrefs()?.getStringSet(KEY_SCHEDULE_PAUSED, emptySet())?.toSet().orEmpty()

    @Synchronized
    internal fun writeSchedulePausedHashes(hashes: Set<String>) {
        schedulePrefs()?.edit()?.putStringSet(KEY_SCHEDULE_PAUSED, HashSet(hashes))?.apply()
    }

    private fun forgetSchedulePausedHash(hash: String) {
        val current = readSchedulePausedHashes()
        if (hash in current) writeSchedulePausedHashes(current - hash)
    }

    @Volatile
    private var startTimes: Map<String, Long>? = null

    @Synchronized
    internal fun startTimesCache(): Map<String, Long> {
        startTimes?.let { return it }
        val loaded = schedulePrefs()?.getStringSet(KEY_START_AT, emptySet()).orEmpty().mapNotNull { entry ->
            val hash = entry.substringBefore('|')
            val at = entry.substringAfter('|', "").toLongOrNull()
            if (hash.isNotBlank() && at != null) hash to at else null
        }.toMap()
        startTimes = loaded
        return loaded
    }

    @Synchronized
    internal fun writeStartTimes(updated: Map<String, Long>) {
        startTimes = updated
        schedulePrefs()?.edit()
            ?.putStringSet(KEY_START_AT, HashSet(updated.map { (h, at) -> "$h|$at" }))
            ?.apply()
    }

    internal fun rebuildTorrentList() {
        val mapped = latestDbEntities
            .filterNot { deletedHashes.contains(it.infoHash) }
            .map { entity ->
            val rt = liveRuntimeMap[entity.infoHash]
            val effectiveStatus = rt?.statusOverride ?: TorrentStatusState.fromName(entity.status)
            TorrentTask(
                infoHash = entity.infoHash,
                name = entity.name,
                magnetUri = entity.magnetUri,
                savePath = entity.savePath,
                totalSizeBytes = rt?.totalSizeBytes ?: entity.totalSizeBytes,
                selectedSizeBytes = rt?.selectedSizeBytes ?: entity.selectedSizeBytes,
                downloadedBytes = rt?.downloadedBytes ?: entity.downloadedBytes,
                uploadedBytes = rt?.uploadedBytes ?: entity.uploadedBytes,
                downloadSpeedBps = if (effectiveStatus.isActiveTransfer) rt?.downloadSpeedBps ?: 0L else 0L,
                uploadSpeedBps = if (effectiveStatus.isActiveTransfer) rt?.uploadSpeedBps ?: 0L else 0L,
                connectedSeeds = if (effectiveStatus.isActiveTransfer) rt?.connectedSeeds ?: 0 else 0,
                totalSeeds = if (effectiveStatus.isActiveTransfer) rt?.totalSeeds ?: 0 else 0,
                connectedPeers = if (effectiveStatus.isActiveTransfer) rt?.connectedPeers ?: 0 else 0,
                totalPeers = if (effectiveStatus.isActiveTransfer) rt?.totalPeers ?: 0 else 0,
                pieceCount = rt?.pieceCount ?: entity.pieceCount,
                pieceLength = rt?.pieceLength ?: entity.pieceLength,
                status = effectiveStatus,
                sequentialDownload = entity.sequentialDownload,
                pieceMap = rt?.pieceMap,
                files = rt?.files.orEmpty(),
                errorMessage = rt?.errorMessageOverride ?: entity.errorMessage,
                createdAt = entity.createdAt,
                maxDownloadKbps = rt?.maxDownloadKbpsOverride ?: entity.maxDownloadKbps,
                maxUploadKbps = rt?.maxUploadKbpsOverride ?: entity.maxUploadKbps,
                exportedToPublic = rt?.exportedToPublicOverride ?: entity.exportedToPublic,
                scheduledStartTime = startTimesCache()[entity.infoHash],
                priority = TransferPriority.fromCode(rt?.priorityOverride ?: entity.priority)
            )
        }
        _torrents.value = mapped
    }

    internal fun syncForegroundService() {
        val ctx = appContext ?: return
        val activeTorrents = hasAnyActiveTorrents()
        if (activeTorrents) {
            ForegroundServiceLauncher.start(ctx, DownloadForegroundService.ACTION_SYNC_STATE)
        } else {
            val intent = Intent(ctx, DownloadForegroundService::class.java).apply {
                action = DownloadForegroundService.ACTION_STOP_IF_IDLE
            }
            runCatching { ctx.startService(intent) }
        }
    }
}
