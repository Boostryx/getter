package com.getter.media

import android.content.Context
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Finds the downloadable formats of a page's videos. Two sources run side by side:
 *  - yt-dlp on the page URL (1800+ supported sites, with their real titles and every quality);
 *  - the streams the browser saw the page load (sniffed): HLS master playlists are read here, giving
 *    every quality and its audio track; plain files are measured. This covers players yt-dlp doesn't
 *    know ("Unsupported URL"), streams loaded by scripts, and links that need the page's own headers.
 */
object MediaExtractor {
    private const val TAG = "GetterMedia"
    private const val YTDLP_TIMEOUT_MS = 75_000L
    private const val MAX_SNIFFED = 12

    data class Request(
        val pageUrl: String,
        val pageTitle: String? = null,
        val sniffed: List<SniffedMedia> = emptyList(),
        /** Cookies for the page URL */
        val cookies: String? = null,
        val userAgent: String? = null,
        val referer: String? = null
    )

    data class Outcome(
        val items: List<MediaItem>,
        /** Why a source found nothing (shown when no item has formats) */
        val notes: List<String>
    )

    /**
     * [onPartial] gets the streams the browser saw as soon as they are read, while yt-dlp is still working,
     * so the user can pick a quality right away; the returned outcome is the final, merged list.
     */
    suspend fun extract(
        context: Context,
        req: Request,
        onStage: (String) -> Unit = {},
        onPartial: ((Outcome) -> Unit)? = null
    ): Outcome = coroutineScope {
        val app = context.applicationContext
        MediaPreferences.init(app)
        val notes = mutableListOf<String>()

        // The URL itself may be a stream or a file
        val sniffed = req.sniffed.toMutableList()
        val directKind = MediaSniffer.classify(req.pageUrl, null)
        if (directKind != null && sniffed.none { it.key == MediaSniffer.dedupeKey(req.pageUrl) }) {
            sniffed += SniffedMedia(req.pageUrl, directKind, req.pageUrl, req.pageTitle.orEmpty(), emptyMap(), null)
        }

        val runYtdlp = MediaPreferences.useYtdlp.value && directKind != StreamKind.HLS && directKind != StreamKind.PROGRESSIVE
        val ytdlpJob = if (runYtdlp) {
            async(Dispatchers.IO) {
                onStage("Checking the site for videos…")
                try {
                    ytdlpExtract(app, req.pageUrl, req)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "yt-dlp on ${MediaHttp.hostOf(req.pageUrl)} failed", e)
                    YtdlpResult(emptyList(), friendlyYtdlpError(e.message))
                }
            }
        } else null

        // Playlists first (they list every quality), then the newest files; at most a dozen are read
        val candidates = sniffed.sortedWith(
            compareBy<SniffedMedia> { if (it.kind == StreamKind.PROGRESSIVE) 1 else 0 }.thenByDescending { it.detectedAt }
        ).take(MAX_SNIFFED)
        val sniffedJobs = candidates.map { media ->
            async(Dispatchers.IO) {
                try {
                    fromSniffed(app, media, req)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Reading ${MediaHttp.hostOf(media.url)} ${media.kind} failed: $e")
                    null
                }
            }
        }
        if (sniffedJobs.isNotEmpty()) onStage("Checking the videos this page loaded…")
        val sniffedItems = sniffedJobs.awaitAll().filterNotNull()
        if (onPartial != null && ytdlpJob != null && ytdlpJob.isActive) {
            val early = mergeSniffed(sniffedItems, req)
            if (early.any { it.formats.isNotEmpty() }) onPartial(Outcome(early, emptyList()))
        }
        val yt = ytdlpJob?.await()
        yt?.error?.let { notes += it }

        val ytItems = yt?.items.orEmpty().filter { it.formats.isNotEmpty() || it.drmProtected }
        // yt-dlp's generic extractor finds the same playlists we sniffed; ours carry the player's headers
        val ytIsGeneric = ytItems.isNotEmpty() && ytItems.all { it.extractor.equals("generic", true) }
        val merged = mergeSniffed(sniffedItems, req)
        val items = when {
            ytItems.isEmpty() -> merged
            ytIsGeneric && merged.isNotEmpty() -> merged + ytItems.filterNot { covers(merged, it) }
            else -> ytItems + merged.filterNot { covers(ytItems, it) }
        }
        if (items.isEmpty() && sniffed.isEmpty()) {
            notes += "No video stream was seen on this page yet. Start playing the video, then try again."
        } else if (items.isEmpty() && sniffed.any { it.kind == StreamKind.HLS || it.kind == StreamKind.DASH }) {
            Log.w(TAG, "None of ${sniffed.size} sniffed streams could be read: " +
                sniffed.take(5).joinToString { MediaHttp.hostOf(it.url) + " " + it.kind })
            notes += "The page's video stream was found but couldn't be read yet. Let the video play for a few seconds, then tap Search again."
        }
        Outcome(items, notes.distinct())
    }

    /**
     * Sniffed streams merged into one item per video: every quality from every playlist found. Streams of a
     * clearly different length (an ad, a trailer, a preview clip) stay separate choices, so a quality picked
     * from the list is always the video the user was watching.
     */
    private fun mergeSniffed(items: List<MediaItem>, req: Request): List<MediaItem> {
        if (items.size <= 1) return items
        val drm = items.filter { it.drmProtected && it.formats.isEmpty() }
        val usable = items.filter { it.formats.isNotEmpty() }
        if (usable.isEmpty()) return drm.take(1)
        val main = usable.maxByOrNull { it.durationSec } ?: usable.first()
        fun sameVideo(a: MediaItem): Boolean {
            if (a.durationSec <= 0 || main.durationSec <= 0) return true
            val diff = kotlin.math.abs(a.durationSec - main.durationSec)
            return diff <= maxOf(15.0, main.durationSec * 0.08)
        }
        val (together, apart) = usable.partition { sameVideo(it) }
        val pageTitle = req.pageTitle?.takeIf { it.isNotBlank() }
        val merged = combine(together).let { it.copy(title = pageTitle ?: it.title) }
        // The other lengths, grouped the same way (a 30 s ad in three qualities is one choice)
        val others = apart.groupBy { (it.durationSec / 5).toLong() }.values.map { group ->
            combine(group).let { it.copy(title = (pageTitle ?: it.title) + " (" + clipLabel(it.durationSec) + ")") }
        }.sortedByDescending { it.durationSec }
        return listOf(merged) + others
    }

    private fun combine(items: List<MediaItem>): MediaItem {
        val best = items.maxByOrNull { it.durationSec } ?: items.first()
        if (items.size == 1) return best
        // Media playlists that a master already lists are the same qualities
        val masterVariantKeys = items.flatMap { it.formats }.filter { it.source == "hls-master" }
            .map { MediaSniffer.dedupeKey(it.url) }.toSet()
        val formats = items.flatMap { it.formats }
            .filterNot { it.source == "hls-media" && MediaSniffer.dedupeKey(it.url) in masterVariantKeys }
            .distinctBy { MediaSniffer.dedupeKey(it.url) + "|" + (it.audioUrl ?: "") }
            .distinctBy { it.id }
        return best.copy(formats = sortFormats(formats), durationSec = items.maxOf { it.durationSec })
    }

    private fun clipLabel(sec: Double): String {
        val s = sec.toLong()
        return if (s >= 60) "${s / 60}:${"%02d".format(Locale.ROOT, s % 60)} clip" else "${s}s clip"
    }

    /** Estimated size of one HLS media playlist: the average of a few segments times the segment count. */
    private fun measureBytes(uri: String, session: MediaHttp.Session): Long = try {
        val (t, u) = MediaHttp.fetchText(uri, session)
        val segs = if (HlsParser.isPlaylist(t) && !HlsParser.isMaster(t)) HlsParser.parseMedia(t, u).segments else emptyList()
        if (segs.isEmpty()) -1L else {
            val n = segs.size
            val sizes = listOf(n / 4, n / 2, (3 * n) / 4).distinct().map { segs[it] }
                .map { it.byteRange?.length ?: MediaHttp.probeSize(it.uri, session).first }
                .filter { it > 0 }
            if (sizes.isEmpty()) -1L else (sizes.average() * n).toLong()
        }
    } catch (e: Exception) {
        -1L
    }

    /** Short stable tag for a URL, so two playlists with the same quality still get distinct ids. */
    private fun tag(url: String): String = Integer.toHexString(MediaSniffer.dedupeKey(url).hashCode())

    private fun covers(existing: List<MediaItem>, candidate: MediaItem): Boolean {
        val keys = existing.flatMap { it.formats }.map { MediaSniffer.dedupeKey(it.url) }.toSet()
        return candidate.formats.isNotEmpty() && candidate.formats.all { MediaSniffer.dedupeKey(it.url) in keys }
    }

    // ------------------------------------------------------------ sniffed streams

    private fun sessionFor(media: SniffedMedia, req: Request): MediaHttp.Session {
        val referer = media.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
            ?: req.referer ?: media.pageUrl.ifBlank { req.pageUrl }
        return MediaHttp.Session(
            cookies = req.cookies,
            cookieHost = MediaHttp.hostOf(req.pageUrl),
            userAgent = req.userAgent,
            referer = referer,
            headers = media.headers.filterKeys { !it.equals("Referer", true) }
        )
    }

    private suspend fun fromSniffed(context: Context, media: SniffedMedia, req: Request): MediaItem? {
        val session = sessionFor(media, req)
        val title = media.pageTitle.ifBlank { req.pageTitle.orEmpty() }.ifBlank { titleFromUrl(media.url) }
        return when (media.kind) {
            StreamKind.HLS -> fromHls(media.url, session, title, media.pageUrl.ifBlank { req.pageUrl })
            StreamKind.PROGRESSIVE -> {
                val (size, type) = MediaHttp.probeSize(media.url, session)
                if (type?.startsWith("text/html", true) == true) return null
                // Tiny files are previews, ad pixels or thumbnails
                if (size in 0..(200 * 1024L)) return null
                val ext = extensionOf(media.url, type)
                val isAudio = type?.startsWith("audio/", true) == true || ext in setOf("mp3", "m4a", "ogg", "opus", "wav", "flac")
                MediaItem(
                    title = title,
                    pageUrl = media.pageUrl.ifBlank { req.pageUrl },
                    thumbnailUrl = null,
                    durationSec = media.durationSec,
                    formats = listOf(
                        MediaFormat(
                            id = "file-${tag(media.url)}",
                            url = media.url,
                            mode = null,
                            height = heightFromUrl(media.url),
                            ext = ext,
                            sizeBytes = size,
                            sizeIsEstimate = false,
                            isAudioOnly = isAudio,
                            headers = headersWithReferer(session),
                            note = "File",
                            source = "file"
                        )
                    ),
                    extractor = "page"
                )
            }
            StreamKind.DASH -> {
                // yt-dlp reads DASH manifests (and downloads them) well
                if (!MediaPreferences.useYtdlp.value) return null
                val sub = req.copy(referer = session.referer)
                val result = runCatching { ytdlpExtract(context, media.url, sub) }.getOrNull() ?: return null
                result.items.firstOrNull()?.let { it.copy(title = title, pageUrl = media.pageUrl.ifBlank { req.pageUrl }) }
            }
        }
    }

    private fun headersWithReferer(session: MediaHttp.Session): Map<String, String> =
        buildMap {
            putAll(session.headers)
            session.referer?.let { put("Referer", it) }
        }

    /** Reads an HLS playlist: a master gives one format per quality, a media playlist one format. */
    suspend fun fromHls(url: String, session: MediaHttp.Session, title: String, pageUrl: String): MediaItem? {
        val (text, finalUrl) = MediaHttp.fetchText(url, session)
        if (!HlsParser.isPlaylist(text)) return null
        val headers = headersWithReferer(session)
        val container = MediaPreferences.container.value
        if (HlsParser.isMaster(text)) {
            val master = HlsParser.parseMaster(text, finalUrl)
            if (master.variants.isEmpty()) return null
            // One media playlist tells the duration (for sizes) and whether it is DRM-protected
            val probeVariant = master.variants.maxByOrNull { it.bandwidth } ?: master.variants.first()
            val media = runCatching {
                val (mt, mu) = MediaHttp.fetchText(probeVariant.uri, session)
                HlsParser.parseMedia(mt, mu)
            }.getOrNull()
            val duration = media?.durationSec ?: 0.0
            if (media?.hasDrm == true) {
                return MediaItem(title, pageUrl, null, duration, emptyList(), "hls", drmProtected = true)
            }
            // Some sites put nonsense in BANDWIDTH (kilobits, or tiny made-up numbers), and their ratios are
            // made up too. Then every quality (and its separate audio track) is measured: a few of its segments'
            // sizes times the segment count.
            val bandwidthUnreliable = master.variants.any { it.height > 0 } &&
                master.variants.all { it.bandwidth in 1 until 64_000 }
            val measured: Map<String, Long> = if (bandwidthUnreliable && duration > 0) {
                val uris = (master.variants.take(8).map { it.uri } +
                    master.variants.take(8).mapNotNull { master.audioFor(it)?.uri }).distinct()
                coroutineScope {
                    uris.map { u -> async(Dispatchers.IO) { u to measureBytes(u, session) } }.awaitAll()
                }.filter { it.second > 0 }.toMap()
            } else emptyMap()
            fun bitsPerSecond(v: HlsVariant): Long {
                if (!bandwidthUnreliable) return if (v.averageBandwidth > 0) v.averageBandwidth else v.bandwidth
                val video = measured[v.uri] ?: return 0L
                val audio = master.audioFor(v)?.uri?.let { measured[it] } ?: 0L
                return ((video + audio) * 8 / duration).toLong()
            }
            val formats = master.variants.map { v ->
                val audio = master.audioFor(v)
                val codecs = v.codecs?.split(',')?.map { it.trim() }.orEmpty()
                val vcodec = codecs.firstOrNull { c -> listOf("avc", "hev", "hvc", "vp0", "vp9", "av01", "dvh").any { c.startsWith(it, true) } }
                val acodec = codecs.firstOrNull { c -> listOf("mp4a", "opus", "ac-3", "ec-3", "flac", "mp3").any { c.startsWith(it, true) } }
                val audioOnlyVariant = vcodec == null && acodec != null && v.height == 0
                val bw = bitsPerSecond(v)
                MediaFormat(
                    id = "hls-${v.height}-${v.bandwidth}-${tag(v.uri)}",
                    url = v.uri,
                    audioUrl = audio?.uri,
                    mode = MediaDownloadMode.HLS,
                    width = v.width,
                    height = v.height.takeIf { it > 0 } ?: heightFromUrl(v.uri),
                    fps = v.frameRate,
                    vcodec = vcodec,
                    acodec = acodec ?: if (audio != null) "mp4a" else null,
                    bitrateKbps = bw / 1000.0,
                    ext = if (audioOnlyVariant) "m4a" else container,
                    sizeBytes = if (duration > 0 && bw > 0) (bw / 8.0 * duration).toLong() else -1L,
                    isAudioOnly = audioOnlyVariant,
                    headers = headers,
                    note = listOfNotNull(
                        "Live broadcast".takeIf { media?.isLive == true },
                        audio?.name?.takeIf { it.isNotBlank() }?.let { "Audio: $it" }
                    ).joinToString(" · ").ifBlank { null },
                    source = "hls-master"
                )
            }
            // Audio-only renditions as their own choices (music, podcasts, "audio only" downloads)
            val audioFormats = master.audioRenditions.filter { it.uri != null }.distinctBy { it.uri }.map { r ->
                MediaFormat(
                    id = "hls-audio-${r.groupId}-${r.name}-${tag(r.uri!!)}".lowercase(Locale.ROOT),
                    url = r.uri!!,
                    mode = MediaDownloadMode.HLS,
                    acodec = "mp4a",
                    ext = "m4a",
                    sizeBytes = measured[r.uri!!] ?: -1L,
                    isAudioOnly = true,
                    headers = headers,
                    note = listOfNotNull(r.name.takeIf { it.isNotBlank() }, r.language).joinToString(" · ").ifBlank { null },
                    source = "hls-master"
                )
            }
            return MediaItem(title, pageUrl, null, duration, sortFormats(formats + audioFormats), "hls")
        }

        val media = HlsParser.parseMedia(text, finalUrl)
        if (media.segments.isEmpty()) return null
        if (media.hasDrm) return MediaItem(title, pageUrl, null, media.durationSec, emptyList(), "hls", drmProtected = true)
        // Size: one segment's length times the count
        val first = media.segments[media.segments.size / 2]
        val segSize = first.byteRange?.length ?: MediaHttp.probeSize(first.uri, session).first
        val estimate = if (segSize > 0) segSize * media.segments.size else -1L
        return MediaItem(
            title = title,
            pageUrl = pageUrl,
            thumbnailUrl = null,
            durationSec = media.durationSec,
            formats = listOf(
                MediaFormat(
                    id = "hls-stream-${tag(finalUrl)}",
                    url = url,
                    mode = MediaDownloadMode.HLS,
                    height = heightFromUrl(url),
                    ext = container,
                    sizeBytes = estimate,
                    bitrateKbps = if (estimate > 0 && media.durationSec > 0) estimate * 8 / media.durationSec / 1000 else 0.0,
                    headers = headers,
                    note = if (media.isLive) "Live broadcast" else "Stream",
                    source = "hls-media"
                )
            ),
            extractor = "hls"
        )
    }

    // ------------------------------------------------------------ yt-dlp

    private data class YtdlpResult(val items: List<MediaItem>, val error: String?)

    private suspend fun ytdlpExtract(context: Context, url: String, req: Request): YtdlpResult = withContext(Dispatchers.IO) {
        if (!MediaRuntime.ensureReady(context)) {
            return@withContext YtdlpResult(emptyList(), MediaRuntime.state.value.initError ?: "The video tools aren't ready yet. Check your connection and tap Search again.")
        }
        val request = YoutubeDLRequest(url)
        request.addOption("--dump-single-json")
        request.addOption("--no-playlist")
        request.addOption("--playlist-items", "1:25")
        request.addOption("--no-check-formats")
        req.userAgent?.takeIf { it.isNotBlank() }?.let { request.addOption("--user-agent", it) }
        req.referer?.takeIf { it.isNotBlank() && it != url }?.let { request.addOption("--referer", it) }
        val cookieFile = writeCookieFile(context, url, req.cookies)
        cookieFile?.let { request.addOption("--cookies", it.absolutePath) }
        MediaRuntime.applyNetworkOptions(request)
        val processId = "extract-" + UUID.randomUUID().toString()
        try {
            val res = try {
                withTimeout(YTDLP_TIMEOUT_MS) { MediaRuntime.runYtdlp(context, request, processId) }
            } catch (e: TimeoutCancellationException) {
                // Our own time limit, not a cancelled search (that one is passed on below)
                coroutineContext.ensureActive()
                return@withContext YtdlpResult(emptyList(), "Checking this page took too long. Try again, or play the video first so Getter can detect it.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext YtdlpResult(emptyList(), friendlyYtdlpError(e.message))
            }
            val out = res.out.trim()
            val start = out.indexOf('{')
            val end = out.lastIndexOf('}')
            if (start < 0 || end <= start) {
                return@withContext YtdlpResult(emptyList(), friendlyYtdlpError(res.err))
            }
            val json = try {
                JSONObject(out.substring(start, end + 1))
            } catch (e: Exception) {
                Log.w(TAG, "yt-dlp output couldn't be read: $e")
                return@withContext YtdlpResult(emptyList(), "Couldn't read the video details from this page. Tap Search again")
            }
            YtdlpResult(parseYtdlpInfo(json, url), null)
        } finally {
            cookieFile?.delete()
        }
    }

    private fun ytdlpErrorLine(raw: String?): String {
        val line = raw.orEmpty().lines().lastOrNull { it.contains("ERROR", true) } ?: raw.orEmpty().lines().lastOrNull { it.isNotBlank() }.orEmpty()
        return line.substringAfter("ERROR:").trim()
    }

    fun friendlyYtdlpError(raw: String?): String {
        val msg = ytdlpErrorLine(raw)
        return when {
            msg.contains("Unsupported URL", true) -> "Getter can't read videos from this site directly. Play the video in Getter's browser and it can usually be detected there"
            msg.contains("DRM", true) -> "This video is copy-protected (DRM) and can't be downloaded"
            msg.contains("Sign in", true) || msg.contains("login", true) || msg.contains("cookies", true) ->
                "The site wants you signed in. Sign in on the page in Getter's browser, then try again" +
                    if (MediaCookies.enabled()) "" else " (also turn on “Use my browser sign-in” in Settings → Media Downloads)"
            msg.contains("Private video", true) -> "This video is private"
            msg.contains("Requested format", true) -> "The chosen quality isn't offered anymore. Search for the video again and pick another one"
            msg.contains("not available", true) || msg.contains("HTTP Error 404", true) || msg.contains("removed", true) ->
                "The video isn't available (removed, private or region-locked)"
            msg.contains("HTTP Error 429", true) -> "The site is limiting requests right now, try again in a while"
            msg.contains("timed out", true) -> "The site took too long to answer. Try again"
            msg.contains("Unable to resolve", true) || msg.contains("network", true) || msg.contains("Connection", true) ->
                "Network error while reading the page"
            msg.isBlank() -> "No video was found on this page"
            // Already one of our messages (a second pass must not wrap it again)
            listOf("Couldn't read this page", "The ", "This ", "Getter ", "No video").any { msg.startsWith(it) } -> msg.take(200)
            else -> "Couldn't read this page: " + msg.take(160)
        }
    }

    /** yt-dlp errors that trying again won't fix (unlike network trouble). */
    fun isLastingYtdlpError(raw: String?): Boolean {
        val msg = ytdlpErrorLine(raw)
        return listOf(
            "Unsupported URL", "DRM", "Sign in", "login", "Private video", "Requested format",
            "not available", "HTTP Error 404", "removed", "members-only", "copyright"
        ).any { msg.contains(it, true) }
    }

    /** Netscape cookie file for yt-dlp, from the browser's cookies for the page. */
    private fun writeCookieFile(context: Context, url: String, cookies: String?): File? {
        if (!MediaCookies.enabled()) return null
        val raw = cookies?.takeIf { it.isNotBlank() }
            ?: runCatching { android.webkit.CookieManager.getInstance().getCookie(url) }.getOrNull()
            ?: return null
        val dir = File(context.cacheDir, "media_cookies").apply { mkdirs() }
        // Left behind when the app was closed mid-search: never needed again
        val stale = System.currentTimeMillis() - 60 * 60 * 1000L
        dir.listFiles()?.filter { it.lastModified() < stale }?.forEach { it.delete() }
        return MediaCookies.writeNetscapeFile(File(dir, "c_${UUID.randomUUID()}.txt"), url, raw)
    }

    fun parseYtdlpInfo(json: JSONObject, inputUrl: String): List<MediaItem> {
        val entries = json.optJSONArray("entries")
        if (entries != null && json.optString("_type") in setOf("playlist", "multi_video")) {
            return (0 until entries.length()).mapNotNull { entries.optJSONObject(it) }
                .map { parseYtdlpEntry(it, inputUrl) }
                .filter { it.formats.isNotEmpty() || it.drmProtected }
        }
        return listOf(parseYtdlpEntry(json, inputUrl))
    }

    private fun parseYtdlpEntry(json: JSONObject, inputUrl: String): MediaItem {
        val title = json.optString("title").takeIf { it.isNotBlank() && it != "null" } ?: titleFromUrl(inputUrl)
        val duration = json.optDouble("duration", 0.0).takeIf { it.isFinite() } ?: 0.0
        val pageUrl = json.optString("webpage_url").takeIf { it.startsWith("http") } ?: inputUrl
        val extractor = json.optString("extractor_key").ifBlank { json.optString("extractor") }
        val isLive = json.optBoolean("is_live", false)
        val thumb = json.optString("thumbnail").takeIf { it.startsWith("http") }
        val raw = json.optJSONArray("formats") ?: JSONArray().apply {
            // A single-format result puts the format fields at the top level
            if (json.has("url")) put(json)
        }
        data class F(val o: JSONObject) {
            val id = o.optString("format_id")
            val vcodec: String? = o.optString("vcodec").takeIf { o.has("vcodec") && !o.isNull("vcodec") && it.isNotBlank() }
            val acodec: String? = o.optString("acodec").takeIf { o.has("acodec") && !o.isNull("acodec") && it.isNotBlank() }
            val hasVideo = vcodec != "none"
            val hasAudio = acodec != "none"
            val protocol = o.optString("protocol").lowercase(Locale.ROOT)
            val url = o.optString("url")
            val height = o.optInt("height", 0)
            val width = o.optInt("width", 0)
            val fps = o.optDouble("fps", 0.0).takeIf { it.isFinite() } ?: 0.0
            val tbr = o.optDouble("tbr", 0.0).takeIf { it.isFinite() } ?: 0.0
            val abr = o.optDouble("abr", 0.0).takeIf { it.isFinite() } ?: 0.0
            val ext = o.optString("ext").ifBlank { "mp4" }
            val size = o.optLong("filesize", 0L).takeIf { it > 0 } ?: o.optLong("filesize_approx", 0L).takeIf { it > 0 } ?: -1L
            val sizeExact = o.optLong("filesize", 0L) > 0
            val drm = o.optBoolean("has_drm", false)
            val langPref = o.optInt("language_preference", 0)
            val note = o.optString("format_note").takeIf { it.isNotBlank() && it != "null" }
            val needsYtdlp = protocol !in setOf("http", "https", "m3u8", "m3u8_native") ||
                o.has("extra_param_to_segment_url") || o.has("hls_aes") || o.has("fragments")
            val isHls = protocol.startsWith("m3u8")
            val headers: Map<String, String> = o.optJSONObject("http_headers")?.let { h ->
                buildMap {
                    val keys = h.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val lower = k.lowercase(Locale.ROOT)
                        if (lower in setOf("referer", "origin", "user-agent", "authorization") || lower.startsWith("x-")) {
                            put(k, h.optString(k))
                        }
                    }
                }
            } ?: emptyMap()
        }

        val all = (0 until raw.length()).mapNotNull { raw.optJSONObject(it) }.map { F(it) }
            .filter { it.url.startsWith("http") || it.needsYtdlp }
            .filterNot { it.protocol == "mhtml" || it.ext == "mhtml" } // storyboards
        val drmOnly = all.isNotEmpty() && all.all { it.drm }
        val usable = all.filterNot { it.drm }
        val container = MediaPreferences.container.value

        val audios = usable.filter { !it.hasVideo && it.hasAudio && it.acodec != null }
        fun bestAudioFor(video: F): F? {
            if (audios.isEmpty()) return null
            val sameFamily = audios.filter { it.isHls == video.isHls && it.needsYtdlp == video.needsYtdlp }.ifEmpty { audios }
            val preferAac = container == "mp4"
            return sameFamily.sortedWith(
                compareByDescending<F> { it.langPref }
                    .thenByDescending { if (preferAac && it.acodec?.startsWith("mp4a") == true) 1 else 0 }
                    .thenByDescending { it.abr.takeIf { a -> a > 0 } ?: it.tbr }
            ).first()
        }

        val formats = ArrayList<MediaFormat>()
        for (v in usable.filter { it.hasVideo }) {
            val audio = if (!v.hasAudio) bestAudioFor(v) else null
            val separateAudio = audio != null
            val selector = if (audio != null) "${v.id}+${audio.id}" else v.id
            val mode = when {
                isLive -> MediaDownloadMode.YTDLP
                v.needsYtdlp || (audio != null && audio.needsYtdlp) -> MediaDownloadMode.YTDLP
                audio != null && audio.isHls != v.isHls -> MediaDownloadMode.YTDLP
                v.isHls -> MediaDownloadMode.HLS
                separateAudio -> MediaDownloadMode.HTTP
                else -> null
            }
            val size = when {
                v.size > 0 && audio != null && audio.size > 0 -> v.size + audio.size
                v.size > 0 && audio == null -> v.size
                duration > 0 && (v.tbr + (audio?.tbr ?: audio?.abr ?: 0.0)) > 0 -> ((v.tbr + (audio?.tbr ?: audio?.abr ?: 0.0)) * 125.0 * duration).toLong()
                else -> -1L
            }
            val ext = when {
                mode == null -> v.ext
                else -> container
            }
            formats += MediaFormat(
                id = "yt-$selector",
                url = if (mode == MediaDownloadMode.YTDLP) pageUrlForYtdlp(json, inputUrl) else v.url,
                audioUrl = if (mode == MediaDownloadMode.YTDLP) null else audio?.url,
                mode = mode,
                width = v.width,
                height = v.height,
                fps = v.fps,
                vcodec = v.vcodec,
                acodec = audio?.acodec ?: v.acodec,
                bitrateKbps = v.tbr + (audio?.tbr ?: 0.0),
                ext = ext,
                sizeBytes = size,
                sizeIsEstimate = !(v.sizeExact && (audio == null || audio.sizeExact)),
                ytdlpSelector = selector,
                headers = v.headers,
                note = v.note,
                source = "yt-dlp"
            )
        }
        for (a in audios) {
            val webmOpus = a.ext == "webm" && a.acodec?.startsWith("opus", true) == true
            val mode = when {
                isLive || a.needsYtdlp -> MediaDownloadMode.YTDLP
                a.isHls -> MediaDownloadMode.HLS
                // WebM holding Opus: FFmpeg moves it into a real .opus file (no re-encoding)
                webmOpus -> MediaDownloadMode.HTTP
                else -> null
            }
            formats += MediaFormat(
                id = "yt-${a.id}",
                url = if (mode == MediaDownloadMode.YTDLP) pageUrlForYtdlp(json, inputUrl) else a.url,
                mode = mode,
                acodec = a.acodec,
                bitrateKbps = a.abr.takeIf { it > 0 } ?: a.tbr,
                ext = if (webmOpus) "opus" else a.ext,
                sizeBytes = a.size.takeIf { it > 0 } ?: if (duration > 0 && a.abr > 0) (a.abr * 125.0 * duration).toLong() else -1L,
                sizeIsEstimate = !a.sizeExact,
                isAudioOnly = true,
                ytdlpSelector = a.id,
                headers = a.headers,
                note = a.note,
                source = "yt-dlp"
            )
        }
        return MediaItem(
            title = title,
            pageUrl = pageUrl,
            thumbnailUrl = thumb,
            durationSec = duration,
            formats = sortFormats(formats),
            extractor = extractor,
            drmProtected = drmOnly
        )
    }

    private fun pageUrlForYtdlp(json: JSONObject, inputUrl: String): String =
        json.optString("webpage_url").takeIf { it.startsWith("http") } ?: inputUrl

    fun sortFormats(formats: List<MediaFormat>): List<MediaFormat> = formats.sortedWith(
        compareBy<MediaFormat> { if (it.isAudioOnly) 1 else 0 }
            .thenByDescending { it.height }
            .thenByDescending { it.fps }
            .thenByDescending { it.bitrateKbps }
    )

    /**
     * The formats shown by default: one per quality (and frame rate), picking the most compatible codec
     * (H.264, then VP9, H.265, AV1) unless that setting is off, and the best audio-only choices.
     */
    fun recommended(item: MediaItem): List<MediaFormat> {
        val preferH264 = MediaPreferences.preferH264.value
        fun codecRank(f: MediaFormat): Int {
            val c = f.vcodec?.lowercase(Locale.ROOT).orEmpty()
            return when {
                c.startsWith("avc") || c.startsWith("h264") -> if (preferH264) 0 else 2
                c.startsWith("vp09") || c.startsWith("vp9") -> 1
                c.startsWith("hev") || c.startsWith("hvc") -> 3
                c.startsWith("av01") -> if (preferH264) 4 else 0
                c.isEmpty() -> 1
                else -> 5
            }
        }
        val video = item.videoFormats
            .groupBy { it.height to (if (it.fps > 30.5) 60 else 30) }
            .values
            .map { group ->
                group.sortedWith(
                    compareBy<MediaFormat> { codecRank(it) }
                        .thenBy { if (it.mode == MediaDownloadMode.YTDLP) 1 else 0 }
                        .thenByDescending { it.bitrateKbps }
                ).first()
            }
        val audio = item.audioFormats
            .groupBy { MediaFormat.prettyCodec(it.acodec) ?: it.ext }
            .values
            .map { g -> g.maxByOrNull { it.bitrateKbps }!! }
            .sortedByDescending { it.bitrateKbps }
            .take(3)
        return sortFormats(video) + audio
    }

    /** The format picked by default for the user's preferred quality. */
    fun defaultChoice(formats: List<MediaFormat>): MediaFormat? {
        val max = MediaPreferences.preferredQuality.value.maxHeight
        val video = formats.filterNot { it.isAudioOnly }
        if (video.isEmpty()) return formats.firstOrNull()
        if (max <= 0) return video.first()
        return video.firstOrNull { it.height in 1..max } ?: video.last()
    }

    private fun titleFromUrl(url: String): String {
        val last = url.substringBefore('?').trimEnd('/').substringAfterLast('/')
        val name = runCatching { java.net.URLDecoder.decode(last, "UTF-8") }.getOrDefault(last).substringBeforeLast('.')
        return name.ifBlank { MediaHttp.hostOf(url) ?: "video" }
    }

    private fun extensionOf(url: String, type: String?): String {
        val fromUrl = url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (fromUrl.length in 2..4 && fromUrl.all { it.isLetterOrDigit() }) return fromUrl
        return when {
            type == null -> "mp4"
            type.contains("webm") -> "webm"
            type.contains("quicktime") -> "mov"
            type.contains("matroska") -> "mkv"
            type.contains("mpeg") && type.startsWith("audio") -> "mp3"
            type.startsWith("audio/mp4") -> "m4a"
            else -> "mp4"
        }
    }

    private val heightPattern = Regex("(?<![0-9])(2160|1440|1080|720|540|480|360|240|144)[pP]?(?![0-9])")

    fun heightFromUrl(url: String): Int =
        heightPattern.findAll(url.substringBefore('?')).mapNotNull { it.groupValues[1].toIntOrNull() }.lastOrNull() ?: 0
}
