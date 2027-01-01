package com.getter.media

import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

object MediaDownloadMode {
    const val HLS = "MEDIA_HLS"
    const val HTTP = "MEDIA_HTTP"
    const val YTDLP = "MEDIA_YTDLP"

    fun isMedia(mode: String?): Boolean = mode == HLS || mode == HTTP || mode == YTDLP
}

enum class StreamKind { HLS, DASH, PROGRESSIVE }

data class SniffedMedia(
    val url: String,
    val kind: StreamKind,
    val pageUrl: String,
    val pageTitle: String,
    val headers: Map<String, String>,
    val mimeType: String?,
    val detectedAt: Long = System.currentTimeMillis(),
    val durationSec: Double = 0.0,
    /** What the page's player calls it. */
    val song: SongTags? = null
) {
    /** "Artist - Song", or empty. */
    val name: String get() = listOfNotNull(song?.artist, song?.title).joinToString(" - ")

    val key: String get() = MediaSniffer.dedupeKey(url)
}

data class MediaFormat(
    val id: String,
    val url: String,
    val audioUrl: String? = null,
    val mode: String?,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Double = 0.0,
    val vcodec: String? = null,
    val acodec: String? = null,
    val bitrateKbps: Double = 0.0,
    val ext: String = "mp4",
    val sizeBytes: Long = -1L,
    val sizeIsEstimate: Boolean = true,
    val isAudioOnly: Boolean = false,
    val ytdlpSelector: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val note: String? = null,
    val source: String = "yt-dlp",
    /** The languages this quality can be had in, when there are several. The usual one comes first. */
    val sounds: List<MediaSound> = emptyList(),
    /** What was picked of them. Empty for the usual one. */
    val pickedSounds: List<MediaSound> = emptyList(),
    /** For sound without a picture: its language. */
    val sound: MediaSound? = null,
    /** YouTube refuses its addresses before this time, in seconds since 1970. 0 when they work at once. */
    val availableAt: Long = 0L
) {
    /**
     * The usual name of the quality: 1080 also for an upright video (1080x1920) and a wide film (1920x804).
     * 0 when it isn't known.
     */
    val qualityClass: Int
        get() = when {
            height <= 0 -> 0
            width <= 0 -> height
            else -> maxOf(minOf(width, height), (maxOf(width, height) * 9 / 16.0).roundToInt())
        }

    val qualityLabel: String
        get() = when {
            isAudioOnly -> if (bitrateKbps > 0) "Audio · ${bitrateKbps.toInt()} kbps" else "Audio"
            height > 0 -> buildString {
                append(height).append('p')
                if (fps > 30.5) append(fps.toInt())
            }
            else -> note?.takeIf { it.isNotBlank() } ?: "Original"
        }

    val codecLabel: String
        get() {
            val v = prettyCodec(vcodec)
            val a = prettyCodec(acodec)
            val parts = listOfNotNull(
                ext.uppercase(Locale.ROOT).takeIf { it.isNotBlank() },
                if (isAudioOnly) a else v,
                if (!isAudioOnly && a != null && v != null) a else null
            )
            return parts.distinct().joinToString(" · ")
        }

    companion object {
        fun prettyCodec(codec: String?): String? {
            val c = codec?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() && it != "none" } ?: return null
            return when {
                c.startsWith("avc") || c.startsWith("h264") -> "H.264"
                c.startsWith("hev") || c.startsWith("hvc") || c.startsWith("h265") -> "H.265"
                c.startsWith("vp09") || c.startsWith("vp9") -> "VP9"
                c.startsWith("vp8") -> "VP8"
                c.startsWith("av01") || c.startsWith("av1") -> "AV1"
                c.startsWith("mp4a") || c == "aac" -> "AAC"
                c.startsWith("opus") -> "Opus"
                c.startsWith("vorbis") -> "Vorbis"
                c.startsWith("mp3") || c == "mp4a.40.34" -> "MP3"
                c.startsWith("ac-3") || c == "ac3" -> "AC-3"
                c.startsWith("ec-3") || c == "eac3" -> "E-AC-3"
                c.startsWith("flac") -> "FLAC"
                else -> c.substringBefore('.').uppercase(Locale.ROOT)
            }
        }
    }
}

data class MediaItem(
    val title: String,
    val pageUrl: String,
    val thumbnailUrl: String?,
    val durationSec: Double,
    val formats: List<MediaFormat>,
    val extractor: String,
    val drmProtected: Boolean = false,
    /** Still broadcasting, so it can only be recorded. */
    val isLive: Boolean = false,
    val subtitles: List<MediaSubtitle> = emptyList(),
    /** For the case that only its sound is saved. */
    val song: SongTags? = null,
    /** The list that all of its formats come from, if they are streams. */
    val streamListUrl: String? = null
) {
    val videoFormats: List<MediaFormat> get() = formats.filterNot { it.isAudioOnly }
    val audioFormats: List<MediaFormat> get() = formats.filter { it.isAudioOnly }
}

data class MediaSourceRef(
    val pageUrl: String,
    val selector: String?,
    val height: Int,
    val audioOnly: Boolean,
    val streamUrl: String? = null,
    // Started from an Incognito tab: the download never borrows the normal browser's cookies.
    val incognito: Boolean = false,
    /** The subtitles that go into the video. */
    val subtitles: List<MediaSubtitle> = emptyList(),
    /** The subtitles are saved next to the video instead. */
    val subtitleFiles: Boolean = false,
    /** The languages that were picked, in their order. Empty for the usual one. */
    val sounds: List<MediaSound> = emptyList(),
    /** Which language it is, for sound without a picture. */
    val soundKey: String? = null,
    /** What is written into a sound file, as far as it is known before the download. */
    val song: SongTags? = null,
    /** Of a finished sound file, such as "Opus · 129 kbps". */
    val quality: String? = null,
    /** The name of the download until the video tools know the video's title. */
    val placeholder: String? = null,
    /** Only this part of the video is saved. */
    val clip: MediaClip? = null,
    /** See [MediaFormat.availableAt]. */
    val availableAt: Long = 0L,
    /** Records what is broadcast, until it ends or someone stops it. */
    val isLive: Boolean = false,
    /** See [MediaPreferences.recordLimitGb]. */
    val recordLimitGb: Int? = null
) {
    fun encode(): String = JSONObject().apply {
        put("page", pageUrl)
        selector?.let { put("fmt", it) }
        put("h", height)
        put("ao", audioOnly)
        streamUrl?.let { put("stream", it) }
        if (incognito) put("inc", true)
        if (subtitles.isNotEmpty()) put("subs", MediaSubtitles.toJson(subtitles))
        if (subtitleFiles) put("subf", true)
        if (sounds.isNotEmpty()) put("snd", MediaSounds.toJson(sounds))
        soundKey?.let { put("sk", it) }
        song?.let { put("song", it.toJson()) }
        quality?.let { put("q", it) }
        placeholder?.let { put("ph", it) }
        clip?.let { put("clip", it.toJson()) }
        if (availableAt > 0) put("at", availableAt)
        if (isLive) put("live", true)
        recordLimitGb?.let { put("lim", it) }
    }.toString()

    companion object {
        fun decode(raw: String?): MediaSourceRef? {
            if (raw.isNullOrBlank()) return null
            if (!raw.trimStart().startsWith("{")) {
                return MediaSourceRef(raw.trim(), null, 0, false)
            }
            return runCatching {
                val o = JSONObject(raw)
                MediaSourceRef(
                    pageUrl = o.optString("page"),
                    selector = o.optString("fmt").takeIf { it.isNotBlank() },
                    height = o.optInt("h", 0),
                    audioOnly = o.optBoolean("ao", false),
                    streamUrl = o.optString("stream").takeIf { it.isNotBlank() },
                    incognito = o.optBoolean("inc", false),
                    subtitles = MediaSubtitles.fromJson(o.optJSONArray("subs")),
                    subtitleFiles = o.optBoolean("subf", false),
                    sounds = MediaSounds.fromJson(o.optJSONArray("snd")),
                    soundKey = o.optString("sk").takeIf { it.isNotBlank() },
                    song = SongTags.fromJson(o.optJSONObject("song")),
                    quality = o.optString("q").takeIf { it.isNotBlank() },
                    placeholder = o.optString("ph").takeIf { it.isNotBlank() },
                    clip = MediaClip.fromJson(o.optJSONObject("clip")),
                    availableAt = o.optLong("at", 0L),
                    isLive = o.optBoolean("live", false),
                    recordLimitGb = if (o.isNull("lim")) null else o.optInt("lim")
                )
            }.getOrNull()?.takeIf { it.pageUrl.isNotBlank() }
        }
    }
}

data class MediaDownloadRequest(
    val title: String,
    val format: MediaFormat,
    val item: MediaItem,
    val cookies: String?,
    val userAgent: String?,
    val refererUrl: String?,
    val container: String,
    val incognito: Boolean = false,
    val subtitles: List<MediaSubtitle> = emptyList(),
    val subtitleFiles: Boolean = false,
    /** Only a stand-in is known as [title]; the video tools find out the real one. */
    val isTitleUnknown: Boolean = false,
    /** Only this part is saved. Null for the whole video. */
    val clip: MediaClip? = null
)
