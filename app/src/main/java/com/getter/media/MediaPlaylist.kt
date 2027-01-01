package com.getter.media

import org.json.JSONObject
import java.net.URI
import java.util.Locale

/** One video (or a nested list, such as a channel's Videos tab) in a playlist read by the video tools. */
data class MediaPlaylistEntry(
    val url: String,
    val title: String,
    // 1-based position in the playlist, used to number files.
    val index: Int,
    val durationSec: Double,
    val thumbnailUrl: String?,
    // A list inside the list: it is opened, not downloaded.
    val isPlaylist: Boolean,
    // Private or deleted videos are listed but can't be picked.
    val available: Boolean
)

data class MediaPlaylist(
    val title: String,
    val pageUrl: String,
    val uploader: String?,
    val entries: List<MediaPlaylistEntry>,
    // The site has more entries than Getter has listed so far.
    val truncated: Boolean,
    // How many entries the site says the playlist has (0 when it doesn't say).
    val totalCount: Int = 0,
    // Position to list from to get the next page, or null when everything is listed.
    val nextStart: Int? = null
) {
    val videos: List<MediaPlaylistEntry> get() = entries.filter { !it.isPlaylist }
    val downloadable: List<MediaPlaylistEntry> get() = entries.filter { !it.isPlaylist && it.available }
}

/** What the person chose for a whole playlist. [maxHeight] 0 means the best quality offered. */
data class MediaPlaylistOptions(
    val maxHeight: Int,
    val audioOnly: Boolean,
    // mp4 / mkv for video. For audio m4a or mp3, or opus for the best sound, whatever it is saved as in the end.
    val container: String,
    val useFolder: Boolean,
    val numberFiles: Boolean,
    /** The part that is saved of each video. Null for all of it. */
    val clip: MediaClip? = null
) {
    companion object {
        fun of(
            maxHeight: Int,
            audioOnly: Boolean,
            videoContainer: String,
            audioFormat: AudioOutputFormat,
            useFolder: Boolean = true,
            numberFiles: Boolean = true,
            clip: MediaClip? = null
        ) =
            MediaPlaylistOptions(
                maxHeight = if (audioOnly) 0 else maxHeight,
                audioOnly = audioOnly,
                container = if (!audioOnly) videoContainer else when (audioFormat) {
                    AudioOutputFormat.ORIGINAL -> "opus"
                    AudioOutputFormat.M4A -> "m4a"
                    AudioOutputFormat.MP3 -> "mp3"
                },
                useFolder = useFolder,
                numberFiles = numberFiles,
                clip = clip
            )
    }
}

object MediaPlaylists {
    const val MAX_ENTRIES = 500

    /** More downloads than this aren't started without asking. */
    const val MANY_ENTRIES = 50

    private val refTypes = setOf("url", "url_transparent", "playlist")
    private val unavailableTitle = Regex("""^\[(private|deleted|unavailable)( video)?]$""", RegexOption.IGNORE_CASE)

    /** The link names a playlist next to a single video (for example `watch?v=…&list=…`). */
    fun hasPlaylistHint(url: String): Boolean {
        val query = runCatching { URI(url).rawQuery }.getOrNull() ?: return false
        return query.split('&').any { part ->
            val key = part.substringBefore('=')
            val value = part.substringAfter('=', "")
            key == "list" && value.isNotBlank()
        }
    }

    private val listFolders = setOf("playlist", "playlists", "sets", "album", "albums", "showcase")
    private val channelFolders = setOf("channel", "c", "user")

    private fun pathParts(url: String): List<String> =
        runCatching { URI(url.trim()).path }.getOrNull().orEmpty().split('/').filter { it.isNotEmpty() }

    /** All videos of a YouTube channel, for example youtube.com/@name. */
    fun isChannel(url: String): Boolean {
        val host = runCatching { URI(url.trim()).host }.getOrNull()?.lowercase(Locale.ROOT) ?: return false
        if (host != "youtube.com" && !host.endsWith(".youtube.com")) return false
        val parts = pathParts(url)
        val first = parts.firstOrNull() ?: return false
        return (first.length > 1 && first.startsWith("@")) || (first in channelFolders && parts.size > 1)
    }

    /** The link leads to several videos and not to one of them, such as youtube.com/playlist or soundcloud.com/x/sets/y. */
    fun isPlaylistOnly(url: String): Boolean {
        if (isChannel(url)) return true
        val parts = pathParts(url)
        if (hasPlaylistHint(url) && parts.lastOrNull() == "playlist") return true
        val folder = parts.indexOfFirst { it.lowercase(Locale.ROOT) in listFolders }
        // vimeo.com/showcase/1/video/2 is one video of a list.
        return folder >= 0 && folder < parts.lastIndex && "video" !in parts.drop(folder + 1)
    }

    /** Where to read the videos of a list: the front page of a channel only has its sections. */
    fun listingUrl(url: String): String {
        if (!isChannel(url)) return url
        val parts = pathParts(url)
        val nameParts = if (parts.first().startsWith("@")) 1 else 2
        return if (parts.size > nameParts) url else "https://www.youtube.com/" + parts.joinToString("/") + "/videos"
    }

    /** What the songs of an album have in common, or null when [playlist] isn't one. */
    fun albumOf(playlist: MediaPlaylist): SongTags? {
        val isYouTubeAlbum = playlist.title.startsWith("Album - ") || "list=OLAK5uy_" in playlist.pageUrl
        if (!isYouTubeAlbum && pathParts(playlist.pageUrl).none { it.equals("album", ignoreCase = true) }) return null
        val name = playlist.title.removePrefix("Album - ").trim()
        return if (name.isBlank()) null else SongTags(album = name)
    }

    private fun isPlaylistJson(json: JSONObject): Boolean =
        json.optJSONArray("entries") != null && json.optString("_type") in setOf("playlist", "multi_video")

    private fun isRef(entry: JSONObject): Boolean = entry.optString("_type") in refTypes

    /** yt-dlp listed entries without reading them (flat listing), so they must be offered as a playlist. */
    fun hasUnresolvedEntries(json: JSONObject): Boolean {
        if (!isPlaylistJson(json)) return false
        val entries = json.optJSONArray("entries") ?: return false
        return (0 until entries.length()).any { i -> entries.optJSONObject(i)?.let(::isRef) == true }
    }

    /** Reads one page of a listing; [start] is the 1-based position of its first entry. */
    fun parse(json: JSONObject, inputUrl: String, start: Int = 1): MediaPlaylist? {
        if (!isPlaylistJson(json)) return null
        val raw = json.optJSONArray("entries") ?: return null
        // Flat listings don't number their entries; yt-dlp reports which positions it returned.
        val positions = json.optJSONArray("requested_entries")
        val entries = ArrayList<MediaPlaylistEntry>()
        val seen = HashSet<String>()
        for (i in 0 until raw.length()) {
            val e = raw.optJSONObject(i) ?: continue
            val url = entryUrl(e) ?: continue
            if (!seen.add(url)) continue
            val title = text(e, "title")
            val ieKey = e.optString("ie_key").lowercase(Locale.ROOT)
            val isList = e.optString("_type") == "playlist" ||
                ieKey.endsWith("tab") || ieKey.endsWith("playlist") || ieKey.endsWith("album") || ieKey.endsWith("channel")
            val availability = e.optString("availability").lowercase(Locale.ROOT)
            val available = availability != "private" && (title == null || !unavailableTitle.matches(title.trim()))
            val index = e.optInt("playlist_index", 0).takeIf { it > 0 }
                ?: positions?.optInt(i, 0)?.takeIf { it > 0 }
                ?: (start + i)
            entries += MediaPlaylistEntry(
                url = url,
                title = title ?: "",
                index = index,
                durationSec = e.optDouble("duration", 0.0).takeIf { it.isFinite() && it > 0 } ?: 0.0,
                thumbnailUrl = thumbnail(e),
                isPlaylist = isList,
                available = available
            )
        }
        if (entries.isEmpty()) return null
        val reported = json.optInt("playlist_count", 0)
        val listedUpTo = start - 1 + raw.length()
        val more = raw.length() >= MAX_ENTRIES || reported > listedUpTo
        return MediaPlaylist(
            title = text(json, "title") ?: text(json, "playlist_title") ?: "",
            pageUrl = json.optString("webpage_url").takeIf { it.startsWith("http") } ?: inputUrl,
            uploader = text(json, "uploader") ?: text(json, "channel"),
            entries = entries,
            truncated = more,
            totalCount = reported,
            nextStart = if (more) listedUpTo + 1 else null
        )
    }

    /** Adds the next page of a listing to what is already listed. */
    fun append(listed: MediaPlaylist, page: MediaPlaylist): MediaPlaylist {
        val known = listed.entries.mapTo(HashSet()) { it.url }
        val added = page.entries.filter { it.url !in known }
        return listed.copy(
            entries = listed.entries + added,
            truncated = page.truncated,
            totalCount = maxOf(listed.totalCount, page.totalCount),
            // A page that added nothing new would ask for itself again; stop there.
            nextStart = if (added.isEmpty()) null else page.nextStart
        )
    }

    private fun text(o: JSONObject, key: String): String? =
        o.optString(key).takeIf { o.has(key) && !o.isNull(key) && it.isNotBlank() && it != "null" }

    private fun entryUrl(e: JSONObject): String? {
        listOf("webpage_url", "url", "original_url").forEach { key ->
            text(e, key)?.takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let { return it }
        }
        val id = text(e, "id") ?: return null
        return when (e.optString("ie_key")) {
            "Youtube" -> "https://www.youtube.com/watch?v=$id"
            else -> null
        }
    }

    private fun thumbnail(e: JSONObject): String? {
        text(e, "thumbnail")?.takeIf { it.startsWith("http") }?.let { return it }
        val list = e.optJSONArray("thumbnails") ?: return null
        for (i in list.length() - 1 downTo 0) {
            list.optJSONObject(i)?.let { text(it, "url") }?.takeIf { it.startsWith("http") }?.let { return it }
        }
        return null
    }

    /**
     * yt-dlp format rule for one playlist video. MP4 prefers H.264 + AAC so the file plays everywhere;
     * MKV takes whatever is best. The downloader adds its own looser fallback after this rule.
     */
    fun selectorFor(maxHeight: Int, audioOnly: Boolean, container: String): String {
        if (audioOnly) return if (container == "m4a") "ba[ext=m4a]/ba/b" else "ba/b"
        fun within(limit: String) = if (container == "mkv") {
            "bv*$limit+ba/b$limit"
        } else {
            "bv*$limit[vcodec^=avc1]+ba[ext=m4a]/b$limit[ext=mp4]/bv*$limit+ba/b$limit"
        }
        if (maxHeight <= 0) return within("")
        // An upright 1080p video is 1920 high. When everything is larger, the smallest one is the closest.
        return listOf(within("[aspect_ratio<1][width<=$maxHeight]"), within("[height<=$maxHeight]"), "wv*+ba/w").joinToString("/")
    }

    /** What a video is called until its title is known, such as "youtube.com dQw4w9WgXcQ". */
    fun placeholderTitle(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull()
        val host = uri?.host?.removePrefix("www.").orEmpty()
        val id = uri?.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") }?.substringAfter('=')
            ?: uri?.path?.trimEnd('/')?.substringAfterLast('/')
        return listOfNotNull(host, id).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Video" }
    }

    /** File title for an entry: numbered in playlist order when asked ("03 - Title"). */
    fun fileTitle(entry: MediaPlaylistEntry, numbered: Boolean, highestIndex: Int): String {
        val name = entry.title.ifBlank { "Video ${entry.index}" }
        if (!numbered) return name
        val width = maxOf(2, highestIndex.toString().length)
        return entry.index.toString().padStart(width, '0') + " - " + name
    }

    /** A folder name made from the playlist title, safe on Android storage. */
    fun folderName(playlist: MediaPlaylist): String = folderName(playlist.title)

    fun folderName(title: String): String {
        val cleaned = title
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '.', '-')
            .take(80)
            .trimEnd(' ', '.', '-')
        return cleaned.ifBlank { "Playlist" }
    }

    fun totalDurationSec(entries: List<MediaPlaylistEntry>): Double = entries.sumOf { it.durationSec }
}
