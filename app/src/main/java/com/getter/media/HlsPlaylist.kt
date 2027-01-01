package com.getter.media

import java.net.URI
import java.net.URL
import java.util.Locale

data class HlsVariant(
    val uri: String,
    val bandwidth: Long,
    val averageBandwidth: Long,
    val width: Int,
    val height: Int,
    val frameRate: Double,
    val codecs: String?,
    val audioGroup: String?
)

data class HlsRendition(
    val type: String,
    val groupId: String,
    val name: String,
    val language: String?,
    val uri: String?,
    val isDefault: Boolean,
    val channels: String?
)

data class HlsMaster(
    val variants: List<HlsVariant>,
    val renditions: List<HlsRendition>
) {
    val audioRenditions: List<HlsRendition> get() = renditions.filter { it.type == "AUDIO" }

    fun audioFor(variant: HlsVariant): HlsRendition? {
        val group = audiosFor(variant)
        // Without an address, the sound is in the variant itself.
        return (group.firstOrNull { it.isDefault } ?: group.firstOrNull { it.uri == null } ?: group.firstOrNull())?.takeIf { it.uri != null }
    }

    private fun audiosFor(variant: HlsVariant): List<HlsRendition> =
        variant.audioGroup?.let { group -> audioRenditions.filter { it.groupId == group } }.orEmpty()

    /** The languages of [variant], the usual one first. Empty when there is no choice. */
    fun soundsFor(variant: HlsVariant): List<MediaSound> {
        val usual = audioFor(variant)
        val all = audiosFor(variant).sortedByDescending { if (usual != null) it == usual else it.uri == null }
        return all.map { soundOf(it, all) }.distinctBy { it.key }.takeIf { it.size > 1 }.orEmpty()
    }

    /** The smallest variant whose sound can't be had without its picture, and that sound. */
    fun soundOnlyInVideo(): Pair<HlsVariant, MediaSound>? {
        val variant = variants.filter { audiosFor(it).any { audio -> audio.uri == null } }.minByOrNull { it.bandwidth } ?: return null
        val sound = soundsFor(variant).firstOrNull { it.isInVideo } ?: return null
        val isApart = audioRenditions.any { it.uri != null && if (sound.lang != null) it.language == sound.lang else it.name == sound.name }
        return if (isApart) null else variant to sound
    }

    fun soundOf(rendition: HlsRendition, among: List<HlsRendition> = audioRenditions): MediaSound {
        val language = rendition.language?.takeIf { it.isNotBlank() }
        val isAlone = language != null && among.filter { it.groupId == rendition.groupId }.count { it.language == language } == 1
        return MediaSound(language, rendition.name.takeIf { it.isNotBlank() && !isAlone }, rendition.uri, isInVideo = rendition.uri == null)
    }
}

data class HlsKey(val method: String, val uri: String?, val iv: ByteArray?, val keyFormat: String?) {
    val isDrm: Boolean
        get() = method.startsWith("SAMPLE-AES", ignoreCase = true) ||
            (keyFormat != null && !keyFormat.equals("identity", ignoreCase = true))
    val isAes128: Boolean get() = method.equals("AES-128", ignoreCase = true)
}

data class HlsByteRange(val offset: Long, val length: Long) {
    val header: String get() = "bytes=$offset-${offset + length - 1}"

    companion object {
        /** Where the part begins that the server sent, or null if it doesn't say. */
        fun startIn(contentRange: String?): Long? =
            contentRange?.let { Regex("bytes\\s+(\\d+)-", RegexOption.IGNORE_CASE).find(it) }?.groupValues?.get(1)?.toLongOrNull()
    }
}

data class HlsInit(val uri: String, val byteRange: HlsByteRange?)

data class HlsSegment(
    val index: Int,
    val uri: String,
    val durationSec: Double,
    val byteRange: HlsByteRange?,
    val key: HlsKey?,
    val sequence: Long,
    val init: HlsInit?,
    val discontinuity: Int
)

data class HlsMediaPlaylist(
    val segments: List<HlsSegment>,
    val targetDurationSec: Double,
    val isEnded: Boolean,
    val playlistType: String?
) {
    val durationSec: Double get() = segments.sumOf { it.durationSec }
    val isLive: Boolean get() = !isEnded && !playlistType.equals("VOD", ignoreCase = true)

    /** Live, and older parts were already dropped. Without that, the end marker may just be missing. */
    val isSurelyLive: Boolean get() = isLive && (segments.firstOrNull()?.sequence ?: 0L) > 1L

    /** Whether nothing was added since [earlier]. Addresses may be signed anew each time, so they don't count. */
    fun hasSameEndAs(earlier: HlsMediaPlaylist): Boolean =
        segments.size == earlier.segments.size &&
            segments.lastOrNull()?.sequence == earlier.segments.lastOrNull()?.sequence &&
            segments.lastOrNull()?.durationSec == earlier.segments.lastOrNull()?.durationSec

    /** This list, with the pieces of [earlier] that were dropped from it since. */
    fun withDropped(earlier: HlsMediaPlaylist): HlsMediaPlaylist {
        val first = segments.firstOrNull()?.sequence ?: return earlier
        val dropped = earlier.segments.filter { it.sequence < first }
        if (dropped.isEmpty()) return this
        return copy(segments = (dropped + segments).mapIndexed { i, piece -> piece.copy(index = i) })
    }

    /**
     * The pieces in runs that share a start block, which [contentOf] reads. After an ad break a stream often goes
     * on with another one, and a video file can only have one.
     */
    fun runsWithOneInit(contentOf: (HlsInit) -> Any): List<List<HlsSegment>> {
        val known = HashMap<HlsInit, Any>()
        val runs = ArrayList<MutableList<HlsSegment>>()
        var current: Any? = null
        for (segment in segments) {
            val content = segment.init?.let { known.getOrPut(it) { contentOf(it) } }
            if (runs.isEmpty() || content != current) runs += ArrayList<HlsSegment>()
            current = content
            runs.last() += segment
        }
        return runs
    }

    val hasDrm: Boolean get() = segments.any { it.key?.isDrm == true }
    val isFragmentedMp4: Boolean get() = segments.any { it.init != null }
}

object HlsParser {

    fun isPlaylist(text: String): Boolean = text.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("#EXTM3U")

    fun isMaster(text: String): Boolean = text.contains("#EXT-X-STREAM-INF")

    fun parseMaster(text: String, baseUrl: String): HlsMaster {
        val variants = ArrayList<HlsVariant>()
        val renditions = ArrayList<HlsRendition>()
        var pendingAttrs: Map<String, String>? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-STREAM-INF:") -> pendingAttrs = parseAttributes(line.substringAfter(':'))
                line.startsWith("#EXT-X-MEDIA:") -> {
                    val a = parseAttributes(line.substringAfter(':'))
                    renditions += HlsRendition(
                        type = a["TYPE"].orEmpty().uppercase(Locale.ROOT),
                        groupId = a["GROUP-ID"].orEmpty(),
                        name = a["NAME"].orEmpty(),
                        language = a["LANGUAGE"]?.let(StreamSubtitles::shortCode),
                        uri = a["URI"]?.let { resolve(baseUrl, it) },
                        isDefault = a["DEFAULT"].equals("YES", ignoreCase = true),
                        channels = a["CHANNELS"]
                    )
                }
                line.startsWith("#") -> Unit
                else -> {
                    val a = pendingAttrs ?: continue
                    pendingAttrs = null
                    val res = a["RESOLUTION"]?.split('x', 'X')
                    variants += HlsVariant(
                        uri = resolve(baseUrl, line),
                        bandwidth = a["BANDWIDTH"]?.toLongOrNull() ?: 0L,
                        averageBandwidth = a["AVERAGE-BANDWIDTH"]?.toLongOrNull() ?: 0L,
                        width = res?.getOrNull(0)?.trim()?.toIntOrNull() ?: 0,
                        height = res?.getOrNull(1)?.trim()?.toIntOrNull() ?: 0,
                        frameRate = a["FRAME-RATE"]?.toDoubleOrNull() ?: 0.0,
                        codecs = a["CODECS"],
                        audioGroup = a["AUDIO"]
                    )
                }
            }
        }
        return HlsMaster(variants.distinctBy { it.uri }, renditions)
    }

    fun parseMedia(text: String, baseUrl: String): HlsMediaPlaylist {
        val segments = ArrayList<HlsSegment>()
        var targetDuration = 0.0
        var ended = false
        var playlistType: String? = null
        var sequence = 0L
        var pendingDuration = 0.0
        var pendingRange: HlsByteRange? = null
        var currentKey: HlsKey? = null
        var currentInit: HlsInit? = null
        var discontinuity = 0
        val nextOffsetByUri = HashMap<String, Long>()
        var pendingRangeRaw: Pair<Long, Long?>? = null

        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTINF:") ->
                    pendingDuration = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                line.startsWith("#EXT-X-TARGETDURATION:") ->
                    targetDuration = line.substringAfter(':').trim().toDoubleOrNull() ?: 0.0
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                    sequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                line.startsWith("#EXT-X-PLAYLIST-TYPE:") ->
                    playlistType = line.substringAfter(':').trim()
                line.startsWith("#EXT-X-ENDLIST") -> ended = true
                line.startsWith("#EXT-X-DISCONTINUITY") && !line.startsWith("#EXT-X-DISCONTINUITY-SEQUENCE") ->
                    discontinuity++
                line.startsWith("#EXT-X-BYTERANGE:") -> {
                    val v = line.substringAfter(':').trim()
                    val len = v.substringBefore('@').toLongOrNull()
                    val off = if (v.contains('@')) v.substringAfter('@').toLongOrNull() else null
                    pendingRangeRaw = if (len != null) len to off else null
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val a = parseAttributes(line.substringAfter(':'))
                    val method = a["METHOD"].orEmpty().uppercase(Locale.ROOT)
                    currentKey = if (method == "NONE" || method.isEmpty()) {
                        null
                    } else {
                        HlsKey(
                            method = method,
                            uri = a["URI"]?.let { resolve(baseUrl, it) },
                            iv = a["IV"]?.let { parseHexIv(it) },
                            keyFormat = a["KEYFORMAT"]
                        )
                    }
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val a = parseAttributes(line.substringAfter(':'))
                    val uri = a["URI"]?.let { resolve(baseUrl, it) }
                    currentInit = uri?.let { u ->
                        val range = a["BYTERANGE"]?.let { br ->
                            val len = br.substringBefore('@').toLongOrNull()
                            val off = if (br.contains('@')) br.substringAfter('@').toLongOrNull() ?: 0L else 0L
                            len?.let { HlsByteRange(off, it) }
                        }
                        HlsInit(u, range)
                    }
                }
                line.startsWith("#") -> Unit
                else -> {
                    val uri = resolve(baseUrl, line)
                    pendingRange = pendingRangeRaw?.let { (len, off) ->
                        val start = off ?: nextOffsetByUri[uri] ?: 0L
                        nextOffsetByUri[uri] = start + len
                        HlsByteRange(start, len)
                    }
                    segments += HlsSegment(
                        index = segments.size,
                        uri = uri,
                        durationSec = pendingDuration,
                        byteRange = pendingRange,
                        key = currentKey,
                        sequence = sequence + segments.size,
                        init = currentInit,
                        discontinuity = discontinuity
                    )
                    pendingDuration = 0.0
                    pendingRange = null
                    pendingRangeRaw = null
                }
            }
        }
        return HlsMediaPlaylist(segments, targetDuration, ended, playlistType)
    }

    fun parseAttributes(s: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var i = 0
        val n = s.length
        while (i < n) {
            while (i < n && (s[i] == ',' || s[i] == ' ')) i++
            val eq = s.indexOf('=', i)
            if (eq < 0) break
            val key = s.substring(i, eq).trim().uppercase(Locale.ROOT)
            i = eq + 1
            val value: String
            if (i < n && s[i] == '"') {
                val close = s.indexOf('"', i + 1)
                value = if (close < 0) s.substring(i + 1) else s.substring(i + 1, close)
                i = if (close < 0) n else close + 1
            } else {
                val comma = s.indexOf(',', i)
                value = if (comma < 0) s.substring(i) else s.substring(i, comma)
                i = if (comma < 0) n else comma
            }
            if (key.isNotEmpty()) out[key] = value.trim()
        }
        return out
    }

    private fun parseHexIv(raw: String): ByteArray? {
        val hex = raw.trim().removePrefix("0x").removePrefix("0X")
        if (hex.isEmpty() || hex.length > 32) return null
        val padded = hex.padStart(32, '0')
        return runCatching { ByteArray(16) { padded.substring(it * 2, it * 2 + 2).toInt(16).toByte() } }.getOrNull()
    }

    fun resolve(base: String, ref: String): String {
        val r = ref.trim()
        if (r.startsWith("http://", true) || r.startsWith("https://", true)) return r
        return runCatching { URL(URL(base), r).toString() }.getOrElse {
            runCatching { URI(base).resolve(r).toString() }.getOrDefault(r)
        }
    }

    fun sequenceIv(sequence: Long): ByteArray {
        val iv = ByteArray(16)
        var v = sequence
        for (i in 15 downTo 8) {
            iv[i] = (v and 0xFF).toByte()
            v = v ushr 8
        }
        return iv
    }
}
