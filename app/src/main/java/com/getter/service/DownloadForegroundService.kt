package com.getter.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.getter.AppActivity
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadScheduler
import com.getter.core.DownloadStatus
import com.getter.core.DownloadTask
import com.getter.core.SystemFileIntegration
import com.getter.core.UserPreferencesManager
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.TorrentStatusState
import com.getter.torrent.TorrentTask
import com.getter.torrent.onNetworkOrPolicyChanged
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.Locale
import com.getter.core.hasAutoResumePending
import com.getter.core.pauseForTimeLimitSuspend
import com.getter.core.resumePendingBackgroundWork
import com.getter.core.tr
import com.getter.core.trDynamic

class DownloadForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "getter_downloads_progress_v2"
        const val CHANNEL_NAME = "Active Downloads"
        const val CHANNEL_COMPLETED_ID = "getter_downloads_completed_v2"
        const val CHANNEL_COMPLETED_NAME = "Completed Downloads"
        const val NOTIFICATION_ID = 4001

        const val ACTION_PAUSE = "com.getter.service.ACTION_PAUSE"
        const val ACTION_RESUME = "com.getter.service.ACTION_RESUME"
        const val ACTION_CANCEL = "com.getter.service.ACTION_CANCEL"
        const val ACTION_SYNC_STATE = "com.getter.service.ACTION_SYNC_STATE"
        const val ACTION_STOP_IF_IDLE = "com.getter.service.ACTION_STOP_IF_IDLE"
        const val ACTION_SLEEP_STOP = "com.getter.service.ACTION_SLEEP_STOP"

        const val ACTION_ENSURE_FOREGROUND = "com.getter.service.ACTION_ENSURE_FOREGROUND"

        const val ACTION_CONFIRM_CANCEL = "com.getter.service.ACTION_CONFIRM_CANCEL"

        const val EXTRA_TASK_ID = "extra_task_id"

        const val EXTRA_TASK_IDS = "extra_task_ids"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var isForeground: Boolean = false
            private set

        private const val WAKELOCK_TAG = "Getter::DownloadWakeLock"
        private const val WIFILOCK_TAG = "Getter::HighPerfWifiLock"
        private const val WAKELOCK_SLICE_TIMEOUT_MS = 15 * 60 * 1000L
        private const val WAKELOCK_RENEW_INTERVAL_MS = 8 * 60 * 1000L
        private const val NOTIFICATION_THROTTLE_MS = 1_000L

        private const val STANDBY_MAX_MS = 60 * 60 * 1000L

        // After onTimeout Android allows only a few seconds before it treats the service as hung: transfers get
        // this long to save their progress, and the service stops at the hard limit whatever happens.
        private const val TIMEOUT_PAUSE_BUDGET_MS = 3_000L
        private const val TIMEOUT_HARD_STOP_MS = 4_000L

        // While something transfers, a recovery alarm stays this far ahead and is pushed back every few
        // minutes. It fires only if the process died, so an idle Getter has no alarm at all.
        private const val RECOVERY_CHECK_DELAY_MS = 10 * 60 * 1000L
        private const val RECOVERY_REARM_INTERVAL_MS = 3 * 60 * 1000L

        fun ensureNotificationChannels(context: Context) {
            val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return

            val progressChannel = NotificationChannel(
                CHANNEL_ID,
                tr(CHANNEL_NAME),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = tr("Silent live download progress and quick controls")
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(progressChannel)

            val completedChannel = NotificationChannel(
                CHANNEL_COMPLETED_ID,
                tr(CHANNEL_COMPLETED_NAME),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = tr("Single chime when a download finishes with Open and Share shortcuts")
                setShowBadge(true)
                enableVibration(false)
            }
            nm.createNotificationChannel(completedChannel)
        }

        fun postCompletionNotification(context: Context, task: DownloadTask) {
            val appCtx = context.applicationContext
            runCatching {
                ensureNotificationChannels(appCtx)
                if (!NotificationManagerCompat.from(appCtx).areNotificationsEnabled()) return

                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return

                val file = File(task.destinationPath)
                val finalSize = if (file.exists() && file.length() > 0L) {
                    file.length()
                } else {
                    task.totalBytes.takeIf { it > 0L } ?: task.downloadedBytes
                }

                val notifId = 5000 + (task.id.hashCode() and 0x7FFF)
                val openRequestCode = 10_000 + (task.id.hashCode() and 0x3FFF)
                val shareRequestCode = 30_000 + (task.id.hashCode() and 0x3FFF)
                val contentRequestCode = 50_000 + (task.id.hashCode() and 0x3FFF)

                val fallbackAppIntent = Intent(appCtx, AppActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openChooserIntent = SystemFileIntegration.buildOpenFileChooserIntent(
                    context = appCtx,
                    filePath = task.destinationPath,
                    mimeType = task.mimeType,
                    title = task.title
                )
                val shareChooserIntent = SystemFileIntegration.buildShareFileChooserIntent(
                    context = appCtx,
                    filePath = task.destinationPath,
                    mimeType = task.mimeType,
                    title = task.title
                )

                val contentPendingIntent = PendingIntent.getActivity(
                    appCtx,
                    contentRequestCode,
                    openChooserIntent ?: fallbackAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val builder = NotificationCompat.Builder(appCtx, CHANNEL_COMPLETED_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(task.title)
                    .setContentText(tr("Download complete · {0}", formatBytes(finalSize)))
                    .setSubText(task.category.displayName)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setContentIntent(contentPendingIntent)

                if (openChooserIntent != null) {
                    val openPendingIntent = PendingIntent.getActivity(
                        appCtx,
                        openRequestCode,
                        openChooserIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    builder.addAction(
                        android.R.drawable.ic_menu_view,
                        tr("Open"),
                        openPendingIntent
                    )
                }

                if (shareChooserIntent != null) {
                    val sharePendingIntent = PendingIntent.getActivity(
                        appCtx,
                        shareRequestCode,
                        shareChooserIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    builder.addAction(
                        android.R.drawable.ic_menu_share,
                        tr("Share"),
                        sharePendingIntent
                    )
                }

                nm.notify(notifId, builder.build())
            }
        }

        fun postTorrentCompletionNotification(
            context: Context,
            infoHash: String,
            title: String,
            sizeBytes: Long,
            filePath: String?,
            mimeType: String?
        ) {
            val appCtx = context.applicationContext
            runCatching {
                ensureNotificationChannels(appCtx)
                if (!NotificationManagerCompat.from(appCtx).areNotificationsEnabled()) return
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

                val key = "torrent:$infoHash"
                val notifId = 5000 + (key.hashCode() and 0x7FFF)
                val appIntent = Intent(appCtx, AppActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openChooserIntent = filePath?.let {
                    SystemFileIntegration.buildOpenFileChooserIntent(
                        context = appCtx,
                        filePath = it,
                        mimeType = mimeType ?: "*/*",
                        title = title
                    )
                }
                val shareChooserIntent = filePath?.let {
                    SystemFileIntegration.buildShareFileChooserIntent(
                        context = appCtx,
                        filePath = it,
                        mimeType = mimeType ?: "*/*",
                        title = title
                    )
                }
                val contentPendingIntent = PendingIntent.getActivity(
                    appCtx,
                    50_000 + (key.hashCode() and 0x3FFF),
                    openChooserIntent ?: appIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val builder = NotificationCompat.Builder(appCtx, CHANNEL_COMPLETED_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(title)
                    .setContentText(tr("Download complete · {0}", formatBytes(sizeBytes)))
                    .setSubText(tr("Torrent"))
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setContentIntent(contentPendingIntent)
                if (openChooserIntent != null) {
                    builder.addAction(
                        android.R.drawable.ic_menu_view,
                        tr("Open"),
                        PendingIntent.getActivity(
                            appCtx,
                            10_000 + (key.hashCode() and 0x3FFF),
                            openChooserIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }
                if (shareChooserIntent != null) {
                    builder.addAction(
                        android.R.drawable.ic_menu_share,
                        tr("Share"),
                        PendingIntent.getActivity(
                            appCtx,
                            30_000 + (key.hashCode() and 0x3FFF),
                            shareChooserIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    )
                }
                nm.notify(notifId, builder.build())
            }
        }

        private fun formatSpeed(bytesPerSec: Long): String {
            if (bytesPerSec <= 0L) return "0 KB/s"
            val kb = bytesPerSec / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(Locale.US, "%.2f GB/s", gb)
                mb >= 1.0 -> String.format(Locale.US, "%.1f MB/s", mb)
                else -> String.format(Locale.US, "%.0f KB/s", kb)
            }
        }

        private fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = bytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
                mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
                kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
                else -> "$bytes B"
            }
        }

        private fun formatEta(seconds: Long): String {
            if (seconds < 0L) return "estimating…"
            if (seconds == 0L) return tr("1s left")
            val hours = seconds / 3600
            val minutes = (seconds % 3600) / 60
            val secs = seconds % 60
            return when {
                hours > 0 -> tr("{0}h {1}m left", hours, minutes)
                minutes > 0 -> tr("{0}m {1}s left", minutes, secs)
                else -> tr("{0}s left", secs)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateObserverJob: Job? = null
    private var wakeLockWatchdogJob: Job? = null
    private var pendingTrailingUpdateJob: Job? = null
    private var resumeGraceJob: Job? = null
    private var standbyExpiryJob: Job? = null

    private lateinit var notificationManager: NotificationManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var isForegroundStarted = false
    private var hasHandledStartCommand = false
    private var isTimedOut = false
    private val mainHandler = Handler(Looper.getMainLooper())

    // The newest start this instance has handled. Stopping with it (stopSelfResult) leaves the service running
    // when a newer start is still on its way; a plain stopSelf() would kill it, and if that start came from
    // startForegroundService Android then crashes the app for never calling startForeground.
    private var lastStartId = 0
    private var recoveryArmedAtMs = 0L
    private var resumeGraceDeadlineMs = 0L
    private var standbyStartedMs = 0L
    private var lastNotificationUpdateMs = 0L
    private var lastNotificationFingerprint: String = ""

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        DownloadManagerCore.init(applicationContext)
        TorrentEngineManager.init(applicationContext)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannels(applicationContext)
        observeDownloadState()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Only comes if Android limits this service after all (see [enterForeground]): it then ends it after 6 h in the
     * background (per 24 h) and gives it a few seconds to stop. Pause every transfer and wait until each has saved its progress, then post the paused notification
     * from the real state. A new service can't start until the user opens Getter, so the notification's Resume
     * opens the app, and transfers paused here resume when it opens.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        if (isTimedOut) return
        isTimedOut = true
        ForegroundServiceLauncher.markTimeLimitReached(applicationContext)
        pendingTrailingUpdateJob?.cancel()
        resumeGraceJob?.cancel()
        standbyExpiryJob?.cancel()
        stopWakeLockWatchdog()
        disarmRecoveryCheck(force = true)
        // The wake lock stays held until the pauses below have written their progress.
        val finished = AtomicBoolean(false)
        val finish = Runnable {
            if (finished.compareAndSet(false, true)) finishAfterTimeout()
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            withTimeoutOrNull(TIMEOUT_PAUSE_BUDGET_MS) {
                runCatching { DownloadManagerCore.pauseForTimeLimitSuspend() }
                runCatching { TorrentEngineManager.pauseForTimeLimitSuspend() }
            }
            withContext(Dispatchers.Main) { finish.run() }
        }
        mainHandler.postDelayed(finish, TIMEOUT_HARD_STOP_MS)
    }

    private fun finishAfterTimeout() {
        runCatching { TorrentEngineManager.saveDhtSessionState() }
        releaseHardwareLocks()
        // Read after the pauses finished. Anything still active means the wait ran out; it is being paused.
        val pausedTasks = DownloadManagerCore.activeDownloads.value.mapNotNull {
            when (it.status) {
                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED, DownloadStatus.MERGING ->
                    it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, activeThreads = 0)
                DownloadStatus.PAUSED -> it
                else -> null
            }
        }
        val pausedTorrents = TorrentEngineManager.torrents.value.mapNotNull {
            when {
                it.status.isActiveTransfer ->
                    it.copy(status = TorrentStatusState.PAUSED, downloadSpeedBps = 0L, uploadSpeedBps = 0L)
                it.status == TorrentStatusState.PAUSED -> it
                else -> null
            }
        }
        if (pausedTasks.isNotEmpty() || pausedTorrents.isNotEmpty()) {
            val (notification, fingerprint) = buildRichNotification(
                activeTasks = emptyList(),
                pausedTasks = pausedTasks,
                activeTorrents = emptyList(),
                pausedTorrents = pausedTorrents,
                isPausedState = true,
                pausedNotice = tr("Android's background time limit was reached. Tap Resume to continue.")
            )
            lastNotificationFingerprint = fingerprint
            demoteFromForeground(removeNotification = false)
            safeNotify(notification)
        } else {
            demoteFromForeground(removeNotification = true)
        }
        // Android requires the service to stop now, so no start id here.
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DownloadManagerCore.init(applicationContext)
        TorrentEngineManager.init(applicationContext)
        hasHandledStartCommand = true
        lastStartId = startId

        val action = intent?.action
        val targetTaskId = intent?.getStringExtra(EXTRA_TASK_ID)
        val fgsRequired = intent?.getBooleanExtra(ForegroundServiceLauncher.EXTRA_FGS_REQUIRED, false) == true

        if (isTimedOut) {
            // Stopping after the time limit. A foreground start that slipped in still has to call
            // startForeground (Android refuses it now, which is fine) or the app would be crashed for it.
            if (fgsRequired && !isForegroundStarted) {
                runCatching {
                    enterForeground(buildSyncPlaceholderNotification())
                    isForegroundStarted = true
                    isForeground = true
                }
            }
            return START_NOT_STICKY
        }

        // Every start made through startForegroundService must reach startForeground, whatever its action.
        if (fgsRequired && !isForegroundStarted) {
            promoteToForeground(buildCurrentStateNotification())
        }

        when (action) {
            ACTION_ENSURE_FOREGROUND -> {
                if (!isForegroundStarted) {
                    promoteToForeground(buildSyncPlaceholderNotification())
                }
                resumeGraceDeadlineMs = System.currentTimeMillis() + 6_000L
                resumeGraceJob?.cancel()
                resumeGraceJob = serviceScope.launch {
                    delay(6_200L)
                    evaluateLifecycleAndNotification(
                        tasks = DownloadManagerCore.activeDownloads.value,
                        torrents = TorrentEngineManager.torrents.value,
                        forceUpdate = true
                    )
                }
                // Running in the foreground now, so transfers the last process left running can continue.
                val canRun = isForegroundStarted
                DownloadManagerCore.resumePendingBackgroundWork(resumeInterrupted = canRun)
                if (canRun) {
                    TorrentEngineManager.resumeDeferred(resumeInterrupted = true, resumeTimeLimited = false)
                }
                TorrentEngineManager.onNetworkOrPolicyChanged()
            }
            ACTION_PAUSE -> {
                if (!targetTaskId.isNullOrBlank()) {
                    if (targetTaskId.startsWith("torrent:")) {
                        TorrentEngineManager.pauseTorrent(targetTaskId.removePrefix("torrent:"))
                    } else {
                        DownloadManagerCore.pauseDownload(targetTaskId)
                    }
                } else {
                    DownloadManagerCore.pauseAllActive()
                    TorrentEngineManager.pauseAllActive()
                }
            }
            ACTION_RESUME -> {
                if (!isForegroundStarted) {
                    promoteToForeground(buildSyncPlaceholderNotification())
                }
                resumeGraceDeadlineMs = System.currentTimeMillis() + 2_500L
                resumeGraceJob?.cancel()
                resumeGraceJob = serviceScope.launch {
                    delay(2_600L)
                    evaluateLifecycleAndNotification(
                        tasks = DownloadManagerCore.activeDownloads.value,
                        torrents = TorrentEngineManager.torrents.value,
                        forceUpdate = true
                    )
                }
                if (!targetTaskId.isNullOrBlank()) {
                    if (targetTaskId.startsWith("torrent:")) {
                        TorrentEngineManager.resumeTorrent(targetTaskId.removePrefix("torrent:"))
                    } else {
                        DownloadManagerCore.resumeDownload(targetTaskId, overrideDataLimits = false)
                    }
                } else {
                    DownloadManagerCore.resumeAllPaused(overrideDataLimits = false)
                    TorrentEngineManager.resumeAllPaused()
                }
                evaluateLifecycleAndNotification(
                    tasks = DownloadManagerCore.activeDownloads.value,
                    torrents = TorrentEngineManager.torrents.value,
                    forceUpdate = true
                )
            }
            ACTION_CANCEL -> {
                if (!targetTaskId.isNullOrBlank()) {
                    if (targetTaskId.startsWith("torrent:")) {
                        TorrentEngineManager.pauseTorrent(targetTaskId.removePrefix("torrent:"))
                    } else {
                        DownloadManagerCore.pauseDownload(targetTaskId)
                    }
                } else {
                    DownloadManagerCore.pauseAllActive()
                    TorrentEngineManager.pauseAllActive()
                }
            }
            ACTION_SLEEP_STOP -> {
                if (TorrentEngineManager.hasAnyActiveTorrents() ||
                    DownloadManagerCore.activeDownloads.value.any {
                        it.status == DownloadStatus.DOWNLOADING ||
                            it.status == DownloadStatus.QUEUED ||
                            it.status == DownloadStatus.MERGING
                    }
                ) {
                    evaluateLifecycleAndNotification(
                        tasks = DownloadManagerCore.activeDownloads.value,
                        torrents = TorrentEngineManager.torrents.value,
                        forceUpdate = true
                    )
                    return START_NOT_STICKY
                }
                stopWakeLockWatchdog()
                releaseHardwareLocks()
                val pausedTasks = DownloadManagerCore.activeDownloads.value.filter {
                    it.status == DownloadStatus.PAUSED
                }
                val pausedTorrents = TorrentEngineManager.torrents.value.filter {
                    it.status == TorrentStatusState.PAUSED
                }
                if (pausedTasks.isNotEmpty() || pausedTorrents.isNotEmpty()) {
                    val (notification, fingerprint) = buildRichNotification(
                        activeTasks = emptyList(),
                        pausedTasks = pausedTasks,
                        activeTorrents = emptyList(),
                        pausedTorrents = pausedTorrents,
                        isPausedState = true
                    )
                    lastNotificationFingerprint = fingerprint
                    demoteFromForeground(removeNotification = false)
                    safeNotify(notification)
                } else {
                    demoteFromForeground(removeNotification = true)
                }
                disarmRecoveryCheck()
                stopIfNoNewerStart()
                return START_NOT_STICKY
            }
            ACTION_SYNC_STATE -> {
                val allTasks = DownloadManagerCore.activeDownloads.value
                val allTorrents = TorrentEngineManager.torrents.value
                if (!isForegroundStarted) {
                    val activeTasks = allTasks.filter {
                        it.status == DownloadStatus.DOWNLOADING ||
                            it.status == DownloadStatus.QUEUED ||
                            it.status == DownloadStatus.MERGING
                    }
                    val pausedTasks = allTasks.filter { it.status == DownloadStatus.PAUSED }
                    val activeTorrents = allTorrents.filter { it.status.isActiveTransfer }
                    val pausedTorrents = allTorrents.filter { it.status == TorrentStatusState.PAUSED }
                    if (activeTasks.isNotEmpty() || activeTorrents.isNotEmpty()) {
                        acquireHardwareLocks()
                        startWakeLockWatchdog()
                        val (notification, fingerprint) = buildRichNotification(
                            activeTasks = activeTasks,
                            pausedTasks = pausedTasks,
                            activeTorrents = activeTorrents,
                            pausedTorrents = pausedTorrents,
                            isPausedState = false
                        )
                        lastNotificationFingerprint = fingerprint
                        lastNotificationUpdateMs = System.currentTimeMillis()
                        promoteToForeground(notification)
                    } else {
                        promoteToForeground(buildSyncPlaceholderNotification())
                    }
                }
                evaluateLifecycleAndNotification(allTasks, allTorrents, forceUpdate = true)
            }
            ACTION_STOP_IF_IDLE, null -> {
                evaluateLifecycleAndNotification(
                    tasks = DownloadManagerCore.activeDownloads.value,
                    torrents = TorrentEngineManager.torrents.value,
                    forceUpdate = true
                )
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        isForeground = false
        mainHandler.removeCallbacksAndMessages(null)
        TorrentEngineManager.saveDhtSessionState()
        stateObserverJob?.cancel()
        standbyExpiryJob?.cancel()
        stopWakeLockWatchdog()
        pendingTrailingUpdateJob?.cancel()
        resumeGraceJob?.cancel()
        serviceScope.cancel()
        releaseHardwareLocks()
        super.onDestroy()
    }

    private fun observeDownloadState() {
        stateObserverJob?.cancel()
        stateObserverJob = serviceScope.launch {
            combine(
                DownloadManagerCore.activeDownloads,
                TorrentEngineManager.torrents
            ) { tasks, torrents ->
                tasks to torrents
            }.collectLatest { (tasks, torrents) ->
                evaluateLifecycleAndNotification(tasks, torrents, forceUpdate = false)
            }
        }
    }

    private fun startWakeLockWatchdog() {
        if (wakeLockWatchdogJob?.isActive == true) return
        wakeLockWatchdogJob = serviceScope.launch {
            while (isActive) {
                delay(WAKELOCK_RENEW_INTERVAL_MS)
                val stillActiveHttp = DownloadManagerCore.activeDownloads.value.any {
                    it.status == DownloadStatus.DOWNLOADING ||
                        it.status == DownloadStatus.QUEUED ||
                        it.status == DownloadStatus.MERGING
                }
                val stillActiveTorrent = TorrentEngineManager.torrents.value.any {
                    it.status.isActiveTransfer && it.status != TorrentStatusState.SEEDING
                }
                if (stillActiveHttp || stillActiveTorrent) {
                    renewHardwareLocks()
                } else {
                    break
                }
            }
        }
    }

    private fun stopWakeLockWatchdog() {
        wakeLockWatchdogJob?.cancel()
        wakeLockWatchdogJob = null
    }

    private fun evaluateLifecycleAndNotification(
        tasks: List<DownloadTask>,
        torrents: List<TorrentTask>,
        forceUpdate: Boolean
    ) {
        if (isTimedOut || !hasHandledStartCommand) return

        val activeTasks = tasks.filter {
            it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.MERGING
        }
        val pausedTasks = tasks.filter { it.status == DownloadStatus.PAUSED }
        val activeTorrents = torrents.filter { it.status.isActiveTransfer }
        val pausedTorrents = torrents.filter { it.status == TorrentStatusState.PAUSED }

        when {
            activeTasks.isNotEmpty() || activeTorrents.isNotEmpty() -> {
                val now = System.currentTimeMillis()
                val isBatterySaver = UserPreferencesManager.batterySaverEnabled.value
                val minIntervalMs = if (isBatterySaver) 2_000L else NOTIFICATION_THROTTLE_MS
                val elapsed = now - lastNotificationUpdateMs
                if (!forceUpdate && isForegroundStarted && elapsed < minIntervalMs) {
                    if (pendingTrailingUpdateJob?.isActive != true) {
                        val waitMs = (minIntervalMs - elapsed).coerceAtLeast(150L)
                        pendingTrailingUpdateJob = serviceScope.launch {
                            delay(waitMs)
                            evaluateLifecycleAndNotification(
                                tasks = DownloadManagerCore.activeDownloads.value,
                                torrents = TorrentEngineManager.torrents.value,
                                forceUpdate = true
                            )
                        }
                    }
                    return
                }
                pendingTrailingUpdateJob?.cancel()
                standbyStartedMs = 0L
                armRecoveryCheck()
                val needsHeavyLocks = activeTasks.isNotEmpty() ||
                    activeTorrents.any { it.status != TorrentStatusState.SEEDING }
                if (needsHeavyLocks) {
                    acquireHardwareLocks()
                    startWakeLockWatchdog()
                } else {
                    stopWakeLockWatchdog()
                    releaseHardwareLocks()
                }
                val (notification, fingerprint) = buildRichNotification(
                    activeTasks = activeTasks,
                    pausedTasks = pausedTasks,
                    activeTorrents = activeTorrents,
                    pausedTorrents = pausedTorrents,
                    isPausedState = false
                )
                if (!forceUpdate && isForegroundStarted && fingerprint == lastNotificationFingerprint) {
                    return
                }
                lastNotificationUpdateMs = now
                lastNotificationFingerprint = fingerprint
                promoteToForeground(notification)
            }
            pausedTasks.isNotEmpty() || pausedTorrents.isNotEmpty() -> {
                if (System.currentTimeMillis() < resumeGraceDeadlineMs) return
                pendingTrailingUpdateJob?.cancel()
                stopWakeLockWatchdog()
                releaseHardwareLocks()
                disarmRecoveryCheck()

                val waitingForAutoResume = DownloadManagerCore.hasAutoResumePending() ||
                    TorrentEngineManager.hasAutoResumePending()
                val nowMs = System.currentTimeMillis()
                if (waitingForAutoResume && isForegroundStarted) {
                    if (standbyStartedMs == 0L) {
                        standbyStartedMs = nowMs
                        standbyExpiryJob?.cancel()
                        standbyExpiryJob = serviceScope.launch {
                            delay(STANDBY_MAX_MS + 1_000L)
                            evaluateLifecycleAndNotification(
                                tasks = DownloadManagerCore.activeDownloads.value,
                                torrents = TorrentEngineManager.torrents.value,
                                forceUpdate = true
                            )
                        }
                    }
                    if (nowMs - standbyStartedMs < STANDBY_MAX_MS) {
                        val standbyNotice = if (pausedTasks.size + pausedTorrents.size > 1) {
                            tr("Waiting to resume automatically")
                        } else {
                            null
                        }
                        val (notification, fingerprint) = buildRichNotification(
                            activeTasks = emptyList(),
                            pausedTasks = pausedTasks,
                            activeTorrents = emptyList(),
                            pausedTorrents = pausedTorrents,
                            isPausedState = true,
                            pausedNotice = standbyNotice,
                            standby = true
                        )
                        if (forceUpdate || fingerprint != lastNotificationFingerprint) {
                            lastNotificationFingerprint = fingerprint
                            lastNotificationUpdateMs = nowMs
                            promoteToForeground(notification)
                        }
                        return
                    }
                }
                standbyStartedMs = 0L

                lastNotificationUpdateMs = nowMs
                val (notification, fingerprint) = buildRichNotification(
                    activeTasks = emptyList(),
                    pausedTasks = pausedTasks,
                    activeTorrents = emptyList(),
                    pausedTorrents = pausedTorrents,
                    isPausedState = true
                )
                lastNotificationFingerprint = fingerprint
                demoteFromForeground(removeNotification = false)
                safeNotify(notification)
                stopIfNoNewerStart()
            }
            else -> {
                if (System.currentTimeMillis() < resumeGraceDeadlineMs) return
                pendingTrailingUpdateJob?.cancel()
                standbyStartedMs = 0L
                lastNotificationFingerprint = ""
                stopWakeLockWatchdog()
                releaseHardwareLocks()
                disarmRecoveryCheck()
                demoteFromForeground(removeNotification = true)
                stopIfNoNewerStart()
            }
        }
    }

    private fun safeNotify(notification: Notification) {
        runCatching {
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun stopIfNoNewerStart() {
        val stopped = runCatching { stopSelfResult(lastStartId) }.getOrDefault(false)
        if (!stopped) {
            android.util.Log.d("GetterService", "Kept running: a newer start (after $lastStartId) is pending")
        }
    }

    private fun armRecoveryCheck() {
        val now = SystemClock.elapsedRealtime()
        if (recoveryArmedAtMs != 0L && now - recoveryArmedAtMs < RECOVERY_REARM_INTERVAL_MS) return
        recoveryArmedAtMs = now
        DownloadScheduler.scheduleRecoveryCheck(applicationContext, RECOVERY_CHECK_DELAY_MS)
    }

    private fun disarmRecoveryCheck(force: Boolean = false) {
        if (recoveryArmedAtMs == 0L && !force) return
        recoveryArmedAtMs = 0L
        DownloadScheduler.cancelRecoveryCheck(applicationContext)
    }

    private fun hasRunnableWork(): Boolean {
        val httpActive = DownloadManagerCore.activeDownloads.value.any {
            it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.MERGING
        }
        return httpActive || TorrentEngineManager.hasAnyActiveTorrents()
    }

    /** What the notification should show right now, for a start that must call startForeground at once. */
    private fun buildCurrentStateNotification(): Notification {
        val allTasks = DownloadManagerCore.activeDownloads.value
        val allTorrents = TorrentEngineManager.torrents.value
        val activeTasks = allTasks.filter {
            it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.MERGING
        }
        val activeTorrents = allTorrents.filter { it.status.isActiveTransfer }
        if (activeTasks.isEmpty() && activeTorrents.isEmpty()) return buildSyncPlaceholderNotification()
        val (notification, fingerprint) = buildRichNotification(
            activeTasks = activeTasks,
            pausedTasks = allTasks.filter { it.status == DownloadStatus.PAUSED },
            activeTorrents = activeTorrents,
            pausedTorrents = allTorrents.filter { it.status == TorrentStatusState.PAUSED },
            isPausedState = false
        )
        lastNotificationFingerprint = fingerprint
        lastNotificationUpdateMs = System.currentTimeMillis()
        return notification
    }

    /**
     * Android 15+ ends dataSync services after 6 hours in the background, which is too short for big torrents, seeding
     * and recordings. specialUse services don't have that limit.
     */
    private fun enterForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                return
            } catch (e: SecurityException) {
                // Not expected, but better a service with a limit than none.
                android.util.Log.w("GetterService", "specialUse refused", e)
            }
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun promoteToForeground(notification: Notification) {
        if (!isForegroundStarted) {
            runCatching {
                enterForeground(notification)
                isForegroundStarted = true
                isForeground = true
                ForegroundServiceLauncher.clearActionNeededNotification(applicationContext)
            }.onFailure {
                android.util.Log.w("GetterService", "startForeground refused", it)
                isForeground = false
                if (ForegroundServiceLauncher.isTimeLimitError(it)) {
                    ForegroundServiceLauncher.markTimeLimitReached(applicationContext)
                }
                // Only worth a notice when something is actually waiting to run.
                if (hasRunnableWork()) {
                    ForegroundServiceLauncher.postActionNeededNotification(applicationContext)
                }
            }
        } else {
            safeNotify(notification)
        }
    }

    private fun demoteFromForeground(removeNotification: Boolean) {
        if (isForegroundStarted) {
            val stopFlags = if (removeNotification) {
                ServiceCompat.STOP_FOREGROUND_REMOVE
            } else {
                ServiceCompat.STOP_FOREGROUND_DETACH
            }
            runCatching {
                ServiceCompat.stopForeground(this, stopFlags)
            }
            isForegroundStarted = false
            isForeground = false
        } else if (removeNotification) {
            runCatching {
                notificationManager.cancel(NOTIFICATION_ID)
            }
        }
    }

    private fun buildSyncPlaceholderNotification(): Notification {
        val launchAppIntent = Intent(this, AppActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            100,
            launchAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Getter")
            .setContentText(tr("Checking download queue…"))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPendingIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun buildRichNotification(
        activeTasks: List<DownloadTask>,
        pausedTasks: List<DownloadTask>,
        activeTorrents: List<TorrentTask> = emptyList(),
        pausedTorrents: List<TorrentTask> = emptyList(),
        isPausedState: Boolean,
        pausedNotice: String? = null,
        standby: Boolean = false
    ): Pair<Notification, String> {
        val representativeHttp = if (activeTasks.isNotEmpty()) activeTasks else pausedTasks
        val representativeTorrents = if (activeTorrents.isNotEmpty()) activeTorrents else pausedTorrents
        val totalActiveCount = activeTasks.size + activeTorrents.size
        val totalPausedCount = pausedTasks.size + pausedTorrents.size

        val primaryTask = representativeHttp.firstOrNull {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.MERGING
        } ?: representativeHttp.firstOrNull()
        val primaryTorrent = representativeTorrents.firstOrNull {
            it.status == TorrentStatusState.DOWNLOADING || it.status == TorrentStatusState.SEEDING
        } ?: representativeTorrents.firstOrNull()

        val titleText = when {
            !isPausedState && totalActiveCount > 1 -> {
                when {
                    activeTasks.isNotEmpty() && activeTorrents.isNotEmpty() ->
                        tr("{0} downloads · {1} torrents", activeTasks.size, activeTorrents.size)
                    activeTorrents.size > 1 -> tr("Active torrents ({0})", activeTorrents.size)
                    else -> tr("Downloading {0} files", activeTasks.size)
                }
            }
            isPausedState && totalPausedCount > 1 -> tr("{0} transfers paused", totalPausedCount)
            primaryTask != null -> primaryTask.title
            primaryTorrent != null -> primaryTorrent.name
            else -> "Getter"
        }

        val httpTotalBytes = representativeHttp.sumOf { if (it.totalBytes > 0L) it.totalBytes else 0L }
        val httpDoneBytes = representativeHttp.sumOf { it.downloadedBytes }
        val torrentTotalBytes = representativeTorrents.sumOf {
            if (it.effectiveTotalBytes > 0L) it.effectiveTotalBytes else 0L
        }
        val torrentDoneBytes = representativeTorrents.sumOf { it.downloadedBytes }

        val totalBytesSum = httpTotalBytes + torrentTotalBytes
        val downloadedBytesSum = httpDoneBytes + torrentDoneBytes
        val combinedDownloadSpeed = activeTasks.sumOf { it.speedBytesPerSec } +
            activeTorrents.sumOf { it.downloadSpeedBps }
        val combinedUploadSpeed = activeTorrents.sumOf { it.uploadSpeedBps }

        val overallProgress = if (totalBytesSum > 0L) {
            ((downloadedBytesSum.toDouble() / totalBytesSum.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else {
            primaryTask?.progressPercent ?: primaryTorrent?.progressPercent ?: 0
        }

        val indeterminate = !isPausedState && (
            (totalBytesSum <= 0L && primaryTorrent?.status != TorrentStatusState.SEEDING) ||
                primaryTask?.status == DownloadStatus.MERGING ||
                primaryTorrent?.status == TorrentStatusState.FETCHING_METADATA ||
                primaryTorrent?.status == TorrentStatusState.CHECKING
            )

        val remainingSec = if (!isPausedState && combinedDownloadSpeed > 0L && totalBytesSum > downloadedBytesSum) {
            (totalBytesSum - downloadedBytesSum) / combinedDownloadSpeed
        } else {
            -1L
        }

        val primaryNotice = (primaryTask?.errorMessage?.takeIf { it.isNotBlank() }
            ?: primaryTorrent?.errorMessage?.takeIf { it.isNotBlank() })?.let(::trDynamic)

        val contentText = when {
            isPausedState -> {
                val reasonPrefix = when {
                    pausedNotice != null -> pausedNotice
                    primaryNotice != null && totalPausedCount == 1 -> primaryNotice
                    else -> tr("Paused")
                }
                if (totalBytesSum > 0L) "$reasonPrefix · $overallProgress%" else reasonPrefix
            }
            primaryTask?.status == DownloadStatus.MERGING -> {
                primaryNotice ?: tr("Finalizing file…")
            }
            activeTasks.isEmpty() && primaryTorrent?.status == TorrentStatusState.SEEDING -> {
                val upStr = formatSpeed(combinedUploadSpeed)
                tr("Seeding · ↑ {0} · {1} peers", upStr, primaryTorrent.connectedPeers)
            }
            activeTasks.isEmpty() && primaryTorrent?.status == TorrentStatusState.FETCHING_METADATA -> {
                tr("Fetching torrent metadata…")
            }
            primaryNotice != null && combinedDownloadSpeed <= 0L && combinedUploadSpeed <= 0L -> {
                primaryNotice
            }
            else -> {
                val downFormatted = formatSpeed(combinedDownloadSpeed)
                val upPart = if (combinedUploadSpeed > 0L) " · ↑ ${formatSpeed(combinedUploadSpeed)}" else ""
                val etaPart = if (totalBytesSum > 0L && remainingSec >= 0L) " · ${formatEta(remainingSec)}" else ""
                "↓ $downFormatted$upPart$etaPart"
            }
        }

        val subText = if (totalBytesSum > 0L) {
            "$overallProgress% · ${formatBytes(downloadedBytesSum)} / ${formatBytes(totalBytesSum)}"
        } else if (downloadedBytesSum > 0L) {
            formatBytes(downloadedBytesSum)
        } else {
            null
        }

        val launchAppIntent = Intent(this, AppActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            100,
            launchAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val singleTargetId = when {
            representativeHttp.size == 1 && representativeTorrents.isEmpty() -> primaryTask?.id
            representativeTorrents.size == 1 && representativeHttp.isEmpty() ->
                primaryTorrent?.let { "torrent:${it.infoHash}" }
            else -> null
        }
        val pausePendingIntent = buildServiceActionPendingIntent(ACTION_PAUSE, singleTargetId, 201)
        val resumePendingIntent = buildServiceActionPendingIntent(ACTION_RESUME, singleTargetId, 202)
        val cancelTargetIds = (if (!isPausedState && activeTasks.isNotEmpty()) activeTasks else pausedTasks)
            .map { it.id }
        val cancelPendingIntent = buildServiceActionPendingIntent(
            ACTION_CANCEL,
            singleTargetId,
            203,
            taskIds = cancelTargetIds
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(
                if (isPausedState) android.R.drawable.ic_media_pause
                else android.R.drawable.stat_sys_download
            )
            .setContentTitle(titleText)
            .setContentText(contentText)
            .setProgress(100, overallProgress, indeterminate)
            .setOngoing(!isPausedState || standby)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPendingIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (!subText.isNullOrBlank()) {
            builder.setSubText(subText)
        }

        if (!isPausedState && totalActiveCount > 1) {
            val inbox = NotificationCompat.InboxStyle()
                .setBigContentTitle(titleText)
            val lines = mutableListOf<String>()
            activeTasks.forEach { t ->
                val pctPart = if (t.totalBytes > 0L) "${t.progressPercent}%" else formatBytes(t.downloadedBytes)
                val spdPart = if (t.speedBytesPerSec > 0L) " · ${formatSpeed(t.speedBytesPerSec)}" else ""
                lines += "${t.title.take(36)} ($pctPart$spdPart)"
            }
            activeTorrents.forEach { t ->
                val spdPart = when {
                    t.status == TorrentStatusState.SEEDING -> tr("Seeding ↑ {0}", formatSpeed(t.uploadSpeedBps))
                    t.downloadSpeedBps > 0L -> "${t.progressPercent}% · ↓ ${formatSpeed(t.downloadSpeedBps)}"
                    else -> "${t.progressPercent}% · ${t.status.displayName}"
                }
                lines += "${t.name.take(34)} ($spdPart)"
            }
            lines.take(4).forEach { inbox.addLine(it) }
            if (lines.size > 4) {
                inbox.setSummaryText(tr("+{0} more active", lines.size - 4))
            }
            builder.setStyle(inbox)
        }

        if (isPausedState) {
            builder.addAction(android.R.drawable.ic_media_play, tr("Resume"), resumePendingIntent)
        } else {
            builder.addAction(android.R.drawable.ic_media_pause, tr("Pause"), pausePendingIntent)
        }
        if (activeTasks.isNotEmpty() || pausedTasks.isNotEmpty()) {
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, tr("Cancel"), cancelPendingIntent)
        }

        val fingerprint = "$isPausedState|$standby|$titleText|$contentText|$subText|$overallProgress|$indeterminate|$totalActiveCount|$totalPausedCount|${cancelTargetIds.hashCode()}"
        return builder.build() to fingerprint
    }

    private fun buildServiceActionPendingIntent(
        action: String,
        taskId: String?,
        requestCode: Int,
        taskIds: List<String>? = null
    ): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        if (action == ACTION_RESUME && ForegroundServiceLauncher.isTimeLimitReached(this)) {
            // Android won't start the service again until Getter is opened, and opening it resumes the
            // transfers the time limit paused.
            val openIntent = Intent(this, AppActivity::class.java).apply {
                this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            return PendingIntent.getActivity(this, requestCode, openIntent, flags)
        }
        if (action == ACTION_RESUME) {
            val serviceIntent = Intent(this, DownloadForegroundService::class.java).apply {
                this.action = action
                putExtra(ForegroundServiceLauncher.EXTRA_FGS_REQUIRED, true)
                if (!taskId.isNullOrBlank()) {
                    putExtra(EXTRA_TASK_ID, taskId)
                }
            }
            return PendingIntent.getForegroundService(this, requestCode, serviceIntent, flags)
        }
        if (action == ACTION_CANCEL) {
            val confirmIntent = Intent(this, AppActivity::class.java).apply {
                this.action = ACTION_CONFIRM_CANCEL
                this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (!taskId.isNullOrBlank()) {
                    putExtra(EXTRA_TASK_ID, taskId)
                }
                putStringArrayListExtra(EXTRA_TASK_IDS, ArrayList(taskIds.orEmpty()))
            }
            return PendingIntent.getActivity(this, requestCode, confirmIntent, flags)
        }
        val broadcastIntent = Intent(this, SchedulerReceiver::class.java).apply {
            this.action = action
            if (!taskId.isNullOrBlank()) {
                putExtra(SchedulerReceiver.EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_TASK_ID, taskId)
            }
        }
        return PendingIntent.getBroadcast(this, requestCode, broadcastIntent, flags)
    }

    @Synchronized
    private fun acquireHardwareLocks() {
        runCatching {
            val powerManager = applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            if (wakeLock == null) {
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    WAKELOCK_TAG
                ).apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(WAKELOCK_SLICE_TIMEOUT_MS)
            }
        }

        runCatching {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (wifiLock == null) {
                @Suppress("DEPRECATION")
                val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wifiManager.createWifiLock(
                    lockMode,
                    WIFILOCK_TAG
                ).apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    @Synchronized
    private fun renewHardwareLocks() {
        runCatching {
            wakeLock?.acquire(WAKELOCK_SLICE_TIMEOUT_MS)
        }
        runCatching {
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    @Synchronized
    private fun releaseHardwareLocks() {
        runCatching {
            wakeLock?.let { lock ->
                if (lock.isHeld) lock.release()
            }
        }
        runCatching {
            wifiLock?.let { lock ->
                if (lock.isHeld) lock.release()
            }
        }
    }
}
