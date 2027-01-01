package com.getter.core.debrid

import com.getter.core.debrid.DebridCalls.Problem
import org.json.JSONArray
import org.json.JSONObject

/** https://docs.alldebrid.com: a torrent is loaded whole, and its files are only listed after that. */
internal class AllDebridTorrents(private val calls: DebridCalls) : DebridTorrents {
    override suspend fun add(magnet: String): DebridTorrentId {
        val added = upload(magnet)
        val id = added.optLong("id").toString()
        if (!added.optBoolean("ready") && status(id).optInt("statusCode") > READY) {
            // It failed some time ago, and adding it again doesn't start it again.
            calls.post("/v4/magnet/restart", "id" to id)
        }
        // AllDebrid doesn't say whether it was there before.
        return DebridTorrentId(id, isNew = false)
    }

    /** Adding a torrent that is there gives the same one. */
    override suspend fun find(magnet: String): String = upload(magnet).optLong("id").toString()

    override suspend fun look(id: String): DebridTorrent {
        val torrent = status(id)
        val name = torrent.optString("filename")
        val size = torrent.optLong("size")
        return when (torrent.optInt("statusCode", -1)) {
            0 -> DebridTorrent.Loading(name, 0)
            1 -> DebridTorrent.Loading(name, if (size > 0) (torrent.optLong("downloaded") * 100 / size).toInt().coerceIn(0, 100) else 0)
            2, 3 -> DebridTorrent.Loading(name, 100)
            READY -> DebridTorrent.Ready(name, files(id))
            7, 14, 15 -> throw calls.failure(Problem.NOBODY_SHARES)
            8 -> throw calls.failure(Problem.TOO_BIG)
            11 -> throw calls.failure(Problem.GONE)
            else -> throw calls.failure(Problem.NOT_LOADED)
        }
    }

    override suspend fun pick(id: String, files: Collection<Int>) = Unit

    override suspend fun takeBack(id: String) = Unit

    private suspend fun upload(magnet: String): JSONObject {
        val answer = calls.post("/v4/magnet/upload", "magnets[]" to magnet) as? JSONObject
        return single(answer)
    }

    private suspend fun status(id: String): JSONObject = single(calls.post("/v4.1/magnet/status", "id" to id) as? JSONObject)

    private fun single(data: JSONObject?): JSONObject {
        val torrent = data?.optJSONArray("magnets")?.optJSONObject(0) ?: data?.optJSONObject("magnets")
            ?: throw calls.failure(Problem.GONE)
        torrent.optJSONObject("error")?.let { throw calls.allDebridFailure(it) }
        return torrent
    }

    private suspend fun files(id: String): List<DebridFile> {
        val list = single(calls.post("/v4/magnet/files", "id[]" to id) as? JSONObject).optJSONArray("files")
        val files = ArrayList<DebridFile>()
        fun read(entries: JSONArray, folder: String) {
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val path = folder + entry.optString("n")
                val inside = entry.optJSONArray("e")
                if (inside != null) {
                    read(inside, "$path/")
                } else {
                    val link = entry.optString("l").ifBlank { null } ?: continue
                    files.add(DebridFile(files.size + 1, path, entry.optLong("s", -1L), link))
                }
            }
        }
        list?.let { read(it, "") }
        return files.ifEmpty { throw calls.failure(Problem.NOT_LOADED) }
    }

    private companion object {
        const val READY = 4
    }
}
