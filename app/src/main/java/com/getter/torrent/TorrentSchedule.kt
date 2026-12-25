package com.getter.torrent

import android.content.Context
import com.getter.core.UserPreferencesManager
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

internal fun TorrentEngineManager.isInsideScheduleWindowOrOff(): Boolean {
    if (!UserPreferencesManager.schedulerEnabled.value) return true
    return com.getter.core.DownloadScheduler.isWithinScheduleWindow(
        UserPreferencesManager.schedulerStartMinute.value,
        UserPreferencesManager.schedulerEndMinute.value
    )
}

fun TorrentEngineManager.pauseDownloadingForSchedule() {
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

fun TorrentEngineManager.resumeAfterSchedule() {
    val hashes = readSchedulePausedHashes()
    if (hashes.isEmpty()) return
    writeSchedulePausedHashes(emptySet())
    hashes.forEach { hash ->
        if (findTorrent(hash)?.status == TorrentStatusState.PAUSED) resumeTorrent(hash)
    }
}

fun TorrentEngineManager.scheduleTorrentStart(infoHash: String, triggerEpochMs: Long, context: Context? = null) {
    val hash = infoHash.lowercase(Locale.ROOT)
    val ctx = context?.applicationContext ?: appContext
    writeStartTimes(startTimesCache() + (hash to triggerEpochMs))
    pauseTorrent(hash, notice = "Scheduled for ${com.getter.core.DownloadScheduler.formatScheduledEpoch(triggerEpochMs)}")
    ctx?.let { com.getter.core.DownloadScheduler.scheduleTaskAlarm(it, "$SCHEDULE_ID_PREFIX$hash", triggerEpochMs) }
    rebuildTorrentList()
}

fun TorrentEngineManager.cancelTorrentSchedule(infoHash: String, context: Context? = null) {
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

fun TorrentEngineManager.startScheduledTorrent(infoHash: String) {
    val hash = infoHash.lowercase(Locale.ROOT)
    writeStartTimes(startTimesCache() - hash)
    resumeTorrent(hash, bypassMobilePolicy = false)
}

suspend fun TorrentEngineManager.startScheduledTorrentSuspend(infoHash: String) {
    awaitInitialized()
    val hash = infoHash.lowercase(Locale.ROOT)
    writeStartTimes(startTimesCache() - hash)
    operationMutex.withLock { resumeTorrentLocked(hash, bypassMobilePolicy = false) }
}

fun TorrentEngineManager.checkAndStartScheduledTorrents() {
    val now = System.currentTimeMillis()
    startTimesCache().filter { it.value <= now }.keys.forEach { startScheduledTorrent(it) }
}

fun TorrentEngineManager.rescheduleTorrentAlarms(context: Context) {
    val now = System.currentTimeMillis()
    startTimesCache().filter { it.value > now }.forEach { (hash, at) ->
        com.getter.core.DownloadScheduler.scheduleTaskAlarm(context, "$SCHEDULE_ID_PREFIX$hash", at)
    }
}
