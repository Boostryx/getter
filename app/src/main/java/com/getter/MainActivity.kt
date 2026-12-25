package com.getter

import com.getter.ui.components.menuMaxHeight
import com.getter.ui.components.AutoFitText
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items as staggeredItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.EnergySavingsLeaf
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import com.getter.service.DownloadForegroundService
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.AppIntegrityGuard
import com.getter.core.AppLanguage
import com.getter.core.I18n
import com.getter.core.AppUpdateManager
import com.getter.core.AppUpdateRelease
import com.getter.core.AppUpdateState
import com.getter.core.BackgroundPermissionsHelper
import com.getter.core.DeleteActionPreference
import com.getter.core.DnsOverHttpsResolver
import com.getter.core.DnsProvider
import com.getter.core.DownloadCategory
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadScheduler
import com.getter.core.DownloadStatus
import com.getter.core.DownloadTask
import com.getter.core.DuplicateMatch
import com.getter.core.MdmFileUtils
import com.getter.core.OemBackgroundSettings
import com.getter.core.NetworkSnapshot
import com.getter.core.ProxyType
import com.getter.core.SegmentSnapshot
import com.getter.core.SystemFileIntegration
import com.getter.core.TransferPriority
import com.getter.core.TorrentEncryptionMode
import com.getter.core.FileSafetyScanner
import com.getter.core.FileScanReport
import com.getter.core.SafetyVerdict
import com.getter.core.UserPreferencesManager
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.TorrentFileHelper
import com.getter.torrent.TorrentParseState
import com.getter.torrent.TorrentStatusState
import com.getter.torrent.TorrentTask
import com.getter.ui.components.AddDownloadUrlDialog
import com.getter.ui.components.LanguagePickerDialog
import com.getter.ui.components.LanguageSettingsRow
import com.getter.ui.components.AddTorrentPreFlightDialog
import com.getter.ui.components.AddTorrentSourceDialog
import com.getter.ui.components.BackgroundReliabilitySettingsCard
import com.getter.ui.components.BandwidthPriorityPermissionDialog
import com.getter.ui.components.BandwidthPrioritySettingsCard
import com.getter.ui.components.BatchImportDialog
import com.getter.ui.components.BatteryOptimizationTipBanner
import com.getter.ui.components.ClipboardGrabberBanner
import com.getter.ui.components.DataSaverSettingsCard
import com.getter.ui.components.DirectStreamPrepDialog
import com.getter.ui.components.DownloadDetailsBottomSheet
import com.getter.ui.components.DownloadSchedulerDialog
import com.getter.ui.components.DownloadTaskCard
import com.getter.ui.components.DualOptionDeleteDialog
import com.getter.ui.components.DuplicateDownloadConfirmDialog
import com.getter.ui.components.FirstRunSetupDialog
import com.getter.ui.components.buildFirstRunSetupSteps
import com.getter.ui.components.FreeNightDataDialog
import com.getter.ui.components.GlobalSpeedLimitDialog
import com.getter.ui.components.MultiDeleteConfirmDialog
import com.getter.ui.components.NerdModeToggleButton
import com.getter.ui.components.PowerNetworkSettingsContent
import com.getter.ui.components.PreFlightDownloadDialog
import com.getter.ui.components.PriorityPickerDialog
import com.getter.ui.components.RawHeadersDialog
import com.getter.ui.components.RedownloadConfirmDialog
import com.getter.ui.components.RenameDownloadDialog
import com.getter.ui.components.SaveLocationSelectorRow
import com.getter.ui.components.ScheduleDownloadDialog
import com.getter.ui.components.ScheduleStatusBanner
import com.getter.ui.components.TorrentDeleteDialog
import com.getter.ui.components.TorrentDetailsBottomSheet
import com.getter.ui.components.TorrentStreamBufferingDialog
import com.getter.ui.components.TorrentVlcStreamingTipDialog
import com.getter.ui.components.VLC_PACKAGE_NAME
import com.getter.ui.components.FileSafetyReportDialog
import com.getter.ui.components.FileSafetySettingsCard
import com.getter.ui.components.HarmfulFileOpenWarningDialog
import com.getter.ui.components.SettingsTopSupportCard
import com.getter.ui.components.SupportAndDonateDialog
import com.getter.browser.BrowserTab
import com.getter.ui.components.TorrentSettingsCard
import com.getter.ui.components.TorrentsScreen
import com.getter.ui.screens.BrowserNavigationRequest
import com.getter.ui.screens.BrowserScreen
import com.getter.ui.theme.AppFontFamily
import com.getter.ui.theme.AppThemeStyle
import com.getter.ui.theme.GetterTheme
import com.getter.ui.theme.LocalTransferCardSize
import com.getter.ui.theme.TransferCardSize
import com.getter.ui.theme.fontFamilyForChoice
import com.getter.ui.theme.parseHexColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.getter.core.tr
import com.getter.core.trDynamic
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.lifecycle.lifecycleScope
import com.getter.core.AppIcon
import com.getter.ui.components.AppIconPicker
import com.getter.ui.components.AppNavigationRail

enum class AppDestination(
    private val labelSource: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val iconSize: Dp = 24.dp
) {
    DOWNLOADS("Downloads", Icons.Filled.Download, Icons.Outlined.Download, 24.dp),
    TORRENTS("Torrents", Icons.Filled.Hub, Icons.Outlined.Hub, 20.dp),
    BROWSER("Browser", Icons.Filled.Language, Icons.Outlined.Language, 24.dp),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings, 24.dp);

    val label: String get() = tr(labelSource)
}

/**
 * Material 3 sizes the selected-tab pill from the icon slot, so every destination gets the same 24dp slot
 * and smaller glyphs are centred inside it. Without this the Torrents pill came out smaller than the rest.
 */
@Composable
internal fun NavDestinationIcon(destination: AppDestination, selected: Boolean, tint: Color = LocalContentColor.current) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(NAV_ICON_SLOT)
    ) {
        Icon(
            imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
            contentDescription = destination.label,
            tint = tint,
            modifier = Modifier.size(destination.iconSize)
        )
    }
}

private val NAV_ICON_SLOT = 24.dp

enum class DownloadSortOrder(private val labelSource: String) {
    NEWEST("Newest first"),
    NAME("Name A–Z"),
    SIZE("Largest size"),
    PROGRESS("Progress"),
    PRIORITY_HIGH_FIRST("Priority: High to Low"),
    PRIORITY_LOW_FIRST("Priority: Low to High");

    val label: String get() = tr(labelSource)
}

data class PreFlightRequest(
    val url: String,
    val suggestedName: String? = null,
    val initialNameIsUserProvided: Boolean = false,
    val cookies: String? = null,
    val userAgent: String? = null,
    val refererUrl: String? = null,
    val fromBrowser: Boolean = false
)

data class IncomingTorrentRequest(
    val magnetOrUrl: String? = null,
    val contentUri: Uri? = null,
    val cookies: String? = null,
    val userAgent: String? = null
)

private data class DuplicateConfirmationState(
    val duplicateMatch: DuplicateMatch,
    val onProceedAnyway: () -> Unit,
    val onRedownloadExisting: (() -> Unit)? = null
)

data class NotificationCancelRequest(val taskIds: List<String>)

class AppActivity : ComponentActivity() {
    private val _pendingSharedPreFlight = MutableStateFlow<PreFlightRequest?>(null)
    private val _pendingTorrentRequest = MutableStateFlow<IncomingTorrentRequest?>(null)
    private val _pendingCancelRequest = MutableStateFlow<NotificationCancelRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val integrityVerdict = AppIntegrityGuard.verify(applicationContext)
        UserPreferencesManager.init(applicationContext)
        I18n.init(applicationContext)
        I18n.onSystemLocaleChanged(applicationContext)

        FileSafetyScanner.init(applicationContext)
        DownloadManagerCore.init(applicationContext)
        TorrentEngineManager.init(applicationContext)
        com.getter.browser.BrowserDnsProxy.start()

        // On first launch the setup checklist asks for notifications together with everything else.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && UserPreferencesManager.backgroundOnboardingShown.value) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        handleIncomingSharedIntent(intent)

        enableEdgeToEdge()
        setContent {
            val themeStyle by UserPreferencesManager.themeStyle.collectAsStateWithLifecycle()
            val fontChoice by UserPreferencesManager.fontFamily.collectAsStateWithLifecycle()
            val transferCardSize by UserPreferencesManager.transferCardSize.collectAsStateWithLifecycle()
            val customThemePrimaryHex by UserPreferencesManager.customThemePrimaryHex.collectAsStateWithLifecycle()
            val customThemeIsDark by UserPreferencesManager.customThemeIsDark.collectAsStateWithLifecycle()
            val customPrimaryColor = remember(customThemePrimaryHex) { parseHexColor(customThemePrimaryHex) }
            val pendingShared by _pendingSharedPreFlight.asStateFlow().collectAsStateWithLifecycle()
            val pendingTorrent by _pendingTorrentRequest.asStateFlow().collectAsStateWithLifecycle()
            val pendingCancel by _pendingCancelRequest.asStateFlow().collectAsStateWithLifecycle()

            GetterTheme(
                themeStyle = themeStyle,
                fontChoice = fontChoice,
                customPrimary = customPrimaryColor,
                customIsDark = customThemeIsDark
            ) {
                var showUnofficialNotice by rememberSaveable { mutableStateOf(!integrityVerdict.isTrusted) }
                CompositionLocalProvider(LocalTransferCardSize provides transferCardSize) {
                    GetterAppShell(
                        themeStyle = themeStyle,
                        fontChoice = fontChoice,
                        customThemePrimaryHex = customThemePrimaryHex,
                        customThemeIsDark = customThemeIsDark,
                        incomingSharedRequest = pendingShared,
                        onConsumeSharedRequest = { _pendingSharedPreFlight.value = null },
                        incomingTorrentRequest = pendingTorrent,
                        onConsumeTorrentRequest = { _pendingTorrentRequest.value = null },
                        incomingCancelRequest = pendingCancel,
                        onConsumeCancelRequest = { _pendingCancelRequest.value = null }
                    )
                }
                if (showUnofficialNotice) {
                    AlertDialog(
                        onDismissRequest = { showUnofficialNotice = false },
                        title = { Text(tr("Unofficial build")) },
                        text = {
                            Text(
                                tr("This copy of Getter wasn't signed with the official Getter key. That's fine if you built it yourself. If you got it from somewhere else, it may have been changed, so install the official version from the Getter releases page instead.")
                            )
                        },
                        confirmButton = {
                            Button(onClick = { showUnofficialNotice = false }) {
                                Text(tr("Got it"))
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            lifecycleScope.launch(Dispatchers.IO) { AppIcon.sync(applicationContext) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingSharedIntent(intent)
    }

    private fun handleIncomingSharedIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            DownloadForegroundService.ACTION_CONFIRM_CANCEL -> {
                val ids = (intent.getStringArrayListExtra(DownloadForegroundService.EXTRA_TASK_IDS)
                    ?: arrayListOf())
                    .ifEmpty {
                        listOfNotNull(
                            intent.getStringExtra(DownloadForegroundService.EXTRA_TASK_ID)
                                ?.takeIf { !it.startsWith("torrent:") }
                        )
                    }
                if (ids.isNotEmpty()) {
                    _pendingCancelRequest.value = NotificationCancelRequest(ids)
                }
                intent.action = null
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                val uriStr = uri.toString()
                val mime = intent.type.orEmpty()
                when {
                    uri.scheme.equals("magnet", ignoreCase = true) || TorrentFileHelper.isMagnetUri(uriStr) -> {
                        _pendingTorrentRequest.value = IncomingTorrentRequest(magnetOrUrl = uriStr)
                    }
                    mime.equals("application/x-bittorrent", ignoreCase = true) ||
                        uri.scheme.equals("content", ignoreCase = true) ||
                        uri.scheme.equals("file", ignoreCase = true) ||
                        uriStr.endsWith(".torrent", ignoreCase = true) -> {
                        if (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) {
                            _pendingTorrentRequest.value = IncomingTorrentRequest(magnetOrUrl = uriStr)
                        } else {
                            _pendingTorrentRequest.value = IncomingTorrentRequest(contentUri = uri)
                        }
                    }
                }
            }
            Intent.ACTION_SEND -> {
                if (intent.type == "text/plain") {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    val sharedSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() }
                    val magnet = TorrentFileHelper.extractMagnetFromText(sharedText)
                    if (!magnet.isNullOrBlank()) {
                        _pendingTorrentRequest.value = IncomingTorrentRequest(magnetOrUrl = magnet)
                        return
                    }
                    val candidateUrl = MdmFileUtils.extractAllHttpUrlsFromText(sharedText).firstOrNull()
                        ?: MdmFileUtils.extractCandidateHttpUrlFromText(sharedText)
                    if (!candidateUrl.isNullOrBlank()) {
                        if (TorrentFileHelper.isTorrentUrl(candidateUrl)) {
                            _pendingTorrentRequest.value = IncomingTorrentRequest(magnetOrUrl = candidateUrl)
                        } else {
                            _pendingSharedPreFlight.value = PreFlightRequest(
                                url = candidateUrl,
                                suggestedName = sharedSubject
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GetterAppShell(
    themeStyle: AppThemeStyle,
    fontChoice: AppFontFamily,
    customThemePrimaryHex: String = "#AB47BC",
    customThemeIsDark: Boolean = true,
    incomingSharedRequest: PreFlightRequest?,
    onConsumeSharedRequest: () -> Unit,
    incomingTorrentRequest: IncomingTorrentRequest? = null,
    onConsumeTorrentRequest: () -> Unit = {},
    incomingCancelRequest: NotificationCancelRequest? = null,
    onConsumeCancelRequest: () -> Unit = {}
) {
    var notificationCancelRequest by remember { mutableStateOf<NotificationCancelRequest?>(null) }
    var currentDestination by rememberSaveable { mutableStateOf(AppDestination.DOWNLOADS) }
    var browserInitialized by rememberSaveable { mutableStateOf(false) }
    var showAddDownloadDialog by rememberSaveable { mutableStateOf(false) }
    var mediaFinderUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddTorrentSourceDialog by rememberSaveable { mutableStateOf(false) }
    var showBatchImportDialog by rememberSaveable { mutableStateOf(false) }
    var batchImportInitialInput by rememberSaveable { mutableStateOf("") }
    var showSpeedLimitDialog by rememberSaveable { mutableStateOf(false) }
    var showSchedulerDialog by rememberSaveable { mutableStateOf(false) }
    var showFreeNightDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteAllConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var pendingBrowserNavigation by remember { mutableStateOf<BrowserNavigationRequest?>(null) }

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val haptics = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val downloads by DownloadManagerCore.activeDownloads.collectAsStateWithLifecycle()
    val liveSegmentsMap by DownloadManagerCore.liveSegments.collectAsStateWithLifecycle()
    val refreshingTaskId by DownloadManagerCore.refreshingTaskId.collectAsStateWithLifecycle()
    val scheduleBannerText by DownloadManagerCore.scheduleBannerText.collectAsStateWithLifecycle()
    val networkSnapshot by DownloadManagerCore.networkState.collectAsStateWithLifecycle()
    val torrents by TorrentEngineManager.torrents.collectAsStateWithLifecycle()
    val torrentEngineError by TorrentEngineManager.engineError.collectAsStateWithLifecycle()

    val maxConnections by UserPreferencesManager.maxThreadsPerTask.collectAsStateWithLifecycle()
    val maxConcurrentDownloads by UserPreferencesManager.maxConcurrentDownloads.collectAsStateWithLifecycle()
    val wifiOnlyDownloads by UserPreferencesManager.wifiOnlyDownloads.collectAsStateWithLifecycle()
    val pauseOnMeteredData by UserPreferencesManager.pauseOnMeteredData.collectAsStateWithLifecycle()
    val dailyCellularCapMb by UserPreferencesManager.dailyCellularCapMb.collectAsStateWithLifecycle()
    val dailyCellularUsedBytes by UserPreferencesManager.dailyCellularUsedBytes.collectAsStateWithLifecycle()
    val perTaskCellularCapMb by UserPreferencesManager.perTaskCellularCapMb.collectAsStateWithLifecycle()
    val freeNightDataEnabled by UserPreferencesManager.freeNightDataEnabled.collectAsStateWithLifecycle()
    val freeNightStartMinute by UserPreferencesManager.freeNightStartMinute.collectAsStateWithLifecycle()
    val freeNightEndMinute by UserPreferencesManager.freeNightEndMinute.collectAsStateWithLifecycle()
    val autoResumeOnReconnect by UserPreferencesManager.autoResumeOnReconnect.collectAsStateWithLifecycle()
    val autoRefreshExpiredLinks by UserPreferencesManager.autoRefreshExpiredLinks.collectAsStateWithLifecycle()
    val batteryPromptDismissed by UserPreferencesManager.batteryPromptDismissed.collectAsStateWithLifecycle()
    val downloadDirectory by UserPreferencesManager.downloadDirectory.collectAsStateWithLifecycle()
    val downloadDirectoryTreeUri by UserPreferencesManager.downloadDirectoryTreeUri.collectAsStateWithLifecycle()
    val deletePref by UserPreferencesManager.deleteActionPreference.collectAsStateWithLifecycle()
    val clipboardGrabberEnabled by UserPreferencesManager.clipboardGrabberEnabled.collectAsStateWithLifecycle()
    val nerdModeEnabled by UserPreferencesManager.nerdModeEnabled.collectAsStateWithLifecycle()
    val showFilePreviews by UserPreferencesManager.showFilePreviews.collectAsStateWithLifecycle()
    val batterySaverEnabled by UserPreferencesManager.batterySaverEnabled.collectAsStateWithLifecycle()
    val smartDuplicateDetection by UserPreferencesManager.smartDuplicateDetection.collectAsStateWithLifecycle()
    val preallocateDiskSpace by UserPreferencesManager.preallocateDiskSpace.collectAsStateWithLifecycle()
    val nativeSafetyScanEnabled by UserPreferencesManager.nativeSafetyScanEnabled.collectAsStateWithLifecycle()
    val bandwidthPriorityMode by UserPreferencesManager.bandwidthPriorityMode.collectAsStateWithLifecycle()
    val safetyReports by FileSafetyScanner.scanReports.collectAsStateWithLifecycle()
    var safetyReportTask by remember { mutableStateOf<DownloadTask?>(null) }
    var harmfulOpenWarningTask by remember { mutableStateOf<DownloadTask?>(null) }
    var pendingDirectStreamVlcTipTask by remember { mutableStateOf<DownloadTask?>(null) }
    val vlcStreamTipDismissed by UserPreferencesManager.torrentVlcTipDismissed.collectAsStateWithLifecycle()
    fun openDownloadWithSafetyGuard(item: DownloadTask) {
        val report = safetyReports[FileSafetyScanner.downloadKey(item.id)]
        if (report?.verdict == SafetyVerdict.DANGEROUS) {
            harmfulOpenWarningTask = item
        } else {
            SystemFileIntegration.openDownloadedFile(context, item)
        }
    }
    fun launchLiveStreamWithVlcTip(item: DownloadTask) {
        if (!vlcStreamTipDismissed) {
            pendingDirectStreamVlcTipTask = item
        } else {
            DownloadManagerCore.streamMediaDownload(context, item.id, VLC_PACKAGE_NAME)
        }
    }

    val torrentMaxDownloadKbps by UserPreferencesManager.torrentMaxDownloadKbps.collectAsStateWithLifecycle()
    val torrentMaxUploadKbps by UserPreferencesManager.torrentMaxUploadKbps.collectAsStateWithLifecycle()
    val torrentStopSeedingAtRatioOne by UserPreferencesManager.torrentStopSeedingAtRatioOne.collectAsStateWithLifecycle()
    val torrentStopSeedingOnMobileData by UserPreferencesManager.torrentStopSeedingOnMobileData.collectAsStateWithLifecycle()
    val torrentEnableDht by UserPreferencesManager.torrentEnableDht.collectAsStateWithLifecycle()
    val torrentEnablePex by UserPreferencesManager.torrentEnablePex.collectAsStateWithLifecycle()
    val torrentEnableLsd by UserPreferencesManager.torrentEnableLsd.collectAsStateWithLifecycle()
    val torrentPeerCountries by UserPreferencesManager.torrentPeerCountries.collectAsStateWithLifecycle()
    val torrentEncryptionMode by UserPreferencesManager.torrentEncryptionMode.collectAsStateWithLifecycle()
    val torrentDefaultSequential by UserPreferencesManager.torrentDefaultSequential.collectAsStateWithLifecycle()
    val torrentAutoExportToPublicDownloads by UserPreferencesManager.torrentAutoExportToPublicDownloads.collectAsStateWithLifecycle()
    val torrentAutoInjectPublicTrackers by UserPreferencesManager.torrentAutoInjectPublicTrackers.collectAsStateWithLifecycle()
    val torrentPublicTrackers by UserPreferencesManager.torrentPublicTrackers.collectAsStateWithLifecycle()
    val torrentTrackersUpdatedAtMs by UserPreferencesManager.torrentTrackersUpdatedAtMs.collectAsStateWithLifecycle()
    val torrentDhtNodeCount by TorrentEngineManager.dhtNodeCount.collectAsStateWithLifecycle()
    val torrentHasSavedDhtState by TorrentEngineManager.hasSavedDhtState.collectAsStateWithLifecycle()

    val globalSpeedLimitKbps by UserPreferencesManager.globalSpeedLimitKbps.collectAsStateWithLifecycle()
    val throttleOnlyOnMetered by UserPreferencesManager.throttleOnlyOnMetered.collectAsStateWithLifecycle()
    val schedulerEnabled by UserPreferencesManager.schedulerEnabled.collectAsStateWithLifecycle()
    val schedulerStartMinute by UserPreferencesManager.schedulerStartMinute.collectAsStateWithLifecycle()
    val schedulerEndMinute by UserPreferencesManager.schedulerEndMinute.collectAsStateWithLifecycle()
    val dnsProvider by UserPreferencesManager.dnsProvider.collectAsStateWithLifecycle()
    val proxyType by UserPreferencesManager.proxyType.collectAsStateWithLifecycle()
    val proxyHost by UserPreferencesManager.proxyHost.collectAsStateWithLifecycle()
    val proxyPort by UserPreferencesManager.proxyPort.collectAsStateWithLifecycle()
    val proxyUsername by UserPreferencesManager.proxyUsername.collectAsStateWithLifecycle()
    val proxyPassword by UserPreferencesManager.proxyPassword.collectAsStateWithLifecycle()
    val realDebridApiKey by UserPreferencesManager.realDebridApiKey.collectAsStateWithLifecycle()
    val allDebridApiKey by UserPreferencesManager.allDebridApiKey.collectAsStateWithLifecycle()
    val appUpdateState by AppUpdateManager.state.collectAsStateWithLifecycle()
    val autoCheckAppUpdates by UserPreferencesManager.autoCheckAppUpdates.collectAsStateWithLifecycle()
    val lastAppUpdateCheckAtMs by UserPreferencesManager.lastAppUpdateCheckAtMs.collectAsStateWithLifecycle()
    var showAppUpdateDialog by remember { mutableStateOf(false) }
    var lastAutoPromptedVersion by rememberSaveable { mutableStateOf("") }
    var showSupportDonateDialog by remember { mutableStateOf(false) }

    var isBatteryUnrestricted by remember {
        mutableStateOf(BackgroundPermissionsHelper.isIgnoringBatteryOptimizations(context))
    }
    var canScheduleExactAlarms by remember {
        mutableStateOf(BackgroundPermissionsHelper.canScheduleExactAlarms(context))
    }
    var isDataUnrestricted by remember {
        mutableStateOf(BackgroundPermissionsHelper.hasUnrestrictedDataAccess(context))
    }
    var areNotificationsEnabled by remember {
        mutableStateOf(BackgroundPermissionsHelper.areNotificationsEnabled(context))
    }
    // The phone maker's own background setting (Xiaomi Autostart, vivo background power, ...), if this phone has one.
    val oemGuide = remember { OemBackgroundSettings.guide() }
    var oemAutostartAllowed by remember { mutableStateOf(OemBackgroundSettings.autostartAllowed(context)) }
    val oemBackgroundAck by UserPreferencesManager.oemBackgroundAck.collectAsStateWithLifecycle()
    val oemAcknowledged = remember(oemBackgroundAck) { OemBackgroundSettings.isAcknowledged() }
    val oemNeedsAttention = oemGuide != null && when (oemAutostartAllowed) {
        true -> false
        false -> true
        null -> !oemAcknowledged
    }
    val resumeInterruptedTransfers by UserPreferencesManager.resumeInterruptedTransfers.collectAsStateWithLifecycle()
    var showBandwidthPriorityPermissionDialog by remember { mutableStateOf(false) }
    var showFirstInstallBgPermissionDialog by rememberSaveable { mutableStateOf(false) }

    var pendingPreFlight by remember { mutableStateOf<PreFlightRequest?>(null) }
    var torrentParseState by remember { mutableStateOf<TorrentParseState>(TorrentParseState.Idle) }
    var torrentParseJob by remember { mutableStateOf<Job?>(null) }
    var selectedTorrentForDetails by remember { mutableStateOf<TorrentTask?>(null) }
    var torrentPendingDelete by remember { mutableStateOf<TorrentTask?>(null) }
    var taskPendingDeleteDialog by remember { mutableStateOf<DownloadTask?>(null) }
    var selectedTaskForDetails by remember { mutableStateOf<DownloadTask?>(null) }
    var taskForRawHeaders by remember { mutableStateOf<DownloadTask?>(null) }
    var detectedClipboardUrl by remember { mutableStateOf<String?>(null) }
    var pendingDuplicate by remember { mutableStateOf<DuplicateConfirmationState?>(null) }
    var pendingTorrentDuplicate by remember { mutableStateOf<TorrentTask?>(null) }
    var torrentToSchedule by remember { mutableStateOf<TorrentTask?>(null) }
    var taskToSchedule by remember { mutableStateOf<DownloadTask?>(null) }

    fun isTrustedCloudFilePage(rawUrl: String): Boolean {
        val host = runCatching { android.net.Uri.parse(rawUrl).host?.lowercase(java.util.Locale.ROOT).orEmpty() }
            .getOrDefault("")
        return UserPreferencesManager.DEFAULT_TRUSTED_CLOUD_HOSTS.any { cloud ->
            host == cloud || host.endsWith(".$cloud")
        }
    }

    fun launchTorrentParse(
        magnetOrUrl: String? = null,
        contentUri: Uri? = null,
        cookies: String? = null,
        userAgent: String? = null
    ) {
        torrentParseJob?.cancel()
        if (smartDuplicateDetection && !magnetOrUrl.isNullOrBlank() && TorrentFileHelper.isMagnetUri(magnetOrUrl)) {
            val existing = TorrentFileHelper.extractInfoHashFromMagnet(magnetOrUrl)?.let { TorrentEngineManager.findTorrent(it) }
            if (existing != null) {
                torrentParseState = TorrentParseState.Idle
                pendingTorrentDuplicate = existing
                return
            }
        }
        val label = when {
            contentUri != null -> contentUri.lastPathSegment ?: tr("Local .torrent file")
            !magnetOrUrl.isNullOrBlank() && TorrentFileHelper.isMagnetUri(magnetOrUrl) ->
                TorrentFileHelper.extractDisplayNameFromMagnet(magnetOrUrl)
            !magnetOrUrl.isNullOrBlank() ->
                magnetOrUrl.substringAfterLast('/').substringBefore('?').ifBlank { tr("Remote .torrent") }
            else -> tr("Torrent")
        }
        torrentParseState = TorrentParseState.Parsing(
            sourceLabel = label,
            rawMagnetUri = magnetOrUrl
        )
        torrentParseJob = scope.launch {
            val result = TorrentEngineManager.parseTorrentSource(
                context = context,
                magnetOrUrl = magnetOrUrl,
                contentUri = contentUri,
                cookies = cookies,
                userAgent = userAgent,
                onStageUpdate = { stage ->
                    scope.launch(kotlinx.coroutines.Dispatchers.Main) {
                        val cur = torrentParseState
                        if (cur is TorrentParseState.Parsing) {
                            torrentParseState = cur.copy(stageText = stage)
                        }
                    }
                }
            )
            torrentParseState = result.fold(
                onSuccess = { preview ->
                    val existing = if (smartDuplicateDetection) TorrentEngineManager.findTorrent(preview.infoHash) else null
                    if (existing != null) {
                        pendingTorrentDuplicate = existing
                        TorrentParseState.Idle
                    } else {
                        TorrentParseState.Ready(preview)
                    }
                },
                onFailure = { err ->
                    TorrentParseState.Error(
                        message = err.message?.ifBlank { tr("Unable to parse torrent metadata") }
                            ?: tr("Unable to parse torrent metadata"),
                        rawMagnetUri = magnetOrUrl?.takeIf { TorrentFileHelper.isMagnetUri(it) }
                    )
                }
            )
        }
    }

    val torrentFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            launchTorrentParse(contentUri = uri)
        }
    }

    fun openTorrentFilePicker() {
        runCatching {
            torrentFilePicker.launch(
                arrayOf("application/x-bittorrent", "application/octet-stream", "*/*")
            )
        }.onFailure {
            Toast.makeText(context, tr("Unable to open file picker"), Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(incomingSharedRequest) {
        if (incomingSharedRequest != null) {
            val sharedUrl = incomingSharedRequest.url
            // A shared YouTube/Reddit/Vimeo page isn't a file: open the quality picker for it.
            if (sharedUrl.startsWith("http", ignoreCase = true) &&
                com.getter.media.MediaSniffer.isVideoPageUrl(sharedUrl)
            ) {
                mediaFinderUrl = sharedUrl
            } else {
                pendingPreFlight = incomingSharedRequest
            }
            onConsumeSharedRequest()
            currentDestination = AppDestination.DOWNLOADS
        }
    }

    LaunchedEffect(incomingCancelRequest) {
        if (incomingCancelRequest != null) {
            notificationCancelRequest = incomingCancelRequest
            onConsumeCancelRequest()
        }
    }

    LaunchedEffect(incomingTorrentRequest) {
        if (incomingTorrentRequest != null) {
            currentDestination = AppDestination.TORRENTS
            launchTorrentParse(
                magnetOrUrl = incomingTorrentRequest.magnetOrUrl,
                contentUri = incomingTorrentRequest.contentUri,
                cookies = incomingTorrentRequest.cookies,
                userAgent = incomingTorrentRequest.userAgent
            )
            onConsumeTorrentRequest()
        }
    }

    LaunchedEffect(currentDestination) {
        if (currentDestination == AppDestination.BROWSER) {
            browserInitialized = true
        }
    }

    LaunchedEffect(autoCheckAppUpdates) {
        if (autoCheckAppUpdates) {
            AppUpdateManager.checkForUpdates(context, manual = false)
        }
    }

    LaunchedEffect(Unit) {
        if (!UserPreferencesManager.backgroundOnboardingShown.value) {
            delay(1_200L)
            isBatteryUnrestricted = BackgroundPermissionsHelper.isIgnoringBatteryOptimizations(context)
            isDataUnrestricted = BackgroundPermissionsHelper.hasUnrestrictedDataAccess(context)
            areNotificationsEnabled = BackgroundPermissionsHelper.areNotificationsEnabled(context)
            oemAutostartAllowed = OemBackgroundSettings.autostartAllowed(context)
            val anyMissing = buildFirstRunSetupSteps(context).any { !it.isGranted() }
            val hasBlockingModal = pendingPreFlight != null ||
                torrentParseState != TorrentParseState.Idle
            if (!UserPreferencesManager.backgroundOnboardingShown.value &&
                !hasBlockingModal &&
                anyMissing
            ) {
                showFirstInstallBgPermissionDialog = true
            }
        }
    }

    LaunchedEffect(appUpdateState) {
        val cur = appUpdateState
        if (cur is AppUpdateState.Available) {
            if (!cur.fromAutoCheck || lastAutoPromptedVersion != cur.release.versionName) {
                lastAutoPromptedVersion = cur.release.versionName
                showAppUpdateDialog = true
            }
        }
    }

    BackHandler(enabled = torrentParseState != TorrentParseState.Idle) {
        torrentParseJob?.cancel()
        torrentParseState = TorrentParseState.Idle
    }

    BackHandler(enabled = currentDestination != AppDestination.DOWNLOADS) {
        currentDestination = AppDestination.DOWNLOADS
    }

    val latestDownloadsForClipboard by rememberUpdatedState(downloads)
    val latestTorrentsForClipboard by rememberUpdatedState(torrents)
    DisposableEffect(lifecycleOwner, clipboardGrabberEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && clipboardGrabberEnabled) {
                val clipUrl = SystemFileIntegration.inspectClipboardForDownloadableUrl(context)
                if (!clipUrl.isNullOrBlank()) {
                    val alreadyInDownloads = latestDownloadsForClipboard.any { it.url.equals(clipUrl, ignoreCase = true) }
                    val clipMagnetHash = if (TorrentFileHelper.isMagnetUri(clipUrl)) {
                        TorrentFileHelper.extractInfoHashFromMagnet(clipUrl)
                    } else null
                    val alreadyInTorrents = clipMagnetHash != null &&
                        latestTorrentsForClipboard.any { it.infoHash.equals(clipMagnetHash, ignoreCase = true) }
                    val previouslyIgnored = UserPreferencesManager.getLastIgnoredClipboardUrl() == clipUrl
                    if (!alreadyInDownloads && !alreadyInTorrents && !previouslyIgnored) {
                        detectedClipboardUrl = clipUrl
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isBatteryUnrestricted = BackgroundPermissionsHelper.isIgnoringBatteryOptimizations(context)
                canScheduleExactAlarms = BackgroundPermissionsHelper.canScheduleExactAlarms(context)
                isDataUnrestricted = BackgroundPermissionsHelper.hasUnrestrictedDataAccess(context)
                areNotificationsEnabled = BackgroundPermissionsHelper.areNotificationsEnabled(context)
                oemAutostartAllowed = OemBackgroundSettings.autostartAllowed(context)
                // Opening Getter resets Android's background time limit, so anything it paused, or anything a
                // killed process left behind, can run again.
                com.getter.service.ForegroundServiceLauncher.onAppForegrounded(context)
                DownloadManagerCore.resumePendingBackgroundWork(resumeInterrupted = true, resumeTimeLimited = true)
                TorrentEngineManager.resumeDeferred(resumeInterrupted = true, resumeTimeLimited = true)
            } else if (event == Lifecycle.Event.ON_STOP) {
                TorrentEngineManager.saveDhtSessionState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val refreshTargetTask = remember(downloads, refreshingTaskId) {
        refreshingTaskId?.let { id -> downloads.firstOrNull { it.id == id } }
    }

    val liveDetailsTask = remember(downloads, selectedTaskForDetails?.id) {
        selectedTaskForDetails?.id?.let { id -> downloads.firstOrNull { it.id == id } }
    }

    val liveDetailsTorrent = remember(torrents, selectedTorrentForDetails?.infoHash) {
        selectedTorrentForDetails?.infoHash?.let { hash ->
            torrents.firstOrNull { it.infoHash == hash }
        }
    }

    fun handleDeleteRequest(task: DownloadTask) {
        when (deletePref) {
            DeleteActionPreference.ASK_ALWAYS -> taskPendingDeleteDialog = task
            DeleteActionPreference.REMOVE_FROM_LIST_ONLY -> {
                DownloadManagerCore.deleteDownload(task.id, deleteFileFromDisk = false)
            }
            DeleteActionPreference.DELETE_WITH_FILE -> {
                DownloadManagerCore.deleteDownload(task.id, deleteFileFromDisk = true)
            }
        }
    }

    fun openUrlInBrowser(url: String) {
        pendingBrowserNavigation = BrowserNavigationRequest(url = url)
        browserInitialized = true
        currentDestination = AppDestination.BROWSER
    }

    fun triggerRefreshFlow(task: DownloadTask) {
        val targetReferer = DownloadManagerCore.refreshPageUrlFor(task) ?: "https://www.google.com"
        DownloadManagerCore.setPendingRefreshTask(task.id)
        openUrlInBrowser(url = targetReferer)
    }

    val useNavigationRail = configuration.screenWidthDp >= 600
    val railCutoutInsets = WindowInsets.displayCutout.only(WindowInsetsSides.Start)
    // A fullscreen page video in the browser takes the whole screen: no rail or bottom bar.
    var browserVideoFullscreen by remember { mutableStateOf(false) }
    val hideAppNavigation = browserVideoFullscreen && currentDestination == AppDestination.BROWSER
    // Scrolling down a page tucks the browser's toolbars away; the phone's bottom bar steps aside with them.
    var browserChromeCollapsed by remember { mutableStateOf(false) }
    val tuckBottomBar = browserChromeCollapsed && currentDestination == AppDestination.BROWSER

    Row(modifier = Modifier.fillMaxSize()) {
        if (useNavigationRail && !hideAppNavigation) {
            AppNavigationRail(
                selected = currentDestination,
                onSelect = { destination ->
                    if (currentDestination != destination) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentDestination = destination
                    }
                },
                // In landscape the camera cutout can sit on the rail's side: the rail covers it, so the
                // screens beside it don't need an empty strip of their own.
                windowInsets = NavigationRailDefaults.windowInsets.union(railCutoutInsets),
                showAction = currentDestination == AppDestination.DOWNLOADS || currentDestination == AppDestination.TORRENTS
            ) {
                val isTorrentsTab = currentDestination == AppDestination.TORRENTS
                FloatingActionButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (isTorrentsTab) {
                            showAddTorrentSourceDialog = true
                        } else {
                            showAddDownloadDialog = true
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = if (isTorrentsTab) tr("Add Torrent") else tr("New Download"),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        Scaffold(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (useNavigationRail && !hideAppNavigation) {
                        Modifier.consumeWindowInsets(railCutoutInsets.union(WindowInsets.systemBars.only(WindowInsetsSides.Start)))
                    } else {
                        Modifier
                    }
                ),
            containerColor = MaterialTheme.colorScheme.background,
            // System bars without the side camera cutout (Android 10 counts the cutout as part of the bars).
            // The cutout is handled per screen below: the browser runs under it edge to edge, other screens pad
            // for it on their own background, so it never shows as an empty strip.
            contentWindowInsets = WindowInsets.systemBars.exclude(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
            bottomBar = {
                if (!useNavigationRail && !hideAppNavigation) {
                    AnimatedVisibility(
                        visible = !tuckBottomBar,
                        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
                    ) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 0.dp
                    ) {
                        AppDestination.entries.forEach { destination ->
                            val selected = currentDestination == destination
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (currentDestination != destination) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentDestination = destination
                                    }
                                },
                                alwaysShowLabel = false,
                                label = null,
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                icon = {
                                    NavDestinationIcon(destination = destination, selected = selected)
                                }
                            )
                        }
                    }
                    }
                }
            },
            floatingActionButton = {
                AnimatedVisibility(
                    visible = !useNavigationRail && (
                        currentDestination == AppDestination.DOWNLOADS ||
                            currentDestination == AppDestination.TORRENTS
                        ),
                    enter = fadeIn() + scaleIn(initialScale = 0.88f),
                    exit = fadeOut() + scaleOut(targetScale = 0.88f)
                ) {
                    val isTorrentsTab = currentDestination == AppDestination.TORRENTS
                    FloatingActionButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (isTorrentsTab) {
                                showAddTorrentSourceDialog = true
                            } else {
                                showAddDownloadDialog = true
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = if (isTorrentsTab) tr("Add Torrent") else tr("New Download")
                            )
                            Text(
                                text = if (isTorrentsTab) tr("Add Torrent") else tr("New URL"),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                if (browserInitialized) {
                    val isBrowserActive = currentDestination == AppDestination.BROWSER
                    // The browser runs edge to edge in landscape and keeps its own buttons clear of a camera cutout.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (hideAppNavigation) Modifier
                                else Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Vertical))
                            )
                            .alpha(if (isBrowserActive) 1f else 0f)
                            .zIndex(if (isBrowserActive) 1f else 0f)
                    ) {
                        BrowserScreen(
                            isVisible = isBrowserActive,
                            navigationRequest = pendingBrowserNavigation,
                            onConsumeNavigationRequest = { pendingBrowserNavigation = null },
                            initialUrl = BrowserTab.DEFAULT_HOME_URL,
                            refreshTargetTask = refreshTargetTask,
                            onCancelRefreshMode = {
                                DownloadManagerCore.setPendingRefreshTask(null)
                            },
                            onFullscreenChanged = { browserVideoFullscreen = it },
                            onChromeCollapsedChanged = { browserChromeCollapsed = it },
                            onRedirectToBatchDownload = { urls ->
                                batchImportInitialInput = urls.joinToString("\n")
                                showBatchImportDialog = true
                            },
                            onOpenTorrentSource = { source, cookies, userAgent ->
                                launchTorrentParse(
                                    magnetOrUrl = source,
                                    cookies = cookies.ifBlank { null },
                                    userAgent = userAgent.ifBlank { null }
                                )
                            },
                            onStartDownload = { title, url, _, cookies, userAgent, refererUrl ->
                                val matchedExisting = DownloadManagerCore.tryRefreshOrMatchExpiredTask(
                                    explicitTaskId = refreshingTaskId,
                                    capturedFileName = title,
                                    newUrl = url,
                                    refererUrl = refererUrl.ifBlank { null },
                                    cookies = cookies.ifBlank { null },
                                    userAgent = userAgent.ifBlank { null }
                                )
                                if (matchedExisting) {
                                    Toast.makeText(
                                        context,
                                        tr("Link refreshed & resumed"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    currentDestination = AppDestination.DOWNLOADS
                                } else {
                                    pendingPreFlight = PreFlightRequest(
                                        url = url,
                                        suggestedName = title.ifBlank { null },
                                        cookies = cookies.ifBlank { null },
                                        userAgent = userAgent.ifBlank { null },
                                        refererUrl = refererUrl.ifBlank { null },
                                        fromBrowser = true
                                    )
                                }
                            }
                        )
                    }
                }

                if (currentDestination != AppDestination.BROWSER) {
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(2f)
                    ) {
                        Box(modifier = Modifier.fillMaxSize().displayCutoutPadding()) {
                            if (currentDestination == AppDestination.DOWNLOADS) {
                    DownloadsScreen(
                        downloads = downloads,
                        liveSegmentsMap = liveSegmentsMap,
                        networkSnapshot = networkSnapshot,
                        showBatteryTip = !isBatteryUnrestricted && !batteryPromptDismissed,
                        onRequestBatteryExemption = {
                            BackgroundPermissionsHelper.openBatteryOptimizationPrompt(context)
                        },
                        onDismissBatteryTip = {
                            UserPreferencesManager.setBatteryPromptDismissed(true)
                        },
                        nerdModeEnabled = nerdModeEnabled,
                        onToggleNerdMode = { UserPreferencesManager.setNerdModeEnabled(!nerdModeEnabled) },
                        showFilePreviews = showFilePreviews,
                        scheduleBannerText = scheduleBannerText,
                        globalSpeedLimitKbps = globalSpeedLimitKbps,
                        detectedClipboardUrl = detectedClipboardUrl,
                        onDownloadClipboardUrl = { url ->
                            UserPreferencesManager.setLastIgnoredClipboardUrl(url)
                            detectedClipboardUrl = null
                            if (TorrentFileHelper.isMagnetUri(url) || TorrentFileHelper.isTorrentUrl(url)) {
                                currentDestination = AppDestination.TORRENTS
                                launchTorrentParse(magnetOrUrl = url)
                            } else {
                                pendingPreFlight = PreFlightRequest(url = url)
                            }
                        },
                        onDismissClipboardBanner = { url ->
                            UserPreferencesManager.setLastIgnoredClipboardUrl(url)
                            detectedClipboardUrl = null
                        },
                        onTogglePauseResume = { id ->
                            val item = downloads.find { it.id == id }
                            if (item != null) {
                                if (item.status == DownloadStatus.DOWNLOADING ||
                                    item.status == DownloadStatus.QUEUED ||
                                    item.status == DownloadStatus.MERGING
                                ) {
                                    DownloadManagerCore.pauseDownload(id)
                                } else {
                                    DownloadManagerCore.resumeDownload(id)
                                }
                            }
                        },
                        onRequestDeleteTask = { item -> handleDeleteRequest(item) },
                        onRefreshExpiredTask = { item -> triggerRefreshFlow(item) },
                        onOpenFile = { item -> openDownloadWithSafetyGuard(item) },
                        safetyReports = safetyReports,
                        onClickSafetyBadge = { item -> safetyReportTask = item },
                        onShareFile = { item -> SystemFileIntegration.shareDownloadedFile(context, item) },
                        onOpenFolder = { item -> SystemFileIntegration.openContainingFolder(context, item) },
                        onOpenDetails = { item -> selectedTaskForDetails = item },
                        onViewHeaders = { item -> taskForRawHeaders = item },
                        onStreamMedia = { item -> launchLiveStreamWithVlcTip(item) },
                        onOpenNewUrlDialog = { showAddDownloadDialog = true },
                        onOpenBatchImport = { showBatchImportDialog = true },
                        onOpenSpeedLimitDialog = { showSpeedLimitDialog = true },
                        onOpenSchedulerDialog = { showSchedulerDialog = true },
                        onOpenBrowser = { currentDestination = AppDestination.BROWSER },
                        batterySaverEnabled = batterySaverEnabled,
                        onRequestDeleteAll = { showDeleteAllConfirmDialog = true }
                    )
                }

                if (currentDestination == AppDestination.TORRENTS) {
                    TorrentsScreen(
                        torrents = torrents,
                        engineError = torrentEngineError,
                        networkSnapshot = networkSnapshot,
                        nerdModeEnabled = nerdModeEnabled,
                        onToggleNerdMode = { UserPreferencesManager.setNerdModeEnabled(!nerdModeEnabled) },
                        batterySaverEnabled = batterySaverEnabled,
                        onOpenAddMagnet = { showAddTorrentSourceDialog = true },
                        onPickTorrentFile = { openTorrentFilePicker() },
                        onPauseResume = { item ->
                            if (item.status.isActiveTransfer) {
                                TorrentEngineManager.pauseTorrent(item.infoHash)
                            } else {
                                TorrentEngineManager.resumeTorrent(item.infoHash, bypassMobilePolicy = true)
                            }
                        },
                        onToggleSequential = { item, enabled ->
                            TorrentEngineManager.toggleSequentialDownload(item.infoHash, enabled)
                            Toast.makeText(
                                context,
                                if (enabled) tr("Sequential streaming enabled") else tr("Sequential streaming off"),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onPlayMedia = { item, fileItem ->
                            TorrentEngineManager.streamOrOpenTorrentFile(context, item.infoHash, fileItem)
                        },
                        onOpenDetails = { item -> selectedTorrentForDetails = item },
                        onRequestDelete = { item -> torrentPendingDelete = item },
                        onPauseAll = {
                            TorrentEngineManager.pauseAllActive()
                            Toast.makeText(context, tr("Paused all active torrents"), Toast.LENGTH_SHORT).show()
                        },
                        onResumeAll = {
                            TorrentEngineManager.resumeAllPaused()
                            Toast.makeText(context, tr("Resumed paused torrents"), Toast.LENGTH_SHORT).show()
                        },
                        onBatchPause = { hashes -> TorrentEngineManager.pauseTorrents(hashes) },
                        onBatchResume = { hashes -> TorrentEngineManager.resumeTorrents(hashes) },
                        onBatchDelete = { hashes, deleteFiles -> TorrentEngineManager.deleteTorrents(hashes, deleteFiles) },
                        onBatchForceRecheck = { hashes -> TorrentEngineManager.forceRecheckTorrents(hashes) },
                        onBatchSetSequential = { hashes, enabled -> TorrentEngineManager.setSequentialForTorrents(hashes, enabled) },
                        scheduleBannerText = scheduleBannerText,
                        onOpenSchedulerDialog = { showSchedulerDialog = true }
                    )
                }

                if (currentDestination == AppDestination.SETTINGS) {
                    SettingsScreen(
                        themeStyle = themeStyle,
                        onThemeStyleChange = { UserPreferencesManager.setThemeStyle(it) },
                        fontChoice = fontChoice,
                        onFontChoiceChange = { UserPreferencesManager.setFontFamily(it) },
                        transferCardSize = LocalTransferCardSize.current,
                        onTransferCardSizeChange = { UserPreferencesManager.setTransferCardSize(it) },
                        customThemePrimaryHex = customThemePrimaryHex,
                        customThemeIsDark = customThemeIsDark,
                        onCustomThemeChange = { hex, isDark ->
                            UserPreferencesManager.setCustomThemeConfig(hex, isDark)
                            UserPreferencesManager.setThemeStyle(AppThemeStyle.CUSTOM)
                        },
                        showFilePreviews = showFilePreviews,
                        onShowFilePreviewsChange = { UserPreferencesManager.setShowFilePreviews(it) },
                        nerdModeEnabled = nerdModeEnabled,
                        onNerdModeChange = { UserPreferencesManager.setNerdModeEnabled(it) },
                        maxConnections = maxConnections,
                        onMaxConnectionsChange = { UserPreferencesManager.setMaxThreadsPerTask(it) },
                        maxConcurrentDownloads = maxConcurrentDownloads,
                        onMaxConcurrentChange = { count ->
                            UserPreferencesManager.setMaxConcurrentDownloads(count)
                            TorrentEngineManager.applyEngineSettings()
                        },
                        batterySaverEnabled = batterySaverEnabled,
                        onBatterySaverChange = { enabled ->
                            UserPreferencesManager.setBatterySaverEnabled(enabled)
                            TorrentEngineManager.applyEngineSettings()
                        },
                        smartDuplicateDetection = smartDuplicateDetection,
                        onSmartDuplicateDetectionChange = { UserPreferencesManager.setSmartDuplicateDetection(it) },
                        preallocateDiskSpace = preallocateDiskSpace,
                        onPreallocateDiskSpaceChange = { UserPreferencesManager.setPreallocateDiskSpace(it) },
                        nativeSafetyScanEnabled = nativeSafetyScanEnabled,
                        onNativeSafetyScanChange = { UserPreferencesManager.setNativeSafetyScanEnabled(it) },
                        cachedSafetyReportsCount = safetyReports.size,
                        onClearSafetyReports = {
                            FileSafetyScanner.clearAllReports()
                            Toast.makeText(context, tr("Cleared safety scan history"), Toast.LENGTH_SHORT).show()
                        },
                        bandwidthPriorityMode = bandwidthPriorityMode,
                        isDataUnrestricted = isDataUnrestricted,
                        onBandwidthPriorityToggle = { desired ->
                            if (desired) {
                                if (!isDataUnrestricted || !isBatteryUnrestricted) {
                                    showBandwidthPriorityPermissionDialog = true
                                } else {
                                    UserPreferencesManager.setBandwidthPriorityMode(true)
                                    TorrentEngineManager.applyEngineSettings()
                                    Toast.makeText(context, tr("Bandwidth Priority Mode enabled"), Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                UserPreferencesManager.setBandwidthPriorityMode(false)
                                TorrentEngineManager.applyEngineSettings()
                            }
                        },
                        onRequestUnrestrictedData = {
                            BackgroundPermissionsHelper.openUnrestrictedDataPrompt(context)
                        },
                        isBatteryUnrestricted = isBatteryUnrestricted,
                        canScheduleExactAlarms = canScheduleExactAlarms,
                        autoResumeOnReconnect = autoResumeOnReconnect,
                        autoRefreshExpiredLinks = autoRefreshExpiredLinks,
                        onRequestBatteryExemption = {
                            BackgroundPermissionsHelper.openBatteryOptimizationPrompt(context)
                        },
                        onRequestExactAlarms = {
                            BackgroundPermissionsHelper.openExactAlarmSettings(context)
                        },
                        onAutoResumeChange = { enabled ->
                            UserPreferencesManager.setAutoResumeOnReconnect(enabled)
                            DownloadManagerCore.onNetworkOrPolicyChanged()
                            TorrentEngineManager.onNetworkOrPolicyChanged()
                        },
                        onAutoRefreshLinksChange = { enabled ->
                            UserPreferencesManager.setAutoRefreshExpiredLinks(enabled)
                        },
                        oemGuide = oemGuide,
                        oemAutostartAllowed = oemAutostartAllowed,
                        oemAcknowledged = oemAcknowledged,
                        onOpenOemSettings = { OemBackgroundSettings.open(context) },
                        onOemAcknowledgedChange = { done -> OemBackgroundSettings.setAcknowledged(done) },
                        resumeInterruptedTransfers = resumeInterruptedTransfers,
                        onResumeInterruptedChange = { UserPreferencesManager.setResumeInterruptedTransfers(it) },
                        wifiOnlyDownloads = wifiOnlyDownloads,
                        onWifiOnlyChange = { enabled ->
                            UserPreferencesManager.setWifiOnlyDownloads(enabled)
                            DownloadManagerCore.onNetworkOrPolicyChanged()
                            TorrentEngineManager.onNetworkOrPolicyChanged()
                        },
                        pauseOnMeteredData = pauseOnMeteredData,
                        onPauseOnMeteredChange = { enabled ->
                            UserPreferencesManager.setPauseOnMeteredData(enabled)
                            DownloadManagerCore.onNetworkOrPolicyChanged()
                            TorrentEngineManager.onNetworkOrPolicyChanged()
                        },
                        dailyCellularCapMb = dailyCellularCapMb,
                        dailyCellularUsedBytes = dailyCellularUsedBytes,
                        onDailyCapChange = { capMb ->
                            UserPreferencesManager.setDailyCellularCapMb(capMb)
                            DownloadManagerCore.onNetworkOrPolicyChanged()
                            TorrentEngineManager.onNetworkOrPolicyChanged()
                        },
                        onResetDailyUsage = {
                            UserPreferencesManager.resetDailyCellularUsage()
                            DownloadManagerCore.onNetworkOrPolicyChanged()
                            TorrentEngineManager.onNetworkOrPolicyChanged()
                            Toast.makeText(context, tr("Daily mobile counter reset"), Toast.LENGTH_SHORT).show()
                        },
                        perTaskCellularCapMb = perTaskCellularCapMb,
                        onPerTaskCapChange = { capMb ->
                            UserPreferencesManager.setPerTaskCellularCapMb(capMb)
                            DownloadManagerCore.onNetworkOrPolicyChanged()
                        },
                        freeNightDataEnabled = freeNightDataEnabled,
                        freeNightStartMinute = freeNightStartMinute,
                        freeNightEndMinute = freeNightEndMinute,
                        onFreeNightToggle = { enabled ->
                            UserPreferencesManager.setFreeNightDataConfig(
                                enabled = enabled,
                                startMinute = freeNightStartMinute,
                                endMinute = freeNightEndMinute
                            )
                            DownloadScheduler.syncScheduleAlarms(context)
                            DownloadManagerCore.onNetworkOrPolicyChanged()
                            TorrentEngineManager.onNetworkOrPolicyChanged()
                        },
                        onOpenFreeNightDialog = { showFreeNightDialog = true },
                        onTurnOffAllDataLimits = {
                            UserPreferencesManager.disableAllMobileDataLimits()
                            DownloadScheduler.syncScheduleAlarms(context)
                            DownloadManagerCore.onNetworkOrPolicyChanged()
                            TorrentEngineManager.onNetworkOrPolicyChanged()
                            Toast.makeText(context, tr("All mobile data limits turned off"), Toast.LENGTH_SHORT).show()
                        },
                        downloadDirectory = downloadDirectory,
                        downloadDirectoryTreeUri = downloadDirectoryTreeUri,
                        onSelectDownloadFolder = { path, treeUri ->
                            UserPreferencesManager.setDownloadDirectorySelection(path, treeUri)
                        },
                        onResetDownloadDirectory = { UserPreferencesManager.resetDownloadDirectory() },
                        deletePreference = deletePref,
                        onResetDeletePreference = {
                            UserPreferencesManager.resetDeleteActionPreference()
                            Toast.makeText(context, tr("Confirmation prompt restored"), Toast.LENGTH_SHORT).show()
                        },
                        clipboardGrabberEnabled = clipboardGrabberEnabled,
                        onClipboardGrabberChange = { UserPreferencesManager.setClipboardGrabberEnabled(it) },
                        globalSpeedLimitKbps = globalSpeedLimitKbps,
                        throttleOnlyOnMetered = throttleOnlyOnMetered,
                        onOpenSpeedLimitDialog = { showSpeedLimitDialog = true },
                        onThrottleMeteredChange = { enabled ->
                            UserPreferencesManager.setThrottleOnlyOnMetered(enabled)
                            DownloadManagerCore.refreshDynamicRateLimits()
                        },
                        schedulerEnabled = schedulerEnabled,
                        schedulerStartMinute = schedulerStartMinute,
                        schedulerEndMinute = schedulerEndMinute,
                        onSchedulerToggle = { enabled ->
                            UserPreferencesManager.setSchedulerConfig(enabled, schedulerStartMinute, schedulerEndMinute)
                            DownloadScheduler.syncScheduleAlarms(context)
                            DownloadManagerCore.refreshSchedulerState()
                        },
                        onOpenSchedulerDialog = { showSchedulerDialog = true },
                        dnsProvider = dnsProvider,
                        onDnsProviderChange = { provider ->
                            UserPreferencesManager.setDnsProvider(provider)
                            DnsOverHttpsResolver.clearCache()
                            Toast.makeText(context, tr("DNS set to {0}", provider.displayName), Toast.LENGTH_SHORT).show()
                        },
                        proxyType = proxyType,
                        proxyHost = proxyHost,
                        proxyPort = proxyPort,
                        proxyUsername = proxyUsername,
                        proxyPassword = proxyPassword,
                        onSaveProxyConfig = { type, host, port, user, pass ->
                            UserPreferencesManager.setProxyConfig(type, host, port, user, pass)
                            TorrentEngineManager.applyEngineSettings()
                            Toast.makeText(
                                context,
                                if (type == ProxyType.DIRECT) tr("Direct connection enabled") else tr("{0} proxy saved", type.displayName),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        realDebridApiKey = realDebridApiKey,
                        allDebridApiKey = allDebridApiKey,
                        onSaveRealDebridKey = { key ->
                            UserPreferencesManager.setRealDebridApiKey(key)
                            Toast.makeText(
                                context,
                                if (key.isBlank()) tr("Real-Debrid token cleared") else tr("Real-Debrid token saved"),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onSaveAllDebridKey = { key ->
                            UserPreferencesManager.setAllDebridApiKey(key)
                            Toast.makeText(
                                context,
                                if (key.isBlank()) tr("AllDebrid key cleared") else tr("AllDebrid key saved"),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        torrentMaxDownloadKbps = torrentMaxDownloadKbps,
                        torrentMaxUploadKbps = torrentMaxUploadKbps,
                        torrentStopSeedingAtRatioOne = torrentStopSeedingAtRatioOne,
                        torrentStopSeedingOnMobileData = torrentStopSeedingOnMobileData,
                        torrentEnableDht = torrentEnableDht,
                        torrentEnablePex = torrentEnablePex,
                        torrentEnableLsd = torrentEnableLsd,
                        torrentPeerCountries = torrentPeerCountries,
                        torrentEncryptionMode = torrentEncryptionMode,
                        torrentDefaultSequential = torrentDefaultSequential,
                        onTorrentMaxDownloadKbpsChange = { kbps ->
                            UserPreferencesManager.setTorrentMaxDownloadKbps(kbps)
                            TorrentEngineManager.applyEngineSettings()
                        },
                        onTorrentMaxUploadKbpsChange = { kbps ->
                            UserPreferencesManager.setTorrentMaxUploadKbps(kbps)
                            TorrentEngineManager.applyEngineSettings()
                        },
                        onTorrentStopSeedingAtRatioOneChange = { enabled ->
                            UserPreferencesManager.setTorrentStopSeedingAtRatioOne(enabled)
                            TorrentEngineManager.onNetworkOrPolicyChanged()
                        },
                        onTorrentStopSeedingOnMobileDataChange = { enabled ->
                            UserPreferencesManager.setTorrentStopSeedingOnMobileData(enabled)
                            TorrentEngineManager.onNetworkOrPolicyChanged()
                        },
                        onTorrentEnableDhtChange = { enabled ->
                            UserPreferencesManager.setTorrentEnableDht(enabled)
                            TorrentEngineManager.applyEngineSettings()
                        },
                        onTorrentEnablePexChange = { enabled ->
                            UserPreferencesManager.setTorrentEnablePex(enabled)
                            TorrentEngineManager.applyEngineSettings()
                        },
                        onTorrentEnableLsdChange = { enabled ->
                            UserPreferencesManager.setTorrentEnableLsd(enabled)
                            TorrentEngineManager.applyEngineSettings()
                        },
                        onTorrentPeerCountriesChange = { enabled ->
                            UserPreferencesManager.setTorrentPeerCountries(enabled)
                        },
                        onTorrentEncryptionModeChange = { mode ->
                            UserPreferencesManager.setTorrentEncryptionMode(mode)
                            TorrentEngineManager.applyEngineSettings()
                        },
                        onTorrentDefaultSequentialChange = { enabled ->
                            UserPreferencesManager.setTorrentDefaultSequential(enabled)
                        },
                        torrentAutoExportToPublicDownloads = torrentAutoExportToPublicDownloads,
                        torrentAutoInjectPublicTrackers = torrentAutoInjectPublicTrackers,
                        torrentPublicTrackerCount = torrentPublicTrackers.size,
                        torrentTrackersUpdatedAtMs = torrentTrackersUpdatedAtMs,
                        torrentDhtNodeCount = torrentDhtNodeCount,
                        torrentHasSavedDhtState = torrentHasSavedDhtState,
                        onTorrentAutoExportChange = { enabled ->
                            UserPreferencesManager.setTorrentAutoExportToPublicDownloads(enabled)
                        },
                        onTorrentAutoInjectTrackersChange = { enabled ->
                            UserPreferencesManager.setTorrentAutoInjectPublicTrackers(enabled)
                        },
                        onUpdatePublicTrackers = {
                            TorrentEngineManager.refreshPublicTrackersList()
                        },
                        onSaveDhtStateNow = {
                            TorrentEngineManager.saveDhtSessionState()
                        },
                        onClearDhtState = {
                            TorrentEngineManager.clearDhtSessionState()
                        },
                        autoCheckAppUpdates = autoCheckAppUpdates,
                        onAutoCheckAppUpdatesChange = { enabled ->
                            UserPreferencesManager.setAutoCheckAppUpdates(enabled)
                        },
                        appUpdateState = appUpdateState,
                        lastAppUpdateCheckAtMs = lastAppUpdateCheckAtMs,
                        onCheckAppUpdatesNow = {
                            scope.launch {
                                AppUpdateManager.checkForUpdates(context, manual = true)
                                when (val res = AppUpdateManager.state.value) {
                                    is AppUpdateState.UpToDate -> {
                                        Toast.makeText(
                                            context,
                                            tr("Getter v{0} is up to date", BuildConfig.VERSION_NAME),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    is AppUpdateState.Available,
                                    is AppUpdateState.ReadyToInstall -> {
                                        showAppUpdateDialog = true
                                    }
                                    is AppUpdateState.Error -> {
                                        Toast.makeText(context, trDynamic(res.message), Toast.LENGTH_LONG).show()
                                    }
                                    else -> Unit
                                }
                            }
                        },
                        onOpenAppUpdateDialog = { showAppUpdateDialog = true },
                        onOpenSupportDonateDialog = { showSupportDonateDialog = true }
                    )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDownloadDialog) {
        AddDownloadUrlDialog(
            onDismiss = { showAddDownloadDialog = false },
            onContinueToPreFlight = { url, customFileName, referer ->
                showAddDownloadDialog = false
                pendingPreFlight = PreFlightRequest(
                    url = url,
                    suggestedName = customFileName.ifBlank { null },
                    initialNameIsUserProvided = customFileName.isNotBlank(),
                    refererUrl = referer.ifBlank { null }
                )
            },
            onOpenTorrentSource = { torrentSrc ->
                showAddDownloadDialog = false
                launchTorrentParse(magnetOrUrl = torrentSrc)
            },
            onOpenBatchImport = {
                showAddDownloadDialog = false
                showBatchImportDialog = true
            },
            onFindVideo = { url ->
                showAddDownloadDialog = false
                mediaFinderUrl = url
            }
        )
    }

    mediaFinderUrl?.let { findUrl ->
        val findCookies = remember(findUrl) {
            runCatching { android.webkit.CookieManager.getInstance().getCookie(findUrl) }.getOrNull()
        }
        val findUa = remember {
            runCatching { android.webkit.WebSettings.getDefaultUserAgent(context).replace("; wv)", ")") }.getOrNull()
        }
        com.getter.ui.components.MediaFinderSheet(
            pageUrl = findUrl,
            pageTitle = "",
            sniffed = { emptyList() },
            cookies = findCookies,
            userAgent = findUa,
            onDismiss = { mediaFinderUrl = null },
            onQueued = { title ->
                mediaFinderUrl = null
                Toast.makeText(context, tr("Downloading \u201C{0}\u201D", title), Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showAddTorrentSourceDialog) {
        AddTorrentSourceDialog(
            onDismiss = { showAddTorrentSourceDialog = false },
            onParseMagnet = { magnetOrUrl ->
                showAddTorrentSourceDialog = false
                launchTorrentParse(magnetOrUrl = magnetOrUrl)
            },
            onPickTorrentFile = {
                showAddTorrentSourceDialog = false
                openTorrentFilePicker()
            }
        )
    }

    if (torrentParseState != TorrentParseState.Idle) {
        AddTorrentPreFlightDialog(
            parseState = torrentParseState,
            onDismiss = {
                torrentParseJob?.cancel()
                torrentParseState = TorrentParseState.Idle
            },
            onAddMagnetWithoutWaiting = { rawMagnet ->
                torrentParseJob?.cancel()
                torrentParseState = TorrentParseState.Idle
                val existingTorrent = if (smartDuplicateDetection) {
                    TorrentFileHelper.extractInfoHashFromMagnet(rawMagnet)?.let { TorrentEngineManager.findTorrent(it) }
                } else null
                if (existingTorrent != null) {
                    pendingTorrentDuplicate = existingTorrent
                    return@AddTorrentPreFlightDialog
                }
                TorrentEngineManager.addMagnetDirectly(
                    magnetUri = rawMagnet,
                    saveDirectoryPath = downloadDirectory,
                    sequentialDownload = torrentDefaultSequential,
                    context = context
                )
                currentDestination = AppDestination.TORRENTS
                Toast.makeText(context, tr("Added magnet — fetching metadata…"), Toast.LENGTH_SHORT).show()
            },
            onRetryMetadata = { rawMagnet ->
                launchTorrentParse(magnetOrUrl = rawMagnet)
            },
            onConfirmStart = { preview, selectedIndices, saveDir, destinationTreeUri, sequential, startNow ->
                torrentParseJob?.cancel()
                torrentParseState = TorrentParseState.Idle
                TorrentEngineManager.addTorrent(
                    preview = preview,
                    selectedFileIndices = selectedIndices,
                    saveDirectoryPath = saveDir,
                    destinationTreeUri = destinationTreeUri,
                    sequentialDownload = sequential,
                    startImmediately = startNow,
                    context = context
                )
                currentDestination = AppDestination.TORRENTS
                Toast.makeText(
                    context,
                    if (startNow) tr("Torrent started") else tr("Torrent added (paused)"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    liveDetailsTorrent?.let { detailTorrent ->
        TorrentDetailsBottomSheet(
            task = detailTorrent,
            onDismiss = { selectedTorrentForDetails = null },
            onPauseResume = {
                if (detailTorrent.status.isActiveTransfer) {
                    TorrentEngineManager.pauseTorrent(detailTorrent.infoHash)
                } else {
                    TorrentEngineManager.resumeTorrent(detailTorrent.infoHash, bypassMobilePolicy = true)
                }
            },
            onToggleSequential = { enabled ->
                TorrentEngineManager.toggleSequentialDownload(detailTorrent.infoHash, enabled)
            },
            onUpdateSelectedFiles = { indices ->
                TorrentEngineManager.updateFileSelection(detailTorrent.infoHash, indices)
            },
            onUpdateFilePriority = { fileIndex, priority ->
                TorrentEngineManager.updateFilePriority(detailTorrent.infoHash, fileIndex, priority)
            },
            onUpdateSpeedLimits = { dlKbps, ulKbps ->
                TorrentEngineManager.setTorrentSpeedLimits(detailTorrent.infoHash, dlKbps, ulKbps)
            },
            onForceReannounce = {
                TorrentEngineManager.forceReannounce(detailTorrent.infoHash)
            },
            onAddCustomTrackers = { raw ->
                TorrentEngineManager.addCustomTrackers(detailTorrent.infoHash, raw)
            },
            onExportToPublicDownloads = {
                TorrentEngineManager.exportTorrentToPublicDownloads(detailTorrent.infoHash) { exportedCount, err ->
                    val msg = when {
                        err != null -> tr("Export failed: {0}", err)
                        exportedCount > 0 -> tr("Exported {0} file(s) to Download/Getter", exportedCount)
                        else -> tr("Already exporting…")
                    }
                    Toast.makeText(context, trDynamic(msg), Toast.LENGTH_SHORT).show()
                }
            },
            onPlayOrOpenFile = { fileItem ->
                TorrentEngineManager.streamOrOpenTorrentFile(context, detailTorrent.infoHash, fileItem)
            },
            onForceRecheck = {
                TorrentEngineManager.forceRecheck(detailTorrent.infoHash)
                Toast.makeText(context, tr("Rechecking pieces…"), Toast.LENGTH_SHORT).show()
            },
            onDelete = {
                selectedTorrentForDetails = null
                torrentPendingDelete = detailTorrent
            },
            onSchedule = { torrentToSchedule = detailTorrent },
            onCancelSchedule = {
                TorrentEngineManager.cancelTorrentSchedule(detailTorrent.infoHash, context)
                Toast.makeText(context, tr("Schedule removed"), Toast.LENGTH_SHORT).show()
            }
        )
    }

    torrentPendingDelete?.let { targetTorrent ->
        TorrentDeleteDialog(
            task = targetTorrent,
            onDismiss = { torrentPendingDelete = null },
            onConfirmDelete = { deleteFiles ->
                TorrentEngineManager.deleteTorrent(
                    infoHash = targetTorrent.infoHash,
                    deleteFilesFromDisk = deleteFiles
                )
                torrentPendingDelete = null
                Toast.makeText(
                    context,
                    if (deleteFiles) tr("Torrent and files deleted") else tr("Torrent removed from list"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    val torrentStreamBuffering by TorrentEngineManager.streamBufferingState.collectAsState()
    torrentStreamBuffering?.let { bufferingState ->
        TorrentStreamBufferingDialog(
            state = bufferingState,
            onOpenAnyway = { TorrentEngineManager.forceLaunchBufferedStream() },
            onCancel = { TorrentEngineManager.cancelStreamBuffering() }
        )
    }

    if (showBatchImportDialog) {
        BatchImportDialog(
            defaultThreads = maxConnections,
            initialInput = batchImportInitialInput,
            onDismiss = {
                showBatchImportDialog = false
                batchImportInitialInput = ""
            },
            onConfirmBatch = { urls, overrideCat, threads, startNow ->
                val count = DownloadManagerCore.enqueueBatch(
                    urls = urls,
                    overrideCategory = overrideCat,
                    threads = threads,
                    startImmediately = startNow,
                    context = context
                )
                showBatchImportDialog = false
                batchImportInitialInput = ""
                if (count > 0) {
                    Toast.makeText(
                        context,
                        if (startNow) tr("Added {0} downloads", count) else tr("Queued {0} downloads for later", count),
                        Toast.LENGTH_SHORT
                    ).show()
                    currentDestination = AppDestination.DOWNLOADS
                }
            }
        )
    }

    if (showSpeedLimitDialog) {
        GlobalSpeedLimitDialog(
            currentLimitKbps = globalSpeedLimitKbps,
            throttleOnlyOnMetered = throttleOnlyOnMetered,
            onDismiss = { showSpeedLimitDialog = false },
            onSave = { limitKbps, meteredOnly ->
                UserPreferencesManager.setGlobalSpeedLimitKbps(limitKbps)
                UserPreferencesManager.setThrottleOnlyOnMetered(meteredOnly)
                DownloadManagerCore.refreshDynamicRateLimits()
                showSpeedLimitDialog = false
                Toast.makeText(
                    context,
                    if (limitKbps <= 0) tr("Speed limit disabled") else tr("Limit set to {0}", MdmFileUtils.formatSpeedLimitKbps(limitKbps)),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (showSchedulerDialog) {
        DownloadSchedulerDialog(
            enabled = schedulerEnabled,
            startMinute = schedulerStartMinute,
            endMinute = schedulerEndMinute,
            onDismiss = { showSchedulerDialog = false },
            onSave = { enabled, startMin, endMin ->
                UserPreferencesManager.setSchedulerConfig(enabled, startMin, endMin)
                DownloadScheduler.syncScheduleAlarms(context)
                DownloadManagerCore.refreshSchedulerState()
                showSchedulerDialog = false
                Toast.makeText(
                    context,
                    if (enabled) tr("Overnight scheduler armed") else tr("Overnight scheduler paused"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    if (showFreeNightDialog) {
        FreeNightDataDialog(
            enabled = freeNightDataEnabled,
            startMinute = freeNightStartMinute,
            endMinute = freeNightEndMinute,
            canScheduleExactAlarms = canScheduleExactAlarms,
            onRequestExactAlarms = {
                BackgroundPermissionsHelper.openExactAlarmSettings(context)
            },
            onDismiss = { showFreeNightDialog = false },
            onSave = { enabled, startMin, endMin ->
                UserPreferencesManager.setFreeNightDataConfig(enabled, startMin, endMin)
                DownloadScheduler.syncScheduleAlarms(context)
                DownloadManagerCore.onNetworkOrPolicyChanged()
                showFreeNightDialog = false
                Toast.makeText(
                    context,
                    if (enabled) tr("Free Night Data hours saved") else tr("Free Night Data turned off"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    notificationCancelRequest?.let { request ->
        val targets = downloads.filter { it.id in request.taskIds && it.status != DownloadStatus.COMPLETED }
        if (targets.isEmpty()) {
            LaunchedEffect(request) { notificationCancelRequest = null }
        } else {
            AlertDialog(
                onDismissRequest = { notificationCancelRequest = null },
                modifier = Modifier.widthIn(max = 520.dp),
                icon = {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                title = {
                    Text(
                        text = if (targets.size == 1) tr("Cancel this download?") else tr("Cancel {0} downloads?", targets.size)
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (targets.size == 1) {
                                tr("This removes the download and permanently deletes the data downloaded so far. Torrents are not affected.")
                            } else {
                                tr("This removes these downloads and permanently deletes the data downloaded so far. Torrents are not affected.")
                            }
                        )
                        targets.take(4).forEach { task ->
                            Text(
                                text = "• ${task.title}",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (targets.size > 4) {
                            Text(
                                text = tr("+ {0} more", targets.size - 4),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            notificationCancelRequest = null
                            targets.forEach { DownloadManagerCore.cancelDownload(it.id) }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text(tr("Delete"), maxLines = 1, softWrap = false)
                    }
                },
                dismissButton = {
                    OutlinedButton(onClick = { notificationCancelRequest = null }) {
                        Text(tr("Keep"), maxLines = 1, softWrap = false)
                    }
                }
            )
        }
    }

    if (showDeleteAllConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirmDialog = false },
            modifier = Modifier.widthIn(max = 520.dp),
            icon = {
                Icon(
                    imageVector = Icons.Filled.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(text = tr("Delete All Downloads?"))
            },
            text = {
                Text(
                    text = tr("This will cancel any ongoing downloads and permanently delete all downloaded files from storage and the list.")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllConfirmDialog = false
                        DownloadManagerCore.deleteAllDownloads(deleteFilesFromStorage = true)
                        Toast.makeText(
                            context,
                            tr("All downloads and files deleted"),
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(tr("Delete All"), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDeleteAllConfirmDialog = false }
                ) {
                    Text(tr("Cancel"), maxLines = 1, softWrap = false)
                }
            }
        )
    }

    pendingPreFlight?.let { req ->
        PreFlightDownloadDialog(
            url = req.url,
            initialFileName = req.suggestedName,
            initialNameIsUserProvided = req.initialNameIsUserProvided,
            cookies = req.cookies,
            userAgent = req.userAgent,
            refererUrl = req.refererUrl,
            defaultThreads = maxConnections,
            showFilePreviews = showFilePreviews,
            onDismiss = { pendingPreFlight = null },
            onConfirm = { url, fileName, category, threads, referer, startImmediately, probeResult, customDir, customTreeUri, nameChosenByUser ->
                val startAction = {
                    DownloadManagerCore.enqueueDownload(
                        url = url,
                        customTitle = fileName.ifBlank { null },
                        threads = threads,
                        cookies = req.cookies,
                        userAgent = req.userAgent,
                        refererUrl = referer.ifBlank { null },
                        overrideCategory = category,
                        startImmediately = startImmediately,
                        preFlight = probeResult,
                        customDirectoryPath = customDir,
                        customTreeUri = customTreeUri,
                        nameChosenByUser = nameChosenByUser,
                        context = context
                    )
                    pendingPreFlight = null
                    if (startImmediately) {
                        Toast.makeText(context, tr("Download started"), Toast.LENGTH_SHORT).show()
                        currentDestination = AppDestination.DOWNLOADS
                    } else {
                        Toast.makeText(context, tr("Added to queue (Download Later)"), Toast.LENGTH_SHORT).show()
                    }
                }

                val duplicate = if (smartDuplicateDetection) {
                    DownloadManagerCore.findExistingDuplicate(
                        url = url,
                        fileNameHint = fileName.ifBlank { probeResult?.resolvedFileName },
                        customDirectoryPath = customDir,
                        overrideCategory = category
                    )
                } else null

                if (duplicate != null) {
                    pendingDuplicate = DuplicateConfirmationState(
                        duplicateMatch = duplicate,
                        onProceedAnyway = {
                            startAction()
                            pendingDuplicate = null
                        },
                        onRedownloadExisting = duplicate.matchedTask?.let { existing ->
                            {
                                DownloadManagerCore.redownloadTask(existing.id)
                                pendingPreFlight = null
                                pendingDuplicate = null
                                currentDestination = AppDestination.DOWNLOADS
                                Toast.makeText(context, tr("Redownloading existing item"), Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                } else {
                    startAction()
                }
            }
        )
    }

    taskPendingDeleteDialog?.let { targetTask ->
        DualOptionDeleteDialog(
            task = targetTask,
            onDismiss = { taskPendingDeleteDialog = null },
            onConfirmDelete = { deleteFileFromDisk, rememberChoice ->
                if (rememberChoice) {
                    val chosenPref = if (deleteFileFromDisk) {
                        DeleteActionPreference.DELETE_WITH_FILE
                    } else {
                        DeleteActionPreference.REMOVE_FROM_LIST_ONLY
                    }
                    UserPreferencesManager.setDeleteActionPreference(chosenPref)
                }
                DownloadManagerCore.deleteDownload(targetTask.id, deleteFileFromDisk = deleteFileFromDisk)
                taskPendingDeleteDialog = null
            }
        )
    }

    safetyReportTask?.let { targetTask ->
        val currentReport = safetyReports[FileSafetyScanner.downloadKey(targetTask.id)]
        if (currentReport != null) {
            FileSafetyReportDialog(
                report = currentReport,
                onRescan = {
                    FileSafetyScanner.scanDownloadSourceAsync(
                        context = context,
                        taskId = targetTask.id,
                        path = targetTask.destinationPath,
                        displayTitle = targetTask.title,
                        mimeType = targetTask.mimeType
                    )
                },
                onDismiss = { safetyReportTask = null }
            )
        }
    }

    harmfulOpenWarningTask?.let { warnedTask ->
        val warnedReport = safetyReports[FileSafetyScanner.downloadKey(warnedTask.id)]
        if (warnedReport != null) {
            HarmfulFileOpenWarningDialog(
                report = warnedReport,
                onViewReport = {
                    harmfulOpenWarningTask = null
                    safetyReportTask = warnedTask
                },
                onOpenAnyway = {
                    harmfulOpenWarningTask = null
                    SystemFileIntegration.openDownloadedFile(context, warnedTask)
                },
                onDismiss = { harmfulOpenWarningTask = null }
            )
        }
    }

    if (showBandwidthPriorityPermissionDialog) {
        BandwidthPriorityPermissionDialog(
            isDataUnrestricted = isDataUnrestricted,
            isBatteryUnrestricted = isBatteryUnrestricted,
            onRequestUnrestrictedData = {
                BackgroundPermissionsHelper.openUnrestrictedDataPrompt(context)
            },
            onRequestBatteryExemption = {
                BackgroundPermissionsHelper.openBatteryOptimizationPrompt(context)
            },
            onConfirmEnable = {
                UserPreferencesManager.setBandwidthPriorityMode(true)
                TorrentEngineManager.applyEngineSettings()
                showBandwidthPriorityPermissionDialog = false
                Toast.makeText(context, tr("Bandwidth Priority Mode enabled"), Toast.LENGTH_SHORT).show()
            },
            onDismiss = {
                showBandwidthPriorityPermissionDialog = false
            }
        )
    }

    if (showFirstInstallBgPermissionDialog) {
        // Built once per showing, so the list doesn't change under the user's finger.
        val setupSteps = remember { buildFirstRunSetupSteps(context) }
        FirstRunSetupDialog(
            steps = setupSteps,
            onFinished = {
                UserPreferencesManager.setBackgroundOnboardingShown(true)
                showFirstInstallBgPermissionDialog = false
                isBatteryUnrestricted = BackgroundPermissionsHelper.isIgnoringBatteryOptimizations(context)
                isDataUnrestricted = BackgroundPermissionsHelper.hasUnrestrictedDataAccess(context)
                areNotificationsEnabled = BackgroundPermissionsHelper.areNotificationsEnabled(context)
                oemAutostartAllowed = OemBackgroundSettings.autostartAllowed(context)
            }
        )
    }

    liveDetailsTask?.let { detailTask ->
        DownloadDetailsBottomSheet(
            task = detailTask,
            segments = liveSegmentsMap[detailTask.id].orEmpty(),
            showFilePreviews = showFilePreviews,
            nerdModeEnabled = nerdModeEnabled,
            onDismiss = { selectedTaskForDetails = null },
            onTogglePauseResume = {
                if (detailTask.status == DownloadStatus.DOWNLOADING ||
                    detailTask.status == DownloadStatus.QUEUED ||
                    detailTask.status == DownloadStatus.MERGING
                ) {
                    DownloadManagerCore.pauseDownload(detailTask.id)
                } else {
                    DownloadManagerCore.resumeDownload(detailTask.id)
                }
            },
            onOpenFile = { openDownloadWithSafetyGuard(detailTask) },
            safetyReport = safetyReports[FileSafetyScanner.downloadKey(detailTask.id)],
            onScanSafety = {
                FileSafetyScanner.scanDownloadSourceAsync(
                    context = context,
                    taskId = detailTask.id,
                    path = detailTask.destinationPath,
                    displayTitle = detailTask.title,
                    mimeType = detailTask.mimeType
                )
            },
            onViewSafetyReport = { safetyReportTask = detailTask },
            onOpenFolder = { SystemFileIntegration.openContainingFolder(context, detailTask) },
            onShareFile = { SystemFileIntegration.shareDownloadedFile(context, detailTask) },
            onRefreshAddress = {
                selectedTaskForDetails = null
                triggerRefreshFlow(detailTask)
            },
            onViewHeaders = { taskForRawHeaders = detailTask },
            onSetSpeedLimit = { kbps -> DownloadManagerCore.setTaskSpeedLimit(detailTask.id, kbps) },
            onSetPriority = { priority -> DownloadManagerCore.setTaskPriority(listOf(detailTask.id), priority) },
            onSchedule = { taskToSchedule = detailTask },
            onCancelSchedule = {
                DownloadManagerCore.cancelTaskSchedule(detailTask.id, context)
                Toast.makeText(context, tr("Schedule cancelled"), Toast.LENGTH_SHORT).show()
            },
            onStreamMedia = { launchLiveStreamWithVlcTip(detailTask) }
        )
    }

    pendingDirectStreamVlcTipTask?.let { streamTask ->
        TorrentVlcStreamingTipDialog(
            fileName = streamTask.title,
            recommendationText = tr("For the smoothest live playback and seeking while downloading videos, we recommend VLC Media Player."),
            onDismiss = { pendingDirectStreamVlcTipTask = null },
            onStreamWithVlc = { dontShowAgain ->
                if (dontShowAgain) UserPreferencesManager.setTorrentVlcTipDismissed(true)
                pendingDirectStreamVlcTipTask = null
                DownloadManagerCore.streamMediaDownload(context, streamTask.id, VLC_PACKAGE_NAME)
            },
            onContinueDefault = { dontShowAgain ->
                if (dontShowAgain) UserPreferencesManager.setTorrentVlcTipDismissed(true)
                pendingDirectStreamVlcTipTask = null
                DownloadManagerCore.streamMediaDownload(context, streamTask.id, preferredPlayerPackage = null)
            }
        )
    }

    val directStreamPrep by DownloadManagerCore.directStreamPrepState.collectAsState()
    directStreamPrep?.let { prepState ->
        DirectStreamPrepDialog(
            state = prepState,
            onCancel = { DownloadManagerCore.cancelDirectStreamPrep() }
        )
    }

    taskForRawHeaders?.let { headerTask ->
        RawHeadersDialog(
            taskTitle = headerTask.title,
            statusLine = headerTask.httpStatusLine,
            latencyMs = headerTask.serverLatencyMs,
            detectedCdn = headerTask.detectedCdn,
            rawHeaders = headerTask.rawResponseHeaders.orEmpty(),
            onDismiss = { taskForRawHeaders = null }
        )
    }

    pendingDuplicate?.let { dup ->
        DuplicateDownloadConfirmDialog(
            duplicateMatch = dup.duplicateMatch,
            onDismiss = { pendingDuplicate = null },
            onDownloadAnyway = dup.onProceedAnyway,
            onRedownloadExisting = dup.onRedownloadExisting
        )
    }

    pendingTorrentDuplicate?.let { existing ->
        AlertDialog(
            onDismissRequest = { pendingTorrentDuplicate = null },
            title = { Text(tr("Already added")) },
            text = { Text(tr("\u201C{0}\u201D is already in your torrents.", existing.name)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingTorrentDuplicate = null
                    currentDestination = AppDestination.TORRENTS
                    selectedTorrentForDetails = existing
                }) { Text(tr("Show"), maxLines = 1, softWrap = false) }
            },
            dismissButton = {
                TextButton(onClick = { pendingTorrentDuplicate = null }) {
                    Text(tr("Close"), maxLines = 1, softWrap = false)
                }
            }
        )
    }

    torrentToSchedule?.let { torrent ->
        ScheduleDownloadDialog(
            taskCount = 1,
            singleTaskTitle = torrent.name,
            onDismiss = { torrentToSchedule = null },
            onSchedule = { epochMs ->
                TorrentEngineManager.scheduleTorrentStart(torrent.infoHash, epochMs, context)
                torrentToSchedule = null
                Toast.makeText(
                    context,
                    tr("Scheduled for {0}", DownloadScheduler.formatScheduledEpoch(epochMs)),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    taskToSchedule?.let { task ->
        ScheduleDownloadDialog(
            taskCount = 1,
            singleTaskTitle = task.title,
            onDismiss = { taskToSchedule = null },
            onSchedule = { epochMs ->
                DownloadManagerCore.scheduleTasks(listOf(task.id), epochMs, context)
                taskToSchedule = null
                val friendlyTime = DownloadScheduler.formatScheduledEpoch(epochMs)
                Toast.makeText(context, tr("Scheduled for {0}", friendlyTime), Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showAppUpdateDialog) {
        AppUpdateDialog(
            updateState = appUpdateState,
            onDismiss = {
                if (appUpdateState !is AppUpdateState.Downloading) {
                    showAppUpdateDialog = false
                }
            },
            onStartDownload = { release ->
                scope.launch {
                    AppUpdateManager.downloadAndVerifyUpdate(context, release)
                }
            },
            onInstallApk = { apkFile ->
                AppUpdateManager.launchApkInstaller(context, apkFile)
            },
            onOpenInBrowser = { targetUrl ->
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }.onFailure {
                    Toast.makeText(context, tr("Unable to open browser"), Toast.LENGTH_SHORT).show()
                }
            },
            onSkipRelease = { release ->
                AppUpdateManager.skipRelease(release)
                showAppUpdateDialog = false
                Toast.makeText(context, tr("Skipped v{0}", release.versionName), Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showSupportDonateDialog) {
        SupportAndDonateDialog(onDismiss = { showSupportDonateDialog = false })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadsScreen(
    downloads: List<DownloadTask>,
    liveSegmentsMap: Map<String, List<SegmentSnapshot>>,
    networkSnapshot: NetworkSnapshot,
    showBatteryTip: Boolean,
    onRequestBatteryExemption: () -> Unit,
    onDismissBatteryTip: () -> Unit,
    nerdModeEnabled: Boolean,
    onToggleNerdMode: () -> Unit,
    showFilePreviews: Boolean,
    scheduleBannerText: String?,
    globalSpeedLimitKbps: Int,
    detectedClipboardUrl: String?,
    onDownloadClipboardUrl: (String) -> Unit,
    onDismissClipboardBanner: (String) -> Unit,
    onTogglePauseResume: (String) -> Unit,
    onRequestDeleteTask: (DownloadTask) -> Unit,
    onRefreshExpiredTask: (DownloadTask) -> Unit,
    onOpenFile: (DownloadTask) -> Unit,
    onShareFile: (DownloadTask) -> Unit,
    onOpenFolder: (DownloadTask) -> Unit,
    onOpenDetails: (DownloadTask) -> Unit,
    onViewHeaders: (DownloadTask) -> Unit,
    onOpenNewUrlDialog: () -> Unit,
    onOpenBatchImport: () -> Unit,
    onOpenSpeedLimitDialog: () -> Unit,
    onOpenSchedulerDialog: () -> Unit,
    onOpenBrowser: () -> Unit,
    batterySaverEnabled: Boolean = false,
    onRequestDeleteAll: () -> Unit,
    safetyReports: Map<String, FileScanReport> = emptyMap(),
    onClickSafetyBadge: (DownloadTask) -> Unit = {},
    onStreamMedia: (DownloadTask) -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val cardSize = LocalTransferCardSize.current
    val cardColumns = cardSize.columnsFor(configuration.screenWidthDp)
    val useTwoColumns = cardColumns > 1
    var selectedFilter by rememberSaveable { mutableStateOf("All") }
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sortOrder by rememberSaveable { mutableStateOf(DownloadSortOrder.NEWEST) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var queueMenuExpanded by remember { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(setOf<String>()) }
    val isMultiSelectMode = selectedIds.isNotEmpty()
    var taskToRename by remember { mutableStateOf<DownloadTask?>(null) }
    var showMultiDeleteConfirm by remember { mutableStateOf(false) }
    var showRedownloadConfirm by remember { mutableStateOf(false) }
    var showScheduleConfirm by remember { mutableStateOf(false) }
    var showPriorityPicker by remember { mutableStateOf(false) }

    LaunchedEffect(downloads) {
        val existingIds = downloads.map { it.id }.toSet()
        val validSelected = selectedIds.filter { it in existingIds }.toSet()
        if (validSelected.size != selectedIds.size) {
            selectedIds = validSelected
        }
    }

    BackHandler(enabled = isMultiSelectMode) {
        selectedIds = emptySet()
    }

    val filters = listOf(
        "All",
        "Active",
        "Completed",
        "Video",
        "Music",
        "Archives",
        "Programs",
        "Documents"
    )

    val filteredDownloads = remember(downloads, selectedFilter, searchQuery, sortOrder) {
        val base = downloads.filter { item ->
            val matchesFilter = when (selectedFilter) {
                "Active" -> item.status != DownloadStatus.COMPLETED
                "Completed" -> item.status == DownloadStatus.COMPLETED
                "Video" -> item.category == DownloadCategory.VIDEO
                "Music" -> item.category == DownloadCategory.MUSIC
                "Archives" -> item.category == DownloadCategory.COMPRESSED
                "Programs" -> item.category == DownloadCategory.PROGRAMS
                "Documents" -> item.category == DownloadCategory.DOCUMENTS
                else -> true
            }
            val matchesSearch = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.url.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesSearch
        }

        when (sortOrder) {
            DownloadSortOrder.NEWEST -> base.sortedByDescending { it.createdAt }
            DownloadSortOrder.NAME -> base.sortedBy { it.title.lowercase() }
            DownloadSortOrder.SIZE -> base.sortedByDescending { it.totalBytes.coerceAtLeast(it.downloadedBytes) }
            DownloadSortOrder.PROGRESS -> base.sortedByDescending { it.progressPercent }
            DownloadSortOrder.PRIORITY_HIGH_FIRST ->
                base.sortedWith(compareByDescending<DownloadTask> { it.priority.code }.thenByDescending { it.createdAt })
            DownloadSortOrder.PRIORITY_LOW_FIRST ->
                base.sortedWith(compareBy<DownloadTask> { it.priority.code }.thenByDescending { it.createdAt })
        }
    }

    val totalSpeedBytes = downloads
        .filter { it.status == DownloadStatus.DOWNLOADING }
        .sumOf { it.speedBytesPerSec }
    val activeCount = downloads.count {
        it.status == DownloadStatus.DOWNLOADING ||
            it.status == DownloadStatus.QUEUED ||
            it.status == DownloadStatus.MERGING
    }
    val pausedOrFailedCount = downloads.count { it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED }
    val nonCompletedCount = downloads.count { it.status != DownloadStatus.COMPLETED }
    val completedCount = downloads.count { it.status == DownloadStatus.COMPLETED }
    val selectedTasks = remember(downloads, selectedIds) {
        downloads.filter { it.id in selectedIds }
    }
    val hasOngoing = selectedTasks.any {
        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.MERGING
    }
    val hasPausedOrFailed = selectedTasks.any {
        it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.FAILED || it.status == DownloadStatus.NEEDS_REFRESH
    }
    val hasCompleted = selectedTasks.any {
        it.status == DownloadStatus.COMPLETED
    }
    val isSingleSelection = selectedTasks.size == 1
    val singleSelected = selectedTasks.firstOrNull()
    val allFilteredIds = remember(filteredDownloads) { filteredDownloads.map { it.id }.toSet() }
    val areAllFilteredSelected = allFilteredIds.isNotEmpty() && allFilteredIds.all { it in selectedIds }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        if (isMultiSelectMode) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = { selectedIds = emptySet() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = tr("Exit Selection"),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = "${selectedIds.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (hasOngoing) {
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val ongoingList = selectedTasks.filter {
                                        it.status == DownloadStatus.DOWNLOADING ||
                                            it.status == DownloadStatus.QUEUED ||
                                            it.status == DownloadStatus.MERGING
                                    }
                                    ongoingList.forEach { DownloadManagerCore.pauseDownload(it.id) }
                                    Toast.makeText(context, tr("Paused {0} download(s)", ongoingList.size), Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Pause,
                                    contentDescription = tr("Pause"),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (hasPausedOrFailed) {
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val pausedList = selectedTasks.filter {
                                        it.status == DownloadStatus.PAUSED ||
                                            it.status == DownloadStatus.FAILED ||
                                            it.status == DownloadStatus.NEEDS_REFRESH
                                    }
                                    pausedList.forEach { DownloadManagerCore.resumeDownload(it.id) }
                                    Toast.makeText(context, tr("Resumed {0} download(s)", pausedList.size), Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = tr("Resume"),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (isSingleSelection && singleSelected != null) {
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    taskToRename = singleSelected
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = tr("Rename"),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        if (hasCompleted) {
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val completedList = selectedTasks.filter { it.status == DownloadStatus.COMPLETED }
                                    completedList.forEach { item ->
                                        onShareFile(item)
                                    }
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = tr("Share"),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showMultiDeleteConfirm = true
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = tr("Delete"),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        var multiSelectMenuExpanded by remember { mutableStateOf(false) }
                        Box {
                            IconButton(
                                onClick = { multiSelectMenuExpanded = true },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = tr("More Actions"),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            DropdownMenu(
                                modifier = Modifier.heightIn(max = menuMaxHeight()),
                                expanded = multiSelectMenuExpanded,
                                onDismissRequest = { multiSelectMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(if (areAllFilteredSelected) tr("Deselect all") else tr("Select all")) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (areAllFilteredSelected) Icons.Filled.Deselect else Icons.Filled.SelectAll,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        multiSelectMenuExpanded = false
                                        selectedIds = if (areAllFilteredSelected) emptySet() else allFilteredIds
                                    }
                                )

                                DropdownMenuItem(
                                    text = { Text(tr("Invert selection")) },
                                    leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null) },
                                    onClick = {
                                        multiSelectMenuExpanded = false
                                        selectedIds = allFilteredIds - selectedIds
                                    }
                                )

                                HorizontalDivider()

                                DropdownMenuItem(
                                    text = { Text(tr("Redownload")) },
                                    leadingIcon = { Icon(Icons.Filled.Replay, contentDescription = null) },
                                    onClick = {
                                        multiSelectMenuExpanded = false
                                        showRedownloadConfirm = true
                                    }
                                )

                                DropdownMenuItem(
                                    text = { Text(tr("Schedule download")) },
                                    leadingIcon = { Icon(Icons.Filled.Schedule, contentDescription = null) },
                                    onClick = {
                                        multiSelectMenuExpanded = false
                                        showScheduleConfirm = true
                                    }
                                )

                                if (selectedTasks.any { it.status != DownloadStatus.COMPLETED }) {
                                    DropdownMenuItem(
                                        text = { Text(tr("Set priority")) },
                                        leadingIcon = { Icon(Icons.Filled.Speed, contentDescription = null) },
                                        onClick = {
                                            multiSelectMenuExpanded = false
                                            showPriorityPicker = true
                                        }
                                    )
                                }

                                DropdownMenuItem(
                                    text = { Text(tr("Copy link(s)")) },
                                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        multiSelectMenuExpanded = false
                                        val links = selectedTasks.joinToString("\n") { it.url }
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("download_links", links))
                                        Toast.makeText(context, tr("Copied {0} link(s)", selectedTasks.size), Toast.LENGTH_SHORT).show()
                                    }
                                )

                                if (isSingleSelection && singleSelected != null) {
                                    HorizontalDivider()

                                    DropdownMenuItem(
                                        text = { Text(tr("Details")) },
                                        leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                                        onClick = {
                                            multiSelectMenuExpanded = false
                                            onOpenDetails(singleSelected)
                                        }
                                    )

                                    DropdownMenuItem(
                                        text = { Text(tr("HTTP Headers")) },
                                        leadingIcon = { Icon(Icons.Filled.Dns, contentDescription = null) },
                                        onClick = {
                                            multiSelectMenuExpanded = false
                                            onViewHeaders(singleSelected)
                                        }
                                    )

                                    if (singleSelected.status == DownloadStatus.COMPLETED) {
                                        DropdownMenuItem(
                                            text = { Text(tr("Open Folder")) },
                                            leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                                            onClick = {
                                                multiSelectMenuExpanded = false
                                                onOpenFolder(singleSelected)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val roomyHeader = maxWidth >= 400.dp
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                com.getter.ui.components.SingleLineFitText(
                    text = tr("Downloads"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    minFontSize = 20.sp,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NerdModeToggleButton(
                        enabled = nerdModeEnabled,
                        onToggle = onToggleNerdMode,
                        modifier = Modifier.padding(end = 2.dp),
                        showLabel = roomyHeader
                    )

                    IconButton(
                        onClick = {
                            searchVisible = !searchVisible
                            if (!searchVisible) searchQuery = ""
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = if (searchVisible) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = tr("Search Downloads"),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { sortMenuExpanded = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = tr("Sort Downloads"),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            modifier = Modifier.heightIn(max = menuMaxHeight()),
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false }
                        ) {
                            DownloadSortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(order.label) },
                                    trailingIcon = {
                                        if (sortOrder == order) {
                                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                    },
                                    onClick = {
                                        sortOrder = order
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { queueMenuExpanded = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = tr("Queue Actions"),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            modifier = Modifier.heightIn(max = menuMaxHeight()),
                            expanded = queueMenuExpanded,
                            onDismissRequest = { queueMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(tr("Batch Add URLs")) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                                onClick = {
                                    queueMenuExpanded = false
                                    onOpenBatchImport()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Speed Limiter")) },
                                leadingIcon = { Icon(Icons.Filled.Speed, contentDescription = null) },
                                onClick = {
                                    queueMenuExpanded = false
                                    onOpenSpeedLimitDialog()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Night Scheduler")) },
                                leadingIcon = { Icon(Icons.Filled.Bedtime, contentDescription = null) },
                                onClick = {
                                    queueMenuExpanded = false
                                    onOpenSchedulerDialog()
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(tr("Pause all")) },
                                leadingIcon = { Icon(Icons.Filled.PauseCircleOutline, contentDescription = null) },
                                onClick = {
                                    queueMenuExpanded = false
                                    DownloadManagerCore.pauseAllActive()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Resume all")) },
                                leadingIcon = { Icon(Icons.Filled.PlayCircleOutline, contentDescription = null) },
                                onClick = {
                                    queueMenuExpanded = false
                                    DownloadManagerCore.resumeAllPaused()
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(tr("Clear completed")) },
                                leadingIcon = { Icon(Icons.Filled.ClearAll, contentDescription = null) },
                                onClick = {
                                    queueMenuExpanded = false
                                    DownloadManagerCore.clearCompletedTasks()
                                }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = tr("Delete all"),
                                        color = MaterialTheme.colorScheme.error
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteSweep,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    queueMenuExpanded = false
                                    onRequestDeleteAll()
                                }
                            )
                        }
                    }
                }
            }
            }
        }

        AnimatedVisibility(visible = !isMultiSelectMode && (downloads.isNotEmpty() || globalSpeedLimitKbps > 0)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (downloads.isNotEmpty()) {
                        Text(
                            text = tr("{0} active · {1} done", activeCount, completedCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }

                    AnimatedVisibility(
                        visible = totalSpeedBytes > 0L,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Speed,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "${MdmFileUtils.formatByteCount(totalSpeedBytes)}/s",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (!networkSnapshot.isConnected && nonCompletedCount > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.align(Alignment.CenterVertically)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.WifiOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = tr("Offline · Auto-resume ready"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (globalSpeedLimitKbps > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onOpenSpeedLimitDialog() }
                        ) {
                            Text(
                                text = tr("Cap {0}", MdmFileUtils.formatSpeedLimitKbps(globalSpeedLimitKbps)),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (batterySaverEnabled && nonCompletedCount > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.align(Alignment.CenterVertically)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.EnergySavingsLeaf,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = tr("Battery Saver"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                if (activeCount > 0 || pausedOrFailedCount > 0) {
                    Spacer(modifier = Modifier.width(10.dp))
                    val willPause = activeCount > 0
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (willPause) {
                                    DownloadManagerCore.pauseAllActive()
                                } else {
                                    DownloadManagerCore.resumeAllPaused()
                                }
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                imageVector = if (willPause) Icons.Filled.PauseCircleOutline else Icons.Filled.PlayCircleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (willPause) tr("Pause All") else tr("Resume All"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = searchVisible) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(tr("Filter by filename or URL")) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = tr("Clear"), modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        AnimatedVisibility(visible = !scheduleBannerText.isNullOrBlank()) {
            ScheduleStatusBanner(
                statusText = scheduleBannerText.orEmpty(),
                onClick = onOpenSchedulerDialog
            )
        }

        AnimatedVisibility(visible = !detectedClipboardUrl.isNullOrBlank()) {
            ClipboardGrabberBanner(
                clipboardUrl = detectedClipboardUrl.orEmpty(),
                onDownload = { onDownloadClipboardUrl(detectedClipboardUrl.orEmpty()) },
                onDismiss = { onDismissClipboardBanner(detectedClipboardUrl.orEmpty()) }
            )
        }

        AnimatedVisibility(visible = showBatteryTip && activeCount > 0) {
            BatteryOptimizationTipBanner(
                onAllow = onRequestBatteryExemption,
                onDismiss = onDismissBatteryTip
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            filters.forEach { filter ->
                val countBadge = when (filter) {
                    "All" -> downloads.size
                    "Active" -> nonCompletedCount
                    "Completed" -> completedCount
                    else -> 0
                }
                val chipLabel = if (countBadge > 0) "${tr(filter)} ($countBadge)" else tr(filter)
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedFilter = filter
                    },
                    label = {
                        Text(
                            text = chipLabel,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (filteredDownloads.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = if (isLandscape) 20.dp else 72.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isLandscape) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        modifier = Modifier
                            .widthIn(max = 660.dp)
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = CircleShape,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Download,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (selectedFilter == "All" && searchQuery.isBlank()) tr("No downloads yet") else tr("No matching downloads"),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (selectedFilter == "All" && searchQuery.isBlank()) {
                                        tr("Paste a download link, import in batch, or capture files from the built-in browser")
                                    } else {
                                        tr("Try another filter or clear your search query")
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onOpenNewUrlDialog,
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = tr("Add Download URL"),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = onOpenBatchImport,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(tr("Batch Add"), maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = onOpenBrowser,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(tr("Browser"), maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = CircleShape,
                            modifier = Modifier.size(76.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        Text(
                            text = if (selectedFilter == "All" && searchQuery.isBlank()) tr("No downloads yet") else tr("No matching downloads"),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (selectedFilter == "All" && searchQuery.isBlank()) {
                                tr("Paste a download link, import in batch, or capture files from the built-in browser")
                            } else {
                                tr("Try another filter or clear your search query")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 300.dp)
                        )
                        Spacer(modifier = Modifier.height(22.dp))

                        Button(
                            onClick = onOpenNewUrlDialog,
                            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = tr("Add Download URL"),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilledTonalButton(
                                onClick = onOpenBatchImport,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("Batch Add"),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenBrowser,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("Open Browser"),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        } else if (useTwoColumns) {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(cardColumns),
                verticalItemSpacing = cardSize.listSpacing,
                horizontalArrangement = Arrangement.spacedBy(cardSize.listSpacing),
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                staggeredItems(filteredDownloads, key = { it.id }) { item ->
                    val isSelected = item.id in selectedIds
                    DownloadTaskCard(
                        item = item,
                        nerdModeEnabled = nerdModeEnabled,
                        safetyReport = safetyReports[FileSafetyScanner.downloadKey(item.id)],
                        onClickSafetyBadge = { onClickSafetyBadge(item) },
                        showFilePreviews = showFilePreviews,
                        segments = liveSegmentsMap[item.id].orEmpty(),
                        isSelected = isSelected,
                        isInMultiSelectMode = isMultiSelectMode,
                        onToggleSelect = {
                            selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                        },
                        onLongClick = {
                            if (!isMultiSelectMode) {
                                selectedIds = setOf(item.id)
                            } else {
                                selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                            }
                        },
                        onTogglePauseResume = { onTogglePauseResume(item.id) },
                        onDelete = { onRequestDeleteTask(item) },
                        onRefreshAddress = { onRefreshExpiredTask(item) },
                        onOpenFile = { onOpenFile(item) },
                        onShareFile = { onShareFile(item) },
                        onOpenFolder = { onOpenFolder(item) },
                        onOpenDetails = { onOpenDetails(item) },
                        onViewHeaders = { onViewHeaders(item) },
                        onStreamMedia = { onStreamMedia(item) }
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(cardSize.listSpacing),
                contentPadding = PaddingValues(bottom = 96.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredDownloads, key = { it.id }) { item ->
                    val isSelected = item.id in selectedIds
                    DownloadTaskCard(
                        item = item,
                        nerdModeEnabled = nerdModeEnabled,
                        safetyReport = safetyReports[FileSafetyScanner.downloadKey(item.id)],
                        onClickSafetyBadge = { onClickSafetyBadge(item) },
                        showFilePreviews = showFilePreviews,
                        segments = liveSegmentsMap[item.id].orEmpty(),
                        isSelected = isSelected,
                        isInMultiSelectMode = isMultiSelectMode,
                        onToggleSelect = {
                            selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                        },
                        onLongClick = {
                            if (!isMultiSelectMode) {
                                selectedIds = setOf(item.id)
                            } else {
                                selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                            }
                        },
                        onTogglePauseResume = { onTogglePauseResume(item.id) },
                        onDelete = { onRequestDeleteTask(item) },
                        onRefreshAddress = { onRefreshExpiredTask(item) },
                        onOpenFile = { onOpenFile(item) },
                        onShareFile = { onShareFile(item) },
                        onOpenFolder = { onOpenFolder(item) },
                        onOpenDetails = { onOpenDetails(item) },
                        onViewHeaders = { onViewHeaders(item) },
                        onStreamMedia = { onStreamMedia(item) }
                    )
                }
            }
        }

        taskToRename?.let { task ->
            RenameDownloadDialog(
                currentName = task.title,
                onDismiss = { taskToRename = null },
                onConfirm = { newName ->
                    val renamedTo = DownloadManagerCore.renameTask(task.id, newName)
                    taskToRename = null
                    Toast.makeText(
                        context,
                        if (renamedTo != null) tr("Renamed to {0}", renamedTo) else tr("Couldn't rename this file"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }

        if (showMultiDeleteConfirm) {
            MultiDeleteConfirmDialog(
                count = selectedIds.size,
                onDismiss = { showMultiDeleteConfirm = false },
                onConfirm = { deleteFromStorage ->
                    val toDelete = selectedTasks.toList()
                    toDelete.forEach { DownloadManagerCore.deleteDownload(it.id, deleteFromStorage) }
                    showMultiDeleteConfirm = false
                    selectedIds = emptySet()
                    Toast.makeText(context, tr("Deleted {0} download(s)", toDelete.size), Toast.LENGTH_SHORT).show()
                }
            )
        }

        if (showRedownloadConfirm) {
            RedownloadConfirmDialog(
                count = selectedIds.size,
                onDismiss = { showRedownloadConfirm = false },
                onConfirm = {
                    val toRestart = selectedTasks.toList()
                    toRestart.forEach { DownloadManagerCore.redownloadTask(it.id) }
                    showRedownloadConfirm = false
                    selectedIds = emptySet()
                    Toast.makeText(context, tr("Restarted {0} download(s)", toRestart.size), Toast.LENGTH_SHORT).show()
                }
            )
        }

        if (showPriorityPicker) {
            val targets = selectedTasks.filter { it.status != DownloadStatus.COMPLETED }
            PriorityPickerDialog(
                itemCount = targets.size,
                current = targets.map { it.priority }.distinct().singleOrNull(),
                onDismiss = { showPriorityPicker = false },
                onPick = { priority ->
                    showPriorityPicker = false
                    DownloadManagerCore.setTaskPriority(targets.map { it.id }, priority)
                    selectedIds = emptySet()
                    Toast.makeText(context, tr("{0} priority for {1} download(s)", priority.label, targets.size), Toast.LENGTH_SHORT).show()
                }
            )
        }

        if (showScheduleConfirm) {
            val count = selectedTasks.size
            val singleTitle = if (count == 1) selectedTasks.firstOrNull()?.title else null
            ScheduleDownloadDialog(
                taskCount = count,
                singleTaskTitle = singleTitle,
                onDismiss = { showScheduleConfirm = false },
                onSchedule = { epochMs ->
                    showScheduleConfirm = false
                    DownloadManagerCore.scheduleTasks(selectedTasks.map { it.id }, epochMs, context)
                    selectedIds = emptySet()
                    val friendlyTime = DownloadScheduler.formatScheduledEpoch(epochMs)
                    Toast.makeText(context, tr("Scheduled {0} download(s) for {1}", count, friendlyTime), Toast.LENGTH_SHORT).show()
                }
            )
        }
    }
}

@Composable
private fun SettingsScreen(
    themeStyle: AppThemeStyle,
    onThemeStyleChange: (AppThemeStyle) -> Unit,
    fontChoice: AppFontFamily,
    onFontChoiceChange: (AppFontFamily) -> Unit,
    transferCardSize: TransferCardSize = TransferCardSize.MEDIUM,
    onTransferCardSizeChange: (TransferCardSize) -> Unit = {},
    customThemePrimaryHex: String = "#AB47BC",
    customThemeIsDark: Boolean = true,
    onCustomThemeChange: (String, Boolean) -> Unit = { _, _ -> },
    showFilePreviews: Boolean,
    onShowFilePreviewsChange: (Boolean) -> Unit,
    nerdModeEnabled: Boolean,
    onNerdModeChange: (Boolean) -> Unit,
    maxConnections: Int,
    onMaxConnectionsChange: (Int) -> Unit,
    maxConcurrentDownloads: Int,
    onMaxConcurrentChange: (Int) -> Unit,
    batterySaverEnabled: Boolean,
    onBatterySaverChange: (Boolean) -> Unit,
    smartDuplicateDetection: Boolean,
    onSmartDuplicateDetectionChange: (Boolean) -> Unit,
    preallocateDiskSpace: Boolean,
    onPreallocateDiskSpaceChange: (Boolean) -> Unit,
    nativeSafetyScanEnabled: Boolean,
    onNativeSafetyScanChange: (Boolean) -> Unit,
    cachedSafetyReportsCount: Int,
    onClearSafetyReports: () -> Unit,
    bandwidthPriorityMode: Boolean,
    isDataUnrestricted: Boolean,
    onBandwidthPriorityToggle: (Boolean) -> Unit,
    onRequestUnrestrictedData: () -> Unit,
    isBatteryUnrestricted: Boolean,
    canScheduleExactAlarms: Boolean,
    autoResumeOnReconnect: Boolean,
    autoRefreshExpiredLinks: Boolean,
    onRequestBatteryExemption: () -> Unit,
    onRequestExactAlarms: () -> Unit,
    onAutoResumeChange: (Boolean) -> Unit,
    onAutoRefreshLinksChange: (Boolean) -> Unit,
    oemGuide: com.getter.core.OemBackgroundGuide?,
    oemAutostartAllowed: Boolean?,
    oemAcknowledged: Boolean,
    onOpenOemSettings: () -> Unit,
    onOemAcknowledgedChange: (Boolean) -> Unit,
    resumeInterruptedTransfers: Boolean,
    onResumeInterruptedChange: (Boolean) -> Unit,
    wifiOnlyDownloads: Boolean,
    onWifiOnlyChange: (Boolean) -> Unit,
    pauseOnMeteredData: Boolean,
    onPauseOnMeteredChange: (Boolean) -> Unit,
    dailyCellularCapMb: Int,
    dailyCellularUsedBytes: Long,
    onDailyCapChange: (Int) -> Unit,
    onResetDailyUsage: () -> Unit,
    perTaskCellularCapMb: Int,
    onPerTaskCapChange: (Int) -> Unit,
    freeNightDataEnabled: Boolean,
    freeNightStartMinute: Int,
    freeNightEndMinute: Int,
    onFreeNightToggle: (Boolean) -> Unit,
    onOpenFreeNightDialog: () -> Unit,
    onTurnOffAllDataLimits: () -> Unit,
    downloadDirectory: String,
    downloadDirectoryTreeUri: String?,
    onSelectDownloadFolder: (path: String?, treeUri: String?) -> Unit,
    onResetDownloadDirectory: () -> Unit,
    deletePreference: DeleteActionPreference,
    onResetDeletePreference: () -> Unit,
    clipboardGrabberEnabled: Boolean,
    onClipboardGrabberChange: (Boolean) -> Unit,
    globalSpeedLimitKbps: Int,
    throttleOnlyOnMetered: Boolean,
    onOpenSpeedLimitDialog: () -> Unit,
    onThrottleMeteredChange: (Boolean) -> Unit,
    schedulerEnabled: Boolean,
    schedulerStartMinute: Int,
    schedulerEndMinute: Int,
    onSchedulerToggle: (Boolean) -> Unit,
    onOpenSchedulerDialog: () -> Unit,
    dnsProvider: DnsProvider,
    onDnsProviderChange: (DnsProvider) -> Unit,
    proxyType: ProxyType,
    proxyHost: String,
    proxyPort: Int,
    proxyUsername: String,
    proxyPassword: String,
    onSaveProxyConfig: (ProxyType, String, Int, String, String) -> Unit,
    realDebridApiKey: String,
    allDebridApiKey: String,
    onSaveRealDebridKey: (String) -> Unit,
    onSaveAllDebridKey: (String) -> Unit,
    torrentMaxDownloadKbps: Int,
    torrentMaxUploadKbps: Int,
    torrentStopSeedingAtRatioOne: Boolean,
    torrentStopSeedingOnMobileData: Boolean,
    torrentEnableDht: Boolean,
    torrentEnablePex: Boolean,
    torrentEnableLsd: Boolean,
    torrentPeerCountries: Boolean,
    torrentEncryptionMode: TorrentEncryptionMode,
    torrentDefaultSequential: Boolean,
    onTorrentMaxDownloadKbpsChange: (Int) -> Unit,
    onTorrentMaxUploadKbpsChange: (Int) -> Unit,
    onTorrentStopSeedingAtRatioOneChange: (Boolean) -> Unit,
    onTorrentStopSeedingOnMobileDataChange: (Boolean) -> Unit,
    onTorrentEnableDhtChange: (Boolean) -> Unit,
    onTorrentEnablePexChange: (Boolean) -> Unit,
    onTorrentEnableLsdChange: (Boolean) -> Unit,
    onTorrentPeerCountriesChange: (Boolean) -> Unit,
    onTorrentEncryptionModeChange: (TorrentEncryptionMode) -> Unit,
    onTorrentDefaultSequentialChange: (Boolean) -> Unit,
    torrentAutoExportToPublicDownloads: Boolean,
    torrentAutoInjectPublicTrackers: Boolean,
    torrentPublicTrackerCount: Int,
    torrentTrackersUpdatedAtMs: Long,
    torrentDhtNodeCount: Long,
    torrentHasSavedDhtState: Boolean,
    onTorrentAutoExportChange: (Boolean) -> Unit,
    onTorrentAutoInjectTrackersChange: (Boolean) -> Unit,
    onUpdatePublicTrackers: suspend () -> Result<Int>,
    onSaveDhtStateNow: () -> Unit,
    onClearDhtState: () -> Unit,
    autoCheckAppUpdates: Boolean,
    onAutoCheckAppUpdatesChange: (Boolean) -> Unit,
    appUpdateState: AppUpdateState,
    lastAppUpdateCheckAtMs: Long,
    onCheckAppUpdatesNow: () -> Unit,
    onOpenAppUpdateDialog: () -> Unit,
    onOpenSupportDonateDialog: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val browserAllowOncePrompt by UserPreferencesManager.browserAllowOncePrompt.collectAsStateWithLifecycle()
    var showCustomColorDialog by rememberSaveable { mutableStateOf(false) }
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            onPick = { language ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                I18n.setLanguage(context, language)
                DownloadForegroundService.ensureNotificationChannels(context)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false }
        )
    }
    var expandedKeysCsv by rememberSaveable { mutableStateOf("") }

    val allSectionKeys = remember {
        listOf(
            "appearance",
            "downloads",
            "data_speed",
            "background_safety",
            "storage",
            "media",
            "torrents",
            "advanced",
            "about_updates"
        )
    }
    val expandedSet = remember(expandedKeysCsv) {
        expandedKeysCsv.split(',').filter { it.isNotBlank() }.toSet()
    }
    val allExpanded = allSectionKeys.all { it in expandedSet }

    fun toggleSection(key: String) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val next = if (key in expandedSet) expandedSet - key else expandedSet + key
        expandedKeysCsv = next.joinToString(",")
    }

    if (showCustomColorDialog) {
        CustomColorPaletteDialog(
            initialHex = customThemePrimaryHex,
            initialIsDark = customThemeIsDark,
            onDismiss = { showCustomColorDialog = false },
            onApply = { hex, isDark ->
                onCustomThemeChange(hex, isDark)
                showCustomColorDialog = false
            }
        )
    }

    val defaultFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            val picked = SystemFileIntegration.persistAndResolvePickedFolder(context, treeUri)
            onSelectDownloadFolder(picked.fileSystemPath, picked.treeUriString)
            Toast.makeText(
                context,
                tr("Default folder set to {0}", picked.displayLabel),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val isCustomDefaultFolder = downloadDirectoryTreeUri != null ||
        downloadDirectory != UserPreferencesManager.defaultDownloadDirPath()

    // Not remembered: it must follow a language change, not just a new limit.
    val speedLimitLabel = run {
        when {
            globalSpeedLimitKbps <= 0 -> tr("Unlimited")
            globalSpeedLimitKbps >= 1024 -> String.format(java.util.Locale.US, "%.1f MB/s", globalSpeedLimitKbps / 1024.0)
            else -> "$globalSpeedLimitKbps KB/s"
        }
    }

    val dataSpeedSummary = remember(
        wifiOnlyDownloads,
        pauseOnMeteredData,
        dailyCellularCapMb,
        bandwidthPriorityMode,
        freeNightDataEnabled
    ) {
        buildList {
            if (wifiOnlyDownloads) add(tr("Wi-Fi only"))
            else if (pauseOnMeteredData) add(tr("Pause on metered"))
            if (dailyCellularCapMb > 0) add(tr("{0} MB/day cap", dailyCellularCapMb))
            if (freeNightDataEnabled) add(tr("Free night window"))
            if (bandwidthPriorityMode) add(tr("Turbo on"))
        }.ifEmpty { listOf(tr("No data limits")) }.joinToString(" · ")
    }

    val oemNeedsAttention = oemGuide != null && when (oemAutostartAllowed) {
        true -> false
        false -> true
        null -> !oemAcknowledged
    }
    val backgroundSafetySummary = remember(
        isBatteryUnrestricted,
        autoResumeOnReconnect,
        nativeSafetyScanEnabled,
        oemNeedsAttention
    ) {
        buildList {
            add(if (nativeSafetyScanEnabled) tr("Safety scan on") else tr("Safety scan off"))
            if (autoResumeOnReconnect) add(tr("Auto-resume on"))
            if (!isBatteryUnrestricted) add(tr("Battery restricted"))
            if (oemNeedsAttention) add(tr("Check {0}", tr(oemGuide.title)))
        }.joinToString(" · ")
    }

    val torrentsSummary = remember(
        torrentEnableDht,
        torrentStopSeedingAtRatioOne,
        torrentStopSeedingOnMobileData,
        torrentDefaultSequential
    ) {
        buildList {
            add(if (torrentEnableDht) tr("DHT on") else tr("DHT off"))
            if (torrentStopSeedingAtRatioOne) add(tr("Auto-stop at 1.0 ratio"))
            if (torrentDefaultSequential) add(tr("Sequential"))
        }.joinToString(" · ")
    }

    val advancedSummary = remember(
        globalSpeedLimitKbps,
        schedulerEnabled,
        dnsProvider,
        proxyType,
        nerdModeEnabled
    ) {
        buildList {
            if (globalSpeedLimitKbps > 0) add(tr("Limit {0}", speedLimitLabel))
            if (schedulerEnabled) add(tr("Schedule on"))
            if (dnsProvider != DnsProvider.SYSTEM) add(tr("DNS: {0}", dnsProvider.displayName))
            if (proxyType != ProxyType.DIRECT) add(tr("Proxy: {0}", proxyType.displayName))
            if (nerdModeEnabled) add(tr("Nerd Mode"))
        }.ifEmpty { listOf(tr("Speed cap, schedule, DNS & proxy")) }.joinToString(" · ")
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = 40.dp)
        ) {
            item(key = "settings_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Settings"),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    TextButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            expandedKeysCsv = if (allExpanded) "" else allSectionKeys.joinToString(",")
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (allExpanded) tr("Collapse all") else tr("Expand all"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            item(key = "settings_support_card") {
                SettingsTopSupportCard(onOpenDonateDialog = onOpenSupportDonateDialog)
            }

            item(key = "settings_quick_access") {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = tr("QUICK ACCESS"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        SettingsQuickSwitchRow(
                            title = tr("Wi-Fi Only Downloads"),
                            subtitle = tr("Pause downloads automatically on mobile data"),
                            checked = wifiOnlyDownloads,
                            onCheckedChange = onWifiOnlyChange
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        SettingsQuickSwitchRow(
                            title = tr("Battery Saver"),
                            subtitle = tr("Use fewer connections to save power"),
                            checked = batterySaverEnabled,
                            onCheckedChange = onBatterySaverChange
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenSpeedLimitDialog() }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("Speed Limit"),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr("Cap download speed to keep browsing smooth"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (globalSpeedLimitKbps > 0) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                }
                            ) {
                                Text(
                                    text = speedLimitLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (globalSpeedLimitKbps > 0) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        Text(
                            text = tr("Save Folder"),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        SaveLocationSelectorRow(
                            selectedDirectoryPath = downloadDirectory,
                            selectedTreeUri = downloadDirectoryTreeUri,
                            isCustomLocation = isCustomDefaultFolder,
                            onPickFolderClick = {
                                runCatching { defaultFolderPicker.launch(null) }
                                    .onFailure {
                                        Toast.makeText(
                                            context,
                                            tr("No system folder picker available"),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                            },
                            onResetDefaultClick = if (isCustomDefaultFolder) {
                                {
                                    onResetDownloadDirectory()
                                    Toast.makeText(
                                        context,
                                        tr("Restored default Downloads folder"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            } else null
                        )
                    }
                }
            }

            item(key = "label_general") {
                SettingsSectionLabel(tr("GENERAL"))
            }

            item(key = "sec_language") {
                LanguageSettingsRow(onClick = { showLanguageDialog = true })
            }

            item(key = "sec_appearance") {
                SettingsAccordionCard(
                    title = tr("Appearance"),
                    subtitle = "${themeStyle.displayName} · ${fontChoice.displayName}",
                    icon = Icons.Default.Palette,
                    expanded = "appearance" in expandedSet,
                    onToggle = { toggleSection("appearance") }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("Color Palette"),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (themeStyle == AppThemeStyle.CUSTOM) {
                            TextButton(
                                onClick = { showCustomColorDialog = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = tr("Customize"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 4.dp)
                    ) {
                        AppThemeStyle.entries.forEach { style ->
                            run {
                                val selected = themeStyle == style
                                val swatchPrimary = if (style == AppThemeStyle.CUSTOM) {
                                    parseHexColor(customThemePrimaryHex)
                                } else {
                                    style.previewPrimary
                                }
                                val swatchBg = if (style == AppThemeStyle.CUSTOM) {
                                    if (customThemeIsDark) Color(0xFF090C10) else Color(0xFFF8FAFC)
                                } else {
                                    style.previewBackground
                                }

                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                            else Color.Transparent
                                        )
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                            },
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (style == AppThemeStyle.CUSTOM) {
                                                onThemeStyleChange(AppThemeStyle.CUSTOM)
                                                showCustomColorDialog = true
                                            } else {
                                                onThemeStyleChange(style)
                                            }
                                        }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(swatchBg)
                                            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f), CircleShape)
                                    ) {
                                        if (style == AppThemeStyle.CUSTOM) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(swatchPrimary)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Palette,
                                                    contentDescription = tr("Custom Palette"),
                                                    tint = Color.White,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                            }
                                        } else {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clip(CircleShape)
                                                    .background(swatchPrimary)
                                            ) {
                                                if (selected) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = tr("Selected"),
                                                        tint = Color.White,
                                                        modifier = Modifier.size(10.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    AppIconPicker(
                        themeStyle = themeStyle,
                        customPrimaryHex = customThemePrimaryHex,
                        customIsDark = customThemeIsDark
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    Text(
                        text = tr("Font Style"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        AppFontFamily.entries.forEach { font ->
                            run {
                                val previewFamily = fontFamilyForChoice(font)
                                val isBoldOption = font == AppFontFamily.POPPINS_BOLD ||
                                    font == AppFontFamily.BARLOW_HEAVY ||
                                    font == AppFontFamily.CHAKRA_PETCH ||
                                    font == AppFontFamily.ORBITRON
                                FilterChip(
                                    selected = fontChoice == font,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onFontChoiceChange(font)
                                    },
                                    label = {
                                        Text(
                                            text = font.displayName,
                                            fontFamily = previewFamily,
                                            fontWeight = if (isBoldOption) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    Text(
                        text = tr("Card Size"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = tr("Size of download and torrent cards"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val cardSizes = TransferCardSize.entries
                        cardSizes.forEachIndexed { index, size ->
                            SegmentedButton(
                                selected = transferCardSize == size,
                                onClick = {
                                    if (transferCardSize != size) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onTransferCardSizeChange(size)
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(index, cardSizes.size),
                                icon = {},
                                label = { AutoFitText(size.displayName) }
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    SettingsQuickSwitchRow(
                        title = tr("File & Media Previews"),
                        subtitle = tr("Show thumbnails and icons on download cards"),
                        checked = showFilePreviews,
                        onCheckedChange = onShowFilePreviewsChange
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    SettingsQuickSwitchRow(
                        title = tr("Allow Once Prompt"),
                        subtitle = tr("Show a bar in browser tabs when a popup or trap link is blocked, so you can open it once"),
                        checked = browserAllowOncePrompt,
                        onCheckedChange = { enabled ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            UserPreferencesManager.setBrowserAllowOncePrompt(enabled)
                        }
                    )
                }
            }

            item(key = "sec_downloads") {
                SettingsAccordionCard(
                    title = tr("Downloads & Queue"),
                    subtitle = tr("{0} connections · {1} at once", maxConnections, maxConcurrentDownloads),
                    icon = Icons.Default.Download,
                    expanded = "downloads" in expandedSet,
                    onToggle = { toggleSection("downloads") }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("Connections per Download"),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "$maxConnections",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = maxConnections.toFloat(),
                        onValueChange = { onMaxConnectionsChange(it.roundToInt()) },
                        valueRange = 1f..32f,
                        steps = 30
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("Simultaneous Downloads"),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "$maxConcurrentDownloads",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = maxConcurrentDownloads.toFloat(),
                        onValueChange = { onMaxConcurrentChange(it.roundToInt()) },
                        valueRange = 1f..6f,
                        steps = 4
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    SettingsQuickSwitchRow(
                        title = tr("Duplicate File Alerts"),
                        subtitle = tr("Warn before downloading a file or link twice"),
                        checked = smartDuplicateDetection,
                        onCheckedChange = onSmartDuplicateDetectionChange
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    SettingsQuickSwitchRow(
                        title = tr("Reserve Disk Space"),
                        subtitle = tr("Claim the full file size before downloading, so a download never runs out of room halfway"),
                        checked = preallocateDiskSpace,
                        onCheckedChange = onPreallocateDiskSpaceChange
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    SettingsQuickSwitchRow(
                        title = tr("Auto-Detect Copied Links"),
                        subtitle = tr("Offer to download when you copy a file link"),
                        checked = clipboardGrabberEnabled,
                        onCheckedChange = onClipboardGrabberChange
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("When Deleting Downloads"),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = when (deletePreference) {
                                    DeleteActionPreference.ASK_ALWAYS -> tr("Ask every time")
                                    DeleteActionPreference.REMOVE_FROM_LIST_ONLY -> tr("Remove from list only")
                                    DeleteActionPreference.DELETE_WITH_FILE -> tr("Delete record and file")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        TextButton(
                            onClick = onResetDeletePreference,
                            enabled = deletePreference != DeleteActionPreference.ASK_ALWAYS
                        ) {
                            Text(tr("Reset"), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            item(key = "sec_data_speed") {
                SettingsAccordionCard(
                    title = tr("Data Saver & Turbo Speed"),
                    subtitle = dataSpeedSummary,
                    icon = Icons.Default.Speed,
                    expanded = "data_speed" in expandedSet,
                    onToggle = { toggleSection("data_speed") }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DataSaverSettingsCard(
                            wifiOnlyDownloads = wifiOnlyDownloads,
                            pauseOnMeteredData = pauseOnMeteredData,
                            dailyCellularCapMb = dailyCellularCapMb,
                            dailyCellularUsedBytes = dailyCellularUsedBytes,
                            perTaskCellularCapMb = perTaskCellularCapMb,
                            freeNightDataEnabled = freeNightDataEnabled,
                            freeNightStartMinute = freeNightStartMinute,
                            freeNightEndMinute = freeNightEndMinute,
                            onWifiOnlyChange = onWifiOnlyChange,
                            onPauseOnMeteredChange = onPauseOnMeteredChange,
                            onDailyCapChange = onDailyCapChange,
                            onResetDailyUsage = onResetDailyUsage,
                            onPerTaskCapChange = onPerTaskCapChange,
                            onFreeNightToggle = onFreeNightToggle,
                            onOpenFreeNightDialog = onOpenFreeNightDialog,
                            onTurnOffAllLimits = onTurnOffAllDataLimits
                        )
                        BandwidthPrioritySettingsCard(
                            enabled = bandwidthPriorityMode,
                            isDataUnrestricted = isDataUnrestricted,
                            isBatteryUnrestricted = isBatteryUnrestricted,
                            onToggle = onBandwidthPriorityToggle,
                            onRequestUnrestrictedData = onRequestUnrestrictedData,
                            onRequestBatteryExemption = onRequestBatteryExemption
                        )
                    }
                }
            }

            item(key = "sec_background_safety") {
                SettingsAccordionCard(
                    title = tr("Background & Safety"),
                    subtitle = backgroundSafetySummary,
                    icon = Icons.Default.Shield,
                    expanded = "background_safety" in expandedSet,
                    onToggle = { toggleSection("background_safety") }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BackgroundReliabilitySettingsCard(
                            isBatteryUnrestricted = isBatteryUnrestricted,
                            canScheduleExactAlarms = canScheduleExactAlarms,
                            autoResumeOnReconnect = autoResumeOnReconnect,
                            autoRefreshExpiredLinks = autoRefreshExpiredLinks,
                            batterySaverEnabled = batterySaverEnabled,
                            onBatterySaverChange = onBatterySaverChange,
                            onRequestBatteryExemption = onRequestBatteryExemption,
                            onRequestExactAlarms = onRequestExactAlarms,
                            onAutoResumeChange = onAutoResumeChange,
                            onAutoRefreshLinksChange = onAutoRefreshLinksChange,
                            oemGuide = oemGuide,
                            oemAutostartAllowed = oemAutostartAllowed,
                            oemAcknowledged = oemAcknowledged,
                            onOpenOemSettings = onOpenOemSettings,
                            onOemAcknowledgedChange = onOemAcknowledgedChange,
                            resumeInterruptedTransfers = resumeInterruptedTransfers,
                            onResumeInterruptedChange = onResumeInterruptedChange
                        )
                        FileSafetySettingsCard(
                            enabled = nativeSafetyScanEnabled,
                            cachedReportsCount = cachedSafetyReportsCount,
                            onToggleEnabled = onNativeSafetyScanChange,
                            onClearHistory = onClearSafetyReports
                        )
                    }
                }
            }

            item(key = "sec_storage") {
                SettingsAccordionCard(
                    title = tr("Storage"),
                    subtitle = com.getter.ui.components.storageSettingsSummary(),
                    icon = Icons.Default.Storage,
                    expanded = "storage" in expandedSet,
                    onToggle = { toggleSection("storage") }
                ) {
                    com.getter.ui.components.StorageSettingsPanel()
                }
            }

            item(key = "label_power_user") {
                SettingsSectionLabel(tr("POWER USER"))
            }

            item(key = "sec_media") {
                SettingsAccordionCard(
                    title = tr("Media Downloads"),
                    subtitle = com.getter.ui.components.mediaSettingsSummary(),
                    icon = Icons.Default.VideoLibrary,
                    expanded = "media" in expandedSet,
                    onToggle = { toggleSection("media") }
                ) {
                    com.getter.ui.components.MediaSettingsPanel()
                }
            }

            item(key = "sec_torrents") {
                SettingsAccordionCard(
                    title = tr("Torrents"),
                    subtitle = torrentsSummary,
                    icon = Icons.Default.Hub,
                    expanded = "torrents" in expandedSet,
                    onToggle = { toggleSection("torrents") }
                ) {
                    TorrentSettingsCard(
                        maxDownloadKbps = torrentMaxDownloadKbps,
                        maxUploadKbps = torrentMaxUploadKbps,
                        stopSeedingAtRatioOne = torrentStopSeedingAtRatioOne,
                        stopSeedingOnMobileData = torrentStopSeedingOnMobileData,
                        enableDht = torrentEnableDht,
                        enablePex = torrentEnablePex,
                        enableLsd = torrentEnableLsd,
                        showPeerCountries = torrentPeerCountries,
                        encryptionMode = torrentEncryptionMode,
                        defaultSequential = torrentDefaultSequential,
                        onMaxDownloadKbpsChange = onTorrentMaxDownloadKbpsChange,
                        onMaxUploadKbpsChange = onTorrentMaxUploadKbpsChange,
                        onStopSeedingAtRatioOneChange = onTorrentStopSeedingAtRatioOneChange,
                        onStopSeedingOnMobileDataChange = onTorrentStopSeedingOnMobileDataChange,
                        onEnableDhtChange = onTorrentEnableDhtChange,
                        onEnablePexChange = onTorrentEnablePexChange,
                        onEnableLsdChange = onTorrentEnableLsdChange,
                        onShowPeerCountriesChange = onTorrentPeerCountriesChange,
                        onEncryptionModeChange = onTorrentEncryptionModeChange,
                        onDefaultSequentialChange = onTorrentDefaultSequentialChange,
                        autoExportToPublicDownloads = torrentAutoExportToPublicDownloads,
                        autoInjectPublicTrackers = torrentAutoInjectPublicTrackers,
                        publicTrackerCount = torrentPublicTrackerCount,
                        trackersUpdatedAtMs = torrentTrackersUpdatedAtMs,
                        dhtNodeCount = torrentDhtNodeCount,
                        hasSavedDhtState = torrentHasSavedDhtState,
                        onAutoExportToPublicDownloadsChange = onTorrentAutoExportChange,
                        onAutoInjectPublicTrackersChange = onTorrentAutoInjectTrackersChange,
                        onUpdatePublicTrackers = onUpdatePublicTrackers,
                        onSaveDhtStateNow = onSaveDhtStateNow,
                        onClearDhtState = onClearDhtState
                    )
                }
            }

            item(key = "sec_advanced") {
                SettingsAccordionCard(
                    title = tr("Network, Schedule & Advanced"),
                    subtitle = advancedSummary,
                    icon = Icons.Default.Tune,
                    expanded = "advanced" in expandedSet,
                    onToggle = { toggleSection("advanced") }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(modifier = Modifier.padding(14.dp)) {
                                SettingsQuickSwitchRow(
                                    title = tr("Advanced Stats (Nerd Mode)"),
                                    subtitle = tr("Live chunk & piece maps, active connections, server speed & CDN info"),
                                    checked = nerdModeEnabled,
                                    onCheckedChange = onNerdModeChange
                                )
                            }
                        }

                        PowerNetworkSettingsContent(
                            globalSpeedLimitKbps = globalSpeedLimitKbps,
                            throttleOnlyOnMetered = throttleOnlyOnMetered,
                            onOpenSpeedLimitDialog = onOpenSpeedLimitDialog,
                            onThrottleMeteredChange = onThrottleMeteredChange,
                            schedulerEnabled = schedulerEnabled,
                            schedulerStartMinute = schedulerStartMinute,
                            schedulerEndMinute = schedulerEndMinute,
                            onSchedulerToggle = onSchedulerToggle,
                            onOpenSchedulerDialog = onOpenSchedulerDialog,
                            dnsProvider = dnsProvider,
                            onDnsProviderChange = onDnsProviderChange,
                            proxyType = proxyType,
                            proxyHost = proxyHost,
                            proxyPort = proxyPort,
                            proxyUsername = proxyUsername,
                            proxyPassword = proxyPassword,
                            onSaveProxyConfig = onSaveProxyConfig,
                            realDebridApiKey = realDebridApiKey,
                            allDebridApiKey = allDebridApiKey,
                            onSaveRealDebridKey = onSaveRealDebridKey,
                            onSaveAllDebridKey = onSaveAllDebridKey
                        )
                    }
                }
            }

            item(key = "sec_about_updates") {
                val aboutSubtitle = when (appUpdateState) {
                    is AppUpdateState.Available -> tr("Update ready: v{0}", appUpdateState.release.versionName)
                    is AppUpdateState.ReadyToInstall -> tr("Ready to install: v{0}", appUpdateState.release.versionName)
                    is AppUpdateState.Downloading -> tr("Downloading v{0}…", appUpdateState.release.versionName)
                    is AppUpdateState.Checking -> tr("Checking for updates…")
                    else -> tr("Version {0}", BuildConfig.VERSION_NAME)
                }
                SettingsAccordionCard(
                    title = tr("About & App Updates"),
                    subtitle = aboutSubtitle,
                    icon = Icons.Default.SystemUpdate,
                    expanded = "about_updates" in expandedSet,
                    onToggle = { toggleSection("about_updates") }
                ) {
                    AboutUpdatesSettingsCard(
                        autoCheckAppUpdates = autoCheckAppUpdates,
                        onAutoCheckAppUpdatesChange = onAutoCheckAppUpdatesChange,
                        appUpdateState = appUpdateState,
                        lastAppUpdateCheckAtMs = lastAppUpdateCheckAtMs,
                        onCheckNow = onCheckAppUpdatesNow,
                        onOpenUpdateDialog = onOpenAppUpdateDialog
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun SettingsQuickSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SettingsAccordionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "settings_accordion_chevron"
    )
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            width = 1.dp,
            color = if (expanded) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (expanded) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (expanded) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = if (expanded) tr("Collapse {0}", title) else tr("Expand {0}", title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(22.dp)
                        .rotate(chevronRotation)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                ) {
                    HorizontalDivider(
                        modifier = Modifier.padding(bottom = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    content()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomColorPaletteDialog(
    initialHex: String,
    initialIsDark: Boolean,
    onDismiss: () -> Unit,
    onApply: (hex: String, isDark: Boolean) -> Unit
) {
    var selectedHex by remember { mutableStateOf(initialHex.uppercase()) }
    var isDark by remember { mutableStateOf(initialIsDark) }
    var hexInputText by remember { mutableStateOf(initialHex.removePrefix("#").uppercase()) }
    var hexError by remember { mutableStateOf(false) }

    val presetColors = remember {
        listOf(
            "#00E5FF",
            "#8B5CF6",
            "#EC4899",
            "#F97316",
            "#10B981",
            "#F59E0B",
            "#0284C7",
            "#84CC16",
            "#EF4444",
            "#AB47BC",
            "#6366F1",
            "#14B8A6",
            "#F43F5E",
            "#EAB308",
            "#06B6D4",
            "#D946EF"
        )
    }

    val previewColor = remember(selectedHex) { parseHexColor(selectedHex) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Palette,
                    contentDescription = null,
                    tint = previewColor
                )
                Text(
                    text = tr("Custom Color Palette"),
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = tr("Base Theme Mode"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = isDark,
                        onClick = { isDark = true },
                        label = { Text(tr("Dark (OLED)")) },
                        leadingIcon = if (isDark) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = !isDark,
                        onClick = { isDark = false },
                        label = { Text(tr("Light")) },
                        leadingIcon = if (!isDark) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = tr("Preset Accents"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    presetColors.forEach { hex ->
                        val color = parseHexColor(hex)
                        val isCurrent = selectedHex.equals(hex, ignoreCase = true)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (isCurrent) 2.5.dp else 1.dp,
                                    color = if (isCurrent) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable {
                                    selectedHex = hex.uppercase()
                                    hexInputText = hex.removePrefix("#").uppercase()
                                    hexError = false
                                }
                        ) {
                            if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = tr("Selected"),
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = tr("Custom Hex Color"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = hexInputText,
                        onValueChange = { input ->
                            val filtered = input.filter { it.isLetterOrDigit() }.take(6).uppercase()
                            hexInputText = filtered
                            if (filtered.length == 6) {
                                selectedHex = "#$filtered"
                                hexError = false
                            } else {
                                hexError = filtered.isNotEmpty() && filtered.length < 6
                            }
                        },
                        label = { Text(tr("Hex Code")) },
                        prefix = { Text("#") },
                        isError = hexError,
                        supportingText = if (hexError) {
                            { Text(tr("Enter a 6-digit hex code (e.g. 00E5FF)")) }
                        } else null,
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(previewColor)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                    )
                }

                Text(
                    text = tr("Live Theme Preview"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isDark) Color(0xFF10151C) else Color(0xFFF1F5F9),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = tr("Sample Card"),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isDark) Color(0xFFF0F6FC) else Color(0xFF0F172A)
                            )
                            Surface(
                                shape = CircleShape,
                                color = previewColor.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = tr("Active"),
                                    color = previewColor,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Button(
                            onClick = {},
                            colors = ButtonDefaults.buttonColors(
                                containerColor = previewColor,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(tr("Primary Button Preview"))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalHex = if (selectedHex.startsWith("#")) selectedHex else "#$selectedHex"
                    onApply(finalHex, isDark)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = previewColor,
                    contentColor = Color.White
                )
            ) {
                Text(tr("Apply Palette"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel"))
            }
        }
    )
}

@Composable
private fun AboutUpdatesSettingsCard(
    autoCheckAppUpdates: Boolean,
    onAutoCheckAppUpdatesChange: (Boolean) -> Unit,
    appUpdateState: AppUpdateState,
    lastAppUpdateCheckAtMs: Long,
    onCheckNow: () -> Unit,
    onOpenUpdateDialog: () -> Unit
) {
    val hasAvailableOrDownload = appUpdateState is AppUpdateState.Available ||
        appUpdateState is AppUpdateState.Downloading ||
        appUpdateState is AppUpdateState.ReadyToInstall

    val lastCheckedLabel = remember(lastAppUpdateCheckAtMs, appUpdateState) {
        when (appUpdateState) {
            is AppUpdateState.Checking -> tr("Contacting update server…")
            is AppUpdateState.UpToDate -> tr("Up to date (v{0})", BuildConfig.VERSION_NAME)
            is AppUpdateState.Available -> tr("Update available: v{0}", appUpdateState.release.versionName)
            is AppUpdateState.Downloading -> tr("Downloading v{0}…", appUpdateState.release.versionName)
            is AppUpdateState.ReadyToInstall -> tr("Downloaded v{0} — ready to install", appUpdateState.release.versionName)
            is AppUpdateState.Error -> appUpdateState.message
            AppUpdateState.Idle -> {
                if (!AppUpdateManager.isUpdateFeedConfigured()) {
                    tr("Update feed URL not configured in build yet")
                } else if (lastAppUpdateCheckAtMs > 0L) {
                    val fmt = java.text.DateFormat.getDateTimeInstance(
                        java.text.DateFormat.SHORT,
                        java.text.DateFormat.SHORT
                    )
                    tr("Last checked: {0}", fmt.format(java.util.Date(lastAppUpdateCheckAtMs)))
                } else {
                    tr("Never checked yet")
                }
            }
        }
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Getter v{0}", BuildConfig.VERSION_NAME),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr("Build {0} · {1}", BuildConfig.VERSION_CODE, AppUpdateManager.primaryDeviceAbi()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = if (BuildConfig.DEBUG) tr("Debug") else tr("Release"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SettingsQuickSwitchRow(
                title = tr("Auto-check for updates"),
                subtitle = tr("Check quietly once a day when app opens"),
                checked = autoCheckAppUpdates,
                onCheckedChange = onAutoCheckAppUpdatesChange
            )

            Text(
                text = lastCheckedLabel,
                style = MaterialTheme.typography.bodySmall,
                color = when (appUpdateState) {
                    is AppUpdateState.Error -> MaterialTheme.colorScheme.error
                    is AppUpdateState.Available,
                    is AppUpdateState.ReadyToInstall -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )

            com.getter.ui.components.AdaptiveButtonRow(
                modifier = Modifier.fillMaxWidth(),
                spacing = 10.dp
            ) {
                FilledTonalButton(
                    onClick = onCheckNow,
                    enabled = appUpdateState !is AppUpdateState.Checking &&
                        appUpdateState !is AppUpdateState.Downloading
                ) {
                    Text(
                        text = if (appUpdateState is AppUpdateState.Checking) tr("Checking…") else tr("Check for Updates"),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                if (hasAvailableOrDownload) {
                    Button(
                        onClick = onOpenUpdateDialog
                    ) {
                        Text(
                            text = if (appUpdateState is AppUpdateState.ReadyToInstall) tr("Install Now") else tr("View Update"),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = tr("Open-Source Credits"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = tr("Getter is built using these open-source libraries:"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val credits = remember {
                    listOf(
                        "libtorrent4j" to tr("BitTorrent & magnet engine (MIT)"),
                        "Jetpack Compose, Room & WebKit" to tr("Android UI, storage & browser (Apache-2.0)"),
                        "Kotlin Coroutines" to tr("Concurrency & background work (Apache-2.0)"),
                        "yt-dlp" to tr("Finds videos and qualities on supported sites (Unlicense)"),
                        "youtubedl-android" to tr("Runs yt-dlp and FFmpeg on Android (GPL-3.0)"),
                        "FFmpeg" to tr("Joins video and audio, converts to MP3 (LGPL-2.1+ / GPL)"),
                        "Mister Download Manager" to tr("Link capture & file types, adapted (GPL-3.0-or-later)"),
                        "Barlow, Chakra Petch, JetBrains Mono, Montserrat, Orbitron, Poppins & Space Grotesk" to tr("App fonts (SIL Open Font License 1.1)")
                    )
                }
                credits.forEach { (name, role) ->
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = role,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppUpdateDialog(
    updateState: AppUpdateState,
    onDismiss: () -> Unit,
    onStartDownload: (AppUpdateRelease) -> Unit,
    onInstallApk: (java.io.File) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onSkipRelease: (AppUpdateRelease) -> Unit
) {
    val release = when (updateState) {
        is AppUpdateState.Available -> updateState.release
        is AppUpdateState.Downloading -> updateState.release
        is AppUpdateState.ReadyToInstall -> updateState.release
        is AppUpdateState.Error -> updateState.lastRelease
        else -> null
    } ?: return

    val isDownloading = updateState is AppUpdateState.Downloading
    val isReady = updateState is AppUpdateState.ReadyToInstall
    val isError = updateState is AppUpdateState.Error

    AlertDialog(
        onDismissRequest = { if (!isDownloading && !release.mandatory) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 520.dp),
        icon = {
            Icon(
                imageVector = Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = when {
                    isReady -> tr("Getter v{0} Ready", release.versionName)
                    isDownloading -> tr("Downloading v{0}…", release.versionName)
                    else -> tr("Update Available: v{0}", release.versionName)
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("Installed: v{0} → New: v{1}", BuildConfig.VERSION_NAME, release.versionName),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )

                if (release.changelog.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(12.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = release.changelog,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                if (updateState is AppUpdateState.Downloading) {
                    val fraction = updateState.progressFraction
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (fraction >= 0f) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        val dlText = MdmFileUtils.formatByteCount(updateState.downloadedBytes)
                        val totalText = if (updateState.totalBytes > 0L) {
                            MdmFileUtils.formatByteCount(updateState.totalBytes)
                        } else {
                            "…"
                        }
                        val pctText = if (fraction >= 0f) " (${(fraction * 100f).roundToInt()}%)" else ""
                        Text(
                            text = "$dlText / $totalText$pctText",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (isReady) {
                    Text(
                        text = tr("APK verified cleanly. Tap Install APK to upgrade Getter (all downloads & settings remain intact)."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (updateState is AppUpdateState.Error) {
                    Text(
                        text = trDynamic(updateState.message),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            when (updateState) {
                is AppUpdateState.ReadyToInstall -> {
                    Button(onClick = { onInstallApk(updateState.apkFile) }) {
                        Text(tr("Install APK"), maxLines = 1, softWrap = false)
                    }
                }
                is AppUpdateState.Downloading -> {
                    Button(onClick = {}, enabled = false) {
                        Text(tr("Downloading…"), maxLines = 1, softWrap = false)
                    }
                }
                else -> {
                    Button(onClick = { onStartDownload(release) }) {
                        Text(if (isError) tr("Retry Download") else tr("Update Now"), maxLines = 1, softWrap = false)
                    }
                }
            }
        },
        dismissButton = {
            if (!isDownloading) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val fallbackUrl = release.releasePageUrl ?: release.apkUrl
                    if (fallbackUrl.isNotBlank()) {
                        TextButton(onClick = { onOpenInBrowser(fallbackUrl) }) {
                            Text(tr("Browser"), maxLines = 1, softWrap = false)
                        }
                    }
                    if (!release.mandatory) {
                        TextButton(onClick = { onSkipRelease(release) }) {
                            Text(tr("Skip"), maxLines = 1, softWrap = false)
                        }
                        TextButton(onClick = onDismiss) {
                            Text(tr("Later"), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    )
}
