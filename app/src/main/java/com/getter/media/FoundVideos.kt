package com.getter.media

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.json.JSONObject

/**
 * The answers of the video tools, which take ten seconds and more, so the same page isn't read again each time.
 * An answer is kept as long as the addresses in it work. Nothing from Incognito tabs comes here.
 */
internal class FoundVideos(private val folder: () -> File?) {
    class Answer(val savedAt: Long, val validUntil: Long, val toolsVersion: String, val signIns: Set<String>, private val packed: ByteArray) {
        /** The network on which the addresses were last seen working. Many sites tie them to it. */
        @Volatile
        var network: String? = null

        fun text(): String = GZIPInputStream(ByteArrayInputStream(packed)).use { it.readBytes() }.toString(Charsets.UTF_8)

        internal fun write(to: File) = DataOutputStream(to.outputStream().buffered()).use { out ->
            out.writeInt(FORMAT)
            out.writeLong(savedAt)
            out.writeLong(validUntil)
            out.writeUTF(toolsVersion)
            out.writeUTF(signIns.joinToString("\n"))
            out.writeInt(packed.size)
            out.write(packed)
        }
    }

    private val memory = object : LinkedHashMap<String, Answer>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Answer>?) = size > MOST_IN_MEMORY
    }

    /** Null when there is none that is still good for someone who is [signed in][signIns] like this. */
    fun get(key: String, signIns: Set<String>, toolsVersion: String?, now: Long = System.currentTimeMillis()): Answer? {
        val answer = synchronized(memory) { memory[key] } ?: fileOf(key)?.takeIf { it.isFile }?.let { file ->
            runCatching { read(file) }.getOrNull()?.also { synchronized(memory) { memory[key] = it } }
        } ?: return null
        val isGood = now in answer.savedAt..answer.validUntil &&
            // Signed in since then: the site may offer more.
            answer.signIns.containsAll(signIns) &&
            (toolsVersion == null || answer.toolsVersion.isEmpty() || answer.toolsVersion == toolsVersion)
        if (!isGood) remove(key)
        return answer.takeIf { isGood }
    }

    fun put(key: String, text: String, validUntil: Long, signIns: Set<String>, toolsVersion: String?, network: String, now: Long = System.currentTimeMillis()) {
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray()) } }.toByteArray()
        if (packed.size > MOST_BYTES) return
        val answer = Answer(now, validUntil, toolsVersion.orEmpty(), signIns, packed).also { it.network = network }
        synchronized(memory) { memory[key] = answer }
        val file = fileOf(key) ?: return
        runCatching {
            file.parentFile?.mkdirs()
            val temporary = File(file.path + ".tmp")
            answer.write(temporary)
            if (!temporary.renameTo(file)) temporary.delete()
            file.parentFile?.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(MOST_FILES).forEach { it.delete() }
        }
    }

    fun remove(key: String) {
        synchronized(memory) { memory.remove(key) }
        fileOf(key)?.delete()
    }

    /** Clear Browsing Data. [files] is where they are, also while nothing may be saved. */
    fun clear(files: File?) {
        synchronized(memory) { memory.clear() }
        files?.deleteRecursively()
    }

    private fun fileOf(key: String): File? = folder()?.let { File(it, hash(key)) }

    private fun read(file: File): Answer = DataInputStream(file.inputStream().buffered()).use { input ->
        if (input.readInt() != FORMAT) throw IOException("Unknown format")
        val savedAt = input.readLong()
        val validUntil = input.readLong()
        val version = input.readUTF()
        val signIns = input.readUTF().split('\n').filter { it.isNotEmpty() }.toSet()
        val size = input.readInt()
        if (size !in 0..MOST_BYTES) throw IOException("Damaged file")
        Answer(savedAt, validUntil, version, signIns, ByteArray(size).also(input::readFully))
    }

    companion object {
        const val FOLDER = "found_videos"
        private const val FORMAT = 1
        private const val MOST_IN_MEMORY = 24
        private const val MOST_FILES = 60
        private const val MOST_BYTES = 2 * 1024 * 1024
        private const val MINUTE = 60_000L
        private const val WITHOUT_DATE = 30 * MINUTE
        private const val LONGEST = 6 * 60 * MINUTE
        private const val WEEK = 7 * 24 * 60 * MINUTE

        private fun hash(key: String): String = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            .joinToString("") { String.format(Locale.ROOT, "%02x", it) }.take(40)

        private val youTubeId = Regex("""(?:[?&]v=|youtu\.be/|/(?:shorts|embed|live|v)/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""")
        private val youTubeList = Regex("""[?&]list=([A-Za-z0-9_-]+)""")
        private val trackers = Regex("""utm_.*|fbclid|gclid|igshid?|si|feature|ref_src|ref_url|share_id|_branch_match_id""", RegexOption.IGNORE_CASE)

        /** The same for all links to one video, whoever shared them from wherever. */
        fun keyOf(url: String, wholePlaylist: Boolean = false, start: Int = 1): String {
            val host = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':').lowercase(Locale.ROOT)
                .removePrefix("www.").removePrefix("m.")
            val isYouTube = host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtube-nocookie.com"
            val part = if (wholePlaylist) "list $start " else ""
            if (isYouTube) {
                // YouTube Music has better sound for some accounts.
                val site = if (host.startsWith("music.")) "ytmusic" else "yt"
                val id = (if (wholePlaylist) youTubeList.find(url) else youTubeId.find(url))?.groupValues?.get(1)
                if (id != null) return "$part$site $id"
            }
            val address = url.trim().substringAfter("://")
            // Some sites have the address of the page after the '#'.
            val anchor = address.substringAfter('#', "").takeIf { '/' in it || '!' in it }?.let { "#$it" }.orEmpty()
            val plain = address.substringBefore('#')
            val query = plain.substringAfter('?', "").split('&').filter { it.isNotEmpty() && !trackers.matches(it.substringBefore('=')) }
            val path = plain.substringBefore('?').let { host + it.drop(it.substringBefore('/').length) }.trimEnd('/')
            return part + path + (if (query.isEmpty()) "" else "?" + query.joinToString("&")) + anchor
        }

        private val date = Regex("""(?<![0-9A-Za-z])(\d{10}|\d{13})(?![0-9A-Za-z])""")
        private val amazon = Regex("""[?&]X-Amz-Date=(\d{8})T(\d{6})Z.*?[?&]X-Amz-Expires=(\d+)|[?&]X-Amz-Expires=(\d+)""", RegexOption.IGNORE_CASE)

        /** When [url] stops working, if it says so. Sites name it in many ways, but a date in the next days is always that one. */
        fun expiryOf(url: String, now: Long): Long? {
            val dates = date.findAll(url).map { it.value.toLong() * if (it.value.length == 10) 1000 else 1 }
            val amazonSeconds = amazon.find(url)?.let { it.groupValues[3].ifEmpty { it.groupValues[4] }.toLongOrNull() }
            return (dates + listOfNotNull(amazonSeconds?.let { now + it * 1000 })).filter { it in now + MINUTE..now + WEEK }.minOrNull()
        }

        /** Until when addresses with these [expiries] are offered: there must be time left to download. */
        fun validUntil(expiries: List<Long>, now: Long, withoutDate: Long = WITHOUT_DATE): Long {
            val end = expiries.minOrNull() ?: return now + withoutDate
            return now + ((end - now) * 3 / 4).coerceAtMost(LONGEST)
        }

        /** Until when the answer [json] of the video tools is good. Null when it must not be kept, as for live streams. */
        fun validUntil(json: JSONObject, now: Long): Long? {
            val videos = listOf(json) + json.optJSONArray("entries").let { all -> (0 until (all?.length() ?: 0)).mapNotNull { all?.optJSONObject(it) } }
            if (videos.any { it.optBoolean("is_live") || it.optString("live_status") in setOf("is_live", "is_upcoming", "post_live") }) return null
            val urls = videos.flatMap { video ->
                val formats = video.optJSONArray("formats")
                (0 until (formats?.length() ?: 0)).mapNotNull { formats?.optJSONObject(it) } + video
            }.flatMap { listOf(it.optString("url"), it.optString("manifest_url")) }
            return validUntil(urls.distinct().mapNotNull { expiryOf(it, now) }, now)
        }

        private val signInCookie = Regex("""sid|login|logged|sess|auth|token|user|account""", RegexOption.IGNORE_CASE)

        /** The names of the cookies that sites use for people who are signed in. */
        fun signInsIn(cookies: String?): Set<String> = cookies.orEmpty().split(';').map { it.substringBefore('=').trim() }
            .filter { signInCookie.containsMatchIn(it) }.toSet()
    }
}

/** Streams and files of open pages that were read already, so the list of a page is there at once when it is opened again. */
internal object ReadStreams {
    private class Known(val item: MediaItem, val validUntil: Long, val network: String)

    private const val MOST = 60
    private const val WITHOUT_DATE = 10 * 60_000L

    private val known = object : LinkedHashMap<String, Known>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Known>?) = size > MOST
    }

    fun get(key: String, network: String, now: Long = System.currentTimeMillis()): MediaItem? = synchronized(known) {
        known[key]?.takeIf { now < it.validUntil && it.network == network }?.item
    }

    fun put(key: String, item: MediaItem, network: String, now: Long = System.currentTimeMillis()) {
        // The list of a live stream changes all the time.
        if (item.isLive || item.formats.isEmpty()) return
        val expiries = item.formats.flatMap { listOfNotNull(it.url, it.audioUrl) }.mapNotNull { FoundVideos.expiryOf(it, now) }
        synchronized(known) { known[key] = Known(item, FoundVideos.validUntil(expiries, now, WITHOUT_DATE), network) }
    }

    fun clear() = synchronized(known) { known.clear() }
}
