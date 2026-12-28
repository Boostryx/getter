package com.getter.torrent

import java.util.concurrent.ConcurrentHashMap
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.swig.torrent_info

/**
 * The names, sizes and pieces of the torrents in the session, as copies of our own.
 *
 * What TorrentHandle.torrentFile() gives points into the library's memory, which is freed when the torrent
 * is removed. Reading it while another thread removes the torrent crashed the app. So it is only used here,
 * to make the copy, and never while a torrent is being removed.
 */
internal object TorrentInfoCopies {
    private val copies = ConcurrentHashMap<String, TorrentInfo>()
    private val lock = Any()

    /** Null as long as a magnet link hasn't got its details, and for a torrent that isn't in the session. */
    fun of(hash: String): TorrentInfo? {
        copies[hash]?.let { return it }
        return synchronized(lock) {
            copies[hash] ?: runCatching {
                // Looked up here and not passed in: a handle from before can belong to a torrent on its way out.
                val session = TorrentEngineManager.sessionManager?.takeIf { it.isRunning }
                val handle = session?.let { TorrentEngineManager.findHandle(it, hash) }
                handle?.torrentFile()?.takeIf { it.isValid }?.let { TorrentInfo(torrent_info(it.swig())) }
            }.getOrNull()?.also { copies[hash] = it }
        }
    }

    /** Every removal of a torrent from the session goes through here. */
    fun <T> whileRemoving(hash: String, remove: () -> T): T = synchronized(lock) {
        copies.remove(hash)
        remove()
    }
}
