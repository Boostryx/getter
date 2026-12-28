package com.getter.torrent

import com.getter.core.NetworkMonitor
import com.getter.core.UserPreferencesManager
import com.getter.data.TorrentTaskEntity
import kotlinx.coroutines.launch
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle

fun TorrentEngineManager.onNetworkOrPolicyChanged() {
    scope.launch {
        applyEngineSettings()
        enforceNetworkAndSeedingPolicies()
    }
}

/** [onNetworkOrPolicyChanged] for callers that must wait, such as a broadcast receiver. */
suspend fun TorrentEngineManager.onNetworkOrPolicyChangedSuspend() {
    awaitInitialized()
    applyEngineSettingsSuspend()
    awaitPendingOperations(5_000L)
}

internal suspend fun TorrentEngineManager.enforceSeedingRuleForHandle(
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

private fun TorrentEngineManager.evaluateDownloadDataPolicyBlock(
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

internal fun TorrentEngineManager.evaluateTorrentPolicyBlock(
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

internal suspend fun TorrentEngineManager.enforceNetworkAndSeedingPolicies() {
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
        } else if (task.status == TorrentStatusState.COMPLETED) {
            // Seeding that stopped on mobile data counts as completed, not as paused.
            val mayUpload = snap.isConnected && (snap.isWifi || snap.isEthernet ||
                !UserPreferencesManager.torrentStopSeedingOnMobileData.value ||
                UserPreferencesManager.isInFreeNightDataWindow())
            if (mayUpload && dataBlock == null && autoPausedReasons[task.infoHash] == TorrentAutoPauseReason.MOBILE_SEEDING) {
                resumeTorrent(task.infoHash)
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
