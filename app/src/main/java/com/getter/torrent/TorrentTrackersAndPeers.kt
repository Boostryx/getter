package com.getter.torrent

import com.getter.core.NetworkConnectionFactory
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.libtorrent4j.AnnounceEntry
import org.libtorrent4j.PeerInfo
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.swig.peer_info

private fun TorrentEngineManager.extractTrackersFromMagnet(magnetUri: String?): List<String> {
    if (magnetUri.isNullOrBlank()) return emptyList()
    val query = magnetUri.substringAfter("?", "")
    if (query.isBlank()) return emptyList()
    return query.split("&")
        .filter { it.startsWith("tr=", ignoreCase = true) }
        .mapNotNull { param ->
            val rawVal = param.substringAfter("=")
            runCatching { URLDecoder.decode(rawVal, "UTF-8").trim() }.getOrNull()
                ?.takeIf { it.isNotBlank() }
        }
        .distinct()
}

/**
 * Only plain BitTorrent trackers are used. WebTorrent (wss:// / ws://) trackers make libtorrent open WebRTC
 * connections, and the bundled WebRTC stack (libdatachannel / libjuice) corrupts the native heap and aborts
 * the whole app when several such torrents run together.
 */
private fun TorrentEngineManager.isSupportedTrackerUrl(url: String): Boolean {
    val u = url.trim()
    return u.startsWith("udp://", true) || u.startsWith("http://", true) || u.startsWith("https://", true)
}

internal fun TorrentEngineManager.mergeTrackersList(
    existingTrackers: List<String>,
    magnetUri: String?,
    includePublicFallbacks: Boolean
): List<String> {
    val merged = LinkedHashSet<String>()
    existingTrackers.forEach { tr -> if (isSupportedTrackerUrl(tr)) merged.add(tr.trim()) }
    extractTrackersFromMagnet(magnetUri).forEach { if (isSupportedTrackerUrl(it)) merged.add(it) }
    val shouldInjectPublic = includePublicFallbacks &&
        UserPreferencesManager.torrentAutoInjectPublicTrackers.value
    if (shouldInjectPublic) {
        val publicPool = UserPreferencesManager.torrentPublicTrackers.value
            .ifEmpty { UserPreferencesManager.DEFAULT_PUBLIC_TRACKERS }
        for (tr in publicPool) {
            if (merged.size >= 30) break
            if (isSupportedTrackerUrl(tr)) merged.add(tr.trim())
        }
    }
    return merged.toList()
}

/** Safety net: drops any WebTorrent tracker that still reached a live torrent. */
internal fun TorrentEngineManager.stripWebTorrentTrackers(handle: TorrentHandle) {
    runCatching {
        val current = handle.trackers()
        if (current.any { !isSupportedTrackerUrl(it.url()) }) {
            handle.replaceTrackers(current.filter { isSupportedTrackerUrl(it.url()) })
        }
    }
}

suspend fun TorrentEngineManager.refreshPublicTrackersList(): Result<Int> = withContext(Dispatchers.IO) {
    runCatching {
        var fetched: List<String> = emptyList()
        var lastError: Throwable? = null
        for (feedUrl in PUBLIC_TRACKER_FEED_URLS) {
            val attempt = runCatching {
                val conn = NetworkConnectionFactory.openConnection(feedUrl).apply {
                    connectTimeout = 10_000
                    readTimeout = 12_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Getter/1.0")
                }
                try {
                    if (conn.responseCode !in 200..299) {
                        throw IllegalStateException("HTTP ${conn.responseCode}")
                    }
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                        reader.lineSequence()
                            .map { it.trim() }
                            .filter { line ->
                                line.isNotEmpty() && (
                                    line.startsWith("udp://", true) ||
                                        line.startsWith("http://", true) ||
                                        line.startsWith("https://", true)
                                    )
                            }
                            .distinct()
                            .take(50)
                            .toList()
                    }
                } finally {
                    conn.disconnect()
                }
            }
            if (attempt.isSuccess && attempt.getOrNull().orEmpty().size >= 5) {
                fetched = attempt.getOrNull().orEmpty()
                break
            } else {
                lastError = attempt.exceptionOrNull()
            }
        }

        if (fetched.isEmpty()) {
            throw IllegalStateException(lastError?.message ?: "Unable to fetch public trackers list")
        }

        UserPreferencesManager.setTorrentPublicTrackers(fetched)

        val sm = sessionManager
        if (sm != null && sm.isRunning) {
            val topTrackers = fetched.take(20)
            for (entity in latestDbEntities) {
                val handle = findHandle(sm, entity.infoHash) ?: continue
                val ti = runCatching { handle.torrentFile() }.getOrNull()
                if (ti?.isPrivate() == true) continue
                for (tr in topTrackers) {
                    runCatching { handle.addTracker(AnnounceEntry(tr)) }
                }
                runCatching {
                    handle.forceReannounce()
                    handle.saveResumeData()
                }
            }
        }

        fetched.size
    }
}

fun TorrentEngineManager.getTrackersSnapshot(infoHash: String): List<TorrentTrackerInfo> {
    val hash = infoHash.lowercase(Locale.ROOT)
    val sm = sessionManager ?: return emptyList()
    if (!sm.isRunning) return emptyList()
    val handle = findHandle(sm, hash) ?: return emptyList()
    if (!handle.isValid) return emptyList()

    return runCatching {
        val entries = handle.trackers().orEmpty()
        entries.map { entry ->
            val url = entry.url().orEmpty()
            val tier = entry.tier().toInt()
            val endpoints = runCatching { entry.endpoints().orEmpty() }.getOrDefault(emptyList())

            var isUpdating = false
            var hasSuccess = false
            var bestSeeds = -1
            var bestPeers = -1
            var maxFails = 0
            var lastErrMsg = ""

            for (ep in endpoints) {
                val ih = runCatching { ep.infohashV1()?.swig() }.getOrNull() ?: continue
                val updating = runCatching { ih.getUpdating() }.getOrDefault(false)
                val fails = runCatching { ih.getFails().toInt() }.getOrDefault(0)
                val errCode = runCatching { ih.getLast_error() }.getOrNull()
                val errFailed = errCode != null && runCatching { errCode.failed() }.getOrDefault(false)
                val errText = if (errFailed) runCatching { errCode?.message().orEmpty() }.getOrDefault("") else ""
                val msgText = runCatching { ih.getMessage().orEmpty() }.getOrDefault("")
                val scrapeSeeds = runCatching { ih.getScrape_complete() }.getOrDefault(-1)
                val scrapePeers = runCatching { ih.getScrape_incomplete() }.getOrDefault(-1)
                val startSent = runCatching { ih.getStart_sent() }.getOrDefault(false)

                if (updating) isUpdating = true
                if (scrapeSeeds > bestSeeds) bestSeeds = scrapeSeeds
                if (scrapePeers > bestPeers) bestPeers = scrapePeers
                if (fails > maxFails) maxFails = fails
                if (startSent && !errFailed && fails == 0) hasSuccess = true
                if (lastErrMsg.isBlank()) {
                    lastErrMsg = errText.ifBlank { msgText }
                }
            }

            val status = when {
                isUpdating -> TorrentTrackerStatus.UPDATING
                hasSuccess -> TorrentTrackerStatus.WORKING
                maxFails > 0 || lastErrMsg.isNotBlank() -> TorrentTrackerStatus.ERROR
                else -> TorrentTrackerStatus.IDLE
            }

            TorrentTrackerInfo(
                url = url,
                tier = tier,
                status = status,
                seeds = bestSeeds,
                peers = bestPeers,
                fails = maxFails,
                message = lastErrMsg
            )
        }.sortedWith(
            compareBy<TorrentTrackerInfo> {
                when (it.status) {
                    TorrentTrackerStatus.WORKING -> 0
                    TorrentTrackerStatus.UPDATING -> 1
                    TorrentTrackerStatus.IDLE -> 2
                    TorrentTrackerStatus.ERROR -> 3
                }
            }.thenBy { it.tier }.thenBy { it.url }
        )
    }.getOrDefault(emptyList())
}

fun TorrentEngineManager.forceReannounce(infoHash: String) {
    scope.launch {
        val hash = infoHash.lowercase(Locale.ROOT)
        val sm = sessionManager ?: return@launch
        if (!sm.isRunning) return@launch
        val handle = findHandle(sm, hash) ?: return@launch
        if (handle.isValid) {
            runCatching {
                handle.forceReannounce()
                handle.forceDHTAnnounce()
            }
        }
    }
}

fun TorrentEngineManager.addCustomTrackers(infoHash: String, rawTrackersText: String): Int {
    val hash = infoHash.lowercase(Locale.ROOT)
    val urls = rawTrackersText
        .split('\n', '\r', ' ', '\t', ',')
        .map { it.trim() }
        .filter {
            it.startsWith("udp://", true) ||
                it.startsWith("http://", true) ||
                it.startsWith("https://", true)
        }
        .distinct()
    if (urls.isEmpty()) return 0

    scope.launch {
        val sm = sessionManager
        if (sm != null && sm.isRunning) {
            val handle = findHandle(sm, hash)
            if (handle != null && handle.isValid) {
                urls.forEach { url ->
                    runCatching { handle.addTracker(AnnounceEntry(url)) }
                }
                runCatching {
                    handle.forceReannounce()
                    handle.saveResumeData()
                }
            }
        }

        val dao = torrentDao ?: return@launch
        val entity = dao.getTorrentByHash(hash) ?: return@launch
        val existingMagnet = entity.magnetUri
        if (!existingMagnet.isNullOrBlank()) {
            val existingSet = extractTrackersFromMagnet(existingMagnet).toSet()
            val extra = urls.filter { it !in existingSet }
            if (extra.isNotEmpty()) {
                val appended = buildString {
                    append(existingMagnet)
                    extra.forEach { tr ->
                        append("&tr=")
                        append(runCatching { URLEncoder.encode(tr, "UTF-8") }.getOrDefault(tr))
                    }
                }
                dao.upsertTorrent(entity.copy(magnetUri = appended, updatedAt = System.currentTimeMillis()))
            }
        }
    }

    return urls.size
}

fun TorrentEngineManager.getPeersSnapshot(infoHash: String): List<TorrentPeerInfo> {
    val hash = infoHash.lowercase(Locale.ROOT)
    val sm = sessionManager ?: return emptyList()
    if (!sm.isRunning) return emptyList()
    val handle = findHandle(sm, hash) ?: return emptyList()
    if (!handle.isValid) return emptyList()

    return runCatching {
        val rawPeers: List<PeerInfo> = handle.peerInfo().orEmpty()
        val encMask = peer_info.rc4_encrypted.to_int() or peer_info.plaintext_encrypted.to_int()
        val utpMask = peer_info.utp_socket.to_int()
        val seedMask = peer_info.seed.to_int()

        val showCountries = UserPreferencesManager.torrentPeerCountries.value
        val ipsToResolve = mutableListOf<String>()
        val result = rawPeers.map { p ->
            val fullIp = p.ip().orEmpty()
            val cleanIp = TorrentFileHelper.peerAddress(fullIp)
            val cachedCountry = resolveCachedOrLanCountry(cleanIp).takeIf { showCountries || it == "LAN" }.orEmpty()
            if (showCountries && cachedCountry.isEmpty() && cleanIp.isNotBlank()) {
                ipsToResolve.add(cleanIp)
            }
            val flags = p.flags()
            TorrentPeerInfo(
                ip = fullIp.ifBlank { cleanIp },
                client = p.client()?.takeIf { it.isNotBlank() } ?: "Unknown client",
                countryCode = cachedCountry,
                isEncrypted = (flags and encMask) != 0,
                isUtp = (flags and utpMask) != 0,
                isSeed = (flags and seedMask) != 0,
                progressPercent = (p.progress() * 100f).toInt().coerceIn(0, 100),
                downloadSpeedBps = p.downSpeed().toLong().coerceAtLeast(0L),
                uploadSpeedBps = p.upSpeed().toLong().coerceAtLeast(0L),
                totalDownloadedBytes = p.totalDownload().coerceAtLeast(0L),
                totalUploadedBytes = p.totalUpload().coerceAtLeast(0L)
            )
        }.sortedWith(
            compareByDescending<TorrentPeerInfo> { it.downloadSpeedBps }
                .thenByDescending { it.uploadSpeedBps }
                .thenByDescending { it.progressPercent }
        )

        if (ipsToResolve.isNotEmpty()) {
            scheduleGeoIpLookup(ipsToResolve)
        }
        result
    }.getOrDefault(emptyList())
}

private fun TorrentEngineManager.resolveCachedOrLanCountry(ip: String): String {
    if (ip.isBlank()) return ""
    peerCountryCache[ip]?.let { return it }
    val isLan = ip.startsWith("10.") ||
        ip.startsWith("192.168.") ||
        ip.startsWith("127.") ||
        ip == "::1" ||
        ip.startsWith("fe80:", true) ||
        ip.startsWith("fc", true) ||
        ip.startsWith("fd", true) ||
        (ip.startsWith("172.") && ip.split('.').getOrNull(1)?.toIntOrNull() in 16..31)
    if (isLan) {
        peerCountryCache[ip] = "LAN"
        return "LAN"
    }
    return ""
}

private fun TorrentEngineManager.scheduleGeoIpLookup(ips: List<String>) {
    val fresh = ips.distinct().filter { ip ->
        !peerCountryCache.containsKey(ip) && pendingGeoIpSet.add(ip)
    }.take(40)
    if (fresh.isEmpty()) return
    // The free lookup service only speaks plain HTTP. With a proxy set the user wants their
    // traffic hidden, so don't send the peer list anywhere; flags just stay blank.
    if (NetworkConnectionFactory.buildConfiguredProxy() != java.net.Proxy.NO_PROXY) {
        fresh.forEach { pendingGeoIpSet.remove(it) }
        return
    }

    scope.launch {
        try {
            val body = JSONArray(fresh).toString()
            val conn = NetworkConnectionFactory.openConnection("http://ip-api.com/batch?fields=query,countryCode").apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode in 200..299) {
                    val respText = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val arr = JSONArray(respText)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val q = obj.optString("query")
                        val cc = obj.optString("countryCode")
                        if (q.isNotBlank() && cc.length == 2) {
                            if (peerCountryCache.size >= MAX_PEER_GEO_CACHE) {
                                peerCountryCache.clear()
                            }
                            peerCountryCache[q] = cc.uppercase(Locale.ROOT)
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
        } catch (_: Throwable) {
        } finally {
            fresh.forEach { pendingGeoIpSet.remove(it) }
        }
    }
}
