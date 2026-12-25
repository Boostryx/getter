package com.getter.ui.browser

import android.webkit.WebView
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.browser.AdBlockEngine
import com.getter.browser.BrowserTab
import com.getter.core.PopupBlockMode
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** "Ad & Popup Shield": blocking switches for the app and the current site, counters and filter lists. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BrowserShieldSheet(
    activeTab: BrowserTab,
    adBlockEngine: AdBlockEngine,
    currentWebView: () -> WebView?,
    // The browser's own scope, so a filter update carries on after this sheet closes.
    scope: CoroutineScope,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val shieldEnabled by UserPreferencesManager.browserShieldEnabled.collectAsStateWithLifecycle()
    val blockScriptPopups by UserPreferencesManager.browserBlockScriptPopups.collectAsStateWithLifecycle()
    val popupBlockMode by UserPreferencesManager.browserPopupBlockMode.collectAsStateWithLifecycle()
    val whitelistedHosts by UserPreferencesManager.browserWhitelistedHosts.collectAsStateWithLifecycle()
    val trustedPopupHosts by UserPreferencesManager.browserTrustedPopupHosts.collectAsStateWithLifecycle()
    val adblockDynamicDomainCount by UserPreferencesManager.adblockDynamicDomainCount.collectAsStateWithLifecycle()
    val adblockFiltersUpdatedAtMs by UserPreferencesManager.adblockFiltersUpdatedAtMs.collectAsStateWithLifecycle()
    val blockedCount by adBlockEngine.blockedCount.collectAsStateWithLifecycle()
    val blockedPopups by adBlockEngine.blockedPopups.collectAsStateWithLifecycle()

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
        onDismissRequest = onDismiss,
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
                        currentWebView()?.let { wv ->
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
                        currentWebView()?.let { wv ->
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
                            currentWebView()?.let { wv ->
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
                            currentWebView()?.let { wv ->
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
                                            currentWebView()?.evaluateJavascript(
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
