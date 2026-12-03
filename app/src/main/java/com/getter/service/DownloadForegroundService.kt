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
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.getter.MainActivity
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadStatus
import com.getter.core.DownloadTask
import com.getter.core.SystemFileIntegration
import com.getter.core.UserPreferencesManager
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.TorrentStatusState
import com.getter.torrent.TorrentTask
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
import java.io.File
import java.util.Locale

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

        /** Promotes the service to the foreground and re-runs any resume work that was blocked in the background. */
        const val ACTION_ENSURE_FOREGROUND = "com.getter.service.ACTION_ENSURE_FOREGROUND"

        /**
         * Activity action used by the notification's Cancel button. Cancelling deletes data, so the
         * app asks for confirmation first instead of deleting straight from a notification tap.
         */
        const val ACTION_CONFIRM_CANCEL = "com.getter.service.ACTION_CONFIRM_CANCEL"

        const val EXTRA_TASK_ID = "extra_task_id"

        /** `ArrayList<String>` of the HTTP task ids a Cancel confirmation applies to. */
        const val EXTRA_TASK_IDS = "extra_task_ids"

        @Volatile
        var isRunning: Boolean = false
            private set

        /** True while this service is promoted with a foreground notification. */
        @Volatile
        var isForeground: Boolean = false
            private set

        private const val WAKELOCK_TAG = "Getter::DownloadWakeLock"
        private const val WIFILOCK_TAG = "Getter::HighPerfWifiLock"
        private const val WAKELOCK_SLICE_TIMEOUT_MS = 15 * 60 * 1000L
        private const val WAKELOCK_RENEW_INTERVAL_MS = 8 * 60 * 1000L
        private const val NOTIFICATION_THROTTLE_MS = 1_000L

        /**
         * How long the service stays in the foreground "standby" state while transfers wait for
         * connectivity / Wi-Fi to come back. Staying foreground is what lets auto-resume start from
         * the background, but it also spends Android 15's 6 h `dataSync` budget, so it is bounded.
         */
        private const val STANDBY_MAX_MS = 60 * 60 * 1000L

        fun ensureNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return

            val progressChannel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Silent live download progress and quick controls"
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(progressChannel)

            val completedChannel = NotificationChannel(
                CHANNEL_COMPLETED_ID,
                CHANNEL_COMPLETED_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Single chime when a download finishes with Open and Share shortcuts"
                setShowBadge(true)
                enableVibration(false)
            }
            nm.createNotificationChannel(completedChannel)
        }

        /**
         * Posts a clean, Material You completion notification with a single chime and direct
         * 1-tap "Open" and "Share" Activity actions (Android 12+ trampoline-safe).
         */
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

                val fallbackAppIntent = Intent(appCtx, MainActivity::class.java).apply {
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
                    .setContentText("Download complete · ${formatBytes(finalSize)}")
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
                        "Open",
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
                        "Share",
                        sharePendingIntent
                    )
                }

                nm.notify(notifId, builder.build())
            }
        }

        /**
         * "Download complete" for a finished torrent, matching direct downloads. With a single file the
         * notification opens/shares it; with several it opens the app.
         */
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
                val appIntent = Intent(appCtx, MainActivity::class.java).apply {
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
                    .setContentText("Download complete · ${formatBytes(sizeBytes)}")
                    .setSubText("Torrent")
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setContentIntent(contentPendingIntent)
                if (openChooserIntent != null) {
                    builder.addAction(
                        android.R.drawable.ic_menu_view,
                        "Open",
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
                        "Share",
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
            if (seconds == 0L) return "1s left"
            val hours = seconds / 3600
            val minutes = (seconds % 3600) / 60
            val secs = seconds % 60
            return when {
                hours > 0 -> "${hours}h ${minutes}m left"
                minutes > 0 -> "${minutes}m ${secs}s left"
                else -> "${secs}s left"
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

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 14/15 dataSync foreground service safety limit: pause cleanly without losing progress
        isTimedOut = true
        pendingTrailingUpdateJob?.cancel()
        resumeGraceJob?.cancel()
        DownloadManagerCore.pauseAllActive()
        TorrentEngineManager.pauseAllActive()
        TorrentEngineManager.saveDhtSessionState()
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
                isPausedState = true,
                // Explain *why* everything stopped instead of the generic "N transfers paused"
                pausedNotice = "Android's background time limit was reached. Tap Resume to continue."
            )
            lastNotificationFingerprint = fingerprint
            demoteFromForeground(removeNotification = false)
            safeNotify(notification)
        } else {
            demoteFromForeground(removeNotification = true)
        }
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DownloadManagerCore.init(applicationContext)
        TorrentEngineManager.init(applicationContext)
        hasHandledStartCommand = true
        isTimedOut = false

        val action = intent?.action
        val targetTaskId = intent?.getStringExtra(EXTRA_TASK_ID)

        when (action) {
            ACTION_ENSURE_FOREGROUND -> {
                // Started either by the app itself or by the user tapping "Continue" on the
                // "Downloads are waiting" notification (an exempt background start).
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
                // Re-run work that could not start while we were not allowed to be in the foreground
                DownloadManagerCore.resumePendingBackgroundWork()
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
                // A notification tap is a quick action, not an explicit "ignore my data limits" override:
                // tasks blocked by Wi-Fi-only / metered / cap rules stay blocked (they show why) instead
                // of silently downloading over cellular.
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
                // Never delete from here. Cancel from the notification now goes through a confirmation
                // dialog in the app (ACTION_CONFIRM_CANCEL). This branch only remains so a stale
                // pending intent from an older notification degrades to a harmless pause.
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
                // The Night Scheduler only pauses HTTP tasks. If torrents are still running they need
                // the foreground service, wake lock and notification, so hand control back to the
                // normal lifecycle evaluation instead of tearing everything down.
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
                stopSelf()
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
                        // Satisfy startForeground() contract immediately before stopping if idle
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
                // Seeding alone does not justify holding the CPU / Wi-Fi locks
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
                // Seeding-only sessions are low-intensity: keep the service (so the engine is protected)
                // but do not pin the CPU or force the high-performance Wi-Fi lock.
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

                // Transfers that paused themselves (lost connection, waiting for Wi-Fi, data cap...) will
                // be resumed automatically. Android 12+ will not let us start a foreground service from the
                // background at that point, so stay in the foreground in a light standby (no locks) for a
                // bounded time. Deliberately user-paused transfers still let the service stop.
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
                            "Waiting to resume automatically"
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
                stopSelf()
            }
            else -> {
                if (System.currentTimeMillis() < resumeGraceDeadlineMs) return
                pendingTrailingUpdateJob?.cancel()
                standbyStartedMs = 0L
                lastNotificationFingerprint = ""
                stopWakeLockWatchdog()
                releaseHardwareLocks()
                demoteFromForeground(removeNotification = true)
                stopSelf()
            }
        }
    }

    private fun safeNotify(notification: Notification) {
        runCatching {
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun promoteToForeground(notification: Notification) {
        if (!isForegroundStarted) {
            runCatching {
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
                isForegroundStarted = true
                isForeground = true
                ForegroundServiceLauncher.clearActionNeededNotification(applicationContext)
            }.onFailure {
                // Android refused to promote us (background restriction / FGS type rules). Do not hide it:
                // show a notification the user can tap to continue from an exempt context.
                android.util.Log.w("GetterService", "startForeground refused", it)
                isForeground = false
                ForegroundServiceLauncher.postActionNeededNotification(applicationContext)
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
        val launchAppIntent = Intent(this, MainActivity::class.java).apply {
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
            .setContentText("Checking download queue…")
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
                        "${activeTasks.size} downloads · ${activeTorrents.size} torrents"
                    activeTorrents.size > 1 -> "Active torrents (${activeTorrents.size})"
                    else -> "Downloading ${activeTasks.size} files"
                }
            }
            isPausedState && totalPausedCount > 1 -> "$totalPausedCount transfers paused"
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

        val primaryNotice = primaryTask?.errorMessage?.takeIf { it.isNotBlank() }
            ?: primaryTorrent?.errorMessage?.takeIf { it.isNotBlank() }

        val contentText = when {
            isPausedState -> {
                val reasonPrefix = when {
                    pausedNotice != null -> pausedNotice
                    primaryNotice != null && totalPausedCount == 1 -> primaryNotice
                    else -> "Paused"
                }
                if (totalBytesSum > 0L) "$reasonPrefix · $overallProgress%" else reasonPrefix
            }
            primaryTask?.status == DownloadStatus.MERGING -> {
                primaryNotice ?: "Finalizing file…"
            }
            activeTasks.isEmpty() && primaryTorrent?.status == TorrentStatusState.SEEDING -> {
                val upStr = formatSpeed(combinedUploadSpeed)
                "Seeding · ↑ $upStr · ${primaryTorrent.connectedPeers} peers"
            }
            activeTasks.isEmpty() && primaryTorrent?.status == TorrentStatusState.FETCHING_METADATA -> {
                "Fetching torrent metadata…"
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

        val launchAppIntent = Intent(this, MainActivity::class.java).apply {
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
        // Exactly the HTTP downloads this notification represents; the confirmation dialog lists and
        // deletes only these (never paused tasks hiding behind an "active" notification, or vice versa).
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
                    t.status == TorrentStatusState.SEEDING -> "Seeding ↑ ${formatSpeed(t.uploadSpeedBps)}"
                    t.downloadSpeedBps > 0L -> "${t.progressPercent}% · ↓ ${formatSpeed(t.downloadSpeedBps)}"
                    else -> "${t.progressPercent}% · ${t.status.displayName}"
                }
                lines += "${t.name.take(34)} ($spdPart)"
            }
            lines.take(4).forEach { inbox.addLine(it) }
            if (lines.size > 4) {
                inbox.setSummaryText("+${lines.size - 4} more active")
            }
            builder.setStyle(inbox)
        }

        if (isPausedState) {
            builder.addAction(android.R.drawable.ic_media_play, "Resume", resumePendingIntent)
        } else {
            builder.addAction(android.R.drawable.ic_media_pause, "Pause", pausePendingIntent)
        }
        if (activeTasks.isNotEmpty() || pausedTasks.isNotEmpty()) {
            builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPendingIntent)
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
        if (action == ACTION_RESUME) {
            val serviceIntent = Intent(this, DownloadForegroundService::class.java).apply {
                this.action = action
                if (!taskId.isNullOrBlank()) {
                    putExtra(EXTRA_TASK_ID, taskId)
                }
            }
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(this, requestCode, serviceIntent, flags)
            } else {
                PendingIntent.getService(this, requestCode, serviceIntent, flags)
            }
        }
        if (action == ACTION_CANCEL) {
            // Cancel deletes downloads and their files, so it must never run straight from a
            // notification tap (it sits right next to Pause/Resume). Open the app and ask first.
            val confirmIntent = Intent(this, MainActivity::class.java).apply {
                this.action = ACTION_CONFIRM_CANCEL
                this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (!taskId.isNullOrBlank()) {
                    putExtra(EXTRA_TASK_ID, taskId)
                }
                putStringArrayListExtra(EXTRA_TASK_IDS, ArrayList(taskIds.orEmpty()))
            }
            return PendingIntent.getActivity(this, requestCode, confirmIntent, flags)
        }
        // Route Pause via BroadcastReceiver so detached paused notifications still work reliably
        // on Android 8+ even after the service has stopped.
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
