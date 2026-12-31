package com.getter.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.getter.browser.GraphicsDriver
import com.getter.browser.PageCrashGuard
import com.getter.browser.AdBlockEngine
import com.getter.browser.BookmarkToggleResult
import com.getter.browser.BridgeToken
import com.getter.browser.BrowserDnsProxy
import com.getter.browser.BrowserTab
import com.getter.browser.ClosedTabSnapshot
import com.getter.browser.CosmeticRules
import com.getter.browser.DataUriParser
import com.getter.browser.FilterLists
import com.getter.browser.IntentUrlParser
import com.getter.browser.SearchSuggestions
import com.getter.browser.ShieldHostRules
import com.getter.browser.TabManager
import com.getter.browser.WebFileNames
import com.getter.browser.WebFileSaver
import com.getter.core.DownloadCategory
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadTask
import com.getter.core.DuplicateMatch
import com.getter.core.MdmFileUtils
import com.getter.core.PopupBlockMode
import com.getter.core.SiteLogin
import com.getter.core.SiteLogins
import com.getter.core.SystemFileIntegration
import com.getter.core.UserPreferencesManager
import com.getter.core.browserFileName
import com.getter.core.grabbedFileName
import com.getter.core.leadsToFile
import com.getter.core.refreshPageUrlFor
import com.getter.core.tr
import com.getter.core.trDynamic
import com.getter.media.DecodedPlaylists
import com.getter.media.MediaDownloadMode
import com.getter.media.MediaPreferences
import com.getter.media.MediaSniffer
import com.getter.media.StreamKind
import com.getter.search.added.SourceChecker
import com.getter.ui.browser.BrowserDownload
import com.getter.ui.browser.HeldPageCard
import com.getter.ui.browser.NotePageOnScreen
import com.getter.ui.browser.AddToSearchHelp
import com.getter.ui.browser.BlockedOpenKind
import com.getter.ui.browser.BlockedOpenNotice
import com.getter.ui.browser.BlockedOpenPill
import com.getter.ui.browser.BookmarkEditorDialog
import com.getter.ui.browser.BrowserJsDialog
import com.getter.ui.browser.BrowserJsDialogKind
import com.getter.ui.browser.BrowserJsDialogState
import com.getter.ui.browser.BrowserLibrarySheet
import com.getter.ui.browser.BrowserLinkSheet
import com.getter.ui.browser.BrowserShieldSheet
import com.getter.ui.browser.BrowserStartPage
import com.getter.ui.browser.BrowserTextZoomDialog
import com.getter.ui.browser.ExternalAppDialog
import com.getter.ui.browser.ExternalAppPrompt
import com.getter.ui.browser.GetterWebView
import com.getter.ui.browser.GuardVerdict
import com.getter.ui.browser.HttpAuthPrompt
import com.getter.ui.browser.IncognitoCookieFallback
import com.getter.ui.browser.LongPressTarget
import com.getter.ui.browser.OmniboxQuickActions
import com.getter.ui.browser.PROTECTION_SYNC_JS
import com.getter.ui.browser.PopupApproval
import com.getter.ui.browser.PopupGuard
import com.getter.ui.browser.SearchEngineDialog
import com.getter.ui.browser.SitePermissionDialog
import com.getter.ui.browser.SitePermissionPrompt
import com.getter.ui.browser.SlidingBars
import com.getter.ui.browser.SslErrorDialog
import com.getter.ui.browser.SslErrorPrompt
import com.getter.ui.browser.TabSwitcherOverlay
import com.getter.ui.browser.WebSaveDialog
import com.getter.ui.browser.WebSavePrompt
import com.getter.ui.browser.buildCosmeticFilterScript
import com.getter.ui.browser.buildPopupDefuserScript
import com.getter.ui.browser.buildTargetUrl
import com.getter.ui.browser.captureViewThumbnail
import com.getter.ui.browser.clipboardLooksLikeUrl
import com.getter.ui.browser.clipboardUrlText
import com.getter.ui.browser.cookieManagerForTab
import com.getter.ui.browser.decodeJsStringResult
import com.getter.ui.browser.destroyWebViewSafely
import com.getter.ui.browser.emptyOkResponse
import com.getter.ui.browser.findHostActivity
import com.getter.ui.browser.formatDisplayOmnibox
import com.getter.ui.browser.guessMimeFromUrl
import com.getter.ui.browser.isExternalAppScheme
import com.getter.ui.browser.isHostWhitelisted
import com.getter.ui.browser.isHttpUrl
import com.getter.ui.browser.isPermissionDeclared
import com.getter.ui.browser.isSameDocumentUrl
import com.getter.ui.browser.isSavableImageUrl
import com.getter.ui.browser.isWebUrl
import com.getter.ui.browser.loadAssetScript
import com.getter.ui.browser.loadAssetText
import com.getter.ui.browser.mapFriendlyWebError
import com.getter.ui.browser.parseHostName
import com.getter.ui.browser.rememberSlidingBars
import com.getter.ui.browser.setWebSqlEnabled
import com.getter.ui.browser.sslErrorReason
import com.getter.ui.browser.watchBackgroundRequests
import com.getter.ui.components.AutoFitText
import com.getter.ui.components.GrabbedLinkItem
import com.getter.ui.components.MediaDetectedButton
import com.getter.ui.components.MediaFinderSheet
import com.getter.ui.components.SignInDialog
import com.getter.ui.components.WebPageGrabberSheet
import com.getter.ui.components.keepLogin
import com.getter.ui.components.menuMaxHeight
import com.getter.ui.components.videoAddedText
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val MAX_LIVE_WEBVIEWS = 5

private data class BrowserDuplicateConfirmationState(
    val duplicateMatch: DuplicateMatch,
    val onProceedAnyway: () -> Unit,
    val onRedownloadExisting: (() -> Unit)? = null
)

data class BrowserNavigationRequest(
    val url: String,
    /** Keeps the page the user has open; an empty tab is used as it is. */
    val inNewTab: Boolean = false,
    // The link comes from the open tab: from an Incognito tab it opens in another one of those.
    val fromOpenTab: Boolean = false,
    val nonce: Long = System.nanoTime()
)

private const val INCOGNITO_WEBVIEW_PROFILE = "getter_incognito"

// How long the page script's "this popup followed a real tap" note stays valid for onCreateWindow.
private const val POPUP_APPROVAL_TTL_MS = 3_000L

// A cross-site navigation of the opener this soon after it opened a popup is a tab-under.
private const val TAB_UNDER_WINDOW_MS = 2_000L
private const val ALLOW_ONCE_MS = 20_000L
private const val POPUP_ALLOWANCE_MS = 30_000L
private const val BLOCKED_NOTICE_VISIBLE_MS = 5_000L
private const val UNDO_CLOSE_WINDOW_MS = 5_000L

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
    onRedirectToBatchDownload: ((List<String>, isIncognito: Boolean) -> Unit)? = null,
    onOpenTorrentSource: (
        source: String,
        cookies: String,
        userAgent: String
    ) -> Unit = { _, _, _ -> },
    onStartDownload: (BrowserDownload) -> Unit = {},
    // Looks for videos on the page behind a link.
    onFindVideo: (BrowserDownload) -> Unit = {},
    // True while a page video is fullscreen, so the app shell can hide its own navigation.
    onFullscreenChanged: (Boolean) -> Unit = {},
    // A site's file is open that Search can use.
    /** Gets the page of a site's file, or null to show the list of sites. */
    onAddToSearch: (String?) -> Unit = {},
    // Slides the browser's bars away while scrolling down a page, together with the app's own tabs below them.
    bars: SlidingBars = rememberSlidingBars()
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
    val popupBlockMode by UserPreferencesManager.browserPopupBlockMode.collectAsStateWithLifecycle()
    val whitelistedHosts by UserPreferencesManager.browserWhitelistedHosts.collectAsStateWithLifecycle()
    val trustedPopupHosts by UserPreferencesManager.browserTrustedPopupHosts.collectAsStateWithLifecycle()
    val searchEngine by UserPreferencesManager.browserSearchEngine.collectAsStateWithLifecycle()
    val forceDarkWeb by UserPreferencesManager.browserForceDarkWeb.collectAsStateWithLifecycle()
    val searchSuggestionsEnabled by UserPreferencesManager.browserSearchSuggestions.collectAsStateWithLifecycle()
    val textZoom by UserPreferencesManager.browserTextZoom.collectAsStateWithLifecycle()
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
        configuration.screenWidthDp >= 600
    // The page runs edge to edge in landscape; toolbars stretch their background to the edge too but keep
    // their buttons clear of a camera cutout on either side.
    val chromeCutoutInsets = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)

    val adBlockEngine = remember {
        AdBlockEngine(initialEnabled = UserPreferencesManager.browserShieldEnabled.value).apply {
            strictMode = UserPreferencesManager.browserPopupBlockMode.value == PopupBlockMode.STRICT
        }
    }
    LaunchedEffect(Unit) {
        FilterLists.load(context)
    }
    val blockedCount by adBlockEngine.blockedCount.collectAsStateWithLifecycle()

    // Our page scripts carry this secret; the bridge refuses state-changing calls without it.
    val bridgeToken = remember { BridgeToken.newToken() }
    // Both popup page scripts go in once per WebView; each page runs the one its popup mode picks.
    val ublockDefuserJs = remember {
        BridgeToken.inject(
            buildPopupDefuserScript(
                normalJs = loadAssetScript(context, "ublock_defuser.js"),
                strictJs = loadAssetScript(context, "ublock_defuser_strict.js")
            ),
            bridgeToken
        )
    }
    val mdmShimJs = remember { BridgeToken.inject(loadAssetScript(context, "mdm_shim.js"), bridgeToken) }
    val mdmPageJs = remember { loadAssetScript(context, "mdm_page.js") }
    val mediaSnifferJs = remember { BridgeToken.inject(loadAssetScript(context, "media_sniffer.js"), bridgeToken) }
    val blobBridgeJs = remember { loadAssetScript(context, "blob_bridge.js") }
    val pageGraphicsJs = remember { loadAssetScript(context, "page_graphics.js") }
    val cosmeticFilterJs = remember {
        buildCosmeticFilterScript(CosmeticRules.toCss(loadAssetText(context, "filters/cosmetic_rules.txt")))
    }
    val webFileSaver = remember { WebFileSaver(context) }
    var webSavePrompt by remember { mutableStateOf<WebSavePrompt?>(null) }
    var sslErrorPrompt by remember { mutableStateOf<SslErrorPrompt?>(null) }
    // Hosts whose bad certificate the user chose to accept this session: the address bar warns instead of showing a lock.
    val sslBypassedHosts = remember { mutableStateMapOf<String, Boolean>() }
    // Tab id -> the address refused at the certificate warning. WebView still reports that navigation's late
    // finish and progress afterwards, which must not put it back in the address bar or restart the loading bar.
    val sslRefusedUrls = remember { ConcurrentHashMap<String, String>() }
    var httpAuthPrompt by remember { mutableStateOf<HttpAuthPrompt?>(null) }
    var sitePermissionPrompt by remember { mutableStateOf<SitePermissionPrompt?>(null) }
    var externalAppPrompt by remember { mutableStateOf<ExternalAppPrompt?>(null) }
    // The page each tab is heading to, so a certificate error can be told apart from one in an ad frame.
    val pendingMainFrameUrls = remember { ConcurrentHashMap<String, String>() }
    // Host of the last sign-in each tab sent, to say "wrong password" when the site asks again.
    val httpAuthAttempts = remember { ConcurrentHashMap<String, String>() }
    // "Can't use your camera/location" notices already shown, so a page can't repeat them endlessly.
    val sitePermissionNotices = remember { mutableSetOf<String>() }
    val pendingOsPermissionResult = remember { AtomicReference<((Boolean) -> Unit)?>(null) }
    val osPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        pendingOsPermissionResult.getAndSet(null)?.invoke(results.isNotEmpty() && results.values.all { it })
    }
    var showMediaSheet by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { MediaPreferences.init(context) }

    var addressFieldValue by remember(activeTab.id) {
        val initialDisplay = if (BrowserTab.isNewTabUrl(activeTab.url)) "" else activeTab.url
        mutableStateOf(TextFieldValue(initialDisplay))
    }
    val addressInput = addressFieldValue.text
    var omniboxFocused by remember { mutableStateOf(false) }
    // The tap that opens the address bar also moves its cursor, which would undo the selection of the address.
    var keepAddressSelected by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var pageLoading by remember { mutableStateOf(false) }

    var liveCanGoBack by remember(activeTab.id) { mutableStateOf(activeTab.canGoBack) }
    var liveCanGoForward by remember(activeTab.id) { mutableStateOf(activeTab.canGoForward) }

    var menuExpanded by remember { mutableStateOf(false) }
    var showTabSwitcher by remember { mutableStateOf(false) }
    var showShieldModal by remember { mutableStateOf(false) }
    var showHistoryModal by remember { mutableStateOf(false) }
    var libraryInitialTab by remember { mutableIntStateOf(0) }
    var showSearchEngineDialog by remember { mutableStateOf(false) }
    var showBookmarkEditorDialog by remember { mutableStateOf(false) }
    var editingBookmarkId by remember { mutableStateOf<String?>(null) }
    var bookmarkTitleDraft by remember { mutableStateOf("") }
    var bookmarkUrlDraft by remember { mutableStateOf("") }
    var bookmarkDraftError by remember { mutableStateOf<String?>(null) }
    var longPressTarget by remember { mutableStateOf<LongPressTarget?>(null) }
    var showTextZoomDialog by remember { mutableStateOf(false) }
    // Live suggestions from the search engine for what is typed in the address bar.
    var remoteSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var clipboardHasUrl by remember { mutableStateOf(false) }

    val density = LocalDensity.current
    // Pull-to-refresh: how far the page is being pulled down, and when the page last reported
    // being pulled past its top edge (per tab), so only real page-level pulls count.
    var pullDistancePx by remember { mutableFloatStateOf(0f) }
    val pullTriggerPx = with(density) { 72.dp.toPx() }
    val pullMaxPx = with(density) { 120.dp.toPx() }
    val topOverscrollAtMs = remember { ConcurrentHashMap<String, Long>() }

    // Small previews of each tab for the tab switcher, and the last closed tab "Undo" can bring back.
    val tabThumbnails = remember { mutableStateMapOf<String, ImageBitmap>() }
    var closedTabUndo by remember { mutableStateOf<ClosedTabSnapshot?>(null) }
    var switcherShowsIncognito by remember { mutableStateOf(false) }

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
    // Popup tabs still on their first load, keyed by the popup's tab id. Read on WebView IO threads.
    val popupGuards = remember { ConcurrentHashMap<String, PopupGuard>() }
    // The page script's "this popup passed the gesture checks" note, keyed by the opener's tab id.
    val popupApprovals = remember { ConcurrentHashMap<String, PopupApproval>() }
    // When each tab last opened a popup, and the popup's destination host (blank if unknown).
    val lastPopupOpened = remember { ConcurrentHashMap<String, Pair<Long, String>>() }
    // "Allow once" on the blocked-popup pill: page loads in that tab skip the popup and ad-link checks.
    val allowOnceUntil = remember { ConcurrentHashMap<String, Long>() }
    // "Allow once" for a popup without an address: the page may open popups freely for a short while.
    val popupAllowanceUntil = remember { ConcurrentHashMap<String, Long>() }
    var blockedOpenNotice by remember { mutableStateOf<BlockedOpenNotice?>(null) }
    val blockedOpenNoticeSeq = remember { AtomicLong(0L) }
    val tabLastUsedAt = remember { mutableMapOf<String, Long>() }
    val savedWebViewBundles = remember { mutableMapOf<String, Bundle>() }
    val tabErrors = remember { mutableStateMapOf<String, String?>() }
    val heldTabs by remember { PageCrashGuard.start(context) }.collectAsStateWithLifecycle()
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

    // Fullscreen video: hide the system bars (a swipe shows them for a moment), turn to landscape,
    // and tell the app shell to hide its navigation. Undone when the video leaves fullscreen, the
    // browser is hidden, or this screen goes away.
    val fullscreenActive = customFullscreenView != null && isVisible
    val latestOnFullscreenChanged by rememberUpdatedState(onFullscreenChanged)
    DisposableEffect(fullscreenActive) {
        if (!fullscreenActive) return@DisposableEffect onDispose { }
        val activity = context.findHostActivity()
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        latestOnFullscreenChanged(true)
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            // Back to the phone's own rule: the rotation lock, or auto-rotate following the sensor.
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            latestOnFullscreenChanged(false)
        }
    }
    LaunchedEffect(isVisible) {
        if (!isVisible && customFullscreenView != null) exitCustomFullscreen()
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
        popupGuards.remove(tabId)
        popupApprovals.remove(tabId)
        lastPopupOpened.remove(tabId)
        allowOnceUntil.remove(tabId)
        popupAllowanceUntil.remove(tabId)
    }

    fun clearAllChildTabMetadata() {
        childTabOrigins.clear()
        popupGuards.clear()
        popupApprovals.clear()
        lastPopupOpened.clear()
        allowOnceUntil.clear()
        popupAllowanceUntil.clear()
        blockedOpenNotice = null
    }

    fun isStrictPopupMode(): Boolean =
        UserPreferencesManager.browserPopupBlockMode.value == PopupBlockMode.STRICT

    fun isAllowOnceActive(tabId: String): Boolean =
        (allowOnceUntil[tabId] ?: 0L) > SystemClock.elapsedRealtime()

    fun isPopupAllowanceActiveFor(tabId: String): Boolean =
        (popupAllowanceUntil[tabId] ?: 0L) > SystemClock.elapsedRealtime()

    // Main thread only. Counts the block and, for blocks that followed a real tap, shows the
    // "Popup blocked · Allow once" pill on the tab that tried to open it.
    fun showBlockedOpenNotice(sourceTabId: String, rawUrl: String, kind: BlockedOpenKind) {
        adBlockEngine.incrementBlockedPopups()
        // Settings > Appearance can turn the pill off: the block is then only counted.
        if (!UserPreferencesManager.browserAllowOncePrompt.value) return
        val url = rawUrl.trim().takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }.orEmpty()
        val now = SystemClock.elapsedRealtime()
        val previous = blockedOpenNotice
        if (previous != null && previous.tabId == sourceTabId && previous.url == url && now - previous.shownAtMs < 1_500L) {
            return
        }
        blockedOpenNotice = BlockedOpenNotice(
            id = blockedOpenNoticeSeq.incrementAndGet(),
            tabId = sourceTabId,
            url = url,
            kind = kind,
            shownAtMs = now
        )
    }

    // A popup or ad check refused this tab's first page: close the empty tab, back to its opener.
    fun discardBlankChildTab(tabId: String) {
        if (tabManager.tabs.value.size <= 1) return
        clearChildTabMetadata(tabId)
        savedWebViewBundles.remove(tabId)
        destroyWebViewSafely(webViewPool.remove(tabId))
        tabManager.closeTab(tabId)
    }

    // data: and blob: downloads
    fun showWebSavePrompt(prompt: WebSavePrompt) {
        webSavePrompt?.onCancel?.invoke()
        webSavePrompt = prompt
    }

    fun webSaveErrorText(error: Throwable?, fileName: String): String =
        if (error?.message?.contains("storage space", ignoreCase = true) == true) {
            tr("Not enough free space to save {0}", fileName)
        } else {
            tr("Couldn't save {0}", fileName)
        }

    // Moves a finished temporary file into the download folder and the downloads list.
    fun importSavedWebFile(staged: File, fileName: String, mimeType: String, sourceLabel: String, pageUrl: String) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    Result.success(
                        DownloadManagerCore.importCompletedWebFile(context, staged, fileName, mimeType, sourceLabel, pageUrl)
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                } finally {
                    if (staged.exists()) staged.delete()
                }
            }
            result.onSuccess { task ->
                Toast.makeText(context, tr("Saved {0}", task.title), Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, webSaveErrorText(err, fileName), Toast.LENGTH_LONG).show()
            }
        }
    }

    // A data: link carries the file itself: decode it here after the user agrees.
    fun saveDataDownload(runner: WebView, url: String, contentDispositionName: String?, pageUrl: String) {
        val parsed = DataUriParser.parse(url)
        if (parsed == null) {
            Toast.makeText(context, tr("This download link is invalid"), Toast.LENGTH_SHORT).show()
            return
        }
        val key = if (url.length > 200) url.take(200) + "|" + url.length else url
        runner.evaluateJavascript(
            "(window.__opdDownloadNameFor ? window.__opdDownloadNameFor(${JSONObject.quote(key)}) : '')"
        ) { raw ->
            val fileName = WebFileNames.chooseName(
                decodeJsStringResult(raw),
                contentDispositionName,
                parsed.suggestedName,
                mimeType = parsed.mimeType
            )
            showWebSavePrompt(
                WebSavePrompt(
                    fileName = fileName,
                    sizeBytes = parsed.estimatedSize,
                    sourceHost = parseHostName(pageUrl),
                    onSave = {
                        scope.launch {
                            val staged = webFileSaver.newStagingFile()
                            val written = withContext(Dispatchers.IO) {
                                runCatching {
                                    if (!webFileSaver.hasSpaceFor(parsed.estimatedSize)) {
                                        throw IOException("Not enough storage space available")
                                    }
                                    staged.outputStream().buffered().use { parsed.decodeTo(it) }
                                }
                            }
                            written.onSuccess {
                                importSavedWebFile(staged, fileName, parsed.mimeType, "data:${parsed.mimeType}", pageUrl)
                            }.onFailure { err ->
                                staged.delete()
                                Toast.makeText(context, webSaveErrorText(err, fileName), Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onCancel = {}
                )
            )
        }
    }

    // A blob: link lives only inside the page: the page script reads it out in pieces (see blob_bridge.js).
    fun saveBlobDownload(runnerTabId: String, runner: WebView, url: String, contentDispositionName: String?, mimeHint: String?, pageUrl: String) {
        val session = webFileSaver.newBlobSession(runnerTabId, url, pageUrl, contentDispositionName, mimeHint)
        if (blobBridgeJs.isNotBlank()) runner.evaluateJavascript(blobBridgeJs, null)
        runner.evaluateJavascript(
            "(window.__opdBlobBegin ? window.__opdBlobBegin(${JSONObject.quote(session.token)}, ${JSONObject.quote(url)}) : false)"
        ) { raw ->
            if (raw?.trim() != "true" && webFileSaver.abort(session.token)) {
                Toast.makeText(context, tr("Couldn't save this file"), Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun promptBlobSave(session: WebFileSaver.BlobSession) {
        val token = session.token
        showWebSavePrompt(
            WebSavePrompt(
                fileName = session.fileName,
                sizeBytes = session.expectedSize,
                sourceHost = parseHostName(session.pageUrl),
                onSave = {
                    val wv = webViewPool[session.tabId]
                    val started = wv != null && runCatching { webFileSaver.startReceiving(token) }
                        .onFailure { err ->
                            Toast.makeText(context, webSaveErrorText(err, session.fileName), Toast.LENGTH_LONG).show()
                        }.isSuccess
                    if (started) {
                        wv?.evaluateJavascript(
                            "window.__opdBlobPull && window.__opdBlobPull(${JSONObject.quote(token)}, ${WebFileSaver.CHUNK_BYTES})",
                            null
                        )
                        Toast.makeText(context, tr("Saving {0}…", session.fileName), Toast.LENGTH_SHORT).show()
                    } else if (wv == null && webFileSaver.abort(token)) {
                        Toast.makeText(context, tr("Couldn't save {0}", session.fileName), Toast.LENGTH_SHORT).show()
                    }
                },
                onCancel = {
                    webFileSaver.abort(token)
                    webViewPool[session.tabId]?.evaluateJavascript(
                        "window.__opdBlobCancel && window.__opdBlobCancel(${JSONObject.quote(token)})",
                        null
                    )
                }
            )
        )
    }

    // Site permissions and links to other apps
    fun noteSitePermissionUnavailable(host: String, what: String) {
        if (!sitePermissionNotices.add("$host|$what")) return
        Toast.makeText(
            context,
            tr("{0} asked to use your {1}. Getter can't share it, so the request was declined.", host.ifBlank { tr("This site") }, what),
            Toast.LENGTH_LONG
        ).show()
    }

    // Asks Android for [permissions] if they're declared but not granted yet; reports whether all are granted.
    fun withOsPermissions(permissions: List<String>, onResult: (Boolean) -> Unit) {
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            onResult(true)
            return
        }
        pendingOsPermissionResult.getAndSet(onResult)?.invoke(false)
        runCatching { osPermissionLauncher.launch(missing.toTypedArray()) }.onFailure {
            pendingOsPermissionResult.getAndSet(null)?.invoke(false)
        }
    }

    fun handleSitePermissionRequest(request: PermissionRequest) {
        val host = parseHostName(request.origin?.toString().orEmpty())
        val alwaysGranted = mutableListOf<String>()
        val askUser = mutableListOf<String>()
        val osPermissions = mutableListOf<String>()
        val labels = mutableListOf<String>()
        request.resources.orEmpty().forEach { resource ->
            when (resource) {
                // DRM playback (Widevine) needs no Android permission: allow it, as other browsers do.
                PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID -> alwaysGranted += resource
                PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                    if (isPermissionDeclared(context, Manifest.permission.CAMERA)) {
                        askUser += resource
                        osPermissions += Manifest.permission.CAMERA
                        labels += tr("camera")
                    } else {
                        noteSitePermissionUnavailable(host, tr("camera"))
                    }
                PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                    if (isPermissionDeclared(context, Manifest.permission.RECORD_AUDIO)) {
                        askUser += resource
                        osPermissions += Manifest.permission.RECORD_AUDIO
                        labels += tr("microphone")
                    } else {
                        noteSitePermissionUnavailable(host, tr("microphone"))
                    }
                else -> Unit
            }
        }
        fun grantOnly(resources: List<String>) {
            runCatching {
                if (resources.isEmpty()) request.deny() else request.grant(resources.toTypedArray())
            }
        }
        if (askUser.isEmpty()) {
            grantOnly(alwaysGranted)
            return
        }
        sitePermissionPrompt = SitePermissionPrompt(
            host = host,
            what = labels.joinToString(tr(" and ")),
            onAllow = {
                withOsPermissions(osPermissions) { granted ->
                    grantOnly(if (granted) alwaysGranted + askUser else alwaysGranted)
                }
            },
            onDeny = { grantOnly(alwaysGranted) }
        )
    }

    fun handleGeolocationRequest(origin: String?, callback: GeolocationPermissions.Callback) {
        val host = parseHostName(origin.orEmpty())
        val osPermissions = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .filter { isPermissionDeclared(context, it) }
        if (osPermissions.isEmpty()) {
            callback.invoke(origin, false, false)
            noteSitePermissionUnavailable(host, tr("location"))
            return
        }
        sitePermissionPrompt = SitePermissionPrompt(
            host = host,
            what = tr("location"),
            onAllow = { withOsPermissions(osPermissions) { granted -> callback.invoke(origin, granted, false) } },
            onDeny = { callback.invoke(origin, false, false) }
        )
    }

    // intent://, market: and app links (whatsapp:, tg:, …). Nothing opens another app without a tap and
    // a confirmation; Play Store and ad redirects are refused while the Shield is on.
    fun handleExternalAppLink(view: WebView?, tabId: String, targetUrl: String, pageUrl: String, hasGesture: Boolean) {
        val pageHost = parseHostName(pageUrl)
        val shieldOn = UserPreferencesManager.browserShieldEnabled.value &&
            !isHostWhitelisted(pageHost, UserPreferencesManager.browserWhitelistedHosts.value)
        val info = IntentUrlParser.parse(targetUrl)
        val isPlayStore = targetUrl.startsWith("market:", ignoreCase = true) || IntentUrlParser.isPlayStoreTarget(info)

        val fallback = IntentUrlParser.safeFallbackUrl(info)
        if (fallback != null) {
            val fallbackIsAd = shieldOn && if (isStrictPopupMode()) {
                adBlockEngine.shouldBlockRequest(fallback, pageUrl)
            } else {
                adBlockEngine.isAdNavigation(fallback, pageUrl)
            }
            if (!fallbackIsAd) {
                tabManager.updateTab(tabId) { it.copy(url = fallback) }
                view?.loadUrl(fallback)
                return
            }
        }
        if (shieldOn && (isPlayStore || !hasGesture)) {
            adBlockEngine.incrementBlockedCount()
            return
        }
        if (!hasGesture) return

        val intent = runCatching {
            if (info != null) Intent.parseUri(targetUrl, Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))
        }.getOrNull() ?: return
        // Only what a web link may start: a browsable activity, never a named component inside an app.
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.component = null
        intent.selector = null
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pm = context.packageManager
        val resolved = runCatching { pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
        val resolvedPackage = resolved?.activityInfo?.packageName
        if (resolvedPackage == context.packageName) return
        val appLabel = resolved?.takeIf { resolvedPackage != "android" }?.loadLabel(pm)?.toString()
            ?: intent.`package`?.let { pkg ->
                runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
            }
        externalAppPrompt = ExternalAppPrompt(appLabel = appLabel, intent = intent, sourceHost = pageHost)
    }

    LaunchedEffect(isGrabbing) {
        // A tab that is closed during the scan never answers.
        if (isGrabbing) {
            delay(15_000L)
            isGrabbing = false
        }
    }

    LaunchedEffect(webFileSaver) {
        withContext(Dispatchers.IO) { runCatching { webFileSaver.deleteStaleStagingFiles() } }
        while (true) {
            delay(10_000L)
            webFileSaver.abortIdle().firstOrNull()?.let { stalled ->
                Toast.makeText(context, tr("Couldn't save {0}", stalled.fileName), Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Judges a page load inside a popup tab that has not finished its first page yet. Safe on any thread.
    fun evaluatePopupGuard(tabId: String, url: String, isRedirect: Boolean): Pair<GuardVerdict, PopupGuard?> {
        val guard = popupGuards[tabId] ?: return GuardVerdict.ALLOW to null
        val trimmed = url.trim()
        if (trimmed.startsWith("javascript:", ignoreCase = true)) return GuardVerdict.BLOCK_SILENT to guard
        if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
            return GuardVerdict.ALLOW to guard
        }
        if (!UserPreferencesManager.browserShieldEnabled.value ||
            isHostWhitelisted(guard.parentHost, UserPreferencesManager.browserWhitelistedHosts.value) ||
            isAllowOnceActive(tabId) ||
            isPopupAllowanceActiveFor(guard.parentTabId)
        ) {
            return GuardVerdict.ALLOW to guard
        }
        val host = parseHostName(trimmed)
        if (adBlockEngine.isAdNavigation(trimmed, guard.parentUrl)) {
            // A popup the page script vetted after a real tap that lands on an ad or tracker domain
            // (affiliate redirects, mostly): let the user overrule. Anything else is an ad popup.
            return (if (guard.jsApproved) GuardVerdict.BLOCK_OFFER else GuardVerdict.BLOCK_SILENT) to guard
        }
        if (!UserPreferencesManager.browserBlockScriptPopups.value || guard.parentTrusted) {
            return GuardVerdict.ALLOW to guard
        }
        val firstUrl = guard.firstUrl
        if (firstUrl == null) {
            popupGuards.computeIfPresent(tabId) { _, g -> if (g.firstUrl == null) g.copy(firstUrl = trimmed) else g }
        }
        val isFirstPage = firstUrl == null || firstUrl == trimmed
        if (isFirstPage && !isRedirect && !guard.jsApproved && guard.expectedHost.isNotEmpty() && host.isNotEmpty()) {
            // The tapped link said one site, the popup went to an unrelated one: a hijacked click.
            val related = adBlockEngine.isSameSiteDomain(guard.expectedHost, host) ||
                adBlockEngine.isSameSiteDomain(guard.parentHost, host) ||
                UserPreferencesManager.isHostTrustedForPopups(host)
            if (!related) return GuardVerdict.BLOCK_OFFER to guard
        }
        // Redirect hops (download mirrors, CDNs, sign-in providers) are fine unless they are ads.
        return GuardVerdict.ALLOW to guard
    }

    fun clearIncognitoWebStorage() {
        DecodedPlaylists.dropPrivate()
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
            Toast.makeText(context, tr("Please load a web page first to grab links"), Toast.LENGTH_SHORT).show()
            return
        }

        if (isGrabbing) return
        isGrabbing = true
        Toast.makeText(context, tr("Scanning page for links…"), Toast.LENGTH_SHORT).show()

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
                            var kind = a.hasAttribute('download') ? 'file' : 'link';
                            var title = dl || a.innerText || a.getAttribute('title') || a.getAttribute('aria-label') || '';
                            add(href, title, kind);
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

                            val fileName = grabbedFileName(itemTitle, itemUrl)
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
                                    extension = ext,
                                    isFile = itemKind == "file" || itemKind == "media" || leadsToFile(itemUrl)
                                )
                            )
                        }
                    } catch (_: Exception) {
                        val extracted = MdmFileUtils.extractAllHttpUrlsFromText(rawResult.orEmpty())
                        extracted.forEach { extractedUrl ->
                            if (seenUrls.add(extractedUrl)) {
                                val name = browserFileName(extractedUrl, null, null)
                                val cat = MdmFileUtils.classifyCategory(name, extractedUrl)
                                parsedItems.add(
                                    GrabbedLinkItem(
                                        url = extractedUrl,
                                        title = name,
                                        category = cat,
                                        extension = name.substringAfterLast('.', ""),
                                        isFile = leadsToFile(extractedUrl)
                                    )
                                )
                            }
                        }
                    }

                    scope.launch(Dispatchers.Main) {
                        if (parsedItems.isEmpty()) {
                            Toast.makeText(context, tr("No downloadable links found on this page"), Toast.LENGTH_SHORT).show()
                        } else {
                            grabbedLinks = parsedItems
                        }
                    }
                }
            }
        } catch (e: Exception) {
            isGrabbing = false
            Toast.makeText(context, tr("Error grabbing links: {0}", e.message), Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(shieldEnabled, blockScriptPopups, popupBlockMode, whitelistedHosts, trustedPopupHosts, activeTab.url) {
        adBlockEngine.isEnabled = shieldEnabled
        adBlockEngine.strictMode = popupBlockMode == PopupBlockMode.STRICT
        webViewPool.forEach { (tabId, wv) ->
            val tabUrl = tabManager.tabs.value.firstOrNull { it.id == tabId }?.url
                ?.takeIf { it.startsWith("http", true) }
                ?: childTabOrigins[tabId].orEmpty()
            val host = parseHostName(tabUrl)
            val hostWhitelisted = isHostWhitelisted(host, whitelistedHosts)
            val shouldRestrictPopups = shieldEnabled && blockScriptPopups && !hostWhitelisted
            wv.settings.javaScriptCanOpenWindowsAutomatically = !shouldRestrictPopups
            wv.evaluateJavascript(PROTECTION_SYNC_JS, null)
        }
    }

    val themeChoice by UserPreferencesManager.themeChoice.collectAsStateWithLifecycle()
    val isDarkTheme = themeChoice.active(isSystemInDarkTheme()).isDark
    LaunchedEffect(isDarkTheme) {
        // An open page only hears about the new theme when one of its settings changes. This one does nothing else.
        webViewPool.values.forEach { wv ->
            runCatching {
                val before = wv.settings.cursiveFontFamily
                wv.settings.cursiveFontFamily = "serif"
                wv.settings.cursiveFontFamily = before
            }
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
        // The loading bar belongs to the tab on screen. Without this, closing a tab mid-load leaves its
        // bar showing over the next tab, whose page has already finished and sends no more progress.
        val activeProgress = activeWv?.let { runCatching { it.progress }.getOrDefault(100) } ?: 100
        progress = activeProgress
        pageLoading = activeWv != null &&
            activeProgress < 100 &&
            !BrowserTab.isNewTabUrl(activeTab.url) &&
            !sslRefusedUrls.containsKey(activeTab.id)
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
    // Incognito screen privacy
    // No screenshots, screen recording or Recents preview while an Incognito tab (or the Incognito
    // side of the tab switcher) is on screen. Cleared when that ends or the browser is left.
    val secureWindow = isVisible && (
        activeTab.isIncognito ||
            (showTabSwitcher && switcherShowsIncognito && tabs.any { it.isIncognito })
        )
    DisposableEffect(secureWindow) {
        val window = context.findHostActivity()?.window
        if (secureWindow) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (secureWindow) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val liteHosts by UserPreferencesManager.browserLiteHosts.collectAsStateWithLifecycle()
    val isLiteHost = isHostWhitelisted(parseHostName(activeTab.url), liteHosts)
    val isPageHeld = activeTab.id in heldTabs && !BrowserTab.isNewTabUrl(activeTab.url)
    NotePageOnScreen(
        activeTab.id.takeIf { isVisible && !activeTab.isIncognito && !isPageHeld && !BrowserTab.isNewTabUrl(activeTab.url) }
    )

    // Sliding bars
    val chromeCollapseAllowed = isVisible &&
        !BrowserTab.isNewTabUrl(activeTab.url) &&
        !omniboxFocused &&
        !showFindBar &&
        !showTabSwitcher &&
        refreshTargetTask == null &&
        customFullscreenView == null &&
        !bars.isTypingInPage &&
        tabErrors[activeTab.id] == null &&
        !isPageHeld
    val chromeCollapseAllowedState = rememberUpdatedState(chromeCollapseAllowed)
    // Another tab, or a reason the bars must stay (typing, find bar, ...), brings them back.
    LaunchedEffect(activeTab.id, chromeCollapseAllowed) { bars.show() }
    LaunchedEffect(isVisible, omniboxFocused) { bars.usePage(isVisible && !omniboxFocused) }
    DisposableEffect(bars) {
        bars.page = { webViewPool[tabManager.activeTab.value.id] as? GetterWebView }
        onDispose {
            bars.page = { null }
            bars.show()
        }
    }

    // Address bar: live search suggestions
    LaunchedEffect(omniboxFocused, addressInput, activeTab.isIncognito, searchSuggestionsEnabled, searchEngine) {
        val query = addressInput.trim()
        val allowed = omniboxFocused && SearchSuggestions.shouldFetch(
            query = query,
            isIncognito = activeTab.isIncognito,
            enabled = searchSuggestionsEnabled,
            looksLikeUrl = isWebUrl(query)
        )
        if (!allowed) {
            remoteSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(SearchSuggestions.DEBOUNCE_MS)
        val results = withContext(Dispatchers.IO) { SearchSuggestions.fetch(searchEngine, query) }
        remoteSuggestions = results
    }
    LaunchedEffect(omniboxFocused) {
        clipboardHasUrl = omniboxFocused && clipboardLooksLikeUrl(context)
    }

    // Text size
    LaunchedEffect(textZoom) {
        webViewPool.values.forEach { wv -> runCatching { wv.settings.textZoom = textZoom } }
    }

    // Closing tabs with Undo
    // Forgets the tab waiting for "Undo": its saved page state and preview are no longer needed.
    fun finalizePendingUndo() {
        closedTabUndo?.let { snap ->
            savedWebViewBundles.remove(snap.tab.id)
            tabThumbnails.remove(snap.tab.id)
        }
        closedTabUndo = null
    }

    // Closes a tab from the tab switcher. Normal tabs keep their page state for a few seconds so
    // "Undo" can bring them back; Incognito tabs are gone at once.
    fun closeTabWithUndo(tabId: String) {
        val closing = tabManager.tabs.value.firstOrNull { it.id == tabId } ?: return
        finalizePendingUndo()
        clearChildTabMetadata(tabId)
        tabErrors.remove(tabId)
        val closingView = webViewPool.remove(tabId)
        if (!closing.isIncognito && closingView != null && !BrowserTab.isNewTabUrl(closing.url)) {
            val state = Bundle()
            runCatching { closingView.saveState(state) }
            if (!state.isEmpty) savedWebViewBundles[tabId] = state
        } else if (closing.isIncognito) {
            savedWebViewBundles.remove(tabId)
        }
        destroyWebViewSafely(closingView)
        val snapshot = tabManager.closeTabForUndo(tabId)
        if (closing.isIncognito) {
            tabThumbnails.remove(tabId)
            if (!tabManager.hasAnyIncognitoTabs()) clearIncognitoWebStorage()
        } else if (snapshot != null) {
            closedTabUndo = snapshot
        }
    }

    fun undoCloseTab() {
        val snapshot = closedTabUndo ?: return
        closedTabUndo = null
        if (!tabManager.restoreClosedTab(snapshot)) {
            savedWebViewBundles.remove(snapshot.tab.id)
            tabThumbnails.remove(snapshot.tab.id)
        }
    }

    fun closeAllIncognitoTabs() {
        tabManager.tabs.value.filter { it.isIncognito }.forEach { incTab ->
            clearChildTabMetadata(incTab.id)
            savedWebViewBundles.remove(incTab.id)
            tabErrors.remove(incTab.id)
            tabThumbnails.remove(incTab.id)
            destroyWebViewSafely(webViewPool.remove(incTab.id))
        }
        clearIncognitoWebStorage()
        tabManager.closeIncognitoTabs()
    }

    LaunchedEffect(closedTabUndo) {
        val pending = closedTabUndo ?: return@LaunchedEffect
        delay(UNDO_CLOSE_WINDOW_MS)
        if (closedTabUndo === pending) finalizePendingUndo()
    }

    // Keeps previews only for open tabs (and the one Undo may still restore).
    LaunchedEffect(tabs, closedTabUndo) {
        val keep = tabs.mapTo(HashSet()) { it.id }
        closedTabUndo?.let { keep.add(it.tab.id) }
        tabThumbnails.keys.retainAll(keep)
        PageCrashGuard.keepOnly(keep)
    }

    fun captureThumbnail(tabId: String, view: View?) {
        val tab = tabManager.tabs.value.firstOrNull { it.id == tabId } ?: return
        if (view == null || BrowserTab.isNewTabUrl(tab.url) || tabErrors[tabId] != null) return
        captureViewThumbnail(view)?.let { tabThumbnails[tabId] = it }
    }

    fun openTabSwitcher() {
        captureThumbnail(activeTab.id, webViewPool[activeTab.id])
        switcherShowsIncognito = activeTab.isIncognito
        showTabSwitcher = true
    }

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

        val newWebView = GetterWebView(context).apply {
            if (tab.isIncognito && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                runCatching { WebViewCompat.setProfile(this, INCOGNITO_WEBVIEW_PROFILE) }
            }
            watchBackgroundRequests(this, tabManager, tab.isIncognito)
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

            // The page itself (not an inner scroller such as a map) was pulled past its top edge.
            onTopOverscroll = { topOverscrollAtMs[tab.id] = SystemClock.uptimeMillis() }

            // Scrolling down slides the bars away, scrolling up (or reaching the top) brings them back.
            setOnScrollChangeListener { v, _, newScrollY, _, oldScrollY ->
                if (tabManager.activeTab.value.id != tab.id || !chromeCollapseAllowedState.value) {
                    return@setOnScrollChangeListener
                }
                bars.onScroll(newScrollY - oldScrollY, atTop = !v.canScrollVertically(-1), roomBelow = (v as GetterWebView).roomBelow)
            }

            // Pull-to-refresh. Only watches touches (never consumes them), and only arms when the page is
            // at its very top, the drag is clearly vertical, and the page reports being pulled past its
            // top: pages that use the drag themselves (maps, carousels, inner lists) never trigger it.
            val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
            setOnTouchListener(object : View.OnTouchListener {
                private var downX = 0f
                private var downY = 0f
                private var downAtMs = 0L
                private var topAtDown = false
                private var pulling = false

                private fun stopPull() {
                    if (pulling) pullDistancePx = 0f
                    pulling = false
                }

                private fun pullAllowed(): Boolean {
                    val current = tabManager.activeTab.value
                    return latestIsVisible &&
                        current.id == tab.id &&
                        !BrowserTab.isNewTabUrl(current.url) &&
                        customFullscreenView == null &&
                        !showTabSwitcher &&
                        tabErrors[tab.id] == null
                }

                // Only watches the gesture and returns false, so the WebView still handles clicks itself.
                @SuppressLint("ClickableViewAccessibility")
                override fun onTouch(v: View, event: MotionEvent): Boolean {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> bars.onFingerDown()
                        MotionEvent.ACTION_POINTER_DOWN -> bars.onSecondFinger()
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> bars.onFingerUp()
                    }
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = event.x
                            downY = event.y
                            downAtMs = SystemClock.uptimeMillis()
                            topAtDown = v.scrollY == 0 && !v.canScrollVertically(-1)
                            pulling = false
                        }
                        MotionEvent.ACTION_POINTER_DOWN -> {
                            topAtDown = false
                            stopPull()
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dx = event.x - downX
                            val dy = event.y - downY
                            if (!pulling) {
                                val pageOverscrolled = (topOverscrollAtMs[tab.id] ?: 0L) >= downAtMs
                                if (topAtDown && pageOverscrolled && event.pointerCount == 1 &&
                                    dy > touchSlop && dy > abs(dx) * 2f && v.scrollY == 0 && pullAllowed()
                                ) {
                                    pulling = true
                                }
                            }
                            if (pulling) {
                                if (v.scrollY > 0 || abs(dx) > dy) {
                                    topAtDown = false
                                    stopPull()
                                } else {
                                    pullDistancePx = ((dy - touchSlop) * 0.5f).coerceIn(0f, pullMaxPx)
                                }
                            }
                        }
                        MotionEvent.ACTION_UP -> {
                            val release = pulling && pullDistancePx >= pullTriggerPx && pullAllowed()
                            stopPull()
                            if (release) {
                                v.performHapticFeedback(
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) android.view.HapticFeedbackConstants.CONFIRM
                                    else android.view.HapticFeedbackConstants.VIRTUAL_KEY
                                )
                                (v as? WebView)?.reload()
                            }
                        }
                        MotionEvent.ACTION_CANCEL -> stopPull()
                    }
                    return false
                }
            })

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                setWebSqlEnabled(!tab.isIncognito)
                allowFileAccess = false
                allowContentAccess = true
                defaultTextEncodingName = "utf-8"
                layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
                loadsImagesAutomatically = true
                blockNetworkImage = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                // Videos start on a tap, not on their own: autoplay uses up mobile data.
                mediaPlaybackRequiresUserGesture = true
                useWideViewPort = true
                loadWithOverviewMode = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
                setSupportMultipleWindows(true)
                this.textZoom = UserPreferencesManager.browserTextZoom.value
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
                    fun graphicsMode(pageUrl: String?): String = when {
                        isHostWhitelisted(resolveTabHost(pageUrl), UserPreferencesManager.browserLiteHosts.value) -> "lite"
                        GraphicsDriver.crashesOnBigPaintings -> "careful"
                        else -> ""
                    }

                    // Iframes pass a blank address: the tab's own page decides.
                    @JavascriptInterface
                    fun isCosmeticFilterActive(pageUrl: String?): Boolean {
                        val topUrl = pageUrl?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) }
                            ?: tabManager.tabs.value.firstOrNull { it.id == tab.id }?.url
                        return ShieldHostRules.isCosmeticFilterActive(
                            UserPreferencesManager.browserShieldEnabled.value,
                            topUrl,
                            UserPreferencesManager.browserWhitelistedHosts.value
                        )
                    }

                    @JavascriptInterface
                    fun isStrictPopupMode(pageUrl: String?): Boolean {
                        return UserPreferencesManager.browserPopupBlockMode.value == PopupBlockMode.STRICT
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
                        return if (UserPreferencesManager.browserPopupBlockMode.value == PopupBlockMode.STRICT) {
                            adBlockEngine.shouldBlockRequest(candidate, pageUrl.orEmpty())
                        } else {
                            adBlockEngine.isAdNavigation(candidate, pageUrl.orEmpty())
                        }
                    }

                    @JavascriptInterface
                    fun reportBlockedPopup(token: String?) {
                        if (!BridgeToken.matches(bridgeToken, token)) return
                        adBlockEngine.incrementBlockedPopups()
                    }

                    @JavascriptInterface
                    fun reportUserPopupBlocked(token: String?, rawUrl: String?, kind: String?) {
                        if (!BridgeToken.matches(bridgeToken, token)) return
                        val blockedKind = if (kind == "navigation") BlockedOpenKind.NAVIGATION else BlockedOpenKind.POPUP
                        val blockedUrl = rawUrl?.trim().orEmpty()
                        scope.launch(Dispatchers.Main) {
                            showBlockedOpenNotice(tab.id, blockedUrl, blockedKind)
                        }
                    }

                    @JavascriptInterface
                    fun notePopupApproved(token: String?, rawUrl: String?) {
                        // Without the token any page could approve its own popups and get past the blocker.
                        if (!BridgeToken.matches(bridgeToken, token)) return
                        popupApprovals[tab.id] = PopupApproval(
                            url = rawUrl?.trim().orEmpty(),
                            atMs = SystemClock.elapsedRealtime()
                        )
                    }

                    @JavascriptInterface
                    fun isPopupAllowanceActive(pageUrl: String?): Boolean {
                        return isPopupAllowanceActiveFor(tab.id)
                    }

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
                    fun onExtensionMessage(token: String?, rawJson: String?): String {
                        // Only our shim (which checks for a real tap) may hand over links.
                        if (!BridgeToken.matches(bridgeToken, token)) return """{"taken": false}"""
                        if (rawJson != null) {
                            try {
                                val json = JSONObject(rawJson)
                                val type = json.optString("type")
                                if (type == "link") {
                                    val linkUrl = json.optString("url")
                                    val linkName = json.optString("name")
                                    // A page about a file isn't the file: let the browser open it.
                                    if (linkName.isBlank() && MdmFileUtils.isFilePageUrl(linkUrl)) {
                                        return """{"taken": false}"""
                                    }
                                    if (linkUrl.isNotBlank() && !acceptLinkCapture(linkUrl)) {
                                        return """{"taken": false}"""
                                    }
                                    if (linkUrl.isNotBlank()) {
                                        scope.launch(Dispatchers.Main) {
                                            val liveTab = tabManager.tabs.value.firstOrNull { it.id == tab.id }
                                            val cookieStr = tabCookieManager.getCookie(linkUrl).orEmpty()
                                            val ua = if (liveTab?.desktopMode == true) desktopUa else defaultMobileUa
                                            val mime = MdmFileUtils.guessMimeTypeFromUrl(linkUrl)
                                            val fileName = if (linkName.isNotBlank()) linkName else browserFileName(linkUrl, null, mime)
                                            val originReferer = this@apply.url?.takeIf { it.startsWith("http", true) }
                                                ?: liveTab?.url?.takeIf { it.startsWith("http", true) }
                                                ?: childTabOrigins[tab.id].orEmpty()
                                            onStartDownload(BrowserDownload(linkUrl, fileName, cookieStr, ua, originReferer, tab.isIncognito))
                                        }
                                        return """{"taken": true}"""
                                    }
                                }
                            } catch (_: Exception) {
                            }
                        }
                        return """{"ok": true, "on": true}"""
                    }

                    @JavascriptInterface
                    fun onBlobMeta(token: String?, size: Double, type: String?, name: String?) {
                        val session = webFileSaver.onMeta(token, tab.id, size.toLong(), type.orEmpty(), name.orEmpty()) ?: return
                        scope.launch(Dispatchers.Main) { promptBlobSave(session) }
                    }

                    @JavascriptInterface
                    fun onBlobChunk(token: String?, index: Int, data: String?): Boolean =
                        webFileSaver.onChunk(token, tab.id, index, data)

                    @JavascriptInterface
                    fun onBlobDone(token: String?, count: Int) {
                        val finished = webFileSaver.finish(token, tab.id)
                        scope.launch(Dispatchers.Main) {
                            if (finished == null) {
                                Toast.makeText(context, tr("Couldn't save this file"), Toast.LENGTH_SHORT).show()
                            } else {
                                importSavedWebFile(
                                    finished.file,
                                    finished.session.fileName,
                                    finished.session.mimeType,
                                    finished.session.sourceUrl,
                                    finished.session.pageUrl
                                )
                            }
                        }
                    }

                    @JavascriptInterface
                    fun onBlobError(token: String?, message: String?) {
                        if (webFileSaver.abort(token, tab.id)) {
                            scope.launch(Dispatchers.Main) {
                                Toast.makeText(context, tr("Couldn't save this file"), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    @JavascriptInterface
                    fun onMediaFound(token: String?, rawJson: String?) {
                        // Without the token a page could plant a fake playlist for another site's address.
                        if (!BridgeToken.matches(bridgeToken, token)) return
                        if (rawJson.isNullOrBlank() || !MediaPreferences.snifferEnabled.value) return
                        val liveTab = tabManager.tabs.value.firstOrNull { it.id == tab.id } ?: return
                        val pageUrl = liveTab.url.takeIf { it.startsWith("http", true) } ?: return
                        MediaSniffer.onScriptReport(tab.id, rawJson, pageUrl, liveTab.title, incognito = liveTab.isIncognito)
                    }

                },
                "OPDHost"
            )

            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                try {
                    if (pageGraphicsJs.isNotBlank()) {
                        WebViewCompat.addDocumentStartJavaScript(this, pageGraphicsJs, setOf("*"))
                    }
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
                    if (blobBridgeJs.isNotBlank()) {
                        WebViewCompat.addDocumentStartJavaScript(this, blobBridgeJs, setOf("*"))
                    }
                    if (cosmeticFilterJs.isNotBlank()) {
                        WebViewCompat.addDocumentStartJavaScript(this, cosmeticFilterJs, setOf("*"))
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
                    if (request?.isForMainFrame != false) {
                        pendingMainFrameUrls[tab.id] = targetUrl
                    }
                    if (IntentUrlParser.isIntentUrl(targetUrl) || targetUrl.startsWith("market:", ignoreCase = true)) {
                        val linkPageUrl = view?.url?.takeIf { it.startsWith("http", true) }
                            ?: tabManager.tabs.value.firstOrNull { it.id == tab.id }?.url?.takeIf { it.startsWith("http", true) }
                            ?: childTabOrigins[tab.id].orEmpty()
                        handleExternalAppLink(view, tab.id, targetUrl, linkPageUrl, request?.hasGesture() == true)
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

                    if (isExternalAppScheme(targetUrl)) {
                        handleExternalAppLink(view, tab.id, targetUrl, pageOriginUrl, request?.hasGesture() == true)
                        return true
                    }

                    val shieldActiveForPage = UserPreferencesManager.browserShieldEnabled.value &&
                        !isHostWhitelisted(pageHost, UserPreferencesManager.browserWhitelistedHosts.value)

                    val isBlankView = rawViewUrl.isBlank() || rawViewUrl == "about:blank"
                    val isMainFrame = request?.isForMainFrame != false
                    val isRedirect = request?.isRedirect == true

                    if (isStrictPopupMode()) {
                        // Strict: the older checks. Any navigation the ad rules match is refused, and a popup
                        // from an untrusted site may not bounce to an unrelated, untrusted site.
                        if (shieldActiveForPage && !isAllowOnceActive(tab.id)) {
                            val targetHost = parseHostName(targetUrl)
                            val strictGuard = popupGuards[tab.id]?.takeIf { !it.parentTrusted }
                            val isCrossSiteRedirectBounce = strictGuard != null &&
                                (isRedirect || isBlankView) &&
                                targetHost.isNotEmpty() &&
                                !UserPreferencesManager.isHostTrustedForPopups(targetHost) &&
                                (strictGuard.expectedHost.isBlank() ||
                                    !adBlockEngine.isSameSiteDomain(strictGuard.expectedHost, targetHost))
                            val isAdRedirect = adBlockEngine.shouldBlockRequest(targetUrl, pageOriginUrl)
                            if (isCrossSiteRedirectBounce || isAdRedirect) {
                                when {
                                    isCrossSiteRedirectBounce ->
                                        showBlockedOpenNotice(strictGuard!!.parentTabId, targetUrl, BlockedOpenKind.POPUP)
                                    isMainFrame && !isBlankView && request?.hasGesture() == true ->
                                        showBlockedOpenNotice(tab.id, targetUrl, BlockedOpenKind.NAVIGATION)
                                    else -> adBlockEngine.incrementBlockedCount()
                                }
                                if (isBlankView) discardBlankChildTab(tab.id)
                                return true
                            }
                        }
                    } else if (isMainFrame && popupGuards.containsKey(tab.id)) {
                        // A popup tab still on its first page: only ads and hijacked clicks are refused.
                        val (verdict, guard) = evaluatePopupGuard(tab.id, targetUrl, isRedirect)
                        if (verdict != GuardVerdict.ALLOW) {
                            if (verdict == GuardVerdict.BLOCK_OFFER && guard != null) {
                                showBlockedOpenNotice(guard.parentTabId, targetUrl, BlockedOpenKind.POPUP)
                            } else {
                                adBlockEngine.incrementBlockedPopups()
                            }
                            if (isBlankView) discardBlankChildTab(tab.id)
                            return true
                        }
                    } else if (shieldActiveForPage && isMainFrame && !isAllowOnceActive(tab.id)) {
                        if (adBlockEngine.isAdNavigation(targetUrl, pageOriginUrl)) {
                            if (request?.hasGesture() == true) {
                                // The user tapped a link to an ad or tracker domain: refuse, but let them overrule.
                                showBlockedOpenNotice(tab.id, targetUrl, BlockedOpenKind.NAVIGATION)
                            } else {
                                adBlockEngine.incrementBlockedCount()
                            }
                            if (isBlankView) discardBlankChildTab(tab.id)
                            return true
                        }
                        // A tap that just opened a popup and now also sends this page to another site: tab-under.
                        val (popupOpenedAt, popupHost) = lastPopupOpened[tab.id] ?: (0L to "")
                        val targetHost = parseHostName(targetUrl)
                        if (!isRedirect &&
                            UserPreferencesManager.browserBlockScriptPopups.value &&
                            SystemClock.elapsedRealtime() - popupOpenedAt <= TAB_UNDER_WINDOW_MS &&
                            pageHost.isNotEmpty() && targetHost.isNotEmpty() &&
                            !adBlockEngine.isSameSiteDomain(pageHost, targetHost) &&
                            !UserPreferencesManager.isHostTrustedForPopups(pageHost) &&
                            !UserPreferencesManager.isHostTrustedForPopups(targetHost) &&
                            // A page that opens a link in a new tab and loads the same place here is fine.
                            !(popupHost.isNotEmpty() && adBlockEngine.isSameSiteDomain(popupHost, targetHost))
                        ) {
                            lastPopupOpened.remove(tab.id)
                            showBlockedOpenNotice(tab.id, targetUrl, BlockedOpenKind.NAVIGATION)
                            return true
                        }
                    } else if (shieldActiveForPage && !isMainFrame) {
                        if (adBlockEngine.shouldBlockRequest(targetUrl, pageOriginUrl)) {
                            adBlockEngine.incrementBlockedCount()
                            return true
                        }
                    }

                    if (MdmFileUtils.isDirectDownloadableUrl(targetUrl)) {
                        val mime = guessMimeFromUrl(targetUrl)
                        val fileName = browserFileName(targetUrl, null, mime)
                        val cookieStr = tabCookieManager.getCookie(targetUrl).orEmpty()
                        val ua = view?.settings?.userAgentString ?: defaultMobileUa
                        onStartDownload(BrowserDownload(targetUrl, fileName, cookieStr, ua, pageOriginUrl, tab.isIncognito))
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
                        if (isStrictPopupMode()) {
                            val strictGuard = popupGuards[tab.id]?.takeIf { !it.parentTrusted }
                            if (shieldActiveForPage && strictGuard != null && !isAllowOnceActive(tab.id)) {
                                val reqHost = parseHostName(reqUrl)
                                val crossSiteBounce = reqHost.isNotEmpty() &&
                                    !UserPreferencesManager.isHostTrustedForPopups(reqHost) &&
                                    (strictGuard.expectedHost.isBlank() ||
                                        !adBlockEngine.isSameSiteDomain(strictGuard.expectedHost, reqHost))
                                if (crossSiteBounce || adBlockEngine.shouldBlockRequest(reqUrl, pageOriginUrl)) {
                                    scope.launch(Dispatchers.Main) {
                                        showBlockedOpenNotice(strictGuard.parentTabId, reqUrl, BlockedOpenKind.POPUP)
                                        discardBlankChildTab(tab.id)
                                    }
                                    return emptyOkResponse()
                                }
                            }
                            return super.shouldInterceptRequest(view, request)
                        }
                        if (popupGuards.containsKey(tab.id)) {
                            // Same judgement as shouldOverrideUrlLoading, for loads that skip it (a popup's
                            // first page). An about:blank popup with no known destination is not refused
                            // for that alone: what it actually loads decides.
                            val (verdict, guard) = evaluatePopupGuard(tab.id, reqUrl, isRedirect = false)
                            if (verdict != GuardVerdict.ALLOW) {
                                scope.launch(Dispatchers.Main) {
                                    if (verdict == GuardVerdict.BLOCK_OFFER && guard != null) {
                                        showBlockedOpenNotice(guard.parentTabId, reqUrl, BlockedOpenKind.POPUP)
                                    } else {
                                        adBlockEngine.incrementBlockedPopups()
                                    }
                                    discardBlankChildTab(tab.id)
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
                    sslRefusedUrls.remove(tab.id)
                    if (BrowserTab.isNewTabUrl(safeUrl) || safeUrl.equals("about:blank", ignoreCase = true)) {
                        return
                    }
                    tabErrors.remove(tab.id)
                    if (tabManager.activeTab.value.id == tab.id) bars.show(isNewPage = true)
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
                        view?.evaluateJavascript(PROTECTION_SYNC_JS, null)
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
                    if (cosmeticFilterJs.isNotBlank()) {
                        view?.evaluateJavascript(cosmeticFilterJs, null)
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
                    val refusedUrl = sslRefusedUrls[tab.id]
                    if (refusedUrl != null && safeUrl == refusedUrl) {
                        // The end of the navigation refused at the certificate warning; the old page is still shown.
                        if (tabManager.activeTab.value.id == tab.id) {
                            pageLoading = false
                            progress = 100
                        }
                        return
                    }
                    if (BrowserTab.isNewTabUrl(safeUrl) || safeUrl.equals("about:blank", ignoreCase = true)) {
                        if (tabManager.activeTab.value.id == tab.id) {
                            pageLoading = false
                        }
                        return
                    }
                    val pageTitle = view?.title?.takeIf { it.isNotBlank() } ?: safeUrl
                    val pageHost = parseHostName(safeUrl)
                    if (safeUrl.startsWith("http", ignoreCase = true)) {
                        // The popup reached a real page: from here on it is an ordinary tab.
                        popupGuards.remove(tab.id)
                    }
                    httpAuthAttempts.remove(tab.id)
                    pendingMainFrameUrls.remove(tab.id)
                    if (tabManager.activeTab.value.id == tab.id && chromeCollapseAllowedState.value) bars.onPageLoaded()
                    val shieldActiveForPage = UserPreferencesManager.browserShieldEnabled.value &&
                        !isHostWhitelisted(pageHost, UserPreferencesManager.browserWhitelistedHosts.value)
                    if (shieldActiveForPage) {
                        view?.evaluateJavascript(ublockDefuserJs, null)
                    } else {
                        view?.evaluateJavascript(PROTECTION_SYNC_JS, null)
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
                    if (cosmeticFilterJs.isNotBlank()) {
                        view?.evaluateJavascript(cosmeticFilterJs, null)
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
                                ?: tr("Unable to connect to page")
                            if (!desc.contains("ERR_ABORTED", ignoreCase = true)) {
                                tabErrors[tab.id] = mapFriendlyWebError(desc, UserPreferencesManager.nerdModeEnabled.value)
                            }
                        }
                    }
                }

                override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                    if (handler == null) return
                    val errorHost = parseHostName(error?.url.orEmpty())
                    val pageHosts = setOf(
                        parseHostName(pendingMainFrameUrls[tab.id].orEmpty()),
                        parseHostName(tabManager.tabs.value.firstOrNull { it.id == tab.id }?.url.orEmpty()),
                        parseHostName(view?.url.orEmpty())
                    )
                    // Only the page itself gets a warning; a bad certificate in an ad or tracker frame is just refused.
                    val isPageLevel = errorHost.isNotEmpty() && errorHost in pageHosts
                    if (!isPageLevel || tabManager.activeTab.value.id != tab.id || sslErrorPrompt != null) {
                        handler.cancel()
                        return
                    }
                    sslErrorPrompt = SslErrorPrompt(
                        tabId = tab.id,
                        url = error?.url.orEmpty(),
                        host = errorHost,
                        reason = sslErrorReason(error),
                        handler = handler
                    )
                }

                override fun onReceivedHttpAuthRequest(
                    view: WebView?,
                    handler: HttpAuthHandler?,
                    host: String?,
                    realm: String?
                ) {
                    if (handler == null) return
                    if (BrowserDnsProxy.answerAuthRequest(handler, host, realm)) return
                    val authHost = host.orEmpty()
                    // Android only names the host. The rest of the address comes from the page, when that has the same host.
                    val site = sequenceOf(pendingMainFrameUrls[tab.id], view?.url)
                        .firstOrNull { it != null && Uri.parse(it).host.equals(authHost, ignoreCase = true) }
                        ?.let(SiteLogins::siteOf)
                    val wasRefused = httpAuthAttempts[tab.id] == authHost
                    // A private tab doesn't tell a site who you are by itself.
                    val known = if (site == null || wasRefused || tab.isIncognito) null else SiteLogins.find(site)
                    if (known != null) {
                        httpAuthAttempts[tab.id] = authHost
                        handler.proceed(known.user, known.password)
                        return
                    }
                    if (httpAuthPrompt != null || tabManager.activeTab.value.id != tab.id) {
                        handler.cancel()
                        return
                    }
                    httpAuthPrompt = HttpAuthPrompt(
                        tabId = tab.id,
                        host = authHost,
                        site = site,
                        realm = realm.orEmpty(),
                        isIncognito = tab.isIncognito,
                        isRetry = wasRefused,
                        handler = handler
                    )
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
                    if (tabManager.activeTab.value.id == tab.id) {
                        PageCrashGuard.pageCrashed(tab.id, SystemClock.elapsedRealtime())
                    }
                    webViewRecreateNonce++
                    if (!PageCrashGuard.isHeld(tab.id)) {
                        Toast.makeText(context, tr("Tab recovered after renderer reset"), Toast.LENGTH_SHORT).show()
                    }
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (sslRefusedUrls.containsKey(tab.id)) return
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

                override fun onPermissionRequest(request: PermissionRequest?) {
                    if (request == null) return
                    handleSitePermissionRequest(request)
                }

                override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                    sitePermissionPrompt = null
                }

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String?,
                    callback: GeolocationPermissions.Callback?
                ) {
                    if (callback == null) return
                    handleGeolocationRequest(origin, callback)
                }

                override fun onGeolocationPermissionsHidePrompt() {
                    sitePermissionPrompt = null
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
                        title = parseHostName(url.orEmpty()).ifBlank { tr("Page Alert") },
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
                        title = parseHostName(url.orEmpty()).ifBlank { tr("Confirm") },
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
                        title = parseHostName(url.orEmpty()).ifBlank { tr("Input Required") },
                        message = message.orEmpty(),
                        defaultValue = defaultValue.orEmpty(),
                        jsPromptResult = result
                    )
                    return true
                }

                // Strict popup mode: the older rules. Script popups without a tap, ad-rule matches, and
                // non-link popups to unrelated untrusted sites are all refused; a trusted (cloud or
                // custom) opener or destination is let through.
                private fun openStrictPopup(
                    parentTab: BrowserTab?,
                    parentUrl: String,
                    parentHost: String,
                    isParentTrusted: Boolean,
                    blockScriptsNow: Boolean,
                    isUserGesture: Boolean,
                    hitExtra: String,
                    hitType: Int,
                    transport: WebView.WebViewTransport?,
                    resultMsg: Message?
                ): Boolean {
                    val nowMs = SystemClock.elapsedRealtime()
                    val allowanceActive = isPopupAllowanceActiveFor(tab.id)
                    val candidateUrl = hitExtra
                    val hasHttpCandidate = candidateUrl.startsWith("http://", ignoreCase = true) ||
                        candidateUrl.startsWith("https://", ignoreCase = true)
                    val isDomAnchorTap = hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                        hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE

                    fun refuse(url: String) {
                        if (isUserGesture) {
                            showBlockedOpenNotice(tab.id, url, BlockedOpenKind.POPUP)
                        } else {
                            adBlockEngine.incrementBlockedPopups()
                        }
                    }

                    if (!allowanceActive) {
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
                            refuse(if (hasHttpCandidate) candidateUrl else "")
                            return false
                        }
                    }

                    val expectedHost: String
                    if (!hasHttpCandidate) {
                        val canOpenBlank = transport != null && (allowanceActive || isParentTrusted || !blockScriptsNow ||
                            (isUserGesture && hitType == WebView.HitTestResult.UNKNOWN_TYPE))
                        if (!canOpenBlank) {
                            if (blockScriptsNow) refuse("")
                            return false
                        }
                        expectedHost = ""
                    } else {
                        val targetHost = parseHostName(candidateUrl)
                        val targetSafeOrSameSite = adBlockEngine.isSameSiteDomain(parentHost, targetHost) ||
                            UserPreferencesManager.isHostTrustedForPopups(targetHost)
                        if (!allowanceActive && !isParentTrusted && blockScriptsNow && !isDomAnchorTap && !targetSafeOrSameSite) {
                            refuse(candidateUrl)
                            return false
                        }
                        expectedHost = targetHost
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
                    popupGuards[childTab.id] = PopupGuard(
                        parentTabId = tab.id,
                        parentUrl = parentUrl,
                        parentHost = parentHost,
                        expectedHost = expectedHost,
                        jsApproved = allowanceActive,
                        parentTrusted = isParentTrusted
                    )
                    if (allowanceActive) {
                        allowOnceUntil[childTab.id] = nowMs + ALLOW_ONCE_MS
                    }
                    val childWebView = createOrGetWebViewForTab(childTab)
                    if (transport != null && resultMsg != null) {
                        transport.webView = childWebView
                        resultMsg.sendToTarget()
                        return true
                    }
                    childWebView.loadUrl(candidateUrl)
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
                    val hitExtra = hitTestResult?.extra?.trim().orEmpty()
                    val hitType = hitTestResult?.type ?: WebView.HitTestResult.UNKNOWN_TYPE
                    // Only a plain link tap names the destination; for an image link "extra" is the image.
                    val tappedLinkUrl = hitExtra.takeIf {
                        hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE &&
                            (it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true))
                    }.orEmpty()
                    val nowMs = SystemClock.elapsedRealtime()
                    // The page script vetted this popup (or link) during the same tap and told us where it goes.
                    val approval = popupApprovals.remove(tab.id)?.takeIf { nowMs - it.atMs <= POPUP_APPROVAL_TTL_MS }
                    val approvedUrl = approval?.url.orEmpty()
                    val candidateUrl = approvedUrl.takeIf {
                        it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
                    } ?: tappedLinkUrl

                    val transport = resultMsg?.obj as? WebView.WebViewTransport
                    val hasHttpCandidate = candidateUrl.isNotEmpty()

                    if (candidateUrl.isNotEmpty() && MdmFileUtils.isDirectDownloadableUrl(candidateUrl) &&
                        !(isShieldActiveForPage && adBlockEngine.isAdNavigation(candidateUrl, parentUrl))
                    ) {
                        val mime = guessMimeFromUrl(candidateUrl)
                        val fileName = browserFileName(candidateUrl, null, mime)
                        val cookieStr = tabCookieManager.getCookie(candidateUrl).orEmpty()
                        val ua = view?.settings?.userAgentString ?: defaultMobileUa
                        onStartDownload(BrowserDownload(candidateUrl, fileName, cookieStr, ua, parentUrl, tab.isIncognito))
                        return false
                    }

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

                    if (isStrictPopupMode()) {
                        return openStrictPopup(
                            parentTab = parentTab,
                            parentUrl = parentUrl,
                            parentHost = parentHost,
                            isParentTrusted = isParentTrusted,
                            blockScriptsNow = blockScriptsNow,
                            isUserGesture = isUserGesture,
                            hitExtra = hitExtra,
                            hitType = hitType,
                            transport = transport,
                            resultMsg = resultMsg
                        )
                    }

                    val allowanceActive = isPopupAllowanceActiveFor(tab.id)

                    // No tap behind it: Chromium normally refuses these itself (JavaScript may not open
                    // windows automatically while popups are blocked).
                    if (!isUserGesture && blockScriptsNow && !allowanceActive) {
                        adBlockEngine.incrementBlockedPopups()
                        return false
                    }

                    if (candidateUrl.isNotEmpty() && !allowanceActive &&
                        adBlockEngine.isAdNavigation(candidateUrl, parentUrl)
                    ) {
                        if (isUserGesture && approval == null && candidateUrl == tappedLinkUrl) {
                            // A visible link the user tapped, to a listed ad or tracker domain.
                            showBlockedOpenNotice(tab.id, candidateUrl, BlockedOpenKind.POPUP)
                        } else {
                            adBlockEngine.incrementBlockedPopups()
                        }
                        return false
                    }

                    if (transport == null) {
                        if (!hasHttpCandidate) return false
                    }

                    // A user-initiated popup opens. A blank popup is not refused for being blank; the guard
                    // judges whatever it loads: ad domains are refused, and a page that differs from the link
                    // the user tapped is held back, while redirects, sign-in and payment pages go through.
                    val expectedHost = when {
                        approval != null -> parseHostName(approvedUrl)
                        tappedLinkUrl.isNotEmpty() && !isSameDocumentUrl(tappedLinkUrl, parentUrl) -> parseHostName(tappedLinkUrl)
                        else -> ""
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
                    popupGuards[childTab.id] = PopupGuard(
                        parentTabId = tab.id,
                        parentUrl = parentUrl,
                        parentHost = parentHost,
                        expectedHost = expectedHost,
                        jsApproved = approval != null || allowanceActive,
                        parentTrusted = isParentTrusted
                    )
                    if (allowanceActive) {
                        allowOnceUntil[childTab.id] = nowMs + ALLOW_ONCE_MS
                    }
                    lastPopupOpened[tab.id] = nowMs to parseHostName(candidateUrl.ifEmpty { approvedUrl })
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

            setOnLongClickListener { view ->
                val hit = hitTestResult
                val hitExtra = hit.extra?.trim().orEmpty()
                when (hit.type) {
                    WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                        if (!isHttpUrl(hitExtra)) return@setOnLongClickListener false
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        longPressTarget = LongPressTarget(linkUrl = hitExtra, imageUrl = null)
                        true
                    }
                    WebView.HitTestResult.IMAGE_TYPE -> {
                        if (!isSavableImageUrl(hitExtra)) return@setOnLongClickListener false
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        longPressTarget = LongPressTarget(linkUrl = null, imageUrl = hitExtra)
                        true
                    }
                    WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                        // The hit result only carries the image; ask the page for the link around it too.
                        val webView = view as WebView
                        val reply = Handler(Looper.getMainLooper()) { msg ->
                            val href = msg.data?.getString("url")?.trim()?.takeIf { isHttpUrl(it) }
                            val src = (msg.data?.getString("src")?.trim()?.takeIf { it.isNotEmpty() } ?: hitExtra)
                                .takeIf { isSavableImageUrl(it) }
                            if ((href != null || src != null) && tabManager.activeTab.value.id == tab.id) {
                                longPressTarget = LongPressTarget(linkUrl = href, imageUrl = src)
                            }
                            true
                        }.obtainMessage()
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        webView.requestFocusNodeHref(reply)
                        true
                    }
                    else -> false
                }
            }

            setDownloadListener(
                DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                    if (url.isNullOrBlank()) return@DownloadListener
                    val isBlobUrl = url.startsWith("blob:", ignoreCase = true)
                    if (isBlobUrl || DataUriParser.isDataUri(url)) {
                        // The download manager only fetches http(s); these are saved from the page itself.
                        val liveTab = tabManager.tabs.value.firstOrNull { it.id == tab.id }
                        val currentViewUrl = this@apply.url.orEmpty()
                        val isBlankView = currentViewUrl.isBlank() || currentViewUrl == "about:blank"
                        // A blank popup opened just for the download: its opener holds the blob.
                        val parentTabId = liveTab?.parentTabId?.takeIf { isBlankView && webViewPool[it] != null }
                        val runner = parentTabId?.let { webViewPool[it] } ?: this@apply
                        val runnerTabId = parentTabId ?: tab.id
                        val pageUrl = runner.url?.takeIf { it.startsWith("http", ignoreCase = true) }
                            ?: liveTab?.url?.takeIf { it.startsWith("http", ignoreCase = true) }
                            ?: childTabOrigins[tab.id].orEmpty()
                        val dispositionName = MdmFileUtils.parseContentDispositionFileName(contentDisposition)
                        if (isBlobUrl) {
                            saveBlobDownload(runnerTabId, runner, url, dispositionName, mimeType, pageUrl)
                        } else {
                            saveDataDownload(runner, url, dispositionName, pageUrl)
                        }
                        if (parentTabId != null && tabManager.tabs.value.size > 1) {
                            discardBlankChildTab(tab.id)
                        }
                        return@DownloadListener
                    }
                    val liveTab = tabManager.tabs.value.firstOrNull { it.id == tab.id }
                    val resolvedMime = mimeType?.ifBlank { guessMimeFromUrl(url) } ?: guessMimeFromUrl(url)
                    val fileName = browserFileName(url, contentDisposition, resolvedMime)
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
                        onStartDownload(BrowserDownload(url, fileName, cookieStr, ua, originReferer, tab.isIncognito, gotFile = true))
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

            val isHeld = PageCrashGuard.isHeld(tab.id)
            val savedBundle = if (isHeld) null else savedWebViewBundles.remove(tab.id)
            if (isHeld) {
                // Waits for openHeldPage().
            } else if (savedBundle != null && !savedBundle.isEmpty && !BrowserTab.isNewTabUrl(tab.url)) {
                restoreState(savedBundle)
            } else if (tab.url.isNotBlank() && tab.url != "about:blank" && !BrowserTab.isNewTabUrl(tab.url)) {
                loadUrl(tab.url)
            }
        }

        webViewPool[tab.id] = newWebView
        return newWebView
    }

    fun openHeldPage(lite: Boolean) {
        val tab = activeTab
        UserPreferencesManager.setHostLite(parseHostName(tab.url), lite, save = !tab.isIncognito)
        PageCrashGuard.release(tab.id)
        createOrGetWebViewForTab(tab).loadUrl(tab.url)
    }

    fun navigateActiveTab(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        PageCrashGuard.release(activeTab.id)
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
                    title = if (it.isIncognito) tr("Incognito Tab") else tr("New Tab"),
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

    fun allowBlockedOpen(notice: BlockedOpenNotice) {
        blockedOpenNotice = null
        val sourceTab = tabManager.tabs.value.firstOrNull { it.id == notice.tabId } ?: return
        val now = SystemClock.elapsedRealtime()
        if (notice.url.isBlank()) {
            popupAllowanceUntil[sourceTab.id] = now + POPUP_ALLOWANCE_MS
            Toast.makeText(context, tr("Popups allowed for 30 seconds. Tap the button again."), Toast.LENGTH_SHORT).show()
            return
        }
        when (notice.kind) {
            BlockedOpenKind.NAVIGATION -> {
                allowOnceUntil[sourceTab.id] = now + ALLOW_ONCE_MS
                tabErrors.remove(sourceTab.id)
                tabManager.updateTab(sourceTab.id) { it.copy(url = notice.url) }
                createOrGetWebViewForTab(sourceTab).loadUrl(notice.url)
            }
            BlockedOpenKind.POPUP -> {
                val childTab = tabManager.openTab(
                    url = notice.url,
                    isIncognito = sourceTab.isIncognito,
                    desktopMode = sourceTab.desktopMode,
                    selectImmediately = true,
                    parentTabId = sourceTab.id
                )
                allowOnceUntil[childTab.id] = now + ALLOW_ONCE_MS
                sourceTab.url.takeIf { it.startsWith("http", ignoreCase = true) }?.let { childTabOrigins[childTab.id] = it }
            }
        }
    }

    LaunchedEffect(activeTab.id, activeTab.desktopMode, webViewRecreateNonce) {
        val wv = createOrGetWebViewForTab(activeTab)
        syncLiveNavigationState(activeTab.id, wv)
    }

    LaunchedEffect(refreshTargetTask?.id) {
        val task = refreshTargetTask ?: return@LaunchedEffect
        val targetNavUrl = DownloadManagerCore.refreshPageUrlFor(task)
            ?: initialUrl.takeIf { it.isNotBlank() && !BrowserTab.isNewTabUrl(it) }
        if (!targetNavUrl.isNullOrBlank() && activeTab.url != targetNavUrl) {
            navigateActiveTab(targetNavUrl)
        }
    }

    LaunchedEffect(navigationRequest?.nonce) {
        val req = navigationRequest ?: return@LaunchedEffect
        val urlToLoad = req.url.trim()
        if (urlToLoad.isNotBlank()) {
            if (req.inNewTab && (activeTab.isIncognito || !BrowserTab.isNewTabUrl(activeTab.url))) {
                tabManager.openTab(
                    url = buildTargetUrl(urlToLoad, searchEngine),
                    isIncognito = req.fromOpenTab && activeTab.isIncognito
                )
            } else {
                navigateActiveTab(urlToLoad)
            }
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
            longPressTarget != null ||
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
            longPressTarget != null -> longPressTarget = null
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
            webFileSaver.abortAll()
            sslErrorPrompt?.handler?.cancel()
            httpAuthPrompt?.handler?.cancel()
            sitePermissionPrompt?.onDeny?.invoke()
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
            .then(with(bars) { Modifier.browserFrame() })
            .background(MaterialTheme.colorScheme.background)
            // Hidden behind another screen: keep it out of TalkBack and other accessibility services.
            .then(if (isVisible) Modifier else Modifier.clearAndSetSemantics { })
    ) {
        if (refreshTargetTask != null && customFullscreenView == null) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(chromeCutoutInsets)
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
                                text = tr("Refreshing: {0}", refreshTargetTask.title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (MediaDownloadMode.isMedia(refreshTargetTask.downloadMode)) {
                                    tr("Play the video, then tap Download Video to resume ({0}%)", refreshTargetTask.progressPercent)
                                } else {
                                    tr("Tap the download button on this page to resume ({0}%)", refreshTargetTask.progressPercent)
                                },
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
                            contentDescription = tr("Cancel Refresh"),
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
                        contentDescription = tr("Menu"),
                        modifier = Modifier.size(20.dp)
                    )
                }
                DropdownMenu(
                    modifier = Modifier.heightIn(max = menuMaxHeight()),
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (!BrowserTab.isNewTabUrl(activeTab.url) && activeTab.url.startsWith("http", true)) {
                        DropdownMenuItem(
                            text = { Text(tr("Download Video")) },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                showMediaSheet = true
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(tr("New Tab")) },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            tabManager.openTab(isIncognito = false)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("New Incognito Tab")) },
                        leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            tabManager.openTab(isIncognito = true)
                        }
                    )
                    val isCurrentBookmarked = tabManager.isBookmarked(activeTab.url)
                    DropdownMenuItem(
                        text = {
                            Text(if (isCurrentBookmarked) tr("Remove Bookmark") else tr("Bookmark Page"))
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
                                BookmarkToggleResult.ADDED -> tr("Saved to Bookmarks")
                                BookmarkToggleResult.REMOVED -> tr("Bookmark removed")
                                BookmarkToggleResult.INVALID_URL -> tr("Open a web page to bookmark it")
                            }
                            Toast.makeText(context, trDynamic(msg), Toast.LENGTH_SHORT).show()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Bookmarks")) },
                        leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            libraryInitialTab = 1
                            showHistoryModal = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("History")) },
                        leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            libraryInitialTab = 0
                            showHistoryModal = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Find in Page")) },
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
                                Text(tr("Desktop Site"))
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
                                    Text(tr("Dark Web Pages"))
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
                        text = { Text(tr("Text Size: {0}%", textZoom)) },
                        leadingIcon = { Icon(Icons.Default.TextFields, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            showTextZoomDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(tr("Suggestions"))
                                Checkbox(
                                    checked = searchSuggestionsEnabled,
                                    onCheckedChange = null
                                )
                            }
                        },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            UserPreferencesManager.setBrowserSearchSuggestions(!searchSuggestionsEnabled)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Search Engine: {0}", searchEngine.displayName)) },
                        leadingIcon = { Icon(Icons.Default.TravelExplore, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            showSearchEngineDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Grab Page Links")) },
                        leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            triggerPageGrabber()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Share Page URL")) },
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
                            text = { Text(tr("Close Incognito Tabs")) },
                            leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                closeAllIncognitoTabs()
                            }
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(tr("Clear Browsing Data")) },
                        leadingIcon = { Icon(Icons.Default.DeleteSweep, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            webViewPool.values.forEach { wv ->
                                wv.clearCache(true)
                                wv.clearHistory()
                                // Forget "proceed anyway" answers to certificate warnings.
                                wv.clearSslPreferences()
                            }
                            sslBypassedHosts.clear()
                            // Videos found on pages and the playlists saved for them are browsing data too.
                            MediaSniffer.clearAll()
                            DecodedPlaylists.clearAll()
                            CookieManager.getInstance().removeAllCookies(null)
                            CookieManager.getInstance().flush()
                            WebStorage.getInstance().deleteAllData()
                            clearIncognitoWebStorage()
                            tabManager.clearHistory()
                            adBlockEngine.resetStats()
                            Toast.makeText(context, tr("Browsing data cleared"), Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }
        }

        if (customFullscreenView == null) {
            Surface(
                color = if (activeTab.isIncognito) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surface
                },
                tonalElevation = 1.dp,
                modifier = with(bars) { Modifier.zIndex(1f).addressBar() }.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(chromeCutoutInsets)
                ) {
                    // Slides away while scrolling down a page.
                    Box(modifier = with(bars) { Modifier.addressRow() }) {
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
                                        contentDescription = tr("Back"),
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
                                        contentDescription = tr("Forward"),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { navigateActiveTab(BrowserTab.DEFAULT_HOME_URL) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Home,
                                        contentDescription = tr("Home"),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }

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
                                        contentDescription = tr("Adblock Shield"),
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
                                    val isHttpsPage = activeTab.url.startsWith("https://", ignoreCase = true)
                                    val certBypassed = isHttpsPage && sslBypassedHosts[parseHostName(activeTab.url)] == true
                                    val showLock = isHttpsPage && !certBypassed &&
                                        tabErrors[activeTab.id] == null && sslErrorPrompt?.tabId != activeTab.id
                                    Icon(
                                        imageVector = when {
                                            activeTab.isIncognito -> Icons.Default.VisibilityOff
                                            certBypassed -> Icons.Default.Warning
                                            showLock -> Icons.Default.Lock
                                            else -> Icons.Default.Search
                                        },
                                        contentDescription = null,
                                        tint = when {
                                            activeTab.isIncognito -> MaterialTheme.colorScheme.primary
                                            certBypassed -> MaterialTheme.colorScheme.error
                                            showLock -> MaterialTheme.colorScheme.tertiary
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
                                                // It can still have the short address that is shown while nothing is typed.
                                                val isOnlyTheTap = keepAddressSelected && updated.selection.collapsed &&
                                                    (updated.text == addressFieldValue.text || updated.text == formatDisplayOmnibox(activeTab.url, addressInput))
                                                keepAddressSelected = false
                                                addressFieldValue = if (isOnlyTheTap) {
                                                    addressFieldValue.copy(selection = TextRange(0, addressFieldValue.text.length))
                                                } else {
                                                    updated
                                                }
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
                                                    keepAddressSelected = state.isFocused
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
                                            // One line, shrinking a little for long translations: never two lines in the bar.
                                            AutoFitText(
                                                text = tr("Search or enter URL"),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                minFontSize = 11.sp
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
                                                    BookmarkToggleResult.ADDED -> tr("Saved to Bookmarks")
                                                    BookmarkToggleResult.REMOVED -> tr("Bookmark removed")
                                                    BookmarkToggleResult.INVALID_URL -> tr("Open a web page to bookmark it")
                                                }
                                                Toast.makeText(context, trDynamic(msg), Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isCurrentTabBookmarked) Icons.Default.Star else Icons.Default.StarBorder,
                                                contentDescription = if (isCurrentTabBookmarked) tr("Remove Bookmark") else tr("Bookmark Page"),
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
                                                contentDescription = tr("Clear"),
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
                                                } else if (isPageHeld) {
                                                    openHeldPage(lite = isLiteHost)
                                                } else {
                                                    tabErrors.remove(activeTab.id)
                                                    wv?.reload()
                                                }
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (pageLoading) Icons.Default.Close else Icons.Default.Refresh,
                                                contentDescription = if (pageLoading) tr("Stop") else tr("Reload"),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            IconButton(
                                onClick = { triggerPageGrabber() },
                                modifier = Modifier.size(if (isLandscape) 34.dp else 32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.TravelExplore,
                                    contentDescription = tr("Grab Links"),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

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
                                    .clickable {
                                        if (showTabSwitcher) showTabSwitcher = false else openTabSwitcher()
                                    }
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
                                        contentDescription = tr("Bookmarks"),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { tabManager.openTab(isIncognito = false) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = tr("New Tab"),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                renderOverflowMenuButton()
                            }
                        }
                    }

                    // Fades, because growing would change the page's height on every frame.
                    AnimatedVisibility(visible = showFindBar, enter = fadeIn(tween(150)), exit = fadeOut(tween(120))) {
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
                                        text = tr("Find on page..."),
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
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = tr("Previous"), modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { webViewPool[activeTab.id]?.findNext(true) },
                                enabled = findMatchTotal > 0,
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = tr("Next"), modifier = Modifier.size(18.dp))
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
                                Icon(Icons.Default.Close, contentDescription = tr("Close Find"), modifier = Modifier.size(17.dp))
                            }
                        }
                    }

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
                    val liveSuggestions = if (omniboxFocused && candidateQuery.isNotEmpty() && !isWebUrl(candidateQuery)) {
                        remoteSuggestions.filterNot { it.equals(candidateQuery, ignoreCase = true) }
                    } else {
                        emptyList()
                    }
                    val pageUrlForActions = activeTab.url.takeIf {
                        it.startsWith("http://", true) || it.startsWith("https://", true)
                    }
                    val showQuickActions = omniboxFocused && pageUrlForActions != null
                    val showSuggestions = omniboxFocused &&
                        (showQuickActions || clipboardHasUrl || bookmarkMatches.isNotEmpty() || historyMatches.isNotEmpty() ||
                            (candidateQuery.isNotEmpty() && !isWebUrl(candidateQuery)))

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = with(bars) { Modifier.addressBarEnd() })
                    // Lies over the page.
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
                            if (showQuickActions || clipboardHasUrl) {
                                OmniboxQuickActions(
                                    pageUrl = pageUrlForActions,
                                    showPasteAndGo = clipboardHasUrl,
                                    onCopy = { url ->
                                        SystemFileIntegration.copyToClipboard(context, tr("Link"), url)
                                    },
                                    onShare = { url ->
                                        focusManager.clearFocus()
                                        SystemFileIntegration.shareWebUrl(context, activeTab.title, url)
                                    },
                                    onEdit = { url ->
                                        addressFieldValue = TextFieldValue(url, TextRange(url.length))
                                    },
                                    onPasteAndGo = {
                                        val pasted = clipboardUrlText(context)
                                        if (pasted != null) {
                                            navigateActiveTab(pasted)
                                        } else {
                                            clipboardHasUrl = false
                                        }
                                    }
                                )
                            }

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
                                            contentDescription = tr("Fill URL"),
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
                                            contentDescription = tr("Fill URL"),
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
                                        text = tr("Search {0} for \"{1}\"", searchEngine.displayName, candidateQuery),
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            liveSuggestions.forEach { suggestion ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            navigateActiveTab(suggestion)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 9.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = suggestion,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { addressFieldValue = TextFieldValue(suggestion, TextRange(suggestion.length)) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.NorthWest,
                                            contentDescription = tr("Fill URL"),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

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
                modifier = with(bars) { Modifier.page() },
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
                            // Keep a preview of the page being switched away from for the tab switcher.
                            if (currentChild != null) {
                                webViewPool.entries.firstOrNull { it.value === currentChild }?.key
                                    ?.let { leavingTabId -> captureThumbnail(leavingTabId, currentChild) }
                            }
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

            // Over the page: in a row of its own it would change the page's height with every load.
            val smoothProgress by animateFloatAsState(
                targetValue = (progress / 100f).coerceIn(0f, 1f),
                animationSpec = tween(durationMillis = 160),
                label = "webview_progress"
            )
            if (pageLoading && progress in 1..99 && customFullscreenView == null) {
                LinearProgressIndicator(
                    progress = { smoothProgress },
                    modifier = with(bars) { Modifier.pageTop() }
                        .fillMaxWidth()
                        .height(2.5.dp)
                )
            }
            if (omniboxFocused && !BrowserTab.isNewTabUrl(activeTab.url)) {
                // A touch on the page only closes the address bar.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f))
                        .pointerInput(Unit) { detectTapGestures(onPress = { focusManager.clearFocus() }) }
                )
            }

            if (pullDistancePx > 0f) {
                val pullFraction = (pullDistancePx / pullTriggerPx).coerceIn(0f, 1f)
                val pullReady = pullDistancePx >= pullTriggerPx
                Surface(
                    shape = CircleShape,
                    shadowElevation = 4.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset { IntOffset(0, (pullDistancePx - 44.dp.toPx()).roundToInt()) }
                        .size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = tr("Reload"),
                        tint = if (pullReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(9.dp)
                            .graphicsLayer {
                                rotationZ = pullFraction * 270f
                                alpha = 0.4f + 0.6f * pullFraction
                            }
                    )
                }
            }

            if (BrowserTab.isNewTabUrl(activeTab.url) &&
                activeTabError.isNullOrBlank() &&
                !showTabSwitcher &&
                customFullscreenView == null
            ) {
                BrowserStartPage(
                    isIncognito = activeTab.isIncognito,
                    bookmarks = bookmarkEntries,
                    recentHistory = if (activeTab.isIncognito) emptyList() else historyEntries.take(60),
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
                        Toast.makeText(context, tr("Saved {0} to Bookmarks", title), Toast.LENGTH_SHORT).show()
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
                        Toast.makeText(context, tr("Bookmark removed"), Toast.LENGTH_SHORT).show()
                    },
                    onCopyUrl = { url ->
                        SystemFileIntegration.copyToClipboard(context, tr("Bookmark link"), url)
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

            if (isPageHeld && !showTabSwitcher) {
                HeldPageCard(parseHostName(activeTab.url), isLite = isLiteHost, onOpen = { openHeldPage(it) })
            }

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
                            text = parseHostName(activeTab.url).ifBlank { tr("Page unavailable") },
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
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (canWebGoBack) {
                                OutlinedButton(
                                    onClick = {
                                        tabErrors.remove(activeTab.id)
                                        webViewPool[activeTab.id]?.goBack()
                                    }
                                ) {
                                    Text(tr("Go Back"), maxLines = 1, softWrap = false)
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
                                Text(tr("Retry"), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            val mediaTabs by MediaSniffer.tabs.collectAsStateWithLifecycle()
            val snifferOn by MediaPreferences.snifferEnabled.collectAsStateWithLifecycle()
            val activeMedia = mediaTabs[activeTab.id]
            val mediaCount = activeMedia?.items?.let { list ->
                list.count { it.kind == StreamKind.PROGRESSIVE } + if (list.any { it.kind != StreamKind.PROGRESSIVE }) 1 else 0
            } ?: 0
            // The page it was hidden on with its X.
            var videoButtonHiddenOn by remember { mutableStateOf<String?>(null) }
            val videoButtonPage = activeTab.id + " " + activeTab.url.substringBefore('?').substringBefore('#')
            val mediaButtonVisible = snifferOn && isVisible && !showTabSwitcher && customFullscreenView == null &&
                activeTabError.isNullOrBlank() && !BrowserTab.isNewTabUrl(activeTab.url) &&
                activeMedia != null && (mediaCount > 0 || activeMedia.hasPlayer) &&
                videoButtonHiddenOn != videoButtonPage
            MediaDetectedButton(
                visible = mediaButtonVisible,
                count = mediaCount,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showMediaSheet = true
                },
                onHide = {
                    videoButtonHiddenOn = videoButtonPage
                    Toast.makeText(context, tr("Hidden on this page. You still find “Download Video” in the menu."), Toast.LENGTH_LONG).show()
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .then(with(bars) { Modifier.abovePageEnd() })
                    .padding(16.dp)
            )

            AddToSearchHelp(
                url = activeTab.url,
                visible = isVisible && !showTabSwitcher && customFullscreenView == null && activeTabError.isNullOrBlank() && !isPageHeld,
                onAdd = { onAddToSearch(activeTab.url) },
                onShowList = { onAddToSearch(null) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .then(with(bars) { Modifier.abovePageEnd() })
                    .padding(16.dp)
            )

            val currentBlockedNotice = blockedOpenNotice
            LaunchedEffect(currentBlockedNotice?.id) {
                val shownId = currentBlockedNotice?.id ?: return@LaunchedEffect
                delay(BLOCKED_NOTICE_VISIBLE_MS)
                if (blockedOpenNotice?.id == shownId) blockedOpenNotice = null
            }
            BlockedOpenPill(
                notice = currentBlockedNotice?.takeIf {
                    it.tabId == activeTab.id && isVisible && !showTabSwitcher && customFullscreenView == null
                },
                onAllow = { notice ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    allowBlockedOpen(notice)
                },
                onDismiss = { blockedOpenNotice = null },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .then(with(bars) { Modifier.abovePageEnd() })
                    .padding(start = 16.dp, end = 16.dp, bottom = if (mediaButtonVisible || SourceChecker.isSiteFileLink(activeTab.url)) 76.dp else 16.dp)
            )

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
                            contentDescription = tr("Exit Fullscreen"),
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
                    thumbnails = tabThumbnails,
                    showIncognito = switcherShowsIncognito,
                    onShowIncognitoChange = { switcherShowsIncognito = it },
                    onSelectTab = { tabId ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        tabManager.selectTab(tabId)
                        showTabSwitcher = false
                    },
                    onCloseTab = { tabId ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        closeTabWithUndo(tabId)
                    },
                    onNewTab = { isIncognito ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        tabManager.openTab(isIncognito = isIncognito)
                        showTabSwitcher = false
                    },
                    onCloseAll = { incognitoOnly ->
                        finalizePendingUndo()
                        if (incognitoOnly) {
                            closeAllIncognitoTabs()
                            switcherShowsIncognito = false
                        } else {
                            webViewPool.values.forEach { destroyWebViewSafely(it) }
                            webViewPool.clear()
                            clearAllChildTabMetadata()
                            savedWebViewBundles.clear()
                            tabErrors.clear()
                            tabThumbnails.clear()
                            clearIncognitoWebStorage()
                            tabManager.closeAllTabs()
                            showTabSwitcher = false
                        }
                    },
                    onDismiss = { showTabSwitcher = false }
                )
            }

            // "Tab closed · Undo", over the tab switcher or the page.
            androidx.compose.animation.AnimatedVisibility(
                visible = closedTabUndo != null,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it }),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .then(with(bars) { Modifier.abovePageEnd() })
                    .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = if (showTabSwitcher) 76.dp else 12.dp)
            ) {
                // Themed like the rest of the browser (not the default inverted colours).
                Snackbar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    action = {
                        TextButton(
                            onClick = { undoCloseTab() },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text(tr("Undo"))
                        }
                    },
                    modifier = Modifier.widthIn(max = 480.dp)
                ) {
                    Text(tr("Tab closed"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        if (!isLandscape && !showTabSwitcher && customFullscreenView == null) {
            bars.Toolbar {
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
                                    contentDescription = tr("Back"),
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
                                    contentDescription = tr("Forward"),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = { navigateActiveTab(BrowserTab.DEFAULT_HOME_URL) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Home,
                                    contentDescription = tr("Home"),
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
                                    contentDescription = tr("Bookmarks"),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(
                                onClick = { tabManager.openTab(isIncognito = false) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = tr("New Tab"),
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            renderOverflowMenuButton()
                        }
                    }
                }
            }
        }
    }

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
            pageSubtitles = { MediaSniffer.subtitlesFor(activeTab.id, mediaPageUrl) },
            cookies = mediaCookies,
            userAgent = mediaWebView?.settings?.userAgentString ?: defaultMobileUa,
            isIncognito = activeTab.isIncognito,
            onDismiss = { showMediaSheet = false },
            onQueued = { title, startNow ->
                showMediaSheet = false
                Toast.makeText(context, videoAddedText(title, startNow), Toast.LENGTH_SHORT).show()
            }
        )
    }

    LaunchedEffect(tabs) {
        MediaSniffer.retainTabs(tabs.map { it.id }.toSet())
    }

    if (showShieldModal) {
        BrowserShieldSheet(
            activeTab = activeTab,
            adBlockEngine = adBlockEngine,
            currentWebView = { webViewPool[activeTab.id] },
            onDismiss = { showShieldModal = false }
        )
    }

    longPressTarget?.let { target ->
        BrowserLinkSheet(
            target = target,
            activeTab = activeTab,
            tabManager = tabManager,
            currentWebView = { webViewPool[activeTab.id] },
            defaultMobileUa = defaultMobileUa,
            onStartDownload = onStartDownload,
            onFindVideo = onFindVideo,
            saveDataDownload = { runner, url, name, pageUrl -> saveDataDownload(runner, url, name, pageUrl) },
            saveBlobDownload = { tabId, runner, url, name, mimeHint, pageUrl ->
                saveBlobDownload(tabId, runner, url, name, mimeHint, pageUrl)
            },
            onDismiss = { longPressTarget = null }
        )
    }

    if (showTextZoomDialog) {
        BrowserTextZoomDialog(textZoom = textZoom, onDismiss = { showTextZoomDialog = false })
    }

    if (showHistoryModal) {
        BrowserLibrarySheet(
            tabManager = tabManager,
            activeTab = activeTab,
            historyEntries = historyEntries,
            bookmarkEntries = bookmarkEntries,
            initialTab = libraryInitialTab,
            onOpenUrl = { url -> navigateActiveTab(url) },
            onEditBookmark = { id, title, url ->
                editingBookmarkId = id
                bookmarkTitleDraft = title
                bookmarkUrlDraft = url
                bookmarkDraftError = null
                showBookmarkEditorDialog = true
            },
            onDismiss = { showHistoryModal = false }
        )
    }

    if (showBookmarkEditorDialog) {
        BookmarkEditorDialog(
            tabManager = tabManager,
            bookmarkId = editingBookmarkId,
            title = bookmarkTitleDraft,
            onTitleChange = { bookmarkTitleDraft = it },
            url = bookmarkUrlDraft,
            onUrlChange = { bookmarkUrlDraft = it },
            error = bookmarkDraftError,
            onErrorChange = { bookmarkDraftError = it },
            onDismiss = { showBookmarkEditorDialog = false }
        )
    }

    if (showSearchEngineDialog) {
        SearchEngineDialog(searchEngine = searchEngine, onDismiss = { showSearchEngineDialog = false })
    }

    sslErrorPrompt?.let { prompt ->
        fun leave() {
            sslErrorPrompt = null
            prompt.handler.cancel()
            val promptView = webViewPool[prompt.tabId]
            promptView?.stopLoading()
            pendingMainFrameUrls.remove(prompt.tabId)
            if (prompt.url.isNotBlank()) sslRefusedUrls[prompt.tabId] = prompt.url
            if (tabManager.activeTab.value.id == prompt.tabId) {
                pageLoading = false
                progress = 100
            }
            // WebView.url already names the refused address; the back/forward list holds only pages that loaded.
            val shownUrl = runCatching { promptView?.copyBackForwardList()?.currentItem?.url }.getOrNull().orEmpty()
            if (shownUrl.isBlank() || shownUrl == "about:blank" || BrowserTab.isNewTabUrl(shownUrl)) {
                // Nothing loaded behind it (a typed address in a new tab): say why the tab is empty.
                tabErrors[prompt.tabId] = tr("This site's security certificate isn't trusted, so Getter didn't open it.")
            } else if (shownUrl.startsWith("http", ignoreCase = true)) {
                // The tab stays on the page it was showing; put its address back in the bar.
                tabManager.updateTab(prompt.tabId) { it.copy(url = shownUrl) }
                if (tabManager.activeTab.value.id == prompt.tabId && !omniboxFocused) {
                    addressFieldValue = TextFieldValue(shownUrl)
                }
            }
        }
        SslErrorDialog(
            prompt = prompt,
            onGoBack = { leave() },
            onProceed = {
                sslErrorPrompt = null
                sslBypassedHosts[prompt.host] = true
                prompt.handler.proceed()
            }
        )
    }

    httpAuthPrompt?.let { prompt ->
        SignInDialog(
            site = prompt.site,
            name = prompt.host,
            realm = prompt.realm,
            isRetry = prompt.isRetry,
            canSave = prompt.site != null && !prompt.isIncognito,
            onCancel = {
                httpAuthPrompt = null
                httpAuthAttempts.remove(prompt.tabId)
                prompt.handler.cancel()
            },
            onSubmit = { user, password, save ->
                httpAuthPrompt = null
                if (prompt.site != null && !prompt.isIncognito) {
                    keepLogin(context, SiteLogin(prompt.site, user, password), save)
                }
                httpAuthAttempts[prompt.tabId] = prompt.host
                prompt.handler.proceed(user, password)
            }
        )
    }

    sitePermissionPrompt?.let { prompt ->
        SitePermissionDialog(prompt = prompt, onDismiss = { sitePermissionPrompt = null })
    }

    externalAppPrompt?.let { prompt ->
        ExternalAppDialog(prompt = prompt, onDismiss = { externalAppPrompt = null })
    }

    webSavePrompt?.let { prompt ->
        WebSaveDialog(prompt = prompt, onDismiss = { webSavePrompt = null })
    }

    jsDialogState?.let { dialog ->
        BrowserJsDialog(dialog = dialog, onDismiss = { jsDialogState = null })
    }

    val currentGrabbed = grabbedLinks
    if (currentGrabbed != null) {
        WebPageGrabberSheet(
            items = currentGrabbed,
            onDismiss = { grabbedLinks = null },
            onBatchDownload = { selectedUrls ->
                grabbedLinks = null
                onRedirectToBatchDownload?.invoke(selectedUrls, activeTab.isIncognito)
            }
        )
    }
}
