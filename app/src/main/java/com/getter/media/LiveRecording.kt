package com.getter.media

import org.json.JSONArray
import org.json.JSONObject

/** A file with pieces that follow each other. [init] is the start block it was begun with. */
internal class LivePart(
    val file: String,
    val init: String?,
    var length: Long = 0L,
    var seconds: Double = 0.0,
    /** The next piece doesn't fit behind this part. */
    var isClosed: Boolean = false,
    /** Made ready for joining; [file] is gone then. */
    var ready: String? = null
)

/**
 * What was recorded in one go. After a pause a new section begins. The sound is recorded from a bit before the
 * picture; [early] says how many seconds that are for each track, by the lengths in the playlists.
 */
internal class LiveSection(
    val early: Map<String, Double>,
    val parts: Map<String, MutableList<LivePart>>,
    /** Like [early], but measured in the finished files. */
    var skip: Map<String, Double>? = null
)

/** Everything that was recorded so far. */
internal class LiveRecording(
    val sections: MutableList<LiveSection> = ArrayList(),
    /** The number of the last piece of each track. */
    val last: MutableMap<String, Long> = HashMap(),
    /** The address of the sound, when only the stream itself tells it. */
    var soundUrl: String? = null
) {
    val bytes: Long get() = sections.sumOf { section -> section.parts.values.sumOf { parts -> parts.sumOf { it.length } } }

    fun seconds(track: String): Double = sections.sumOf { section -> section.parts[track].orEmpty().sumOf { it.seconds } }

    /** Whether the recording can go on in the same section, without a gap. */
    fun canGoOn(playlists: Map<String, HlsMediaPlaylist>): Boolean =
        sections.isNotEmpty() && playlists.keys == sections.last().parts.keys && playlists.all { (track, playlist) ->
            last[track]?.let { LivePlan.newPieces(playlist, it) } != null
        }

    fun startSection(playlists: Map<String, HlsMediaPlaylist>) {
        val starts = LivePlan.start(playlists.values.toList())
        val early = HashMap<String, Double>()
        playlists.entries.forEachIndexed { i, (track, playlist) ->
            early[track] = starts[i].early
            last[track] = playlist.segments[starts[i].index].sequence - 1
        }
        sections += LiveSection(early, playlists.keys.associateWith { ArrayList() })
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("last", JSONObject(last.toMap()))
        soundUrl?.let { put("sound", it) }
        put("sections", JSONArray(sections.map { section ->
            JSONObject().apply {
                put("early", JSONObject(section.early))
                section.skip?.let { put("skip", JSONObject(it)) }
                put("parts", JSONObject(section.parts.mapValues { (_, parts) -> JSONArray(parts.map(::partToJson)) }))
            }
        }))
    }

    private fun partToJson(part: LivePart) = JSONObject().apply {
        put("f", part.file)
        part.init?.let { put("i", it) }
        put("l", part.length)
        put("s", part.seconds)
        if (part.isClosed) put("c", true)
        part.ready?.let { put("r", it) }
    }

    companion object {
        fun fromJson(json: JSONObject): LiveRecording {
            fun text(o: JSONObject, key: String) = o.optString(key).takeIf { it.isNotBlank() }
            fun numbers(o: JSONObject): Map<String, Double> = o.keys().asSequence().associateWith { o.getDouble(it) }
            val listed = json.getJSONArray("sections")
            val sections = (0 until listed.length()).map { listed.getJSONObject(it) }.mapTo(ArrayList()) { section ->
                val tracks = section.getJSONObject("parts")
                val parts = tracks.keys().asSequence().associateWith { track ->
                    val list = tracks.getJSONArray(track)
                    (0 until list.length()).map { list.getJSONObject(it) }.mapTo(ArrayList<LivePart>()) { o ->
                        LivePart(o.getString("f"), text(o, "i"), o.getLong("l"), o.getDouble("s"), o.optBoolean("c"), text(o, "r"))
                    }
                }
                LiveSection(numbers(section.getJSONObject("early")), parts, section.optJSONObject("skip")?.let(::numbers))
            }
            val last = json.getJSONObject("last")
            return LiveRecording(sections, last.keys().asSequence().associateWithTo(HashMap()) { last.getLong(it) }, text(json, "sound"))
        }
    }
}

internal object LivePlan {
    /** Players begin this many pieces before the end of a live stream too. */
    private const val PIECES_BEFORE_NOW = 3

    class Start(val index: Int, val early: Double)

    /**
     * Where to begin in each of [playlists], the first of which is the picture. While a stream still has all of its
     * pieces that is the beginning, else it is now. The others begin a bit earlier, so that no sound is missing.
     */
    fun start(playlists: List<HlsMediaPlaylist>): List<Start> {
        val hasAll = playlists.all { (it.segments.firstOrNull()?.sequence ?: 0L) <= 1L }
        if (hasAll || playlists.none { it.isLive }) return playlists.map { Start(0, 0.0) }
        val picture = playlists[0].segments
        val first = (picture.size - PIECES_BEFORE_NOW).coerceAtLeast(0)
        val length = picture.drop(first).sumOf { it.durationSec }
        return listOf(Start(first, 0.0)) + playlists.drop(1).map { playlist ->
            var index = playlist.segments.size
            var sum = 0.0
            while (index > 0 && sum < length) sum += playlist.segments[--index].durationSec
            if (index > 0) sum += playlist.segments[--index].durationSec
            Start(index, sum - length)
        }
    }

    /** The pieces after number [last]. Null when some of them are gone already, or when the stream began anew. */
    fun newPieces(playlist: HlsMediaPlaylist, last: Long): List<HlsSegment>? {
        val newest = playlist.segments.lastOrNull()?.sequence ?: return emptyList()
        // Servers sometimes send a list that is a bit old.
        if (newest < last - playlist.segments.size) return null
        val pieces = playlist.segments.filter { it.sequence > last }
        return pieces.takeIf { it.isEmpty() || it.first().sequence == last + 1 }
    }

    /** What to use of a sound part: leave out [skip] seconds, then take [length]. The next part follows after [duration]. */
    data class Cut(val skip: Double, val length: Double, val duration: Double)

    /** Makes sound parts that last [seconds] fit a picture of [total] seconds, leaving out the first [skip]. Null for parts that aren't needed. */
    fun cutSound(seconds: List<Double>, skip: Double, total: Double): List<Cut?> {
        var toSkip = skip.coerceAtLeast(0.0)
        var left = total
        val cuts = seconds.map { length ->
            val skipped = minOf(toSkip, length)
            toSkip -= skipped
            val used = minOf(length - skipped, left)
            if (used < 0.01) return@map null
            left -= used
            Cut(skipped, used, used)
        }.toMutableList()
        // What comes after the sound has to begin when the picture does.
        val end = cuts.indexOfLast { it != null }
        if (end >= 0) cuts[end] = cuts[end]!!.let { it.copy(duration = it.duration + left) }
        return cuts
    }

    /** The measured difference counts, unless the files use clocks that have nothing to do with each other. */
    fun skipOf(listed: Double, measured: Double?, tolerance: Double): Double =
        (measured?.takeIf { kotlin.math.abs(it - listed) <= tolerance } ?: listed).coerceAtLeast(0.0)
}
