package com.getter.media

import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Subtitles that a stream or a page brings along itself, without the video tools. */
object StreamSubtitles {
    /** Marks a subtitle that is a playlist of many small files. */
    const val PLAYLIST = "m3u8"
    private const val MOST_PIECES = 5_000
    private const val PIECE_BYTES = 1024 * 1024
    private const val AT_ONCE = 6
    private const val TICKS_PER_SECOND = 90_000.0

    /** The subtitles in a master playlist. Each language code is there once, as files are named after it. */
    fun of(master: HlsMaster): List<MediaSubtitle> = withOwnCodes(
        master.renditions.filter { it.type == "SUBTITLES" && it.uri != null }.distinctBy { it.uri }.map {
            MediaSubtitle(it.language?.takeIf(String::isNotBlank) ?: "und", it.name.ifBlank { null }, url = it.uri, ext = PLAYLIST)
        }
    )

    /** A second "en" becomes "en-2"; the site's name then says which is which. */
    internal fun withOwnCodes(subtitles: List<MediaSubtitle>): List<MediaSubtitle> {
        val used = HashMap<String, Int>()
        return subtitles.map { subtitle ->
            val number = used.merge(subtitle.lang.lowercase(Locale.ROOT), 1, Int::plus) ?: 1
            if (number == 1 && subtitle.lang != "und") subtitle else subtitle.copy(lang = "${subtitle.lang}-$number", name = subtitle.name ?: "${subtitle.lang} $number")
        }
    }

    /** Loads all pieces of the playlist at [url] and joins them, or null when they aren't text or too many are missing. */
    internal suspend fun load(url: String, session: MediaHttp.Session): String? = coroutineScope {
        val (text, base) = MediaHttp.fetchText(url, session)
        if (!HlsParser.isPlaylist(text) || HlsParser.isMaster(text)) return@coroutineScope text.takeIf(MediaSubtitles::hasLines)
        val pieces = HlsParser.parseMedia(text, base).segments
        // Subtitles inside MP4 pieces, or encrypted ones.
        if (pieces.isEmpty() || pieces.size > MOST_PIECES || pieces.any { it.init != null || it.key != null }) return@coroutineScope null
        val gate = Semaphore(AT_ONCE)
        val missing = AtomicInteger(0)
        val loaded = pieces.map { piece ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    if (missing.get() > pieces.size / 20) return@withPermit null
                    repeat(3) {
                        ensureActive()
                        runCatching { MediaHttp.fetchBytes(piece.uri, session, piece.byteRange?.header, limit = PIECE_BYTES) }
                            .onSuccess { return@withPermit String(it, Charsets.UTF_8) }
                    }
                    missing.incrementAndGet()
                    null
                }
            }
        }.awaitAll()
        if (missing.get() > pieces.size / 20) null else join(loaded.filterNotNull())
    }

    private val timestampMap = Regex("X-TIMESTAMP-MAP=(\\S+)")
    private val times = Regex("""^\s*((?:\d+:)?\d{1,2}:\d{2}[.,]\d{3})\s+-->\s+((?:\d+:)?\d{1,2}:\d{2}[.,]\d{3})(.*)$""")

    /**
     * One WebVTT text from the [pieces] of a stream. The times in a piece can start over; its header then says where
     * in the stream it belongs. Lines that are shown across the end of a piece are in both, and are kept once.
     */
    internal fun join(pieces: List<String>): String {
        var firstStart: Double? = null
        val lines = LinkedHashSet<String>()
        for (piece in pieces) {
            val start = startOf(piece)
            if (start != null && firstStart == null) firstStart = start
            val shift = if (start != null) start - (firstStart ?: start) else 0.0
            for (block in piece.replace("\r\n", "\n").replace('\r', '\n').split(Regex("\n[ \t]*\n"))) {
                val rows = block.trim('\n').lines()
                val at = rows.indexOfFirst { times.matches(it) }
                if (at < 0) continue
                val (from, to, settings) = times.matchEntire(rows[at])!!.destructured
                val shown = rows.drop(at + 1).joinToString("\n").trimEnd()
                if (shown.isNotBlank()) lines += "${moved(from, shift)} --> ${moved(to, shift)}${settings.trimEnd()}\n$shown"
            }
        }
        return "WEBVTT\n\n" + lines.joinToString("\n\n", postfix = "\n")
    }

    /** Where the time 0 of a piece is in the stream, in seconds. */
    private fun startOf(piece: String): Double? {
        val map = timestampMap.find(piece.take(1_000))?.groupValues?.get(1)?.split(',') ?: return null
        val ticks = map.firstOrNull { it.startsWith("MPEGTS:") }?.substringAfter(':')?.toLongOrNull() ?: return null
        val local = map.firstOrNull { it.startsWith("LOCAL:") }?.substringAfter(':')?.let(::seconds) ?: 0.0
        return ticks / TICKS_PER_SECOND - local
    }

    private fun seconds(time: String): Double =
        time.replace(',', '.').split(':').fold(0.0) { sum, part -> sum * 60 + (part.toDoubleOrNull() ?: 0.0) }

    private fun moved(time: String, shift: Double): String {
        val millis = Math.round((seconds(time) + shift).coerceAtLeast(0.0) * 1000)
        return "%02d:%02d:%02d.%03d".format(Locale.ROOT, millis / 3_600_000, millis / 60_000 % 60, millis / 1000 % 60, millis % 1000)
    }

    // ---- Files a page loads next to its video ----

    /** Such files hold the little pictures of the time bar, or chapters. */
    private val notSubtitles = Regex("thumb|sprite|storyboard|preview|chapter|seek|timeline", RegexOption.IGNORE_CASE)
    private val fileTypes = setOf("vtt", "srt", "ass")
    // Older three-letter codes that Java doesn't know but file names still use.
    private val olderCodes = mapOf(
        "ger" to "de", "fre" to "fr", "dut" to "nl", "chi" to "zh", "cze" to "cs", "gre" to "el", "per" to "fa", "rum" to "ro", "slo" to "sk",
        "ice" to "is", "mac" to "mk", "may" to "ms", "alb" to "sq", "arm" to "hy", "baq" to "eu", "bur" to "my", "geo" to "ka", "wel" to "cy"
    )
    private val languages: Map<String, String> by lazy {
        buildMap {
            putAll(olderCodes)
            // "iw", "in" and "ji" are the former codes of "he", "id" and "yi".
            for (code in Locale.getISOLanguages().filter { it !in setOf("iw", "in", "ji") }) {
                val locale = Locale.forLanguageTag(code)
                put(code, code)
                runCatching { locale.isO3Language }.getOrNull()?.takeIf { it.length == 3 }?.let { put(it, code) }
                put(locale.getDisplayLanguage(Locale.ENGLISH).lowercase(Locale.ROOT), code)
            }
        }
    }

    fun typeOf(url: String): String? {
        if (!url.startsWith("http", ignoreCase = true)) return null
        val file = url.substringBefore('#').substringBefore('?').substringAfterLast('/')
        return file.substringAfterLast('.', "").lowercase(Locale.ROOT).takeIf { it in fileTypes && !notSubtitles.containsMatchIn(file) }
    }

    /** "ger" and "deu" become "de", so that a language is the same wherever it comes from. Others stay as they are. */
    fun shortCode(lang: String): String {
        val language = lang.trim().substringBefore('-')
        return (languages[language.lowercase(Locale.ROOT)] ?: return lang) + lang.trim().removePrefix(language)
    }

    /** The language that a file name such as "film.eng.vtt" or "German.srt" ends or starts with. */
    internal fun languageIn(url: String): String? {
        val name = url.substringBefore('?').substringAfterLast('/').substringBeforeLast('.')
        val words = name.lowercase(Locale.ROOT).split('.', '_', '-', ' ').filter { it.isNotBlank() }
        return words.lastOrNull()?.let { languages[it] } ?: words.firstOrNull()?.let { languages[it] }
    }

    /** What to offer of the subtitle files seen on a page. Many alike are the pieces of a stream, not languages. */
    fun ofPage(files: List<PageSubtitle>): List<MediaSubtitle> {
        fun pattern(url: String) = url.substringBefore('?').replace(Regex("\\d+"), "#")
        val pieces = files.filter { it.isGuess }.groupingBy { pattern(it.url) }.eachCount().filterValues { it > 3 }.keys
        return withOwnCodes(
            files.filterNot { it.isGuess && pattern(it.url) in pieces }.sortedBy { it.isGuess }.distinctBy { it.url }.map { file ->
                val lang = file.lang?.takeIf { it.isNotBlank() }?.let(::shortCode) ?: languageIn(file.url)
                val name = file.name?.takeIf { it.isNotBlank() } ?: if (lang == null) file.url.substringBefore('?').substringAfterLast('/') else null
                MediaSubtitle(lang ?: "und", name, url = file.url, ext = typeOf(file.url) ?: "vtt")
            }
        )
    }
}

/** A subtitle file that was seen on a page. [isGuess] when only its address says so, not the page's player. */
data class PageSubtitle(
    val url: String,
    val lang: String?,
    val name: String?,
    val pageUrl: String,
    val isGuess: Boolean,
    val referer: String? = null
)
