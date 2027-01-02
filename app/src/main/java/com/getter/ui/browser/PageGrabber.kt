package com.getter.ui.browser

import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.browser.BrowserTab
import com.getter.browser.GrabType
import com.getter.browser.GrabbedItem
import com.getter.browser.PageScan
import com.getter.browser.PageStreams
import com.getter.browser.TappedMedia
import com.getter.core.DownloadManagerCore
import com.getter.core.DuplicateMatch
import com.getter.core.UserPreferencesManager
import com.getter.core.browserFileName
import com.getter.core.findExistingMediaDuplicate
import com.getter.core.leadsToFile
import com.getter.core.refreshMediaTaskFromPicker
import com.getter.core.sanitizeFileName
import com.getter.core.tr
import com.getter.media.MediaDownloadRequest
import com.getter.media.MediaExtractor
import com.getter.media.MediaFormat
import com.getter.media.MediaHttp
import com.getter.media.MediaItem
import com.getter.media.MediaPreferences
import com.getter.media.MediaSniffer
import com.getter.media.MediaSounds
import com.getter.media.SniffedMedia
import com.getter.media.StreamKind
import com.getter.ui.components.DuplicateDownloadConfirmDialog
import com.getter.ui.components.QuickVideos
import com.getter.ui.components.queueVideo
import com.getter.ui.components.requestFor
import com.getter.ui.components.usualSounds
import com.getter.ui.components.videoAddedText
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Opens the list of everything on the page. The number says how many videos and songs the page has loaded so far. */
@Composable
internal fun GrabButton(tab: BrowserTab, size: Dp, onClick: () -> Unit) {
    val isOn by MediaPreferences.snifferEnabled.collectAsStateWithLifecycle()
    val tabs by MediaSniffer.tabs.collectAsStateWithLifecycle()
    val media = tabs[tab.id]?.takeIf { isOn && !BrowserTab.isNewTabUrl(tab.url) }
    val count = (media?.count ?: 0).coerceAtLeast(if (media?.hasPlayer == true) 1 else 0)
    Box(contentAlignment = Alignment.TopEnd) {
        IconButton(onClick = onClick, modifier = Modifier.size(size)) {
            Icon(
                imageVector = Icons.Default.TravelExplore,
                contentDescription = tr("Media and links"),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        if (count > 0) Badge(modifier = Modifier.offset(x = 2.dp, y = (-1).dp)) { Text(if (count > 99) "99+" else "$count") }
    }
}

private const val SCAN_AGAIN_MS = 4_000L
private const val LONGEST_SCAN_MS = 15_000L

/** How long a tapped video is looked for before the list opens. */
private const val QUIET_MS = 7_000L

/** The video tools need about ten seconds for a site, more on a slow connection. */
private const val QUIET_SITE_MS = 40_000L

/** Keeps looking at the page while the list is open, as many pages load more while they are played or scrolled. */
@Composable
internal fun PageGrabber(
    tab: BrowserTab,
    /** The player whose button was tapped, or null when everything on the page is asked for. */
    tapped: TappedMedia?,
    currentWebView: () -> WebView?,
    defaultMobileUa: String,
    onStartDownload: (BrowserDownload) -> Unit,
    /** Gets the addresses, with the names of those that have one of their own. */
    onDownloadSeveral: (Map<String, String?>) -> Unit,
    onShowAllChoices: () -> Unit,
    onOpenLink: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val script = remember { loadAssetScript(context, "page_scan.js") }
    var scanned by remember(tab.id, tab.url) { mutableStateOf<List<GrabbedItem>>(emptyList()) }
    var attempts by remember(tab.id, tab.url) { mutableIntStateOf(0) }
    var isScanning by remember(tab.id, tab.url) { mutableStateOf(true) }
    val tabs by MediaSniffer.tabs.collectAsStateWithLifecycle()
    val isSnifferOn by MediaPreferences.snifferEnabled.collectAsStateWithLifecycle()

    LaunchedEffect(tab.id, tab.url) {
        while (true) {
            val view = currentWebView()
            val raw = if (view == null) null else withTimeoutOrNull(LONGEST_SCAN_MS) {
                suspendCancellableCoroutine<String?> { waiting -> view.evaluateJavascript(script) { if (waiting.isActive) waiting.resume(it) } }
            }
            attempts++
            val earlier = scanned
            scanned = withContext(Dispatchers.Default) {
                // Long lists often drop what was scrolled away, but it is still there to download.
                (earlier + PageScan.parse(raw)).associateBy { it.key }.values.toList()
            }
            // More will come while the page is still loading.
            isScanning = (currentWebView()?.progress ?: 100) < 100
            delay(SCAN_AGAIN_MS)
        }
    }

    val media = tabs[tab.id]?.takeIf { isSnifferOn }
    fun cookiesFor(url: String) = runCatching { cookieManagerForTab(tab.isIncognito, currentWebView()).getCookie(url) }.getOrNull()
    fun userAgent() = currentWebView()?.settings?.userAgentString ?: defaultMobileUa
    fun refererOf(item: GrabbedItem) = item.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value ?: tab.url

    val site = MediaExtractor.Request(
        pageUrl = tab.url, pageTitle = tab.title, cookies = cookiesFor(tab.url), userAgent = userAgent(), incognito = tab.isIncognito,
        pageSubtitles = MediaSniffer.subtitlesFor(tab.id, tab.url),
        // Opened to get a new link for a download whose link ran out.
        isFresh = remember { DownloadManagerCore.refreshingTaskId.value != null }
    )
    val loaded = media?.items.orEmpty()
    val streams = rememberStreams(tab, loaded, scanned, attempts, site)
    val files = loaded.filter { it.kind == StreamKind.PROGRESSIVE }
    // Some sites never show a stream, like YouTube. There, the video tools know how to find the video.
    val hasNothing = attempts > 0 && scanned.none { it.type.isFile }
    val isSiteNeeded = streams.isEmpty() && files.isEmpty() && (media?.hasPlayer == true || isVideoPage(tab.url) || hasNothing)
    val found = rememberSiteVideos(tab, isSiteNeeded, site)
    val items = remember(scanned, files, streams, found, tab.title) { PageScan.merge(scanned, files, PageStreams.entriesOf(found.orEmpty()) + streams, tab.title) }
    var duplicate by remember { mutableStateOf<Pair<DuplicateMatch, MediaDownloadRequest>?>(null) }

    fun add(request: MediaDownloadRequest) = queueVideo(context, request, startNow = true) { title, startNow ->
        Toast.makeText(context, videoAddedText(title, startNow), Toast.LENGTH_SHORT).show()
    }

    /** Returns whether the download was added. */
    fun download(item: GrabbedItem, format: MediaFormat): Boolean {
        val video = item.media ?: return false
        val request = requestFor(video, MediaSounds.pick(format, usualSounds(video)), site.cookies, site.userAgent, tab.isIncognito)
        // A download whose link ran out takes this one instead of a second download being added.
        val refreshId = DownloadManagerCore.refreshingTaskId.value
        if (refreshId != null && runCatching { DownloadManagerCore.refreshMediaTaskFromPicker(context, refreshId, request) }.getOrDefault(false)) {
            Toast.makeText(context, tr("Link refreshed & resumed"), Toast.LENGTH_SHORT).show()
            onDismiss()
            return true
        }
        val existing = if (UserPreferencesManager.smartDuplicateDetection.value) DownloadManagerCore.findExistingMediaDuplicate(request) else null
        if (existing != null) duplicate = existing to request else add(request)
        return existing == null
    }

    // With "Download without asking" the button downloads at once. The list only opens when that doesn't work out.
    var isQuiet by remember(tapped) { mutableStateOf(tapped != null && QuickVideos.isOn(context)) }
    duplicate?.let { (match, request) ->
        fun answered() {
            duplicate = null
            if (isQuiet) onDismiss()
        }
        DuplicateDownloadConfirmDialog(
            duplicateMatch = match,
            onDismiss = ::answered,
            onDownloadAnyway = {
                add(request)
                answered()
            }
        )
    }

    val isAskingSite = isSiteNeeded && found == null
    val tappedItem = tapped?.let { PageScan.tapped(items, it) }
    if (isQuiet) {
        LaunchedEffect(Unit) {
            Toast.makeText(context, tr("Looking for videos…"), Toast.LENGTH_SHORT).show()
        }
        LaunchedEffect(isAskingSite) {
            delay(if (isAskingSite) QUIET_SITE_MS else QUIET_MS)
            if (duplicate == null) isQuiet = false
        }
        // Nothing keeps the user on the page meanwhile, and the next one has other videos.
        val start = remember { tab }
        LaunchedEffect(tab.id, tab.url) {
            if (tab.id == start.id && MediaSniffer.samePage(tab.url, start.url)) return@LaunchedEffect
            Toast.makeText(context, tr("No downloadable video found"), Toast.LENGTH_SHORT).show()
            onDismiss()
        }
        LaunchedEffect(tappedItem?.key, tappedItem?.isReading) {
            val item = tappedItem?.takeIf { !it.isReading } ?: return@LaunchedEffect
            val video = item.media ?: run {
                // The page hasn't loaded it yet when nobody has played it.
                val file = files.firstOrNull { it.key == item.key }
                    ?: SniffedMedia(item.url, StreamKind.PROGRESSIVE, tab.url, tab.title, item.headers, item.mimeType, durationSec = item.durationSec)
                MediaExtractor.readStream(context, file, site, isAskedFor = true)
            }
            // A file has just one quality, so there is nothing to ask.
            val format = video?.let { MediaExtractor.preferredChoice(it, sounds = usualSounds(it)) ?: it.formats.singleOrNull()?.takeIf { !item.isStream } }
            if (format == null) isQuiet = false else if (download(item.copy(media = video), format)) onDismiss()
        }
        return
    }

    GrabberSheet(
        finds = PageFinds(items, isScanning, isAskingSite = isAskingSite, tappedKey = tappedItem?.key),
        actions = GrabberActions(
            download = { item ->
                val link = BrowserDownload(item.url, fileNameOf(item), cookiesFor(item.url).orEmpty(), userAgent(), refererOf(item), tab.isIncognito)
                onStartDownload(link)
            },
            downloadMedia = ::download,
            downloadSeveral = { all ->
                for ((item, format) in all) {
                    val video = item.media ?: continue
                    if (format != null) add(requestFor(video, MediaSounds.pick(format, usualSounds(video)), site.cookies, site.userAgent, tab.isIncognito))
                }
                val picked = all.map { it.first }.filterNot { it.isStream }
                // The batch window reads one address per line and has room for no more than that.
                if (picked.size == 1) {
                    val item = picked.single()
                    onStartDownload(BrowserDownload(item.url, fileNameOf(item), cookiesFor(item.url).orEmpty(), userAgent(), refererOf(item), tab.isIncognito))
                } else if (picked.isNotEmpty()) {
                    onDownloadSeveral(picked.associate { it.url to ownNameOf(it) })
                }
            },
            openLink = onOpenLink,
            showAllChoices = onShowAllChoices,
            onTypeKnown = { item, type -> MediaSniffer.onTypeKnown(tab.id, item.url, type, item.headers.ifEmpty { mapOf("Referer" to tab.url) }, tab.url, tab.title) },
            sessionFor = { item ->
                MediaHttp.Session(
                    cookies = cookiesFor(item.url),
                    cookieHost = MediaHttp.hostOf(item.url),
                    userAgent = userAgent(),
                    referer = refererOf(item),
                    headers = item.headers,
                    allowBrowserCookies = !tab.isIncognito
                )
            }
        ),
        onDismiss = onDismiss
    )
}

/** A page of a site with videos, but not its start page, which is about none of them. */
private fun isVideoPage(url: String): Boolean =
    MediaSniffer.isVideoPageUrl(url) && url.substringAfter("://").substringAfter('/', "").substringBefore('#').trim('/').isNotEmpty()

private const val MOST_GUESSES = 12
private const val MOST_ATTEMPTS = 3

/** Reads the streams of the page, a few at a time. Each shows up at once, and gets its qualities a moment later. */
@Composable
private fun rememberStreams(
    tab: BrowserTab, loaded: List<SniffedMedia>, scanned: List<GrabbedItem>, scans: Int, site: MediaExtractor.Request
): List<GrabbedItem> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val read = remember(tab.id) { mutableStateMapOf<String, MediaItem>() }
    val failures = remember(tab.id) { mutableStateMapOf<String, Int>() }
    val reading = remember(tab.id) { HashSet<String>() }
    val turns = remember { Semaphore(4) }
    val played = loaded.filter { it.kind != StreamKind.PROGRESSIVE }
    val playedKeys = played.mapTo(HashSet()) { it.key }
    val guesses = PageStreams.guesses(scanned, tab.url, tab.title).filterNot { it.key in playedKeys }.take(MOST_GUESSES)
    // Each look at the page gives those another chance that couldn't be read.
    LaunchedEffect(playedKeys, guesses.size, scans) {
        for (stream in played + guesses) {
            val key = stream.key
            if (key in read || (failures[key] ?: 0) >= MOST_ATTEMPTS || !reading.add(key)) continue
            scope.launch {
                val item = turns.withPermit { MediaExtractor.readStream(context, stream, site) }
                if (item != null) read[key] = item else failures[key] = (failures[key] ?: 0) + 1
                reading.remove(key)
            }
        }
    }
    fun streamOf(media: SniffedMedia, isGuess: Boolean) =
        PageStreams.Stream(media, read[media.key], hasFailed = (failures[media.key] ?: 0) >= MOST_ATTEMPTS, isGuess = isGuess)
    return PageStreams.entries(played.map { streamOf(it, false) } + guesses.map { streamOf(it, true) })
}

/** What the video tools find on the page once [isNeeded]. Null while they look. */
@Composable
private fun rememberSiteVideos(tab: BrowserTab, isNeeded: Boolean, site: MediaExtractor.Request): List<MediaItem>? {
    val context = LocalContext.current
    var found by remember(tab.id, tab.url) { mutableStateOf<List<MediaItem>?>(null) }
    LaunchedEffect(tab.id, tab.url, isNeeded) {
        if (!isNeeded || found != null) return@LaunchedEffect
        // Most players load their stream in the meantime, which is faster.
        if (!MediaExtractor.isRemembered(context, site)) delay(1_200)
        found = try {
            MediaExtractor.extract(context, site).items
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    return found
}

/** A song that the page names gets that name, and so does anything whose address has no file name. */
private fun fileNameOf(item: GrabbedItem): String = ownNameOf(item) ?: browserFileName(item.url, null, item.mimeType)

private fun ownNameOf(item: GrabbedItem): String? {
    val name = item.title.takeUnless { it.startsWith("http", true) }?.let(::sanitizeFileName).orEmpty()
    val hasTitleOnly = item.isNamed || item.type != GrabType.LINK && !leadsToFile(item.url)
    return when {
        !hasTitleOnly || name.isBlank() -> null
        // The server knows the right ending, and takes the place of this one.
        item.extension.isEmpty() -> "$name.bin"
        name.endsWith(".${item.extension}", ignoreCase = true) -> name
        else -> "$name.${item.extension.lowercase(Locale.ROOT)}"
    }
}
