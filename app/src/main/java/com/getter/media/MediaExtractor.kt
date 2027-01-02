package com.getter.media

import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import com.getter.core.NetworkMonitor
import com.getter.core.UserPreferencesManager
import com.getter.core.cleanMediaTitle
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
import kotlin.math.abs

object MediaExtractor {
    private const val TAG = "GetterMedia"
    private const val YTDLP_TIMEOUT_MS = 75_000L
    private const val MAX_SNIFFED = 12

    data class Request(
        val pageUrl: String,
        val pageTitle: String? = null,
        val sniffed: List<SniffedMedia> = emptyList(),
        val cookies: String? = null,
        val userAgent: String? = null,
        val referer: String? = null,
        // From an Incognito tab: never fall back to the normal browser's cookies.
        val incognito: Boolean = false,
        // The page is open in Getter's browser, so its video can be played there and picked up.
        val inBrowser: Boolean = true,
        // Subtitle files the page loaded or named.
        val pageSubtitles: List<MediaSubtitle> = emptyList(),
        // Reads the site again even if it was read a moment ago, for "Search again" and links that have run out.
        val isFresh: Boolean = false
    )

    data class Outcome(
        val items: List<MediaItem>,
        val notes: List<String>,
        // The link is a playlist (or a page listing several videos the tools didn't read one by one).
        val playlist: MediaPlaylist? = null
    )

    data class PlaylistOutcome(val playlist: MediaPlaylist?, val error: String?)

    suspend fun extract(
        context: Context,
        req: Request,
        onStage: (String) -> Unit = {},
        onPartial: ((Outcome) -> Unit)? = null
    ): Outcome = coroutineScope {
        val app = context.applicationContext
        MediaPreferences.init(app)
        val notes = mutableListOf<String>()

        val sniffed = req.sniffed.toMutableList()
        val directKind = MediaSniffer.classify(req.pageUrl, null)
        if (directKind != null && sniffed.none { it.key == MediaSniffer.dedupeKey(req.pageUrl) }) {
            sniffed += SniffedMedia(req.pageUrl, directKind, req.pageUrl, req.pageTitle.orEmpty(), emptyMap(), null)
        }

        // What was found here before is more than what the page has loaded by now.
        var isKnownShown = false
        val runYtdlp = MediaPreferences.useYtdlp.value && directKind != StreamKind.HLS && directKind != StreamKind.PROGRESSIVE
        val ytdlpJob = if (runYtdlp) {
            async(Dispatchers.IO) {
                onStage("Checking the site for videos…")
                try {
                    ytdlpExtract(app, req.pageUrl, req) { known ->
                        val items = withoutNumber(known.items.filter { it.formats.isNotEmpty() || it.drmProtected })
                        if (items.isNotEmpty() && onPartial != null) {
                            isKnownShown = true
                            onPartial(Outcome(withPageSubtitles(items, req.pageSubtitles), emptyList()))
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "yt-dlp on ${MediaHttp.hostOf(req.pageUrl)} failed", e)
                    YtdlpResult(emptyList(), friendlyYtdlpError(e.message))
                }
            }
        } else null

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
        if (onPartial != null && ytdlpJob != null && ytdlpJob.isActive && !isKnownShown) {
            val early = mergeSniffed(sniffedItems, req)
            if (early.any { it.formats.isNotEmpty() }) onPartial(Outcome(withPageSubtitles(early, req.pageSubtitles), emptyList()))
        }
        val yt = ytdlpJob?.await()
        yt?.error?.let { notes += it }

        val ytItems = readStreams(withoutNumber(yt?.items.orEmpty().filter { it.formats.isNotEmpty() || it.drmProtected }), req)
        if (yt?.items.orEmpty().any { it.isLive && it.formats.isEmpty() && !it.drmProtected }) notes += CANT_RECORD
        val ytIsGeneric = ytItems.isNotEmpty() && ytItems.all { it.extractor.equals("generic", true) }
        val merged = mergeSniffed(sniffedItems, req)
        val items = when {
            ytItems.isEmpty() -> merged
            ytIsGeneric && merged.isNotEmpty() -> merged + ytItems.filterNot { covers(merged, it) }
            else -> ytItems + merged.filterNot { covers(ytItems, it) }
        }.let { withPageSubtitles(it, req.pageSubtitles) }
        val playlist = yt?.playlist
        if (items.isEmpty() && playlist != null) {
            // The playlist is the result; nothing to explain.
        } else if (items.isEmpty() && sniffed.isEmpty()) {
            if (!req.inBrowser) {
                if (notes.isEmpty()) notes += "No video was found on this page"
            } else if (DRM_NOTE !in notes) {
                notes += "No video stream was seen on this page yet. Start playing the video, then try again."
            }
        } else if (items.isEmpty() && sniffed.any { it.kind == StreamKind.HLS || it.kind == StreamKind.DASH }) {
            Log.w(TAG, "None of ${sniffed.size} sniffed streams could be read: " +
                sniffed.take(5).joinToString { MediaHttp.hostOf(it.url) + " " + it.kind })
            notes += "The page's video stream was found but couldn't be read yet. Let the video play for a few seconds, then tap Search again."
        }
        Outcome(items, if (items.isEmpty() && playlist != null) emptyList() else notes.distinct(), playlist)
    }

    /**
     * For streams that the video tools only found by reading a page, they don't tell what is live, and miss the sound
     * when the stream doesn't name its codecs. So Getter reads those itself.
     */
    private suspend fun readStreams(items: List<MediaItem>, req: Request): List<MediaItem> = coroutineScope {
        items.map { item ->
            async(Dispatchers.IO) {
                val list = item.streamListUrl?.takeIf { item.extractor.lowercase(Locale.ROOT) in plainPageExtractors } ?: return@async item
                val stream = try {
                    val media = SniffedMedia(list, StreamKind.HLS, item.pageUrl, item.title, emptyMap(), null)
                    fromHls(list, sessionFor(media, req), item.title, item.pageUrl)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Reading a stream on ${MediaHttp.hostOf(list)} failed: $e")
                    null
                }
                if (stream == null || stream.formats.isEmpty()) item else withStream(item, stream)
            }
        }.awaitAll()
    }

    /** [item] with the formats that its [stream] really has. */
    internal fun withStream(item: MediaItem, stream: MediaItem): MediaItem = item.copy(
        formats = stream.formats,
        durationSec = if (stream.isLive) 0.0 else item.durationSec.takeIf { it > 0 } ?: stream.durationSec,
        isLive = stream.isLive,
        subtitles = if (stream.isLive) emptyList() else stream.subtitles.ifEmpty { item.subtitles }
    )

    /** The video tools number the videos written into a page, even when there is only one. */
    internal fun withoutNumber(items: List<MediaItem>): List<MediaItem> {
        val video = items.singleOrNull()?.takeIf { it.extractor.startsWith("html5", ignoreCase = true) } ?: return items
        return listOf(video.copy(title = video.title.removeSuffix(" (1)")))
    }

    /** What the video tools call their lookup when they don't know the site and read its page. */
    internal val plainPageExtractors = setOf("generic", "html5mediaembed", "html5")

    /** Whether the video tools know the site of [item], and with it which video its page is about. */
    fun isFromKnownSite(item: MediaItem): Boolean = item.extractor.lowercase(Locale.ROOT) !in plainPageExtractors + setOf("page", "hls")

    /** With several videos on a page, nobody knows which one its subtitles are for. */
    internal fun withPageSubtitles(items: List<MediaItem>, subtitles: List<MediaSubtitle>): List<MediaItem> {
        val video = items.singleOrNull() ?: return items
        if (subtitles.isEmpty() || video.videoFormats.isEmpty() || video.isLive) return items
        // A stream or a known site names all of its subtitles. On other pages, only those written in the page are found.
        if (video.subtitles.isNotEmpty() && video.extractor.lowercase(Locale.ROOT) !in plainPageExtractors) return items
        val known = video.subtitles.mapNotNull { it.url }.toSet()
        return listOf(video.copy(subtitles = StreamSubtitles.withOwnCodes(video.subtitles + subtitles.filterNot { it.url in known })))
    }

    private const val CANT_RECORD = "This live stream can't be recorded. Try again after it ends"

    const val NO_PLAYLIST = "No playlist was found at this link"

    /**
     * Lists the playlist behind [url] (also for a `watch?v=…&list=…` link, which normally reads only the
     * one video). Entries are listed without being read, so even long playlists come back quickly.
     */
    suspend fun extractPlaylist(context: Context, url: String, req: Request, start: Int = 1): PlaylistOutcome = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        MediaPreferences.init(app)
        val result = try {
            // Listing never needs the browser's user agent, and with a phone one YouTube quietly
            // answers with just the single video instead of the list.
            ytdlpExtract(app, url, req.copy(userAgent = null), wholePlaylist = true, start = start.coerceAtLeast(1))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Playlist on ${MediaHttp.hostOf(url)} failed", e)
            YtdlpResult(emptyList(), friendlyYtdlpError(e.message))
        }
        val playlist = result.playlist
        when {
            playlist != null && playlist.entries.isNotEmpty() -> PlaylistOutcome(playlist, null)
            result.error != null -> PlaylistOutcome(null, result.error)
            else -> PlaylistOutcome(null, NO_PLAYLIST)
        }
    }

    private fun mergeSniffed(items: List<MediaItem>, req: Request): List<MediaItem> {
        if (items.size <= 1) return items
        val drm = items.filter { it.drmProtected && it.formats.isEmpty() }
        // Next to a live stream, other videos are mostly ads.
        val (live, usable) = items.filter { it.formats.isNotEmpty() }.partition { it.isLive }
        if (live.isNotEmpty()) {
            val stream = combine(live).let { it.copy(title = req.pageTitle?.takeIf(String::isNotBlank) ?: it.title) }
            return listOf(stream) + mergeSniffed(usable, req)
        }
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
        val others = apart.groupBy { (it.durationSec / 5).toLong() }.values.map { group ->
            combine(group).let { it.copy(title = (pageTitle ?: it.title) + " (" + clipLabel(it.durationSec) + ")") }
        }.sortedByDescending { it.durationSec }
        return listOf(merged) + others
    }

    private fun combine(items: List<MediaItem>): MediaItem {
        val best = items.maxByOrNull { it.durationSec } ?: items.first()
        if (items.size == 1) return best
        val masterVariantKeys = items.flatMap { it.formats }.filter { it.source == "hls-master" }
            .map { MediaSniffer.dedupeKey(it.url) }.toSet()
        val formats = items.flatMap { it.formats }
            .filterNot { it.source == "hls-media" && MediaSniffer.dedupeKey(it.url) in masterVariantKeys }
            .distinctBy { MediaSniffer.dedupeKey(it.url) + "|" + (it.audioUrl ?: "") }
            .distinctBy { it.id }
        val subtitles = items.firstOrNull { it.subtitles.isNotEmpty() }?.subtitles.orEmpty()
        return best.copy(formats = sortFormats(formats), durationSec = items.maxOf { it.durationSec }, subtitles = subtitles)
    }

    private fun clipLabel(sec: Double): String {
        val s = sec.toLong()
        return if (s >= 60) "${s / 60}:${"%02d".format(Locale.ROOT, s % 60)} clip" else "${s}s clip"
    }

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

    private fun tag(url: String): String = Integer.toHexString(MediaSniffer.dedupeKey(url).hashCode())

    private fun covers(existing: List<MediaItem>, candidate: MediaItem): Boolean {
        val keys = existing.flatMap { it.formats }.map { MediaSniffer.dedupeKey(it.url) }.toSet()
        return candidate.formats.isNotEmpty() && candidate.formats.all { MediaSniffer.dedupeKey(it.url) in keys }
    }

    private fun sessionFor(media: SniffedMedia, req: Request): MediaHttp.Session {
        val referer = media.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
            ?: req.referer ?: media.pageUrl.ifBlank { req.pageUrl }
        return MediaHttp.Session(
            cookies = req.cookies,
            cookieHost = MediaHttp.hostOf(req.pageUrl),
            userAgent = req.userAgent,
            referer = referer,
            headers = media.headers.filterKeys { !it.equals("Referer", true) },
            allowBrowserCookies = !req.incognito
        )
    }

    /**
     * Reads the stream or file [media] of an open page, without asking the site for more. Null when it can't be read.
     * Small files are left out as noises of the page, unless the user [asked][isAskedFor] for this one.
     */
    suspend fun readStream(context: Context, media: SniffedMedia, req: Request, isAskedFor: Boolean = false): MediaItem? = withContext(Dispatchers.IO) {
        MediaPreferences.init(context)
        try {
            fromSniffed(context.applicationContext, media, req, isAskedFor)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Reading ${MediaHttp.hostOf(media.url)} ${media.kind} failed: $e")
            null
        }
    }

    /** What the pieces of [media] hold. Null when it isn't known, as of encrypted ones. */
    private fun contentOf(media: HlsMediaPlaylist, session: MediaHttp.Session): StreamContent? = runCatching {
        val piece = media.segments.first()
        val head = piece.init?.let { init ->
            if (init.byteRange != null) MediaHttp.fetchBytes(init.uri, session, init.byteRange) else MediaHttp.firstBytes(init.uri, session, 8 * 1024)
        } ?: if (piece.key != null || piece.byteRange != null) return null else MediaHttp.firstBytes(piece.uri, session, 188 * 24)
        StreamContent.of(head)
    }.getOrNull()

    private suspend fun fromSniffed(context: Context, media: SniffedMedia, req: Request, isAskedFor: Boolean = false): MediaItem? {
        // A stream can load before the title of its page has changed, so the title it was seen with may be the last page's.
        val titleNow = req.pageTitle?.takeIf { !it.startsWith("http", true) && MediaSniffer.samePage(media.pageUrl, req.pageUrl) }.orEmpty()
        val title = media.name.ifBlank { titleNow }.ifBlank { media.pageTitle }.ifBlank { req.pageTitle.orEmpty() }.ifBlank { titleFromUrl(media.url) }
        val key = "${media.kind} ${MediaPreferences.container.value} ${media.url}".takeUnless { req.incognito }
        if (key != null && !req.isFresh) {
            ReadStreams.get(key, networkNow())?.let { known ->
                return known.copy(
                    title = title, pageUrl = media.pageUrl.ifBlank { req.pageUrl }, song = media.song ?: known.song,
                    thumbnailUrl = media.song?.coverUrl ?: known.thumbnailUrl
                )
            }
        }
        return readSniffed(context, media, req, title, isAskedFor)?.also { if (key != null) ReadStreams.put(key, it, networkNow()) }
    }

    private suspend fun readSniffed(context: Context, media: SniffedMedia, req: Request, title: String, isAskedFor: Boolean): MediaItem? {
        val session = sessionFor(media, req)
        return when (media.kind) {
            StreamKind.HLS -> fromHls(media.url, session, title, media.pageUrl.ifBlank { req.pageUrl })
                ?.copy(song = media.song, thumbnailUrl = media.song?.coverUrl)
            StreamKind.PROGRESSIVE -> {
                val (size, type) = MediaHttp.probeSize(media.url, session)
                if (type?.startsWith("text/html", true) == true) return null
                if (size in 0..(if (isAskedFor) 0L else 200 * 1024L)) return null
                val ext = (if (isKindUnknown(media.url, type)) MediaMuxer.soundTypeOf(MediaHttp.firstBytes(media.url, session, 12)) else null)
                    ?: extensionOf(media.url, type)
                val isAudio = type?.startsWith("audio/", true) == true || ext in setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")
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

    suspend fun fromHls(url: String, session: MediaHttp.Session, title: String, pageUrl: String): MediaItem? {
        val (text, finalUrl) = MediaHttp.fetchText(url, session)
        if (!HlsParser.isPlaylist(text)) return null
        val headers = headersWithReferer(session)
        val container = MediaPreferences.container.value
        if (HlsParser.isMaster(text)) {
            val master = HlsParser.parseMaster(text, finalUrl)
            if (master.variants.isEmpty()) return null
            val probeVariant = master.variants.maxByOrNull { it.bandwidth } ?: master.variants.first()
            val media = runCatching {
                val (mt, mu) = MediaHttp.fetchText(probeVariant.uri, session)
                HlsParser.parseMedia(mt, mu)
            }.getOrNull()
            val isLive = media?.isSurelyLive == true
            // Of a live stream only the last bit is listed.
            val duration = if (isLive) 0.0 else media?.durationSec ?: 0.0
            if (media?.hasDrm == true) {
                return MediaItem(title, pageUrl, null, duration, emptyList(), "hls", drmProtected = true)
            }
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
                val sounds = master.soundsFor(v)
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
                    note = audio?.name?.takeIf { it.isNotBlank() && sounds.isEmpty() }?.let { "Audio: $it" },
                    source = "hls-master",
                    sounds = if (audioOnlyVariant) emptyList() else sounds
                )
            }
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
                    source = "hls-master",
                    sound = master.soundOf(r)
                )
            }
            // Loads the picture too and leaves it out of the file; else only other languages would be offered as sound.
            val fromVideo = master.soundOnlyInVideo()?.let { (variant, sound) ->
                MediaFormat(
                    id = "hls-audio-video-${tag(variant.uri)}",
                    url = variant.uri,
                    mode = MediaDownloadMode.HLS,
                    acodec = "mp4a",
                    ext = "m4a",
                    isAudioOnly = true,
                    headers = headers,
                    note = sound.name ?: sound.lang,
                    source = "hls-master",
                    sound = sound
                )
            }
            return MediaItem(title, pageUrl, null, duration, sortFormats(formats + listOfNotNull(fromVideo) + audioFormats), "hls", isLive = isLive, subtitles = if (isLive) emptyList() else StreamSubtitles.of(master))
        }

        val media = HlsParser.parseMedia(text, finalUrl)
        if (media.segments.isEmpty()) return null
        if (media.hasDrm) return MediaItem(title, pageUrl, null, media.durationSec, emptyList(), "hls", drmProtected = true)
        val first = media.segments[media.segments.size / 2]
        val segSize = first.byteRange?.length ?: MediaHttp.probeSize(first.uri, session).first
        val isLive = media.isSurelyLive
        val estimate = if (segSize > 0) segSize * media.segments.size else -1L
        val content = contentOf(media, session)
        val isSound = content != null && !content.hasPicture
        return MediaItem(
            title = title,
            pageUrl = pageUrl,
            thumbnailUrl = null,
            durationSec = if (isLive) 0.0 else media.durationSec,
            formats = listOf(
                MediaFormat(
                    id = "hls-stream-${tag(finalUrl)}",
                    url = url,
                    mode = MediaDownloadMode.HLS,
                    height = if (isSound) 0 else heightFromUrl(url),
                    acodec = content?.soundCodec,
                    ext = if (isSound) "m4a" else container,
                    isAudioOnly = isSound,
                    sizeBytes = if (isLive) -1L else estimate,
                    bitrateKbps = if (estimate > 0 && media.durationSec > 0) estimate * 8 / media.durationSec / 1000 else 0.0,
                    headers = headers,
                    note = "Stream",
                    source = "hls-media"
                )
            ),
            extractor = "hls",
            isLive = isLive
        )
    }

    private data class YtdlpResult(
        val items: List<MediaItem>,
        val error: String?,
        val playlist: MediaPlaylist? = null,
        // The site answered with an error that a plainer request might avoid (not a timeout, DRM, private video…).
        val retryable: Boolean = false,
        /** The answer of the video tools that this was read from. */
        val answer: String? = null
    )

    private fun foundFolder(context: Context) = File(context.applicationContext.cacheDir, FoundVideos.FOLDER)

    private var savedIn: File? = null
    // Without a history, nothing about the pages is written to the phone.
    private val foundVideos = FoundVideos { savedIn?.takeIf { UserPreferencesManager.browserKeepHistory.value } }

    private val startedAt = System.currentTimeMillis()

    /** Another one after each change of the network and each start of the app. */
    private fun networkNow(): String = "$startedAt ${NetworkMonitor.networkState.value.networkGeneration}"

    private fun signInsFor(url: String, req: Request): Set<String> {
        if (!MediaCookies.enabled()) return emptySet()
        return FoundVideos.signInsIn(req.cookies?.takeIf { it.isNotBlank() } ?: runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull())
    }

    /** Whether what the site of [req] has is known already, so that it takes no time to ask. */
    suspend fun isRemembered(context: Context, req: Request): Boolean = withContext(Dispatchers.IO) {
        savedIn = foundFolder(context)
        !req.incognito && !req.isFresh &&
            foundVideos.get(FoundVideos.keyOf(req.pageUrl), signInsFor(req.pageUrl, req), MediaRuntime.state.value.ytdlpVersion) != null
    }

    /** Clear Browsing Data. */
    fun forgetAll(context: Context) {
        foundVideos.clear(foundFolder(context))
        ReadStreams.clear()
    }

    /** [onUnchecked] gets what is known while it is found out whether that still works. */
    private fun remembered(key: String, url: String, req: Request, wholePlaylist: Boolean, start: Int, onUnchecked: (YtdlpResult) -> Unit): YtdlpResult? {
        val answer = foundVideos.get(key, signInsFor(url, req), MediaRuntime.state.value.ytdlpVersion) ?: return null
        val result = runCatching { resultOf(answer.text(), url, wholePlaylist, start) }.getOrNull() ?: return null
        if (answer.network != networkNow()) {
            onUnchecked(result)
            val code = tryOut(result.items, url, req)
            if (code != null && code !in 200..299) {
                Log.i(TAG, "What was found on ${MediaHttp.hostOf(url)} doesn't load anymore ($code); reading it again")
                // Without a network, it may still be good later.
                if (code > 0) foundVideos.remove(key)
                return null
            }
            answer.network = networkNow()
        }
        return result
    }

    /** What a server says to one of the addresses in [items], 0 when it can't be reached. Null when there is none to try. */
    private fun tryOut(items: List<MediaItem>, url: String, req: Request): Int? {
        val format = items.flatMap { it.formats }.firstOrNull {
            it.mode != MediaDownloadMode.YTDLP && it.url.startsWith("http") && it.availableAt * 1000 <= System.currentTimeMillis()
        } ?: return null
        fun header(name: String) = format.headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
        val session = MediaHttp.Session(
            cookies = req.cookies, cookieHost = MediaHttp.hostOf(url), userAgent = header("User-Agent") ?: req.userAgent,
            referer = header("Referer") ?: url, headers = format.headers, allowBrowserCookies = !req.incognito
        )
        return MediaHttp.probe(format.url, session).code
    }

    private fun resultOf(answer: String, url: String, wholePlaylist: Boolean, start: Int): YtdlpResult {
        val json = JSONObject(answer)
        val playlist = if (wholePlaylist || MediaPlaylists.hasUnresolvedEntries(json)) MediaPlaylists.parse(json, url, start) else null
        return YtdlpResult(parseYtdlpInfo(json, url), null, playlist, answer = answer)
    }

    private suspend fun ytdlpExtract(
        context: Context,
        url: String,
        req: Request,
        wholePlaylist: Boolean = false,
        start: Int = 1,
        onUnchecked: (YtdlpResult) -> Unit = {}
    ): YtdlpResult {
        if (req.incognito) return ytdlpExtractNow(context, url, req, wholePlaylist, start)
        savedIn = foundFolder(context)
        val key = FoundVideos.keyOf(url, wholePlaylist, start)
        if (!req.isFresh) remembered(key, url, req, wholePlaylist, start, onUnchecked)?.let { return it }
        val network = networkNow()
        val result = ytdlpExtractNow(context, url, req, wholePlaylist, start)
        val answer = result.answer
        if (answer != null && (result.items.any { it.formats.isNotEmpty() } || result.playlist?.entries?.isNotEmpty() == true)) {
            val until = FoundVideos.validUntil(JSONObject(answer), System.currentTimeMillis())
            if (until != null) foundVideos.put(key, answer, until, signInsFor(url, req), MediaRuntime.state.value.ytdlpVersion, network)
        }
        return result
    }

    private suspend fun ytdlpExtractNow(context: Context, url: String, req: Request, wholePlaylist: Boolean, start: Int): YtdlpResult {
        // SoundCloud's page for phones never works for the video tools, so asking for it only costs time.
        if (isSoundCloud(url)) return ytdlpExtractOnce(context, url, req.copy(userAgent = null), wholePlaylist, start)
        val first = ytdlpExtractOnce(context, url, req, wholePlaylist, start)
        if (first.error == null || !first.retryable || req.userAgent.isNullOrBlank()) return first
        // The browser's phone user agent makes some sites (YouTube playlists and channels) send a
        // mobile page the video tools can't read; ask once more with the tools' own user agent.
        Log.i(TAG, "yt-dlp on ${MediaHttp.hostOf(url)} failed with the browser user agent; retrying without it")
        val second = ytdlpExtractOnce(context, url, req.copy(userAgent = null), wholePlaylist, start)
        return if (second.error == null) second else first
    }

    internal fun isSoundCloud(url: String): Boolean = ".${MediaHttp.hostOf(url)}".endsWith(".soundcloud.com")

    private suspend fun ytdlpExtractOnce(
        context: Context,
        url: String,
        req: Request,
        wholePlaylist: Boolean,
        start: Int
    ): YtdlpResult = withContext(Dispatchers.IO) {
        if (!MediaRuntime.ensureReady(context)) {
            return@withContext YtdlpResult(emptyList(), MediaRuntime.state.value.initError ?: "The video tools aren't ready yet. Check your connection and tap Search again.")
        }
        val request = YoutubeDLRequest(url)
        request.addOption("--dump-single-json")
        request.addOption(if (wholePlaylist) "--yes-playlist" else "--no-playlist")
        // Playlist entries are listed, not read one by one: reading each video took too long on phones.
        request.addOption("--flat-playlist")
        request.addOption("--playlist-items", "$start:${start + MediaPlaylists.MAX_ENTRIES - 1}")
        request.addOption("--no-check-formats")
        req.userAgent?.takeIf { it.isNotBlank() }?.let { request.addOption("--user-agent", it) }
        req.referer?.takeIf { it.isNotBlank() && it != url }?.let { request.addOption("--referer", it) }
        val cookieFile = writeCookieFile(context, url, req.cookies, allowBrowserCookies = !req.incognito)
        cookieFile?.let { request.addOption("--cookies", it.absolutePath) }
        MediaRuntime.applyNetworkOptions(request)
        val processId = "extract-" + UUID.randomUUID().toString()
        try {
            val res = try {
                withTimeout(YTDLP_TIMEOUT_MS) { MediaRuntime.runYtdlp(context, request, processId, browserCookies = cookieFile != null && !req.incognito) }
            } catch (e: TimeoutCancellationException) {
                coroutineContext.ensureActive()
                return@withContext YtdlpResult(emptyList(), "Checking this page took too long. Try again, or play the video first so Getter can detect it.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withContext YtdlpResult(emptyList(), friendlyYtdlpError(e.message), retryable = !isLastingYtdlpError(e.message))
            }
            val out = res.out.trim()
            val jsonStart = out.indexOf('{')
            val jsonEnd = out.lastIndexOf('}')
            if (jsonStart < 0 || jsonEnd <= jsonStart) {
                return@withContext YtdlpResult(emptyList(), friendlyYtdlpError(res.err), retryable = !isLastingYtdlpError(res.err))
            }
            try {
                resultOf(out.substring(jsonStart, jsonEnd + 1), url, wholePlaylist, start)
            } catch (e: Exception) {
                Log.w(TAG, "yt-dlp output couldn't be read: $e")
                YtdlpResult(emptyList(), "Couldn't read the video details from this page. Tap Search again")
            }
        } finally {
            cookieFile?.delete()
        }
    }

    private fun ytdlpErrorLine(raw: String?): String {
        val line = raw.orEmpty().lines().lastOrNull { it.contains("ERROR", true) } ?: raw.orEmpty().lines().lastOrNull { it.isNotBlank() }.orEmpty()
        return line.substringAfter("ERROR:").trim()
    }

    private const val DRM_NOTE = "This video is copy-protected (DRM) and can't be downloaded"

    /** Whether opening the page in the browser, or newer video tools, could still get the video [notes] are about. */
    fun canStillWork(notes: List<String>): Boolean = DRM_NOTE !in notes

    fun friendlyYtdlpError(raw: String?): String {
        val msg = ytdlpErrorLine(raw)
        return when {
            msg.contains("Unsupported URL", true) -> "Getter can't read videos from this site directly. Play the video in Getter's browser and it can usually be detected there"
            msg.contains("DRM", true) -> DRM_NOTE
            msg.contains("Sign in", true) || msg.contains("login", true) || msg.contains("cookies", true) ->
                "The site wants you signed in. Sign in on the page in Getter's browser, then try again" +
                    if (MediaCookies.enabled()) "" else " (also turn on “Use my browser sign-in” in Settings → Media Downloads)"
            msg.contains("Private video", true) -> "This video is private"
            msg.contains("Requested format", true) -> "The chosen quality isn't offered anymore. Search for the video again and pick another one"
            msg.contains("HTTP Error 404", true) -> "The site has nothing at this address (error 404)"
            msg.contains("HTTP Error 403", true) ->
                "The site refused the request (error 403). Open the page in Getter's browser and try again there"
            msg.contains("not available", true) || msg.contains("removed", true) ->
                "The video isn't available (removed, private or region-locked)"
            msg.contains("HTTP Error 429", true) -> "The site is limiting requests right now, try again in a while"
            msg.contains("timed out", true) -> "The site took too long to answer. Try again"
            msg.contains("Unable to resolve", true) || msg.contains("network", true) || msg.contains("Connection", true) ->
                "Network error while reading the page"
            msg.isBlank() -> "No video was found on this page"
            listOf("Couldn't read this page", "The ", "This ", "Getter ", "No video").any { msg.startsWith(it) } -> msg.take(200)
            else -> "Couldn't read this page: " + msg.take(160)
        }
    }

    fun isLastingYtdlpError(raw: String?): Boolean {
        val msg = ytdlpErrorLine(raw)
        return listOf(
            "Unsupported URL", "DRM", "Sign in", "login", "Private video", "Requested format",
            "not available", "HTTP Error 404", "removed", "members-only", "copyright"
        ).any { msg.contains(it, true) }
    }

    private fun writeCookieFile(context: Context, url: String, cookies: String?, allowBrowserCookies: Boolean): File? {
        if (!MediaCookies.enabled()) return null
        val raw = cookies?.takeIf { it.isNotBlank() }
            ?: (if (allowBrowserCookies) runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull() else null)
            ?: return null
        val dir = File(context.cacheDir, "media_cookies").apply { mkdirs() }
        val stale = System.currentTimeMillis() - 60 * 60 * 1000L
        dir.listFiles()?.filter { it.lastModified() < stale }?.forEach { it.delete() }
        return MediaCookies.writeNetscapeFile(File(dir, "c_${UUID.randomUUID()}.txt"), url, raw)
    }

    fun parseYtdlpInfo(json: JSONObject, inputUrl: String): List<MediaItem> {
        val entries = json.optJSONArray("entries")
        if (entries != null && json.optString("_type") in setOf("playlist", "multi_video")) {
            return (0 until entries.length()).mapNotNull { entries.optJSONObject(it) }
                // Entries that were only listed (flat playlist) have no formats yet; they're offered as a playlist.
                .filterNot { it.optString("_type") in setOf("url", "url_transparent", "playlist") }
                .map { parseYtdlpEntry(it, inputUrl) }
                .filter { it.formats.isNotEmpty() || it.drmProtected }
        }
        return listOf(parseYtdlpEntry(json, inputUrl))
    }

    /**
     * What the video tools picked for [info], with the addresses to load it from. Null when only they can load it.
     * [info] is changed by this.
     */
    fun pickedFormat(info: JSONObject, pageUrl: String, isSound: Boolean): MediaFormat? {
        if (info.has("entries") || info.optBoolean("is_live", false)) return null
        val picked = info.optJSONArray("requested_formats") ?: JSONArray().put(JSONObject(info, FORMAT_FIELDS))
        val formats = parseYtdlpEntry(info.put("formats", picked), pageUrl).formats
        val format = formats.firstOrNull { it.isAudioOnly == isSound } ?: formats.firstOrNull().takeIf { isSound } ?: return null
        val isSoundLost = !isSound && picked.length() > 1 && format.audioUrl == null
        return format.takeIf { it.mode != MediaDownloadMode.YTDLP && !isSoundLost && it.url.startsWith("http") }
    }

    private val FORMAT_FIELDS = arrayOf(
        "format_id", "vcodec", "acodec", "protocol", "url", "height", "width", "fps", "tbr", "abr", "ext", "filesize", "filesize_approx",
        "has_drm", "language", "language_preference", "format_note", "http_headers", "extra_param_to_segment_url", "hls_aes", "fragments", "available_at"
    )

    private fun parseYtdlpEntry(json: JSONObject, inputUrl: String): MediaItem {
        val title = json.optString("title").takeIf { it.isNotBlank() && it != "null" } ?: titleFromUrl(inputUrl)
        val duration = json.optDouble("duration", 0.0).takeIf { it.isFinite() } ?: 0.0
        val pageUrl = pageUrlForYtdlp(json, inputUrl)
        val extractor = json.optString("extractor_key").ifBlank { json.optString("extractor") }
        val isLive = json.optBoolean("is_live", false)
        val thumb = json.optString("thumbnail").takeIf { it.startsWith("http") }
        val raw = json.optJSONArray("formats") ?: JSONArray().apply {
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
            val availableAt = o.optLong("available_at", 0L)
            val langPref = o.optInt("language_preference", 0)
            val note = o.optString("format_note").takeIf { it.isNotBlank() && it != "null" }
            val sound = MediaSound(
                lang = o.optString("language").takeIf { it.isNotBlank() && it != "null" }?.let(StreamSubtitles::shortCode),
                // For people who can't see the picture; everything else the note says is about the quality.
                name = "Descriptive".takeIf { note?.contains("descriptive", true) == true },
                url = o.optString("url").takeIf { it.startsWith("http") },
                id = id,
                codec = acodec,
                sizeBytes = size,
                isOriginal = note?.contains("original", true) == true
            )
            val needsYtdlp = protocol !in setOf("http", "https", "m3u8", "m3u8_native") ||
                o.has("extra_param_to_segment_url") || o.has("hls_aes") || o.has("fragments")
            val isHls = protocol.startsWith("m3u8")
            val listUrl = o.optString("manifest_url").takeIf { isHls && it.startsWith("http") }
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
            .filterNot { it.protocol == "mhtml" || it.ext == "mhtml" }
        val drmOnly = all.isNotEmpty() && all.all { it.drm }
        val usable = all.filterNot { it.drm }
        val container = MediaPreferences.container.value

        // yt-dlp says "none" for what a format doesn't have. A codec it couldn't find out is missing instead, which is
        // common for the separate sound of HLS streams. Those go from worst to best, so the best comes first here.
        val sounds = usable.filter { !it.hasVideo && it.hasAudio }
        val audios = sounds.filter { it.acodec != null }.ifEmpty { sounds.asReversed() }
        /** What goes with [video], best first. */
        fun audiosFor(video: F): List<F> {
            val sameFamily = audios.filter { it.isHls == video.isHls && it.needsYtdlp == video.needsYtdlp }.ifEmpty { audios }
            val preferAac = container == "mp4"
            return sameFamily.sortedWith(
                compareByDescending<F> { it.langPref }
                    .thenByDescending { if (preferAac && it.acodec?.startsWith("mp4a") == true) 1 else 0 }
                    // YouTube's version with quiet and loud parts evened out.
                    .thenBy { if (it.id.endsWith("-drc")) 1 else 0 }
                    .thenByDescending { it.abr.takeIf { a -> a > 0 } ?: it.tbr }
            )
        }

        val formats = ArrayList<MediaFormat>()
        // Of what is live, Getter records the streams that are made of pieces.
        fun canGet(format: F) = !isLive || (format.isHls && !format.needsYtdlp)
        for (v in usable.filter { it.hasVideo && canGet(it) }) {
            val fitting = if (!v.hasAudio) audiosFor(v) else emptyList()
            val audio = fitting.firstOrNull()
            // The best of each language. They have to be loaded in the same way.
            val sounds = fitting.filter { it.isHls == audio?.isHls && it.needsYtdlp == audio.needsYtdlp }.map { it.sound }.distinctBy { it.key }
            val separateAudio = audio != null
            val selector = if (audio != null) "${v.id}+${audio.id}" else v.id
            val mode = when {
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
                source = "yt-dlp",
                sounds = if (isLive || sounds.size < 2) emptyList() else sounds,
                availableAt = fitting.maxOfOrNull { it.availableAt }.let { maxOf(it ?: 0L, v.availableAt) }
            )
        }
        for (a in audios.filter(::canGet)) {
            val webmOpus = a.ext == "webm" && a.acodec?.startsWith("opus", true) == true
            val mode = when {
                a.needsYtdlp -> MediaDownloadMode.YTDLP
                a.isHls -> MediaDownloadMode.HLS
                webmOpus -> MediaDownloadMode.HTTP
                else -> null
            }
            formats += MediaFormat(
                id = "yt-${a.id}",
                url = if (mode == MediaDownloadMode.YTDLP) pageUrlForYtdlp(json, inputUrl) else a.url,
                mode = mode,
                acodec = a.acodec,
                bitrateKbps = a.abr.takeIf { it > 0 } ?: a.tbr,
                ext = if (webmOpus) "opus" else if (a.ext == "mp4") "m4a" else a.ext,
                sizeBytes = a.size.takeIf { it > 0 } ?: if (duration > 0 && a.abr > 0) (a.abr * 125.0 * duration).toLong() else -1L,
                sizeIsEstimate = !a.sizeExact,
                isAudioOnly = true,
                ytdlpSelector = a.id,
                availableAt = a.availableAt,
                headers = a.headers,
                note = a.note,
                source = "yt-dlp",
                sound = a.sound
            )
        }
        return MediaItem(
            title = title,
            pageUrl = pageUrl,
            thumbnailUrl = thumb,
            durationSec = if (isLive) 0.0 else duration,
            formats = sortFormats(formats),
            extractor = extractor,
            drmProtected = drmOnly,
            isLive = isLive,
            subtitles = if (isLive) emptyList() else MediaSubtitles.parse(json),
            song = SongTags.from(json),
            streamListUrl = all.map { it.listUrl }.distinct().singleOrNull()
        )
    }

    private fun pageUrlForYtdlp(json: JSONObject, inputUrl: String): String {
        // Only there the better sound of a YouTube Music Premium account is offered.
        val isMusic = MediaHttp.hostOf(inputUrl).equals("music.youtube.com", ignoreCase = true)
        val id = json.optString("id")
        if (isMusic && id.isNotBlank()) return "https://music.youtube.com/watch?v=$id"
        return json.optString("webpage_url").takeIf { it.startsWith("http") } ?: inputUrl
    }

    /** Best first, each id once: the lists on screen use it to tell the formats apart. */
    fun sortFormats(formats: List<MediaFormat>): List<MediaFormat> = formats.distinctBy { it.id }.sortedWith(
        compareBy<MediaFormat> { if (it.isAudioOnly) 1 else 0 }
            .thenByDescending { it.height }
            .thenByDescending { it.fps }
            .thenByDescending { it.bitrateKbps }
    )

    /** What to show first. Of the sound without a picture, only the language in [sounds] or else the usual one. */
    fun recommended(item: MediaItem, sounds: List<MediaSound> = emptyList()): List<MediaFormat> {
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
                        // Few players and no iPhone or TV can play Ogg videos.
                        .thenBy { if (it.ext.lowercase(Locale.ROOT) in setOf("ogv", "ogg")) 1 else 0 }
                        .thenBy { if (it.mode == MediaDownloadMode.YTDLP) 1 else 0 }
                        .thenByDescending { it.bitrateKbps }
                ).first()
            }
        val offered = item.audioFormats.mapNotNull { it.sound?.key }.toSet()
        val language = sounds.firstOrNull { it.key in offered }?.key ?: usualSound(item)?.key
        val audio = item.audioFormats.filter { language == null || it.sound == null || it.sound.key == language }
            .groupBy { MediaFormat.prettyCodec(it.acodec) ?: it.ext }
            .values
            .map { g -> g.maxByOrNull { it.bitrateKbps }!! }
            .sortedByDescending { it.bitrateKbps }
            .take(3)
        return sortFormats(video) + audio
    }

    /** The language that sound without a picture has when nothing is picked. */
    fun usualSound(item: MediaItem): MediaSound? {
        val offered = item.audioFormats.mapNotNull { it.sound }
        val withVideo = item.videoFormats.firstNotNullOfOrNull { it.sounds.firstOrNull() }
        return offered.firstOrNull { it.key == withVideo?.key } ?: offered.firstOrNull { it.isOriginal } ?: offered.firstOrNull()
    }

    fun defaultChoice(formats: List<MediaFormat>): MediaFormat? {
        val max = MediaPreferences.preferredQuality.value.maxHeight
        val video = formats.filterNot { it.isAudioOnly }
        if (max < 0) formats.firstOrNull { it.isAudioOnly }?.let { return it }
        if (video.isEmpty()) return formats.firstOrNull()
        if (max <= 0) return video.first()
        return video.firstOrNull { it.qualityClass in 1..max } ?: video.last()
    }

    /** What to download without asking, or null when [item] isn't offered in the preferred quality. */
    fun preferredChoice(
        item: MediaItem,
        preferred: PreferredQuality = MediaPreferences.preferredQuality.value,
        sounds: List<MediaSound> = emptyList()
    ): MediaFormat? {
        if (item.isLive || item.drmProtected) return null
        val formats = recommended(item, sounds)
        val video = formats.filterNot { it.isAudioOnly }
        return when {
            // Songs have no video quality to prefer.
            preferred == PreferredQuality.AUDIO || video.isEmpty() -> {
                val sound = formats.filter { it.isAudioOnly }
                val aac = if (MediaPreferences.audioFormat.value == AudioOutputFormat.M4A) sound.firstOrNull { it.acodec?.startsWith("mp4a") == true } else null
                aac ?: sound.firstOrNull()
            }
            preferred == PreferredQuality.BEST -> video.first()
            // 1916x796 is a 1080p film as well.
            else -> video.firstOrNull { abs(it.qualityClass - preferred.maxHeight) <= preferred.maxHeight * 0.03 }
        }
    }

    /** What to call each of several videos of a page. Those with the same title get a number. */
    fun labelsFor(items: List<MediaItem>, untitled: (Int) -> String): List<String> {
        val names = items.mapIndexed { i, item -> cleanMediaTitle(item.title).ifBlank { untitled(i + 1) }.take(28).trim() }
        val used = mutableMapOf<String, Int>()
        return names.map { name ->
            if (names.count { it == name } == 1) return@map name
            val number = (used[name] ?: 0) + 1
            used[name] = number
            "$name · $number"
        }
    }

    private fun titleFromUrl(url: String): String {
        val last = url.substringBefore('?').trimEnd('/').substringAfterLast('/')
        val name = runCatching { java.net.URLDecoder.decode(last, "UTF-8") }.getOrDefault(last).substringBeforeLast('.')
        return name.ifBlank { MediaHttp.hostOf(url) ?: "video" }
    }

    private val mediaExtensions = setOf(
        "mp4", "m4v", "mkv", "webm", "mov", "avi", "flv", "wmv", "mpg", "mpeg", "ts", "3gp", "ogv",
        "mp3", "m4a", "aac", "ogg", "opus", "oga", "wav", "flac", "weba"
    )

    /** From the address when it ends like a video or sound file ("get.php" doesn't), else from the type. */
    internal fun extensionOf(url: String, type: String?): String {
        val fromUrl = url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (fromUrl in mediaExtensions) return fromUrl
        return when {
            type == null -> "mp4"
            type.startsWith("audio/", true) || type.startsWith("application/ogg", true) -> soundExtensionOf(type.lowercase(Locale.ROOT))
            type.contains("webm") -> "webm"
            type.contains("quicktime") -> "mov"
            type.contains("matroska") -> "mkv"
            else -> "mp4"
        }
    }

    /** Neither the address nor the server says what the file is. */
    internal fun isKindUnknown(url: String, type: String?): Boolean =
        url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.ROOT) !in mediaExtensions &&
            (type.isNullOrBlank() || type.contains("octet-stream", true) || type.contains("download", true))

    private fun soundExtensionOf(type: String): String = when {
        "aac" in type -> "aac"
        "mp4" in type || "m4a" in type -> "m4a"
        "mpeg" in type || "mp3" in type -> "mp3"
        "flac" in type -> "flac"
        "wav" in type -> "wav"
        "opus" in type || "webm" in type -> "opus"
        "ogg" in type -> "ogg"
        else -> "m4a"
    }

    private val heightPattern = Regex("(?<![0-9])(2160|1440|1080|720|540|480|360|240|144)[pP]?(?![0-9])")

    fun heightFromUrl(url: String): Int =
        heightPattern.findAll(url.substringBefore('?')).mapNotNull { it.groupValues[1].toIntOrNull() }.lastOrNull() ?: 0
}
