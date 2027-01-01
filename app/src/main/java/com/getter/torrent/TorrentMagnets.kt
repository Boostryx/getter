package com.getter.torrent

import android.util.Log
import java.net.URLEncoder
import org.libtorrent4j.TorrentInfo

/** A magnet link for [preview] that other services can use, or null if it has none. Private torrents must stay with their own tracker. */
internal fun magnetForOthers(preview: TorrentMetadataPreview): String? {
    val bytes = preview.torrentBytes ?: return preview.magnetUri
    return try {
        val info = TorrentInfo.bdecode(bytes)
        when {
            info.isPrivate -> null
            preview.magnetUri != null -> preview.magnetUri
            !info.infoHashes().hasV1() -> null
            else -> magnetOf(info.infoHashes().v1.toHex(), preview.name, trackersIn(bytes))
        }
    } catch (e: RuntimeException) {
        Log.w("GetterTorrent", "No magnet link for a torrent file", e)
        null
    }
}

internal fun magnetOf(hash: String, name: String, trackers: List<String>): String {
    fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    return "magnet:?xt=urn:btih:$hash&dn=${encode(name)}" + trackers.joinToString("") { "&tr=" + encode(it) }
}

/** The trackers in a .torrent file. They are at its start, before the comment and the list of files. */
internal fun trackersIn(torrentFile: ByteArray): List<String> {
    val text = String(torrentFile, Charsets.ISO_8859_1)
    val end = listOf("7:comment", "10:created by", "13:creation date", "8:encoding", "4:infod").map { text.indexOf(it) }.filter { it >= 0 }.minOrNull()
    val start = text.substring(0, end ?: return emptyList())
    return Regex("""(\d{1,3}):(?=(?:udp|http|https|wss)://)""").findAll(start).mapNotNull { match ->
        val from = match.range.last + 1
        start.substring(from, minOf(from + match.groupValues[1].toInt(), start.length))
    }.distinct().take(20).toList()
}
