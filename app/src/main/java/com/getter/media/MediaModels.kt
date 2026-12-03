package com.getter.media

import org.json.JSONObject
import java.util.Locale

/** How a media task is downloaded (stored in the task's `downloadMode` column). */
object MediaDownloadMode {
    /** HLS stream: our own parallel segment engine (AES-128, byte ranges, fMP4, disguised segments), then FFmpeg */
    const val HLS = "MEDIA_HLS"
    /** One or two plain HTTP streams (separate video + audio), fetched in parallel ranges, then FFmpeg */
    const val HTTP = "MEDIA_HTTP"
    /** Anything else (DASH, segmented protocols): yt-dlp downloads it, with FFmpeg merging */
    const val YTDLP = "MEDIA_YTDLP"

    fun isMedia(mode: String?): Boolean = mode == HLS || mode == HTTP || mode == YTDLP
}

enum class StreamKind { HLS, DASH, PROGRESSIVE }

/** A media request seen while a page loads (network or page script). */
data class SniffedMedia(
    val url: String,
    val kind: StreamKind,
    val pageUrl: String,
    val pageTitle: String,
    /** Request headers the page's player used (Referer, Origin, custom auth headers) */
    val headers: Map<String, String>,
    val mimeType: String?,
    val detectedAt: Long = System.currentTimeMillis(),
    val durationSec: Double = 0.0
) {
    val key: String get() = MediaSniffer.dedupeKey(url)
}

/** One downloadable choice in the format list. */
data class MediaFormat(
    val id: String,
    /** Video (or audio-only) stream URL; for yt-dlp-only formats the page / manifest URL */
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
    /** yt-dlp format selector for re-extraction and for yt-dlp downloads ("137+140") */
    val ytdlpSelector: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val note: String? = null,
    val source: String = "yt-dlp"
) {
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

/** A video found on a page, with its formats. */
data class MediaItem(
    val title: String,
    val pageUrl: String,
    val thumbnailUrl: String?,
    val durationSec: Double,
    val formats: List<MediaFormat>,
    val extractor: String,
    val drmProtected: Boolean = false
) {
    val videoFormats: List<MediaFormat> get() = formats.filterNot { it.isAudioOnly }
    val audioFormats: List<MediaFormat> get() = formats.filter { it.isAudioOnly }
}

/**
 * What a media task was made from, kept in its `extractorSourceUrl` column, so an expired stream link
 * can be found again on the page in the same quality.
 */
data class MediaSourceRef(
    val pageUrl: String,
    val selector: String?,
    val height: Int,
    val audioOnly: Boolean,
    val streamUrl: String? = null
) {
    fun encode(): String = JSONObject().apply {
        put("page", pageUrl)
        selector?.let { put("fmt", it) }
        put("h", height)
        put("ao", audioOnly)
        streamUrl?.let { put("stream", it) }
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
                    streamUrl = o.optString("stream").takeIf { it.isNotBlank() }
                )
            }.getOrNull()?.takeIf { it.pageUrl.isNotBlank() }
        }
    }
}

/** Everything needed to queue a media download. */
data class MediaDownloadRequest(
    val title: String,
    val format: MediaFormat,
    val item: MediaItem,
    val cookies: String?,
    val userAgent: String?,
    val refererUrl: String?,
    /** Final container / extension: mp4, mkv, m4a, mp3, … */
    val container: String
)
