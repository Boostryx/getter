package com.getter.torrent

import android.content.Context
import com.getter.core.BandwidthCoordinator
import com.getter.core.DownloadManagerCore
import com.getter.core.NetworkMonitor
import com.getter.core.ProxyType
import com.getter.core.TorrentEncryptionMode
import com.getter.core.UserPreferencesManager
import com.getter.core.effectiveGlobalSpeedLimitKbps
import kotlinx.coroutines.launch
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.swig.settings_pack

internal enum class DeviceClass { LOW, MID, HIGH }

internal data class TransferTuning(
    val onCellular: Boolean,
    val streaming: Boolean,
    val capCellularUpload: Boolean,
    val downloadLimitKbps: Int,
    val maxActiveDownloads: Int
)

internal fun TorrentEngineManager.currentTransferTuning(): TransferTuning {
    val snap = NetworkMonitor.networkState.value
    val onCellular = snap.isConnected && snap.isCellular && !snap.isWifi && !snap.isEthernet
    val streaming = activeStreamPieceByHash.isNotEmpty()
    val downloading = _torrents.value.any {
        it.status == TorrentStatusState.DOWNLOADING || it.status == TorrentStatusState.FETCHING_METADATA
    }
    val capUpload = onCellular && snap.isMetered && downloading &&
        !UserPreferencesManager.isInFreeNightDataWindow()
    val torrentCapKbps = UserPreferencesManager.torrentMaxDownloadKbps.value.coerceAtLeast(0)
    val globalKbps = runCatching { DownloadManagerCore.effectiveGlobalSpeedLimitKbps() }.getOrDefault(0)
    val directActive = runCatching { DownloadManagerCore.hasActiveDirectDownloads() }.getOrDefault(false)
    val sharedGlobalKbps = BandwidthCoordinator.torrentLimitKbps(globalKbps, directActive)
    val dlLimit = listOf(torrentCapKbps, sharedGlobalKbps).filter { it > 0 }.minOrNull() ?: 0
    return TransferTuning(
        onCellular = onCellular,
        streaming = streaming,
        capCellularUpload = capUpload,
        downloadLimitKbps = dlLimit,
        maxActiveDownloads = UserPreferencesManager.maxConcurrentDownloads.value.coerceIn(1, 6)
    )
}

private fun TorrentEngineManager.cellularUploadCapBytesPerSec(): Int {
    val upKbps = runCatching {
        val cm = appContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        cm?.getNetworkCapabilities(cm.activeNetwork)?.linkUpstreamBandwidthKbps ?: 0
    }.getOrDefault(0)
    if (upKbps <= 0) return 128 * 1024
    val halfUplinkBytes = upKbps.toLong() * 1000L / 8L / 2L
    return halfUplinkBytes.coerceIn(64L * 1024L, 2L * 1024L * 1024L).toInt()
}

internal fun TorrentEngineManager.buildSettingsPack(isInitialStart: Boolean = true): SettingsPack {
    val batterySaver = UserPreferencesManager.batterySaverEnabled.value
    val dlKbps = UserPreferencesManager.torrentMaxDownloadKbps.value
    val ulKbps = UserPreferencesManager.torrentMaxUploadKbps.value
    val dhtEnabled = UserPreferencesManager.torrentEnableDht.value
    val lsdEnabled = UserPreferencesManager.torrentEnableLsd.value
    val encMode = UserPreferencesManager.torrentEncryptionMode.value

    val sp = if (isInitialStart) SettingsPack.defaultSettings() else SettingsPack()
    if (isInitialStart) {
        sp.listenInterfaces("0.0.0.0:0,[::]:0")
        sp.setDhtBootstrapNodes(DHT_BOOTSTRAP_NODES)
    } else if (dhtEnabled) {
        sp.setDhtBootstrapNodes(DHT_BOOTSTRAP_NODES)
    }
    sp.downloadRateLimit(if (dlKbps > 0) dlKbps * 1024 else 0)
    sp.uploadRateLimit(if (ulKbps > 0) ulKbps * 1024 else 0)
    // With a proxy set, don't open router ports or announce on the LAN: both reveal this device directly.
    val behindProxy = UserPreferencesManager.proxyType.value != ProxyType.DIRECT &&
        UserPreferencesManager.proxyHost.value.isNotBlank()
    sp.setEnableDht(dhtEnabled)
    sp.setEnableLsd(lsdEnabled && !behindProxy)

    sp.setBoolean(settings_pack.bool_types.validate_https_trackers.swigValue(), false)
    sp.setBoolean(settings_pack.bool_types.announce_to_all_trackers.swigValue(), true)
    sp.setBoolean(settings_pack.bool_types.announce_to_all_tiers.swigValue(), true)
    sp.setBoolean(settings_pack.bool_types.allow_multiple_connections_per_ip.swigValue(), true)
    sp.setBoolean(settings_pack.bool_types.enable_ip_notifier.swigValue(), false)
    sp.setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), !behindProxy)
    sp.setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), !behindProxy)
    sp.setBoolean(settings_pack.bool_types.enable_incoming_utp.swigValue(), true)
    sp.setBoolean(settings_pack.bool_types.enable_outgoing_utp.swigValue(), true)
    sp.setBoolean(settings_pack.bool_types.enable_incoming_tcp.swigValue(), true)
    sp.setBoolean(settings_pack.bool_types.enable_outgoing_tcp.swigValue(), true)

    sp.setInteger(
        settings_pack.int_types.mixed_mode_algorithm.swigValue(),
        settings_pack.bandwidth_mixed_algo_t.prefer_tcp.swigValue()
    )

    val encSwig = when (encMode) {
        TorrentEncryptionMode.FORCED -> settings_pack.enc_policy.pe_forced.swigValue()
        TorrentEncryptionMode.PREFERRED -> settings_pack.enc_policy.pe_enabled.swigValue()
        TorrentEncryptionMode.DISABLED -> settings_pack.enc_policy.pe_disabled.swigValue()
    }
    sp.setInteger(settings_pack.int_types.in_enc_policy.swigValue(), encSwig)
    sp.setInteger(settings_pack.int_types.out_enc_policy.swigValue(), encSwig)
    sp.setInteger(
        settings_pack.int_types.allowed_enc_level.swigValue(),
        settings_pack.enc_level.pe_both.swigValue()
    )
    sp.setBoolean(
        settings_pack.bool_types.prefer_rc4.swigValue(),
        encMode != TorrentEncryptionMode.DISABLED
    )

    val tuning = currentTransferTuning()
    appliedTransferTuning = tuning
    sp.downloadRateLimit(if (tuning.downloadLimitKbps > 0) tuning.downloadLimitKbps * 1024 else 0)

    sp.setInteger(settings_pack.int_types.auto_manage_interval.swigValue(), 5)
    // Under a rate limit blocks queue behind the limiter, so short timeouts snub good peers and
    // re-request blocks that were on their way.
    sp.setInteger(settings_pack.int_types.request_timeout.swigValue(), if (tuning.onCellular) 30 else 20)
    sp.setInteger(settings_pack.int_types.piece_timeout.swigValue(), if (tuning.onCellular) 20 else 15)
    sp.setInteger(settings_pack.int_types.whole_pieces_threshold.swigValue(), 3)
    sp.setInteger(
        settings_pack.int_types.request_queue_time.swigValue(),
        when {
            tuning.streaming -> 1
            tuning.onCellular -> 3
            else -> 2
        }
    )
    sp.setBoolean(settings_pack.bool_types.strict_end_game_mode.swigValue(), true)

    val isPriorityMode = UserPreferencesManager.bandwidthPriorityMode.value
    if (batterySaver && !isPriorityMode) {
        sp.connectionsLimit(60)
        sp.activeDownloads(minOf(2, tuning.maxActiveDownloads))
        sp.activeSeeds(1)
        sp.activeLimit(5)
        sp.tickInterval(1000)
        sp.inactivityTimeout(300)
        sp.maxQueuedDiskBytes(2 * 1024 * 1024)
        sp.setInteger(settings_pack.int_types.connection_speed.swigValue(), 20)
        sp.setInteger(settings_pack.int_types.torrent_connect_boost.swigValue(), 20)
        sp.setInteger(settings_pack.int_types.max_out_request_queue.swigValue(), 64)
        sp.setInteger(settings_pack.int_types.aio_threads.swigValue(), 2)
    } else if (isPriorityMode) {
        val maxConc = UserPreferencesManager.maxConcurrentDownloads.value.coerceIn(1, 8)
        val activeDl = maxOf(maxConc, 6)
        sp.connectionsLimit(400)
        sp.activeDownloads(activeDl)
        sp.activeSeeds(2)
        sp.activeLimit(12)
        sp.tickInterval(200)
        sp.inactivityTimeout(30)
        sp.maxQueuedDiskBytes(16 * 1024 * 1024)
        sp.setInteger(settings_pack.int_types.connection_speed.swigValue(), 100)
        sp.setInteger(settings_pack.int_types.torrent_connect_boost.swigValue(), 80)
        sp.setInteger(settings_pack.int_types.max_out_request_queue.swigValue(), 128)
        sp.setInteger(settings_pack.int_types.unchoke_slots_limit.swigValue(), 64)
        sp.setInteger(settings_pack.int_types.aio_threads.swigValue(), 4)
    } else {
        val activeDl = tuning.maxActiveDownloads
        sp.connectionsLimit(180)
        sp.activeDownloads(activeDl)
        sp.activeSeeds(4)
        sp.activeLimit(maxOf(activeDl + 6, 10))
        sp.tickInterval(250)
        sp.inactivityTimeout(600)
        sp.maxQueuedDiskBytes(8 * 1024 * 1024)
        sp.setInteger(settings_pack.int_types.connection_speed.swigValue(), 40)
        sp.setInteger(settings_pack.int_types.torrent_connect_boost.swigValue(), 40)
        sp.setInteger(settings_pack.int_types.max_out_request_queue.swigValue(), 64)
        sp.setInteger(settings_pack.int_types.unchoke_slots_limit.swigValue(), (4 * activeDl).coerceIn(8, 24))
        sp.setInteger(settings_pack.int_types.aio_threads.swigValue(), 4)
    }

    if (!batterySaver || isPriorityMode) {
        sp.setInteger(
            settings_pack.int_types.max_out_request_queue.swigValue(),
            if (deviceClass == DeviceClass.LOW) 250 else 500
        )
        if (deviceClass == DeviceClass.HIGH) {
            sp.maxQueuedDiskBytes(if (isPriorityMode) 48 * 1024 * 1024 else 32 * 1024 * 1024)
        }
        sp.setBoolean(settings_pack.bool_types.piece_extent_affinity.swigValue(), true)
    }

    if (ulKbps <= 0 && tuning.capCellularUpload) {
        sp.uploadRateLimit(cellularUploadCapBytesPerSec())
    }

    val proxyType = UserPreferencesManager.proxyType.value
    val proxyHost = UserPreferencesManager.proxyHost.value
    val proxyPort = UserPreferencesManager.proxyPort.value
    val proxyUser = UserPreferencesManager.proxyUsername.value
    val proxyPass = UserPreferencesManager.proxyPassword.value
    if (proxyType != ProxyType.DIRECT && proxyHost.isNotBlank()) {
        val hasAuth = proxyUser.isNotBlank()
        val pType = when (proxyType) {
            ProxyType.HTTP -> if (hasAuth) settings_pack.proxy_type_t.http_pw else settings_pack.proxy_type_t.http
            ProxyType.SOCKS5 -> if (hasAuth) settings_pack.proxy_type_t.socks5_pw else settings_pack.proxy_type_t.socks5
            ProxyType.DIRECT -> settings_pack.proxy_type_t.none
        }
        sp.setInteger(settings_pack.int_types.proxy_type.swigValue(), pType.swigValue())
        sp.setString(settings_pack.string_types.proxy_hostname.swigValue(), proxyHost)
        sp.setInteger(settings_pack.int_types.proxy_port.swigValue(), proxyPort)
        if (hasAuth) {
            sp.setString(settings_pack.string_types.proxy_username.swigValue(), proxyUser)
            sp.setString(settings_pack.string_types.proxy_password.swigValue(), proxyPass)
        }
        sp.setBoolean(settings_pack.bool_types.proxy_hostnames.swigValue(), true)
        sp.setBoolean(settings_pack.bool_types.proxy_peer_connections.swigValue(), true)
        sp.setBoolean(settings_pack.bool_types.proxy_tracker_connections.swigValue(), true)
    } else {
        sp.setInteger(
            settings_pack.int_types.proxy_type.swigValue(),
            settings_pack.proxy_type_t.none.swigValue()
        )
    }

    return sp
}

fun TorrentEngineManager.applyEngineSettings() {
    scope.launch {
        applyEngineSettingsSuspend()
    }
}

internal suspend fun TorrentEngineManager.applyEngineSettingsSuspend() {
    run {
        val sm = sessionManager
        if (sm != null && sm.isRunning) {
            runCatching {
                sm.applySettings(buildSettingsPack(isInitialStart = false))
                val pexEnabled = UserPreferencesManager.torrentEnablePex.value
                for (entity in latestDbEntities) {
                    val handle = findHandle(sm, entity.infoHash) ?: continue
                    if (pexEnabled) {
                        handle.unsetFlags(TorrentFlags.DISABLE_PEX)
                    } else {
                        handle.setFlags(TorrentFlags.DISABLE_PEX)
                    }
                }
            }
        }
        enforceNetworkAndSeedingPolicies()
    }
}
