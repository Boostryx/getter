package com.getter.media

import java.io.File
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** The sound of a video in one language. */
data class MediaSound(
    /** The site's code for the language, such as "en" or "pt-BR". */
    val lang: String? = null,
    /** What tells it apart from another sound in the same language, or the site's name for an unknown one. */
    val name: String? = null,
    /** Null when it is part of the video's own file, or only the video tools can get it. */
    val url: String? = null,
    /** The video tools' name for it. */
    val id: String? = null,
    val codec: String? = null,
    val sizeBytes: Long = -1L,
    /** The language the video was made in, if the site says so. */
    val isOriginal: Boolean = false,
    /** It comes with the picture and has no file of its own. */
    val isInVideo: Boolean = false
) {
    /** The same in every quality of a video, and after its links were renewed. */
    val key: String get() = lang.orEmpty().lowercase(Locale.ROOT) + "|" + name.orEmpty().lowercase(Locale.ROOT)

    fun label(shownIn: Locale): String {
        if (lang.isNullOrBlank()) return name ?: "?"
        val language = languageLabel(lang, name, shownIn)
        return if (name.isNullOrBlank() || name.equals(language, ignoreCase = true)) language else "$language ($name)"
    }

    /** The three-letter code that video files use. */
    val fileCode: String get() = languageFileCode(lang.orEmpty())
}

/** One sound that goes into a video. Without a [file] it is the one that is already in there. */
class SoundTrack(val file: File?, val sound: MediaSound? = null)

object MediaSounds {
    /** All sounds the video can be had with. The one it has when nothing is picked comes first. */
    fun offered(item: MediaItem, format: MediaFormat?): List<MediaSound> =
        if (format?.isAudioOnly == false) format.sounds else item.audioFormats.mapNotNull { it.sound }.distinctBy { it.key }

    /**
     * [format] with the [picked] sounds, in their order. Those it doesn't come with are left out; with none left, or
     * only the usual one, it stays as it is.
     */
    fun pick(format: MediaFormat, picked: List<MediaSound>): MediaFormat {
        val usual = format.sounds.firstOrNull() ?: return format
        val chosen = picked.mapNotNull { wanted -> format.sounds.firstOrNull { it.key == wanted.key } }.distinctBy { it.key }
        if (chosen.isEmpty() || chosen == listOf(usual)) return format
        val video = format.ytdlpSelector?.removeSuffix("+${usual.id}")
        val sizes = (chosen + usual).map { it.sizeBytes }
        return format.copy(
            audioUrl = if (format.mode == MediaDownloadMode.YTDLP) null else chosen.first().url,
            acodec = chosen.first().codec ?: format.acodec,
            ytdlpSelector = if (video == null || chosen.any { it.id == null }) format.ytdlpSelector else (listOf(video) + chosen.map { it.id }).joinToString("+"),
            sizeBytes = if (format.sizeBytes > 0 && sizes.all { it > 0 }) format.sizeBytes - usual.sizeBytes + chosen.sumOf { it.sizeBytes } else format.sizeBytes,
            pickedSounds = chosen
        )
    }

    /** The sounds for a new video: the [languages] picked last time. Empty when it has none of them. */
    fun remembered(offered: List<MediaSound>, languages: List<String>): List<MediaSound> {
        fun base(lang: String?) = lang.orEmpty().substringBefore('-').lowercase(Locale.ROOT)
        return languages.mapNotNull { wanted ->
            // The same country first: "pt-BR" is not "pt-PT".
            offered.filter { base(it.lang) == base(wanted) }
                .minWithOrNull(compareBy({ !it.lang.equals(wanted, ignoreCase = true) }, { !it.name.isNullOrBlank() }))
        }.distinctBy { it.key }
    }

    /** What to remember of the [picked] sounds: nothing when it is the usual one. */
    fun toRemember(offered: List<MediaSound>, picked: List<MediaSound>): List<String> =
        if (picked.map { it.key } == offered.take(1).map { it.key }) emptyList() else picked.mapNotNull { it.lang }.distinct()

    fun toJson(sounds: List<MediaSound>): JSONArray = JSONArray(
        sounds.map { JSONObject().put("l", it.lang).put("n", it.name).put("u", it.url).put("i", it.id).put("v", it.isInVideo) }
    )

    fun fromJson(json: JSONArray?): List<MediaSound> = (0 until (json?.length() ?: 0)).mapNotNull { json?.optJSONObject(it) }.map { o ->
        fun text(key: String) = o.optString(key).takeIf { it.isNotBlank() }
        MediaSound(lang = text("l"), name = text("n"), url = text("u"), id = text("i"), isInVideo = o.optBoolean("v"))
    }
}
