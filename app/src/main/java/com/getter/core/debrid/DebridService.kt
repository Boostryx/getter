package com.getter.core.debrid

import com.getter.core.UserPreferencesManager
import com.getter.torrent.TorrentFileHelper

/** A paid service that loads torrents and files of other sites, and hands them out as direct downloads. */
enum class DebridService(
    val label: String,
    internal var api: String,
    /** The download mode of a card that waits until the service has a torrent. */
    internal val waitMode: String,
    /** The download mode of a file the service hands out. */
    internal val fileMode: String
) {
    REAL_DEBRID("Real-Debrid", "https://api.real-debrid.com/rest/1.0", "DEBRID_WAIT_RD", "DEBRID_FILE_RD"),
    ALL_DEBRID("AllDebrid", "https://api.alldebrid.com", "DEBRID_WAIT_AD", "DEBRID_FILE_AD");

    internal val savedKey: String
        get() = when (this) {
            REAL_DEBRID -> UserPreferencesManager.realDebridApiKey.value
            ALL_DEBRID -> UserPreferencesManager.allDebridApiKey.value
        }.trim()

    companion object {
        internal fun waitingIn(downloadMode: String?): DebridService? = entries.firstOrNull { it.waitMode == downloadMode }

        internal fun ofFile(downloadMode: String?): DebridService? = entries.firstOrNull { it.fileMode == downloadMode }
    }
}

/** A file of a torrent. [link] is where the service hands it out, once it has the torrent. */
data class DebridFile(val id: Int, val path: String, val size: Long, val link: String? = null) {
    val name: String get() = path.trimEnd('/').substringAfterLast('/')
    val folder: String get() = path.trim('/').substringBeforeLast('/', "")
}

/** What a service knows about a torrent. */
sealed interface DebridTorrent {
    val name: String

    /** The service only starts once the files are picked. */
    data class NeedsFiles(override val name: String, val files: List<DebridFile>) : DebridTorrent

    /** The service looks for the list of files ([percent] is null), or loads them. */
    data class Loading(override val name: String, val percent: Int?) : DebridTorrent

    /** [missing] is how many more files the torrent has that the service gives no link for. */
    data class Ready(override val name: String, val files: List<DebridFile>, val missing: Int = 0) : DebridTorrent
}

/** The service says no, with a reason people can read. */
internal class DebridFailure(message: String) : Exception(message)

/** The service can't answer right now. Asking again later helps. */
internal class DebridBusy(message: String) : Exception(message)

/** [id] names the torrent at the service. [isNew] is whether it wasn't there before. */
internal data class DebridTorrentId(val id: String, val isNew: Boolean)

/** Loads torrents with one service. */
internal interface DebridTorrents {
    /** Hands the torrent over, or goes on with the one that is there. */
    suspend fun add(magnet: String): DebridTorrentId

    suspend fun look(id: String): DebridTorrent

    suspend fun pick(id: String, files: Collection<Int>)

    /** Takes back a torrent that was only added to see its files. */
    suspend fun takeBack(id: String)

    companion object {
        fun of(service: DebridService, http: DebridHttp = DebridHttp.Default): DebridTorrents = when (service) {
            DebridService.REAL_DEBRID -> RealDebridTorrents(DebridCalls(service, http))
            DebridService.ALL_DEBRID -> AllDebridTorrents(DebridCalls(service, http))
        }
    }
}

/** The old kind of hash (v1) in a magnet link, which the services use. */
internal fun magnetHash(magnet: String): String? =
    Regex("""xt=urn:btih:[a-zA-Z0-9]+""", RegexOption.IGNORE_CASE).find(magnet)
        ?.let { TorrentFileHelper.extractInfoHashFromMagnet("magnet:?${it.value}") }
