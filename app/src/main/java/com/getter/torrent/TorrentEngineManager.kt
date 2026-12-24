package com.getter.torrent

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import android.provider.MediaStore
import android.util.Log
import com.getter.core.BandwidthCoordinator
import com.getter.core.DownloadManagerCore
import com.getter.core.FairShareAllocator
import com.getter.core.TorrentShareLimiter
import com.getter.core.TransferPriority
import com.getter.core.NetworkMonitor
import com.getter.core.NetworkConnectionFactory
import com.getter.core.ProxyType
import com.getter.core.FileSafetyScanner
import com.getter.core.SystemFileIntegration
import com.getter.core.TorrentEncryptionMode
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
import kotlinx.coroutines.NonCancellable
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.libtorrent4j.AddTorrentParams
import org.libtorrent4j.StorageMode
import org.libtorrent4j.AlertListener
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.PeerInfo
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionHandle
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus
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
import org.libtorrent4j.swig.peer_info
import org.libtorrent4j.swig.settings_pack
import org.libtorrent4j.swig.string_vector
import org.libtorrent4j.swig.torrent_flags_t
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext

private data class LiveTorrentRuntime(
    val downloadSpeedBps: Long = 0L,
    val uploadSpeedBps: Long = 0L,
    val connectedSeeds: Int = 0,
    val totalSeeds: Int = 0,
    val connectedPeers: Int = 0,
    val totalPeers: Int = 0,
    val downloadedBytes: Long? = null,
    val uploadedBytes: Long? = null,
    val selectedSizeBytes: Long? = null,
    val totalSizeBytes: Long? = null,
    val pieceCount: Int? = null,
    val pieceLength: Int? = null,
    val statusOverride: TorrentStatusState? = null,
    val pieceMap: TorrentPieceMap? = null,
    val files: List<TorrentFileItem> = emptyList(),
    val errorMessageOverride: String? = null,
    val maxDownloadKbpsOverride: Int? = null,
    val maxUploadKbpsOverride: Int? = null,
    val exportedToPublicOverride: Boolean? = null,
    val priorityOverride: Int? = null
)

enum class TorrentAutoPauseReason {
    OFFLINE,
    WIFI_ONLY,
    METERED_DATA,
    DAILY_CAP,
    MOBILE_SEEDING,
    TASK_CAP,
    SCHEDULE,
    /** Android's dataSync time limit ran out; resumes once the user opens Getter. */
    TIME_LIMIT,
    /** The process died mid-transfer (OEM task killer, low memory, reboot, update). */
    INTERRUPTED
}

data class TorrentStreamBufferingState(
    val infoHash: String,
    val fileName: String,
    val completedBootstrapPieces: Int,
    val totalBootstrapPieces: Int,
    val downloadedBootstrapBytes: Long,
    val totalBootstrapBytes: Long,
    val downloadSpeedBps: Long,
    val connectedSeeds: Int,
    val connectedPeers: Int,
    val statusText: String
)

object TorrentEngineManager {

    private const val TAG = "OPTorrentEngine"
    private const val CONNECTION_LIMIT_REFRESH_TICKS = 30
    const val SCHEDULE_ID_PREFIX = "torrent:"
    private const val USE_POSIX_DISK_IO = false
    private const val STORAGE_RESERVE_BYTES = 128L * 1024L * 1024L
    private const val DHT_BOOTSTRAP_NODES =
        "router.bittorrent.com:6881,dht.transmissionbt.com:6881,router.utorrent.com:6881,dht.aelitis.com:6881"
    private const val PIECE_MAP_BUCKETS = 128
    private const val MAX_TORRENT_FILE_BYTES = 25L * 1024L * 1024L
    private const val MAX_PEER_GEO_CACHE = 1000
    private const val SELECTED_NONE_SENTINEL = "NONE"

    private val PUBLIC_TRACKER_FEED_URLS = listOf(
        "https://raw.githubusercontent.com/ngosang/trackerslist/master/trackers_best.txt",
        "https://cf.trackerslist.com/best.txt",
        "https://cdn.jsdelivr.net/gh/ngosang/trackerslist@master/trackers_best.txt"
    )

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            Log.e(TAG, "Unhandled torrent engine error", throwable)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
    private val sessionLock = Any()
    private val operationMutex = Mutex()
    private val initialized = AtomicBoolean(false)
    private val initComplete = CompletableDeferred<Unit>()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var torrentDao: TorrentDao? = null

    @Volatile
    private var sessionManager: SessionManager? = null

    @Volatile
    private var nativeEngineAvailable: Boolean = true

    private val _torrents = MutableStateFlow<List<TorrentTask>>(emptyList())
    val torrents: StateFlow<List<TorrentTask>> = _torrents.asStateFlow()

    private val _engineError = MutableStateFlow<String?>(null)
    val engineError: StateFlow<String?> = _engineError.asStateFlow()

    private val _dhtNodeCount = MutableStateFlow(0L)
    val dhtNodeCount: StateFlow<Long> = _dhtNodeCount.asStateFlow()

    private val _hasSavedDhtState = MutableStateFlow(false)
    val hasSavedDhtState: StateFlow<Boolean> = _hasSavedDhtState.asStateFlow()

    private val liveRuntimeMap = ConcurrentHashMap<String, LiveTorrentRuntime>()
    private val fairShareKbpsByHash = ConcurrentHashMap<String, Int>()
    private val torrentShareLimiter = TorrentShareLimiter()
    private val connectionLimitByHash = ConcurrentHashMap<String, Int>()
    @Volatile
    private var connectionLimitRefreshTicks = 0
    private val lastCellularSampledBytes = ConcurrentHashMap<String, Long>()
    private val autoPausedReasons = com.getter.core.PersistentReasonMap<TorrentAutoPauseReason>(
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
    private val lastDbPersistMs = ConcurrentHashMap<String, Long>()

    private val seedingSessionStartMs = ConcurrentHashMap<String, Long>()
    private val lastFileListKeyByHash = ConcurrentHashMap<String, String>()
    private val lastFileListBuildMsByHash = ConcurrentHashMap<String, Long>()
    private const val SEEDING_MAX_SESSION_MS = 4L * 60L * 60L * 1000L
    private val pendingMetadataFetchHashes = ConcurrentHashMap.newKeySet<String>()
    private val deletedHashes = ConcurrentHashMap.newKeySet<String>()
    private val pendingMetadataSaveMap = ConcurrentHashMap<String, CompletableDeferred<ByteArray?>>()
    private val exportingHashes = ConcurrentHashMap.newKeySet<String>()
    private val activeStreamPieceByHash = ConcurrentHashMap<String, Int>()
    // Which file of the torrent the player is reading, so streaming favours that file and not
    // simply the largest unfinished video (an episode picked from a season pack, say).
    private val activeStreamFileByHash = ConcurrentHashMap<String, Int>()
    private val lastCriticalDeadlineMsByHash = ConcurrentHashMap<String, Pair<Int, Long>>()
    private val lastAppliedPrioritiesByHash = ConcurrentHashMap<String, Array<Priority>>()
    private val piecePriorityLock = Any()
    private val sequentialModeByHash = ConcurrentHashMap<String, Boolean>()
    private val lastPriorityRepairMsByHash = ConcurrentHashMap<String, Long>()
    private val lastResumeSaveMsByHash = ConcurrentHashMap<String, Long>()
    private val lastStorageCheckMsByHash = ConcurrentHashMap<String, Long>()
    private val policyBypassHashes: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val cellularBytesByHash = ConcurrentHashMap<String, Long>()
    private val completionNotifiedHashes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun isSequentialOn(entity: TorrentTaskEntity): Boolean =
        sequentialModeByHash[entity.infoHash] ?: entity.sequentialDownload
    private val peerCountryCache = ConcurrentHashMap<String, String>()
    private val pendingGeoIpSet = ConcurrentHashMap.newKeySet<String>()

    private val _streamBufferingState = MutableStateFlow<TorrentStreamBufferingState?>(null)
    val streamBufferingState: StateFlow<TorrentStreamBufferingState?> = _streamBufferingState.asStateFlow()

    @Volatile
    private var activeStreamBufferJob: Job? = null

    @Volatile
    private var activeStreamForceOpen: AtomicBoolean? = null

    @Volatile
    private var activeStreamLaunchCallback: (() -> Unit)? = null

    @Volatile
    private var latestDbEntities: List<TorrentTaskEntity> = emptyList()

    @Volatile
    private var lastDhtSaveMs: Long = 0L

    private var monitorJob: Job? = null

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

    private fun metaDir(): File {
        val ctx = requireNotNull(appContext) { "TorrentEngineManager not initialized" }
        return File(ctx.filesDir, "torrents_meta").apply { mkdirs() }
    }

    private fun dhtStateFile(): File = File(metaDir(), "dht_session.state")

    private fun tempFetchDir(): File {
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

    private fun resolveWritableTorrentDir(preferredPath: String?): File {
        val ctx = requireNotNull(appContext) { "TorrentEngineManager not initialized" }
        val requested = preferredPath?.takeIf { it.isNotBlank() }
            ?: UserPreferencesManager.downloadDirectory.value
        if (!requested.startsWith("content://", ignoreCase = true)) {
            val candidate = File(requested)
            if (canNativePosixWrite(candidate)) {
                return candidate
            }
        }
        val appExternalBase = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: ctx.filesDir
        val fallback = File(appExternalBase, "Torrents").apply { mkdirs() }
        Log.w(
            TAG,
            "Native POSIX write unavailable for $requested; using writable torrent dir ${fallback.absolutePath}"
        )
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(
                ctx,
                "Download folder isn't writable. Saving torrent in app storage; it will be copied to Downloads when finished.",
                Toast.LENGTH_LONG
            ).show()
        }
        return fallback
    }

    private fun isInAppPrivateStorage(ctx: Context, path: String): Boolean {
        if (path.isBlank()) return false
        val roots = listOfNotNull(ctx.getExternalFilesDir(null), ctx.filesDir)
        val target = runCatching { File(path).canonicalPath }.getOrDefault(path)
        return roots.any { root ->
            val rootPath = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
            target == rootPath || target.startsWith(rootPath + File.separator)
        }
    }

    private fun canNativePosixWrite(dir: File): Boolean {
        return runCatching {
            if (!dir.exists() && !dir.mkdirs()) return@runCatching false
            if (!dir.isDirectory) return@runCatching false
            val probeDir = File(dir, ".op_probe_${System.nanoTime()}")
            if (!probeDir.mkdirs()) return@runCatching false
            try {
                val probeFile = File(probeDir, "rw.tmp")
                probeFile.writeBytes(byteArrayOf(0x4F, 0x50, 0x44, 0x4C))
                val ok = probeFile.exists() && probeFile.length() == 4L
                probeFile.delete()
                ok
            } finally {
                probeDir.deleteRecursively()
            }
        }.getOrDefault(false)
    }

    private fun SessionParams.applyDiskBackend() {
        if (USE_POSIX_DISK_IO) setPosixDiskIO() else setDefaultDiskIO()
    }

    private fun ensureSessionStarted(): SessionManager? {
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

    private enum class DeviceClass { LOW, MID, HIGH }

    private val deviceClass: DeviceClass by lazy {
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

    private data class TransferTuning(
        val onCellular: Boolean,
        val streaming: Boolean,
        val capCellularUpload: Boolean,
        val downloadLimitKbps: Int,
        val maxActiveDownloads: Int
    )

    @Volatile
    private var appliedTransferTuning: TransferTuning? = null

    private fun currentTransferTuning(): TransferTuning {
        val snap = NetworkMonitor.networkState.value
        val onCellular = snap.isConnected && snap.isCellular && !snap.isWifi && !snap.isEthernet
        val streaming = activeStreamPieceByHash.isNotEmpty()
        val downloading = _torrents.value.any {
            it.status == TorrentStatusState.DOWNLOADING || it.status == TorrentStatusState.FETCHING_METADATA
        }
        val capUpload = onCellular && snap.isMetered && downloading &&
            !UserPreferencesManager.isInFreeNightDataWindow()
        val torrentCapKbps = UserPreferencesManager.torrentMaxDownloadKbps.value.coerceAtLeast(0)
        val globalKbps = runCatching { DownloadManagerCore.effectiveGlobalSpeedLimitKbps() }.getOrDefault(0)
        val directActive = runCatching { DownloadManagerCore.hasActiveDirectDownloads() }.getOrDefault(false)
        val sharedGlobalKbps = BandwidthCoordinator.torrentLimitKbps(globalKbps, directActive)
        val dlLimit = listOf(torrentCapKbps, sharedGlobalKbps).filter { it > 0 }.minOrNull() ?: 0
        return TransferTuning(
            onCellular = onCellular,
            streaming = streaming,
            capCellularUpload = capUpload,
            downloadLimitKbps = dlLimit,
            maxActiveDownloads = UserPreferencesManager.maxConcurrentDownloads.value.coerceIn(1, 6)
        )
    }

    private fun cellularUploadCapBytesPerSec(): Int {
        val upKbps = runCatching {
            val cm = appContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            cm?.getNetworkCapabilities(cm.activeNetwork)?.linkUpstreamBandwidthKbps ?: 0
        }.getOrDefault(0)
        if (upKbps <= 0) return 128 * 1024
        val halfUplinkBytes = upKbps.toLong() * 1000L / 8L / 2L
        return halfUplinkBytes.coerceIn(64L * 1024L, 2L * 1024L * 1024L).toInt()
    }

    private fun buildSettingsPack(isInitialStart: Boolean = true): SettingsPack {
        val batterySaver = UserPreferencesManager.batterySaverEnabled.value
        val dlKbps = UserPreferencesManager.torrentMaxDownloadKbps.value
        val ulKbps = UserPreferencesManager.torrentMaxUploadKbps.value
        val dhtEnabled = UserPreferencesManager.torrentEnableDht.value
        val lsdEnabled = UserPreferencesManager.torrentEnableLsd.value
        val encMode = UserPreferencesManager.torrentEncryptionMode.value

        val sp = if (isInitialStart) SettingsPack.defaultSettings() else SettingsPack()
        if (isInitialStart) {
            sp.listenInterfaces("0.0.0.0:0,[::]:0")
            sp.setDhtBootstrapNodes(DHT_BOOTSTRAP_NODES)
        } else if (dhtEnabled) {
            sp.setDhtBootstrapNodes(DHT_BOOTSTRAP_NODES)
        }
        sp.downloadRateLimit(if (dlKbps > 0) dlKbps * 1024 else 0)
        sp.uploadRateLimit(if (ulKbps > 0) ulKbps * 1024 else 0)
        // With a proxy set, don't open router ports or announce on the LAN: both reveal this device directly.
        val behindProxy = UserPreferencesManager.proxyType.value != ProxyType.DIRECT &&
            UserPreferencesManager.proxyHost.value.isNotBlank()
        sp.setEnableDht(dhtEnabled)
        sp.setEnableLsd(lsdEnabled && !behindProxy)

        sp.setBoolean(settings_pack.bool_types.validate_https_trackers.swigValue(), false)
        sp.setBoolean(settings_pack.bool_types.announce_to_all_trackers.swigValue(), true)
        sp.setBoolean(settings_pack.bool_types.announce_to_all_tiers.swigValue(), true)
        sp.setBoolean(settings_pack.bool_types.allow_multiple_connections_per_ip.swigValue(), true)
        sp.setBoolean(settings_pack.bool_types.enable_ip_notifier.swigValue(), false)
        sp.setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), !behindProxy)
        sp.setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), !behindProxy)
        sp.setBoolean(settings_pack.bool_types.enable_incoming_utp.swigValue(), true)
        sp.setBoolean(settings_pack.bool_types.enable_outgoing_utp.swigValue(), true)
        sp.setBoolean(settings_pack.bool_types.enable_incoming_tcp.swigValue(), true)
        sp.setBoolean(settings_pack.bool_types.enable_outgoing_tcp.swigValue(), true)

        sp.setInteger(
            settings_pack.int_types.mixed_mode_algorithm.swigValue(),
            settings_pack.bandwidth_mixed_algo_t.prefer_tcp.swigValue()
        )

        val encSwig = when (encMode) {
            TorrentEncryptionMode.FORCED -> settings_pack.enc_policy.pe_forced.swigValue()
            TorrentEncryptionMode.PREFERRED -> settings_pack.enc_policy.pe_enabled.swigValue()
            TorrentEncryptionMode.DISABLED -> settings_pack.enc_policy.pe_disabled.swigValue()
        }
        sp.setInteger(settings_pack.int_types.in_enc_policy.swigValue(), encSwig)
        sp.setInteger(settings_pack.int_types.out_enc_policy.swigValue(), encSwig)
        sp.setInteger(
            settings_pack.int_types.allowed_enc_level.swigValue(),
            settings_pack.enc_level.pe_both.swigValue()
        )
        sp.setBoolean(
            settings_pack.bool_types.prefer_rc4.swigValue(),
            encMode != TorrentEncryptionMode.DISABLED
        )

        val tuning = currentTransferTuning()
        appliedTransferTuning = tuning
        sp.downloadRateLimit(if (tuning.downloadLimitKbps > 0) tuning.downloadLimitKbps * 1024 else 0)

        sp.setInteger(settings_pack.int_types.auto_manage_interval.swigValue(), 5)
        // Under a rate limit blocks queue behind the limiter, so short timeouts snub good peers and
        // re-request blocks that were on their way.
        sp.setInteger(settings_pack.int_types.request_timeout.swigValue(), if (tuning.onCellular) 30 else 20)
        sp.setInteger(settings_pack.int_types.piece_timeout.swigValue(), if (tuning.onCellular) 20 else 15)
        sp.setInteger(settings_pack.int_types.whole_pieces_threshold.swigValue(), 3)
        sp.setInteger(
            settings_pack.int_types.request_queue_time.swigValue(),
            when {
                tuning.streaming -> 1
                tuning.onCellular -> 3
                else -> 2
            }
        )
        sp.setBoolean(settings_pack.bool_types.strict_end_game_mode.swigValue(), true)

        val isPriorityMode = UserPreferencesManager.bandwidthPriorityMode.value
        if (batterySaver && !isPriorityMode) {
            sp.connectionsLimit(60)
            sp.activeDownloads(minOf(2, tuning.maxActiveDownloads))
            sp.activeSeeds(1)
            sp.activeLimit(5)
            sp.tickInterval(1000)
            sp.inactivityTimeout(300)
            sp.maxQueuedDiskBytes(2 * 1024 * 1024)
            sp.setInteger(settings_pack.int_types.connection_speed.swigValue(), 20)
            sp.setInteger(settings_pack.int_types.torrent_connect_boost.swigValue(), 20)
            sp.setInteger(settings_pack.int_types.max_out_request_queue.swigValue(), 64)
            sp.setInteger(settings_pack.int_types.aio_threads.swigValue(), 2)
        } else if (isPriorityMode) {
            val maxConc = UserPreferencesManager.maxConcurrentDownloads.value.coerceIn(1, 8)
            val activeDl = maxOf(maxConc, 6)
            sp.connectionsLimit(400)
            sp.activeDownloads(activeDl)
            sp.activeSeeds(2)
            sp.activeLimit(12)
            sp.tickInterval(200)
            sp.inactivityTimeout(30)
            sp.maxQueuedDiskBytes(16 * 1024 * 1024)
            sp.setInteger(settings_pack.int_types.connection_speed.swigValue(), 100)
            sp.setInteger(settings_pack.int_types.torrent_connect_boost.swigValue(), 80)
            sp.setInteger(settings_pack.int_types.max_out_request_queue.swigValue(), 128)
            sp.setInteger(settings_pack.int_types.unchoke_slots_limit.swigValue(), 64)
            sp.setInteger(settings_pack.int_types.aio_threads.swigValue(), 4)
        } else {
            val activeDl = tuning.maxActiveDownloads
            sp.connectionsLimit(180)
            sp.activeDownloads(activeDl)
            sp.activeSeeds(4)
            sp.activeLimit(maxOf(activeDl + 6, 10))
            sp.tickInterval(250)
            sp.inactivityTimeout(600)
            sp.maxQueuedDiskBytes(8 * 1024 * 1024)
            sp.setInteger(settings_pack.int_types.connection_speed.swigValue(), 40)
            sp.setInteger(settings_pack.int_types.torrent_connect_boost.swigValue(), 40)
            sp.setInteger(settings_pack.int_types.max_out_request_queue.swigValue(), 64)
            sp.setInteger(settings_pack.int_types.unchoke_slots_limit.swigValue(), (4 * activeDl).coerceIn(8, 24))
            sp.setInteger(settings_pack.int_types.aio_threads.swigValue(), 4)
        }

        if (!batterySaver || isPriorityMode) {
            sp.setInteger(
                settings_pack.int_types.max_out_request_queue.swigValue(),
                if (deviceClass == DeviceClass.LOW) 250 else 500
            )
            if (deviceClass == DeviceClass.HIGH) {
                sp.maxQueuedDiskBytes(if (isPriorityMode) 48 * 1024 * 1024 else 32 * 1024 * 1024)
            }
            sp.setBoolean(settings_pack.bool_types.piece_extent_affinity.swigValue(), true)
        }

        if (ulKbps <= 0 && tuning.capCellularUpload) {
            sp.uploadRateLimit(cellularUploadCapBytesPerSec())
        }

        val proxyType = UserPreferencesManager.proxyType.value
        val proxyHost = UserPreferencesManager.proxyHost.value
        val proxyPort = UserPreferencesManager.proxyPort.value
        val proxyUser = UserPreferencesManager.proxyUsername.value
        val proxyPass = UserPreferencesManager.proxyPassword.value
        if (proxyType != ProxyType.DIRECT && proxyHost.isNotBlank()) {
            val hasAuth = proxyUser.isNotBlank()
            val pType = when (proxyType) {
                ProxyType.HTTP -> if (hasAuth) settings_pack.proxy_type_t.http_pw else settings_pack.proxy_type_t.http
                ProxyType.SOCKS5 -> if (hasAuth) settings_pack.proxy_type_t.socks5_pw else settings_pack.proxy_type_t.socks5
                ProxyType.DIRECT -> settings_pack.proxy_type_t.none
            }
            sp.setInteger(settings_pack.int_types.proxy_type.swigValue(), pType.swigValue())
            sp.setString(settings_pack.string_types.proxy_hostname.swigValue(), proxyHost)
            sp.setInteger(settings_pack.int_types.proxy_port.swigValue(), proxyPort)
            if (hasAuth) {
                sp.setString(settings_pack.string_types.proxy_username.swigValue(), proxyUser)
                sp.setString(settings_pack.string_types.proxy_password.swigValue(), proxyPass)
            }
            sp.setBoolean(settings_pack.bool_types.proxy_hostnames.swigValue(), true)
            sp.setBoolean(settings_pack.bool_types.proxy_peer_connections.swigValue(), true)
            sp.setBoolean(settings_pack.bool_types.proxy_tracker_connections.swigValue(), true)
        } else {
            sp.setInteger(
                settings_pack.int_types.proxy_type.swigValue(),
                settings_pack.proxy_type_t.none.swigValue()
            )
        }

        return sp
    }

    fun applyEngineSettings() {
        scope.launch {
            applyEngineSettingsSuspend()
        }
    }

    private suspend fun applyEngineSettingsSuspend() {
        run {
            val sm = sessionManager
            if (sm != null && sm.isRunning) {
                runCatching {
                    sm.applySettings(buildSettingsPack(isInitialStart = false))
                    val pexEnabled = UserPreferencesManager.torrentEnablePex.value
                    for (entity in latestDbEntities) {
                        val handle = findHandle(sm, entity.infoHash) ?: continue
                        if (pexEnabled) {
                            handle.unsetFlags(TorrentFlags.DISABLE_PEX)
                        } else {
                            handle.setFlags(TorrentFlags.DISABLE_PEX)
                        }
                    }
                }
            }
            enforceNetworkAndSeedingPolicies()
        }
    }

    fun onNetworkOrPolicyChanged() {
        scope.launch {
            applyEngineSettings()
            enforceNetworkAndSeedingPolicies()
        }
    }

    /** [onNetworkOrPolicyChanged] for callers that must wait, such as a broadcast receiver. */
    suspend fun onNetworkOrPolicyChangedSuspend() {
        awaitInitialized()
        applyEngineSettingsSuspend()
        awaitPendingOperations(5_000L)
    }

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
                val ti = runCatching { handle.torrentFile() }.getOrNull() ?: return@launch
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
                val ti = runCatching { handle.torrentFile() }.getOrNull()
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
                enforceSeedingRuleForHandle(handle, hash, entity)
                rebuildTorrentList()
                syncForegroundService()
            }
        }
    }

    suspend fun parseTorrentSource(
        context: Context,
        magnetOrUrl: String? = null,
        contentUri: Uri? = null,
        cookies: String? = null,
        userAgent: String? = null,
        onStageUpdate: (String) -> Unit = {}
    ): Result<TorrentMetadataPreview> = withContext(Dispatchers.IO) {
        runCatching {
            init(context)

            if (contentUri != null) {
                onStageUpdate("Reading .torrent file…")
                val rawBytes = context.contentResolver.openInputStream(contentUri)?.use {
                    readBytesLimited(it, MAX_TORRENT_FILE_BYTES)
                } ?: throw IllegalStateException("Could not read .torrent file from storage")
                if (rawBytes.isEmpty()) throw IllegalStateException("Selected .torrent file is empty")
                return@runCatching decodeTorrentBytesToPreview(
                    rawBytes = rawBytes,
                    magnetUri = null,
                    sourceLabel = contentUri.lastPathSegment ?: "Local .torrent"
                )
            }

            val raw = magnetOrUrl?.trim().orEmpty()
            if (raw.isBlank()) throw IllegalArgumentException("Empty torrent source")

            if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) {
                onStageUpdate("Downloading .torrent metadata…")
                // Goes through the user's proxy/DoH, and drops cookies on redirects to other sites.
                val conn = NetworkConnectionFactory.openFollowingRedirects(
                    rawUrl = raw,
                    method = "GET",
                    rangeHeader = null,
                    cookies = cookies,
                    userAgent = userAgent,
                    refererUrl = null,
                    readTimeoutMs = 20_000
                )
                val bytes = try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        throw IllegalStateException("Server returned HTTP $code for .torrent file")
                    }
                    val contentLen = conn.contentLengthLong
                    if (contentLen > MAX_TORRENT_FILE_BYTES) {
                        throw IllegalStateException(".torrent file exceeds 25 MB safety limit")
                    }
                    conn.inputStream.use { readBytesLimited(it, MAX_TORRENT_FILE_BYTES) }
                } finally {
                    conn.disconnect()
                }
                return@runCatching decodeTorrentBytesToPreview(
                    rawBytes = bytes,
                    magnetUri = null,
                    sourceLabel = raw.substringAfterLast('/').substringBefore('?').ifBlank { "Remote .torrent" }
                )
            }

            if (!TorrentFileHelper.isMagnetUri(raw)) {
                throw IllegalArgumentException("Unsupported torrent link. Paste a magnet:? link or pick a .torrent file.")
            }

            onStageUpdate("Starting torrent core & DHT…")
            val sm = ensureSessionStarted()
                ?: throw IllegalStateException(_engineError.value ?: "Unable to start native torrent engine")

            val fetchedPreview = fetchMagnetMetadata(
                sm = sm,
                magnetUri = raw,
                timeoutSeconds = 40,
                onStageUpdate = onStageUpdate
            )
            if (fetchedPreview != null) {
                return@runCatching fetchedPreview
            }

            val parsedParams = runCatching { AddTorrentParams.parseMagnetUri(raw) }.getOrNull()
            val hash = runCatching { parsedParams?.infoHashes?.best?.toHex()?.lowercase(Locale.ROOT) }.getOrNull()
                ?: TorrentFileHelper.extractInfoHashFromMagnet(raw)
                ?: throw IllegalStateException("Invalid magnet link (missing btih info-hash)")
            val name = parsedParams?.name?.takeIf { it.isNotBlank() }
                ?: TorrentFileHelper.extractDisplayNameFromMagnet(raw)

            TorrentMetadataPreview(
                infoHash = hash,
                name = name,
                totalSizeBytes = 0L,
                pieceCount = 0,
                pieceLength = 0,
                files = emptyList(),
                torrentBytes = null,
                magnetUri = raw,
                sourceLabel = "Magnet (Metadata pending peers)"
            )
        }
    }

    private suspend fun fetchMagnetMetadata(
        sm: SessionManager,
        magnetUri: String,
        timeoutSeconds: Int,
        onStageUpdate: (String) -> Unit
    ): TorrentMetadataPreview? {
        val ec = error_code()
        val parsed = libtorrent.parse_magnet_uri(magnetUri, ec)
        if (ec.failed()) {
            Log.w(TAG, "parse_magnet_uri failed: ${ec.message()}")
            return null
        }

        val hash = runCatching {
            AddTorrentParams(parsed).infoHashes?.best?.toHex()?.lowercase(Locale.ROOT)
        }.getOrNull()
            ?: TorrentFileHelper.extractInfoHashFromMagnet(magnetUri)
            ?: return null

        val cachedMetaFile = File(metaDir(), "$hash.torrent")
        if (cachedMetaFile.exists() && cachedMetaFile.length() in 1L..MAX_TORRENT_FILE_BYTES) {
            val cachedBytes = runCatching {
                cachedMetaFile.inputStream().use { readBytesLimited(it, MAX_TORRENT_FILE_BYTES) }
            }.getOrNull()
            if (cachedBytes != null && cachedBytes.isNotEmpty()) {
                val decoded = runCatching {
                    decodeTorrentBytesToPreview(cachedBytes, magnetUri, "Magnet Link")
                }.getOrNull()
                if (decoded != null) return decoded
            }
        }

        val existingHandle = findHandle(sm, hash)
        if (existingHandle != null && existingHandle.isValid) {
            val existingTi = runCatching { existingHandle.torrentFile() }.getOrNull()
            if (existingTi != null && existingTi.isValid) {
                return buildPreviewFromTorrentInfo(
                    ti = existingTi,
                    rawBytes = null,
                    magnetUri = magnetUri,
                    sourceLabel = "Magnet Link"
                )
            }
            val deadline = System.currentTimeMillis() + timeoutSeconds * 1000L
            while (coroutineContext.isActive && System.currentTimeMillis() < deadline) {
                val ti = runCatching { existingHandle.torrentFile() }.getOrNull()
                if (ti != null && ti.isValid) {
                    return buildPreviewFromTorrentInfo(
                        ti = ti,
                        rawBytes = null,
                        magnetUri = magnetUri,
                        sourceLabel = "Magnet Link"
                    )
                }
                val st = runCatching { existingHandle.status() }.getOrNull()
                onStageUpdate("Fetching metadata… (${st?.numPeers() ?: 0} peers · DHT ${sm.dhtNodes()} nodes)")
                delay(250L)
            }
            return null
        }

        val mergedTrackers = mergeTrackersList(
            existingTrackers = parsed.getTrackers().toList(),
            magnetUri = magnetUri,
            includePublicFallbacks = true
        )
        parsed.setTrackers(string_vector(mergedTrackers))
        parsed.setSave_path(tempFetchDir().absolutePath)
        val fetchFlags = TorrentFlags.UPLOAD_MODE
            .or_(TorrentFlags.STOP_WHEN_READY)
            .or_(TorrentFlags.UPDATE_SUBSCRIBE)
        parsed.setFlags(fetchFlags)

        pendingMetadataFetchHashes.add(hash)
        var addedTempHandle: TorrentHandle? = null
        try {
            val addEc = error_code()
            val swigHandle = sm.swig().add_torrent(parsed, addEc)
            if (addEc.failed() || !swigHandle.is_valid()) {
                Log.w(TAG, "Temp magnet fetch add_torrent failed: ${addEc.message()}")
                return null
            }
            val handle = TorrentHandle(swigHandle)
            addedTempHandle = handle
            stripWebTorrentTrackers(handle)

            runCatching {
                handle.resume()
                handle.forceReannounce()
                handle.forceDHTAnnounce()
            }

            val startMs = System.currentTimeMillis()
            val deadlineMs = startMs + timeoutSeconds * 1000L
            var lastReannounceMs = startMs

            while (coroutineContext.isActive && System.currentTimeMillis() < deadlineMs) {
                val ti = runCatching { handle.torrentFile() }.getOrNull()
                if (ti != null && ti.isValid && ti.numFiles() > 0) {
                    onStageUpdate("Metadata received! Building file list…")
                    val deferred = CompletableDeferred<ByteArray?>()
                    pendingMetadataSaveMap[hash] = deferred
                    runCatching { handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT) }
                    val rawBytes = withTimeoutOrNull(2_500L) { deferred.await() }
                    pendingMetadataSaveMap.remove(hash)

                    if (rawBytes != null && rawBytes.isNotEmpty()) {
                        val decoded = runCatching {
                            decodeTorrentBytesToPreview(rawBytes, magnetUri, "Magnet Link")
                        }.getOrNull()
                        if (decoded != null && decoded.files.isNotEmpty()) {
                            return decoded
                        }
                    }
                    return buildPreviewFromTorrentInfo(
                        ti = ti,
                        rawBytes = rawBytes,
                        magnetUri = magnetUri,
                        sourceLabel = "Magnet Link"
                    )
                }

                val now = System.currentTimeMillis()
                val st = runCatching { handle.status() }.getOrNull()
                val peers = st?.numPeers() ?: 0
                val dhtNodes = runCatching { sm.dhtNodes() }.getOrDefault(0L)
                val elapsedSec = ((now - startMs) / 1000L).coerceAtLeast(1L)
                onStageUpdate(
                    if (peers > 0) {
                        "Downloading metadata from $peers peer${if (peers == 1) "" else "s"}… (${elapsedSec}s)"
                    } else {
                        "Searching swarm… (DHT: $dhtNodes nodes · ${elapsedSec}s)"
                    }
                )

                if (peers == 0 && now - lastReannounceMs >= 6_000L) {
                    lastReannounceMs = now
                    runCatching {
                        handle.forceReannounce()
                        handle.forceDHTAnnounce()
                    }
                }
                delay(200L)
            }
            return null
        } finally {
            try {
                pendingMetadataSaveMap.remove(hash)?.cancel()
                val toRemove = addedTempHandle
                if (toRemove != null) {
                    withContext(NonCancellable) {
                        runCatching {
                            if (toRemove.isValid) {
                                sm.swig().remove_torrent(toRemove.swig())
                            }
                        }
                        val waitDeadline = System.currentTimeMillis() + 600L
                        while (System.currentTimeMillis() < waitDeadline) {
                            if (findHandle(sm, hash) == null) break
                            delay(40L)
                        }
                    }
                }
            } finally {
                pendingMetadataFetchHashes.remove(hash)
            }
        }
    }

    private fun readBytesLimited(stream: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            if (n == 0) continue
            total += n
            if (total > maxBytes) {
                throw IllegalStateException("Torrent file exceeds ${maxBytes / (1024 * 1024)} MB safety limit")
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun buildPreviewFromTorrentInfo(
        ti: TorrentInfo,
        rawBytes: ByteArray?,
        magnetUri: String?,
        sourceLabel: String
    ): TorrentMetadataPreview {
        val hash = ti.infoHash().toHex().lowercase(Locale.ROOT)
        val saveBase = UserPreferencesManager.downloadDirectory.value
        val files = buildFileItemsFromInfo(ti, saveBase, null, null)
        return TorrentMetadataPreview(
            infoHash = hash,
            name = ti.name().ifBlank { "Torrent ${hash.take(8)}" },
            totalSizeBytes = ti.totalSize(),
            pieceCount = ti.numPieces(),
            pieceLength = ti.pieceLength(),
            files = files,
            torrentBytes = rawBytes,
            magnetUri = magnetUri,
            sourceLabel = sourceLabel
        )
    }

    private fun decodeTorrentBytesToPreview(
        rawBytes: ByteArray,
        magnetUri: String?,
        sourceLabel: String
    ): TorrentMetadataPreview {
        val ti = TorrentInfo.bdecode(rawBytes)
        if (!ti.isValid) {
            throw IllegalStateException("Invalid or corrupted torrent metadata")
        }
        return buildPreviewFromTorrentInfo(
            ti = ti,
            rawBytes = rawBytes,
            magnetUri = magnetUri,
            sourceLabel = sourceLabel
        )
    }

    private fun extractTrackersFromMagnet(magnetUri: String?): List<String> {
        if (magnetUri.isNullOrBlank()) return emptyList()
        val query = magnetUri.substringAfter("?", "")
        if (query.isBlank()) return emptyList()
        return query.split("&")
            .filter { it.startsWith("tr=", ignoreCase = true) }
            .mapNotNull { param ->
                val rawVal = param.substringAfter("=")
                runCatching { URLDecoder.decode(rawVal, "UTF-8").trim() }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
            }
            .distinct()
    }

    /**
     * Only plain BitTorrent trackers are used. WebTorrent (wss:// / ws://) trackers make libtorrent open WebRTC
     * connections, and the bundled WebRTC stack (libdatachannel / libjuice) corrupts the native heap and aborts
     * the whole app when several such torrents run together.
     */
    private fun isSupportedTrackerUrl(url: String): Boolean {
        val u = url.trim()
        return u.startsWith("udp://", true) || u.startsWith("http://", true) || u.startsWith("https://", true)
    }

    private fun mergeTrackersList(
        existingTrackers: List<String>,
        magnetUri: String?,
        includePublicFallbacks: Boolean
    ): List<String> {
        val merged = LinkedHashSet<String>()
        existingTrackers.forEach { tr -> if (isSupportedTrackerUrl(tr)) merged.add(tr.trim()) }
        extractTrackersFromMagnet(magnetUri).forEach { if (isSupportedTrackerUrl(it)) merged.add(it) }
        val shouldInjectPublic = includePublicFallbacks &&
            UserPreferencesManager.torrentAutoInjectPublicTrackers.value
        if (shouldInjectPublic) {
            val publicPool = UserPreferencesManager.torrentPublicTrackers.value
                .ifEmpty { UserPreferencesManager.DEFAULT_PUBLIC_TRACKERS }
            for (tr in publicPool) {
                if (merged.size >= 30) break
                if (isSupportedTrackerUrl(tr)) merged.add(tr.trim())
            }
        }
        return merged.toList()
    }

    /** Safety net: drops any WebTorrent tracker that still reached a live torrent. */
    private fun stripWebTorrentTrackers(handle: TorrentHandle) {
        runCatching {
            val current = handle.trackers()
            if (current.any { !isSupportedTrackerUrl(it.url()) }) {
                handle.replaceTrackers(current.filter { isSupportedTrackerUrl(it.url()) })
            }
        }
    }

    suspend fun refreshPublicTrackersList(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var fetched: List<String> = emptyList()
            var lastError: Throwable? = null
            for (feedUrl in PUBLIC_TRACKER_FEED_URLS) {
                val attempt = runCatching {
                    val conn = NetworkConnectionFactory.openConnection(feedUrl).apply {
                        connectTimeout = 10_000
                        readTimeout = 12_000
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", "Getter/1.0")
                    }
                    try {
                        if (conn.responseCode !in 200..299) {
                            throw IllegalStateException("HTTP ${conn.responseCode}")
                        }
                        conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                            reader.lineSequence()
                                .map { it.trim() }
                                .filter { line ->
                                    line.isNotEmpty() && (
                                        line.startsWith("udp://", true) ||
                                            line.startsWith("http://", true) ||
                                            line.startsWith("https://", true)
                                        )
                                }
                                .distinct()
                                .take(50)
                                .toList()
                        }
                    } finally {
                        conn.disconnect()
                    }
                }
                if (attempt.isSuccess && attempt.getOrNull().orEmpty().size >= 5) {
                    fetched = attempt.getOrNull().orEmpty()
                    break
                } else {
                    lastError = attempt.exceptionOrNull()
                }
            }

            if (fetched.isEmpty()) {
                throw IllegalStateException(lastError?.message ?: "Unable to fetch public trackers list")
            }

            UserPreferencesManager.setTorrentPublicTrackers(fetched)

            val sm = sessionManager
            if (sm != null && sm.isRunning) {
                val topTrackers = fetched.take(20)
                for (entity in latestDbEntities) {
                    val handle = findHandle(sm, entity.infoHash) ?: continue
                    val ti = runCatching { handle.torrentFile() }.getOrNull()
                    if (ti?.isPrivate() == true) continue
                    for (tr in topTrackers) {
                        runCatching { handle.addTracker(AnnounceEntry(tr)) }
                    }
                    runCatching {
                        handle.forceReannounce()
                        handle.saveResumeData()
                    }
                }
            }

            fetched.size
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
            runCatching { sm.swig().remove_torrent(existing.swig()) }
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

        val liveTi = runCatching { handle.torrentFile() }.getOrNull()?.takeIf { it.isValid } ?: ownedTi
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

    private suspend fun resumeTorrentLocked(infoHash: String, bypassMobilePolicy: Boolean = false) {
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
                    val ti = runCatching { handle.torrentFile() }.getOrNull()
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
                    val ti = runCatching { handle.torrentFile() }.getOrNull()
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
                runCatching { sm.remove(handle) }
            }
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

    private suspend fun setSequentialDownloadLocked(infoHash: String, enabled: Boolean) {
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
                    val ti = runCatching { handle.torrentFile() }.getOrNull()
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
                val ti = runCatching { handle?.torrentFile() }.getOrNull()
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
                val ti = runCatching { handle?.torrentFile() }.getOrNull()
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

    fun setTorrentSpeedLimits(infoHash: String, maxDownloadKbps: Int, maxUploadKbps: Int) {
        scope.launch {
            operationMutex.withLock {
                val hash = infoHash.lowercase(Locale.ROOT)
                val safeDl = maxDownloadKbps.coerceAtLeast(0)
                val safeUl = maxUploadKbps.coerceAtLeast(0)
                torrentDao?.updateSpeedLimits(hash, safeDl, safeUl)

                val sm = sessionManager
                if (sm != null && sm.isRunning) {
                    val handle = findHandle(sm, hash)
                    if (handle != null && handle.isValid) {
                        applyPerTorrentSpeedLimitsToHandle(handle, safeDl, safeUl)
                    }
                }
                liveRuntimeMap.compute(hash) { _, prev ->
                    (prev ?: LiveTorrentRuntime()).copy(
                        maxDownloadKbpsOverride = safeDl,
                        maxUploadKbpsOverride = safeUl
                    )
                }
                rebuildTorrentList()
            }
        }
    }

    fun getTrackersSnapshot(infoHash: String): List<TorrentTrackerInfo> {
        val hash = infoHash.lowercase(Locale.ROOT)
        val sm = sessionManager ?: return emptyList()
        if (!sm.isRunning) return emptyList()
        val handle = findHandle(sm, hash) ?: return emptyList()
        if (!handle.isValid) return emptyList()

        return runCatching {
            val entries = handle.trackers().orEmpty()
            entries.map { entry ->
                val url = entry.url().orEmpty()
                val tier = entry.tier().toInt()
                val endpoints = runCatching { entry.endpoints().orEmpty() }.getOrDefault(emptyList())

                var isUpdating = false
                var hasSuccess = false
                var bestSeeds = -1
                var bestPeers = -1
                var maxFails = 0
                var lastErrMsg = ""

                for (ep in endpoints) {
                    val ih = runCatching { ep.infohashV1()?.swig() }.getOrNull() ?: continue
                    val updating = runCatching { ih.getUpdating() }.getOrDefault(false)
                    val fails = runCatching { ih.getFails().toInt() }.getOrDefault(0)
                    val errCode = runCatching { ih.getLast_error() }.getOrNull()
                    val errFailed = errCode != null && runCatching { errCode.failed() }.getOrDefault(false)
                    val errText = if (errFailed) runCatching { errCode?.message().orEmpty() }.getOrDefault("") else ""
                    val msgText = runCatching { ih.getMessage().orEmpty() }.getOrDefault("")
                    val scrapeSeeds = runCatching { ih.getScrape_complete() }.getOrDefault(-1)
                    val scrapePeers = runCatching { ih.getScrape_incomplete() }.getOrDefault(-1)
                    val startSent = runCatching { ih.getStart_sent() }.getOrDefault(false)

                    if (updating) isUpdating = true
                    if (scrapeSeeds > bestSeeds) bestSeeds = scrapeSeeds
                    if (scrapePeers > bestPeers) bestPeers = scrapePeers
                    if (fails > maxFails) maxFails = fails
                    if (startSent && !errFailed && fails == 0) hasSuccess = true
                    if (lastErrMsg.isBlank()) {
                        lastErrMsg = errText.ifBlank { msgText }
                    }
                }

                val status = when {
                    isUpdating -> TorrentTrackerStatus.UPDATING
                    hasSuccess -> TorrentTrackerStatus.WORKING
                    maxFails > 0 || lastErrMsg.isNotBlank() -> TorrentTrackerStatus.ERROR
                    else -> TorrentTrackerStatus.IDLE
                }

                TorrentTrackerInfo(
                    url = url,
                    tier = tier,
                    status = status,
                    seeds = bestSeeds,
                    peers = bestPeers,
                    fails = maxFails,
                    message = lastErrMsg
                )
            }.sortedWith(
                compareBy<TorrentTrackerInfo> {
                    when (it.status) {
                        TorrentTrackerStatus.WORKING -> 0
                        TorrentTrackerStatus.UPDATING -> 1
                        TorrentTrackerStatus.IDLE -> 2
                        TorrentTrackerStatus.ERROR -> 3
                    }
                }.thenBy { it.tier }.thenBy { it.url }
            )
        }.getOrDefault(emptyList())
    }

    fun forceReannounce(infoHash: String) {
        scope.launch {
            val hash = infoHash.lowercase(Locale.ROOT)
            val sm = sessionManager ?: return@launch
            if (!sm.isRunning) return@launch
            val handle = findHandle(sm, hash) ?: return@launch
            if (handle.isValid) {
                runCatching {
                    handle.forceReannounce()
                    handle.forceDHTAnnounce()
                }
            }
        }
    }

    fun addCustomTrackers(infoHash: String, rawTrackersText: String): Int {
        val hash = infoHash.lowercase(Locale.ROOT)
        val urls = rawTrackersText
            .split('\n', '\r', ' ', '\t', ',')
            .map { it.trim() }
            .filter {
                it.startsWith("udp://", true) ||
                    it.startsWith("http://", true) ||
                    it.startsWith("https://", true)
            }
            .distinct()
        if (urls.isEmpty()) return 0

        scope.launch {
            val sm = sessionManager
            if (sm != null && sm.isRunning) {
                val handle = findHandle(sm, hash)
                if (handle != null && handle.isValid) {
                    urls.forEach { url ->
                        runCatching { handle.addTracker(AnnounceEntry(url)) }
                    }
                    runCatching {
                        handle.forceReannounce()
                        handle.saveResumeData()
                    }
                }
            }

            val dao = torrentDao ?: return@launch
            val entity = dao.getTorrentByHash(hash) ?: return@launch
            val existingMagnet = entity.magnetUri
            if (!existingMagnet.isNullOrBlank()) {
                val existingSet = extractTrackersFromMagnet(existingMagnet).toSet()
                val extra = urls.filter { it !in existingSet }
                if (extra.isNotEmpty()) {
                    val appended = buildString {
                        append(existingMagnet)
                        extra.forEach { tr ->
                            append("&tr=")
                            append(runCatching { URLEncoder.encode(tr, "UTF-8") }.getOrDefault(tr))
                        }
                    }
                    dao.upsertTorrent(entity.copy(magnetUri = appended, updatedAt = System.currentTimeMillis()))
                }
            }
        }

        return urls.size
    }

    fun getPeersSnapshot(infoHash: String): List<TorrentPeerInfo> {
        val hash = infoHash.lowercase(Locale.ROOT)
        val sm = sessionManager ?: return emptyList()
        if (!sm.isRunning) return emptyList()
        val handle = findHandle(sm, hash) ?: return emptyList()
        if (!handle.isValid) return emptyList()

        return runCatching {
            val rawPeers: List<PeerInfo> = handle.peerInfo().orEmpty()
            val encMask = peer_info.rc4_encrypted.to_int() or peer_info.plaintext_encrypted.to_int()
            val utpMask = peer_info.utp_socket.to_int()
            val seedMask = peer_info.seed.to_int()

            val ipsToResolve = mutableListOf<String>()
            val result = rawPeers.map { p ->
                val fullIp = p.ip().orEmpty()
                val cleanIp = stripPortFromEndpoint(fullIp)
                val cachedCountry = resolveCachedOrLanCountry(cleanIp)
                if (cachedCountry.isEmpty() && cleanIp.isNotBlank()) {
                    ipsToResolve.add(cleanIp)
                }
                val flags = p.flags()
                TorrentPeerInfo(
                    ip = fullIp.ifBlank { cleanIp },
                    client = p.client()?.takeIf { it.isNotBlank() } ?: "Unknown client",
                    countryCode = cachedCountry,
                    isEncrypted = (flags and encMask) != 0,
                    isUtp = (flags and utpMask) != 0,
                    isSeed = (flags and seedMask) != 0,
                    progressPercent = (p.progress() * 100f).toInt().coerceIn(0, 100),
                    downloadSpeedBps = p.downSpeed().toLong().coerceAtLeast(0L),
                    uploadSpeedBps = p.upSpeed().toLong().coerceAtLeast(0L),
                    totalDownloadedBytes = p.totalDownload().coerceAtLeast(0L),
                    totalUploadedBytes = p.totalUpload().coerceAtLeast(0L)
                )
            }.sortedWith(
                compareByDescending<TorrentPeerInfo> { it.downloadSpeedBps }
                    .thenByDescending { it.uploadSpeedBps }
                    .thenByDescending { it.progressPercent }
            )

            if (ipsToResolve.isNotEmpty()) {
                scheduleGeoIpLookup(ipsToResolve)
            }
            result
        }.getOrDefault(emptyList())
    }

    private fun stripPortFromEndpoint(endpoint: String): String {
        val trimmed = endpoint.trim()
        if (trimmed.startsWith("[")) {
            return trimmed.substringAfter("[").substringBefore("]")
        }
        val colonCount = trimmed.count { it == ':' }
        return if (colonCount == 1) trimmed.substringBefore(':') else trimmed
    }

    private fun resolveCachedOrLanCountry(ip: String): String {
        if (ip.isBlank()) return ""
        peerCountryCache[ip]?.let { return it }
        val isLan = ip.startsWith("10.") ||
            ip.startsWith("192.168.") ||
            ip.startsWith("127.") ||
            ip == "::1" ||
            ip.startsWith("fe80:", true) ||
            ip.startsWith("fc", true) ||
            ip.startsWith("fd", true) ||
            (ip.startsWith("172.") && ip.split('.').getOrNull(1)?.toIntOrNull() in 16..31)
        if (isLan) {
            peerCountryCache[ip] = "LAN"
            return "LAN"
        }
        return ""
    }

    private fun scheduleGeoIpLookup(ips: List<String>) {
        val fresh = ips.distinct().filter { ip ->
            !peerCountryCache.containsKey(ip) && pendingGeoIpSet.add(ip)
        }.take(40)
        if (fresh.isEmpty()) return
        // The free lookup service only speaks plain HTTP. With a proxy set the user wants their
        // traffic hidden, so don't send the peer list anywhere; flags just stay blank.
        if (NetworkConnectionFactory.buildConfiguredProxy() != java.net.Proxy.NO_PROXY) {
            fresh.forEach { pendingGeoIpSet.remove(it) }
            return
        }

        scope.launch {
            try {
                val body = JSONArray(fresh).toString()
                val conn = NetworkConnectionFactory.openConnection("http://ip-api.com/batch?fields=query,countryCode").apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    setRequestProperty("Content-Type", "application/json")
                }
                try {
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    if (conn.responseCode in 200..299) {
                        val respText = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        val arr = JSONArray(respText)
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val q = obj.optString("query")
                            val cc = obj.optString("countryCode")
                            if (q.isNotBlank() && cc.length == 2) {
                                if (peerCountryCache.size >= MAX_PEER_GEO_CACHE) {
                                    peerCountryCache.clear()
                                }
                                peerCountryCache[q] = cc.uppercase(Locale.ROOT)
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (_: Throwable) {
            } finally {
                fresh.forEach { pendingGeoIpSet.remove(it) }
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
                                sm.remove(handle, SessionHandle.DELETE_FILES)
                            } else {
                                sm.remove(handle)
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

    private fun isQueued(task: TorrentTask): Boolean =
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

    fun isPieceReady(infoHash: String, pieceIndex: Int): Boolean {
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

    fun isTorrentActiveForStreaming(infoHash: String): Boolean {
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

    fun clearActiveStreamPlayhead(infoHash: String) {
        val hash = infoHash.lowercase(Locale.ROOT)
        activeStreamPieceByHash.remove(hash)
        activeStreamFileByHash.remove(hash)
        lastCriticalDeadlineMsByHash.remove(hash)
    }

    fun cancelStreamBuffering() {
        activeStreamForceOpen = null
        activeStreamLaunchCallback = null
        activeStreamBufferJob?.cancel()
        activeStreamBufferJob = null
        _streamBufferingState.value = null
    }

    fun forceLaunchBufferedStream() {
        activeStreamForceOpen?.set(true)
    }

    fun prioritizeStreamWindow(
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
            val ti = runCatching { handle.torrentFile() }.getOrNull()?.takeIf { it.isValid } ?: return@runCatching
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

    fun streamOrOpenTorrentFile(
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
            val ti = runCatching { handle?.torrentFile() }.getOrNull()?.takeIf { it.isValid }
                ?: entity?.torrentFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() in 1L..MAX_TORRENT_FILE_BYTES }?.let {
                    runCatching { TorrentInfo(it) }.getOrNull()?.takeIf { info -> info.isValid }
                }

            if (ti == null || !ti.isValid) {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        appCtx,
                        "Metadata is still loading… try playing again in a moment",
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
                        val chooser = Intent.createChooser(viewIntent, "Stream ${fileItem.name}").apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        val opened = runCatching { context.startActivity(chooser) }.isSuccess
                        if (!opened) {
                            android.widget.Toast.makeText(
                                appCtx,
                                "Install VLC Media Player to stream live torrents",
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

    fun openTorrentFile(context: Context, fileItem: TorrentFileItem) {
        val appCtx = context.applicationContext
        scope.launch {
            val file = File(fileItem.fullPath)
            if (!file.exists()) {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        appCtx,
                        "Buffering first pieces… wait a moment to play",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
                return@launch
            }
            val mime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(file.extension)
            val intent = SystemFileIntegration.buildOpenFileChooserIntent(
                context = appCtx,
                filePath = file.absolutePath,
                mimeType = mime,
                title = fileItem.name
            )
            if (intent != null) {
                withContext(Dispatchers.Main) {
                    runCatching { context.startActivity(intent) }
                        .onFailure {
                            android.widget.Toast.makeText(
                                appCtx,
                                "No app found to play ${file.extension.uppercase(Locale.ROOT)}",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                }
            }
        }
    }

    fun exportTorrentToPublicDownloads(
        infoHash: String,
        onResult: ((exportedCount: Int, error: String?) -> Unit)? = null
    ) {
        scope.launch {
            val hash = infoHash.lowercase(Locale.ROOT)
            val ctx = appContext
            val entity = torrentDao?.getTorrentByHash(hash)
            if (ctx == null || entity == null) {
                withContext(Dispatchers.Main) { onResult?.invoke(0, "Torrent not found") }
                return@launch
            }
            val sm = sessionManager
            val handle = if (sm != null && sm.isRunning) findHandle(sm, hash) else null
            val ti = runCatching { handle?.torrentFile() }.getOrNull()
                ?: entity.torrentFilePath?.let { File(it) }?.takeIf { it.exists() }?.let {
                    runCatching { TorrentInfo(it) }.getOrNull()
                }
            val (count, err) = performExportToPublicDownloads(ctx, entity, ti)
            rebuildTorrentList()
            withContext(Dispatchers.Main) {
                onResult?.invoke(count, err)
            }
        }
    }

    private suspend fun performExportToPublicDownloads(
        ctx: Context,
        entity: TorrentTaskEntity,
        ti: TorrentInfo?
    ): Pair<Int, String?> {
        val hash = entity.infoHash
        if (!exportingHashes.add(hash)) return 0 to null
        return try {
            val selectedSet = parseSelectedCsv(entity.selectedFileIndicesCsv)
            val sourceEntries = mutableListOf<Pair<File, String>>()

            val safeBaseDir = runCatching { File(entity.savePath).canonicalFile }.getOrNull()
            if (ti != null && ti.isValid) {
                val fs = ti.files()
                for (i in 0 until fs.numFiles()) {
                    if (fs.padFileAt(i)) continue
                    if (selectedSet != null && i !in selectedSet) continue
                    val rel = fs.filePath(i)
                    val src = File(entity.savePath, rel)
                    val insideRoot = safeBaseDir == null ||
                        runCatching { src.canonicalPath.startsWith(safeBaseDir.path) }.getOrDefault(false)
                    if (insideRoot && src.exists() && src.isFile && src.length() > 0L) {
                        sourceEntries.add(src to rel)
                    }
                }
            } else {
                val fallbackRoot = File(entity.savePath, entity.name)
                if (fallbackRoot.exists()) {
                    if (fallbackRoot.isFile) {
                        sourceEntries.add(fallbackRoot to fallbackRoot.name)
                    } else {
                        fallbackRoot.walkTopDown().filter { it.isFile && it.length() > 0L }.forEach { f ->
                            val rel = f.relativeTo(File(entity.savePath)).path.replace('\\', '/')
                            sourceEntries.add(f to rel)
                        }
                    }
                }
            }

            if (sourceEntries.isEmpty()) {
                return 0 to "No completed files found to export"
            }

            var exportedCount = 0
            val customTreeUri = entity.destinationTreeUri?.takeIf { it.startsWith("content://", ignoreCase = true) }

            if (customTreeUri != null) {
                val safeTorrentFolder = sanitizePathSegment(entity.name).ifBlank { "Torrent" }
                for ((src, relPath) in sourceEntries) {
                    val parentSegments = sanitizeRelativeSegments(relPath.substringBeforeLast('/', ""))
                        .ifEmpty { if (sourceEntries.size > 1) listOf(safeTorrentFolder) else emptyList() }
                    val targetTreeUri = SystemFileIntegration.resolveOrCreateSafSubfolder(
                        context = ctx,
                        rootTreeUri = Uri.parse(customTreeUri),
                        relativeSubfolders = parentSegments
                    )?.toString() ?: customTreeUri
                    val mime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(src.extension)
                    val ok = SystemFileIntegration.exportFileToSafTree(
                        context = ctx,
                        sourceFile = src,
                        treeUriString = targetTreeUri,
                        displayName = src.name,
                        mimeType = mime
                    ) != null
                    if (ok) exportedCount++
                }
            } else {
                val publicDownloadPath = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                ).absolutePath
                val alreadyInPublicDownloads = entity.savePath.startsWith(publicDownloadPath, ignoreCase = true)

                if (alreadyInPublicDownloads) {
                    for ((src, _) in sourceEntries) {
                        val mime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(src.extension)
                        SystemFileIntegration.scanMediaFile(ctx, src, mime)
                        exportedCount++
                    }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val resolver = ctx.contentResolver
                    val safeTorrentFolder = sanitizePathSegment(entity.name).ifBlank { "Torrent" }
                    for ((src, relPath) in sourceEntries) {
                        val parentSegments = sanitizeRelativeSegments(relPath.substringBeforeLast('/', ""))
                        val subDir = if (parentSegments.isNotEmpty()) {
                            "${Environment.DIRECTORY_DOWNLOADS}/Getter/${parentSegments.joinToString("/")}"
                        } else {
                            "${Environment.DIRECTORY_DOWNLOADS}/Getter/$safeTorrentFolder"
                        }
                        if (isAlreadyExportedInMediaStore(resolver, subDir, src.name, src.length())) {
                            exportedCount++
                            continue
                        }
                        val mime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(src.extension)
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, src.name)
                            put(MediaStore.Downloads.MIME_TYPE, mime)
                            put(MediaStore.Downloads.RELATIVE_PATH, subDir)
                            put(MediaStore.Downloads.IS_PENDING, 1)
                        }
                        val insertedUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        if (insertedUri != null) {
                            val copyOk = runCatching {
                                val out = resolver.openOutputStream(insertedUri)
                                    ?: throw IllegalStateException("Unable to open MediaStore destination stream")
                                out.use { stream ->
                                    src.inputStream().use { inp -> inp.copyTo(stream, 64 * 1024) }
                                }
                                val finishValues = ContentValues().apply {
                                    put(MediaStore.Downloads.IS_PENDING, 0)
                                }
                                resolver.update(insertedUri, finishValues, null, null)
                            }.isSuccess
                            if (copyOk) {
                                exportedCount++
                            } else {
                                runCatching { resolver.delete(insertedUri, null, null) }
                            }
                        }
                    }
                } else {
                    val destBase = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "Getter"
                    ).apply { mkdirs() }
                    val canonicalBase = destBase.canonicalPath
                    for ((src, relPath) in sourceEntries) {
                        val safeParts = sanitizeRelativeSegments(relPath)
                        if (safeParts.isEmpty()) continue
                        val destFile = safeParts.fold(destBase) { acc, seg -> File(acc, seg) }
                        if (!destFile.canonicalPath.startsWith(canonicalBase)) continue
                        if (destFile.exists() && destFile.length() == src.length()) {
                            exportedCount++
                            continue
                        }
                        destFile.parentFile?.mkdirs()
                        val copyOk = runCatching {
                            src.inputStream().use { inp ->
                                destFile.outputStream().use { out -> inp.copyTo(out, 64 * 1024) }
                            }
                        }.isSuccess
                        if (copyOk) {
                            val mime = com.getter.core.MdmFileUtils.guessMimeTypeFromExtension(destFile.extension)
                            SystemFileIntegration.scanMediaFile(ctx, destFile, mime)
                            exportedCount++
                        }
                    }
                }
            }

            val allExported = exportedCount >= sourceEntries.size && exportedCount > 0
            if (allExported) {
                torrentDao?.updateExportedToPublic(hash, true)
                liveRuntimeMap.compute(hash) { _, prev ->
                    (prev ?: LiveTorrentRuntime()).copy(exportedToPublicOverride = true)
                }
            }
            val errMsg = if (exportedCount == 0) "Export failed — unable to write files to storage" else null
            exportedCount to errMsg
        } catch (t: Throwable) {
            Log.e(TAG, "Auto-export to public Downloads failed for $hash", t)
            0 to (t.message ?: "Export failed")
        } finally {
            exportingHashes.remove(hash)
        }
    }

    private fun sanitizeRelativeSegments(rawRel: String): List<String> {
        return rawRel.replace('\\', '/')
            .split('/')
            .mapNotNull { seg ->
                val trimmed = seg.trim()
                if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") {
                    null
                } else {
                    sanitizePathSegment(trimmed).takeIf { it.isNotBlank() && it != "." && it != ".." }
                }
            }
    }

    private fun isAlreadyExportedInMediaStore(
        resolver: android.content.ContentResolver,
        relativeDir: String,
        displayName: String,
        expectedSize: Long
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || expectedSize <= 0L) return false
        val normalizedNoSlash = relativeDir.trimEnd('/')
        val withSlash = "$normalizedNoSlash/"
        return runCatching {
            val projection = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.SIZE)
            val selection =
                "(${MediaStore.Downloads.RELATIVE_PATH} = ? OR ${MediaStore.Downloads.RELATIVE_PATH} = ?) AND " +
                    "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.SIZE} = ? AND " +
                    "${MediaStore.Downloads.IS_PENDING} = 0"
            val args = arrayOf(normalizedNoSlash, withSlash, displayName, expectedSize.toString())
            resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection, args, null)?.use { c ->
                c.moveToFirst()
            } ?: false
        }.getOrDefault(false)
    }

    private fun sanitizePathSegment(raw: String): String {
        return raw.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().take(80)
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

    /**
     * Removes the copies [performExportToPublicDownloads] made, found at the same places it writes to.
     * A copy is only deleted when its name and size match the torrent's file.
     */
    private fun deleteExportedCopies(entity: TorrentTaskEntity) {
        val ctx = appContext ?: return
        val publicDownloadPath = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
        val customTreeUri = entity.destinationTreeUri?.takeIf { it.startsWith("content://", ignoreCase = true) }
        // Saved straight into Downloads: those are the torrent's own files, which the engine deletes.
        if (customTreeUri == null && entity.savePath.startsWith(publicDownloadPath, ignoreCase = true)) return

        val handleTi = sessionManager?.takeIf { it.isRunning }?.let { findHandle(it, entity.infoHash) }
            ?.let { h -> runCatching { h.torrentFile() }.getOrNull() }
        val ti = handleTi?.takeIf { it.isValid }
            ?: entity.torrentFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() in 1L..MAX_TORRENT_FILE_BYTES }
                ?.let { runCatching { TorrentInfo(it) }.getOrNull() }?.takeIf { it.isValid }
            ?: return
        val fs = ti.files()
        val entries = (0 until fs.numFiles())
            .filter { !fs.padFileAt(it) && fs.fileSize(it) > 0L }
            .map { Triple(fs.filePath(it).replace('\\', '/'), fs.fileName(it), fs.fileSize(it)) }
        if (entries.isEmpty()) return
        val safeTorrentFolder = sanitizePathSegment(entity.name).ifBlank { "Torrent" }

        if (customTreeUri != null) {
            val root = Uri.parse(customTreeUri)
            for ((relPath, name, size) in entries) {
                val parentSegments = sanitizeRelativeSegments(relPath.substringBeforeLast('/', ""))
                    .ifEmpty { if (entries.size > 1) listOf(safeTorrentFolder) else emptyList() }
                SystemFileIntegration.deleteSafFile(ctx, root, parentSegments, name, size)
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = ctx.contentResolver
            for ((relPath, name, size) in entries) {
                val parentSegments = sanitizeRelativeSegments(relPath.substringBeforeLast('/', ""))
                val subDir = if (parentSegments.isNotEmpty()) {
                    "${Environment.DIRECTORY_DOWNLOADS}/Getter/${parentSegments.joinToString("/")}"
                } else {
                    "${Environment.DIRECTORY_DOWNLOADS}/Getter/$safeTorrentFolder"
                }
                val noSlash = subDir.trimEnd('/')
                runCatching {
                    val selection =
                        "(${MediaStore.Downloads.RELATIVE_PATH} = ? OR ${MediaStore.Downloads.RELATIVE_PATH} = ?) AND " +
                            "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.SIZE} = ?"
                    val args = arrayOf(noSlash, "$noSlash/", name, size.toString())
                    resolver.query(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        arrayOf(MediaStore.Downloads._ID),
                        selection,
                        args,
                        null
                    )?.use { c ->
                        while (c.moveToNext()) {
                            val uri = android.content.ContentUris.withAppendedId(
                                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                c.getLong(0)
                            )
                            runCatching { resolver.delete(uri, null, null) }
                        }
                    }
                }
            }
        } else {
            val destBase = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Getter")
            val canonicalBase = runCatching { destBase.canonicalPath }.getOrNull() ?: return
            for ((relPath, _, size) in entries) {
                val safeParts = sanitizeRelativeSegments(relPath)
                if (safeParts.isEmpty()) continue
                val destFile = safeParts.fold(destBase) { acc, seg -> File(acc, seg) }
                if (!destFile.canonicalPath.startsWith(canonicalBase)) continue
                if (destFile.isFile && destFile.length() == size) {
                    destFile.delete()
                    var dir = destFile.parentFile
                    while (dir != null && dir.canonicalPath != canonicalBase && dir.listFiles().isNullOrEmpty()) {
                        val parent = dir.parentFile
                        dir.delete()
                        dir = parent
                    }
                }
            }
        }
    }

    private fun deleteTorrentDataFromDiskFallback(entity: TorrentTaskEntity) {
        val saveRoot = runCatching { File(entity.savePath).canonicalFile }.getOrNull() ?: return
        // libtorrent keeps pieces of unselected files in "<savePath>/.<infohash>.parts" and only removes it itself
        // when the torrent is in the session, which a paused torrent restored after a restart is not.
        val partFileHash = entity.infoHash.lowercase(Locale.ROOT)
        if (partFileHash.isNotEmpty() && partFileHash.all { it in '0'..'9' || it in 'a'..'f' }) {
            runCatching { File(saveRoot, ".$partFileHash.parts").delete() }
        }
        val otherTopSegmentsSamePath = latestDbEntities
            .asSequence()
            .filter { it.infoHash != entity.infoHash && it.savePath == entity.savePath }
            .map { sanitizePathSegment(it.name) }
            .filter { it.isNotBlank() }
            .toSet()

        val metaFile = entity.torrentFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() in 1L..MAX_TORRENT_FILE_BYTES }
        if (metaFile != null) {
            runCatching {
                val ti = TorrentInfo(metaFile)
                val fs = ti.files()
                val rootNames = mutableSetOf<String>()
                for (i in 0 until fs.numFiles()) {
                    val rel = fs.filePath(i)
                    val target = File(entity.savePath, rel)
                    val targetCanonical = runCatching { target.canonicalPath }.getOrNull() ?: continue
                    if (!targetCanonical.startsWith(saveRoot.path)) continue
                    if (target.exists()) target.delete()
                    val cleanRel = rel.replace('\\', '/').trimStart('/')
                    val topSegment = cleanRel.substringBefore('/')
                    if (topSegment.isNotBlank() && cleanRel.contains('/') &&
                        topSegment != "." && topSegment != ".."
                    ) {
                        rootNames.add(topSegment)
                    }
                }
                for (dirName in rootNames) {
                    if (dirName in otherTopSegmentsSamePath) continue
                    val dir = File(entity.savePath, dirName)
                    val dirCanonical = runCatching { dir.canonicalPath }.getOrNull() ?: continue
                    if (dirCanonical.startsWith(saveRoot.path) && dir.exists() && dir.isDirectory) {
                        if (dir.listFiles().isNullOrEmpty()) {
                            dir.delete()
                        } else {
                            val otherUses = latestDbEntities.any { other ->
                                other.infoHash != entity.infoHash &&
                                    other.savePath == entity.savePath &&
                                    other.name.equals(dirName, ignoreCase = true)
                            }
                            if (!otherUses) {
                                dir.deleteRecursively()
                            }
                        }
                    }
                }
            }
        } else {
            val guessTarget = File(entity.savePath, entity.name)
            val guessCanonical = runCatching { guessTarget.canonicalPath }.getOrNull() ?: return
            if (guessCanonical.startsWith(saveRoot.path) && guessTarget.exists()) {
                val otherUses = latestDbEntities.any { other ->
                    other.infoHash != entity.infoHash &&
                        other.savePath == entity.savePath &&
                        other.name.equals(entity.name, ignoreCase = true)
                }
                if (!otherUses) {
                    runCatching {
                        if (guessTarget.isDirectory) guessTarget.deleteRecursively() else guessTarget.delete()
                    }
                }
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

    private fun toLibtorrentPriority(priority: TorrentFilePriority): Priority = when (priority) {
        TorrentFilePriority.HIGH -> Priority.TOP_PRIORITY
        TorrentFilePriority.NORMAL -> Priority.DEFAULT
        TorrentFilePriority.LOW -> Priority.LOW
        TorrentFilePriority.SKIP -> Priority.IGNORE
    }

    private fun buildPriorityArray(
        ti: TorrentInfo,
        selectedIndices: Set<Int>?,
        priorityMap: Map<Int, TorrentFilePriority> = emptyMap()
    ): Array<Priority> {
        val count = ti.numFiles()
        if (count <= 0) return emptyArray()
        return Array(count) { idx ->
            val explicit = priorityMap[idx]
            when {
                explicit != null -> toLibtorrentPriority(explicit)
                selectedIndices == null || idx in selectedIndices -> Priority.DEFAULT
                else -> Priority.IGNORE
            }
        }
    }

    private fun piecePrioritiesFromFiles(ti: TorrentInfo, filePriorities: Array<Priority>): Array<Priority>? {
        val numPieces = ti.numPieces()
        if (numPieces <= 0) return null
        val fs = ti.files()
        val out = Array(numPieces) { Priority.IGNORE }
        for (i in 0 until fs.numFiles()) {
            if (fs.padFileAt(i) || fs.fileSize(i) <= 0L) continue
            val prio = filePriorities.getOrNull(i) ?: continue
            if (prio == Priority.IGNORE) continue
            val fp = fs.pieceIndexAtFile(i).coerceIn(0, numPieces - 1)
            val lp = fs.lastPieceIndexAtFile(i).coerceIn(fp, numPieces - 1)
            for (p in fp..lp) {
                if (out[p].swig() < prio.swig()) out[p] = prio
            }
        }
        return out
    }

    private fun applyFilePrioritiesToHandle(
        handle: TorrentHandle,
        ti: TorrentInfo,
        selectedIndices: Set<Int>?,
        priorityMap: Map<Int, TorrentFilePriority> = emptyMap()
    ) {
        val filePriorities = buildPriorityArray(ti, selectedIndices, priorityMap)
        if (filePriorities.isEmpty()) return
        val piecePriorities = runCatching { piecePrioritiesFromFiles(ti, filePriorities) }.getOrNull()
        val hash = runCatching { handle.infoHash().toHex().lowercase(Locale.ROOT) }.getOrNull()
        synchronized(piecePriorityLock) {
            if (piecePriorities != null && hash != null) {
                val prev = lastAppliedPrioritiesByHash[hash]
                if (prev != null && prev.contentEquals(piecePriorities)) return
            }
            runCatching { handle.prioritizeFiles(filePriorities) }
            if (piecePriorities != null) {
                runCatching { handle.prioritizePieces(piecePriorities) }
                if (hash != null) lastAppliedPrioritiesByHash[hash] = piecePriorities
            }
        }
    }

    private fun snapshotHavePieces(status: TorrentStatus?, numPieces: Int): BooleanArray? {
        if (status == null || numPieces <= 0) return null
        val bits = runCatching { status.pieces() }.getOrNull() ?: return null
        val haveCount = runCatching { status.numPieces() }.getOrDefault(-1)
        val out = BooleanArray(numPieces)
        val size = runCatching { bits.size() }.getOrDefault(0)
        if (size < numPieces) {
            return when (haveCount) {
                0 -> out
                numPieces -> out.apply { fill(true) }
                else -> null
            }
        }
        if (haveCount == numPieces || runCatching { bits.isAllSet }.getOrDefault(false)) {
            out.fill(true)
            return out
        }
        if (haveCount == 0) return out
        for (p in 0 until numPieces) out[p] = bits.getBit(p)
        return out
    }

    private fun snapshotHavePieces(handle: TorrentHandle, numPieces: Int): BooleanArray? =
        snapshotHavePieces(runCatching { handle.status(TorrentHandle.QUERY_PIECES) }.getOrNull(), numPieces)

    private fun applyPerTorrentSpeedLimitsToHandle(
        handle: TorrentHandle,
        maxDownloadKbps: Int,
        maxUploadKbps: Int
    ) {
        runCatching {
            val hash = runCatching { handle.infoHash().toHex().lowercase(Locale.ROOT) }.getOrNull()
            val share = hash?.let { fairShareKbpsByHash[it] } ?: 0
            val dl = combinedDownloadLimitKbps(maxDownloadKbps, share)
            handle.setDownloadLimit(if (dl > 0) dl * 1024 else 0)
            handle.setUploadLimit(if (maxUploadKbps > 0) maxUploadKbps * 1024 else 0)
        }
    }

    private fun combinedDownloadLimitKbps(userKbps: Int, shareKbps: Int): Int = when {
        userKbps > 0 && shareKbps > 0 -> minOf(userKbps, shareKbps)
        userKbps > 0 -> userKbps
        else -> shareKbps.coerceAtLeast(0)
    }

    private fun userDownloadLimitKbps(hash: String): Int =
        liveRuntimeMap[hash]?.maxDownloadKbpsOverride
            ?: latestDbEntities.firstOrNull { it.infoHash == hash }?.maxDownloadKbps
            ?: 0

    private fun applyTorrentFairShares(
        sm: SessionManager,
        inputs: List<FairShareAllocator.Input>,
        handles: Map<String, TorrentHandle>
    ) {
        val sessionKbps = appliedTransferTuning?.downloadLimitKbps ?: 0
        val shares = torrentShareLimiter.tick(inputs, sessionCapBps = sessionKbps.toLong() * 1024L)
        for (hash in fairShareKbpsByHash.keys.toList()) {
            if (shares.containsKey(hash)) continue
            fairShareKbpsByHash.remove(hash)
            if (deletedHashes.contains(hash)) continue
            val handle = handles[hash] ?: findHandle(sm, hash)
            if (handle != null && handle.isValid) {
                val user = userDownloadLimitKbps(hash)
                runCatching { handle.setDownloadLimit(if (user > 0) user * 1024 else 0) }
            }
        }
        for ((hash, bps) in shares) {
            val kbps = FairShareAllocator.toKbps(bps)
            val old = fairShareKbpsByHash[hash] ?: 0
            if (!BandwidthCoordinator.shouldApplyLimit(old, kbps)) continue
            val handle = handles[hash] ?: continue
            if (!handle.isValid || deletedHashes.contains(hash)) continue
            val limit = combinedDownloadLimitKbps(userDownloadLimitKbps(hash), kbps)
            if (runCatching { handle.setDownloadLimit(limit * 1024) }.isSuccess) fairShareKbpsByHash[hash] = kbps
        }
        applyConnectionLimits(sm, inputs, handles)
    }

    private fun sessionConnectionsLimit(): Int {
        val priorityMode = UserPreferencesManager.bandwidthPriorityMode.value
        return when {
            priorityMode -> 400
            UserPreferencesManager.batterySaverEnabled.value -> 60
            else -> 180
        }
    }

    /**
     * Splits the session's connections between downloading torrents so the largest swarm cannot hold
     * most of them. Only changed limits are sent, plus a periodic refresh in case the session was
     * rebuilt; torrents that stop downloading go back to unlimited.
     */
    private fun applyConnectionLimits(
        sm: SessionManager,
        inputs: List<FairShareAllocator.Input>,
        handles: Map<String, TorrentHandle>
    ) {
        val limits = TorrentShareLimiter.connectionLimits(inputs, sessionConnectionsLimit())
        val refresh = ++connectionLimitRefreshTicks >= CONNECTION_LIMIT_REFRESH_TICKS
        if (refresh) connectionLimitRefreshTicks = 0
        for (hash in connectionLimitByHash.keys.toList()) {
            if (limits.containsKey(hash)) continue
            connectionLimitByHash.remove(hash)
            if (deletedHashes.contains(hash)) continue
            val handle = handles[hash] ?: findHandle(sm, hash) ?: continue
            if (handle.isValid) runCatching { handle.swig().set_max_connections(-1) }
        }
        for ((hash, limit) in limits) {
            val old = connectionLimitByHash[hash]
            if (old == limit && !refresh) continue
            if (old == null && limit < 0) {
                connectionLimitByHash[hash] = limit
                continue
            }
            val handle = handles[hash] ?: continue
            if (!handle.isValid || deletedHashes.contains(hash)) continue
            if (runCatching { handle.swig().set_max_connections(limit) }.isSuccess) {
                connectionLimitByHash[hash] = limit
            }
        }
    }

    private fun reportTorrentDemand(inputs: List<FairShareAllocator.Input>) {
        val engineCapBps = UserPreferencesManager.torrentMaxDownloadKbps.value.coerceAtLeast(0).toLong() * 1024L
        val perTorrentCapBps = if (inputs.isNotEmpty() && inputs.all { it.ownCapBps > 0L }) {
            inputs.sumOf { it.ownCapBps }
        } else {
            0L
        }
        val ownCapBps = listOf(engineCapBps, perTorrentCapBps).filter { it > 0L }.minOrNull() ?: 0L
        BandwidthCoordinator.reportTorrent(
            weight = inputs.sumOf { it.weight.coerceAtLeast(1) },
            measuredBps = inputs.sumOf { it.measuredBps.coerceAtLeast(0L) },
            ownCapBps = ownCapBps
        )
    }

    fun setTorrentPriority(infoHashes: Collection<String>, priority: TransferPriority) {
        val hashes = infoHashes.map { it.lowercase(Locale.ROOT) }.distinct()
        if (hashes.isEmpty()) return
        hashes.forEach { hash ->
            liveRuntimeMap.compute(hash) { _, prev ->
                (prev ?: LiveTorrentRuntime()).copy(priorityOverride = priority.code)
            }
        }
        rebuildTorrentList()
        scope.launch {
            val now = System.currentTimeMillis()
            hashes.forEach { hash -> runCatching { torrentDao?.updatePriority(hash, priority.code, now) } }
        }
    }

    private fun hasIncompleteSelectedPieces(
        have: BooleanArray,
        ti: TorrentInfo,
        selectedIndices: Set<Int>?,
        priorityMap: Map<Int, TorrentFilePriority>
    ): Boolean {
        val fs = ti.files()
        val numPieces = minOf(ti.numPieces(), have.size)
        if (numPieces <= 0) return false
        for (i in 0 until fs.numFiles()) {
            if (fs.padFileAt(i)) continue
            if (selectedIndices != null && i !in selectedIndices) continue
            if (priorityMap[i] == TorrentFilePriority.SKIP) continue
            if (fs.fileSize(i) <= 0L) continue
            val firstPiece = fs.pieceIndexAtFile(i).coerceIn(0, numPieces - 1)
            val lastPiece = fs.lastPieceIndexAtFile(i).coerceIn(firstPiece, numPieces - 1)
            for (p in firstPiece..lastPiece) {
                if (!have[p]) return true
            }
        }
        return false
    }

    private fun hasIncompleteSelectedPieces(
        handle: TorrentHandle,
        ti: TorrentInfo,
        selectedIndices: Set<Int>?,
        priorityMap: Map<Int, TorrentFilePriority>
    ): Boolean {
        val have = snapshotHavePieces(handle, ti.numPieces()) ?: return false
        return hasIncompleteSelectedPieces(have, ti, selectedIndices, priorityMap)
    }

    private fun applySequentialStreamingHints(
        handle: TorrentHandle,
        ti: TorrentInfo,
        selectedIndices: Set<Int>?,
        priorityMap: Map<Int, TorrentFilePriority> = emptyMap(),
        // The key Getter stores this torrent under. For hybrid v1+v2 torrents it can differ from the
        // handle's own hash, and the streaming state is looked up by it.
        key: String? = null
    ) {
        val hash = key?.lowercase(Locale.ROOT)
            ?: runCatching { handle.infoHash().toHex().lowercase(Locale.ROOT) }.getOrNull()
            ?: return
        reinforceSequentialHeaderAndTail(
            hash = hash,
            handle = handle,
            ti = ti,
            selectedIndices = selectedIndices,
            priorityMap = priorityMap
        )
    }

    private fun reinforceSequentialHeaderAndTail(
        hash: String,
        handle: TorrentHandle,
        ti: TorrentInfo,
        selectedIndices: Set<Int>?,
        priorityMap: Map<Int, TorrentFilePriority>,
        urgentTargetPiece: Int? = null,
        have: BooleanArray? = null
    ) {
        synchronized(piecePriorityLock) {
            if (deletedHashes.contains(hash) || !handle.isValid) return
            if (sequentialModeByHash[hash] == false) return
            runCatching {
                val fs = ti.files()
                val numPieces = ti.numPieces()
                if (numPieces <= 0) return@runCatching
                val pieceLen = ti.pieceLength().coerceAtLeast(16 * 1024)
                val pieceHave = have?.takeIf { it.size == numPieces }
                    ?: snapshotHavePieces(handle, numPieces)
                    ?: return@runCatching

                var primaryIdx = -1
                var primaryIncompleteSize = -1L
                var fallbackMediaIdx = -1
                var fallbackMediaSize = -1L
                val tinySupportAllowedPieces = BooleanArray(numPieces)

                for (i in 0 until fs.numFiles()) {
                    if (fs.padFileAt(i)) continue
                    if (selectedIndices != null && i !in selectedIndices) continue
                    if (priorityMap[i] == TorrentFilePriority.SKIP) continue
                    val name = fs.fileName(i)
                    val sz = fs.fileSize(i)
                    val fp = fs.pieceIndexAtFile(i).coerceIn(0, numPieces - 1)
                    val lp = fs.lastPieceIndexAtFile(i).coerceIn(fp, numPieces - 1)

                    if (!TorrentFileHelper.isPlayableMediaName(name) && sz in 1L..(2L * 1024L * 1024L)) {
                        for (p in fp..lp) tinySupportAllowedPieces[p] = true
                        continue
                    }
                    if (!TorrentFileHelper.isPlayableMediaName(name)) continue

                    if (sz > fallbackMediaSize) {
                        fallbackMediaSize = sz
                        fallbackMediaIdx = i
                    }
                    var hasMissing = false
                    for (p in fp..lp) {
                        if (!pieceHave[p]) {
                            hasMissing = true
                            break
                        }
                    }
                    if (hasMissing && sz > primaryIncompleteSize) {
                        primaryIncompleteSize = sz
                        primaryIdx = i
                    }
                }

                if (primaryIdx < 0) primaryIdx = fallbackMediaIdx
                // The file being streamed wins over the largest one while it still has pieces missing.
                // Once it is complete the rest of the torrent carries on as before.
                activeStreamFileByHash[hash]?.let { streamed ->
                    val usable = streamed in 0 until fs.numFiles() && !fs.padFileAt(streamed) &&
                        (selectedIndices == null || streamed in selectedIndices) &&
                        priorityMap[streamed] != TorrentFilePriority.SKIP
                    if (usable) {
                        val fp = fs.pieceIndexAtFile(streamed).coerceIn(0, numPieces - 1)
                        val lp = fs.lastPieceIndexAtFile(streamed).coerceIn(fp, numPieces - 1)
                        if ((fp..lp).any { !pieceHave[it] }) primaryIdx = streamed
                    }
                }
                if (primaryIdx < 0) {
                    applyFilePrioritiesToHandle(handle, ti, selectedIndices, priorityMap)
                    return@runCatching
                }

                handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)

                val firstPiece = fs.pieceIndexAtFile(primaryIdx).coerceIn(0, numPieces - 1)
                val lastPiece = fs.lastPieceIndexAtFile(primaryIdx).coerceIn(firstPiece, numPieces - 1)
                val cursor = (urgentTargetPiece ?: activeStreamPieceByHash[hash] ?: firstPiece).coerceIn(firstPiece, lastPiece)

                val tailCount = ((4L * 1024L * 1024L + pieceLen.toLong() - 1L) / pieceLen.toLong()).toInt().coerceIn(1, 3)
                val tailStart = maxOf(firstPiece, lastPiece - tailCount + 1)
                val headCount = ((8L * 1024L * 1024L + pieceLen.toLong() - 1L) / pieceLen.toLong()).toInt().coerceIn(1, 4)
                val cursorHeadEnd = minOf(lastPiece, cursor + headCount - 1)

                val allowedPieces = BooleanArray(numPieces)
                val deadlineCandidates = ArrayList<Int>(8)
                var criticalPiece = -1
                var frontierPiece = -1

                for (p in 0 until numPieces) {
                    if (tinySupportAllowedPieces[p] || pieceHave[p]) {
                        allowedPieces[p] = true
                    }
                }

                var tailIncomplete = false
                for (p in tailStart..lastPiece) {
                    if (!pieceHave[p]) {
                        tailIncomplete = true
                        allowedPieces[p] = true
                        deadlineCandidates.add(p)
                    }
                }

                var headIncomplete = false
                for (p in cursor..cursorHeadEnd) {
                    if (!pieceHave[p]) {
                        headIncomplete = true
                        allowedPieces[p] = true
                        if (criticalPiece < 0) criticalPiece = p
                        deadlineCandidates.add(p)
                    }
                }

                if (headIncomplete || tailIncomplete) {
                    for (p in (cursorHeadEnd + 1)..lastPiece) {
                        if (!pieceHave[p] && !allowedPieces[p]) {
                            allowedPieces[p] = true
                            frontierPiece = p
                            break
                        }
                    }
                    if (frontierPiece < 0) {
                        for (p in firstPiece until cursor) {
                            if (!pieceHave[p] && !allowedPieces[p]) {
                                allowedPieces[p] = true
                                frontierPiece = p
                                break
                            }
                        }
                    }
                } else {
                    val steadyWindowCount = ((64L * 1024L * 1024L + pieceLen.toLong() - 1L) / pieceLen.toLong())
                        .toInt()
                        .coerceIn(3, 1024)
                    var opened = 0
                    for (p in cursor..lastPiece) {
                        if (!pieceHave[p]) {
                            allowedPieces[p] = true
                            if (criticalPiece < 0) criticalPiece = p
                            opened++
                            if (opened >= steadyWindowCount) break
                        }
                    }
                    if (opened < steadyWindowCount && cursor > firstPiece) {
                        for (p in firstPiece until cursor) {
                            if (!pieceHave[p]) {
                                allowedPieces[p] = true
                                if (criticalPiece < 0) criticalPiece = p
                                opened++
                                if (opened >= steadyWindowCount) break
                            }
                        }
                    }
                    if (criticalPiece >= 0 && deadlineCandidates.isEmpty()) {
                        deadlineCandidates.add(criticalPiece)
                    }
                }

                val selectedFilePiece = BooleanArray(numPieces)
                for (i in 0 until fs.numFiles()) {
                    if (fs.padFileAt(i)) continue
                    if (selectedIndices != null && i !in selectedIndices) continue
                    if (priorityMap[i] == TorrentFilePriority.SKIP) continue
                    val fp = fs.pieceIndexAtFile(i).coerceIn(0, numPieces - 1)
                    val lp = fs.lastPieceIndexAtFile(i).coerceIn(fp, numPieces - 1)
                    for (p in fp..lp) selectedFilePiece[p] = true
                }

                val desiredPriorities = Array(numPieces) { p ->
                    when {
                        pieceHave[p] -> if (selectedFilePiece[p]) Priority.DEFAULT else Priority.IGNORE
                        !selectedFilePiece[p] -> Priority.IGNORE
                        !allowedPieces[p] -> Priority.IGNORE
                        p == frontierPiece -> Priority.LOW
                        p == criticalPiece || p in tailStart..lastPiece -> Priority.TOP_PRIORITY
                        else -> Priority.DEFAULT
                    }
                }
                val prevPriorities = lastAppliedPrioritiesByHash[hash]
                if (prevPriorities == null || !prevPriorities.contentEquals(desiredPriorities)) {
                    handle.prioritizePieces(desiredPriorities)
                    lastAppliedPrioritiesByHash[hash] = desiredPriorities
                }

                val nowMs = System.currentTimeMillis()
                val prevDeadline = lastCriticalDeadlineMsByHash[hash]
                val leadPiece = criticalPiece.takeIf { it >= 0 } ?: deadlineCandidates.firstOrNull() ?: -1
                val shouldApplyDeadlines = urgentTargetPiece != null ||
                    prevDeadline == null ||
                    prevDeadline.first != leadPiece ||
                    (nowMs - prevDeadline.second >= 6_000L)

                if (shouldApplyDeadlines && deadlineCandidates.isNotEmpty()) {
                    deadlineCandidates.forEachIndexed { idx, p ->
                        if (!pieceHave[p]) {
                            handle.setPieceDeadline(p, if (idx == 0 || p in tailStart..lastPiece) 0 else idx * 1_000)
                        }
                    }
                    lastCriticalDeadlineMsByHash[hash] = leadPiece to nowMs
                }
            }
        }
    }

    private fun startMonitorLoopIfNeeded() {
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

    private suspend fun runMonitorTick(): Long {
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

    private suspend fun pollActiveTorrents(sm: SessionManager, entities: List<TorrentTaskEntity>) {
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

            val ti = runCatching { handle.torrentFile() }.getOrNull()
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
            if (mappedState != TorrentStatusState.SEEDING) {
                seedingSessionStartMs.remove(hash)
            }
            if (mappedState == TorrentStatusState.SEEDING) {
                val stoppedSeeding = enforceSeedingRuleForHandle(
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
            if (finalStateToPersist != TorrentStatusState.COMPLETED &&
                (nowMs - lastSave >= 4_000L || finalStateToPersist.name != entity.status)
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
                    errorMessage = errMsg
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

    private suspend fun enforceSeedingRuleForHandle(
        handle: TorrentHandle,
        hash: String,
        entity: TorrentTaskEntity?,
        downloadedBytesOverride: Long? = null,
        uploadedBytesOverride: Long? = null,
        networkSnapOverride: com.getter.core.NetworkSnapshot? = null
    ): Boolean {
        if (deletedHashes.contains(hash)) return false
        val status = runCatching { handle.status() }.getOrNull() ?: return false
        val dl = (downloadedBytesOverride ?: status.totalWantedDone()).coerceAtLeast(1L)
        val ul = (uploadedBytesOverride ?: status.allTimeUpload().coerceAtLeast(status.totalPayloadUpload())).coerceAtLeast(0L)
        val ratio = ul.toDouble() / dl.toDouble()

        val stopAtOne = UserPreferencesManager.torrentStopSeedingAtRatioOne.value
        val stopOnMobile = UserPreferencesManager.torrentStopSeedingOnMobileData.value
        val snap = networkSnapOverride ?: NetworkMonitor.currentSnapshot(appContext)
        val onMobile = snap.isCellular || (snap.isMetered && !snap.isWifi)

        if (stopAtOne && ratio >= 1.0) {
            runCatching {
                handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
                handle.pause()
                handle.saveResumeData()
            }
            autoPausedReasons.remove(hash)
            liveRuntimeMap.compute(hash) { _, prev ->
                (prev ?: LiveTorrentRuntime()).copy(
                    statusOverride = TorrentStatusState.COMPLETED,
                    downloadSpeedBps = 0L,
                    uploadSpeedBps = 0L,
                    errorMessageOverride = "Completed · Seed ratio 1.0 reached"
                )
            }
            torrentDao?.updateTorrentStatus(hash, TorrentStatusState.COMPLETED.name, "Completed · Seed ratio 1.0 reached")
            syncForegroundService()
            return true
        }

        val sessionStart = seedingSessionStartMs.getOrPut(hash) { System.currentTimeMillis() }
        if (System.currentTimeMillis() - sessionStart >= SEEDING_MAX_SESSION_MS) {
            runCatching {
                handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
                handle.pause()
                handle.saveResumeData()
            }
            seedingSessionStartMs.remove(hash)
            autoPausedReasons.remove(hash)
            val notice = "Completed · Seeding stopped after 4 h (resume to seed longer)"
            liveRuntimeMap.compute(hash) { _, prev ->
                (prev ?: LiveTorrentRuntime()).copy(
                    statusOverride = TorrentStatusState.COMPLETED,
                    downloadSpeedBps = 0L,
                    uploadSpeedBps = 0L,
                    errorMessageOverride = notice
                )
            }
            torrentDao?.updateTorrentStatus(hash, TorrentStatusState.COMPLETED.name, notice)
            syncForegroundService()
            return true
        }

        if (stopOnMobile && onMobile && !UserPreferencesManager.isInFreeNightDataWindow()) {
            runCatching {
                handle.unsetFlags(TorrentFlags.AUTO_MANAGED)
                handle.pause()
                handle.saveResumeData()
            }
            autoPausedReasons[hash] = TorrentAutoPauseReason.MOBILE_SEEDING
            liveRuntimeMap.compute(hash) { _, prev ->
                (prev ?: LiveTorrentRuntime()).copy(
                    statusOverride = TorrentStatusState.COMPLETED,
                    downloadSpeedBps = 0L,
                    uploadSpeedBps = 0L,
                    errorMessageOverride = "Seeding paused on mobile data"
                )
            }
            torrentDao?.updateTorrentStatus(hash, TorrentStatusState.COMPLETED.name, "Seeding paused on mobile data")
            syncForegroundService()
            return true
        }
        return false
    }

    private fun evaluateDownloadDataPolicyBlock(
        snapOverride: com.getter.core.NetworkSnapshot? = null
    ): Pair<TorrentAutoPauseReason, String>? {
        val snap = snapOverride ?: NetworkMonitor.currentSnapshot(appContext)
        if (!snap.isConnected) {
            return TorrentAutoPauseReason.OFFLINE to "Waiting for network"
        }
        if (!UserPreferencesManager.isAnyMobileDataLimitEnabled()) return null
        if (UserPreferencesManager.isInFreeNightDataWindow()) return null

        if (UserPreferencesManager.wifiOnlyDownloads.value && !snap.isWifi && !snap.isEthernet) {
            return TorrentAutoPauseReason.WIFI_ONLY to "Waiting for Wi-Fi"
        }
        if (UserPreferencesManager.pauseOnMeteredData.value && snap.isMetered) {
            return TorrentAutoPauseReason.METERED_DATA to "Paused · Metered connection"
        }
        if (snap.isCellular) {
            UserPreferencesManager.checkAndRolloverDailyCellularUsageIfNeeded()
            val dailyCapMb = UserPreferencesManager.dailyCellularCapMb.value
            if (dailyCapMb > 0) {
                val capBytes = dailyCapMb.toLong() * 1024L * 1024L
                if (UserPreferencesManager.dailyCellularUsedBytes.value >= capBytes) {
                    return TorrentAutoPauseReason.DAILY_CAP to "Daily mobile data limit reached"
                }
            }
        }
        return null
    }

    private suspend fun enforceNetworkAndSeedingPolicies() {
        val current = _torrents.value
        val snap = NetworkMonitor.currentSnapshot(appContext)

        for (task in current) {
            val dataBlock = evaluateTorrentPolicyBlock(
                task.infoHash,
                (task.effectiveTotalBytes - task.downloadedBytes).coerceAtLeast(0L),
                snap
            )
            if (task.status == TorrentStatusState.DOWNLOADING || task.status == TorrentStatusState.FETCHING_METADATA) {
                if (dataBlock != null) {
                    pauseTorrent(task.infoHash, autoReason = dataBlock.first, notice = dataBlock.second)
                }
            } else if (task.status == TorrentStatusState.SEEDING) {
                val sm = sessionManager
                if (sm != null && sm.isRunning) {
                    val handle = findHandle(sm, task.infoHash)
                    if (handle != null && handle.isValid) {
                        enforceSeedingRuleForHandle(handle, task.infoHash, null, task.downloadedBytes, task.uploadedBytes)
                    }
                }
            } else if (task.status == TorrentStatusState.PAUSED) {
                val autoReason = autoPausedReasons[task.infoHash] ?: continue
                val canResume = when (autoReason) {
                    TorrentAutoPauseReason.OFFLINE -> snap.isConnected && UserPreferencesManager.autoResumeOnReconnect.value && dataBlock == null
                    TorrentAutoPauseReason.WIFI_ONLY,
                    TorrentAutoPauseReason.METERED_DATA,
                    TorrentAutoPauseReason.DAILY_CAP,
                    TorrentAutoPauseReason.TASK_CAP -> dataBlock == null
                    TorrentAutoPauseReason.MOBILE_SEEDING -> snap.isWifi || snap.isEthernet
                    TorrentAutoPauseReason.SCHEDULE -> isInsideScheduleWindowOrOff() && dataBlock == null
                    // Only resumeDeferred restarts these, once a foreground service is allowed again.
                    TorrentAutoPauseReason.TIME_LIMIT,
                    TorrentAutoPauseReason.INTERRUPTED -> false
                }
                if (canResume) {
                    resumeTorrent(task.infoHash)
                }
            }
        }
    }

    private fun buildPieceMap(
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

    private fun buildFileItemsFromInfo(
        ti: TorrentInfo,
        savePath: String,
        selectedSet: Set<Int>?,
        fileProgress: LongArray?,
        priorityMap: Map<Int, TorrentFilePriority> = emptyMap()
    ): List<TorrentFileItem> {
        val fs = ti.files()
        val count = fs.numFiles()
        val list = ArrayList<TorrentFileItem>(count)
        for (i in 0 until count) {
            if (fs.padFileAt(i)) continue
            val name = fs.fileName(i)
            val relPath = fs.filePath(i)
            val size = fs.fileSize(i).coerceAtLeast(0L)
            val done = fileProgress?.getOrNull(i)?.coerceIn(0L, size) ?: 0L
            val explicitPriority = priorityMap[i]
            val isWanted = when {
                explicitPriority != null -> explicitPriority.isWanted
                selectedSet == null -> true
                else -> i in selectedSet
            }
            val effectivePriority = explicitPriority
                ?: if (isWanted) TorrentFilePriority.NORMAL else TorrentFilePriority.SKIP
            list.add(
                TorrentFileItem(
                    index = i,
                    name = name,
                    relativePath = relPath,
                    fullPath = File(savePath, relPath).absolutePath,
                    sizeBytes = size,
                    downloadedBytes = done,
                    selected = isWanted,
                    isMediaFile = TorrentFileHelper.isPlayableMediaName(name),
                    priority = effectivePriority
                )
            )
        }
        return list
    }

    private fun parseSelectedCsv(csv: String?): Set<Int>? {
        if (csv.isNullOrBlank()) return null
        if (csv.trim().equals(SELECTED_NONE_SENTINEL, ignoreCase = true)) return emptySet()
        val parsed = csv.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        return if (parsed.isEmpty()) emptySet() else parsed
    }

    private fun parseFilePrioritiesCsv(csv: String?): Map<Int, TorrentFilePriority> {
        if (csv.isNullOrBlank()) return emptyMap()
        val map = HashMap<Int, TorrentFilePriority>()
        csv.split(",").forEach { entry ->
            val parts = entry.trim().split(":")
            if (parts.size == 2) {
                val idx = parts[0].toIntOrNull()
                val code = parts[1].toIntOrNull()
                if (idx != null && code != null) {
                    map[idx] = TorrentFilePriority.fromCode(code)
                }
            }
        }
        return map
    }

    private fun encodeFilePrioritiesCsv(map: Map<Int, TorrentFilePriority>): String? {
        val nonDefault = map.entries
            .filter { it.value != TorrentFilePriority.NORMAL }
            .sortedBy { it.key }
        if (nonDefault.isEmpty()) return null
        return nonDefault.joinToString(",") { "${it.key}:${it.value.levelCode}" }
    }

    private fun findHandle(sm: SessionManager, hexHash: String): TorrentHandle? {
        return runCatching {
            val h = sm.find(Sha1Hash.parseHex(hexHash))
            if (h != null && h.isValid) h else null
        }.getOrNull()
    }

    private const val QUEUED_NOTICE = "Queued · Starts when a download slot is free"
    private const val INTERRUPTED_MESSAGE = com.getter.core.DownloadManagerCore.INTERRUPTED_MESSAGE
    private const val TIME_LIMIT_MESSAGE = com.getter.core.DownloadManagerCore.TIME_LIMIT_MESSAGE

    private fun evaluateTorrentPolicyBlock(
        hash: String,
        remainingBytes: Long,
        snapOverride: com.getter.core.NetworkSnapshot? = null
    ): Pair<TorrentAutoPauseReason, String>? {
        val snap = snapOverride ?: NetworkMonitor.currentSnapshot(appContext)
        val bypassed = hash in policyBypassHashes
        val shared = evaluateDownloadDataPolicyBlock(snap)
        if (shared != null) {
            return if (shared.first == TorrentAutoPauseReason.OFFLINE || !bypassed) shared else null
        }
        if (bypassed) return null
        if (!snap.isCellular || snap.isWifi || snap.isEthernet) return null
        if (UserPreferencesManager.isInFreeNightDataWindow()) return null
        val capMb = UserPreferencesManager.perTaskCellularCapMb.value
        if (capMb <= 0) return null
        val capBytes = capMb.toLong() * 1024L * 1024L
        if ((cellularBytesByHash[hash] ?: 0L) >= capBytes) {
            return TorrentAutoPauseReason.TASK_CAP to "Waiting for Wi-Fi · Mobile data limit reached"
        }
        if (remainingBytes > capBytes) {
            return TorrentAutoPauseReason.TASK_CAP to "Waiting for Wi-Fi · File exceeds mobile limit"
        }
        return null
    }

    fun hasActiveTorrentDownloads(): Boolean = _torrents.value.any {
        it.status == TorrentStatusState.DOWNLOADING || it.status == TorrentStatusState.FETCHING_METADATA
    }

    fun findTorrent(infoHash: String?): TorrentTask? {
        val hash = infoHash?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return _torrents.value.firstOrNull { it.infoHash == hash }
    }

    private fun isInsideScheduleWindowOrOff(): Boolean {
        if (!UserPreferencesManager.schedulerEnabled.value) return true
        return com.getter.core.DownloadScheduler.isWithinScheduleWindow(
            UserPreferencesManager.schedulerStartMinute.value,
            UserPreferencesManager.schedulerEndMinute.value
        )
    }

    private const val SCHEDULE_PREFS = "getter_torrent_schedule"
    private const val KEY_SCHEDULE_PAUSED = "schedule_paused_hashes"
    private const val KEY_START_AT = "start_at_entries"

    private fun schedulePrefs() = appContext?.getSharedPreferences(SCHEDULE_PREFS, Context.MODE_PRIVATE)

    @Synchronized
    private fun readSchedulePausedHashes(): Set<String> =
        schedulePrefs()?.getStringSet(KEY_SCHEDULE_PAUSED, emptySet())?.toSet().orEmpty()

    @Synchronized
    private fun writeSchedulePausedHashes(hashes: Set<String>) {
        schedulePrefs()?.edit()?.putStringSet(KEY_SCHEDULE_PAUSED, HashSet(hashes))?.apply()
    }

    private fun forgetSchedulePausedHash(hash: String) {
        val current = readSchedulePausedHashes()
        if (hash in current) writeSchedulePausedHashes(current - hash)
    }

    @Volatile
    private var startTimes: Map<String, Long>? = null

    @Synchronized
    private fun startTimesCache(): Map<String, Long> {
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
    private fun writeStartTimes(updated: Map<String, Long>) {
        startTimes = updated
        schedulePrefs()?.edit()
            ?.putStringSet(KEY_START_AT, HashSet(updated.map { (h, at) -> "$h|$at" }))
            ?.apply()
    }

    fun pauseDownloadingForSchedule() {
        val toPause = _torrents.value.filter {
            it.status == TorrentStatusState.DOWNLOADING ||
                it.status == TorrentStatusState.FETCHING_METADATA ||
                it.status == TorrentStatusState.CHECKING ||
                isQueued(it)
        }.map { it.infoHash }
        if (toPause.isEmpty()) return
        writeSchedulePausedHashes(readSchedulePausedHashes() + toPause)
        val resumesAt = com.getter.core.DownloadScheduler.formatMinuteOfDay(UserPreferencesManager.schedulerStartMinute.value)
        toPause.forEach { pauseTorrent(it, autoReason = TorrentAutoPauseReason.SCHEDULE, notice = "Paused by schedule · Resumes at $resumesAt") }
    }

    fun resumeAfterSchedule() {
        val hashes = readSchedulePausedHashes()
        if (hashes.isEmpty()) return
        writeSchedulePausedHashes(emptySet())
        hashes.forEach { hash ->
            if (findTorrent(hash)?.status == TorrentStatusState.PAUSED) resumeTorrent(hash)
        }
    }

    fun scheduleTorrentStart(infoHash: String, triggerEpochMs: Long, context: Context? = null) {
        val hash = infoHash.lowercase(Locale.ROOT)
        val ctx = context?.applicationContext ?: appContext
        writeStartTimes(startTimesCache() + (hash to triggerEpochMs))
        pauseTorrent(hash, notice = "Scheduled for ${com.getter.core.DownloadScheduler.formatScheduledEpoch(triggerEpochMs)}")
        ctx?.let { com.getter.core.DownloadScheduler.scheduleTaskAlarm(it, "$SCHEDULE_ID_PREFIX$hash", triggerEpochMs) }
        rebuildTorrentList()
    }

    fun cancelTorrentSchedule(infoHash: String, context: Context? = null) {
        val hash = infoHash.lowercase(Locale.ROOT)
        val current = startTimesCache()
        if (hash !in current) return
        writeStartTimes(current - hash)
        (context?.applicationContext ?: appContext)?.let {
            com.getter.core.DownloadScheduler.cancelTaskAlarm(it, "$SCHEDULE_ID_PREFIX$hash")
        }
        val notice = findTorrent(hash)?.errorMessage
        if (notice?.startsWith("Scheduled for") == true) {
            liveRuntimeMap.computeIfPresent(hash) { _, prev -> prev.copy(errorMessageOverride = null) }
            scope.launch {
                val entity = torrentDao?.getTorrentByHash(hash) ?: return@launch
                if (entity.errorMessage?.startsWith("Scheduled for") == true) {
                    torrentDao?.updateTorrentStatus(hash, entity.status, null)
                }
            }
        }
        rebuildTorrentList()
    }

    fun startScheduledTorrent(infoHash: String) {
        val hash = infoHash.lowercase(Locale.ROOT)
        writeStartTimes(startTimesCache() - hash)
        resumeTorrent(hash, bypassMobilePolicy = false)
    }

    suspend fun startScheduledTorrentSuspend(infoHash: String) {
        awaitInitialized()
        val hash = infoHash.lowercase(Locale.ROOT)
        writeStartTimes(startTimesCache() - hash)
        operationMutex.withLock { resumeTorrentLocked(hash, bypassMobilePolicy = false) }
    }

    fun checkAndStartScheduledTorrents() {
        val now = System.currentTimeMillis()
        startTimesCache().filter { it.value <= now }.keys.forEach { startScheduledTorrent(it) }
    }

    fun rescheduleTorrentAlarms(context: Context) {
        val now = System.currentTimeMillis()
        startTimesCache().filter { it.value > now }.forEach { (hash, at) ->
            com.getter.core.DownloadScheduler.scheduleTaskAlarm(context, "$SCHEDULE_ID_PREFIX$hash", at)
        }
    }

    private fun notifyTorrentComplete(entity: TorrentTaskEntity, files: List<TorrentFileItem>, sizeBytes: Long) {
        val ctx = appContext ?: return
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

    private fun rebuildTorrentList() {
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

    private fun syncForegroundService() {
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
