package com.getter.core

import android.content.Context
import android.content.Intent
import com.getter.service.DownloadForegroundService
import com.getter.torrent.checkAndStartScheduledTorrents
import com.getter.torrent.pauseDownloadingForSchedule
import com.getter.torrent.resumeAfterSchedule
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

fun DownloadManagerCore.refreshSchedulerState() {
    _scheduleBannerText.value = DownloadScheduler.describeScheduleStatus()
}

fun DownloadManagerCore.resumeScheduledQueue() {
    scope.launch {
        resumeScheduledQueueSuspend()
    }
}

suspend fun DownloadManagerCore.resumeScheduledQueueSuspend() {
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

fun DownloadManagerCore.pauseAllForSchedule() {
    scope.launch {
        pauseAllForScheduleSuspend()
    }
}

suspend fun DownloadManagerCore.pauseAllForScheduleSuspend() {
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

fun DownloadManagerCore.scheduleTasks(taskIds: Collection<String>, triggerEpochMs: Long, context: Context? = null) {
    val ctx = context ?: appContext
    val formattedTime = DownloadScheduler.formatScheduledEpoch(triggerEpochMs)
    val statusMessage = "Scheduled for $formattedTime"

    val finishedIds = _activeDownloads.value.filter { it.status == DownloadStatus.COMPLETED }.mapTo(HashSet()) { it.id }
    taskIds.filterNot { it in finishedIds }.forEach { id ->
        stopRunningJob(id)
        val scheduleEpoch = currentTaskEpoch(id)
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
            awaitFirstSave(id)
            queueMutex.withLock {
                if (currentTaskEpoch(id) != scheduleEpoch) return@withLock
                downloadDao?.updateTaskScheduledStartTime(id, triggerEpochMs)
                downloadDao?.updateTaskStatus(id, DownloadStatus.PAUSED.name, null, statusMessage)
                runtimeOverlays.remove(id)
            }
        }
        if (ctx != null) {
            DownloadScheduler.scheduleTaskAlarm(ctx, id, triggerEpochMs)
        }
    }
    notifyServiceStateChanged()
}

fun DownloadManagerCore.cancelTaskSchedule(taskId: String, context: Context? = null) {
    val ctx = context ?: appContext
    updateInMemoryTask(taskId) {
        it.copy(
            scheduledStartTime = null,
            errorMessage = if (it.errorMessage?.startsWith("Scheduled for") == true) null else it.errorMessage
        )
    }
    scope.launch {
        awaitFirstSave(taskId)
        downloadDao?.clearTaskSchedule(taskId)
    }
    if (ctx != null) {
        DownloadScheduler.cancelTaskAlarm(ctx, taskId)
    }
}

fun DownloadManagerCore.startScheduledTask(taskId: String) {
    scope.launch {
        startScheduledTaskSuspend(taskId)
    }
}

suspend fun DownloadManagerCore.startScheduledTaskSuspend(taskId: String) {
    awaitInitialized()
    _activeDownloads.value.find { it.id == taskId } ?: downloadDao?.getTaskById(taskId)?.toDomainTask() ?: return
    cancelTaskSchedule(taskId)
    resumeDownload(taskId, overrideDataLimits = false)
}

fun DownloadManagerCore.checkAndStartScheduledTasks() {
    scope.launch {
        checkAndStartScheduledTasksSuspend()
    }
}

suspend fun DownloadManagerCore.checkAndStartScheduledTasksSuspend() {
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
