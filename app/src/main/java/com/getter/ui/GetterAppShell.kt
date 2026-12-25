package com.getter.ui

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.BuildConfig
import com.getter.browser.BrowserTab
import com.getter.core.AppUpdateManager
import com.getter.core.AppUpdateState
import com.getter.core.BackgroundPermissionsHelper
import com.getter.core.DeleteActionPreference
import com.getter.core.DnsOverHttpsResolver
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadScheduler
import com.getter.core.DownloadStatus
import com.getter.core.DownloadTask
import com.getter.core.DuplicateMatch
import com.getter.core.FileSafetyScanner
import com.getter.core.MdmFileUtils
import com.getter.core.OemBackgroundSettings
import com.getter.core.ProxyType
import com.getter.core.SafetyVerdict
import com.getter.core.SystemFileIntegration
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.core.trDynamic
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.TorrentFileHelper
import com.getter.torrent.TorrentParseState
import com.getter.torrent.TorrentTask
import com.getter.ui.components.AddDownloadUrlDialog
import com.getter.ui.components.AddTorrentPreFlightDialog
import com.getter.ui.components.AddTorrentSourceDialog
import com.getter.ui.components.AppNavigationRail
import com.getter.ui.components.AppUpdateDialog
import com.getter.ui.components.BandwidthPriorityPermissionDialog
import com.getter.ui.components.BatchImportDialog
import com.getter.ui.components.DirectStreamPrepDialog
import com.getter.ui.components.DownloadDetailsBottomSheet
import com.getter.ui.components.DownloadSchedulerDialog
import com.getter.ui.components.DualOptionDeleteDialog
import com.getter.ui.components.DuplicateDownloadConfirmDialog
import com.getter.ui.components.FileSafetyReportDialog
import com.getter.ui.components.FirstRunSetupDialog
import com.getter.ui.components.FreeNightDataDialog
import com.getter.ui.components.GlobalSpeedLimitDialog
import com.getter.ui.components.HarmfulFileOpenWarningDialog
import com.getter.ui.components.PreFlightDownloadDialog
import com.getter.ui.components.RawHeadersDialog
import com.getter.ui.components.ScheduleDownloadDialog
import com.getter.ui.components.SupportAndDonateDialog
import com.getter.ui.components.TorrentDeleteDialog
import com.getter.ui.components.TorrentDetailsBottomSheet
import com.getter.ui.components.TorrentStreamBufferingDialog
import com.getter.ui.components.TorrentVlcStreamingTipDialog
import com.getter.ui.components.TorrentsScreen
import com.getter.ui.components.VLC_PACKAGE_NAME
import com.getter.ui.components.buildFirstRunSetupSteps
import com.getter.ui.navigation.AppDestination
import com.getter.ui.navigation.NavDestinationIcon
import com.getter.ui.screens.BrowserNavigationRequest
import com.getter.ui.screens.BrowserScreen
import com.getter.ui.screens.DownloadsScreen
import com.getter.ui.screens.SettingsScreen
import com.getter.ui.theme.AppFontFamily
import com.getter.ui.theme.AppThemeStyle
import com.getter.ui.theme.LocalTransferCardSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
