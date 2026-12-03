package com.getter.media

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.util.Locale

/**
 * Collects the media streams each browser tab loads: playlists (HLS / DASH) and plain video files, with
 * the request headers the page's player sent. Fed from two places:
 *  - the WebView's network hook (every request, with its real Referer / Origin / custom headers);
 *  - media_sniffer.js, which reads fetch / XHR responses so playlists hidden behind odd URLs or content
 *    types (".txt", ".png", JSON APIs) are still recognized, and reports the page's <video> elements.
 * A tab's list is cleared when it navigates to another page.
 */
object MediaSniffer {
    private const val MAX_PER_TAB = 40
    private const val MAX_PLAYLIST_REPORT = 6 * 1024 * 1024

    data class TabMedia(
        val pageUrl: String = "",
        val items: List<SniffedMedia> = emptyList(),
        /** The page plays video through a player (MediaSource / blob), even if no stream URL was seen yet */
        val hasPlayer: Boolean = false
    )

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

    /**
     * The tab's streams for the page it shows now. Sites that switch videos without loading a new page
     * (one-page apps) keep the earlier video's streams in the tab; those belong to another address, so they
     * are left out when the current page has streams of its own.
     */
    fun streamsFor(tabId: String, pageUrl: String): List<SniffedMedia> {
        val all = forTab(tabId).items
        if (pageUrl.isBlank()) return all
        return all.filter { samePage(it.pageUrl, pageUrl) }.ifEmpty { all }
    }

    /** Streams seen on [pageUrl] in any open tab (used to refresh an expired link without a new search). */
    fun streamsForPage(pageUrl: String): List<SniffedMedia> =
        if (pageUrl.isBlank()) emptyList()
        else _tabs.value.values.flatMap { it.items }.filter { samePage(it.pageUrl, pageUrl) }.distinctBy { it.key }

    /** The tab moved to [pageUrl]: forget what the previous page loaded. */
    fun onPageStarted(tabId: String, pageUrl: String) {
        _tabs.update { map ->
            val cur = map[tabId]
            if (cur != null && samePage(cur.pageUrl, pageUrl)) map else map + (tabId to TabMedia(pageUrl = pageUrl))
        }
    }

    fun clearTab(tabId: String) {
        _tabs.update { it - tabId }
    }

    /** Drops the media of tabs that no longer exist. */
    fun retainTabs(tabIds: Set<String>) {
        _tabs.update { map -> if (map.keys.all { it in tabIds }) map else map.filterKeys { it in tabIds } }
    }

    /** Classifies a URL by its path and content type; null when it is not a whole media stream. */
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
        // Pieces of a stream (and YouTube's ranged chunks, which yt-dlp handles from the page itself)
        if ("videoplayback" in path || "range=" in query || "bytestart=" in query) return null
        if (segmentPathHints.any { it in path }) return null
        if (ext in segmentExtensions) return null
        if (ext in progressiveExtensions) return StreamKind.PROGRESSIVE
        if (lowerMime.startsWith("video/") && lowerMime != "video/mp2t" && "segment" !in lowerMime) return StreamKind.PROGRESSIVE
        return null
    }

    /** From the WebView network hook. Returns true when the request was recorded as media. */
    fun onNetworkRequest(
        tabId: String,
        url: String,
        requestHeaders: Map<String, String>,
        pageUrl: String,
        pageTitle: String
    ): Boolean {
        val accept = requestHeaders.entries.firstOrNull { it.key.equals("Accept", true) }?.value
        val kind = classify(url, accept?.takeIf { "mpegurl" in it || "dash" in it }) ?: return false
        add(tabId, url, kind, null, pickHeaders(requestHeaders), pageUrl, pageTitle, 0.0)
        return true
    }

    /** From media_sniffer.js (JSON: url, kind, mime, frame, title, duration). */
    fun onScriptReport(tabId: String, rawJson: String, pageUrl: String, pageTitle: String) {
        // Decoded playlist text (see DecodedPlaylists) is the only report that may be large
        val isPlaylistText = rawJson.startsWith("{\"kind\":\"hls-text\"")
        if (rawJson.length > (if (isPlaylistText) MAX_PLAYLIST_REPORT else 16_384)) return
        val o = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        val url = o.optString("url")
        val kindRaw = o.optString("kind")
        if (kindRaw == "hls-text") {
            if (url.length > 4096 || (!url.startsWith("http://", true) && !url.startsWith("https://", true))) return
            DecodedPlaylists.put(url, o.optString("text"))
            // The playlists themselves are listed by the network hook; a master is also listed from here in
            // case the player loaded it in a way the hook didn't see
            if (o.optString("role") == "master") {
                val frame = o.optString("frame").takeIf { it.startsWith("http", true) }
                val headers = if (frame != null) mapOf("Referer" to frame) else emptyMap()
                add(tabId, url, StreamKind.HLS, null, headers, pageUrl, o.optString("title").ifBlank { pageTitle }, 0.0)
            }
            return
        }
        if (kindRaw == "player") {
            _tabs.update { map ->
                val cur = map[tabId] ?: TabMedia(pageUrl = pageUrl)
                if (cur.hasPlayer) map else map + (tabId to cur.copy(hasPlayer = true))
            }
            return
        }
        if (url.length > 4096 || (!url.startsWith("http://", true) && !url.startsWith("https://", true))) return
        val mime = o.optString("mime").takeIf { it.isNotBlank() }
        val kind = when (kindRaw) {
            "hls" -> StreamKind.HLS
            "dash" -> StreamKind.DASH
            // A <video> element's own source is a whole file whatever its URL looks like
            "file" -> classify(url, mime) ?: StreamKind.PROGRESSIVE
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
                // The newest address (fresh access tokens); learn headers / duration / a better title too
                val merged = old.copy(
                    url = url,
                    pageUrl = pageUrl.ifBlank { old.pageUrl },
                    headers = if (old.headers.isEmpty()) headers else old.headers + headers.filterKeys { it !in old.headers },
                    durationSec = if (old.durationSec > 0) old.durationSec else durationSec,
                    pageTitle = old.pageTitle.ifBlank { pageTitle },
                    kind = if (old.kind == StreamKind.PROGRESSIVE && kind != StreamKind.PROGRESSIVE) kind else old.kind
                )
                if (merged == old) return@update map
                cur.items.toMutableList().also { it[existing] = merged }
            } else {
                (cur.items + SniffedMedia(url, kind, pageUrl, pageTitle, headers, mime, durationSec = durationSec))
                    .takeLast(MAX_PER_TAB)
            }
            map + (tabId to cur.copy(pageUrl = cur.pageUrl.ifBlank { pageUrl }, items = items))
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
        "threads.net", "pinterest.com", "9gag.com", "imgur.com", "loom.com", "ted.com", "archive.org"
    )

    /**
     * A link that should go through "Find Video" rather than a plain download: a page on a well-known video
     * site (downloading it would save the HTML), or a stream playlist (which would save the playlist text).
     */
    fun isVideoPageUrl(url: String): Boolean {
        val kind = classify(url, null)
        if (kind == StreamKind.HLS || kind == StreamKind.DASH) return true
        if (kind == StreamKind.PROGRESSIVE) return false
        val host = runCatching { java.net.URI(url.trim()).host }.getOrNull()?.lowercase(Locale.ROOT) ?: return false
        return videoSiteDomains.any { host == it || host.endsWith(".$it") }
    }

    /** Same stream with different tokens / cache-busters counts once. */
    fun dedupeKey(url: String): String {
        val noFrag = url.substringBefore('#')
        val base = noFrag.substringBefore('?').lowercase(Locale.ROOT)
        // Query-addressed streams (".../play?id=123") keep their query
        val ext = base.substringAfterLast('/').substringAfterLast('.', "")
        return if (ext.isEmpty() || ext == "php") noFrag else base
    }

    private fun samePage(a: String, b: String): Boolean =
        a.substringBefore('#').trimEnd('/') == b.substringBefore('#').trimEnd('/')
}
