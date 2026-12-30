package com.getter.media

import android.content.Context
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/** Subtitles a video offers in one language. */
data class MediaSubtitle(
    /** The site's own code for it, such as "en", "pt-br" or "en-orig". */
    val lang: String,
    /** The site's name for it. */
    val name: String? = null,
    /** Written by a computer that listened to the video. */
    val isAuto: Boolean = false,
    /** The subtitle file. Null when only the video tools can get it. */
    val url: String? = null,
    val ext: String = "vtt"
) {
    /** The language as it is remembered for other videos. */
    val language: String get() = lang.removeSuffix("-orig").lowercase(Locale.ROOT)

    /** The language in words, in the language of [shownIn]. */
    fun label(shownIn: Locale): String = languageLabel(lang, name, shownIn)

    /** The three-letter code that video files use. */
    val fileCode: String get() = languageFileCode(lang)
}

private val plainLanguageCode = Regex("[a-z]{2,3}(-[A-Z][a-z]{3})?(-([A-Z]{2}|[0-9]{3}))?")

/** The language [lang] in words, in the language of [shownIn], or the site's [name] for it. */
internal fun languageLabel(lang: String, name: String?, shownIn: Locale): String {
    val code = lang.removeSuffix("-orig")
    val locale = Locale.forLanguageTag(code)
    // Codes such as "nl-3qLcwtbWM-Y" name one of several subtitles in a language; the site's name says which.
    val isPlain = plainLanguageCode.matches(locale.toLanguageTag()) && locale.toLanguageTag().count { it == '-' } == code.count { it == '-' }
    val known = if (isPlain) locale.getDisplayName(shownIn) else ""
    val text = known.takeIf { it.isNotBlank() && !it.equals(locale.toLanguageTag(), ignoreCase = true) } ?: name ?: lang
    return text.replaceFirstChar { it.titlecase(shownIn) }
}

internal fun languageFileCode(lang: String): String =
    runCatching { Locale.forLanguageTag(lang.removeSuffix("-orig")).isO3Language }.getOrNull()?.takeIf { it.length == 3 } ?: "und"

/** A subtitle file on this phone, ready to go into a video. */
class SubtitleFile(val file: File, val subtitle: MediaSubtitle)

object MediaSubtitles {
    private const val TAG = "GetterMedia"
    private const val MOST_BYTES = 8 * 1024 * 1024
    private const val TOOLS_LIMIT_MS = 90_000L
    // yt-dlp reads the languages as patterns, where "." fits any character.
    private val notInCode = Regex("[^A-Za-z0-9_-]")

    /** What FFmpeg can put into a video, best first. YouTube's .vtt repeats every line of automatic subtitles; its .srt doesn't. */
    private val usable = listOf("srt", "vtt", "ass")

    /** Reads the subtitles from yt-dlp's description of a video. */
    fun parse(info: JSONObject): List<MediaSubtitle> {
        val written = read(info.optJSONObject("subtitles"), isAuto = false)
        val languages = written.mapTo(HashSet()) { it.language.substringBefore('-') }
        // Where a person wrote subtitles, the computer's are no use.
        return written + read(info.optJSONObject("automatic_captions"), isAuto = true)
            .filter { it.language.substringBefore('-') !in languages }
            .distinctBy { it.language }
    }

    private fun read(json: JSONObject?, isAuto: Boolean): List<MediaSubtitle> {
        val result = ArrayList<MediaSubtitle>()
        for (lang in json?.keys() ?: return emptyList()) {
            if (lang == "live_chat") continue
            val list = json.optJSONArray(lang) ?: continue
            val files = (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            // YouTube also offers a machine translation into every language, and refuses most requests for them.
            if (isAuto && files.any { it.optString("url").contains("tlang=") }) continue
            val name = files.firstNotNullOfOrNull { file -> file.optString("name").takeIf { it.isNotBlank() && it != "null" } }
            val best = usable.firstNotNullOfOrNull { ext -> files.firstOrNull { it.optString("ext") == ext && isDirect(it) } }
            when {
                best != null -> result += MediaSubtitle(lang, name, isAuto, best.getString("url"), best.getString("ext"))
                files.any { it.optString("ext") in usable } -> result += MediaSubtitle(lang, name, isAuto)
            }
        }
        return result
    }

    private fun isDirect(file: JSONObject): Boolean =
        file.optString("url").startsWith("http") && !file.optString("protocol").startsWith("m3u8")

    /** The subtitles to tick for a new video: the languages picked last time. */
    fun remembered(offered: List<MediaSubtitle>, languages: List<String>): List<MediaSubtitle> =
        languages.filterNot { it.startsWith("und") }.mapNotNull { wanted ->
            offered.firstOrNull { it.language == wanted } ?: offered.firstOrNull { it.language.substringBefore('-') == wanted.substringBefore('-') }
        }.distinct()

    fun toJson(subtitles: List<MediaSubtitle>): JSONArray = JSONArray(
        subtitles.map { JSONObject().put("l", it.lang).put("n", it.name).put("a", it.isAuto).put("u", it.url).put("x", it.ext) }
    )

    fun fromJson(json: JSONArray?): List<MediaSubtitle> = (0 until (json?.length() ?: 0)).mapNotNull { json?.optJSONObject(it) }.map {
        MediaSubtitle(
            lang = it.optString("l"),
            name = it.optString("n").takeIf { name -> name.isNotBlank() },
            isAuto = it.optBoolean("a"),
            url = it.optString("u").takeIf { url -> url.isNotBlank() },
            ext = it.optString("x").takeIf { ext -> ext in usable || ext == StreamSubtitles.PLAYLIST } ?: "vtt"
        )
    }.filter { it.lang.isNotBlank() }

    /**
     * Gets the subtitle files into [work], where they stay until the video is done. Whatever goes wrong here
     * must not stop the video, so subtitles that can't be had are just missing from the result.
     */
    internal suspend fun fetch(context: Context, job: MediaJob, work: File): List<SubtitleFile> {
        val wanted = job.source?.subtitles.orEmpty()
        if (wanted.isEmpty()) return emptyList()
        val found = LinkedHashMap<MediaSubtitle, File>()
        val missing = ArrayList<MediaSubtitle>()
        for (subtitle in wanted) {
            val file = saved(work, subtitle) ?: direct(job, work, subtitle)
            if (file != null) found[subtitle] = file
            // The video tools don't know subtitles that Getter found itself.
            else if (subtitle.ext != StreamSubtitles.PLAYLIST) missing += subtitle
        }
        if (missing.isNotEmpty()) {
            found += withTools(context, job, work, missing)
        }
        return wanted.mapNotNull { subtitle -> found[subtitle]?.let { SubtitleFile(it, subtitle) } }
    }

    /** Puts [subtitles] next to [video], named after it so that players find them. */
    internal suspend fun saveNextTo(context: Context, video: File, subtitles: List<SubtitleFile>): List<File> = subtitles.mapNotNull { file ->
        try {
            val code = StreamSubtitles.shortCode(file.subtitle.language).replace(notInCode, "_")
            // Most players and TVs only read .srt.
            val converted = if (file.file.extension == "vtt") MediaMuxer.toSrt(context, file.file) else null
            val source = converted ?: file.file
            val target = MediaMuxer.uniqueTarget(File(video.parentFile, "${video.nameWithoutExtension}.$code.${source.extension}"))
            withContext(Dispatchers.IO) { MediaMuxer.moveFile(source, target) }
            target
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't save the subtitles ${file.subtitle.lang}: $e")
            null
        }
    }

    private fun nameOf(subtitle: MediaSubtitle) = "subtitle-" + subtitle.lang.replace(Regex("[^A-Za-z0-9-]"), "_")

    private fun saved(work: File, subtitle: MediaSubtitle): File? =
        usable.map { File(work, "${nameOf(subtitle)}.$it") }.firstOrNull { it.length() > 0L }

    private suspend fun direct(job: MediaJob, work: File, subtitle: MediaSubtitle): File? {
        val url = subtitle.url ?: return null
        return try {
            if (subtitle.ext == StreamSubtitles.PLAYLIST) {
                val text = withTimeoutOrNull(TOOLS_LIMIT_MS) { withContext(Dispatchers.IO) { StreamSubtitles.load(url, job.session) } }
                return text?.let { store(work, subtitle, it.toByteArray(), "vtt") }
            }
            val bytes = withContext(Dispatchers.IO) { MediaHttp.fetchBytes(url, job.session, limit = MOST_BYTES) }
            store(work, subtitle, bytes, subtitle.ext)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Subtitles ${subtitle.lang} from ${MediaHttp.hostOf(url)} failed: $e")
            null
        }
    }

    /** Keeps the text only if there are subtitles in it, as readable UTF-8. */
    private fun store(work: File, subtitle: MediaSubtitle, bytes: ByteArray, ext: String): File? {
        val text = String(bytes, Charsets.UTF_8)
        if (!hasLines(text)) return null
        val part = File(work, "${nameOf(subtitle)}.part").apply { writeText(if (ext == "vtt") withEmptyLines(text) else text) }
        return File(work, "${nameOf(subtitle)}.$ext").takeIf { part.renameTo(it) }
    }

    /** Some sites end a subtitle with a line of spaces. FFmpeg then takes the next one for a part of it. */
    internal fun withEmptyLines(text: String): String = text.lineSequence().joinToString("\n") { it.ifBlank { "" } }

    internal fun hasLines(text: String): Boolean = text.contains("-->") || text.contains("\nDialogue:")

    /** For subtitles that come in pieces, and for links that have expired. Reads the video's page once more. */
    private suspend fun withTools(context: Context, job: MediaJob, work: File, wanted: List<MediaSubtitle>): Map<MediaSubtitle, File> {
        val page = job.source?.pageUrl?.takeIf { it.startsWith("http") } ?: return emptyMap()
        val folder = File(work, "subtitles").apply { deleteRecursively(); mkdirs() }
        var cookieFile: File? = null
        try {
            val request = YoutubeDLRequest(page)
            request.addOption("--skip-download")
            request.addOption("--no-playlist")
            request.addOption("--no-cache-dir")
            // One language that fails must not stop the others.
            request.addOption("--ignore-errors")
            if (wanted.any { !it.isAuto }) request.addOption("--write-subs")
            if (wanted.any { it.isAuto }) request.addOption("--write-auto-subs")
            request.addOption("--sub-langs", wanted.joinToString(",") { it.lang.replace(notInCode, ".") })
            request.addOption("--sub-format", usable.joinToString("/"))
            // Some sites cut them into dozens of tiny pieces, which take very long one after the other.
            request.addOption("--concurrent-fragments", 8)
            request.addOption("-o", File(folder, "s.%(ext)s").absolutePath)
            job.session.userAgent?.takeIf { it.isNotBlank() }?.let { request.addOption("--user-agent", it) }
            cookieFile = job.session.cookies?.takeIf { it.isNotBlank() }
                ?.let { MediaCookies.writeNetscapeFile(File(work, "subtitle-cookies.txt"), page, it) }
            cookieFile?.let { request.addOption("--cookies", it.absolutePath) }
            MediaRuntime.applyNetworkOptions(request)
            withTimeoutOrNull(TOOLS_LIMIT_MS) {
                MediaRuntime.runYtdlp(context, request, "sub-" + work.name, cookieFile != null && job.session.allowBrowserCookies)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Some languages may have arrived before the error.
            Log.w(TAG, "The video tools couldn't get all subtitles: ${e.message?.takeLast(300)}")
        } finally {
            cookieFile?.delete()
        }
        try {
            return buildMap {
                for (subtitle in wanted) {
                    val file = usable.map { File(folder, "s.${subtitle.lang}.$it") }.firstOrNull { it.length() in 1..MOST_BYTES } ?: continue
                    store(work, subtitle, file.readBytes(), file.extension)?.let { put(subtitle, it) }
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Subtitles couldn't be saved: $e")
            return emptyMap()
        } finally {
            folder.deleteRecursively()
        }
    }
}
