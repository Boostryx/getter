package com.getter.media

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.util.Locale

object MediaSniffer {
    private const val MAX_PER_TAB = 150
    private const val MAX_SUBTITLES = 80
    private const val MAX_LEFT_PAGES = 8
    private const val MAX_PLAYLIST_REPORT = 6 * 1024 * 1024

    data class TabMedia(
        val pageUrl: String = "",
        val items: List<SniffedMedia> = emptyList(),
        val hasPlayer: Boolean = false,
        val subtitles: List<PageSubtitle> = emptyList(),
        /** A song that began before its stream was seen. */
        val nextSong: PageSong? = null
    ) {
        /** How many videos and songs there are. One video often has many streams, and all of them are called the same. */
        val count: Int
            get() = items.count { it.kind == StreamKind.PROGRESSIVE } +
                items.filter { it.kind != StreamKind.PROGRESSIVE }.distinctBy { it.name.ifBlank { it.pageTitle } }.size
    }

    data class PageSong(val tags: SongTags, val since: Long)

    private val _tabs = MutableStateFlow<Map<String, TabMedia>>(emptyMap())
    val tabs: StateFlow<Map<String, TabMedia>> = _tabs.asStateFlow()

    private val headerAllowList = setOf("referer", "origin", "authorization")

    private val segmentExtensions = setOf(
        "ts", "m4s", "m4f", "m4v_seg", "cmfv", "cmfa", "aac", "ac3", "ec3", "vtt", "webvtt", "srt", "key", "jpg",
        "jpeg", "png", "gif", "webp", "svg", "ico", "css", "js", "json", "woff", "woff2", "html", "htm", "php"
    )
    private val progressiveExtensions = setOf(
        "mp4", "m4v", "webm", "mov", "mkv", "flv", "3gp", "avi", "ogv", "wmv", "mpeg", "mpg",
        "mp3", "m4a", "ogg", "opus", "wav", "flac"
    )
    private val segmentPathHints = listOf(
        "/seg-", "/segment", "/frag", "/chunk-", "/chunk_", "init.mp4", "/init-", "_init.", "/range/", "/sq/"
    )

    fun forTab(tabId: String): TabMedia = _tabs.value[tabId] ?: TabMedia()

    fun streamsFor(tabId: String, pageUrl: String): List<SniffedMedia> {
        val all = forTab(tabId).items
        if (pageUrl.isBlank()) return all
        return all.filter { samePage(it.pageUrl, pageUrl) }.ifEmpty { all }
    }

    fun subtitlesFor(tabId: String, pageUrl: String): List<MediaSubtitle> =
        StreamSubtitles.ofPage(forTab(tabId).subtitles.filter { samePage(it.pageUrl, pageUrl) })

    private fun addSubtitle(tabId: String, subtitle: PageSubtitle) {
        _tabs.update { map ->
            val cur = map[tabId] ?: TabMedia(pageUrl = subtitle.pageUrl)
            val known = cur.subtitles.firstOrNull { it.url == subtitle.url }
            // What the player says about a file beats a guess.
            if (known != null && (subtitle.isGuess || !known.isGuess)) return@update map
            map + (tabId to cur.copy(subtitles = (cur.subtitles - setOfNotNull(known) + subtitle).takeLast(MAX_SUBTITLES)))
        }
    }

    fun streamsForPage(pageUrl: String): List<SniffedMedia> =
        if (pageUrl.isBlank()) emptyList()
        else _tabs.value.values.flatMap { it.items }.filter { samePage(it.pageUrl, pageUrl) }.distinctBy { it.key }

    fun onPageStarted(tabId: String, pageUrl: String) {
        _tabs.value[tabId]?.let { keepLeftPage(tabId, it, pageUrl) }
        _tabs.update { map ->
            val cur = map[tabId]
            if (cur != null && samePage(cur.pageUrl, pageUrl)) return@update map
            // On a busy phone, the first streams of a page can be seen before the page itself.
            val early = cur?.items.orEmpty().filter { item ->
                samePage(item.pageUrl, pageUrl) || item.headers.any { it.key.equals("Referer", true) && samePage(it.value, pageUrl) }
            }
            val earlySubtitles = cur?.subtitles.orEmpty().filter { samePage(it.pageUrl, pageUrl) || (it.referer != null && samePage(it.referer, pageUrl)) }
            map + (tabId to TabMedia(
                pageUrl = pageUrl,
                items = early.map { it.copy(pageUrl = pageUrl, pageTitle = "") },
                subtitles = earlySubtitles.map { it.copy(pageUrl = pageUrl) }
            ))
        }
    }

    // The pages a tab showed before. Going back can show one as it was, and it doesn't load its media again then.
    private val leftPages = HashMap<String, List<TabMedia>>()

    private fun keepLeftPage(tabId: String, media: TabMedia, nextUrl: String) {
        if (samePage(media.pageUrl, nextUrl) || (media.items.isEmpty() && media.subtitles.isEmpty() && !media.hasPlayer)) return
        synchronized(leftPages) {
            val others = leftPages[tabId].orEmpty().filterNot { samePage(it.pageUrl, media.pageUrl) }
            leftPages[tabId] = (others + media).takeLast(MAX_LEFT_PAGES)
        }
    }

    /** The tab shows [pageUrl] again as it was left, without loading it. */
    fun onPageCameBack(tabId: String, pageUrl: String) {
        _tabs.value[tabId]?.let { keepLeftPage(tabId, it, pageUrl) }
        val kept = synchronized(leftPages) { leftPages[tabId]?.lastOrNull { samePage(it.pageUrl, pageUrl) } }
        _tabs.update { map ->
            val now = map[tabId]?.takeIf { samePage(it.pageUrl, pageUrl) }
            val back = kept ?: now ?: TabMedia(pageUrl = pageUrl)
            val known = back.items.mapTo(HashSet()) { it.key }
            map + (tabId to back.copy(items = back.items + now?.items.orEmpty().filter { it.key !in known }))
        }
    }

    fun clearTab(tabId: String) {
        synchronized(leftPages) { leftPages.remove(tabId) }
        _tabs.update { it - tabId }
    }

    /** Clear Browsing Data: forget every video found on every tab. */
    fun clearAll() {
        synchronized(leftPages) { leftPages.clear() }
        _tabs.value = emptyMap()
    }

    fun retainTabs(tabIds: Set<String>) {
        synchronized(leftPages) { leftPages.keys.retainAll(tabIds) }
        _tabs.update { map -> if (map.keys.all { it in tabIds }) map else map.filterKeys { it in tabIds } }
    }

    fun classify(url: String, mimeType: String?): StreamKind? {
        val lowerMime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        if ("mpegurl" in lowerMime) return StreamKind.HLS
        if ("dash+xml" in lowerMime) return StreamKind.DASH
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
        val noQuery = url.substringBefore('#').substringBefore('?')
        val path = noQuery.substringAfter("://").substringAfter('/', "").lowercase(Locale.ROOT)
        val query = url.substringAfter('?', "").lowercase(Locale.ROOT)
        val ext = path.substringAfterLast('/').substringAfterLast('.', "")
        if (ext == "m3u8" || ext == "m3u" || "format=m3u8" in query || path.endsWith("/m3u8")) return StreamKind.HLS
        if (ext == "mpd" || "format=mpd" in query) return StreamKind.DASH
        if ("videoplayback" in path || "range=" in query || "bytestart=" in query) return null
        if (segmentPathHints.any { it in path }) return null
        if (ext in segmentExtensions) return null
        if (ext in progressiveExtensions) return StreamKind.PROGRESSIVE
        if ((lowerMime.startsWith("video/") || lowerMime.startsWith("audio/")) && lowerMime != "video/mp2t" && "segment" !in lowerMime) return StreamKind.PROGRESSIVE
        return null
    }

    fun onNetworkRequest(
        tabId: String,
        url: String,
        requestHeaders: Map<String, String>,
        pageUrl: String,
        pageTitle: String
    ): Boolean {
        val referer = requestHeaders.entries.firstOrNull { it.key.equals("Referer", true) }?.value
        // Right after a page started, the tab can still have the address and title of the one before.
        val started = _tabs.value[tabId]?.pageUrl?.takeIf { referer != null && samePage(it, referer) && !samePage(it, pageUrl) }
        val page = started ?: pageUrl
        if (StreamSubtitles.typeOf(url) != null) {
            addSubtitle(tabId, PageSubtitle(url, null, null, page, isGuess = true, referer))
            return false
        }
        val accept = requestHeaders.entries.firstOrNull { it.key.equals("Accept", true) }?.value
        val kind = classify(url, accept?.takeIf { "mpegurl" in it || "dash" in it })
            ?: (if (isForPlayer(url, requestHeaders)) StreamKind.PROGRESSIVE else return false)
        add(tabId, url, kind, null, pickHeaders(requestHeaders), page, if (started != null) "" else pageTitle, 0.0)
        return true
    }

    /**
     * Whether a video or sound player asks for a whole file, and not a script for a piece of a stream. Players ask for
     * files as they are, so that they can skip through them, and nothing else does.
     */
    internal fun isForPlayer(url: String, headers: Map<String, String>): Boolean {
        fun header(name: String) = headers.entries.firstOrNull { it.key.equals(name, true) }?.value.orEmpty()
        if (!url.startsWith("http", true) || "videoplayback" in url || MediaHttp.hostOf(url) == null) return false
        return header("Accept-Encoding").startsWith("identity;q=1") && header("Range").let { it.isEmpty() || it.startsWith("bytes=0-") }
    }

    /**
     * Gives [song] to the file at [url], or to the streams that have no name yet: the page plays them through a player
     * of its own, so nobody says which is which. Without one, the next stream gets it.
     */
    internal fun withSong(media: TabMedia, song: SongTags, url: String, now: Long): TabMedia {
        if (url.isNotEmpty()) {
            val key = dedupeKey(url)
            return media.copy(items = media.items.map { if (it.key == key) it.copy(song = song) else it })
        }
        val nameless = media.items.filter { it.kind != StreamKind.PROGRESSIVE && it.song == null }
        // A site that plays songs again has their streams already.
        if (nameless.isEmpty()) {
            return media.copy(nextSong = if (media.items.any { it.song?.title == song.title && it.song?.artist == song.artist }) null else PageSong(song, now))
        }
        val last = nameless.maxOf { it.detectedAt }
        return media.copy(items = media.items.map { if (it in nameless && last - it.detectedAt < SAME_START_MS) it.copy(song = song) else it }, nextSong = null)
    }

    /** The qualities of a stream are mostly kept below it. Another song can begin just as soon, but is kept elsewhere. */
    internal fun songOfSameStream(items: List<SniffedMedia>, url: String, now: Long): SongTags? = items.lastOrNull {
        it.kind != StreamKind.PROGRESSIVE && now - it.detectedAt < SAME_START_MS && url.startsWith(it.url.substringBefore('?').substringBeforeLast('/') + "/")
    }?.song

    /** The list of a stream and those of its qualities are loaded right after each other. */
    private const val SAME_START_MS = 6_000L
    /** A song whose stream doesn't come soon is played some other way. */
    private const val SONG_WAITS_MS = 15_000L

    /** The server's [mimeType] says that the file at [url] is a stream, whatever its name. Returns whether it is one. */
    fun onTypeKnown(tabId: String, url: String, mimeType: String?, headers: Map<String, String>, pageUrl: String, pageTitle: String): Boolean {
        val type = mimeType?.lowercase(Locale.ROOT) ?: return false
        val kind = if ("mpegurl" in type) StreamKind.HLS else if ("dash+xml" in type) StreamKind.DASH else return false
        add(tabId, url, kind, mimeType, headers, pageUrl, pageTitle, 0.0)
        return true
    }

    /**
     * The tab a request of a service worker is for, or null. Only the site it comes from is known; with several
     * tabs of that site it is most likely the one being looked at. [tabs] are the ids with their addresses.
     */
    internal fun tabOfBackgroundRequest(headers: Map<String, String>, tabs: List<Pair<String, String>>, activeId: String?): String? {
        fun header(name: String) = headers.entries.firstOrNull { it.key.equals(name, true) }?.value
        val pages = tabs.filter { it.second.startsWith("http", true) }
        val site = MediaHttp.hostOf(header("Referer")) ?: MediaHttp.hostOf(header("Origin"))
        val candidates = if (site == null) pages else pages.filter { MediaHttp.hostOf(it.second).equals(site, ignoreCase = true) }
        return when {
            candidates.any { it.first == activeId } -> activeId
            site == null -> null
            else -> candidates.lastOrNull()?.first
        }
    }

    fun onScriptReport(tabId: String, rawJson: String, pageUrl: String, pageTitle: String, incognito: Boolean = false) {
        val isPlaylistText = rawJson.startsWith("{\"kind\":\"hls-text\"")
        if (rawJson.length > (if (isPlaylistText) MAX_PLAYLIST_REPORT else 16_384)) return
        val o = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        val url = o.optString("url")
        val kindRaw = o.optString("kind")
        if (kindRaw == "hls-text") {
            if (url.length > 4096 || (!url.startsWith("http://", true) && !url.startsWith("https://", true))) return
            DecodedPlaylists.put(url, o.optString("text"), persist = !incognito)
            if (o.optString("role") == "master") {
                val frame = o.optString("frame").takeIf { it.startsWith("http", true) }
                val headers = if (frame != null) mapOf("Referer" to frame) else emptyMap()
                add(tabId, url, StreamKind.HLS, null, headers, pageUrl, o.optString("title").ifBlank { pageTitle }, 0.0)
            }
            return
        }
        if (kindRaw == "back") {
            if (url.startsWith("http", true)) onPageCameBack(tabId, url)
            return
        }
        if (kindRaw == "player") {
            _tabs.update { map ->
                val cur = map[tabId] ?: TabMedia(pageUrl = pageUrl)
                if (cur.hasPlayer) map else map + (tabId to cur.copy(hasPlayer = true))
            }
            return
        }
        if (kindRaw == "song") {
            fun text(name: String) = o.optString(name).trim().ifEmpty { null }
            val song = SongTags(title = text("title") ?: return, artist = text("artist"), album = text("album"), coverUrl = text("picture")?.takeIf { it.startsWith("http", true) })
            _tabs.update { map -> map + (tabId to withSong(map[tabId] ?: TabMedia(pageUrl = pageUrl), song, url, System.currentTimeMillis())) }
            return
        }
        if (url.length > 4096 || (!url.startsWith("http://", true) && !url.startsWith("https://", true))) return
        if (kindRaw == "subtitle") {
            if (StreamSubtitles.typeOf(url) == null && !url.contains(".vtt", true) && !url.contains(".srt", true)) return
            addSubtitle(tabId, PageSubtitle(url, o.optString("lang").take(20), o.optString("label").take(80), pageUrl, isGuess = false))
            return
        }
        val mime = o.optString("mime").takeIf { it.isNotBlank() }
        val kind = when (kindRaw) {
            "hls" -> StreamKind.HLS
            "dash" -> StreamKind.DASH
            "file" -> classify(url, mime) ?: StreamKind.PROGRESSIVE
            // Loaded by a script or only named in one, so it can also be a piece of a stream.
            "answer" -> classify(url, mime) ?: return
            else -> return
        }
        val frame = o.optString("frame").takeIf { it.startsWith("http", true) }
        val headers = if (frame != null) mapOf("Referer" to frame) else emptyMap()
        val title = o.optString("title").takeIf { it.isNotBlank() } ?: pageTitle
        add(tabId, url, kind, mime, headers, pageUrl, title, o.optDouble("duration", 0.0).takeIf { it.isFinite() } ?: 0.0)
    }

    private fun add(
        tabId: String,
        url: String,
        kind: StreamKind,
        mime: String?,
        headers: Map<String, String>,
        pageUrl: String,
        pageTitle: String,
        durationSec: Double
    ) {
        val key = dedupeKey(url)
        _tabs.update { map ->
            val cur = map[tabId] ?: TabMedia(pageUrl = pageUrl)
            val existing = cur.items.indexOfFirst { it.key == key }
            val items = if (existing >= 0) {
                val old = cur.items[existing]
                val merged = old.copy(
                    url = url,
                    pageUrl = pageUrl.ifBlank { old.pageUrl },
                    headers = if (old.headers.isEmpty()) headers else old.headers + headers.filterKeys { it !in old.headers },
                    durationSec = if (old.durationSec > 0) old.durationSec else durationSec,
                    pageTitle = old.pageTitle.ifBlank { pageTitle },
                    mimeType = old.mimeType ?: mime,
                    kind = if (old.kind == StreamKind.PROGRESSIVE && kind != StreamKind.PROGRESSIVE) kind else old.kind
                )
                if (merged == old) return@update map
                cur.items.toMutableList().also { it[existing] = merged }
            } else {
                val now = System.currentTimeMillis()
                val song = cur.nextSong?.takeIf { kind != StreamKind.PROGRESSIVE && now - it.since < SONG_WAITS_MS }?.tags
                    ?: if (kind == StreamKind.PROGRESSIVE) null else songOfSameStream(cur.items, url, now)
                (cur.items + SniffedMedia(url, kind, pageUrl, pageTitle, headers, mime, detectedAt = now, durationSec = durationSec, song = song))
                    .takeLast(MAX_PER_TAB)
            }
            val isStream = kind != StreamKind.PROGRESSIVE
            // The first streams are often loaded before the page has its title.
            val titled = if (pageTitle.isBlank()) items else items.map { if (it.pageTitle.isBlank() && samePage(it.pageUrl, pageUrl)) it.copy(pageTitle = pageTitle) else it }
            map + (tabId to cur.copy(pageUrl = cur.pageUrl.ifBlank { pageUrl }, items = titled, nextSong = if (isStream) null else cur.nextSong))
        }
    }

    private fun pickHeaders(all: Map<String, String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((k, v) in all) {
            val lower = k.lowercase(Locale.ROOT)
            if (v.isBlank()) continue
            if (lower in headerAllowList || (lower.startsWith("x-") && lower != "x-requested-with")) {
                out[canonicalHeader(k)] = v
            }
        }
        return out
    }

    private fun canonicalHeader(name: String): String =
        name.split('-').joinToString("-") { part -> part.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) } }

    private val videoSiteDomains = listOf(
        "youtube.com", "youtu.be", "youtube-nocookie.com", "vimeo.com", "dailymotion.com", "dai.ly", "tiktok.com",
        "instagram.com", "facebook.com", "fb.watch", "x.com", "twitter.com", "twitch.tv", "reddit.com",
        "soundcloud.com", "bilibili.com", "bilibili.tv", "streamable.com", "rumble.com", "bandcamp.com",
        "vk.com", "vkvideo.ru", "ok.ru", "nicovideo.jp", "kick.com", "bitchute.com", "odysee.com", "mixcloud.com",
        "threads.net", "pinterest.com", "9gag.com", "imgur.com", "loom.com", "ted.com", "archive.org", "rutube.ru"
    )

    fun isVideoPageUrl(url: String): Boolean {
        val kind = classify(url, null)
        if (kind == StreamKind.HLS || kind == StreamKind.DASH) return true
        if (kind == StreamKind.PROGRESSIVE) return false
        val host = runCatching { java.net.URI(url.trim()).host }.getOrNull()?.lowercase(Locale.ROOT) ?: return false
        return videoSiteDomains.any { host == it || host.endsWith(".$it") }
    }

    fun dedupeKey(url: String): String {
        val noFrag = url.substringBefore('#')
        val base = noFrag.substringBefore('?').lowercase(Locale.ROOT)
        val ext = base.substringAfterLast('/').substringAfterLast('.', "")
        return if (ext.isEmpty() || ext == "php") noFrag else base
    }

    internal fun samePage(a: String, b: String): Boolean =
        a.substringBefore('#').trimEnd('/') == b.substringBefore('#').trimEnd('/')
}
