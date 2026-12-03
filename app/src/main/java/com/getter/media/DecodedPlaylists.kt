package com.getter.media

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * HLS playlists as the page's player decoded them. Some sites serve their playlists encrypted or scrambled
 * and decode them in the page before hls.js reads them, so fetching the playlist URL gives text that isn't
 * a playlist. media_sniffer.js reports the decoded text, and [MediaHttp.fetchText] uses it whenever the
 * server's copy is unreadable (or can't be fetched). Copies are kept on disk for a week, so a download that
 * resumes after the app restarts still finds them.
 */
object DecodedPlaylists {
    private const val MAX_MEMORY_ENTRIES = 64
    private const val MAX_TEXT_CHARS = 4 * 1024 * 1024
    private const val KEEP_MS = 7L * 24 * 60 * 60 * 1000

    private val memory = object : LinkedHashMap<String, String>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }

    @Volatile
    private var dir: File? = null

    fun init(context: Context) {
        if (dir != null) return
        synchronized(this) {
            if (dir != null) return
            val d = File(context.applicationContext.filesDir, "media_playlists")
            dir = d
            Thread({ prune(d) }, "playlist-prune").apply { isDaemon = true }.start()
        }
    }

    fun put(url: String, text: String) {
        if (!url.startsWith("http", true) || text.length > MAX_TEXT_CHARS || !HlsParser.isPlaylist(text)) return
        val key = keyOf(url)
        synchronized(memory) {
            if (memory[key] == text) return
            memory[key] = text
        }
        val d = dir ?: return
        runCatching {
            d.mkdirs()
            val tmp = File(d, "$key.tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(File(d, "$key.m3u8"))) {
                File(d, "$key.m3u8").writeText(text)
                tmp.delete()
            }
        }
    }

    fun get(url: String): String? {
        if (url.isBlank()) return null
        val key = keyOf(url)
        synchronized(memory) { memory[key] }?.let { return it }
        val file = dir?.let { File(it, "$key.m3u8") } ?: return null
        val text = runCatching { if (file.isFile) file.readText() else null }.getOrNull() ?: return null
        if (!HlsParser.isPlaylist(text)) return null
        synchronized(memory) { memory[key] = text }
        return text
    }

    private fun keyOf(url: String): String {
        val normalized = url.trim().substringBefore('#')
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { String.format(Locale.ROOT, "%02x", it) }.take(40)
    }

    private fun prune(d: File) {
        val cutoff = System.currentTimeMillis() - KEEP_MS
        runCatching { d.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() } }
    }
}
