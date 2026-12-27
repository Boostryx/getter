package com.getter.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.getter.BuildConfig
import com.getter.core.AppUpdateState
import com.getter.core.DeleteActionPreference
import com.getter.core.DnsProvider
import com.getter.core.I18n
import com.getter.core.ProxyType
import com.getter.core.SystemFileIntegration
import com.getter.core.TorrentEncryptionMode
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.search.added.AddedSources
import com.getter.service.DownloadForegroundService
import com.getter.ui.components.AboutUpdatesSettingsCard
import com.getter.ui.components.AppIconPicker
import com.getter.ui.components.AutoFitText
import com.getter.ui.components.BackgroundReliabilitySettingsCard
import com.getter.ui.components.BandwidthPrioritySettingsCard
import com.getter.ui.components.CustomColorPaletteDialog
import com.getter.ui.components.DataSaverSettingsCard
import com.getter.ui.components.FileSafetySettingsCard
import com.getter.ui.components.LanguagePickerDialog
import com.getter.ui.components.LanguageSettingsRow
import com.getter.ui.components.PowerNetworkSettingsContent
import com.getter.ui.components.SaveLocationSelectorRow
import com.getter.ui.components.SettingsTopSupportCard
import com.getter.ui.components.TorrentSettingsCard
import com.getter.ui.search.SourcesList
import com.getter.ui.search.SourcesModel
import com.getter.ui.theme.AppFontFamily
import com.getter.ui.theme.AppThemeStyle
import com.getter.ui.theme.TransferCardSize
import com.getter.ui.theme.fontFamilyForChoice
import com.getter.ui.theme.parseHexColor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun SettingsScreen(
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
            "backup",
            "media",
            "torrents",
            "search_sources",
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

            item(key = "sec_backup") {
                SettingsAccordionCard(
                    title = tr("Backup & Restore"),
                    subtitle = tr("Save your settings and lists, or bring them back"),
                    icon = Icons.Default.SettingsBackupRestore,
                    expanded = "backup" in expandedSet,
                    onToggle = { toggleSection("backup") }
                ) {
                    com.getter.ui.components.BackupSettingsPanel()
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

            item(key = "sec_search_sources") {
                SearchSourcesCard(expanded = "search_sources" in expandedSet, onToggle = { toggleSection("search_sources") })
            }

            item(key = "sec_logins") {
                SettingsAccordionCard(
                    title = tr("Website Logins"),
                    subtitle = tr("Usernames and passwords for servers that ask for them"),
                    icon = Icons.Default.Key,
                    expanded = "logins" in expandedSet,
                    onToggle = { toggleSection("logins") }
                ) {
                    com.getter.ui.components.SiteLoginsPanel()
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
private fun SearchSourcesCard(expanded: Boolean, onToggle: () -> Unit) {
    val sources: SourcesModel = viewModel()
    val added by AddedSources.items.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) { AddedSources.load(context) }
    SettingsAccordionCard(
        title = tr("Search Sources"),
        subtitle = if (added.isEmpty()) tr("Add torrent sites to the Search tab") else added.joinToString(", ") { it.displayName },
        icon = Icons.Default.Extension,
        expanded = expanded,
        onToggle = onToggle
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { SourcesList(sources) }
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
internal fun SettingsQuickSwitchRow(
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
