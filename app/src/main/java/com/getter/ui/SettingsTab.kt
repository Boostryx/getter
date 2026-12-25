package com.getter.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.AppUpdateManager
import com.getter.core.BackgroundPermissionsHelper
import com.getter.core.DnsOverHttpsResolver
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadScheduler
import com.getter.core.FileSafetyScanner
import com.getter.core.OemBackgroundGuide
import com.getter.core.OemBackgroundSettings
import com.getter.core.ProxyType
import com.getter.core.UserPreferencesManager
import com.getter.core.onNetworkOrPolicyChanged
import com.getter.core.refreshDynamicRateLimits
import com.getter.core.refreshSchedulerState
import com.getter.core.tr
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.applyEngineSettings
import com.getter.torrent.onNetworkOrPolicyChanged
import com.getter.torrent.refreshPublicTrackersList
import com.getter.ui.screens.SettingsScreen
import com.getter.ui.theme.AppFontFamily
import com.getter.ui.theme.AppThemeStyle
import com.getter.ui.theme.LocalTransferCardSize

/** The Settings tab: reads the saved settings and stores what the user changes. */
@Composable
internal fun SettingsTab(
    themeStyle: AppThemeStyle,
    fontChoice: AppFontFamily,
    customThemePrimaryHex: String,
    customThemeIsDark: Boolean,
    isBatteryUnrestricted: Boolean,
    isDataUnrestricted: Boolean,
    canScheduleExactAlarms: Boolean,
    oemGuide: OemBackgroundGuide?,
    oemAutostartAllowed: Boolean?,
    oemAcknowledged: Boolean,
    onAskBandwidthPriorityPermission: () -> Unit,
    onOpenFreeNightDialog: () -> Unit,
    onOpenSpeedLimitDialog: () -> Unit,
    onOpenSchedulerDialog: () -> Unit,
    onCheckAppUpdatesNow: () -> Unit,
    onOpenAppUpdateDialog: () -> Unit,
    onOpenSupportDonateDialog: () -> Unit
) {
    val context = LocalContext.current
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
    val resumeInterruptedTransfers by UserPreferencesManager.resumeInterruptedTransfers.collectAsStateWithLifecycle()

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
                    onAskBandwidthPriorityPermission()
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
        onOpenFreeNightDialog = onOpenFreeNightDialog,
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
        onOpenSpeedLimitDialog = onOpenSpeedLimitDialog,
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
        onOpenSchedulerDialog = onOpenSchedulerDialog,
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
        onCheckAppUpdatesNow = onCheckAppUpdatesNow,
        onOpenAppUpdateDialog = onOpenAppUpdateDialog,
        onOpenSupportDonateDialog = onOpenSupportDonateDialog
    )
}
