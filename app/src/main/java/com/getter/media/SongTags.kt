package com.getter.media

import java.text.Normalizer
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** What a music player shows about a sound file. */
data class SongTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val year: String? = null,
    /** The position in the album. */
    val track: Int = 0,
    val coverUrl: String? = null
) {
    /** What is missing here is taken from [other]. */
    fun orElse(other: SongTags?): SongTags = if (other == null) this else SongTags(
        title = title ?: other.title,
        artist = artist ?: other.artist,
        album = album ?: other.album,
        albumArtist = albumArtist ?: other.albumArtist,
        year = year ?: other.year,
        track = if (track > 0) track else other.track,
        coverUrl = coverUrl ?: other.coverUrl
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("t", title); put("a", artist); put("al", album); put("aa", albumArtist); put("y", year); put("c", coverUrl)
        if (track > 0) put("n", track)
    }

    companion object {
        /** The parts of a video's description that [from] reads, as the video tools name them. */
        const val FIELDS = "title,track,artist,artists,creator,creators,album,album_artist,album_artists,release_year,release_date,upload_date," +
            "track_number,uploader,channel,categories,thumbnail,extractor_key"

        fun fromJson(json: JSONObject?): SongTags? = json?.let {
            SongTags(text(it, "t"), text(it, "a"), text(it, "al"), text(it, "aa"), text(it, "y"), it.optInt("n", 0), text(it, "c"))
        }

        /** Reads the video tools' description of a video. Of songs, sites name artist and album; else they come from the title. */
        fun from(info: JSONObject): SongTags {
            // Of a page nobody knows, the only date is the file's own, and its sounds are numbered.
            val isPlainPage = text(info, "extractor_key")?.lowercase(Locale.ROOT) in MediaExtractor.plainPageExtractors
            val fullTitle = text(info, "title")?.let { if (isPlainPage) it.removeSuffix(" (1)") else it }
            val channel = (text(info, "channel") ?: text(info, "uploader"))?.removeSuffix(" - Topic")
            val namedArtist = names(info, "artists") ?: text(info, "artist") ?: names(info, "creators") ?: text(info, "creator")
            val track = text(info, "track")
            val isMusic = (0 until (info.optJSONArray("categories")?.length() ?: 0)).any { info.optJSONArray("categories")?.optString(it) == "Music" }
            val (artist, title) = when {
                namedArtist != null -> namedArtist to (track ?: fullTitle?.let { split(it, namedArtist, isMusic)?.second ?: it })
                fullTitle != null -> split(fullTitle, channel, isMusic) ?: (channel to fullTitle)
                else -> channel to track
            }
            return SongTags(
                title = title?.let { if (isMusic && track == null) withoutVideoWords(it) else it },
                artist = artist,
                album = text(info, "album"),
                albumArtist = names(info, "album_artists") ?: text(info, "album_artist"),
                year = (text(info, "release_year") ?: text(info, "release_date") ?: text(info, "upload_date").takeUnless { isPlainPage })?.take(4)?.takeIf { it.length == 4 },
                track = info.optInt("track_number", 0),
                coverUrl = text(info, "thumbnail")?.takeIf { it.startsWith("http") }
            )
        }

        /**
         * Splits "Artist - Song", also when it is the other way round. [channel] tells which side the artist is; without
         * its help only titles of music are split, as others use the dash for anything.
         */
        private fun split(title: String, channel: String?, isMusic: Boolean): Pair<String, String>? {
            val parts = title.split(Regex("\\s[-\u2013\u2014]\\s"), limit = 2).map { it.trim() }
            if (parts.size < 2 || parts.any { it.isEmpty() }) return null
            val (left, right) = parts
            val names = channel?.let(::namesIn).orEmpty()
            return when {
                namesIn(left).any { it in names } -> left to right
                namesIn(right).any { it in names } -> right to left
                isMusic -> left to right
                else -> null
            }
        }

        private val betweenNames = Regex("\\s*[,&()\\[\\]]\\s*|\\s+(?:x|feat\\.?|ft\\.?)\\s+", RegexOption.IGNORE_CASE)

        /** The whole [text] and each artist in it. Only whole names count, as "Muse" is also a part of "Museum". */
        private fun namesIn(text: String): Set<String> =
            (betweenNames.split(text) + text).map { plain(it).removeSuffix("vevo") }.filter { it.length > 1 }.toSet()

        /** Letters and digits only, without accents: "Arcángel" and "ArcangelVEVO" are the same artist. */
        private fun plain(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFD).lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

        private val videoWords = Regex(
            "\\s*[(\\[][^()\\[\\]]*\\b(official|oficial|video|videoclip|lyrics?|audio|visuali[sz]er|4k|hd|hq|m/?v)\\b[^()\\[\\]]*[)\\]]",
            RegexOption.IGNORE_CASE
        )

        /** "Song (Official Video) [4K]" becomes "Song"; "(Live)" and "(feat. …)" say something about the song and stay. */
        private fun withoutVideoWords(title: String): String = title.replace(videoWords, "").trim().ifBlank { title }

        private fun names(json: JSONObject, key: String): String? {
            val list: JSONArray = json.optJSONArray(key) ?: return null
            return (0 until list.length()).map { list.optString(it) }.filter { it.isNotBlank() && it != "null" }.distinct().joinToString(", ").ifBlank { null }
        }

        private fun text(json: JSONObject, key: String): String? =
            if (json.isNull(key)) null else json.optString(key).trim().takeIf { it.isNotBlank() && it != "NA" }
    }
}
