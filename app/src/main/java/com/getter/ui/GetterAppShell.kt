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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.getter.BuildConfig
import com.getter.browser.BrowserTab
import com.getter.core.MemoryRelief
import com.getter.core.findExistingMediaDuplicate
import com.getter.core.filePartRequest
import com.getter.core.enqueueFilePart
import com.getter.core.AppUpdateManager
import com.getter.core.AppUpdateState
import com.getter.core.BackgroundPermissionsHelper
import com.getter.core.DeleteActionPreference
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadScheduler
import com.getter.core.DownloadStatus
import com.getter.core.DownloadTask
import com.getter.core.DuplicateMatch
import com.getter.core.ErrorNotices
import com.getter.core.FileSafetyScanner
import com.getter.core.OemBackgroundSettings
import com.getter.core.SafetyVerdict
import com.getter.core.SystemFileIntegration
import com.getter.core.UserPreferencesManager
import com.getter.core.cancelTaskSchedule
import com.getter.core.isRefused
import com.getter.core.loginSite
import com.getter.core.refreshPageUrlFor
import com.getter.core.resumePendingBackgroundWork
import com.getter.core.scheduleTasks
import com.getter.core.setTaskSpeedLimit
import com.getter.core.streamMediaDownload
import com.getter.core.tr
import com.getter.core.trDynamic
import com.getter.search.added.SourceChecker
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.TorrentFileHelper
import com.getter.torrent.TorrentParseState
import com.getter.torrent.TorrentTask
import com.getter.torrent.addCustomTrackers
import com.getter.torrent.applyEngineSettings
import com.getter.torrent.cancelTorrentSchedule
import com.getter.torrent.exportTorrentToPublicDownloads
import com.getter.torrent.forceReannounce
import com.getter.torrent.parseTorrentSource
import com.getter.torrent.scheduleTorrentStart
import com.getter.torrent.setTorrentSpeedLimits
import com.getter.torrent.streamOrOpenTorrentFile
import com.getter.ui.browser.BrowserDownload
import com.getter.ui.components.AddDownloadUrlDialog
import com.getter.ui.components.AddTorrentPreFlightDialog
import com.getter.ui.components.AddTorrentSourceDialog
import com.getter.ui.components.AppBottomBar
import com.getter.ui.components.AppNavigationRail
import com.getter.ui.components.DebridRequest
import com.getter.ui.components.DebridTorrentDialog
import com.getter.ui.components.AppUpdateDialog
import com.getter.ui.components.BandwidthPriorityPermissionDialog
import com.getter.ui.components.BatchImportDialog
import com.getter.ui.components.DownloadDetailsBottomSheet
import com.getter.ui.components.DownloadSignInDialog
import com.getter.ui.components.DualOptionDeleteDialog
import com.getter.ui.components.DuplicateDownloadConfirmDialog
import com.getter.ui.components.FileSafetyReportDialog
import com.getter.ui.components.FirstRunSetupDialog
import com.getter.ui.components.HarmfulFileOpenWarningDialog
import com.getter.ui.components.MediaPreviewLoader
import com.getter.ui.components.PreFlightDownloadDialog
import com.getter.ui.components.RawHeadersDialog
import com.getter.ui.components.ScheduleDownloadDialog
import com.getter.ui.components.SupportAndDonateDialog
import com.getter.ui.components.TorrentDeleteDialog
import com.getter.ui.components.TorrentDetailsBottomSheet
import com.getter.ui.components.TorrentVlcStreamingTipDialog
import com.getter.ui.components.VLC_PACKAGE_NAME
import com.getter.ui.components.buildFirstRunSetupSteps
import com.getter.ui.components.videoAddedText
import com.getter.ui.navigation.AppDestination
import com.getter.ui.navigation.KeptTab
import com.getter.ui.navigation.OwnScope
import com.getter.ui.navigation.outOfSightUnless
import com.getter.ui.screens.BrowserNavigationRequest
import com.getter.ui.screens.BrowserScreen
import com.getter.ui.screens.IncomingPage
import com.getter.ui.screens.DownloadsScreen
import com.getter.ui.screens.TorrentsScreen
import com.getter.ui.search.SourcesModel
import com.getter.ui.search.SourcesSheet
import com.getter.ui.theme.AppFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

data class PreFlightRequest(
    val url: String,
    val suggestedName: String? = null,
    val initialNameIsUserProvided: Boolean = false,
    val cookies: String? = null,
    val userAgent: String? = null,
    val refererUrl: String? = null,
    val fromBrowser: Boolean = false,
    // Set for links from the browser.
    val browserLink: BrowserDownload? = null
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
    fontChoice: AppFontFamily,
    incomingSharedRequest: PreFlightRequest?,
    onConsumeSharedRequest: () -> Unit,
    incomingTorrentRequest: IncomingTorrentRequest? = null,
    onConsumeTorrentRequest: () -> Unit = {},
    incomingPage: IncomingPage? = null,
    onConsumePage: () -> Unit = {},
    incomingCancelRequest: NotificationCancelRequest? = null,
    onConsumeCancelRequest: () -> Unit = {}
) {
    var notificationCancelRequest by remember { mutableStateOf<NotificationCancelRequest?>(null) }
    var currentDestination by rememberSaveable { mutableStateOf(AppDestination.DOWNLOADS) }
    var browserInitialized by rememberSaveable { mutableStateOf(false) }
    // Where the browser was opened from, and where leaving it goes back to.
    var tabBehindBrowser by rememberSaveable { mutableStateOf(AppDestination.DOWNLOADS) }
    var showAddDownloadDialog by rememberSaveable { mutableStateOf(false) }
    var mediaFinderUrl by rememberSaveable { mutableStateOf<String?>(null) }
    // Not saved: it can come from an Incognito tab.
    var linkWithVideo by remember { mutableStateOf<BrowserDownload?>(null) }
    var showAddTorrentSourceDialog by rememberSaveable { mutableStateOf(false) }
    var showBatchImportDialog by rememberSaveable { mutableStateOf(false) }
    var batchImportInitialInput by rememberSaveable { mutableStateOf("") }
    var batchFromIncognito by rememberSaveable { mutableStateOf(false) }
    var batchPageUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var batchNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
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

    // The lists of downloads and torrents change all the time while something is loading. Only what shows them may
    // read them, or the whole app is built anew with every step.
    val refreshingTaskId by DownloadManagerCore.refreshingTaskId.collectAsStateWithLifecycle()
    val scheduleBannerText by DownloadManagerCore.scheduleBannerText.collectAsStateWithLifecycle()
    val networkSnapshot by DownloadManagerCore.networkState.collectAsStateWithLifecycle()
    val torrentEngineError by TorrentEngineManager.engineError.collectAsStateWithLifecycle()

    val maxConnections by UserPreferencesManager.maxThreadsPerTask.collectAsStateWithLifecycle()
    val batteryPromptDismissed by UserPreferencesManager.batteryPromptDismissed.collectAsStateWithLifecycle()
    val downloadDirectory by UserPreferencesManager.downloadDirectory.collectAsStateWithLifecycle()
    val deletePref by UserPreferencesManager.deleteActionPreference.collectAsStateWithLifecycle()
    val clipboardGrabberEnabled by UserPreferencesManager.clipboardGrabberEnabled.collectAsStateWithLifecycle()
    val nerdModeEnabled by UserPreferencesManager.nerdModeEnabled.collectAsStateWithLifecycle()
    val showFilePreviews by UserPreferencesManager.showFilePreviews.collectAsStateWithLifecycle()
    val batterySaverEnabled by UserPreferencesManager.batterySaverEnabled.collectAsStateWithLifecycle()
    val smartDuplicateDetection by UserPreferencesManager.smartDuplicateDetection.collectAsStateWithLifecycle()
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

    val torrentDefaultSequential by UserPreferencesManager.torrentDefaultSequential.collectAsStateWithLifecycle()

    val globalSpeedLimitKbps by UserPreferencesManager.globalSpeedLimitKbps.collectAsStateWithLifecycle()
    val appUpdateState by AppUpdateManager.state.collectAsStateWithLifecycle()
    val autoCheckAppUpdates by UserPreferencesManager.autoCheckAppUpdates.collectAsStateWithLifecycle()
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
    var debridRequest by remember { mutableStateOf<DebridRequest?>(null) }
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
                magnetOrUrl.takeIf { TorrentFileHelper.isTorrentUrl(it) }
                    ?.substringBefore('?')?.substringAfterLast('/')?.ifBlank { null } ?: tr("Remote .torrent")
            else -> tr("Torrent")
        }
        torrentParseState = TorrentParseState.Parsing(
            sourceLabel = label,
            rawMagnetUri = magnetOrUrl?.takeIf { TorrentFileHelper.isCompleteMagnet(it) }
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
                        rawMagnetUri = magnetOrUrl?.takeIf { TorrentFileHelper.isCompleteMagnet(it) }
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

    val sourcesModel: SourcesModel = viewModel()
    LaunchedEffect(incomingSharedRequest) {
        if (incomingSharedRequest != null) {
            val sharedUrl = incomingSharedRequest.url
            val isForSearch = SourceChecker.isSiteFileLink(sharedUrl)
            // A shared YouTube/Reddit/Vimeo page isn't a file: open the quality picker for it.
            if (isForSearch) {
                sourcesModel.openFor(sharedUrl)
            } else if (sharedUrl.startsWith("http", ignoreCase = true) &&
                com.getter.media.MediaSniffer.isVideoPageUrl(sharedUrl)
            ) {
                mediaFinderUrl = sharedUrl
            } else {
                pendingPreFlight = incomingSharedRequest
            }
            onConsumeSharedRequest()
            currentDestination = if (isForSearch) AppDestination.SEARCH else AppDestination.DOWNLOADS
        }
    }

    LaunchedEffect(incomingPage) {
        if (incomingPage != null) {
            pendingBrowserNavigation = BrowserNavigationRequest(
                url = incomingPage.url,
                inNewTab = true,
                useTabWithIt = incomingPage.isFromHomeScreen,
                isFromOutside = true
            )
            browserInitialized = true
            currentDestination = AppDestination.BROWSER
            onConsumePage()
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

    LaunchedEffect(Unit) { MemoryRelief.calls.drop(1).collect { MediaPreviewLoader.clear() } }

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

    // The open tab is only read in small scopes, so that changing it doesn't build this whole function anew.
    LaunchedEffect(Unit) {
        snapshotFlow { currentDestination }.collect {
            if (it == AppDestination.BROWSER) browserInitialized = true else tabBehindBrowser = it
        }
    }
    OwnScope {
        BackHandler(enabled = currentDestination != AppDestination.DOWNLOADS) {
            currentDestination = if (currentDestination == AppDestination.BROWSER) tabBehindBrowser else AppDestination.DOWNLOADS
        }
    }

    DisposableEffect(lifecycleOwner, clipboardGrabberEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && clipboardGrabberEnabled) {
                val clipUrl = SystemFileIntegration.inspectClipboardForDownloadableUrl(context)
                if (!clipUrl.isNullOrBlank()) {
                    val alreadyInDownloads = DownloadManagerCore.activeDownloads.value.any { it.url.equals(clipUrl, ignoreCase = true) }
                    val clipMagnetHash = if (TorrentFileHelper.isMagnetUri(clipUrl)) {
                        TorrentFileHelper.extractInfoHashFromMagnet(clipUrl)
                    } else null
                    val alreadyInTorrents = clipMagnetHash != null &&
                        TorrentEngineManager.torrents.value.any { it.infoHash.equals(clipMagnetHash, ignoreCase = true) }
                    val previouslyIgnored = UserPreferencesManager.getLastIgnoredClipboardUrl() == clipUrl
                    if (!alreadyInDownloads && !alreadyInTorrents && !previouslyIgnored && !SourceChecker.isSiteFileLink(clipUrl)) {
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

    val refreshTargetTask = refreshingTaskId?.let { liveDownload(it) }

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

    fun openUrlInBrowser(url: String, inNewTab: Boolean = false, fromOpenTab: Boolean = false) {
        pendingBrowserNavigation = BrowserNavigationRequest(url = url, inNewTab = inNewTab, fromOpenTab = fromOpenTab)
        browserInitialized = true
        currentDestination = AppDestination.BROWSER
    }

    var signInTask by remember { mutableStateOf<DownloadTask?>(null) }

    fun triggerRefreshFlow(task: DownloadTask) {
        if (task.loginSite != null) {
            signInTask = task
            return
        }
        val targetReferer = DownloadManagerCore.refreshPageUrlFor(task) ?: if (task.isRefused) task.url else "https://www.google.com"
        DownloadManagerCore.setPendingRefreshTask(task.id)
        openUrlInBrowser(url = targetReferer)
    }

    val useNavigationRail = configuration.screenWidthDp >= 600
    // The side bar has no room for the add button on a phone held sideways, so there it floats over the list.
    val floatingAddButton = !useNavigationRail || configuration.screenHeightDp < 480
    val railCutoutInsets = WindowInsets.displayCutout.only(WindowInsetsSides.Start)
    // The browser lies over the whole app and has a top bar of its own; only a fullscreen video hides that too.
    val isInBrowser by remember { derivedStateOf { currentDestination == AppDestination.BROWSER } }
    var browserVideoFullscreen by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavigationRail && !isInBrowser) {
                OwnScope {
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
                        hasHeader = !floatingAddButton,
                        showAction = !floatingAddButton && (currentDestination == AppDestination.DOWNLOADS || currentDestination == AppDestination.TORRENTS)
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
            }

            Scaffold(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (useNavigationRail && !isInBrowser) {
                            Modifier.consumeWindowInsets(railCutoutInsets.union(WindowInsets.systemBars.only(WindowInsetsSides.Start)))
                        } else {
                            Modifier
                        }
                    ),
                containerColor = MaterialTheme.colorScheme.background,
                // System bars without the side camera cutout (Android 10 counts the cutout as part of the bars).
                // The cutout is handled below: the screens pad for it on their own background, so it never shows as an
                // empty strip.
                contentWindowInsets = WindowInsets.systemBars.exclude(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                bottomBar = {
                    if (!useNavigationRail && !isInBrowser) {
                        AppBottomBar(
                            selected = currentDestination,
                            onSelect = { destination ->
                                if (currentDestination != destination) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentDestination = destination
                                }
                            }
                        )
                    }
                },
                floatingActionButton = {
                    AnimatedVisibility(
                        visible = floatingAddButton && (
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
                                if (!useNavigationRail) {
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
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                ) {
                    if (!isInBrowser) {
                        com.getter.ui.components.QuickVideoNotices(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .zIndex(3f)
                                // Above the button for a new download.
                                .padding(start = 16.dp, end = 16.dp, bottom = 88.dp)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier
                            .outOfSightUnless(!isInBrowser)
                            .fillMaxSize()
                            .zIndex(2f)
                    ) {
                        Box(modifier = Modifier.fillMaxSize().displayCutoutPadding()) {
                            KeptTab(isShown = currentDestination == AppDestination.DOWNLOADS) {
                                val downloads by DownloadManagerCore.activeDownloads.collectAsStateWithLifecycle()
                                val liveSegmentsMap by DownloadManagerCore.liveSegments.collectAsStateWithLifecycle()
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

                            KeptTab(isShown = currentDestination == AppDestination.TORRENTS) {
                                val torrents by TorrentEngineManager.torrents.collectAsStateWithLifecycle()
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

                            KeptTab(isShown = currentDestination == AppDestination.SEARCH) {
                                SearchTab(
                                    onReviewDownload = { pendingPreFlight = it },
                                    onChooseVideoQuality = { mediaFinderUrl = it },
                                    onOpenTorrent = { launchTorrentParse(magnetOrUrl = it) },
                                    onOpenUrl = { openUrlInBrowser(it, inNewTab = true) }
                                )
                            }

                            KeptTab(isShown = currentDestination == AppDestination.SETTINGS) {
                                SettingsTab(
                                    fontChoice = fontChoice,
                                    isBatteryUnrestricted = isBatteryUnrestricted,
                                    isDataUnrestricted = isDataUnrestricted,
                                    canScheduleExactAlarms = canScheduleExactAlarms,
                                    oemGuide = oemGuide,
                                    oemAutostartAllowed = oemAutostartAllowed,
                                    oemAcknowledged = oemAcknowledged,
                                    onAskBandwidthPriorityPermission = { showBandwidthPriorityPermissionDialog = true },
                                    onOpenFreeNightDialog = { showFreeNightDialog = true },
                                    onOpenSpeedLimitDialog = { showSpeedLimitDialog = true },
                                    onOpenSchedulerDialog = { showSchedulerDialog = true },
                                    // Runs in this scope so the check carries on when the user leaves the Settings tab.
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
                                                    ErrorNotices.show(context, trDynamic(res.message))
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

        if (browserInitialized) {
            // It keeps its size when it is left, as a big page needs long to arrange itself again. In landscape it runs
            // edge to edge and keeps its own buttons clear of a camera cutout.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (isInBrowser) 1f else -1f)
                    .alpha(if (isInBrowser) 1f else 0f)
                    .background(if (isInBrowser && browserVideoFullscreen) Color.Black else MaterialTheme.colorScheme.background)
                    .then(
                        if (isInBrowser && browserVideoFullscreen) {
                            Modifier
                        } else {
                            Modifier
                                .windowInsetsPadding(WindowInsets.systemBars.exclude(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)))
                                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Vertical))
                        }
                    )
            ) {
                BrowserScreen(
                    isVisible = isInBrowser,
                    navigationRequest = pendingBrowserNavigation,
                    onConsumeNavigationRequest = { pendingBrowserNavigation = null },
                    initialUrl = BrowserTab.DEFAULT_HOME_URL,
                    refreshTargetTask = refreshTargetTask,
                    onCancelRefreshMode = {
                        DownloadManagerCore.setPendingRefreshTask(null)
                    },
                    onFullscreenChanged = { browserVideoFullscreen = it },
                    onAddToSearch = sourcesModel::openFor,
                    onLeave = { currentDestination = tabBehindBrowser },
                    onRedirectToBatchDownload = { files, isIncognito, pageUrl ->
                        batchFromIncognito = isIncognito
                        batchPageUrl = pageUrl
                        batchNames = files.mapNotNull { (url, name) -> name?.let { url to it } }.toMap()
                        batchImportInitialInput = files.keys.joinToString("\n")
                        showBatchImportDialog = true
                    },
                    onOpenTorrentSource = { source, cookies, userAgent ->
                        launchTorrentParse(
                            magnetOrUrl = source,
                            cookies = cookies.ifBlank { null },
                            userAgent = userAgent.ifBlank { null }
                        )
                    },
                    onFindVideo = { linkWithVideo = it },
                    onStartDownload = { link ->
                        val (url, title, cookies, userAgent, refererUrl) = link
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
                        } else {
                            pendingPreFlight = PreFlightRequest(
                                url = url,
                                suggestedName = title.ifBlank { null },
                                cookies = cookies.ifBlank { null },
                                userAgent = userAgent.ifBlank { null },
                                refererUrl = refererUrl.ifBlank { null },
                                fromBrowser = true,
                                browserLink = link
                            )
                        }
                    }
                )
                if (isInBrowser && !browserVideoFullscreen) {
                    com.getter.ui.components.QuickVideoNotices(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = 16.dp, end = 16.dp, bottom = 88.dp)
                    )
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

    com.getter.ui.components.ErrorNoticeWindow()

    OwnScope {
        com.getter.ui.components.SupportRequestWindow(
            onDownloadsTab = currentDestination == AppDestination.DOWNLOADS,
            onDonate = { showSupportDonateDialog = true }
        )
    }

    com.getter.ui.components.QuickVideoWindow { openUrlInBrowser(it, inNewTab = true) }

    linkWithVideo?.let { link ->
        BrowserLinkVideoSheet(link, onDismiss = { linkWithVideo = null }) { openUrlInBrowser(it, inNewTab = true, fromOpenTab = true) }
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
            inBrowser = false,
            cookies = findCookies,
            userAgent = findUa,
            onDismiss = { mediaFinderUrl = null },
            onOpenPage = {
                mediaFinderUrl = null
                openUrlInBrowser(it, inNewTab = true)
            },
            onQueued = { title, startNow ->
                mediaFinderUrl = null
                Toast.makeText(context, videoAddedText(title, startNow), Toast.LENGTH_SHORT).show()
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
                Toast.makeText(context, tr("Added magnet — fetching metadata…"), Toast.LENGTH_SHORT).show()
            },
            onRetryMetadata = { rawMagnet ->
                launchTorrentParse(magnetOrUrl = rawMagnet)
            },
            onUseDebrid = {
                torrentParseJob?.cancel()
                torrentParseState = TorrentParseState.Idle
                debridRequest = it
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
                Toast.makeText(
                    context,
                    if (startNow) tr("Torrent started") else tr("Torrent added (paused)"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    debridRequest?.let { request ->
        DebridTorrentDialog(
            request = request,
            onDismiss = { debridRequest = null },
            onAdded = {
                debridRequest = null
                Toast.makeText(context, tr("Download started"), Toast.LENGTH_SHORT).show()
            }
        )
    }

    selectedTorrentForDetails?.let { liveTorrent(it.infoHash) }?.let { detailTorrent ->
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

    TorrentStreamBufferingWindow()

    if (showBatchImportDialog) {
        BatchImportDialog(
            defaultThreads = maxConnections,
            initialInput = batchImportInitialInput,
            names = batchNames,
            onDismiss = {
                showBatchImportDialog = false
                batchImportInitialInput = ""
                batchFromIncognito = false
                batchPageUrl = null
                batchNames = emptyMap()
            },
            onConfirmBatch = { urls, overrideCat, threads, startNow, videoOptions ->
                val count = DownloadManagerCore.enqueueBatch(
                    urls = urls,
                    overrideCategory = overrideCat,
                    threads = threads,
                    startImmediately = startNow,
                    context = context,
                    videoOptions = videoOptions,
                    fromIncognito = batchFromIncognito,
                    refererUrl = batchPageUrl,
                    names = batchNames
                )
                showBatchImportDialog = false
                batchImportInitialInput = ""
                batchFromIncognito = false
                batchPageUrl = null
                batchNames = emptyMap()
                if (count > 0) {
                    Toast.makeText(
                        context,
                        if (startNow) tr("Added {0} downloads", count) else tr("Queued {0} downloads for later", count),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(context, tr("Reading the playlist…"), Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    SourcesSheet(sourcesModel, onOpenPage = { openUrlInBrowser(it, inNewTab = true) })

    if (showSpeedLimitDialog) {
        SpeedLimitSettingDialog(onDismiss = { showSpeedLimitDialog = false })
    }

    if (showSchedulerDialog) {
        SchedulerSettingDialog(onDismiss = { showSchedulerDialog = false })
    }

    if (showFreeNightDialog) {
        FreeNightSettingDialog(canScheduleExactAlarms = canScheduleExactAlarms, onDismiss = { showFreeNightDialog = false })
    }

    notificationCancelRequest?.let { request ->
        val downloads by DownloadManagerCore.activeDownloads.collectAsStateWithLifecycle()
        CancelDownloadsDialog(
            request = request,
            downloads = downloads,
            onDismiss = { notificationCancelRequest = null }
        )
    }

    signInTask?.let { task -> DownloadSignInDialog(task, onDismiss = { signInTask = null }) }

    if (showDeleteAllConfirmDialog) {
        DeleteAllDownloadsDialog(onDismiss = { showDeleteAllConfirmDialog = false })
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
            browserGotFile = req.browserLink?.gotFile == true,
            onDismiss = { pendingPreFlight = null },
            onFindVideo = { page ->
                pendingPreFlight = null
                if (req.browserLink != null) linkWithVideo = req.browserLink.copy(url = page) else mediaFinderUrl = page
            },
            onOpenPage = { page ->
                pendingPreFlight = null
                openUrlInBrowser(page, inNewTab = true, fromOpenTab = req.fromBrowser)
            },
            onConfirm = { url, fileName, category, threads, referer, startImmediately, probeResult, customDir, customTreeUri, nameChosenByUser, clip ->
                val part = clip?.let {
                    DownloadManagerCore.filePartRequest(
                        url, fileName, it, req.cookies, req.userAgent, referer.ifBlank { null }, req.browserLink?.isIncognito == true
                    )
                }
                val startAction = {
                    if (part != null) {
                        DownloadManagerCore.enqueueFilePart(context, part, category, customDir, customTreeUri, startImmediately)
                    } else DownloadManagerCore.enqueueDownload(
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
                    } else {
                        Toast.makeText(context, tr("Added to queue (Download Later)"), Toast.LENGTH_SHORT).show()
                    }
                }

                val duplicate = if (smartDuplicateDetection) {
                    if (part != null) DownloadManagerCore.findExistingMediaDuplicate(part) else DownloadManagerCore.findExistingDuplicate(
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

    selectedTaskForDetails?.let { liveDownload(it.id) }?.let { detailTask ->
        val liveSegmentsMap by DownloadManagerCore.liveSegments.collectAsStateWithLifecycle()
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

    DirectStreamPrepWindow()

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
