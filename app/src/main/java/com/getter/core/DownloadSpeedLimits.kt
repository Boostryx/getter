package com.getter.core

import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

fun DownloadManagerCore.effectiveGlobalSpeedLimitKbps(): Int {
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

fun DownloadManagerCore.refreshDynamicRateLimits() {
    val effectiveKbps = effectiveGlobalSpeedLimitKbps()
    val torrentsActive = effectiveKbps > 0 &&
        runCatching { com.getter.torrent.TorrentEngineManager.hasActiveTorrentDownloads() }.getOrDefault(false)
    val target = BandwidthCoordinator.directLimitKbps(effectiveKbps, torrentsActive)
    val current = globalTokenBucket.getRateKbps()
    if (BandwidthCoordinator.shouldApplyLimit(current, target)) {
        globalTokenBucket.setRateKbps(target, keepPacing = current > 0)
    }
}

fun DownloadManagerCore.setTaskSpeedLimit(taskId: String, kbps: Int) {
    val sanitized = kbps.coerceAtLeast(0)
    updateInMemoryTask(taskId) { it.copy(speedLimitKbps = sanitized) }
    setUserTaskLimit(taskId, sanitized)
    scope.launch {
        awaitFirstSave(taskId)
        downloadDao?.updateTaskSpeedLimit(taskId, sanitized, System.currentTimeMillis())
    }
}

internal fun DownloadManagerCore.setUserTaskLimit(taskId: String, kbps: Int) {
    val sanitized = kbps.coerceAtLeast(0)
    if (sanitized > 0) userTaskLimitKbps[taskId] = sanitized else userTaskLimitKbps.remove(taskId)
    applyTaskBucketRate(taskId, keepPacing = false)
}

private fun DownloadManagerCore.applyTaskBucketRate(taskId: String, keepPacing: Boolean) {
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

internal suspend fun DownloadManagerCore.runFairShareLoop() {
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
private fun DownloadManagerCore.reconnectIfStalled(task: DownloadTask, totalBytes: Long) {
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

private fun DownloadManagerCore.fairShareTick(lastBytes: HashMap<String, Long>, elapsedNanos: Long) {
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
