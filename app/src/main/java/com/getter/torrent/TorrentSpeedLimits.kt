package com.getter.torrent

import com.getter.core.BandwidthCoordinator
import com.getter.core.FairShareAllocator
import com.getter.core.TorrentShareLimiter
import com.getter.core.TransferPriority
import com.getter.core.UserPreferencesManager
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import org.libtorrent4j.SessionManager
import org.libtorrent4j.TorrentHandle

fun TorrentEngineManager.setTorrentSpeedLimits(infoHash: String, maxDownloadKbps: Int, maxUploadKbps: Int) {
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

fun TorrentEngineManager.setTorrentPriority(infoHashes: Collection<String>, priority: TransferPriority) {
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

internal fun TorrentEngineManager.applyPerTorrentSpeedLimitsToHandle(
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

private fun TorrentEngineManager.combinedDownloadLimitKbps(userKbps: Int, shareKbps: Int): Int = when {
    userKbps > 0 && shareKbps > 0 -> minOf(userKbps, shareKbps)
    userKbps > 0 -> userKbps
    else -> shareKbps.coerceAtLeast(0)
}

internal fun TorrentEngineManager.userDownloadLimitKbps(hash: String): Int =
    liveRuntimeMap[hash]?.maxDownloadKbpsOverride
        ?: latestDbEntities.firstOrNull { it.infoHash == hash }?.maxDownloadKbps
        ?: 0

internal fun TorrentEngineManager.applyTorrentFairShares(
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

private fun TorrentEngineManager.sessionConnectionsLimit(): Int {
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
private fun TorrentEngineManager.applyConnectionLimits(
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

internal fun TorrentEngineManager.reportTorrentDemand(inputs: List<FairShareAllocator.Input>) {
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
