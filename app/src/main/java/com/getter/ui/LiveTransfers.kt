package com.getter.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadTask
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.TorrentTask

/** The download [id] as it is now. Whoever asks is built anew only when this one changes, not with every other one. */
@Composable
internal fun liveDownload(id: String): DownloadTask? {
    val all = DownloadManagerCore.activeDownloads.collectAsStateWithLifecycle()
    val one by remember(id) { derivedStateOf { all.value.firstOrNull { it.id == id } } }
    return one
}

@Composable
internal fun liveTorrent(infoHash: String): TorrentTask? {
    val all = TorrentEngineManager.torrents.collectAsStateWithLifecycle()
    val one by remember(infoHash) { derivedStateOf { all.value.firstOrNull { it.infoHash == infoHash } } }
    return one
}
