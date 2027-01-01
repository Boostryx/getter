package com.getter.ui.browser

import android.webkit.WebView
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.getter.core.browserFileName
import com.getter.core.leadsToFile
import com.getter.core.sanitizeFileName
import com.getter.core.tr
import com.getter.media.MediaHttp
import com.getter.media.MediaPreferences
import com.getter.media.MediaSniffer
import com.getter.media.StreamKind
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Opens the list of everything on the page. The number says how many videos and songs the page has loaded so far. */
@Composable
internal fun GrabButton(tab: BrowserTab, size: Dp, onClick: () -> Unit) {
    val isOn by MediaPreferences.snifferEnabled.collectAsStateWithLifecycle()
    val tabs by MediaSniffer.tabs.collectAsStateWithLifecycle()
    val media = tabs[tab.id]?.takeIf { isOn && !BrowserTab.isNewTabUrl(tab.url) }
    // All streams of a page are mostly one video.
    val count = media?.items.orEmpty().let { list ->
        list.count { it.kind == StreamKind.PROGRESSIVE } + if (list.any { it.kind != StreamKind.PROGRESSIVE }) 1 else 0
    }.coerceAtLeast(if (media?.hasPlayer == true) 1 else 0)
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

/** Keeps looking at the page while the list is open, as many pages load more while they are played or scrolled. */
@Composable
internal fun PageGrabber(
    tab: BrowserTab,
    currentWebView: () -> WebView?,
    defaultMobileUa: String,
    onStartDownload: (BrowserDownload) -> Unit,
    onFindVideo: (BrowserDownload) -> Unit,
    /** Gets the addresses, with the names of those that have one of their own. */
    onDownloadSeveral: (Map<String, String?>) -> Unit,
    onPickQuality: () -> Unit,
    onOpenLink: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val script = remember { loadAssetScript(context, "page_scan.js") }
    var scanned by remember(tab.id, tab.url) { mutableStateOf<List<GrabbedItem>>(emptyList()) }
    var isScanning by remember(tab.id, tab.url) { mutableStateOf(true) }
    val tabs by MediaSniffer.tabs.collectAsStateWithLifecycle()
    val isSnifferOn by MediaPreferences.snifferEnabled.collectAsStateWithLifecycle()

    LaunchedEffect(tab.id, tab.url) {
        while (true) {
            val view = currentWebView()
            val raw = if (view == null) null else withTimeoutOrNull(LONGEST_SCAN_MS) {
                suspendCancellableCoroutine<String?> { waiting -> view.evaluateJavascript(script) { if (waiting.isActive) waiting.resume(it) } }
            }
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
    val items = remember(scanned, media?.items) { PageScan.merge(scanned, media?.items.orEmpty()) }
    val hasVideo = media != null && (media.hasPlayer || media.items.isNotEmpty()) || MediaSniffer.isVideoPageUrl(tab.url)

    fun cookiesFor(url: String) = runCatching { cookieManagerForTab(tab.isIncognito, currentWebView()).getCookie(url) }.getOrNull()
    fun userAgent() = currentWebView()?.settings?.userAgentString ?: defaultMobileUa
    fun refererOf(item: GrabbedItem) = item.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value ?: tab.url

    GrabberSheet(
        finds = PageFinds(items, hasVideo, isScanning),
        actions = GrabberActions(
            download = { item ->
                val link = BrowserDownload(item.url, fileNameOf(item), cookiesFor(item.url).orEmpty(), userAgent(), refererOf(item), tab.isIncognito)
                if (item.isStream) onFindVideo(link) else onStartDownload(link)
            },
            downloadSeveral = { picked ->
                // The batch window reads one address per line and has room for no more than that.
                if (picked.size == 1) {
                    val item = picked.single()
                    onStartDownload(BrowserDownload(item.url, fileNameOf(item), cookiesFor(item.url).orEmpty(), userAgent(), refererOf(item), tab.isIncognito))
                } else {
                    onDownloadSeveral(picked.associate { it.url to ownNameOf(it) })
                }
            },
            openLink = onOpenLink,
            pickQuality = onPickQuality,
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

/** A song that the page names gets that name, and so does anything whose address has no file name. */
private fun fileNameOf(item: GrabbedItem): String = ownNameOf(item) ?: browserFileName(item.url, null, item.mimeType)

private fun ownNameOf(item: GrabbedItem): String? {
    val name = item.title.takeUnless { it.startsWith("http", true) }?.let(::sanitizeFileName).orEmpty()
    val hasTitleOnly = item.isNamed || item.type != GrabType.LINK && !leadsToFile(item.url)
    return when {
        !hasTitleOnly || name.isBlank() || item.extension.isEmpty() -> null
        name.endsWith(".${item.extension}", ignoreCase = true) -> name
        else -> "$name.${item.extension.lowercase(Locale.ROOT)}"
    }
}
