package com.getter.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.util.Patterns
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.getter.browser.AdBlockEngine
import com.getter.browser.BookmarkToggleResult
import com.getter.browser.BrowserBookmark
import com.getter.browser.BrowserTab
import com.getter.browser.TabManager
import com.getter.core.BrowserSearchEngine
import com.getter.core.DownloadCategory
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadTask
import com.getter.core.DuplicateMatch
import com.getter.core.MdmFileUtils
import com.getter.core.SystemFileIntegration
import com.getter.core.UserPreferencesManager
import com.getter.media.MediaPreferences
import com.getter.media.MediaSniffer
import com.getter.media.StreamKind
import com.getter.ui.components.DuplicateDownloadConfirmDialog
import com.getter.ui.components.MediaDetectedButton
import com.getter.ui.components.MediaFinderSheet
import com.getter.ui.components.GrabbedLinkItem
import com.getter.ui.components.WebPageGrabberSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private const val MAX_LIVE_WEBVIEWS = 5

private enum class BrowserJsDialogKind { ALERT, CONFIRM, PROMPT }

private data class BrowserJsDialogState(
    val kind: BrowserJsDialogKind,
    val title: String,
    val message: String,
    val defaultValue: String = "",
    val jsResult: JsResult? = null,
    val jsPromptResult: JsPromptResult? = null
)

private data class BrowserDuplicateConfirmationState(
    val duplicateMatch: DuplicateMatch,
    val onProceedAnyway: () -> Unit,
    val onRedownloadExisting: (() -> Unit)? = null
)

data class BrowserNavigationRequest(
    val url: String,
    val nonce: Long = System.nanoTime()
)

private const val INCOGNITO_WEBVIEW_PROFILE = "getter_incognito"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    isVisible: Boolean = true,
    navigationRequest: BrowserNavigationRequest? = null,
    onConsumeNavigationRequest: () -> Unit = {},
    initialUrl: String = BrowserTab.DEFAULT_HOME_URL,
    refreshTargetTask: DownloadTask? = null,
    onCancelRefreshMode: () -> Unit = {},
    onRedirectToBatchDownload: ((List<String>) -> Unit)? = null,
    onOpenTorrentSource: (
        source: String,
        cookies: String,
        userAgent: String
    ) -> Unit = { _, _, _ -> },
    onStartDownload: (
        title: String,
        url: String,
        mimeType: String,
        cookies: String,
        userAgent: String,
        refererUrl: String
    ) -> Unit = { _, _, _, _, _, _ -> }
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val defaultMobileUa = remember {
        WebSettings.getDefaultUserAgent(context)
            .replace("; wv)", ")")
            .replace("; wv;", ";")
    }
    val desktopUa = remember(defaultMobileUa) {
        defaultMobileUa.replace(Regex("Android [^;]+; [^)]+"), "X11; Linux x86_64")
            .replace("Mobile ", "")
    }

    val tabManager = remember { TabManager(context) }
    val tabs by tabManager.tabs.collectAsStateWithLifecycle()
    val activeTab by tabManager.activeTab.collectAsStateWithLifecycle()
    val historyEntries by tabManager.history.collectAsStateWithLifecycle()
    val bookmarkEntries by tabManager.bookmarks.collectAsStateWithLifecycle()

    val shieldEnabled by UserPreferencesManager.browserShieldEnabled.collectAsStateWithLifecycle()
    val blockScriptPopups by UserPreferencesManager.browserBlockScriptPopups.collectAsStateWithLifecycle()
    val whitelistedHosts by UserPreferencesManager.browserWhitelistedHosts.collectAsStateWithLifecycle()
    val trustedPopupHosts by UserPreferencesManager.browserTrustedPopupHosts.collectAsStateWithLifecycle()
    val searchEngine by UserPreferencesManager.browserSearchEngine.collectAsStateWithLifecycle()
    val forceDarkWeb by UserPreferencesManager.browserForceDarkWeb.collectAsStateWithLifecycle()
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
        configuration.screenWidthDp >= 600

    val adBlockEngine = remember {
        AdBlockEngine(initialEnabled = UserPreferencesManager.browserShieldEnabled.value)
    }
    val adblockDynamicDomainCount by UserPreferencesManager.adblockDynamicDomainCount.collectAsStateWithLifecycle()
    val adblockFiltersUpdatedAtMs by UserPreferencesManager.adblockFiltersUpdatedAtMs.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            AdBlockEngine.loadDynamicBlocklist(context)
            adBlockEngine.invalidateCaches()
        }
    }
    val blockedCount by adBlockEngine.blockedCount.collectAsStateWithLifecycle()
    val blockedPopups by adBlockEngine.blockedPopups.collectAsStateWithLifecycle()

    val ublockDefuserJs = remember {
        loadAssetScript(context, "ublock_defuser.js")
    }
    val mdmShimJs = remember { loadAssetScript(context, "mdm_shim.js") }
    val mdmPageJs = remember { loadAssetScript(context, "mdm_page.js") }
    val mediaSnifferJs = remember { loadAssetScript(context, "media_sniffer.js") }
    var showMediaSheet by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { MediaPreferences.init(context) }

    var addressFieldValue by remember(activeTab.id) {
        val initialDisplay = if (BrowserTab.isNewTabUrl(activeTab.url)) "" else activeTab.url
        mutableStateOf(TextFieldValue(initialDisplay))
    }
    val addressInput = addressFieldValue.text
    var omniboxFocused by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var pageLoading by remember { mutableStateOf(false) }

    var liveCanGoBack by remember(activeTab.id) { mutableStateOf(activeTab.canGoBack) }
    var liveCanGoForward by remember(activeTab.id) { mutableStateOf(activeTab.canGoForward) }

    var menuExpanded by remember { mutableStateOf(false) }
    var showTabSwitcher by remember { mutableStateOf(false) }
    var showShieldModal by remember { mutableStateOf(false) }
    var showHistoryModal by remember { mutableStateOf(false) }
    var libraryInitialTab by remember { mutableIntStateOf(0) } // 0 = History, 1 = Bookmarks
    var showSearchEngineDialog by remember { mutableStateOf(false) }
    var showBookmarkEditorDialog by remember { mutableStateOf(false) }
    var editingBookmarkId by remember { mutableStateOf<String?>(null) }
    var bookmarkTitleDraft by remember { mutableStateOf("") }
    var bookmarkUrlDraft by remember { mutableStateOf("") }
    var bookmarkDraftError by remember { mutableStateOf<String?>(null) }
    var longPressLinkUrl by remember { mutableStateOf<String?>(null) }

    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var findMatchOrdinal by remember { mutableIntStateOf(0) }
    var findMatchTotal by remember { mutableIntStateOf(0) }

    var jsDialogState by remember { mutableStateOf<BrowserJsDialogState?>(null) }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var webViewRecreateNonce by remember { mutableIntStateOf(0) }

    val webViewPool = remember { mutableStateMapOf<String, WebView>() }
    val childTabOrigins = remember { ConcurrentHashMap<String, String>() }
    val childTabExpectedHosts = remember { mutableStateMapOf<String, String>() }
    val childTabFromUntrustedParent = remember { mutableStateMapOf<String, Boolean>() }
    val tabLastUsedAt = remember { mutableMapOf<String, Long>() }
    val savedWebViewBundles = remember { mutableMapOf<String, Bundle>() }
    val tabErrors = remember { mutableStateMapOf<String, String?>() }
    var grabbedLinks by remember { mutableStateOf<List<GrabbedLinkItem>?>(null) }
    var isGrabbing by remember { mutableStateOf(false) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        if (callback == null) return@rememberLauncherForActivityResult
        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            callback.onReceiveValue(null)
            return@rememberLauncherForActivityResult
        }
        val intentData = result.data
        val clip = intentData?.clipData
        val uris = when {
            clip != null && clip.itemCount > 0 -> {
                Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
            }
            intentData?.data != null -> intentData.data?.let { arrayOf(it) }
            else -> null
        }
        callback.onReceiveValue(uris)
    }

    fun exitCustomFullscreen() {
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        customFullscreenView = null
    }

    fun syncLiveNavigationState(tabId: String, wv: WebView?) {
        if (wv == null) return
        val canBack = wv.canGoBack()
        val canForward = wv.canGoForward()
        if (tabId == tabManager.activeTab.value.id) {
            liveCanGoBack = canBack
            liveCanGoForward = canForward
        }
        val existing = tabManager.tabs.value.firstOrNull { it.id == tabId }
        if (existing != null && (existing.canGoBack != canBack || existing.canGoForward != canForward)) {
            tabManager.updateTab(tabId) { current ->
                current.copy(canGoBack = canBack, canGoForward = canForward)
            }
        }
    }

    fun clearChildTabMetadata(tabId: String) {
        childTabOrigins.remove(tabId)
        childTabExpectedHosts.remove(tabId)
        childTabFromUntrustedParent.remove(tabId)
    }

    fun clearIncognitoWebStorage() {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            runCatching {
                val store = ProfileStore.getInstance()
                store.getProfile(INCOGNITO_WEBVIEW_PROFILE)?.let { profile ->
                    profile.cookieManager.removeAllCookies(null)
                    profile.cookieManager.flush()
                    profile.webStorage.deleteAllData()
                }
                store.deleteProfile(INCOGNITO_WEBVIEW_PROFILE)
            }
        } else {
            IncognitoCookieFallback.purge()
        }
    }

    fun triggerPageGrabber() {
        val targetTabId = activeTab.id
        val liveTab = tabManager.tabs.value.firstOrNull { it.id == targetTabId }
        val wv = webViewPool[targetTabId]
        val currentUrl = liveTab?.url.orEmpty()
        if (wv == null || currentUrl.isBlank() || currentUrl.startsWith("about:", ignoreCase = true)) {
            Toast.makeText(context, "Please load a web page first to grab links", Toast.LENGTH_SHORT).show()
            return
        }

        if (isGrabbing) return
        isGrabbing = true
        Toast.makeText(context, "Scanning page for links…", Toast.LENGTH_SHORT).show()

        val script = """
            (function() {
                try {
                    var results = [];
                    var seen = {};
                    function add(rawUrl, rawTitle, defaultType) {
                        if (!rawUrl) return;
                        var u = ('' + rawUrl).trim();
                        if (!u || u.indexOf('http') !== 0) return;
                        var hashIdx = u.indexOf('#');
                        var cleanUrl = hashIdx > 0 ? u.substring(0, hashIdx) : u;
                        if (seen[cleanUrl]) return;
                        seen[cleanUrl] = true;
                        var t = ('' + (rawTitle || '')).trim().replace(/\s+/g, ' ');
                        if (t.length > 200) t = t.substring(0, 197) + '...';
                        results.push({ u: cleanUrl, t: t, k: defaultType || 'link' });
                    }
                    var anchors = document.getElementsByTagName('a');
                    for (var i = 0; i < anchors.length; i++) {
                        var a = anchors[i];
                        try {
                            var href = a.href;
                            if (!href) continue;
                            var dl = a.getAttribute('download') || '';
                            var title = dl || a.innerText || a.getAttribute('title') || a.getAttribute('aria-label') || '';
                            add(href, title, 'link');
                        } catch(e) {}
                    }
                    var mediaTags = document.querySelectorAll('video, audio, source, track');
                    for (var j = 0; j < mediaTags.length; j++) {
                        var m = mediaTags[j];
                        try {
                            var mSrc = m.currentSrc || m.src || m.getAttribute('src');
                            var mTitle = m.getAttribute('title') || m.getAttribute('alt') || '';
                            add(mSrc, mTitle, 'media');
                        } catch(e) {}
                    }
                    var images = document.getElementsByTagName('img');
                    for (var k = 0; k < images.length; k++) {
                        var img = images[k];
                        try {
                            var iSrc = img.currentSrc || img.src || img.getAttribute('src') || img.getAttribute('data-src');
                            if (!iSrc || iSrc.indexOf('http') !== 0) continue;
                            if (img.naturalWidth && img.naturalWidth < 16) continue;
                            var iTitle = img.getAttribute('alt') || img.getAttribute('title') || '';
                            add(iSrc, iTitle, 'image');
                        } catch(e) {}
                    }
                    return JSON.stringify(results);
                } catch (err) {
                    return "[]";
                }
            })();
        """.trimIndent()

        try {
            wv.evaluateJavascript(script) { rawResult ->
                isGrabbing = false
                scope.launch(Dispatchers.Default) {
                    val parsedItems = mutableListOf<GrabbedLinkItem>()
                    val seenUrls = mutableSetOf<String>()

                    try {
                        val rawJson = rawResult?.let { raw ->
                            val trimmed = raw.trim()
                            if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
                                try {
                                    org.json.JSONTokener(trimmed).nextValue().toString()
                                } catch (_: Exception) {
                                    trimmed
                                }
                            } else trimmed
                        } ?: "[]"

                        val jsonArray = org.json.JSONArray(rawJson)
                        for (i in 0 until jsonArray.length()) {
                            val obj = jsonArray.optJSONObject(i) ?: continue
                            val itemUrl = obj.optString("u").trim()
                            if (itemUrl.isBlank() || !seenUrls.add(itemUrl)) continue
                            val itemTitle = obj.optString("t").trim()
                            val itemKind = obj.optString("k").trim()

                            val fileName = if (itemTitle.contains('.') && itemTitle.length < 80) {
                                itemTitle
                            } else {
                                val candidateName = itemUrl.substringBefore('?').substringAfterLast('/')
                                if (candidateName.contains('.')) candidateName else itemTitle.ifBlank { itemUrl }
                            }
                            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                            val classifiedCat = MdmFileUtils.classifyCategory(fileName, itemUrl)
                            val finalCat = when {
                                itemKind == "media" && classifiedCat == DownloadCategory.GENERAL -> DownloadCategory.VIDEO
                                itemKind == "image" -> DownloadCategory.GENERAL
                                else -> classifiedCat
                            }

                            parsedItems.add(
                                GrabbedLinkItem(
                                    url = itemUrl,
                                    title = if (itemTitle.isNotBlank()) itemTitle else fileName,
                                    category = finalCat,
                                    isMediaStream = itemUrl.contains(".m3u8", ignoreCase = true) || itemUrl.contains(".mpd", ignoreCase = true),
                                    extension = ext
                                )
                            )
                        }
                    } catch (_: Exception) {
                        val extracted = MdmFileUtils.extractAllHttpUrlsFromText(rawResult.orEmpty())
                        extracted.forEach { extractedUrl ->
                            if (seenUrls.add(extractedUrl)) {
                                val name = URLUtil.guessFileName(extractedUrl, null, null)
                                val cat = MdmFileUtils.classifyCategory(name, extractedUrl)
                                parsedItems.add(
                                    GrabbedLinkItem(
                                        url = extractedUrl,
                                        title = name,
                                        category = cat,
                                        extension = name.substringAfterLast('.', "")
                                    )
                                )
                            }
                        }
                    }

                    scope.launch(Dispatchers.Main) {
                        if (parsedItems.isEmpty()) {
                            Toast.makeText(context, "No downloadable links found on this page", Toast.LENGTH_SHORT).show()
                        } else {
                            grabbedLinks = parsedItems
                        }
                    }
                }
            }
        } catch (e: Exception) {
            isGrabbing = false
            Toast.makeText(context, "Error grabbing links: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(shieldEnabled, blockScriptPopups, whitelistedHosts, trustedPopupHosts, activeTab.url) {
        adBlockEngine.isEnabled = shieldEnabled
        webViewPool.forEach { (tabId, wv) ->
            val tabUrl = tabManager.tabs.value.firstOrNull { it.id == tabId }?.url
                ?.takeIf { it.startsWith("http", true) }
                ?: childTabOrigins[tabId].orEmpty()
            val host = parseHostName(tabUrl)
            val hostWhitelisted = isHostWhitelisted(host, whitelistedHosts)
            val shouldRestrictPopups = shieldEnabled && blockScriptPopups && !hostWhitelisted
            wv.settings.javaScriptCanOpenWindowsAutomatically = !shouldRestrictPopups
            wv.evaluateJavascript("window.__opdSyncProtectionState && window.__opdSyncProtectionState();", null)
        }
    }

    LaunchedEffect(forceDarkWeb) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            webViewPool.values.forEach { wv ->
                runCatching { WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, forceDarkWeb) }
            }
        }
    }

    LaunchedEffect(activeTab.url, activeTab.id) {
        if (!omniboxFocused) {
            val formatted = if (BrowserTab.isNewTabUrl(activeTab.url)) "" else activeTab.url
            addressFieldValue = TextFieldValue(formatted)
        }
    }

    LaunchedEffect(activeTab.id) {
        if (customFullscreenView != null) {
            exitCustomFullscreen()
        }
        val activeWv = webViewPool[activeTab.id]
        if (activeWv != null) {
            syncLiveNavigationState(activeTab.id, activeWv)
        } else {
            liveCanGoBack = activeTab.canGoBack
            liveCanGoForward = activeTab.canGoForward
        }
        if (showFindBar) {
            showFindBar = false
            findQuery = ""
            findMatchOrdinal = 0
            findMatchTotal = 0
            activeWv?.clearMatches()
        }
    }

    LaunchedEffect(activeTab.id, activeTab.isIncognito) {
        val activeWv = webViewPool[activeTab.id]
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) && activeWv != null) {
            runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(activeWv, !activeTab.isIncognito) }
        }
    }

    LaunchedEffect(isVisible, showTabSwitcher) {
        if (!isVisible || showTabSwitcher) {
            omniboxFocused = false
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(isVisible, activeTab.id) {
        webViewPool.forEach { (id, wv) ->
            if (isVisible && id == activeTab.id) {
                wv.visibility = View.VISIBLE
                wv.onResume()
                runCatching { wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false) }
            } else {
                wv.visibility = View.INVISIBLE
                wv.onPause()
                runCatching { wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_WAIVED, true) }
            }
        }
    }

    val latestIsVisible by rememberUpdatedState(isVisible)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> webViewPool.values.forEach { it.onPause() }
                Lifecycle.Event.ON_RESUME -> if (latestIsVisible) {
                    webViewPool[tabManager.activeTab.value.id]?.onResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun createOrGetWebViewForTab(tab: BrowserTab): WebView {
        tabLastUsedAt[tab.id] = System.currentTimeMillis()
        webViewPool[tab.id]?.let { existing ->
            val targetUa = if (tab.desktopMode) desktopUa else defaultMobileUa
            if (existing.settings.userAgentString != targetUa) {
                existing.settings.userAgentString = targetUa
            }
            return existing
        }

        if (webViewPool.size >= MAX_LIVE_WEBVIEWS) {
            val evictId = webViewPool.keys
                .filter { it != tab.id && it != tabManager.activeTab.value.id }
                .minByOrNull { tabLastUsedAt[it] ?: 0L }
            if (evictId != null) {
                webViewPool.remove(evictId)?.let { oldWv ->
                    val stateBundle = Bundle()
                    runCatching { oldWv.saveState(stateBundle) }
                    if (!stateBundle.isEmpty) {
                        savedWebViewBundles[evictId] = stateBundle
                    }
                    destroyWebViewSafely(oldWv)
                }
            }
        }

        val newWebView = WebView(context).apply {
            if (tab.isIncognito && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                runCatching { WebViewCompat.setProfile(this, INCOGNITO_WEBVIEW_PROFILE) }
            }
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isFocusable = true
            isFocusableInTouchMode = true
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = true
            scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = !tab.isIncognito
                allowFileAccess = false
                allowContentAccess = true
                defaultTextEncodingName = "utf-8"
                layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
                loadsImagesAutomatically = true
                blockNetworkImage = false
                // ALWAYS_ALLOW let anyone on the network inject scripts into HTTPS pages through http
                // sub-resources. Compatibility mode keeps passive content (images, media) working but
                // blocks active mixed content (scripts, iframes, XHR).
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                mediaPlaybackRequiresUserGesture = false
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                setSupportMultipleWindows(true)
                val initialHost = parseHostName(tab.url)
                val initialWhitelisted = isHostWhitelisted(
                    initialHost,
                    UserPreferencesManager.browserWhitelistedHosts.value
                )
                val initialRestrictPopups = UserPreferencesManager.browserShieldEnabled.value &&
                    UserPreferencesManager.browserBlockScriptPopups.value &&
                    !initialWhitelisted
                javaScriptCanOpenWindowsAutomatically = !initialRestrictPopups
                cacheMode = if (tab.isIncognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
                userAgentString = if (tab.desktopMode) desktopUa else defaultMobileUa
                if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
                    runCatching { WebSettingsCompat.setSafeBrowsingEnabled(this, true) }
                }
                if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                    runCatching {
                        WebSettingsCompat.setAlgorithmicDarkeningAllowed(
                            this,
                            UserPreferencesManager.browserForceDarkWeb.value
                        )
                    }
                }
            }

            setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
                if (tabManager.activeTab.value.id == tab.id) {
                    findMatchTotal = numberOfMatches
                    findMatchOrdinal = if (numberOfMatches > 0) activeMatchOrdinal + 1 else 0
                }
            }

            val tabCookieManager = if (tab.isIncognito && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                runCatching { WebViewCompat.getProfile(this).cookieManager }.getOrNull() ?: CookieManager.getInstance()
            } else {
                CookieManager.getInstance()
            }
            tabCookieManager.setAcceptCookie(true)
            tabCookieManager.setAcceptThirdPartyCookies(this, !tab.isIncognito)

            addJavascriptInterface(
                object {
                    private fun resolveTabHost(pageUrl: String?): String {
                        val rawUrl = pageUrl?.trim().orEmpty()
                        return parseHostName(rawUrl).ifBlank {
                            val liveUrl = tabManager.tabs.value.firstOrNull { it.id == tab.id }?.url
                                ?.takeIf { it.startsWith("http", true) }
                                ?: childTabOrigins[tab.id].orEmpty()
                            parseHostName(liveUrl)
                        }
                    }

                    @JavascriptInterface
                    fun isShieldActiveForPage(pageUrl: String?): Boolean {
                        if (!UserPreferencesManager.browserShieldEnabled.value) return false
                        val host = resolveTabHost(pageUrl)
                        return !isHostWhitelisted(host, UserPreferencesManager.browserWhitelistedHosts.value)
                    }

                    @JavascriptInterface
                    fun isPopupBlockerActiveForPage(pageUrl: String?): Boolean {
                        if (!UserPreferencesManager.browserShieldEnabled.value) return false
                        if (!UserPreferencesManager.browserBlockScriptPopups.value) return false
                        val host = resolveTabHost(pageUrl)
                        return !isHostWhitelisted(host, UserPreferencesManager.browserWhitelistedHosts.value)
                    }

                    @JavascriptInterface
                    fun isTrustedPopupHost(pageUrl: String?): Boolean {
                        val host = resolveTabHost(pageUrl)
                        return UserPreferencesManager.isHostTrustedForPopups(host)
                    }

                    @JavascriptInterface
                    fun isBlockedAdOrPopupUrl(rawUrl: String?, pageUrl: String?): Boolean {
                        val candidate = rawUrl?.trim().orEmpty()
                        if (candidate.isEmpty()) return false
                        if (!UserPreferencesManager.browserShieldEnabled.value) return false
                        val pageHost = resolveTabHost(pageUrl)
                        if (isHostWhitelisted(pageHost, UserPreferencesManager.browserWhitelistedHosts.value)) {
                            return false
                        }
                        return adBlockEngine.shouldBlockRequest(candidate, pageUrl.orEmpty())
                    }

                    @JavascriptInterface
                    fun reportBlockedPopup() {
                        adBlockEngine.incrementBlockedPopups()
                    }

                    // This bridge is injected into *every* frame (including third-party ad iframes), so a
                    // page can call it at will. Whatever it can trigger is therefore gated natively: only
                    // the visible tab, only http(s), and rate-limited so a hostile frame cannot spam the
                    // download sheet. (mdm_shim.js additionally requires a live user gesture.)
                    private var lastCaptureAtMs = 0L
                    private var lastCaptureUrl = ""

                    @Synchronized
                    private fun acceptLinkCapture(candidateUrl: String): Boolean {
                        if (tabManager.activeTab.value.id != tab.id) return false
                        if (!candidateUrl.startsWith("http://", true) && !candidateUrl.startsWith("https://", true)) {
                            return false
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastCaptureAtMs < 1_500L) return false
                        if (candidateUrl == lastCaptureUrl && now - lastCaptureAtMs < 10_000L) return false
                        lastCaptureAtMs = now
                        lastCaptureUrl = candidateUrl
                        return true
                    }

                    @JavascriptInterface
                    fun onExtensionMessage(rawJson: String?): String {
                        if (rawJson != null) {
                            try {
                                val json = JSONObject(rawJson)
                                val type = json.optString("type")
                                if (type == "link") {
                                    val linkUrl = json.optString("url")
                                    val linkName = json.optString("name")
                                    if (linkUrl.isNotBlank() && !acceptLinkCapture(linkUrl)) {
                                        // Not taken: the page's own click handling continues untouched
                                        return """{"taken": false}"""
                                    }
                                    if (linkUrl.isNotBlank()) {
                                        scope.launch(Dispatchers.Main) {
                                            val liveTab = tabManager.tabs.value.firstOrNull { it.id == tab.id }
                                            val cookieStr = tabCookieManager.getCookie(linkUrl).orEmpty()
                                            val ua = if (liveTab?.desktopMode == true) desktopUa else defaultMobileUa
                                            val mime = MdmFileUtils.guessMimeTypeFromUrl(linkUrl)
                                            val fileName = if (linkName.isNotBlank()) linkName else URLUtil.guessFileName(linkUrl, null, mime)
                                            val originReferer = this@apply.url?.takeIf { it.startsWith("http", true) }
                                                ?: liveTab?.url?.takeIf { it.startsWith("http", true) }
                                                ?: childTabOrigins[tab.id].orEmpty()
                                            onStartDownload(fileName, linkUrl, mime, cookieStr, ua, originReferer)
                                        }
                                        return """{"taken": true}"""
                                    }
                                }
                            } catch (_: Exception) {
                            }
                        }
                        return """{"ok": true, "on": true}"""
                    }

                    // From media_sniffer.js (every frame): a stream or video the page's player loaded. Only
                    // recorded for the "Download video" list; a page can't trigger anything else with it.
                    @JavascriptInterface
                    fun onMediaFound(rawJson: String?) {
                        if (rawJson.isNullOrBlank() || !MediaPreferences.snifferEnabled.value) return
                        val liveTab = tabManager.tabs.value.firstOrNull { it.id == tab.id } ?: return
                        val pageUrl = liveTab.url.takeIf { it.startsWith("http", true) } ?: return
                        MediaSniffer.onScriptReport(tab.id, rawJson, pageUrl, liveTab.title)
                    }

                    // NOTE: the unused `onMdmLinkCaptured` entry point was removed. No bundled script called
                    // it, but every web page (and ad iframe) could, to pop up the download sheet at will.
                },
                "OPDHost"
            )

            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                try {
                    if (ublockDefuserJs.isNotBlank()) {
                        WebViewCompat.addDocumentStartJavaScript(this, ublockDefuserJs, setOf("*"))
                    }
                    if (mdmShimJs.isNotBlank()) {
                        WebViewCompat.addDocumentStartJavaScript(this, mdmShimJs, setOf("*"))
                    }
                    if (mdmPageJs.isNotBlank()) {
                        WebViewCompat.addDocumentStartJavaScript(this, mdmPageJs, setOf("*"))
                    }
                    if (mediaSnifferJs.isNotBlank()) {
                        WebViewCompat.addDocumentStartJavaScript(this, mediaSnifferJs, setOf("*"))
                    }
                } catch (_: Exception) {
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val targetUrl = request?.url?.toString()?.trim() ?: return false
                    if (targetUrl.startsWith("intent://") || targetUrl.startsWith("market://")) {
                        return true
                    }
                    if (targetUrl.startsWith("tel:", true) ||
                        targetUrl.startsWith("mailto:", true) ||
                        targetUrl.startsWith("sms:", true) ||
                        targetUrl.startsWith("geo:", true)
                    ) {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                        }
                        return true
                    }

                    val currentTabState = tabManager.tabs.value.firstOrNull { it.id == tab.id }
                    val rawViewUrl = view?.url.orEmpty()
                    val pageOriginUrl = rawViewUrl.takeIf { it.startsWith("http", true) }
                        ?: currentTabState?.url?.takeIf { it.startsWith("http", true) }
                        ?: childTabOrigins[tab.id].orEmpty()
                    val pageHost = parseHostName(pageOriginUrl)

                    if (com.getter.torrent.TorrentFileHelper.isMagnetUri(targetUrl) ||
                        com.getter.torrent.TorrentFileHelper.isTorrentUrl(targetUrl)
                    ) {
                        val cookieStr = tabCookieManager.getCookie(targetUrl).orEmpty()
                        val ua = view?.settings?.userAgentString ?: defaultMobileUa
                        onOpenTorrentSource(targetUrl, cookieStr, ua)
                        if ((rawViewUrl.isBlank() || rawViewUrl == "about:blank") &&
                            tabManager.tabs.value.size > 1
                        ) {
                            clearChildTabMetadata(tab.id)
                            savedWebViewBundles.remove(tab.id)
                            destroyWebViewSafely(webViewPool.remove(tab.id))
                            tabManager.closeTab(tab.id)
                        }
                        return true
                    }

                    val shieldActiveForPage = UserPreferencesManager.browserShieldEnabled.value &&
                        !isHostWhitelisted(pageHost, UserPreferencesManager.browserWhitelistedHosts.value)

                    // Check AdBlock & popup redirects BEFORE direct-download detection so ad apks/videos are blocked
                    if (shieldActiveForPage) {
                        val targetHost = parseHostName(targetUrl)
                        val isUntrustedChildTab = childTabFromUntrustedParent[tab.id] == true
                        val expectedHost = childTabExpectedHosts[tab.id].orEmpty()
                        val isCrossSiteRedirectBounce = isUntrustedChildTab &&
                            UserPreferencesManager.browserBlockScriptPopups.value &&
                            (request?.isRedirect == true || rawViewUrl.isBlank() || rawViewUrl == "about:blank") &&
                            targetHost.isNotEmpty() &&
                            !UserPreferencesManager.isHostTrustedForPopups(targetHost) &&
                            (expectedHost.isBlank() || !adBlockEngine.isSameSiteDomain(expectedHost, targetHost))

                        val isAdRedirect = adBlockEngine.shouldBlockRequest(targetUrl, pageOriginUrl)
                        if (isCrossSiteRedirectBounce || isAdRedirect) {
                            if (isCrossSiteRedirectBounce) {
                                adBlockEngine.incrementBlockedPopups()
                            } else {
                                adBlockEngine.incrementBlockedCount()
                            }
                            if ((rawViewUrl.isBlank() || rawViewUrl == "about:blank") &&
                                tabManager.tabs.value.size > 1
                            ) {
                                clearChildTabMetadata(tab.id)
                                savedWebViewBundles.remove(tab.id)
                                destroyWebViewSafely(webViewPool.remove(tab.id))
                                tabManager.closeTab(tab.id)
                            }
                            return true
                        }
                    }

                    if (MdmFileUtils.isDirectDownloadableUrl(targetUrl)) {
                        val mime = guessMimeFromUrl(targetUrl)
                        val fileName = URLUtil.guessFileName(targetUrl, null, mime)
                        val cookieStr = tabCookieManager.getCookie(targetUrl).orEmpty()
                        val ua = view?.settings?.userAgentString ?: defaultMobileUa
                        onStartDownload(fileName, targetUrl, mime, cookieStr, ua, pageOriginUrl)
                        if ((rawViewUrl.isBlank() || rawViewUrl == "about:blank") &&
                            tabManager.tabs.value.size > 1
                        ) {
                            clearChildTabMetadata(tab.id)
                            savedWebViewBundles.remove(tab.id)
                            destroyWebViewSafely(webViewPool.remove(tab.id))
                            tabManager.closeTab(tab.id)
                        }
                        return true
                    }

                    return false
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString() ?: return null
                    val currentTabState = tabManager.tabs.value.firstOrNull { it.id == tab.id }
                    val pageOriginUrl = currentTabState?.url?.takeIf { it.startsWith("http", true) }
                        ?: childTabOrigins[tab.id].orEmpty()
                    val pageHost = parseHostName(pageOriginUrl)
                    val shieldActiveForPage = UserPreferencesManager.browserShieldEnabled.value &&
                        !isHostWhitelisted(pageHost, UserPreferencesManager.browserWhitelistedHosts.value)

                    if (request.isForMainFrame) {
                        if (shieldActiveForPage && childTabFromUntrustedParent[tab.id] == true) {
                            val reqHost = parseHostName(reqUrl)
                            val expectedHost = childTabExpectedHosts[tab.id].orEmpty()
                            val crossSiteBounce = reqHost.isNotEmpty() &&
                                UserPreferencesManager.browserBlockScriptPopups.value &&
                                !UserPreferencesManager.isHostTrustedForPopups(reqHost) &&
                                (expectedHost.isBlank() || !adBlockEngine.isSameSiteDomain(expectedHost, reqHost))
                            if (crossSiteBounce || adBlockEngine.shouldBlockRequest(reqUrl, pageOriginUrl)) {
                                adBlockEngine.incrementBlockedPopups()
                                scope.launch(Dispatchers.Main) {
                                    if (tabManager.tabs.value.size > 1) {
                                        clearChildTabMetadata(tab.id)
                                        savedWebViewBundles.remove(tab.id)
                                        destroyWebViewSafely(webViewPool.remove(tab.id))
                                        tabManager.closeTab(tab.id)
                                    }
                                }
                                return emptyOkResponse()
                            }
                        }
                        return super.shouldInterceptRequest(view, request)
                    }

                    if (shieldActiveForPage) {
                        if (adBlockEngine.shouldBlockRequest(reqUrl, pageOriginUrl)) {
                            adBlockEngine.incrementBlockedCount()
                            return emptyOkResponse()
                        }
                    }

                    // Media the page loads (with the headers its player sent) for "Download video"
                    if (MediaPreferences.snifferEnabled.value && pageOriginUrl.isNotBlank()) {
                        MediaSniffer.onNetworkRequest(
                            tabId = tab.id,
                            url = reqUrl,
                            requestHeaders = request.requestHeaders.orEmpty(),
                            pageUrl = pageOriginUrl,
                            pageTitle = currentTabState?.title.orEmpty()
                        )
                    }

                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    val safeUrl = url?.takeIf { it.isNotBlank() } ?: return
                    if (BrowserTab.isNewTabUrl(safeUrl) || safeUrl.equals("about:blank", ignoreCase = true)) {
                        return
                    }
                    tabErrors.remove(tab.id)
                    MediaSniffer.onPageStarted(tab.id, safeUrl)
                    if (tab.isIncognito) IncognitoCookieFallback.noteVisit(safeUrl)
                    val previousTabUrl = tabManager.tabs.value.firstOrNull { it.id == tab.id }?.url
                    val prevHost = parseHostName(previousTabUrl.orEmpty())
                    val nextHost = parseHostName(safeUrl)
                    if (safeUrl.startsWith("http", ignoreCase = true)) {
                        childTabOrigins.remove(tab.id)
                    }
                    val pageHost = nextHost
                    val shieldActiveForPage = UserPreferencesManager.browserShieldEnabled.value &&
                        !isHostWhitelisted(pageHost, UserPreferencesManager.browserWhitelistedHosts.value)
                    if (shieldActiveForPage) {
                        view?.evaluateJavascript(ublockDefuserJs, null)
                    } else {
                        view?.evaluateJavascript("window.__opdSyncProtectionState && window.__opdSyncProtectionState();", null)
                    }
                    if (mdmShimJs.isNotBlank()) {
                        view?.evaluateJavascript(mdmShimJs, null)
                    }
                    if (mdmPageJs.isNotBlank()) {
                        view?.evaluateJavascript(mdmPageJs, null)
                    }
                    if (mediaSnifferJs.isNotBlank() && MediaPreferences.snifferEnabled.value) {
                        view?.evaluateJavascript(mediaSnifferJs, null)
                    }
                    val canBack = view?.canGoBack() ?: false
                    val canForward = view?.canGoForward() ?: false
                    if (tabManager.activeTab.value.id == tab.id) {
                        pageLoading = true
                        liveCanGoBack = canBack
                        liveCanGoForward = canForward
                        if (!omniboxFocused) {
                            addressFieldValue = TextFieldValue(safeUrl)
                        }
                    }
                    tabManager.updateTab(tab.id) { current ->
                        val nextFavicon = when {
                            favicon != null -> favicon
                            prevHost.isNotBlank() && nextHost.isNotBlank() && prevHost != nextHost -> null
                            else -> current.favicon
                        }
                        current.copy(
                            url = safeUrl,
                            favicon = nextFavicon,
                            canGoBack = canBack,
                            canGoForward = canForward
                        )
                    }
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    val safeUrl = url?.takeIf { it.isNotBlank() } ?: view?.url.orEmpty()
                    if (BrowserTab.isNewTabUrl(safeUrl) || safeUrl.equals("about:blank", ignoreCase = true)) {
                        return
                    }
                    val prevTab = tabManager.tabs.value.firstOrNull { it.id == tab.id }
                    val urlChanged = safeUrl.startsWith("http", ignoreCase = true) && safeUrl != prevTab?.url
                    val canBack = view?.canGoBack() ?: false
                    val canForward = view?.canGoForward() ?: false
                    if (tabManager.activeTab.value.id == tab.id) {
                        liveCanGoBack = canBack
                        liveCanGoForward = canForward
                        if (!omniboxFocused && safeUrl.startsWith("http", ignoreCase = true)) {
                            addressFieldValue = TextFieldValue(safeUrl)
                        }
                    }
                    if (urlChanged) {
                        tabManager.updateTab(tab.id) { current ->
                            current.copy(
                                url = safeUrl,
                                canGoBack = canBack,
                                canGoForward = canForward
                            )
                        }
                        if (prevTab != null) {
                            val titleForHistory = view?.title?.takeIf { it.isNotBlank() } ?: safeUrl
                            tabManager.recordHistory(titleForHistory, safeUrl, prevTab.isIncognito)
                        }
                    } else {
                        tabManager.updateTab(tab.id) { current ->
                            current.copy(canGoBack = canBack, canGoForward = canForward)
                        }
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val safeUrl = url?.takeIf { it.isNotBlank() } ?: view?.url.orEmpty()
                    if (BrowserTab.isNewTabUrl(safeUrl) || safeUrl.equals("about:blank", ignoreCase = true)) {
                        if (tabManager.activeTab.value.id == tab.id) {
                            pageLoading = false
                        }
                        return
                    }
                    val pageTitle = view?.title?.takeIf { it.isNotBlank() } ?: safeUrl
                    val pageHost = parseHostName(safeUrl)
                    if (safeUrl.startsWith("http", ignoreCase = true)) {
                        childTabFromUntrustedParent.remove(tab.id)
                        childTabExpectedHosts.remove(tab.id)
                    }
                    val shieldActiveForPage = UserPreferencesManager.browserShieldEnabled.value &&
                        !isHostWhitelisted(pageHost, UserPreferencesManager.browserWhitelistedHosts.value)
                    if (shieldActiveForPage) {
                        view?.evaluateJavascript(ublockDefuserJs, null)
                    } else {
                        view?.evaluateJavascript("window.__opdSyncProtectionState && window.__opdSyncProtectionState();", null)
                    }
                    if (mdmShimJs.isNotBlank()) {
                        view?.evaluateJavascript(mdmShimJs, null)
                    }
                    if (mdmPageJs.isNotBlank()) {
                        view?.evaluateJavascript(mdmPageJs, null)
                    }
                    if (mediaSnifferJs.isNotBlank() && MediaPreferences.snifferEnabled.value) {
                        view?.evaluateJavascript(mediaSnifferJs, null)
                    }
                    val canBack = view?.canGoBack() ?: false
                    val canForward = view?.canGoForward() ?: false
                    if (tabManager.activeTab.value.id == tab.id) {
                        pageLoading = false
                        liveCanGoBack = canBack
                        liveCanGoForward = canForward
                        if (!omniboxFocused && safeUrl.isNotBlank()) {
                            addressFieldValue = TextFieldValue(safeUrl)
                        }
                    }
                    tabManager.updateTab(tab.id) { current ->
                        current.copy(
                            url = if (safeUrl.isNotBlank()) safeUrl else current.url,
                            title = pageTitle,
                            canGoBack = canBack,
                            canGoForward = canForward
                        )
                    }
                    val updatedTab = tabManager.tabs.value.firstOrNull { it.id == tab.id }
                    if (updatedTab != null && safeUrl.startsWith("http")) {
                        tabManager.recordHistory(pageTitle, safeUrl, updatedTab.isIncognito)
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        val code = error?.errorCode ?: 0
                        if (code != ERROR_UNSUPPORTED_SCHEME && code != ERROR_REDIRECT_LOOP) {
                            val desc = error?.description?.toString()?.takeIf { it.isNotBlank() }
                                ?: "Unable to connect to page"
                            if (!desc.contains("ERR_ABORTED", ignoreCase = true)) {
                                tabErrors[tab.id] = mapFriendlyWebError(desc, UserPreferencesManager.nerdModeEnabled.value)
                            }
                        }
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    val crashedWv = webViewPool.remove(tab.id)
                    if (crashedWv != null && crashedWv === view) {
                        destroyWebViewSafely(crashedWv)
                    } else {
                        destroyWebViewSafely(view)
                    }
                    if (customFullscreenView != null) {
                        exitCustomFullscreen()
                    }
                    if (tabManager.activeTab.value.id == tab.id) {
                        pageLoading = false
                    }
                    webViewRecreateNonce++
                    Toast.makeText(context, "Tab recovered after renderer reset", Toast.LENGTH_SHORT).show()
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    val canBack = view?.canGoBack() ?: false
                    val canForward = view?.canGoForward() ?: false
                    if (tabManager.activeTab.value.id == tab.id) {
                        progress = newProgress
                        pageLoading = newProgress < 100
                        liveCanGoBack = canBack
                        liveCanGoForward = canForward
                    }
                    if (newProgress == 25) {
                        val currentUrl = view?.url.orEmpty()
                        val shieldActiveForPage = UserPreferencesManager.browserShieldEnabled.value &&
                            !isHostWhitelisted(
                                parseHostName(currentUrl),
                                UserPreferencesManager.browserWhitelistedHosts.value
                            )
                        if (shieldActiveForPage) {
                            view?.evaluateJavascript(ublockDefuserJs, null)
                        }
                    }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        tabManager.updateTab(tab.id) { current ->
                            current.copy(title = title)
                        }
                    }
                }

                override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                    if (icon != null) {
                        tabManager.updateTab(tab.id) { current ->
                            current.copy(favicon = icon)
                        }
                    }
                }

                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    if (view == null) {
                        callback?.onCustomViewHidden()
                        return
                    }
                    customViewCallback?.onCustomViewHidden()
                    customFullscreenView = view
                    customViewCallback = callback
                }

                override fun onHideCustomView() {
                    customViewCallback = null
                    customFullscreenView = null
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    if (filePathCallback == null) return false
                    pendingFileCallback?.onReceiveValue(null)
                    pendingFileCallback = filePathCallback
                    return try {
                        val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }
                        fileChooserLauncher.launch(intent)
                        true
                    } catch (_: Exception) {
                        pendingFileCallback = null
                        filePathCallback.onReceiveValue(null)
                        false
                    }
                }

                override fun onJsAlert(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?
                ): Boolean {
                    jsDialogState?.let { prev ->
                        prev.jsResult?.cancel()
                        prev.jsPromptResult?.cancel()
                    }
                    jsDialogState = BrowserJsDialogState(
                        kind = BrowserJsDialogKind.ALERT,
                        title = parseHostName(url.orEmpty()).ifBlank { "Page Alert" },
                        message = message.orEmpty(),
                        jsResult = result
                    )
                    return true
                }

                override fun onJsConfirm(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?
                ): Boolean {
                    jsDialogState?.let { prev ->
                        prev.jsResult?.cancel()
                        prev.jsPromptResult?.cancel()
                    }
                    jsDialogState = BrowserJsDialogState(
                        kind = BrowserJsDialogKind.CONFIRM,
                        title = parseHostName(url.orEmpty()).ifBlank { "Confirm" },
                        message = message.orEmpty(),
                        jsResult = result
                    )
                    return true
                }

                override fun onJsPrompt(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    defaultValue: String?,
                    result: JsPromptResult?
                ): Boolean {
                    jsDialogState?.let { prev ->
                        prev.jsResult?.cancel()
                        prev.jsPromptResult?.cancel()
                    }
                    jsDialogState = BrowserJsDialogState(
                        kind = BrowserJsDialogKind.PROMPT,
                        title = parseHostName(url.orEmpty()).ifBlank { "Input Required" },
                        message = message.orEmpty(),
                        defaultValue = defaultValue.orEmpty(),
                        jsPromptResult = result
                    )
                    return true
                }

                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?
                ): Boolean {
                    val parentTab = tabManager.tabs.value.firstOrNull { it.id == tab.id }
                    val parentUrl = view?.url?.takeIf { it.startsWith("http", true) }
                        ?: parentTab?.url?.takeIf { it.startsWith("http", true) }
                        ?: childTabOrigins[tab.id].orEmpty()
                    val parentHost = parseHostName(parentUrl)
                    val hostWhitelisted = isHostWhitelisted(
                        parentHost,
                        UserPreferencesManager.browserWhitelistedHosts.value
                    )
                    val isShieldActiveForPage = UserPreferencesManager.browserShieldEnabled.value && !hostWhitelisted
                    val blockScriptsNow = isShieldActiveForPage && UserPreferencesManager.browserBlockScriptPopups.value
                    val isParentTrusted = UserPreferencesManager.isHostTrustedForPopups(parentHost)

                    val hitTestResult = view?.hitTestResult
                    val candidateUrl = hitTestResult?.extra?.trim().orEmpty()
                    val hitType = hitTestResult?.type ?: WebView.HitTestResult.UNKNOWN_TYPE
                    val isDomAnchorTap = hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                        hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE

                    val transport = resultMsg?.obj as? WebView.WebViewTransport
                    val hasHttpCandidate = candidateUrl.startsWith("http://", ignoreCase = true) ||
                        candidateUrl.startsWith("https://", ignoreCase = true)

                    if (candidateUrl.isNotEmpty() && MdmFileUtils.isDirectDownloadableUrl(candidateUrl)) {
                        val mime = guessMimeFromUrl(candidateUrl)
                        val fileName = URLUtil.guessFileName(candidateUrl, null, mime)
                        val cookieStr = tabCookieManager.getCookie(candidateUrl).orEmpty()
                        val ua = view?.settings?.userAgentString ?: defaultMobileUa
                        onStartDownload(fileName, candidateUrl, mime, cookieStr, ua, parentUrl)
                        return false
                    }

                    // Shield OFF or Site Allowlisted -> Complete bypass: allow standard popups natively
                    if (!isShieldActiveForPage) {
                        val canBypassOpen = hasHttpCandidate || transport != null
                        if (canBypassOpen) {
                            val childTab = tabManager.openTab(
                                url = if (transport != null) "about:blank" else candidateUrl,
                                isIncognito = parentTab?.isIncognito ?: false,
                                desktopMode = parentTab?.desktopMode ?: false,
                                selectImmediately = true,
                                parentTabId = tab.id
                            )
                            if (parentUrl.isNotBlank()) {
                                childTabOrigins[childTab.id] = parentUrl
                            }
                            val childWebView = createOrGetWebViewForTab(childTab)
                            if (transport != null) {
                                transport.webView = childWebView
                                resultMsg.sendToTarget()
                                return true
                            }
                            childWebView.loadUrl(candidateUrl)
                            return true
                        }
                        return false
                    }

                    if (!isUserGesture && blockScriptsNow) {
                        adBlockEngine.incrementBlockedPopups()
                        return false
                    }

                    if (candidateUrl.startsWith("javascript:", ignoreCase = true)) {
                        adBlockEngine.incrementBlockedPopups()
                        return false
                    }

                    if (candidateUrl.isNotEmpty() &&
                        (adBlockEngine.isAdOrTracker(candidateUrl) || adBlockEngine.shouldBlockRequest(candidateUrl, parentUrl))
                    ) {
                        adBlockEngine.incrementBlockedPopups()
                        return false
                    }

                    // Allow legitimate <button>-triggered window.open only with a real user gesture & strict child guards
                    if (!hasHttpCandidate) {
                        if (transport != null && (isParentTrusted || !blockScriptsNow || (isUserGesture && hitType == WebView.HitTestResult.UNKNOWN_TYPE))) {
                            val childTab = tabManager.openTab(
                                url = "about:blank",
                                isIncognito = parentTab?.isIncognito ?: false,
                                desktopMode = parentTab?.desktopMode ?: false,
                                selectImmediately = true,
                                parentTabId = tab.id
                            )
                            if (parentUrl.isNotBlank()) {
                                childTabOrigins[childTab.id] = parentUrl
                            }
                            if (!isParentTrusted) {
                                childTabFromUntrustedParent[childTab.id] = true
                            }
                            val childWebView = createOrGetWebViewForTab(childTab)
                            transport.webView = childWebView
                            resultMsg.sendToTarget()
                            return true
                        }
                        if (blockScriptsNow) {
                            adBlockEngine.incrementBlockedPopups()
                        }
                        return false
                    }

                    val targetHost = parseHostName(candidateUrl)
                    val targetSafeOrSameSite = adBlockEngine.isSameSiteDomain(parentHost, targetHost) ||
                        UserPreferencesManager.isHostTrustedForPopups(targetHost)

                    // Block non-anchor cross-site script popups on untrusted hosts
                    if (!isParentTrusted && blockScriptsNow && !isDomAnchorTap && !targetSafeOrSameSite) {
                        adBlockEngine.incrementBlockedPopups()
                        return false
                    }

                    val childTab = tabManager.openTab(
                        url = if (transport != null) "about:blank" else candidateUrl,
                        isIncognito = parentTab?.isIncognito ?: false,
                        desktopMode = parentTab?.desktopMode ?: false,
                        selectImmediately = true,
                        parentTabId = tab.id
                    )
                    if (parentUrl.isNotBlank()) {
                        childTabOrigins[childTab.id] = parentUrl
                    }
                    if (!isParentTrusted) {
                        childTabFromUntrustedParent[childTab.id] = true
                        if (targetHost.isNotEmpty()) {
                            childTabExpectedHosts[childTab.id] = targetHost
                        }
                    }
                    val childWebView = createOrGetWebViewForTab(childTab)
                    if (transport != null) {
                        transport.webView = childWebView
                        resultMsg.sendToTarget()
                        return true
                    }
                    childWebView.loadUrl(candidateUrl)
                    return true
                }

                override fun onCloseWindow(window: WebView?) {
                    super.onCloseWindow(window)
                    val matchingTabId = webViewPool.entries.firstOrNull { it.value === window }?.key
                    if (matchingTabId != null) {
                        clearChildTabMetadata(matchingTabId)
                        savedWebViewBundles.remove(matchingTabId)
                        destroyWebViewSafely(webViewPool.remove(matchingTabId))
                        tabManager.closeTab(matchingTabId)
                    } else {
                        destroyWebViewSafely(window)
                    }
                }
            }

            setOnLongClickListener {
                val hit = hitTestResult
                val hitExtra = hit.extra?.trim().orEmpty()
                val isSupportedHit = hit.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                    hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ||
                    hit.type == WebView.HitTestResult.IMAGE_TYPE
                if (isSupportedHit && hitExtra.startsWith("http", ignoreCase = true)) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    longPressLinkUrl = hitExtra
                    true
                } else {
                    false
                }
            }

            setDownloadListener(
                DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                    if (url.isNullOrBlank()) return@DownloadListener
                    val liveTab = tabManager.tabs.value.firstOrNull { it.id == tab.id }
                    val resolvedMime = mimeType?.ifBlank { guessMimeFromUrl(url) } ?: guessMimeFromUrl(url)
                    val fileName = URLUtil.guessFileName(url, contentDisposition, resolvedMime)
                    // Incognito tabs must read cookies from their own profile, never the normal one
                    val cookieStr = tabCookieManager.getCookie(url).orEmpty()
                    val ua = userAgent?.ifBlank { settings.userAgentString } ?: settings.userAgentString
                    val currentViewUrl = this@apply.url.orEmpty()
                    val originReferer = currentViewUrl.takeIf { it.startsWith("http", ignoreCase = true) }
                        ?: liveTab?.url?.takeIf { it.startsWith("http", ignoreCase = true) }
                        ?: childTabOrigins[tab.id].orEmpty()
                    val isTorrentDownload = com.getter.torrent.TorrentFileHelper.isMagnetUri(url) ||
                        com.getter.torrent.TorrentFileHelper.isTorrentUrl(url) ||
                        resolvedMime.equals("application/x-bittorrent", ignoreCase = true) ||
                        fileName.endsWith(".torrent", ignoreCase = true)
                    if (isTorrentDownload) {
                        onOpenTorrentSource(url, cookieStr, ua)
                    } else {
                        onStartDownload(fileName, url, resolvedMime, cookieStr, ua, originReferer)
                    }
                    if ((currentViewUrl.isBlank() || currentViewUrl == "about:blank") &&
                        tabManager.tabs.value.size > 1
                    ) {
                        clearChildTabMetadata(tab.id)
                        savedWebViewBundles.remove(tab.id)
                        destroyWebViewSafely(webViewPool.remove(tab.id))
                        tabManager.closeTab(tab.id)
                    }
                }
            )

            val savedBundle = savedWebViewBundles.remove(tab.id)
            if (savedBundle != null && !savedBundle.isEmpty && !BrowserTab.isNewTabUrl(tab.url)) {
                restoreState(savedBundle)
            } else if (tab.url.isNotBlank() && tab.url != "about:blank" && !BrowserTab.isNewTabUrl(tab.url)) {
                loadUrl(tab.url)
            }
        }

        webViewPool[tab.id] = newWebView
        return newWebView
    }

    fun navigateActiveTab(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        if (BrowserTab.isNewTabUrl(trimmed)) {
            addressFieldValue = TextFieldValue("")
            omniboxFocused = false
            focusManager.clearFocus()
            tabErrors.remove(activeTab.id)
            webViewPool[activeTab.id]?.let { wv ->
                wv.stopLoading()
                wv.loadUrl("about:blank")
            }
            tabManager.updateTab(activeTab.id) {
                it.copy(
                    url = BrowserTab.NEW_TAB_URL,
                    title = if (it.isIncognito) "Incognito Tab" else "New Tab",
                    favicon = null
                )
            }
            return
        }
        val destination = buildTargetUrl(trimmed, searchEngine)
        addressFieldValue = TextFieldValue(destination)
        omniboxFocused = false
        focusManager.clearFocus()
        tabErrors.remove(activeTab.id)
        tabManager.updateTab(activeTab.id) { it.copy(url = destination) }
        createOrGetWebViewForTab(activeTab).loadUrl(destination)
    }

    LaunchedEffect(activeTab.id, activeTab.desktopMode, webViewRecreateNonce) {
        val wv = createOrGetWebViewForTab(activeTab)
        syncLiveNavigationState(activeTab.id, wv)
    }

    LaunchedEffect(refreshTargetTask?.id) {
        val task = refreshTargetTask ?: return@LaunchedEffect
        val targetNavUrl = task.refererUrl?.takeIf { it.isNotBlank() }
            ?: initialUrl.takeIf { it.isNotBlank() && !BrowserTab.isNewTabUrl(it) }
        if (!targetNavUrl.isNullOrBlank() && activeTab.url != targetNavUrl) {
            navigateActiveTab(targetNavUrl)
        }
    }

    LaunchedEffect(navigationRequest?.nonce) {
        val req = navigationRequest ?: return@LaunchedEffect
        val urlToLoad = req.url.trim()
        if (urlToLoad.isNotBlank()) {
            navigateActiveTab(urlToLoad)
        }
        onConsumeNavigationRequest()
    }

    val activeWebView = webViewPool[activeTab.id]
    val canWebGoBack = liveCanGoBack || activeTab.canGoBack || (activeWebView?.canGoBack() == true)
    val hasParentTab = activeTab.parentTabId != null &&
        tabs.any { it.id == activeTab.parentTabId } &&
        tabs.size > 1
    val shouldInterceptBack = isVisible && (
        customFullscreenView != null ||
            jsDialogState != null ||
            longPressLinkUrl != null ||
            menuExpanded ||
            showFindBar ||
            omniboxFocused ||
            showTabSwitcher ||
            canWebGoBack ||
            hasParentTab
        )

    BackHandler(enabled = shouldInterceptBack) {
        when {
            customFullscreenView != null -> exitCustomFullscreen()
            jsDialogState != null -> {
                jsDialogState?.jsResult?.cancel()
                jsDialogState?.jsPromptResult?.cancel()
                jsDialogState = null
            }
            longPressLinkUrl != null -> longPressLinkUrl = null
            menuExpanded -> menuExpanded = false
            showFindBar -> {
                showFindBar = false
                findQuery = ""
                findMatchOrdinal = 0
                findMatchTotal = 0
                webViewPool[activeTab.id]?.clearMatches()
            }
            omniboxFocused -> {
                omniboxFocused = false
                focusManager.clearFocus()
            }
            showTabSwitcher -> showTabSwitcher = false
            webViewPool[activeTab.id]?.canGoBack() == true -> {
                webViewPool[activeTab.id]?.goBack()
            }
            hasParentTab -> {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                val closingId = activeTab.id
                clearChildTabMetadata(closingId)
                savedWebViewBundles.remove(closingId)
                destroyWebViewSafely(webViewPool.remove(closingId))
                tabManager.closeTab(closingId)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            jsDialogState?.let { state ->
                state.jsResult?.cancel()
                state.jsPromptResult?.cancel()
            }
            customViewCallback?.onCustomViewHidden()
            webViewPool.values.forEach { wv ->
                destroyWebViewSafely(wv)
            }
            webViewPool.clear()
            savedWebViewBundles.clear()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Refresh Expired Link Instruction Banner
        if (refreshTargetTask != null) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "Refreshing: ${refreshTargetTask.title}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Tap the download button on this page to resume (${refreshTargetTask.progressPercent}%)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                    IconButton(
                        onClick = onCancelRefreshMode,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel Refresh",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        val renderOverflowMenuButton: @Composable () -> Unit = {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(if (isLandscape) 34.dp else 38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Menu",
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (!BrowserTab.isNewTabUrl(activeTab.url) && activeTab.url.startsWith("http", true)) {
                        DropdownMenuItem(
                            text = { Text("Download Video") },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                showMediaSheet = true
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("New Tab") },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            tabManager.openTab(isIncognito = false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("New Incognito Tab") },
                        leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            tabManager.openTab(isIncognito = true)
                        }
                    )
                    val isCurrentBookmarked = tabManager.isBookmarked(activeTab.url)
                    DropdownMenuItem(
                        text = {
                            Text(if (isCurrentBookmarked) "Remove Bookmark" else "Bookmark Page")
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isCurrentBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            val result = tabManager.toggleBookmarkResult(activeTab.title, activeTab.url)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val msg = when (result) {
                                BookmarkToggleResult.ADDED -> "Saved to Bookmarks"
                                BookmarkToggleResult.REMOVED -> "Bookmark removed"
                                BookmarkToggleResult.INVALID_URL -> "Open a web page to bookmark it"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Bookmarks") },
                        leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            libraryInitialTab = 1
                            showHistoryModal = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("History") },
                        leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            libraryInitialTab = 0
                            showHistoryModal = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Find in Page") },
                        leadingIcon = { Icon(Icons.Default.FindInPage, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            showFindBar = true
                        }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Desktop Site")
                                Checkbox(
                                    checked = activeTab.desktopMode,
                                    onCheckedChange = null
                                )
                            }
                        },
                        leadingIcon = { Icon(Icons.Default.DesktopWindows, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            val newMode = !activeTab.desktopMode
                            tabManager.updateTab(activeTab.id) { it.copy(desktopMode = newMode) }
                            webViewPool[activeTab.id]?.apply {
                                settings.userAgentString = if (newMode) desktopUa else defaultMobileUa
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                reload()
                            }
                        }
                    )
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Dark Web Pages")
                                    Checkbox(
                                        checked = forceDarkWeb,
                                        onCheckedChange = null
                                    )
                                }
                            },
                            leadingIcon = { Icon(Icons.Default.DarkMode, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                UserPreferencesManager.setBrowserForceDarkWeb(!forceDarkWeb)
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Search Engine: ${searchEngine.displayName}") },
                        leadingIcon = { Icon(Icons.Default.TravelExplore, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            showSearchEngineDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Grab Page Links") },
                        leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            triggerPageGrabber()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share Page URL") },
                        leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            SystemFileIntegration.shareWebUrl(
                                context = context,
                                title = activeTab.title,
                                url = activeTab.url
                            )
                        }
                    )
                    if (tabs.any { it.isIncognito }) {
                        DropdownMenuItem(
                            text = { Text("Close Incognito Tabs") },
                            leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                tabs.filter { it.isIncognito }.forEach { incTab ->
                                    clearChildTabMetadata(incTab.id)
                                    savedWebViewBundles.remove(incTab.id)
                                    tabErrors.remove(incTab.id)
                                    destroyWebViewSafely(webViewPool.remove(incTab.id))
                                }
                                clearIncognitoWebStorage()
                                tabManager.closeIncognitoTabs()
                            }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Clear Browsing Data") },
                        leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            webViewPool.values.forEach { wv ->
                                wv.clearCache(true)
                                wv.clearHistory()
                            }
                            CookieManager.getInstance().removeAllCookies(null)
                            CookieManager.getInstance().flush()
                            WebStorage.getInstance().deleteAllData()
                            clearIncognitoWebStorage()
                            tabManager.clearHistory()
                            adBlockEngine.resetStats()
                            Toast.makeText(context, "Browsing data cleared", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }

        // Top Clean Mobile Omnibox Header (merges nav actions cleanly in landscape)
        Surface(
            color = if (activeTab.isIncognito) {
                MaterialTheme.colorScheme.surfaceVariant
            } else {
                MaterialTheme.colorScheme.surface
            },
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 4.dp else 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = if (isLandscape) 5.dp else 8.dp)
                ) {
                    if (isLandscape) {
                        IconButton(
                            onClick = { webViewPool[activeTab.id]?.goBack() },
                            enabled = canWebGoBack,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { webViewPool[activeTab.id]?.goForward() },
                            enabled = liveCanGoForward || activeTab.canGoForward,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Forward",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { navigateActiveTab(BrowserTab.DEFAULT_HOME_URL) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Home,
                                contentDescription = "Home",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // Shield Status Badge
                    IconButton(
                        onClick = { showShieldModal = true },
                        modifier = Modifier.size(if (isLandscape) 34.dp else 36.dp)
                    ) {
                        BadgedBox(
                            badge = {
                                if (blockedCount > 0) {
                                    Badge {
                                        Text(
                                            text = if (blockedCount > 99) "99+" else blockedCount.toString(),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = "Adblock Shield",
                                tint = if (shieldEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    val isStartPage = BrowserTab.isNewTabUrl(activeTab.url)
                    val isCurrentTabBookmarked = !isStartPage && tabManager.isBookmarked(activeTab.url)
                    val showStarInOmnibox = !omniboxFocused && !isStartPage &&
                        activeTab.url.startsWith("http", ignoreCase = true) &&
                        (isLandscape || configuration.screenWidthDp >= 380)

                    // Wide Pill Omnibox with Swipe-to-Switch-Tab Gesture
                    val swipeThresholdPx = with(LocalDensity.current) { 52.dp.toPx() }
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            width = if (omniboxFocused) 1.5.dp else 1.dp,
                            color = if (omniboxFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .pointerInput(tabs, activeTab.id, omniboxFocused) {
                                if (tabs.size <= 1 || omniboxFocused) return@pointerInput
                                var totalDrag = 0f
                                var triggered = false
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        totalDrag = 0f
                                        triggered = false
                                    },
                                    onHorizontalDrag = { _, dragAmount ->
                                        if (triggered) return@detectHorizontalDragGestures
                                        totalDrag += dragAmount
                                        if (kotlin.math.abs(totalDrag) >= swipeThresholdPx) {
                                            val currentIndex = tabs.indexOfFirst { it.id == activeTab.id }
                                            if (currentIndex != -1) {
                                                val nextIndex = if (totalDrag < 0) {
                                                    (currentIndex + 1).coerceAtMost(tabs.lastIndex)
                                                } else {
                                                    (currentIndex - 1).coerceAtLeast(0)
                                                }
                                                if (nextIndex != currentIndex) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    tabManager.selectTab(tabs[nextIndex].id)
                                                }
                                            }
                                            triggered = true
                                        }
                                    }
                                )
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    activeTab.isIncognito -> Icons.Default.VisibilityOff
                                    activeTab.url.startsWith("https://") -> Icons.Default.Lock
                                    else -> Icons.Default.Search
                                },
                                contentDescription = null,
                                tint = when {
                                    activeTab.isIncognito -> MaterialTheme.colorScheme.primary
                                    activeTab.url.startsWith("https://") -> MaterialTheme.colorScheme.tertiary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(15.dp)
                            )

                            Spacer(modifier = Modifier.width(8.dp))

                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.weight(1f)
                            ) {
                                val displayedValue = if (omniboxFocused) {
                                    addressFieldValue
                                } else {
                                    TextFieldValue(formatDisplayOmnibox(activeTab.url, addressInput))
                                }
                                BasicTextField(
                                    value = displayedValue,
                                    onValueChange = { updated ->
                                        addressFieldValue = updated
                                        omniboxFocused = true
                                    },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Go
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onGo = { navigateActiveTab(addressInput) }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged { state ->
                                            omniboxFocused = state.isFocused
                                            if (state.isFocused) {
                                                val raw = if (BrowserTab.isNewTabUrl(activeTab.url)) "" else activeTab.url
                                                addressFieldValue = TextFieldValue(
                                                    text = raw,
                                                    selection = TextRange(0, raw.length)
                                                )
                                            }
                                        }
                                )
                                if (displayedValue.text.isEmpty()) {
                                    Text(
                                        text = "Search or enter URL",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(4.dp))

                            if (showStarInOmnibox) {
                                IconButton(
                                    onClick = {
                                        val res = tabManager.toggleBookmarkResult(activeTab.title, activeTab.url)
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val msg = when (res) {
                                            BookmarkToggleResult.ADDED -> "Saved to Bookmarks"
                                            BookmarkToggleResult.REMOVED -> "Bookmark removed"
                                            BookmarkToggleResult.INVALID_URL -> "Open a web page to bookmark it"
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isCurrentTabBookmarked) Icons.Default.Star else Icons.Default.StarBorder,
                                        contentDescription = if (isCurrentTabBookmarked) "Remove Bookmark" else "Bookmark Page",
                                        tint = if (isCurrentTabBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }

                            if (omniboxFocused && addressInput.isNotEmpty()) {
                                IconButton(
                                    onClick = { addressFieldValue = TextFieldValue("") },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Clear",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else if (!isStartPage) {
                                IconButton(
                                    onClick = {
                                        val wv = webViewPool[activeTab.id]
                                        if (pageLoading) {
                                            wv?.stopLoading()
                                        } else {
                                            tabErrors.remove(activeTab.id)
                                            wv?.reload()
                                        }
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = if (pageLoading) Icons.Default.Close else Icons.Default.Refresh,
                                        contentDescription = if (pageLoading) "Stop" else "Reload",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Grabber Button
                    IconButton(
                        onClick = { triggerPageGrabber() },
                        modifier = Modifier.size(if (isLandscape) 34.dp else 32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.TravelExplore,
                            contentDescription = "Grab Links",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Tab Counter Button
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(
                                width = 1.6.dp,
                                color = if (activeTab.isIncognito) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { showTabSwitcher = !showTabSwitcher }
                    ) {
                        Text(
                            text = tabs.size.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (isLandscape) {
                        IconButton(
                            onClick = {
                                libraryInitialTab = 1
                                showHistoryModal = true
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bookmark,
                                contentDescription = "Bookmarks",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { tabManager.openTab(isIncognito = false) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "New Tab",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        renderOverflowMenuButton()
                    }
                }

                // Inline Find-in-Page Bar
                AnimatedVisibility(visible = showFindBar) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FindInPage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            BasicTextField(
                                value = findQuery,
                                onValueChange = { q ->
                                    findQuery = q
                                    val wv = webViewPool[activeTab.id]
                                    if (q.isBlank()) {
                                        wv?.clearMatches()
                                        findMatchOrdinal = 0
                                        findMatchTotal = 0
                                    } else {
                                        wv?.findAllAsync(q)
                                    }
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (findQuery.isEmpty()) {
                                Text(
                                    text = "Find on page...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (findQuery.isNotEmpty()) {
                            Text(
                                text = "$findMatchOrdinal/$findMatchTotal",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                softWrap = false
                            )
                        }
                        IconButton(
                            onClick = { webViewPool[activeTab.id]?.findNext(false) },
                            enabled = findMatchTotal > 0,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { webViewPool[activeTab.id]?.findNext(true) },
                            enabled = findMatchTotal > 0,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                showFindBar = false
                                findQuery = ""
                                findMatchOrdinal = 0
                                findMatchTotal = 0
                                webViewPool[activeTab.id]?.clearMatches()
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close Find", modifier = Modifier.size(17.dp))
                        }
                    }
                }

                // Omnibox Suggestions: Bookmarks + History Matches + Search Engine Action
                val candidateQuery = addressInput.trim()
                val bookmarkMatches = remember(omniboxFocused, candidateQuery, bookmarkEntries) {
                    if (!omniboxFocused) emptyList()
                    else tabManager.matchingBookmarks(candidateQuery, limit = 3)
                }
                val historyMatches = remember(omniboxFocused, candidateQuery, historyEntries, bookmarkMatches) {
                    if (!omniboxFocused) emptyList()
                    else {
                        val bmUrls = bookmarkMatches.map { it.url.lowercase() }.toSet()
                        tabManager.matchingHistory(candidateQuery, limit = 5)
                            .filterNot { bmUrls.contains(it.url.lowercase()) }
                            .take(4)
                    }
                }
                val showSuggestions = omniboxFocused &&
                    (bookmarkMatches.isNotEmpty() || historyMatches.isNotEmpty() || (candidateQuery.isNotEmpty() && !isWebUrl(candidateQuery)))

                AnimatedVisibility(
                    visible = showSuggestions,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(120))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = if (isLandscape) 150.dp else 240.dp)
                            .verticalScroll(rememberScrollState())
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        bookmarkMatches.forEach { bm ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        navigateActiveTab(bm.url)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bookmark,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bm.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = bm.url,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { addressFieldValue = TextFieldValue(bm.url, TextRange(bm.url.length)) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.NorthWest,
                                        contentDescription = "Fill URL",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }

                        historyMatches.forEach { entry ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        navigateActiveTab(entry.url)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = entry.url,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { addressFieldValue = TextFieldValue(entry.url, TextRange(entry.url.length)) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.NorthWest,
                                        contentDescription = "Fill URL",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }

                        if (candidateQuery.isNotEmpty() && !isWebUrl(candidateQuery)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { navigateActiveTab(candidateQuery) }
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Search ${searchEngine.displayName} for \"$candidateQuery\"",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                val smoothProgress by animateFloatAsState(
                    targetValue = (progress / 100f).coerceIn(0f, 1f),
                    animationSpec = tween(durationMillis = 160),
                    label = "webview_progress"
                )
                if (pageLoading && progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { smoothProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                    )
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }

        // Main Content Area: WebView, Start Page, Error State, Fullscreen Video, OR Tab Switcher Grid
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val activeTabError = tabErrors[activeTab.id]
            val targetPoolWebView = webViewPool[activeTab.id]
            @Suppress("UNUSED_EXPRESSION")
            webViewRecreateNonce

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { container ->
                    if (targetPoolWebView != null) {
                        targetPoolWebView.visibility = if (isVisible) View.VISIBLE else View.INVISIBLE
                        val currentChild = if (container.childCount > 0) container.getChildAt(0) else null
                        if (currentChild !== targetPoolWebView) {
                            container.removeAllViews()
                            (targetPoolWebView.parent as? ViewGroup)?.removeView(targetPoolWebView)
                            container.addView(
                                targetPoolWebView,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                        }
                    }
                }
            )

            // Native Start Page with Bookmarks Grid & Recent History
            if (BrowserTab.isNewTabUrl(activeTab.url) &&
                activeTabError.isNullOrBlank() &&
                !showTabSwitcher &&
                customFullscreenView == null
            ) {
                BrowserStartPage(
                    isIncognito = activeTab.isIncognito,
                    bookmarks = bookmarkEntries,
                    recentHistory = if (activeTab.isIncognito) emptyList() else historyEntries.take(6),
                    screenWidthDp = configuration.screenWidthDp,
                    onOpenUrl = { url -> navigateActiveTab(url) },
                    onOpenInNewTab = { url -> tabManager.openTab(url = url, isIncognito = activeTab.isIncognito) },
                    onAddBookmark = {
                        editingBookmarkId = null
                        bookmarkTitleDraft = ""
                        bookmarkUrlDraft = ""
                        bookmarkDraftError = null
                        showBookmarkEditorDialog = true
                    },
                    onQuickAddPreset = { title, url ->
                        tabManager.addBookmark(title, url)
                        Toast.makeText(context, "Saved $title to Bookmarks", Toast.LENGTH_SHORT).show()
                    },
                    onEditBookmark = { bm ->
                        editingBookmarkId = bm.id
                        bookmarkTitleDraft = bm.title
                        bookmarkUrlDraft = bm.url
                        bookmarkDraftError = null
                        showBookmarkEditorDialog = true
                    },
                    onDeleteBookmark = { bm ->
                        tabManager.removeBookmarkById(bm.id)
                        Toast.makeText(context, "Bookmark removed", Toast.LENGTH_SHORT).show()
                    },
                    onCopyUrl = { url ->
                        SystemFileIntegration.copyToClipboard(context, "Bookmark link", url)
                    },
                    onViewAllBookmarks = {
                        libraryInitialTab = 1
                        showHistoryModal = true
                    },
                    onViewAllHistory = {
                        libraryInitialTab = 0
                        showHistoryModal = true
                    }
                )
            }

            // Native Error / Offline Recovery View
            if (!activeTabError.isNullOrBlank() && !showTabSwitcher) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WifiOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(54.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = parseHostName(activeTab.url).ifBlank { "Page unavailable" },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = activeTabError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (canWebGoBack) {
                                OutlinedButton(
                                    onClick = {
                                        tabErrors.remove(activeTab.id)
                                        webViewPool[activeTab.id]?.goBack()
                                    }
                                ) {
                                    Text("Go Back", maxLines = 1, softWrap = false)
                                }
                            }
                            Button(
                                onClick = {
                                    tabErrors.remove(activeTab.id)
                                    webViewPool[activeTab.id]?.reload()
                                }
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // "Download video" when the page plays media
            val mediaTabs by MediaSniffer.tabs.collectAsStateWithLifecycle()
            val snifferOn by MediaPreferences.snifferEnabled.collectAsStateWithLifecycle()
            val activeMedia = mediaTabs[activeTab.id]
            val mediaCount = activeMedia?.items?.let { list ->
                list.count { it.kind == StreamKind.PROGRESSIVE } + if (list.any { it.kind != StreamKind.PROGRESSIVE }) 1 else 0
            } ?: 0
            MediaDetectedButton(
                visible = snifferOn && isVisible && !showTabSwitcher && customFullscreenView == null &&
                    activeTabError.isNullOrBlank() && !BrowserTab.isNewTabUrl(activeTab.url) &&
                    activeMedia != null && (mediaCount > 0 || activeMedia.hasPlayer),
                count = mediaCount,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showMediaSheet = true
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            )

            // Fullscreen HTML5 Video Overlay
            customFullscreenView?.let { fsView ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                (fsView.parent as? ViewGroup)?.removeView(fsView)
                                addView(
                                    fsView,
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                        }
                    )
                    IconButton(
                        onClick = { exitCustomFullscreen() },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Exit Fullscreen",
                            tint = Color.White
                        )
                    }
                }
            }

            this@Column.AnimatedVisibility(
                visible = showTabSwitcher,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 8 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 8 }),
                modifier = Modifier.fillMaxSize()
            ) {
                TabSwitcherOverlay(
                    tabs = tabs,
                    activeTabId = activeTab.id,
                    onSelectTab = { tabId ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        tabManager.selectTab(tabId)
                        showTabSwitcher = false
                    },
                    onCloseTab = { tabId ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val closingWasIncognito = tabs.firstOrNull { it.id == tabId }?.isIncognito == true
                        clearChildTabMetadata(tabId)
                        savedWebViewBundles.remove(tabId)
                        tabErrors.remove(tabId)
                        destroyWebViewSafely(webViewPool.remove(tabId))
                        tabManager.closeTab(tabId)
                        if (closingWasIncognito && !tabManager.hasAnyIncognitoTabs()) {
                            clearIncognitoWebStorage()
                        }
                    },
                    onNewTab = { isIncognito ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        tabManager.openTab(isIncognito = isIncognito)
                        showTabSwitcher = false
                    },
                    onCloseAll = {
                        webViewPool.values.forEach { destroyWebViewSafely(it) }
                        webViewPool.clear()
                        childTabOrigins.clear()
                        childTabExpectedHosts.clear()
                        childTabFromUntrustedParent.clear()
                        savedWebViewBundles.clear()
                        tabErrors.clear()
                        clearIncognitoWebStorage()
                        tabManager.closeAllTabs()
                        showTabSwitcher = false
                    },
                    onDismiss = { showTabSwitcher = false }
                )
            }
        }

        // Compact Ergonomic Mobile Browser Toolbar (hidden in landscape where actions merge into top bar)
        if (!isLandscape && !showTabSwitcher && customFullscreenView == null) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        IconButton(
                            onClick = { webViewPool[activeTab.id]?.goBack() },
                            enabled = canWebGoBack,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = { webViewPool[activeTab.id]?.goForward() },
                            enabled = liveCanGoForward || activeTab.canGoForward,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Forward",
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = { navigateActiveTab(BrowserTab.DEFAULT_HOME_URL) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Home,
                                contentDescription = "Home",
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                libraryInitialTab = 1
                                showHistoryModal = true
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bookmark,
                                contentDescription = "Bookmarks",
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = { tabManager.openTab(isIncognito = false) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "New Tab",
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        renderOverflowMenuButton()
                    }
                }
            }
        }
    }

    // Shield Settings Sheet
    if (showMediaSheet) {
        val mediaPageUrl = activeTab.url
        val mediaWebView = webViewPool[activeTab.id]
        val mediaCookies = remember(mediaPageUrl, activeTab.isIncognito) {
            runCatching { cookieManagerForTab(activeTab.isIncognito, mediaWebView).getCookie(mediaPageUrl) }.getOrNull()
        }
        MediaFinderSheet(
            pageUrl = mediaPageUrl,
            pageTitle = activeTab.title,
            sniffed = { MediaSniffer.streamsFor(activeTab.id, mediaPageUrl) },
            cookies = mediaCookies,
            userAgent = mediaWebView?.settings?.userAgentString ?: defaultMobileUa,
            onDismiss = { showMediaSheet = false },
            onQueued = { title ->
                showMediaSheet = false
                Toast.makeText(context, "Downloading \u201C$title\u201D", Toast.LENGTH_SHORT).show()
            }
        )
    }

    // Forget media of closed tabs
    LaunchedEffect(tabs) {
        MediaSniffer.retainTabs(tabs.map { it.id }.toSet())
    }

    if (showShieldModal) {
        val shieldSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val currentHost = remember(activeTab.url) { parseHostName(activeTab.url) }
        val isHostWhitelisted = isHostWhitelisted(currentHost, whitelistedHosts)
        val isAutoTrustedCloud = remember(currentHost) {
            UserPreferencesManager.isAutoTrustedCloudHost(currentHost)
        }
        val isCurrentHostTrusted = remember(currentHost, trustedPopupHosts) {
            UserPreferencesManager.isHostTrustedForPopups(currentHost, trustedPopupHosts)
        }
        var showTrustedHostsList by remember { mutableStateOf(false) }
        var isUpdatingFilters by remember { mutableStateOf(false) }
        val formattedFilterUpdatedAt = remember(adblockFiltersUpdatedAtMs) {
            if (adblockFiltersUpdatedAtMs <= 0L) {
                "Built-in rules active"
            } else {
                runCatching {
                    "Updated ${SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(adblockFiltersUpdatedAtMs))}"
                }.getOrDefault("Updated")
            }
        }

        ModalBottomSheet(
            onDismissRequest = { showShieldModal = false },
            sheetState = shieldSheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Policy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                        Column {
                            Text(
                                text = "Ad & Popup Shield",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = when {
                                    !shieldEnabled -> "Shield paused — all ad & trap blocking OFF"
                                    isHostWhitelisted -> "Paused for $currentHost"
                                    else -> "Protection active"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = shieldEnabled,
                        onCheckedChange = { enabled ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            UserPreferencesManager.setBrowserShieldEnabled(enabled)
                            adBlockEngine.isEnabled = enabled
                            val restrict = enabled && blockScriptPopups && !isHostWhitelisted
                            webViewPool[activeTab.id]?.let { wv ->
                                wv.settings.javaScriptCanOpenWindowsAutomatically = !restrict
                                wv.reload()
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = blockedCount.toString(),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text("Trackers Blocked", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = blockedPopups.toString(),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text("Popups Blocked", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                if (blockedCount > 0 || blockedPopups > 0) {
                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        TextButton(
                            onClick = { adBlockEngine.resetStats() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset Counters", maxLines = 1, softWrap = false)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Block Transparent Traps & Popups",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (shieldEnabled && !isHostWhitelisted) {
                                "Blocks invisible overlays & script popups while keeping visible buttons working"
                            } else {
                                "Disabled automatically while Shield is OFF or site is allowed"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = blockScriptPopups && shieldEnabled && !isHostWhitelisted,
                        enabled = shieldEnabled && !isHostWhitelisted,
                        onCheckedChange = { enabled ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            UserPreferencesManager.setBrowserBlockScriptPopups(enabled)
                            val restrict = shieldEnabled && enabled && !isHostWhitelisted
                            webViewPool[activeTab.id]?.let { wv ->
                                wv.settings.javaScriptCanOpenWindowsAutomatically = !restrict
                                wv.reload()
                            }
                        }
                    )
                }

                if (currentHost.isNotBlank()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Trust popups on $currentHost",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isAutoTrustedCloud) {
                                    "Auto-trusted cloud host • Multi-step download popups allowed"
                                } else {
                                    "Allow script & download popups while keeping ad blocking active"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = isCurrentHostTrusted,
                            enabled = !isAutoTrustedCloud,
                            onCheckedChange = { trusted ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                UserPreferencesManager.setHostTrustedForPopups(currentHost, trusted)
                                webViewPool[activeTab.id]?.let { wv ->
                                    wv.evaluateJavascript("window.__opdSyncProtectionState && window.__opdSyncProtectionState();", null)
                                    wv.reload()
                                }
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Allow ads on $currentHost",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Completely disables ad, popup & transparent link blocking on this site",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = isHostWhitelisted,
                            onCheckedChange = { whitelisted ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                UserPreferencesManager.setHostWhitelisted(currentHost, whitelisted)
                                val restrict = !whitelisted && shieldEnabled && blockScriptPopups
                                webViewPool[activeTab.id]?.let { wv ->
                                    wv.settings.javaScriptCanOpenWindowsAutomatically = !restrict
                                    wv.reload()
                                }
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FlowRow(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(end = 10.dp)
                        ) {
                            Text(
                                text = "Ad & Tracker Filter Lists",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (adblockDynamicDomainCount > 0) {
                                    "$adblockDynamicDomainCount domains · $formattedFilterUpdatedAt"
                                } else {
                                    formattedFilterUpdatedAt
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                if (!isUpdatingFilters) {
                                    isUpdatingFilters = true
                                    scope.launch {
                                        val res = AdBlockEngine.refreshFiltersFromNetwork(context)
                                        isUpdatingFilters = false
                                        res.onSuccess { count ->
                                            adBlockEngine.invalidateCaches()
                                            Toast.makeText(
                                                context,
                                                "Updated $count ad & tracker domains",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                "Filter update failed: ${err.message ?: "Network error"}",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                            },
                            enabled = !isUpdatingFilters
                        ) {
                            if (isUpdatingFilters) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(15.dp)
                                )
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isUpdatingFilters) "Updating…" else "Update Filters",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showTrustedHostsList = !showTrustedHostsList }
                        .padding(vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "Trusted Cloud & Custom Hosts",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (trustedPopupHosts.isEmpty()) {
                                    "Cloud hosts auto-trusted (Drive, MEGA, MediaFire, GitHub...)"
                                } else {
                                    "${trustedPopupHosts.size} custom site(s) + built-in cloud hosts"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        imageVector = if (showTrustedHostsList) {
                            Icons.Default.KeyboardArrowUp
                        } else {
                            Icons.Default.KeyboardArrowDown
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AnimatedVisibility(visible = showTrustedHostsList) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Auto-trusted: Google Drive, Docs, Dropbox, MediaFire, MEGA, OneDrive, GitHub, SourceForge, Pixeldrain, Gofile, TeraBox, Archive.org",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }

                        if (trustedPopupHosts.isEmpty()) {
                            Text(
                                text = "No custom trusted sites added yet. Use the \"Trust popups\" switch above while visiting any site.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        } else {
                            trustedPopupHosts.sorted().forEach { hostEntry ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                                    ) {
                                        Text(
                                            text = hostEntry,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                UserPreferencesManager.setHostTrustedForPopups(hostEntry, false)
                                                webViewPool[activeTab.id]?.evaluateJavascript(
                                                    "window.__opdSyncProtectionState && window.__opdSyncProtectionState();",
                                                    null
                                                )
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Remove trusted host",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // Long-Press Link / Media Quick Action Sheet
    longPressLinkUrl?.let { linkUrl ->
        val linkSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { longPressLinkUrl = null },
            sheetState = linkSheetState
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = parseHostName(linkUrl).ifBlank { "Link Actions" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = linkUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        longPressLinkUrl = null
                        val cookieStr = cookieManagerForTab(activeTab.isIncognito, webViewPool[activeTab.id])
                            .getCookie(linkUrl).orEmpty()
                        val mime = guessMimeFromUrl(linkUrl)
                        val guessedName = URLUtil.guessFileName(linkUrl, null, mime)
                        val ua = webViewPool[activeTab.id]?.settings?.userAgentString ?: defaultMobileUa
                        onStartDownload(guessedName, linkUrl, mime, cookieStr, ua, activeTab.url)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Download with Getter", maxLines = 1, softWrap = false)
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilledTonalButton(
                        onClick = {
                            longPressLinkUrl = null
                            tabManager.openTab(
                                url = linkUrl,
                                isIncognito = activeTab.isIncognito,
                                desktopMode = activeTab.desktopMode,
                                selectImmediately = true,
                                parentTabId = activeTab.id
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Tab", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = {
                            longPressLinkUrl = null
                            tabManager.openTab(
                                url = linkUrl,
                                isIncognito = true,
                                desktopMode = activeTab.desktopMode,
                                selectImmediately = true,
                                parentTabId = activeTab.id
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Incognito", maxLines = 1, softWrap = false)
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            longPressLinkUrl = null
                            SystemFileIntegration.copyToClipboard(context, "Link", linkUrl)
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy Link", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = {
                            longPressLinkUrl = null
                            SystemFileIntegration.shareWebUrl(context, "", linkUrl)
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share", maxLines = 1, softWrap = false)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    // Bookmarks & History Modal Sheet
    if (showHistoryModal) {
        val historySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var selectedLibraryTab by remember(libraryInitialTab) { mutableIntStateOf(libraryInitialTab) }
        var libraryQuery by remember { mutableStateOf("") }
        val cleanQuery = libraryQuery.trim().lowercase(Locale.ROOT)
        val filteredHistory = remember(historyEntries, cleanQuery) {
            if (cleanQuery.isEmpty()) historyEntries
            else historyEntries.filter {
                it.title.lowercase(Locale.ROOT).contains(cleanQuery) ||
                    it.url.lowercase(Locale.ROOT).contains(cleanQuery)
            }
        }
        val filteredBookmarks = remember(bookmarkEntries, cleanQuery) {
            if (cleanQuery.isEmpty()) bookmarkEntries
            else bookmarkEntries.filter {
                it.title.lowercase(Locale.ROOT).contains(cleanQuery) ||
                    it.url.lowercase(Locale.ROOT).contains(cleanQuery)
            }
        }

        ModalBottomSheet(
            onDismissRequest = { showHistoryModal = false },
            sheetState = historySheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (selectedLibraryTab == 1) "Bookmarks" else "History",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    if (selectedLibraryTab == 0 && historyEntries.isNotEmpty()) {
                        FilledTonalButton(onClick = { tabManager.clearHistory() }) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear", maxLines = 1, softWrap = false)
                        }
                    } else if (selectedLibraryTab == 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    editingBookmarkId = null
                                    bookmarkTitleDraft = if (BrowserTab.isNewTabUrl(activeTab.url)) "" else activeTab.title
                                    bookmarkUrlDraft = if (BrowserTab.isNewTabUrl(activeTab.url)) "" else activeTab.url
                                    bookmarkDraftError = null
                                    showBookmarkEditorDialog = true
                                }
                            ) {
                                Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Add", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                TabRow(selectedTabIndex = selectedLibraryTab) {
                    Tab(
                        selected = selectedLibraryTab == 0,
                        onClick = { selectedLibraryTab = 0 },
                        text = { Text("History (${historyEntries.size})", maxLines = 1, softWrap = false) }
                    )
                    Tab(
                        selected = selectedLibraryTab == 1,
                        onClick = { selectedLibraryTab = 1 },
                        text = { Text("Bookmarks (${bookmarkEntries.size})", maxLines = 1, softWrap = false) }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = libraryQuery,
                    onValueChange = { libraryQuery = it },
                    placeholder = {
                        Text(if (selectedLibraryTab == 1) "Search bookmarks…" else "Search history…")
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = {
                        if (libraryQuery.isNotEmpty()) {
                            IconButton(onClick = { libraryQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))

                if (selectedLibraryTab == 0) {
                    if (filteredHistory.isEmpty()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp)
                        ) {
                            Text(
                                text = if (historyEntries.isEmpty()) "No browsing history yet" else "No matching pages found",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        val dateFormat = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            modifier = Modifier.heightIn(max = 420.dp)
                        ) {
                            items(filteredHistory, key = { it.id }) { entry ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showHistoryModal = false
                                            navigateActiveTab(entry.url)
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = entry.url,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = dateFormat.format(Date(entry.visitedAt)),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        IconButton(
                                            onClick = { tabManager.removeHistoryEntry(entry.id) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Remove",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (filteredBookmarks.isEmpty()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp)
                        ) {
                            Text(
                                text = if (bookmarkEntries.isEmpty()) {
                                    "No bookmarks yet. Tap Add or Menu → Bookmark Page to save favorite sites."
                                } else {
                                    "No bookmarks match \"$libraryQuery\""
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (bookmarkEntries.isEmpty()) {
                                FilledTonalButton(
                                    onClick = {
                                        editingBookmarkId = null
                                        bookmarkTitleDraft = if (BrowserTab.isNewTabUrl(activeTab.url)) "" else activeTab.title
                                        bookmarkUrlDraft = if (BrowserTab.isNewTabUrl(activeTab.url)) "" else activeTab.url
                                        bookmarkDraftError = null
                                        showBookmarkEditorDialog = true
                                    }
                                ) {
                                    Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Add First Bookmark", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            modifier = Modifier.heightIn(max = 420.dp)
                        ) {
                            items(filteredBookmarks, key = { it.id }) { bm ->
                                var itemMenuOpen by remember { mutableStateOf(false) }
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            showHistoryModal = false
                                            navigateActiveTab(bm.url)
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Bookmark,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = bm.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = bm.url,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                editingBookmarkId = bm.id
                                                bookmarkTitleDraft = bm.title
                                                bookmarkUrlDraft = bm.url
                                                bookmarkDraftError = null
                                                showBookmarkEditorDialog = true
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = "Edit Bookmark",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Box {
                                            IconButton(
                                                onClick = { itemMenuOpen = true },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.MoreVert,
                                                    contentDescription = "Bookmark Options",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = itemMenuOpen,
                                                onDismissRequest = { itemMenuOpen = false }
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text("Open in New Tab") },
                                                    leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
                                                    onClick = {
                                                        itemMenuOpen = false
                                                        showHistoryModal = false
                                                        tabManager.openTab(url = bm.url, isIncognito = activeTab.isIncognito)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Copy URL") },
                                                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                                    onClick = {
                                                        itemMenuOpen = false
                                                        SystemFileIntegration.copyToClipboard(context, "Bookmark link", bm.url)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Share") },
                                                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                                    onClick = {
                                                        itemMenuOpen = false
                                                        SystemFileIntegration.shareWebUrl(context, bm.title, bm.url)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Remove") },
                                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                                    onClick = {
                                                        itemMenuOpen = false
                                                        tabManager.removeBookmarkById(bm.id)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Add / Edit Bookmark Dialog
    if (showBookmarkEditorDialog) {
        val isEditing = editingBookmarkId != null
        AlertDialog(
            onDismissRequest = { showBookmarkEditorDialog = false },
            title = { Text(if (isEditing) "Edit Bookmark" else "Add Bookmark") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        value = bookmarkTitleDraft,
                        onValueChange = { bookmarkTitleDraft = it },
                        label = { Text("Name") },
                        placeholder = { Text("e.g. Favorite Site") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bookmarkUrlDraft,
                        onValueChange = {
                            bookmarkUrlDraft = it
                            bookmarkDraftError = null
                        },
                        label = { Text("Web Address (URL)") },
                        placeholder = { Text("https://example.com") },
                        isError = bookmarkDraftError != null,
                        supportingText = bookmarkDraftError?.let { err -> { Text(err) } },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val saved = if (editingBookmarkId != null) {
                            tabManager.updateBookmark(editingBookmarkId!!, bookmarkTitleDraft, bookmarkUrlDraft)
                        } else {
                            tabManager.addBookmark(bookmarkTitleDraft, bookmarkUrlDraft)
                        }
                        if (saved) {
                            showBookmarkEditorDialog = false
                            Toast.makeText(
                                context,
                                if (isEditing) "Bookmark updated" else "Saved to Bookmarks",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            bookmarkDraftError = "Enter a valid website address (e.g. https://example.com)"
                        }
                    }
                ) {
                    Text(if (isEditing) "Save" else "Add", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBookmarkEditorDialog = false }) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
            }
        )
    }

    // Search Engine Selector Dialog
    if (showSearchEngineDialog) {
        AlertDialog(
            onDismissRequest = { showSearchEngineDialog = false },
            title = { Text("Search Engine") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    BrowserSearchEngine.entries.forEach { engine ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    UserPreferencesManager.setBrowserSearchEngine(engine)
                                    showSearchEngineDialog = false
                                    Toast.makeText(context, "Search set to ${engine.displayName}", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            RadioButton(
                                selected = searchEngine == engine,
                                onClick = null
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(engine.displayName, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSearchEngineDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    // Native JavaScript Alert / Confirm / Prompt Dialog
    jsDialogState?.let { dialog ->
        var promptInput by remember(dialog) { mutableStateOf(dialog.defaultValue) }
        AlertDialog(
            onDismissRequest = {
                dialog.jsResult?.cancel()
                dialog.jsPromptResult?.cancel()
                jsDialogState = null
            },
            title = { Text(dialog.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    if (dialog.message.isNotBlank()) {
                        Text(dialog.message, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (dialog.kind == BrowserJsDialogKind.PROMPT) {
                        OutlinedTextField(
                            value = promptInput,
                            onValueChange = { promptInput = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (dialog.kind) {
                            BrowserJsDialogKind.ALERT, BrowserJsDialogKind.CONFIRM -> dialog.jsResult?.confirm()
                            BrowserJsDialogKind.PROMPT -> dialog.jsPromptResult?.confirm(promptInput)
                        }
                        jsDialogState = null
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                if (dialog.kind != BrowserJsDialogKind.ALERT) {
                    TextButton(
                        onClick = {
                            dialog.jsResult?.cancel()
                            dialog.jsPromptResult?.cancel()
                            jsDialogState = null
                        }
                    ) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    val currentGrabbed = grabbedLinks
    if (currentGrabbed != null) {
        WebPageGrabberSheet(
            items = currentGrabbed,
            onDismiss = { grabbedLinks = null },
            onBatchDownload = { selectedUrls ->
                grabbedLinks = null
                onRedirectToBatchDownload?.invoke(selectedUrls)
            }
        )
    }
}

@Composable
private fun TabSwitcherOverlay(
    tabs: List<BrowserTab>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onCloseAll: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.98f),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Tabs (${tabs.size})",
                    style = MaterialTheme.typography.titleLarge
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(tabs, key = { it.id }) { tab ->
                    val isSelected = tab.id == activeTabId
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 148.dp)
                            .clickable { onSelectTab(tab.id) }
                    ) {
                        Column(
                            verticalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (tab.favicon != null) {
                                        Image(
                                            bitmap = tab.favicon.asImageBitmap(),
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                        )
                                    } else {
                                        Icon(
                                            imageVector = if (tab.isIncognito) Icons.Default.VisibilityOff else Icons.Default.Language,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = tab.title.ifBlank { "New Tab" },
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onCloseTab(tab.id) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Close Tab",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(8.dp)
                            ) {
                                Column {
                                    Text(
                                        text = if (BrowserTab.isNewTabUrl(tab.url)) {
                                            if (tab.isIncognito) "Private Start Page" else "Start Page"
                                        } else {
                                            parseHostName(tab.url).ifBlank { tab.url }
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (BrowserTab.isNewTabUrl(tab.url)) "Bookmarks & quick links" else tab.url,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Surface(
                                    color = if (tab.isIncognito) {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = when {
                                            tab.isIncognito -> "Incognito"
                                            tab.desktopMode -> "Desktop"
                                            else -> "Mobile"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }

                                if (isSelected) {
                                    Text(
                                        text = "ACTIVE",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = { onNewTab(false) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New Tab", maxLines = 1, softWrap = false)
                }

                FilledTonalButton(
                    onClick = { onNewTab(true) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.VisibilityOff, contentDescription = "Incognito", modifier = Modifier.size(18.dp))
                }

                OutlinedButton(
                    onClick = onCloseAll,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text("Close All", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BrowserStartPage(
    isIncognito: Boolean,
    bookmarks: List<BrowserBookmark>,
    recentHistory: List<com.getter.browser.BrowserHistoryEntry>,
    screenWidthDp: Int,
    onOpenUrl: (String) -> Unit,
    onOpenInNewTab: (String) -> Unit,
    onAddBookmark: () -> Unit,
    onQuickAddPreset: (title: String, url: String) -> Unit,
    onEditBookmark: (BrowserBookmark) -> Unit,
    onDeleteBookmark: (BrowserBookmark) -> Unit,
    onCopyUrl: (String) -> Unit,
    onViewAllBookmarks: () -> Unit,
    onViewAllHistory: () -> Unit
) {
    val columnCount = when {
        screenWidthDp >= 840 -> 4
        screenWidthDp >= 560 -> 3
        else -> 2
    }
    val starterSites = remember {
        listOf(
            "Google" to "https://www.google.com",
            "YouTube" to "https://m.youtube.com",
            "Wikipedia" to "https://en.wikipedia.org",
            "GitHub" to "https://github.com"
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            if (isIncognito) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Private Incognito Tab",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Pages you visit here won't be saved to your history or shared cookies.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Bookmarks Header + Add Button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bookmark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Bookmarks",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (bookmarks.isNotEmpty()) {
                        TextButton(onClick = onViewAllBookmarks) {
                            Text("Manage", maxLines = 1, softWrap = false)
                        }
                    }
                    FilledTonalButton(
                        onClick = onAddBookmark,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Add", maxLines = 1, softWrap = false)
                    }
                }
            }

            if (bookmarks.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "Save your favorite websites for 1-tap access anytime.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Quick Start",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            starterSites.forEach { (siteName, siteUrl) ->
                                OutlinedButton(
                                    onClick = { onOpenUrl(siteUrl) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(siteName, maxLines = 1, softWrap = false)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Default.BookmarkBorder,
                                        contentDescription = "Save $siteName",
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { onQuickAddPreset(siteName, siteUrl) }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val rows = bookmarks.chunked(columnCount)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowItems.forEach { bm ->
                                var itemMenu by remember(bm.id) { mutableStateOf(false) }
                                val host = parseHostName(bm.url).ifBlank { bm.url }
                                val badgeChar = bm.title.trim().firstOrNull()?.uppercaseChar()?.toString()
                                    ?: host.firstOrNull()?.uppercaseChar()?.toString() ?: "B"

                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onOpenUrl(bm.url) }
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                            ) {
                                                Text(
                                                    text = badgeChar,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                                )
                                            }
                                            Box {
                                                IconButton(
                                                    onClick = { itemMenu = true },
                                                    modifier = Modifier.size(28.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.MoreVert,
                                                        contentDescription = "Bookmark Menu",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                                DropdownMenu(
                                                    expanded = itemMenu,
                                                    onDismissRequest = { itemMenu = false }
                                                ) {
                                                    DropdownMenuItem(
                                                        text = { Text("Open in New Tab") },
                                                        leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
                                                        onClick = {
                                                            itemMenu = false
                                                            onOpenInNewTab(bm.url)
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Edit") },
                                                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                                        onClick = {
                                                            itemMenu = false
                                                            onEditBookmark(bm)
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Copy URL") },
                                                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                                        onClick = {
                                                            itemMenu = false
                                                            onCopyUrl(bm.url)
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Remove") },
                                                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                                        onClick = {
                                                            itemMenu = false
                                                            onDeleteBookmark(bm)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = bm.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = host,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            repeat(columnCount - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (recentHistory.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Recent Pages",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(onClick = onViewAllHistory) {
                        Text("History", maxLines = 1, softWrap = false)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    recentHistory.forEach { entry ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenUrl(entry.url) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Language,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = parseHostName(entry.url).ifBlank { entry.url },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun mapFriendlyWebError(rawDesc: String, nerdMode: Boolean): String {
    val clean = rawDesc.trim()
    val plain = when {
        clean.contains("ERR_NAME_NOT_RESOLVED", ignoreCase = true) ->
            "Website address could not be found. Check the spelling or your internet connection."
        clean.contains("ERR_INTERNET_DISCONNECTED", ignoreCase = true) ->
            "You're offline. Reconnect to Wi-Fi or mobile data and try again."
        clean.contains("ERR_TIMED_OUT", ignoreCase = true) ||
            clean.contains("ERR_CONNECTION_TIMED_OUT", ignoreCase = true) ->
            "Connection timed out. The website took too long to respond."
        clean.contains("ERR_CONNECTION_REFUSED", ignoreCase = true) ->
            "The website refused the connection."
        clean.contains("ERR_CONNECTION_RESET", ignoreCase = true) ||
            clean.contains("ERR_NETWORK_CHANGED", ignoreCase = true) ||
            clean.contains("ERR_ADDRESS_UNREACHABLE", ignoreCase = true) ->
            "Network connection was interrupted or the server is unreachable."
        clean.contains("ERR_SSL", ignoreCase = true) ||
            clean.contains("CERT_", ignoreCase = true) ->
            "Could not establish a secure connection to this website."
        clean.contains("ERR_TOO_MANY_REDIRECTS", ignoreCase = true) ->
            "This page redirected too many times."
        else -> "Could not load this web page. Check your connection and try again."
    }
    return if (nerdMode && clean.isNotBlank() && !clean.equals(plain, ignoreCase = true)) {
        "$plain ($clean)"
    } else {
        plain
    }
}

private fun emptyOkResponse(): WebResourceResponse {
    return WebResourceResponse(
        "text/plain",
        StandardCharsets.UTF_8.name(),
        200,
        "OK",
        mapOf("Access-Control-Allow-Origin" to "*"),
        ByteArrayInputStream(ByteArray(0))
    )
}

private val NUMERIC_DECIMAL_RE = Regex("""^\d+(\.\d+)+$""")
private val IPV4_ADDR_RE = Regex("""^(\d{1,3}\.){3}\d{1,3}(:\d{1,5})?(/.*)?$""")
private val LOCALHOST_ADDR_RE = Regex("""^localhost(:\d{1,5})?(/.*)?$""", RegexOption.IGNORE_CASE)
private val DOMAIN_PORT_OR_TLD_RE = Regex("""^[a-z0-9-]+(\.[a-z0-9-]+)*\.[a-z]{2,}(:\d{1,5})?([/?#].*)?$""", RegexOption.IGNORE_CASE)

private fun isWebUrl(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.contains(' ')) return false
    if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return true
    if (BrowserTab.isNewTabUrl(trimmed)) return true
    if (LOCALHOST_ADDR_RE.matches(trimmed) || IPV4_ADDR_RE.matches(trimmed)) return true
    if (NUMERIC_DECIMAL_RE.matches(trimmed)) return false
    return DOMAIN_PORT_OR_TLD_RE.matches(trimmed) || Patterns.WEB_URL.matcher(trimmed).matches() && !trimmed.all { it.isDigit() || it == '.' }
}

private fun buildTargetUrl(
    raw: String,
    searchEngine: BrowserSearchEngine = BrowserSearchEngine.GOOGLE
): String {
    val trimmed = raw.trim()
    if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return trimmed
    if (LOCALHOST_ADDR_RE.matches(trimmed) || IPV4_ADDR_RE.matches(trimmed)) return "http://$trimmed"
    if (isWebUrl(trimmed)) return "https://$trimmed"
    val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
    return "${searchEngine.searchUrlPrefix}$encoded"
}

private fun parseHostName(url: String): String {
    return try {
        Uri.parse(url).host?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
    } catch (_: Exception) {
        ""
    }
}

/**
 * The cookie store that belongs to a tab. Incognito tabs live in their own WebView profile (when the
 * device's WebView supports multi-profile) and must read/write cookies there, never from the default
 * profile that [CookieManager.getInstance] returns. Download capture previously always used the default
 * one, so downloads from signed-in private pages failed or reused the user's normal identity.
 */
private fun cookieManagerForTab(isIncognito: Boolean, webView: WebView?): CookieManager {
    if (isIncognito && webView != null && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
        runCatching { WebViewCompat.getProfile(webView).cookieManager }.getOrNull()?.let { return it }
    }
    return CookieManager.getInstance()
}

/**
 * Best-effort cookie hygiene for devices whose WebView has no multi-profile support, where incognito
 * tabs unavoidably share the normal cookie jar. Remembers hosts that had *no* cookies when first visited
 * privately, and expires whatever cookies they hold once the private session ends. Hosts that already
 * had cookies are left alone so the user's normal sign-ins are never wiped.
 */
private object IncognitoCookieFallback {
    private val freshHosts = LinkedHashSet<String>()

    fun noteVisit(url: String) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        val host = runCatching { Uri.parse(url).host?.lowercase(Locale.ROOT) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return
        synchronized(freshHosts) {
            if (host in freshHosts) return
            val existing = runCatching { CookieManager.getInstance().getCookie("https://$host/") }.getOrNull()
            if (existing.isNullOrBlank()) freshHosts.add(host)
        }
    }

    fun purge() {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        val hosts = synchronized(freshHosts) { freshHosts.toList().also { freshHosts.clear() } }
        if (hosts.isEmpty()) return
        val cm = CookieManager.getInstance()
        hosts.forEach { host ->
            val url = "https://$host/"
            val names = runCatching { cm.getCookie(url) }.getOrNull().orEmpty()
                .split(';')
                .map { it.substringBefore('=').trim() }
                .filter { it.isNotEmpty() }
            val labels = host.split('.')
            val domains = if (labels.size >= 2) {
                (0 until labels.size - 1).map { labels.drop(it).joinToString(".") }
            } else {
                emptyList()
            }
            names.forEach { name ->
                runCatching { cm.setCookie(url, "$name=; Max-Age=0; Path=/") }
                domains.forEach { domain ->
                    runCatching { cm.setCookie(url, "$name=; Max-Age=0; Path=/; Domain=$domain") }
                }
            }
        }
        runCatching { cm.flush() }
    }
}

private fun isHostWhitelisted(host: String, whitelistedHosts: Set<String>): Boolean {
    if (host.isBlank() || whitelistedHosts.isEmpty()) return false
    val normalized = host.lowercase(Locale.ROOT).removePrefix("www.")
    return whitelistedHosts.any { entry ->
        val cleanEntry = entry.trim().lowercase(Locale.ROOT).removePrefix("www.")
        cleanEntry.isNotEmpty() && (normalized == cleanEntry || normalized.endsWith(".$cleanEntry"))
    }
}

private fun formatDisplayOmnibox(activeUrl: String, fallback: String): String {
    val target = activeUrl.ifBlank { fallback }
    if (BrowserTab.isNewTabUrl(target)) return ""
    return target.removePrefix("https://").removePrefix("http://").removeSuffix("/")
}

private fun guessMimeFromUrl(url: String): String {
    return MdmFileUtils.guessMimeTypeFromUrl(url)
}

private fun destroyWebViewSafely(webView: WebView?) {
    if (webView == null) return
    runCatching {
        webView.stopLoading()
        webView.onPause()
        webView.removeJavascriptInterface("OPDHost")
        webView.webChromeClient = null
        webView.setDownloadListener(null)
        webView.setOnLongClickListener(null)
        webView.setFindListener(null)
        webView.loadUrl("about:blank")
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.removeAllViews()
        webView.destroy()
    }
}

private fun loadAssetScript(context: Context, name: String): String {
    return try {
        context.assets.open("scripts/$name").bufferedReader().use { it.readText() }
    } catch (_: Exception) {
        ""
    }
}
