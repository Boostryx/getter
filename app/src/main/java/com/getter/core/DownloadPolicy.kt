package com.getter.core

import com.getter.data.DownloadDao
import com.getter.torrent.onNetworkOrPolicyChanged
import com.getter.torrent.onNetworkOrPolicyChangedSuspend
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

fun DownloadManagerCore.onNetworkOrPolicyChanged() {
    refreshDynamicRateLimits()
    refreshSchedulerState()
    scope.launch {
        enforceNetworkAndDataPolicy()
    }
    com.getter.torrent.TorrentEngineManager.onNetworkOrPolicyChanged()
}

fun DownloadManagerCore.isStreamUpstreamAllowed(taskId: String): Boolean {
    val task = _activeDownloads.value.firstOrNull { it.id == taskId } ?: return true
    if (task.status == DownloadStatus.COMPLETED) return true
    return evaluateDataPolicyBlockReason(task.totalBytes, taskId) == null
}

fun DownloadManagerCore.accountStreamUpstreamBytes(taskId: String, bytes: Int): Boolean {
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

fun DownloadManagerCore.hasAutoResumePending(): Boolean {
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
fun DownloadManagerCore.resumePendingBackgroundWork(resumeInterrupted: Boolean = false, resumeTimeLimited: Boolean = false) {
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

fun DownloadManagerCore.hasInterruptedWork(): Boolean {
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
internal suspend fun DownloadManagerCore.restoreAutoResumeStateAfterStart(dao: DownloadDao, interruptedIds: List<String>) {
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
private suspend fun DownloadManagerCore.resumeDeferredSuspend(resumeInterrupted: Boolean, resumeTimeLimited: Boolean) {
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
suspend fun DownloadManagerCore.pauseForTimeLimitSuspend() {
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
suspend fun DownloadManagerCore.onNetworkOrPolicyChangedSuspend() {
    refreshDynamicRateLimits()
    refreshSchedulerState()
    enforceNetworkAndDataPolicy()
    com.getter.torrent.TorrentEngineManager.onNetworkOrPolicyChangedSuspend()
}

internal fun DownloadManagerCore.evaluateDataPolicyBlockReason(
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

internal suspend fun DownloadManagerCore.enforceNetworkAndDataPolicy() {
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

private suspend fun DownloadManagerCore.requeueTaskSilently(dao: DownloadDao, task: DownloadTask) {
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

private suspend fun DownloadManagerCore.autoPauseTaskForPolicy(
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
    val pauseEpoch = currentTaskEpoch(id)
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

    // Under queueMutex, like a pause by hand, so a queue pass that is starting this download right now
    // can't write "downloading" over it.
    val dao = downloadDao
    if (dao != null) {
        awaitFirstSave(id)
        queueMutex.withLock {
            val existing = dao.getTaskById(id)
            if (existing == null || existing.status == DownloadStatus.COMPLETED.name || currentTaskEpoch(id) != pauseEpoch) {
                return@withLock
            }
            val safeBytes = max(existing.downloadedBytes, frozenBytes)
            dao.updateTaskStatusAndBytes(
                taskId = id,
                status = DownloadStatus.PAUSED.name,
                downloadedBytes = safeBytes,
                errorCode = null,
                errorMessage = reasonMessage
            )
        }
    }
    if (currentTaskEpoch(id) == pauseEpoch) runtimeOverlays.remove(id)
    notifyServiceStateChanged()
}

internal fun DownloadManagerCore.trackTransferredBytes(taskId: String, deltaBytes: Long) {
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
