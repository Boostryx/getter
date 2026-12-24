package com.getter.ui.screens

import android.annotation.SuppressLint
import java.util.concurrent.atomic.AtomicReference
import androidx.core.content.ContextCompat
import android.webkit.SslErrorHandler
import android.webkit.PermissionRequest
import android.webkit.HttpAuthHandler
import android.webkit.GeolocationPermissions
import android.net.http.SslError
import android.content.pm.PackageManager
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.content.ClipDescription
import android.content.ClipboardManager
import android.graphics.Canvas
import android.view.WindowManager
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import android.view.textclassifier.TextClassifier
import android.os.SystemClock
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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.getter.browser.BrowserDnsProxy
import com.getter.browser.ClosedTabSnapshot
import com.getter.browser.ScrollCollapseTracker
import com.getter.browser.SearchSuggestions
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.Snackbar
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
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
import androidx.compose.material3.ButtonDefaults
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.getter.browser.AdBlockEngine
import com.getter.browser.BookmarkToggleResult
import com.getter.browser.BrowserBookmark
import com.getter.browser.BridgeToken
import com.getter.browser.BrowserTab
import com.getter.browser.CosmeticRules
import com.getter.browser.DataUriParser
import com.getter.browser.IntentUrlParser
import com.getter.browser.ShieldHostRules
import com.getter.browser.WebFileNames
import com.getter.browser.WebFileSaver
import com.getter.browser.TabManager
import com.getter.core.BrowserSearchEngine
import com.getter.core.DownloadCategory
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadTask
import com.getter.core.DuplicateMatch
import com.getter.core.MdmFileUtils
import com.getter.core.SystemFileIntegration
import com.getter.core.PopupBlockMode
import com.getter.core.UserPreferencesManager
import com.getter.media.DecodedPlaylists
import com.getter.media.MediaDownloadMode
import com.getter.media.MediaPreferences
import com.getter.media.MediaSniffer
import com.getter.media.StreamKind
import com.getter.ui.components.menuMaxHeight
import com.getter.ui.components.AdaptiveButtonRow
import com.getter.ui.components.AutoFitText
import com.getter.ui.components.DuplicateDownloadConfirmDialog
import com.getter.ui.components.MediaDetectedButton
import com.getter.ui.components.MediaFinderSheet
import com.getter.ui.components.GrabbedLinkItem
import com.getter.ui.components.WebPageGrabberSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import com.getter.core.tr
import com.getter.core.trDynamic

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

private data class SslErrorPrompt(
    val tabId: String,
    val url: String,
    val host: String,
    val reason: String,
    val handler: SslErrorHandler
)

private data class HttpAuthPrompt(
    val tabId: String,
    val host: String,
    val realm: String,
    val isRetry: Boolean,
    val handler: HttpAuthHandler
)

// A site asking for the camera, microphone or location. Shown only when Getter could grant it.
private data class SitePermissionPrompt(
    val host: String,
    val what: String,
    val onAllow: () -> Unit,
    val onDeny: () -> Unit
)

private data class ExternalAppPrompt(
    val appLabel: String?,
    val intent: Intent,
    val sourceHost: String
)

// "Save file?" for a data: or blob: download, which skips the usual download sheet.
private data class WebSavePrompt(
    val fileName: String,
    val sizeBytes: Long,
    val sourceHost: String,
    val onSave: () -> Unit,
    val onCancel: () -> Unit
)

data class BrowserNavigationRequest(
    val url: String,
    val nonce: Long = System.nanoTime()
)

private const val INCOGNITO_WEBVIEW_PROFILE = "getter_incognito"

// Tells the page scripts to re-read the Shield state (popup guards and cosmetic CSS).
private const val PROTECTION_SYNC_JS =
    "window.__opdSyncProtectionState && window.__opdSyncProtectionState();" +
        "window.__opdSyncCosmeticFilter && window.__opdSyncCosmeticFilter();"

// How long the page script's "this popup followed a real tap" note stays valid for onCreateWindow.
private const val POPUP_APPROVAL_TTL_MS = 3_000L
// A cross-site navigation of the opener this soon after it opened a popup is a tab-under.
private const val TAB_UNDER_WINDOW_MS = 2_000L
private const val ALLOW_ONCE_MS = 20_000L
private const val POPUP_ALLOWANCE_MS = 30_000L
private const val BLOCKED_NOTICE_VISIBLE_MS = 5_000L
private const val UNDO_CLOSE_WINDOW_MS = 5_000L
private const val THUMBNAIL_WIDTH_PX = 320
private val TEXT_ZOOM_PRESETS = listOf(75, 90, 100, 115, 130, 150)

// What a long press on a page pointed at: a link, an image, or an image inside a link (both).
private data class LongPressTarget(val linkUrl: String?, val imageUrl: String?)

private enum class GuardVerdict { ALLOW, BLOCK_SILENT, BLOCK_OFFER }

// A popup tab that has not finished its first page yet.
private data class PopupGuard(
    val parentTabId: String,
    val parentUrl: String,
    val parentHost: String,
    // Site of the link the user tapped, or of the address the page script approved. Blank when unknown.
    val expectedHost: String,
    // The page script saw a real tap on a real control before this popup opened.
    val jsApproved: Boolean,
    val parentTrusted: Boolean,
    val firstUrl: String? = null
)

private data class PopupApproval(val url: String, val atMs: Long)

private enum class BlockedOpenKind { POPUP, NAVIGATION }

private data class BlockedOpenNotice(
    val id: Long,
    val tabId: String,
    val url: String,
    val kind: BlockedOpenKind,
    val shownAtMs: Long
)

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
    ) -> Unit = { _, _, _, _, _, _ -> },
    // True while a page video is fullscreen, so the app shell can hide its own navigation.
    onFullscreenChanged: (Boolean) -> Unit = {},
    // True while scrolling down a page has tucked the browser toolbars away, so a phone's bottom
    // navigation bar can step aside too.
    onChromeCollapsedChanged: (Boolean) -> Unit = {}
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

    // Collapsing toolbars: scrolling down a page tucks the address bar and bottom bar away.
    var chromeCollapsed by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val scrollTracker = remember(density) {
        with(density) {
            ScrollCollapseTracker(
                collapseThresholdPx = 32.dp.toPx(),
                expandThresholdPx = 20.dp.toPx()
            )
        }
    }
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

    // Collapsing toolbars
    val chromeCollapseAllowed = isVisible &&
        !BrowserTab.isNewTabUrl(activeTab.url) &&
        !omniboxFocused &&
        !showFindBar &&
        !showTabSwitcher &&
        refreshTargetTask == null &&
        customFullscreenView == null &&
        tabErrors[activeTab.id] == null
    val chromeCollapseAllowedState = rememberUpdatedState(chromeCollapseAllowed)
    val chromeHidden = chromeCollapsed && chromeCollapseAllowed
    fun expandChrome() {
        scrollTracker.reset(SystemClock.uptimeMillis())
        chromeCollapsed = false
    }
    // A new tab, or a reason the toolbars must stay (typing, find bar, ...), brings them back.
    LaunchedEffect(activeTab.id, chromeCollapseAllowed) {
        if (!chromeCollapseAllowed || chromeCollapsed) expandChrome()
    }
    val latestOnChromeCollapsedChanged by rememberUpdatedState(onChromeCollapsedChanged)
    LaunchedEffect(chromeHidden) { latestOnChromeCollapsedChanged(chromeHidden) }
    DisposableEffect(Unit) { onDispose { latestOnChromeCollapsedChanged(false) } }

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

            // Scrolling down tucks the toolbars away, scrolling up (or reaching either end) brings them back.
            setOnScrollChangeListener { v, _, newScrollY, _, oldScrollY ->
                if (tabManager.activeTab.value.id != tab.id || !chromeCollapseAllowedState.value) {
                    return@setOnScrollChangeListener
                }
                scrollTracker.onScroll(
                    dy = newScrollY - oldScrollY,
                    atTop = !v.canScrollVertically(-1),
                    atBottom = !v.canScrollVertically(1),
                    nowMs = SystemClock.uptimeMillis()
                )?.let { chromeCollapsed = it }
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
                    if (httpAuthPrompt != null || tabManager.activeTab.value.id != tab.id) {
                        handler.cancel()
                        return
                    }
                    httpAuthPrompt = HttpAuthPrompt(
                        tabId = tab.id,
                        host = authHost,
                        realm = realm.orEmpty(),
                        isRetry = httpAuthAttempts[tab.id] == authHost,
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
                    webViewRecreateNonce++
                    Toast.makeText(context, tr("Tab recovered after renderer reset"), Toast.LENGTH_SHORT).show()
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
                        val fileName = URLUtil.guessFileName(candidateUrl, null, mime)
                        val cookieStr = tabCookieManager.getCookie(candidateUrl).orEmpty()
                        val ua = view?.settings?.userAgentString ?: defaultMobileUa
                        onStartDownload(fileName, candidateUrl, mime, cookieStr, ua, parentUrl)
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
                    val fileName = URLUtil.guessFileName(url, contentDisposition, resolvedMime)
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
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(chromeCutoutInsets)
                ) {
                    // Tucked away while scrolling down a page; the progress bar below stays visible.
                    AnimatedVisibility(
                        visible = !chromeHidden,
                        enter = expandVertically(tween(180)) + fadeIn(tween(180)),
                        exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
                    ) {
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
            val mediaButtonVisible = snifferOn && isVisible && !showTabSwitcher && customFullscreenView == null &&
                activeTabError.isNullOrBlank() && !BrowserTab.isNewTabUrl(activeTab.url) &&
                activeMedia != null && (mediaCount > 0 || activeMedia.hasPlayer)
            MediaDetectedButton(
                visible = mediaButtonVisible,
                count = mediaCount,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showMediaSheet = true
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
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
                    .padding(start = 16.dp, end = 16.dp, bottom = if (mediaButtonVisible) 76.dp else 16.dp)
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
            AnimatedVisibility(
                visible = !chromeHidden,
                enter = expandVertically(tween(180), expandFrom = Alignment.Top) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180), shrinkTowards = Alignment.Top) + fadeOut(tween(140))
            ) {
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
            cookies = mediaCookies,
            userAgent = mediaWebView?.settings?.userAgentString ?: defaultMobileUa,
            isIncognito = activeTab.isIncognito,
            onDismiss = { showMediaSheet = false },
            onQueued = { title ->
                showMediaSheet = false
                Toast.makeText(context, tr("Downloading \u201C{0}\u201D", title), Toast.LENGTH_SHORT).show()
            }
        )
    }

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
        var showPopupModeOptions by remember { mutableStateOf(false) }
        var isUpdatingFilters by remember { mutableStateOf(false) }
        val formattedFilterUpdatedAt = remember(adblockFiltersUpdatedAtMs) {
            if (adblockFiltersUpdatedAtMs <= 0L) {
                tr("Built-in rules active")
            } else {
                runCatching {
                    tr("Updated {0}", SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(adblockFiltersUpdatedAtMs)))
                }.getOrDefault(tr("Updated"))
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
                                text = tr("Ad & Popup Shield"),
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = when {
                                    !shieldEnabled -> tr("Shield paused — all ad & trap blocking OFF")
                                    isHostWhitelisted -> tr("Paused for {0}", currentHost)
                                    else -> tr("Protection active")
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
                            Text(tr("Trackers Blocked"), style = MaterialTheme.typography.labelMedium)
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
                            Text(tr("Popups Blocked"), style = MaterialTheme.typography.labelMedium)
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
                            Text(tr("Reset Counters"), maxLines = 1, softWrap = false)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))

                PopupModeDrawer(
                    mode = popupBlockMode,
                    controlsEnabled = shieldEnabled && !isHostWhitelisted,
                    expanded = showPopupModeOptions,
                    onToggleExpanded = { showPopupModeOptions = !showPopupModeOptions },
                    onSelect = { mode ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (mode != popupBlockMode) {
                            UserPreferencesManager.setBrowserPopupBlockMode(mode)
                            adBlockEngine.strictMode = mode == PopupBlockMode.STRICT
                            val restrict = shieldEnabled && mode != PopupBlockMode.OFF && !isHostWhitelisted
                            webViewPool[activeTab.id]?.let { wv ->
                                wv.settings.javaScriptCanOpenWindowsAutomatically = !restrict
                                wv.reload()
                            }
                        }
                        showPopupModeOptions = false
                    }
                )

                if (currentHost.isNotBlank()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Trust popups on {0}", currentHost),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isAutoTrustedCloud) {
                                    tr("Auto-trusted cloud host • Multi-step download popups allowed")
                                } else {
                                    tr("Allow script & download popups while keeping ad blocking active")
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
                                    wv.evaluateJavascript(PROTECTION_SYNC_JS, null)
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
                                text = tr("Allow ads on {0}", currentHost),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tr("Completely disables ad, popup & transparent link blocking on this site"),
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
                                text = tr("Ad & Tracker Filter Lists"),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (adblockDynamicDomainCount > 0) {
                                    tr("{0} domains · {1}", adblockDynamicDomainCount, formattedFilterUpdatedAt)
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
                                                tr("Updated {0} ad & tracker domains", count),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }.onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                tr("Filter update failed: {0}", err.message ?: "Network error"),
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
                                text = if (isUpdatingFilters) tr("Updating…") else tr("Update Filters"),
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
                                text = tr("Trusted Cloud & Custom Hosts"),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (trustedPopupHosts.isEmpty()) {
                                    tr("Cloud hosts auto-trusted (Drive, MEGA, MediaFire, GitHub...)")
                                } else {
                                    tr("{0} custom site(s) + built-in cloud hosts", trustedPopupHosts.size)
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
                                text = tr("Auto-trusted: Google Drive, Docs, Dropbox, MediaFire, MEGA, OneDrive, GitHub, SourceForge, Pixeldrain, Gofile, TeraBox, Archive.org"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }

                        if (trustedPopupHosts.isEmpty()) {
                            Text(
                                text = tr("No custom trusted sites added yet. Use the \"Trust popups\" switch above while visiting any site."),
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
                                                    PROTECTION_SYNC_JS,
                                                    null
                                                )
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = tr("Remove trusted host"),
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

    longPressTarget?.let { target ->
        val linkSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val linkUrl = target.linkUrl
        val imageUrl = target.imageUrl
        val imageIsWeb = imageUrl != null && isHttpUrl(imageUrl)

        fun downloadWithPreFlight(url: String) {
            val cookieStr = cookieManagerForTab(activeTab.isIncognito, webViewPool[activeTab.id])
                .getCookie(url).orEmpty()
            val mime = guessMimeFromUrl(url)
            val guessedName = URLUtil.guessFileName(url, null, mime)
            val ua = webViewPool[activeTab.id]?.settings?.userAgentString ?: defaultMobileUa
            onStartDownload(guessedName, url, mime, cookieStr, ua, activeTab.url)
        }

        fun openInNewTab(url: String, incognito: Boolean) {
            tabManager.openTab(
                url = url,
                isIncognito = incognito,
                desktopMode = activeTab.desktopMode,
                selectImmediately = true,
                parentTabId = activeTab.id
            )
        }

        // One tap: straight into the download queue, no Pre-Flight dialog.
        fun saveImageNow(url: String) {
            val runner = webViewPool[activeTab.id]
            when {
                url.startsWith("data:", ignoreCase = true) -> runner?.let { saveDataDownload(it, url, null, activeTab.url) }
                url.startsWith("blob:", ignoreCase = true) -> runner?.let {
                    saveBlobDownload(activeTab.id, it, url, null, null, activeTab.url)
                }
                else -> {
                    val cookieStr = cookieManagerForTab(activeTab.isIncognito, runner).getCookie(url)
                    val ua = runner?.settings?.userAgentString ?: defaultMobileUa
                    val started = runCatching {
                        DownloadManagerCore.enqueueDownload(
                            url = url,
                            customTitle = null,
                            cookies = cookieStr?.ifBlank { null },
                            userAgent = ua,
                            refererUrl = activeTab.url.takeIf { isHttpUrl(it) },
                            context = context
                        )
                    }.isSuccess
                    Toast.makeText(
                        context,
                        if (started) tr("Saving image…") else tr("Couldn't save this image"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        ModalBottomSheet(
            onDismissRequest = { longPressTarget = null },
            sheetState = linkSheetState
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                if (linkUrl != null) {
                    Text(
                        text = parseHostName(linkUrl).ifBlank { tr("Link Actions") },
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
                    // Side by side when both labels fit, otherwise one above the other: never cut off.
                    AdaptiveButtonRow(modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(
                            onClick = {
                                longPressTarget = null
                                openInNewTab(linkUrl, incognito = activeTab.isIncognito)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("New Tab"), maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = {
                                longPressTarget = null
                                openInNewTab(linkUrl, incognito = true)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("Incognito"), maxLines = 1, softWrap = false)
                        }
                    }
                    Button(
                        onClick = {
                            longPressTarget = null
                            downloadWithPreFlight(linkUrl)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr("Download with Getter"), maxLines = 1, softWrap = false)
                    }
                    // Side by side when both labels fit, otherwise one above the other: never cut off.
                    AdaptiveButtonRow(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                longPressTarget = null
                                SystemFileIntegration.copyToClipboard(context, tr("Link"), linkUrl)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("Copy Link"), maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = {
                                longPressTarget = null
                                SystemFileIntegration.shareWebUrl(context, "", linkUrl)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("Share"), maxLines = 1, softWrap = false)
                        }
                    }
                }

                if (linkUrl != null && imageUrl != null) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                }

                if (imageUrl != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = tr("Image"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (imageIsWeb) {
                        Text(
                            text = imageUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = {
                            longPressTarget = null
                            saveImageNow(imageUrl)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr("Save Image"), maxLines = 1, softWrap = false)
                    }
                    if (imageIsWeb) {
                        AdaptiveButtonRow(modifier = Modifier.fillMaxWidth()) {
                            FilledTonalButton(
                                onClick = {
                                    longPressTarget = null
                                    openInNewTab(imageUrl, incognito = activeTab.isIncognito)
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("Open Image"), maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = {
                                    longPressTarget = null
                                    SystemFileIntegration.copyToClipboard(context, tr("Image URL"), imageUrl)
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("Copy Image URL"), maxLines = 1, softWrap = false)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                longPressTarget = null
                                downloadWithPreFlight(imageUrl)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr("Download with Getter"), maxLines = 1, softWrap = false)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    if (showTextZoomDialog) {
        AlertDialog(
            onDismissRequest = { showTextZoomDialog = false },
            title = { Text(tr("Text Size")) },
            text = {
                Column {
                    TEXT_ZOOM_PRESETS.forEach { percent ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = textZoom == percent,
                                    onClick = {
                                        UserPreferencesManager.setBrowserTextZoom(percent)
                                        showTextZoomDialog = false
                                    }
                                )
                                .padding(vertical = 4.dp)
                        ) {
                            RadioButton(selected = textZoom == percent, onClick = null)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "$percent%",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = MaterialTheme.typography.bodyLarge.fontSize * (percent / 100f)
                                )
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTextZoomDialog = false }) { Text(tr("Close")) }
            }
        )
    }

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
                        text = if (selectedLibraryTab == 1) tr("Bookmarks") else tr("History"),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    if (selectedLibraryTab == 0 && historyEntries.isNotEmpty()) {
                        FilledTonalButton(onClick = { tabManager.clearHistory() }) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("Clear"), maxLines = 1, softWrap = false)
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
                                Text(tr("Add"), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                TabRow(selectedTabIndex = selectedLibraryTab) {
                    Tab(
                        selected = selectedLibraryTab == 0,
                        onClick = { selectedLibraryTab = 0 },
                        text = { AutoFitText(tr("History ({0})", historyEntries.size)) }
                    )
                    Tab(
                        selected = selectedLibraryTab == 1,
                        onClick = { selectedLibraryTab = 1 },
                        text = { AutoFitText(tr("Bookmarks ({0})", bookmarkEntries.size)) }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = libraryQuery,
                    onValueChange = { libraryQuery = it },
                    placeholder = {
                        Text(if (selectedLibraryTab == 1) tr("Search bookmarks…") else tr("Search history…"))
                    },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    trailingIcon = {
                        if (libraryQuery.isNotEmpty()) {
                            IconButton(onClick = { libraryQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = tr("Clear search"), modifier = Modifier.size(18.dp))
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
                                text = if (historyEntries.isEmpty()) tr("No browsing history yet") else tr("No matching pages found"),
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
                                                contentDescription = tr("Remove"),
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
                                    tr("No bookmarks yet. Tap Add or Menu → Bookmark Page to save favorite sites.")
                                } else {
                                    tr("No bookmarks match \"{0}\"", libraryQuery)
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
                                    Text(tr("Add First Bookmark"), maxLines = 1, softWrap = false)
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
                                                contentDescription = tr("Edit Bookmark"),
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
                                                    contentDescription = tr("Bookmark Options"),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                            }
                                            DropdownMenu(
                                                modifier = Modifier.heightIn(max = menuMaxHeight()),
                                                expanded = itemMenuOpen,
                                                onDismissRequest = { itemMenuOpen = false }
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text(tr("Open in New Tab")) },
                                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                                                    onClick = {
                                                        itemMenuOpen = false
                                                        showHistoryModal = false
                                                        tabManager.openTab(url = bm.url, isIncognito = activeTab.isIncognito)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(tr("Copy URL")) },
                                                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                                    onClick = {
                                                        itemMenuOpen = false
                                                        SystemFileIntegration.copyToClipboard(context, tr("Bookmark link"), bm.url)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(tr("Share")) },
                                                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                                    onClick = {
                                                        itemMenuOpen = false
                                                        SystemFileIntegration.shareWebUrl(context, bm.title, bm.url)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(tr("Remove")) },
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

    if (showBookmarkEditorDialog) {
        val isEditing = editingBookmarkId != null
        AlertDialog(
            onDismissRequest = { showBookmarkEditorDialog = false },
            title = { Text(if (isEditing) tr("Edit Bookmark") else tr("Add Bookmark")) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(
                        value = bookmarkTitleDraft,
                        onValueChange = { bookmarkTitleDraft = it },
                        label = { Text(tr("Name")) },
                        placeholder = { Text(tr("e.g. Favorite Site")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bookmarkUrlDraft,
                        onValueChange = {
                            bookmarkUrlDraft = it
                            bookmarkDraftError = null
                        },
                        label = { Text(tr("Web Address (URL)")) },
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
                                if (isEditing) tr("Bookmark updated") else tr("Saved to Bookmarks"),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            bookmarkDraftError = tr("Enter a valid website address (e.g. https://example.com)")
                        }
                    }
                ) {
                    Text(if (isEditing) tr("Save") else tr("Add"), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBookmarkEditorDialog = false }) {
                    Text(tr("Cancel"), maxLines = 1, softWrap = false)
                }
            }
        )
    }

    if (showSearchEngineDialog) {
        AlertDialog(
            onDismissRequest = { showSearchEngineDialog = false },
            title = { Text(tr("Search Engine")) },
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
                                    Toast.makeText(context, tr("Search set to {0}", engine.displayName), Toast.LENGTH_SHORT).show()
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
                    Text(tr("Close"))
                }
            }
        )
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
        AlertDialog(
            onDismissRequest = { leave() },
            icon = {
                Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            },
            title = { Text(tr("Connection not private")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = prompt.host,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(prompt.reason, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = tr("Someone could be trying to read what you send to this site. Only continue for your own devices, like a router or NAS."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { leave() }) { Text(tr("Go Back (Recommended)")) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        sslErrorPrompt = null
                        sslBypassedHosts[prompt.host] = true
                        prompt.handler.proceed()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(tr("Proceed anyway (unsafe)")) }
            }
        )
    }

    httpAuthPrompt?.let { prompt ->
        var authUser by remember(prompt) { mutableStateOf("") }
        var authPassword by remember(prompt) { mutableStateOf("") }
        fun cancelAuth() {
            httpAuthPrompt = null
            httpAuthAttempts.remove(prompt.tabId)
            prompt.handler.cancel()
        }
        fun submitAuth() {
            httpAuthPrompt = null
            httpAuthAttempts[prompt.tabId] = prompt.host
            prompt.handler.proceed(authUser, authPassword)
        }
        AlertDialog(
            onDismissRequest = { cancelAuth() },
            icon = { Icon(Icons.Default.Lock, contentDescription = null) },
            title = { Text(tr("Sign in")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (prompt.realm.isNotBlank()) {
                            tr("{0} asks for a username and password ({1}).", prompt.host, prompt.realm)
                        } else {
                            tr("{0} asks for a username and password.", prompt.host)
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (prompt.isRetry) {
                        Text(
                            text = tr("Wrong username or password. Try again."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    OutlinedTextField(
                        value = authUser,
                        onValueChange = { authUser = it },
                        label = { Text(tr("Username")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = authPassword,
                        onValueChange = { authPassword = it },
                        label = { Text(tr("Password")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitAuth() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = { submitAuth() }) { Text(tr("Sign In")) }
            },
            dismissButton = {
                TextButton(onClick = { cancelAuth() }) { Text(tr("Cancel")) }
            }
        )
    }

    sitePermissionPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = {
                sitePermissionPrompt = null
                prompt.onDeny()
            },
            title = { Text(tr("Allow {0} to use your {1}?", prompt.host.ifBlank { tr("this site") }, prompt.what)) },
            text = {
                Text(
                    tr("Only allow this for sites you trust. You can still say no and keep using the page."),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        sitePermissionPrompt = null
                        prompt.onAllow()
                    }
                ) { Text(tr("Allow")) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        sitePermissionPrompt = null
                        prompt.onDeny()
                    }
                ) { Text(tr("Don't allow")) }
            }
        )
    }

    externalAppPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { externalAppPrompt = null },
            icon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
            title = {
                Text(
                    if (prompt.appLabel.isNullOrBlank()) tr("Open in another app?")
                    else tr("Open in {0}?", prompt.appLabel)
                )
            },
            text = {
                Text(
                    text = if (prompt.sourceHost.isNotBlank()) {
                        tr("{0} wants to open a link outside Getter.", prompt.sourceHost)
                    } else {
                        tr("This page wants to open a link outside Getter.")
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        externalAppPrompt = null
                        try {
                            context.startActivity(prompt.intent)
                        } catch (_: Exception) {
                            Toast.makeText(context, tr("No installed app can open this link"), Toast.LENGTH_SHORT).show()
                        }
                    }
                ) { Text(tr("Open")) }
            },
            dismissButton = {
                TextButton(onClick = { externalAppPrompt = null }) { Text(tr("Cancel")) }
            }
        )
    }

    webSavePrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = {
                webSavePrompt = null
                prompt.onCancel()
            },
            icon = { Icon(Icons.Default.Download, contentDescription = null) },
            title = { Text(tr("Save file?")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = prompt.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    val details = listOfNotNull(
                        prompt.sizeBytes.takeIf { it >= 0L }?.let { MdmFileUtils.formatByteCount(it) },
                        prompt.sourceHost.takeIf { it.isNotBlank() }?.let { tr("from {0}", it) }
                    ).joinToString(" · ")
                    if (details.isNotEmpty()) {
                        Text(
                            text = details,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        webSavePrompt = null
                        prompt.onSave()
                    }
                ) { Text(tr("Save")) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        webSavePrompt = null
                        prompt.onCancel()
                    }
                ) { Text(tr("Cancel")) }
            }
        )
    }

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
                    Text(tr("OK"))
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
                        Text(tr("Cancel"))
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

// Copy / Share / Edit for the page's address, and Paste & Go when the clipboard holds one.
@Composable
private fun OmniboxQuickActions(
    pageUrl: String?,
    showPasteAndGo: Boolean,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onEdit: (String) -> Unit,
    onPasteAndGo: () -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        if (showPasteAndGo) {
            AssistChip(
                onClick = onPasteAndGo,
                label = { Text(tr("Paste & Go"), maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp)) },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            )
        }
        if (pageUrl != null) {
            AssistChip(
                onClick = { onCopy(pageUrl) },
                label = { Text(tr("Copy URL"), maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            AssistChip(
                onClick = { onShare(pageUrl) },
                label = { Text(tr("Share URL"), maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            AssistChip(
                onClick = { onEdit(pageUrl) },
                label = { Text(tr("Edit URL"), maxLines = 1) },
                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TabSwitcherOverlay(
    tabs: List<BrowserTab>,
    activeTabId: String,
    thumbnails: Map<String, ImageBitmap>,
    showIncognito: Boolean,
    onShowIncognitoChange: (Boolean) -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onCloseAll: (incognitoOnly: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val normalTabs = tabs.filterNot { it.isIncognito }
    val incognitoTabs = tabs.filter { it.isIncognito }
    val shownTabs = if (showIncognito) incognitoTabs else normalTabs

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Phones get a compact grid, several cards at once like the tablet layout; a short landscape
        // screen gets wide cards so a whole row fits above the buttons.
        val compactWidth = maxWidth < 600.dp
        val shortHeight = maxHeight < 480.dp
        val outerPadding = if (compactWidth || shortHeight) 12.dp else 16.dp
        val cellMinWidth = when {
            compactWidth -> 132.dp
            shortHeight -> 140.dp
            else -> 160.dp
        }
        val cardSpacing = if (compactWidth || shortHeight) 10.dp else 12.dp
        val thumbnailAspect = when {
            shortHeight -> 1.6f
            compactWidth -> 0.95f
            else -> 0.9f
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(outerPadding)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactWidth) 8.dp else 12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                    SegmentedButton(
                        selected = !showIncognito,
                        onClick = { onShowIncognitoChange(false) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = {}
                    ) {
                        AutoFitText(tr("Tabs ({0})", normalTabs.size))
                    }
                    SegmentedButton(
                        selected = showIncognito,
                        onClick = { onShowIncognitoChange(true) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = {}
                    ) {
                        AutoFitText(tr("Incognito ({0})", incognitoTabs.size))
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = tr("Close"))
                }
            }

            Spacer(modifier = Modifier.height(if (shortHeight) 8.dp else 12.dp))

            if (shownTabs.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = if (showIncognito) Icons.Default.VisibilityOff else Icons.Default.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (showIncognito) tr("No Incognito tabs") else tr("No open tabs"),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // Opens on the tab being shown, like Chrome, even when it is far down a long grid.
                val gridState = rememberLazyGridState(
                    initialFirstVisibleItemIndex = shownTabs.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0)
                )
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(cellMinWidth),
                    horizontalArrangement = Arrangement.spacedBy(cardSpacing),
                    verticalArrangement = Arrangement.spacedBy(cardSpacing),
                    contentPadding = PaddingValues(bottom = if (shortHeight) 8.dp else 16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(shownTabs, key = { it.id }) { tab ->
                        // Not saveable on purpose: a tab brought back with "Undo" has the same key and
                        // must come back in place, not in its swiped-away position.
                        val density = LocalDensity.current
                        val latestOnCloseTab by rememberUpdatedState(onCloseTab)
                        val dismissState = remember(tab.id) {
                            SwipeToDismissBoxState(
                                initialValue = SwipeToDismissBoxValue.Settled,
                                density = density,
                                confirmValueChange = { value ->
                                    if (value != SwipeToDismissBoxValue.Settled) {
                                        latestOnCloseTab(tab.id)
                                        true
                                    } else {
                                        false
                                    }
                                },
                                positionalThreshold = { distance -> distance * 0.4f }
                            )
                        }
                        SwipeToDismissBox(
                            state = dismissState,
                            backgroundContent = {},
                            modifier = Modifier.animateItem()
                        ) {
                            TabCard(
                                tab = tab,
                                isSelected = tab.id == activeTabId,
                                thumbnail = thumbnails[tab.id],
                                thumbnailAspect = thumbnailAspect,
                                onSelect = { onSelectTab(tab.id) },
                                onClose = { onCloseTab(tab.id) }
                            )
                        }
                    }
                }
            }

            // Side by side when both labels fit, otherwise stacked: long translations are never cut off.
            AdaptiveButtonRow(
                spacing = 10.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = { onNewTab(showIncognito) },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = if (shortHeight) 6.dp else 10.dp)
                ) {
                    Icon(
                        imageVector = if (showIncognito) Icons.Default.VisibilityOff else Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (showIncognito) tr("New Incognito Tab") else tr("New Tab"),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                if (shownTabs.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onCloseAll(showIncognito) },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = if (shortHeight) 6.dp else 10.dp)
                    ) {
                        Text(
                            if (showIncognito) tr("Close Incognito Tabs") else tr("Close All"),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
      }
    }
}

@Composable
private fun TabCard(
    tab: BrowserTab,
    isSelected: Boolean,
    thumbnail: ImageBitmap?,
    thumbnailAspect: Float,
    onSelect: () -> Unit,
    onClose: () -> Unit
) {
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
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 2.dp)
            ) {
                if (tab.favicon != null) {
                    Image(
                        bitmap = tab.favicon.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .size(16.dp)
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
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    // Blank pages keep an English placeholder title; show it in the app's language.
                    text = when (tab.title) {
                        "", "New Tab" -> tr("New Tab")
                        "Incognito Tab" -> tr("Incognito Tab")
                        else -> tab.title
                    },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = tr("Close Tab"),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(thumbnailAspect)
                    .padding(horizontal = 6.dp)
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    // No preview yet: a card with the site's name.
                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp)
                    ) {
                        Icon(
                            imageVector = if (tab.isIncognito) Icons.Default.VisibilityOff else Icons.Default.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        // One line that shrinks to fit: a site name never breaks mid-word on a small card.
                        AutoFitText(
                            text = if (BrowserTab.isNewTabUrl(tab.url)) {
                                if (tab.isIncognito) tr("Private Start Page") else tr("Start Page")
                            } else {
                                parseHostName(tab.url).removePrefix("www.").ifBlank { tab.url }
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            minFontSize = 10.sp,
                            ellipsizeStart = !BrowserTab.isNewTabUrl(tab.url)
                        )
                    }
                }
                if (isSelected || tab.desktopMode) {
                    Surface(
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = if (isSelected) tr("ACTIVE") else tr("Desktop"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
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
                                text = tr("Private Incognito Tab"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = tr("Pages you visit here won't be saved to your history or shared cookies."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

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
                        text = tr("Bookmarks"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (bookmarks.isNotEmpty()) {
                        TextButton(onClick = onViewAllBookmarks) {
                            Text(tr("Manage"), maxLines = 1, softWrap = false)
                        }
                    }
                    FilledTonalButton(
                        onClick = onAddBookmark,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(tr("Add"), maxLines = 1, softWrap = false)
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
                            text = tr("Save your favorite websites for 1-tap access anytime."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = tr("Quick Start"),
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
                                        contentDescription = tr("Save {0}", siteName),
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
                                                        contentDescription = tr("Bookmark Menu"),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                                DropdownMenu(
                                                    modifier = Modifier.heightIn(max = menuMaxHeight()),
                                                    expanded = itemMenu,
                                                    onDismissRequest = { itemMenu = false }
                                                ) {
                                                    DropdownMenuItem(
                                                        text = { Text(tr("Open in New Tab")) },
                                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
                                                        onClick = {
                                                            itemMenu = false
                                                            onOpenInNewTab(bm.url)
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text(tr("Edit")) },
                                                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                                        onClick = {
                                                            itemMenu = false
                                                            onEditBookmark(bm)
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text(tr("Copy URL")) },
                                                        leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                                                        onClick = {
                                                            itemMenu = false
                                                            onCopyUrl(bm.url)
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text(tr("Remove")) },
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
                            text = tr("Recent Pages"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(onClick = onViewAllHistory) {
                        Text(tr("History"), maxLines = 1, softWrap = false)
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
            tr("Website address could not be found. Check the spelling or your internet connection.")
        clean.contains("ERR_INTERNET_DISCONNECTED", ignoreCase = true) ->
            tr("You're offline. Reconnect to Wi-Fi or mobile data and try again.")
        clean.contains("ERR_TIMED_OUT", ignoreCase = true) ||
            clean.contains("ERR_CONNECTION_TIMED_OUT", ignoreCase = true) ->
            tr("Connection timed out. The website took too long to respond.")
        clean.contains("ERR_CONNECTION_REFUSED", ignoreCase = true) ->
            tr("The website refused the connection.")
        clean.contains("ERR_CONNECTION_RESET", ignoreCase = true) ||
            clean.contains("ERR_NETWORK_CHANGED", ignoreCase = true) ||
            clean.contains("ERR_ADDRESS_UNREACHABLE", ignoreCase = true) ->
            tr("Network connection was interrupted or the server is unreachable.")
        clean.contains("ERR_SSL", ignoreCase = true) ||
            clean.contains("CERT_", ignoreCase = true) ->
            tr("Could not establish a secure connection to this website.")
        clean.contains("ERR_TOO_MANY_REDIRECTS", ignoreCase = true) ->
            tr("This page redirected too many times.")
        else -> tr("Could not load this web page. Check your connection and try again.")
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

private fun cookieManagerForTab(isIncognito: Boolean, webView: WebView?): CookieManager {
    if (isIncognito && webView != null && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
        runCatching { WebViewCompat.getProfile(webView).cookieManager }.getOrNull()?.let { return it }
    }
    return CookieManager.getInstance()
}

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

private fun isHostWhitelisted(host: String, whitelistedHosts: Set<String>): Boolean =
    ShieldHostRules.isWhitelisted(host, whitelistedHosts)

private fun sslErrorReason(error: SslError?): String = when (error?.primaryError) {
    SslError.SSL_EXPIRED -> tr("The site's security certificate has expired.")
    SslError.SSL_NOTYETVALID -> tr("The site's security certificate isn't valid yet.")
    SslError.SSL_IDMISMATCH -> tr("The security certificate belongs to a different site.")
    SslError.SSL_UNTRUSTED -> tr("The security certificate isn't from a trusted authority.")
    SslError.SSL_DATE_INVALID -> tr("The security certificate's date is invalid.")
    else -> tr("The site's security certificate has a problem.")
}

private fun isPermissionDeclared(context: Context, permission: String): Boolean = runCatching {
    val pm = context.packageManager
    val info = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
    } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    }
    info.requestedPermissions?.contains(permission) == true
}.getOrDefault(false)

// Links meant for another app (whatsapp:, tg:, zoommtg:, …). Web, file and in-page schemes stay in the tab.
private val inTabSchemes = setOf(
    "http", "https", "about", "data", "blob", "javascript", "file", "content",
    "chrome", "view-source", "ws", "wss", "magnet", "tel", "mailto", "sms", "geo"
)

private fun isExternalAppScheme(url: String): Boolean {
    val colon = url.indexOf(':')
    if (colon <= 0) return false
    val scheme = url.substring(0, colon).lowercase(Locale.ROOT)
    if (!scheme.first().isLetter() || scheme.any { !(it.isLetterOrDigit() || it == '+' || it == '-' || it == '.') }) {
        return false
    }
    return scheme !in inTabSchemes
}

// evaluateJavascript hands back JSON: a quoted string, or null.
private fun decodeJsStringResult(raw: String?): String {
    val t = raw?.trim().orEmpty()
    if (t.isEmpty() || t == "null" || t == "undefined") return ""
    if (!t.startsWith("\"")) return t
    return runCatching { org.json.JSONTokener(t).nextValue() as? String }.getOrNull().orEmpty()
}

// A WebView that reports when the page itself is pulled past its top edge (used by pull-to-refresh).
private class GetterWebView(context: Context) : WebView(context) {
    var onTopOverscroll: (() -> Unit)? = null

    override fun onOverScrolled(scrollX: Int, scrollY: Int, clampedX: Boolean, clampedY: Boolean) {
        super.onOverScrolled(scrollX, scrollY, clampedX, clampedY)
        if (clampedY && scrollY <= 0) onTopOverscroll?.invoke()
    }
}

private fun isHttpUrl(url: String): Boolean =
    url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

// Images Getter can save: web addresses, inline data: images and page-made blob: images.
private fun isSavableImageUrl(url: String): Boolean =
    isHttpUrl(url) || url.startsWith("data:image/", ignoreCase = true) || url.startsWith("blob:", ignoreCase = true)

// Small RGB_565 preview of what a page view shows right now, at most THUMBNAIL_WIDTH_PX wide.
private fun captureViewThumbnail(view: View): ImageBitmap? {
    val w = view.width
    val h = view.height
    if (w <= 0 || h <= 0) return null
    return runCatching {
        val scale = THUMBNAIL_WIDTH_PX.toFloat() / w
        val visibleHeight = minOf(h, (w * 1.4f).toInt())
        val outW = THUMBNAIL_WIDTH_PX
        val outH = (visibleHeight * scale).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.scale(scale, scale)
        canvas.translate(-view.scrollX.toFloat(), -view.scrollY.toFloat())
        view.draw(canvas)
        bitmap.asImageBitmap()
    }.getOrNull()
}

// True when the clipboard holds a web address. On Android 12+ this uses the system's own
// classification, so the clipboard text is not read just to decide whether to offer "Paste & Go".
private fun clipboardLooksLikeUrl(context: Context): Boolean {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    return runCatching {
        if (!clipboard.hasPrimaryClip()) return false
        val description = clipboard.primaryClipDescription ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            description.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE &&
                description.getConfidenceScore(TextClassifier.TYPE_URL) >= 0.5f
        } else {
            description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) &&
                clipboardUrlText(context) != null
        }
    }.getOrDefault(false)
}

// The clipboard text as a web address, or null when it isn't one.
private fun clipboardUrlText(context: Context): String? {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val text = runCatching {
        clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    }.getOrNull()?.trim().orEmpty()
    if (text.isEmpty() || text.length > 4_096) return null
    return text.takeIf { isWebUrl(it) && !BrowserTab.isNewTabUrl(it) }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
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

private fun loadAssetText(context: Context, path: String): String {
    return try {
        context.assets.open(path).bufferedReader().use { it.readText() }
    } catch (_: Exception) {
        ""
    }
}

// The cosmetic (ad and cookie-banner) stylesheet as a page script. It adds the style only while
// OPDHost says the Shield is on for the tab's site, and removes it again on a sync.
private fun buildCosmeticFilterScript(css: String): String {
    if (css.isBlank()) return ""
    return buildString {
        appendLine("(function() {")
        appendLine("'use strict';")
        appendLine("var STYLE_ID = '__opd_cosmetic_filters';")
        append("var CSS = ").append(JSONObject.quote(css)).appendLine(";")
        appendLine("function isActive() {")
        appendLine("  try {")
        appendLine("    var host = window.OPDHost;")
        appendLine("    if (!host || typeof host.isCosmeticFilterActive !== 'function') return false;")
        appendLine("    return !!host.isCosmeticFilterActive(window.top === window ? location.href : '');")
        appendLine("  } catch (_) { return false; }")
        appendLine("}")
        appendLine("function sync() {")
        appendLine("  var existing = document.getElementById(STYLE_ID);")
        appendLine("  if (!isActive()) { if (existing) existing.remove(); return; }")
        appendLine("  if (existing) return;")
        appendLine("  var root = document.head || document.documentElement;")
        appendLine("  if (!root) return;")
        appendLine("  var el = document.createElement('style');")
        appendLine("  el.id = STYLE_ID;")
        appendLine("  el.textContent = CSS;")
        appendLine("  root.appendChild(el);")
        appendLine("}")
        appendLine("window.__opdSyncCosmeticFilter = sync;")
        appendLine("sync();")
        appendLine("if (!window.__opdCosmeticFilterHooked) {")
        appendLine("  window.__opdCosmeticFilterHooked = true;")
        appendLine("  document.addEventListener('DOMContentLoaded', sync, true);")
        appendLine("  window.addEventListener('load', sync, true);")
        appendLine("}")
        appendLine("})();")
    }
}

private fun loadAssetScript(context: Context, name: String): String {
    return try {
        context.assets.open("scripts/$name").bufferedReader().use { it.readText() }
    } catch (_: Exception) {
        ""
    }
}

// Wraps the Normal and Strict popup scripts so each page picks one when it starts, from the
// mode the app reports. Both are self-contained IIFEs and share the same "already active" flag.
private fun buildPopupDefuserScript(normalJs: String, strictJs: String): String {
    if (normalJs.isBlank() || strictJs.isBlank()) return normalJs.ifBlank { strictJs }
    return buildString {
        appendLine("(function() {")
        appendLine("var opdStrict = false;")
        append("try { opdStrict = !!(window.OPDHost && typeof window.OPDHost.isStrictPopupMode === 'function' && ")
        appendLine("window.OPDHost.isStrictPopupMode(location.href)); } catch (_) {}")
        appendLine("if (opdStrict) {")
        appendLine(strictJs)
        appendLine("} else {")
        appendLine(normalJs)
        appendLine("}")
        appendLine("})();")
    }
}

private fun popupModeTitle(mode: PopupBlockMode): String = when (mode) {
    PopupBlockMode.OFF -> tr("Disable")
    PopupBlockMode.NORMAL -> tr("Normal")
    PopupBlockMode.STRICT -> tr("Strict")
}

private fun popupModeDescription(mode: PopupBlockMode): String = when (mode) {
    PopupBlockMode.OFF -> tr("No popup or trap blocking. Ads are still blocked while Shield is on.")
    PopupBlockMode.NORMAL -> tr("Blocks ad popups, invisible overlays and hijacked taps; real links, sign-in and download popups still open")
    PopupBlockMode.STRICT -> tr("Blocks every popup and redirect that is not clearly safe. Some sign-in or download pages may need a trusted site.")
}

// "Block Transparent Traps & Popups": a header that opens a small drawer with the three modes.
@Composable
private fun PopupModeDrawer(
    mode: PopupBlockMode,
    controlsEnabled: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSelect: (PopupBlockMode) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val effectiveMode = if (controlsEnabled) mode else PopupBlockMode.OFF
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = controlsEnabled, onClick = onToggleExpanded)
                .padding(vertical = 6.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Block Transparent Traps & Popups"),
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = if (controlsEnabled) {
                        popupModeDescription(mode)
                    } else {
                        tr("Disabled automatically while Shield is OFF or site is allowed")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = when {
                    !controlsEnabled || effectiveMode == PopupBlockMode.OFF -> colors.surfaceContainerHighest
                    effectiveMode == PopupBlockMode.STRICT -> colors.tertiaryContainer
                    else -> colors.primaryContainer
                },
                contentColor = when {
                    !controlsEnabled || effectiveMode == PopupBlockMode.OFF -> colors.onSurfaceVariant
                    effectiveMode == PopupBlockMode.STRICT -> colors.onTertiaryContainer
                    else -> colors.onPrimaryContainer
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                ) {
                    Text(
                        text = popupModeTitle(effectiveMode),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Icon(
                        imageVector = if (expanded && controlsEnabled) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = expanded && controlsEnabled) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    PopupBlockMode.entries.forEach { option ->
                        val selected = option == mode
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(option) }
                                .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                        ) {
                            RadioButton(selected = selected, onClick = { onSelect(option) })
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = popupModeTitle(option),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) colors.primary else colors.onSurface
                                    )
                                    if (option == PopupBlockMode.NORMAL) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = tr("Recommended"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = popupModeDescription(option),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// Same page apart from the #fragment: a link like href="#" names no destination of its own.
private fun isSameDocumentUrl(url: String, pageUrl: String): Boolean {
    if (url.isBlank() || pageUrl.isBlank()) return false
    return url.substringBefore('#').trimEnd('/').equals(pageUrl.substringBefore('#').trimEnd('/'), ignoreCase = true)
}

@Composable
private fun BlockedOpenPill(
    notice: BlockedOpenNotice?,
    onAllow: (BlockedOpenNotice) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Keeps the last notice on screen while the exit animation runs.
    var shown by remember { mutableStateOf(notice) }
    if (notice != null) shown = notice
    AnimatedVisibility(
        visible = notice != null,
        enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
        exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
        modifier = modifier
    ) {
        val current = shown ?: return@AnimatedVisibility
        val host = parseHostName(current.url)
        // Follows the selected app theme (surface, outline and accent), like Getter's other cards.
        val colors = MaterialTheme.colorScheme
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerHighest,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.outline),
            shadowElevation = 6.dp,
            modifier = Modifier.widthIn(max = 480.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = if (current.kind == BlockedOpenKind.NAVIGATION) tr("Link blocked") else tr("Popup blocked"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (host.isNotBlank()) {
                        Text(
                            text = host,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(4.dp))
                TextButton(
                    onClick = { onAllow(current) },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.primary),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Text(tr("Allow once"), maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = tr("Dismiss"),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

// Web SQL is deprecated, but some older sites still use it, so normal tabs keep it on.
@Suppress("DEPRECATION")
private fun WebSettings.setWebSqlEnabled(enabled: Boolean) {
    databaseEnabled = enabled
}
