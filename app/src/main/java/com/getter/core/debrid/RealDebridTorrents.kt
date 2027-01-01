package com.getter.core.debrid

import com.getter.core.debrid.DebridCalls.Problem
import org.json.JSONArray
import org.json.JSONObject

/** https://api.real-debrid.com: a torrent is added, its files are picked, and once it is loaded every file has a link. */
internal class RealDebridTorrents(private val calls: DebridCalls) : DebridTorrents {
    override suspend fun add(magnet: String): DebridTorrentId {
        val known = torrentsLike(magnet)
        known.firstOrNull { it.status in IN_PROGRESS }?.let { return DebridTorrentId(it.id, isNew = false) }
        // Files can only be picked once, so one that was loaded in part doesn't help here.
        known.firstOrNull { it.status == DOWNLOADED }?.let { if (hasAllFiles(it.id)) return DebridTorrentId(it.id, isNew = false) }
        val added = try {
            calls.post("/torrents/addMagnet", "magnet" to magnet) as? JSONObject
        } catch (e: AlreadyThere) {
            return DebridTorrentId(known.firstOrNull()?.id ?: throw calls.failure(Problem.NOT_LOADED), isNew = false)
        }
        return DebridTorrentId(added?.optString("id")?.ifBlank { null } ?: throw calls.failure(Problem.NOT_LOADED), isNew = true)
    }

    override suspend fun look(id: String): DebridTorrent {
        val torrent = calls.get("/torrents/info/$id") as? JSONObject ?: throw calls.failure(Problem.GONE)
        val name = torrent.optString("original_filename").ifBlank { torrent.optString("filename") }
        return when (val status = torrent.optString("status")) {
            "waiting_files_selection" -> DebridTorrent.NeedsFiles(name, files(torrent))
            DOWNLOADED -> DebridTorrent.Ready(name, filesWithLinks(torrent, name))
            "magnet_conversion" -> DebridTorrent.Loading(name, null)
            "magnet_error" -> throw calls.failure(Problem.BAD_LINK)
            "dead" -> throw calls.failure(Problem.NOBODY_SHARES)
            "virus" -> throw calls.failure(Problem.BLOCKED)
            "error" -> throw calls.failure(Problem.NOT_LOADED)
            // It stays at 100 percent while the files are packed and moved.
            else -> DebridTorrent.Loading(name, if (status == "queued") 0 else torrent.optInt("progress"))
        }
    }

    override suspend fun pick(id: String, files: Collection<Int>) {
        calls.post("/torrents/selectFiles/$id", "files" to files.sorted().joinToString(","))
    }

    override suspend fun takeBack(id: String) {
        calls.delete("/torrents/delete/$id")
    }

    private class Known(val id: String, val status: String)

    /** Newest first. */
    private suspend fun torrentsLike(magnet: String): List<Known> {
        val hash = magnetHash(magnet) ?: throw calls.failure(Problem.BAD_LINK)
        val all = LinkedHashMap<String, JSONObject>()
        for (page in 1..MOST_PAGES) {
            val list = calls.get("/torrents?limit=$PAGE_SIZE&page=$page") as? JSONArray ?: break
            val before = all.size
            for (i in 0 until list.length()) list.optJSONObject(i)?.let { all[it.optString("id")] = it }
            if (list.length() < PAGE_SIZE || all.size == before) break
        }
        return all.values
            .filter { it.optString("hash").equals(hash, ignoreCase = true) }
            .sortedByDescending { it.optString("added") }
            .map { Known(it.optString("id"), it.optString("status")) }
    }

    private suspend fun hasAllFiles(id: String): Boolean {
        val files = (calls.get("/torrents/info/$id") as? JSONObject)?.optJSONArray("files") ?: return false
        return (0 until files.length()).all { files.getJSONObject(it).optInt("selected") == 1 }
    }

    private fun files(torrent: JSONObject, pickedOnly: Boolean = false): List<DebridFile> {
        val list = torrent.optJSONArray("files") ?: return emptyList()
        return (0 until list.length()).map { list.getJSONObject(it) }
            .filter { !pickedOnly || it.optInt("selected") == 1 }
            .map { DebridFile(it.optInt("id"), it.optString("path").trimStart('/'), it.optLong("bytes")) }
    }

    private fun filesWithLinks(torrent: JSONObject, name: String): List<DebridFile> {
        val links = torrent.optJSONArray("links")?.let { list -> (0 until list.length()).map { list.getString(it) } }.orEmpty()
        if (links.isEmpty()) throw calls.failure(Problem.NOT_LOADED)
        val picked = files(torrent, pickedOnly = true)
        if (picked.size == links.size) return picked.zip(links) { file, link -> file.copy(link = link) }
        // Packed into archives: their names are only known once they are unlocked.
        return links.mapIndexed { i, link -> DebridFile(i + 1, if (links.size == 1) name else "$name ${i + 1}", -1L, link) }
    }

    private companion object {
        const val DOWNLOADED = "downloaded"
        const val PAGE_SIZE = 1000
        const val MOST_PAGES = 20
        val IN_PROGRESS = setOf("magnet_conversion", "waiting_files_selection", "queued", "downloading", "compressing", "uploading")
    }
}
