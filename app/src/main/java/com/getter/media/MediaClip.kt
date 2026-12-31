package com.getter.media

import java.util.Locale
import org.json.JSONObject

/** The part of a video to save. Without an [endSec], it goes on to the end. */
data class MediaClip(
    val startSec: Int,
    val endSec: Int?,
    /** How long the whole video is. 0 when it isn't known. */
    val videoSec: Int = 0
) : java.io.Serializable {
    /** How much of the video it is, from 0 to 1, or null when that isn't known. */
    val share: Double?
        get() = if (videoSec <= 0) null else (((endSec ?: videoSec) - startSec).toDouble() / videoSec).coerceIn(0.0, 1.0)

    /** Goes into the file name, so that several parts of one video don't get the same one. */
    val nameSuffix: String
        get() = " (" + clock(startSec).replace(':', '.') + "-" + (endSec?.let { clock(it).replace(':', '.') } ?: "end") + ")"

    fun isSamePartAs(other: MediaClip?): Boolean = other != null && startSec == other.startSec && endSec == other.endSec

    fun toJson(): JSONObject = JSONObject().put("s", startSec).put("e", endSec).put("of", videoSec)

    companion object {
        fun fromJson(json: JSONObject?): MediaClip? = json?.let {
            MediaClip(it.optInt("s"), if (it.isNull("e")) null else it.optInt("e"), it.optInt("of"))
        }

        /** The part between two times, or null when that is the whole video. */
        fun of(startSec: Int, endSec: Int?, videoSec: Int): MediaClip? {
            val end = endSec?.takeIf { videoSec <= 0 || it < videoSec }
            return if (startSec <= 0 && end == null) null else MediaClip(startSec.coerceAtLeast(0), end, videoSec)
        }

        private val sounds = setOf("mp3", "m4a", "ogg", "opus", "flac", "wav")
        // FFmpeg finds no exact places in others, such as .ts.
        private val videos = setOf("mp4", "m4v", "mov", "mkv", "webm", "avi", "flv", "3gp")

        /** Whether a part can be cut out of a file with this name. */
        fun canCut(fileName: String): Boolean = extensionOf(fileName).let { it in sounds || it in videos }

        fun isSound(fileName: String): Boolean = extensionOf(fileName) in sounds

        /** What a part of the file is saved as: the same, unless Getter can't write that. */
        fun containerFor(fileName: String): String = extensionOf(fileName).takeIf { it !in setOf("avi", "flv", "3gp") } ?: "mkv"

        private fun extensionOf(fileName: String) = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)

        /** How sound of the kind [codec] is saved without converting it, or null when [wanted] is something else. */
        fun soundExtension(wanted: String, codec: String?): String? {
            if (wanted == "mp3") return wanted
            val kept = when {
                codec == null -> null
                codec.startsWith("mp4a", ignoreCase = true) || codec.equals("aac", ignoreCase = true) -> "m4a"
                codec.startsWith("opus", ignoreCase = true) -> "opus"
                codec.startsWith("mp3", ignoreCase = true) -> "mp3"
                else -> null
            }
            // "opus" stands for the best sound, whatever that is.
            return kept?.takeIf { wanted == "opus" || wanted == it }
        }

        /** Whether there is a part to save between the two times. */
        fun isPossible(startSec: Int, endSec: Int?, videoSec: Int): Boolean =
            (endSec == null || endSec > startSec) && (videoSec <= 0 || startSec < videoSec)

        /** 83 becomes "1:23". */
        fun clock(sec: Int): String {
            val rest = "%02d:%02d".format(Locale.ROOT, sec / 60 % 60, sec % 60)
            return if (sec >= 3600) "${sec / 3600}:$rest" else rest.removePrefix("0")
        }

        /** Puts the colons into what is typed, so that digits are enough: "123" becomes "1:23". */
        fun typed(text: String): String {
            val digits = text.filter { it in '0'..'9' }.trimStart('0').takeLast(6)
            if (digits.isEmpty()) return ""
            val padded = digits.padStart(3, '0')
            val hours = padded.dropLast(4)
            val minutes = padded.dropLast(2).takeLast(2)
            return (if (hours.isEmpty()) "" else "$hours:") + minutes + ":" + padded.takeLast(2)
        }

        /** The seconds of a time such as "1:23", or null when it is empty. */
        fun seconds(clock: String): Int? =
            if (clock.isBlank()) null else clock.split(':').fold(0) { sum, part -> sum * 60 + (part.toIntOrNull() ?: 0) }
    }
}

/** The pieces of a stream that a part needs, and when the first of them starts in the video. */
internal data class StreamPieces(val playlist: HlsMediaPlaylist, val startSec: Double)

/** The pieces with anything between [fromSec] and [toSec] in them, or null without any. */
internal fun HlsMediaPlaylist.piecesBetween(fromSec: Double, toSec: Double?): StreamPieces? {
    var at = 0.0
    var start: Double? = null
    val picked = segments.filter { segment ->
        val from = at
        at += segment.durationSec
        val isIn = at > fromSec + 0.001 && (toSec == null || from < toSec)
        if (isIn && start == null) start = from
        isIn
    }
    return start?.let { StreamPieces(copy(segments = picked), it) }
}

/** Moves the times of .srt subtitles so that they fit a part that begins at [fromSec]. Empty when nothing is said in it. */
internal fun cutSrt(text: String, fromSec: Double, toSec: Double?): String {
    fun ms(hours: String, minutes: String, seconds: String, millis: String) =
        ((hours.toLong() * 60 + minutes.toLong()) * 60 + seconds.toLong()) * 1000 + millis.toLong()
    fun time(ms: Long) = "%02d:%02d:%02d,%03d".format(Locale.ROOT, ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
    val from = (fromSec * 1000).toLong()
    val to = toSec?.let { (it * 1000).toLong() } ?: Long.MAX_VALUE
    val out = StringBuilder()
    var number = 0
    for (block in text.replace("\r\n", "\n").split(Regex("\n{2,}"))) {
        val lines = block.trim('\n').lines()
        val at = lines.indexOfFirst { "-->" in it }
        val times = lines.getOrNull(at)?.let { srtTimes.find(it) }?.groupValues ?: continue
        val start = ms(times[1], times[2], times[3], times[4])
        val end = ms(times[5], times[6], times[7], times[8])
        if (end <= from || start >= to) continue
        out.append(++number).append('\n')
        out.append(time(maxOf(0L, start - from))).append(" --> ").append(time(minOf(end, to) - from)).append('\n')
        lines.drop(at + 1).forEach { out.append(it).append('\n') }
        out.append('\n')
    }
    return out.toString()
}

private val srtTimes = Regex("""(\d+):(\d\d):(\d\d)[,.](\d{3})\s*-->\s*(\d+):(\d\d):(\d\d)[,.](\d{3})""")
