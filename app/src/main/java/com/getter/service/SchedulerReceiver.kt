package com.getter.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadScheduler
import com.getter.core.UserPreferencesManager
import com.getter.torrent.TorrentEngineManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SchedulerReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_SCHEDULE_START = "com.getter.service.ACTION_SCHEDULE_START"
        const val ACTION_SCHEDULE_STOP = "com.getter.service.ACTION_SCHEDULE_STOP"
        const val ACTION_FREE_NIGHT_START = "com.getter.service.ACTION_FREE_NIGHT_START"
        const val ACTION_FREE_NIGHT_STOP = "com.getter.service.ACTION_FREE_NIGHT_STOP"
        const val ACTION_TASK_SCHEDULED_START = "com.getter.service.ACTION_TASK_SCHEDULED_START"
        const val EXTRA_TASK_ID = "com.getter.service.EXTRA_TASK_ID"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val appCtx = context.applicationContext
        UserPreferencesManager.init(appCtx)
        DownloadManagerCore.init(appCtx)
        TorrentEngineManager.init(appCtx)

        val action = intent?.action ?: return
        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                DownloadManagerCore.awaitInitialized()
                TorrentEngineManager.awaitInitialized()
                val targetTaskId = intent.getStringExtra(EXTRA_TASK_ID)
                    ?: intent.getStringExtra(DownloadForegroundService.EXTRA_TASK_ID)
                when (action) {
                    DownloadForegroundService.ACTION_PAUSE -> {
                        if (!targetTaskId.isNullOrBlank()) {
                            if (targetTaskId.startsWith("torrent:")) {
                                TorrentEngineManager.pauseTorrent(targetTaskId.removePrefix("torrent:"))
                            } else {
                                DownloadManagerCore.pauseDownloadSuspend(targetTaskId)
                            }
                        } else {
                            DownloadManagerCore.pauseAllActiveSuspend()
                            TorrentEngineManager.pauseAllActive()
                        }
                    }
                    DownloadForegroundService.ACTION_CANCEL -> {
                        // Destructive cancel is confirmed inside the app (ACTION_CONFIRM_CANCEL). A stale
                        // broadcast from an older notification must only pause, never delete.
                        if (!targetTaskId.isNullOrBlank()) {
                            if (targetTaskId.startsWith("torrent:")) {
                                TorrentEngineManager.pauseTorrent(targetTaskId.removePrefix("torrent:"))
                            } else {
                                DownloadManagerCore.pauseDownloadSuspend(targetTaskId)
                            }
                        } else {
                            DownloadManagerCore.pauseAllActiveSuspend()
                            TorrentEngineManager.pauseAllActive()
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
                        DownloadManagerCore.onNetworkOrPolicyChanged()
                        DownloadScheduler.syncScheduleAlarms(appCtx)
                        DownloadManagerCore.refreshSchedulerState()
                    }
                    ACTION_TASK_SCHEDULED_START -> {
                        if (!targetTaskId.isNullOrBlank() && targetTaskId.startsWith(TorrentEngineManager.SCHEDULE_ID_PREFIX)) {
                            TorrentEngineManager.startScheduledTorrent(
                                targetTaskId.removePrefix(TorrentEngineManager.SCHEDULE_ID_PREFIX)
                            )
                        } else if (!targetTaskId.isNullOrBlank()) {
                            DownloadManagerCore.startScheduledTaskSuspend(targetTaskId)
                        } else {
                            DownloadManagerCore.checkAndStartScheduledTasksSuspend()
                        }
                    }
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> {
                        DownloadScheduler.syncScheduleAlarms(appCtx)
                        DownloadScheduler.rescheduleAllTaskAlarmsAsync(appCtx)
                        DownloadManagerCore.refreshSchedulerState()
                        DownloadManagerCore.onNetworkOrPolicyChanged()
                        DownloadManagerCore.checkAndStartScheduledTasksSuspend()
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
