package com.getter.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadScheduler
import com.getter.core.DownloadStatus
import com.getter.core.UserPreferencesManager
import com.getter.core.checkAndStartScheduledTasksSuspend
import com.getter.core.hasInterruptedWork
import com.getter.core.onNetworkOrPolicyChangedSuspend
import com.getter.core.pauseAllForScheduleSuspend
import com.getter.core.refreshSchedulerState
import com.getter.core.resumeScheduledQueueSuspend
import com.getter.core.startScheduledTaskSuspend
import com.getter.core.tr
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.startScheduledTorrentSuspend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class SchedulerReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "GetterScheduler"
        const val ACTION_SCHEDULE_START = "com.getter.service.ACTION_SCHEDULE_START"
        const val ACTION_SCHEDULE_STOP = "com.getter.service.ACTION_SCHEDULE_STOP"
        const val ACTION_FREE_NIGHT_START = "com.getter.service.ACTION_FREE_NIGHT_START"
        const val ACTION_FREE_NIGHT_STOP = "com.getter.service.ACTION_FREE_NIGHT_STOP"
        const val ACTION_TASK_SCHEDULED_START = "com.getter.service.ACTION_TASK_SCHEDULED_START"
        const val ACTION_RECOVERY_CHECK = "com.getter.service.ACTION_RECOVERY_CHECK"
        const val EXTRA_TASK_ID = "com.getter.service.EXTRA_TASK_ID"

        private const val ACTION_EXACT_ALARM_PERMISSION_CHANGED =
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"

        // goAsync() work has to end inside the broadcast timeout (10 s for foreground broadcasts), so the
        // receiver gives up waiting after this and lets the process go.
        private const val WORK_BUDGET_MS = 8_500L

        // Android 15+ refuses a dataSync service started from BOOT_COMPLETED, so boot work runs from an alarm.
        private const val BOOT_RECOVERY_DELAY_MS = 30_000L
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val appCtx = context.applicationContext
        UserPreferencesManager.init(appCtx)
        com.getter.core.I18n.init(appCtx)
        DownloadManagerCore.init(appCtx)
        TorrentEngineManager.init(appCtx)

        val action = intent?.action ?: return
        val pendingResult = goAsync()
        val startedAt = SystemClock.elapsedRealtime()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val finished = withTimeoutOrNull(WORK_BUDGET_MS) {
                    handle(appCtx, action, intent)
                    // Pause/resume calls run as jobs; wait for them so the process isn't frozen mid-write.
                    val left = WORK_BUDGET_MS - (SystemClock.elapsedRealtime() - startedAt)
                    if (left > 0L) TorrentEngineManager.awaitPendingOperations(left)
                    true
                }
                if (finished == null) Log.w(TAG, "$action did not finish within $WORK_BUDGET_MS ms")
            } catch (t: Throwable) {
                Log.w(TAG, "Handling $action failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handle(appCtx: Context, action: String, intent: Intent) {
        // Most handlers read the in-memory task list, which is empty until the database has been read once.
        DownloadManagerCore.awaitTaskListLoaded()
        TorrentEngineManager.awaitInitialized()
        val targetTaskId = intent.getStringExtra(EXTRA_TASK_ID)
            ?: intent.getStringExtra(DownloadForegroundService.EXTRA_TASK_ID)
        when (action) {
            DownloadForegroundService.ACTION_PAUSE,
            DownloadForegroundService.ACTION_CANCEL -> {
                if (!targetTaskId.isNullOrBlank()) {
                    if (targetTaskId.startsWith("torrent:")) {
                        TorrentEngineManager.pauseTorrentSuspend(targetTaskId.removePrefix("torrent:"))
                    } else {
                        DownloadManagerCore.pauseDownloadSuspend(targetTaskId)
                    }
                } else {
                    DownloadManagerCore.pauseAllActiveSuspend()
                    TorrentEngineManager.pauseAllActiveSuspend()
                }
            }
            ACTION_SCHEDULE_START -> {
                if (UserPreferencesManager.schedulerEnabled.value) {
                    DownloadManagerCore.resumeScheduledQueueSuspend()
                }
                DownloadScheduler.syncScheduleAlarms(appCtx)
                DownloadManagerCore.refreshSchedulerState()
            }
            ACTION_SCHEDULE_STOP -> {
                if (UserPreferencesManager.schedulerEnabled.value) {
                    DownloadManagerCore.pauseAllForScheduleSuspend()
                }
                DownloadScheduler.syncScheduleAlarms(appCtx)
                DownloadManagerCore.refreshSchedulerState()
            }
            ACTION_FREE_NIGHT_START,
            ACTION_FREE_NIGHT_STOP -> {
                DownloadManagerCore.onNetworkOrPolicyChangedSuspend()
                DownloadScheduler.syncScheduleAlarms(appCtx)
                DownloadManagerCore.refreshSchedulerState()
            }
            ACTION_TASK_SCHEDULED_START -> {
                if (!targetTaskId.isNullOrBlank() && targetTaskId.startsWith(TorrentEngineManager.SCHEDULE_ID_PREFIX)) {
                    TorrentEngineManager.startScheduledTorrentSuspend(
                        targetTaskId.removePrefix(TorrentEngineManager.SCHEDULE_ID_PREFIX)
                    )
                } else if (!targetTaskId.isNullOrBlank()) {
                    DownloadManagerCore.startScheduledTaskSuspend(targetTaskId)
                } else {
                    DownloadManagerCore.checkAndStartScheduledTasksSuspend()
                }
            }
            ACTION_RECOVERY_CHECK -> runRecoveryCheck(appCtx)
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            ACTION_EXACT_ALARM_PERMISSION_CHANGED -> {
                // Alarms are re-set every time: exact once the permission is granted, and after a reboot or a
                // clock change.
                DownloadScheduler.syncScheduleAlarms(appCtx)
                DownloadScheduler.rescheduleAllTaskAlarmsAsync(appCtx)
                DownloadManagerCore.refreshSchedulerState()
                DownloadManagerCore.onNetworkOrPolicyChangedSuspend()
                when {
                    action == Intent.ACTION_BOOT_COMPLETED &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM ->
                        DownloadScheduler.scheduleRecoveryCheck(appCtx, BOOT_RECOVERY_DELAY_MS)
                    action == Intent.ACTION_BOOT_COMPLETED ||
                        action == Intent.ACTION_MY_PACKAGE_REPLACED -> runRecoveryCheck(appCtx)
                    else -> DownloadManagerCore.checkAndStartScheduledTasksSuspend()
                }
            }
        }
    }

    /**
     * Brings back transfers the last process left running, and starts scheduled tasks that came due while
     * Getter was not running. Only acts when there is such work, so it never starts Getter for nothing, and it
     * posts at most one notice when Android doesn't let the service start from the background.
     */
    private suspend fun runRecoveryCheck(appCtx: Context) {
        DownloadManagerCore.awaitTaskListLoaded()
        DownloadManagerCore.checkAndStartScheduledTasksSuspend()
        val interrupted = DownloadManagerCore.hasInterruptedWork() || TorrentEngineManager.hasInterruptedWork()
        val httpActive = DownloadManagerCore.activeDownloads.value.any {
            it.status == DownloadStatus.DOWNLOADING ||
                it.status == DownloadStatus.QUEUED ||
                it.status == DownloadStatus.MERGING
        }
        val runningWithoutService = (httpActive || TorrentEngineManager.hasAnyActiveTorrents()) &&
            !DownloadForegroundService.isForeground
        if (!interrupted && !runningWithoutService) return
        val started = ForegroundServiceLauncher.start(
            appCtx,
            DownloadForegroundService.ACTION_ENSURE_FOREGROUND,
            postNoticeOnFailure = false
        )
        if (!started) {
            ForegroundServiceLauncher.postActionNeededNotification(
                appCtx,
                tr("Android stopped Getter while transfers were running. Tap to continue.")
            )
        }
    }
}
