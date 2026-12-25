package com.getter.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.getter.core.MdmFileUtils
import com.getter.core.TorrentEncryptionMode
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.refreshPublicTrackersList
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TorrentSettingsCard(
    maxDownloadKbps: Int,
    maxUploadKbps: Int,
    stopSeedingAtRatioOne: Boolean,
    stopSeedingOnMobileData: Boolean,
    enableDht: Boolean,
    enablePex: Boolean,
    enableLsd: Boolean,
    showPeerCountries: Boolean,
    encryptionMode: TorrentEncryptionMode,
    defaultSequential: Boolean,
    autoExportToPublicDownloads: Boolean = true,
    autoInjectPublicTrackers: Boolean = true,
    publicTrackerCount: Int = UserPreferencesManager.DEFAULT_PUBLIC_TRACKERS.size,
    trackersUpdatedAtMs: Long = 0L,
    dhtNodeCount: Long = 0L,
    hasSavedDhtState: Boolean = false,
    onMaxDownloadKbpsChange: (Int) -> Unit,
    onMaxUploadKbpsChange: (Int) -> Unit,
    onStopSeedingAtRatioOneChange: (Boolean) -> Unit,
    onStopSeedingOnMobileDataChange: (Boolean) -> Unit,
    onEnableDhtChange: (Boolean) -> Unit,
    onEnablePexChange: (Boolean) -> Unit,
    onEnableLsdChange: (Boolean) -> Unit,
    onShowPeerCountriesChange: (Boolean) -> Unit,
    onEncryptionModeChange: (TorrentEncryptionMode) -> Unit,
    onDefaultSequentialChange: (Boolean) -> Unit,
    onAutoExportToPublicDownloadsChange: (Boolean) -> Unit = {},
    onAutoInjectPublicTrackersChange: (Boolean) -> Unit = {},
    onUpdatePublicTrackers: suspend () -> Result<Int> = { TorrentEngineManager.refreshPublicTrackersList() },
    onSaveDhtStateNow: () -> Unit = { TorrentEngineManager.saveDhtSessionState() },
    onClearDhtState: () -> Unit = { TorrentEngineManager.clearDhtSessionState() }
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var editingLimitKind by remember { mutableStateOf<String?>(null) }
    var isUpdatingTrackers by remember { mutableStateOf(false) }

    val formattedUpdatedAt = remember(trackersUpdatedAtMs) {
        if (trackersUpdatedAtMs <= 0L) tr("Built-in defaults")
        else runCatching {
            SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(trackersUpdatedAtMs))
        }.getOrDefault(tr("Updated"))
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Hub,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = tr("BitTorrent Engine"),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("Max Download Speed"), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = MdmFileUtils.formatSpeedLimitKbps(maxDownloadKbps),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { editingLimitKind = "DL" },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("Set Limit"), maxLines = 1, softWrap = false)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("Max Upload Speed"), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = MdmFileUtils.formatSpeedLimitKbps(maxUploadKbps),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { editingLimitKind = "UL" },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("Set Limit"), maxLines = 1, softWrap = false)
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            TorrentSettingSwitchRow(
                title = tr("Stop Seeding at Ratio 1.0"),
                subtitle = tr("Automatically pause seeding once uploaded equals downloaded"),
                checked = stopSeedingAtRatioOne,
                onCheckedChange = onStopSeedingAtRatioOneChange
            )

            Spacer(modifier = Modifier.height(10.dp))

            TorrentSettingSwitchRow(
                title = tr("Stop Seeding on Mobile Data"),
                subtitle = tr("Pause seeding when switched away from Wi-Fi"),
                checked = stopSeedingOnMobileData,
                onCheckedChange = onStopSeedingOnMobileDataChange
            )

            Spacer(modifier = Modifier.height(10.dp))

            TorrentSettingSwitchRow(
                title = tr("Sequential Download by Default"),
                subtitle = tr("Download pieces in order for instant video streaming"),
                checked = defaultSequential,
                onCheckedChange = onDefaultSequentialChange
            )

            Spacer(modifier = Modifier.height(10.dp))

            TorrentSettingSwitchRow(
                title = tr("Auto-Export to Public Downloads"),
                subtitle = tr("Copy finished torrents to Download/Getter and trigger MediaScanner for Gallery & Files"),
                checked = autoExportToPublicDownloads,
                onCheckedChange = onAutoExportToPublicDownloadsChange
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            TorrentSettingSwitchRow(
                title = tr("Auto-Inject Public Trackers"),
                subtitle = tr("Boost peer discovery on public magnets and .torrent files"),
                checked = autoInjectPublicTrackers,
                onCheckedChange = onAutoInjectPublicTrackersChange
            )

            Spacer(modifier = Modifier.height(8.dp))

            InfoActionRow(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(tr("Public Trackers List"), style = MaterialTheme.typography.titleSmall)
                    }
                    Text(
                        text = tr("{0} trackers · {1}", publicTrackerCount, formattedUpdatedAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    enabled = !isUpdatingTrackers,
                    onClick = {
                        isUpdatingTrackers = true
                        coroutineScope.launch {
                            val res = onUpdatePublicTrackers()
                            isUpdatingTrackers = false
                            res.onSuccess { count ->
                                Toast.makeText(
                                    context,
                                    tr("Updated {0} high-speed public trackers", count),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    tr("Tracker update failed: {0}", err.message ?: "Network error"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    if (isUpdatingTrackers) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isUpdatingTrackers) tr("Updating…") else tr("Update Trackers"),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            TorrentSettingSwitchRow(
                title = tr("Trackerless Discovery (DHT)"),
                subtitle = tr("Discover peers without central trackers (required for most magnets)"),
                checked = enableDht,
                onCheckedChange = onEnableDhtChange
            )

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(tr("Fast Startup Cache (DHT)"), style = MaterialTheme.typography.titleSmall)
                    }
                    Text(
                        text = tr("{0} live DHT nodes · {1}", dhtNodeCount, if (hasSavedDhtState) "Routing table saved for instant startup" else "Will save automatically on exit"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onSaveDhtStateNow()
                                Toast.makeText(context, tr("DHT routing table saved"), Toast.LENGTH_SHORT).show()
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(tr("Save DHT Now"), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                        }
                        if (hasSavedDhtState) {
                            TextButton(
                                onClick = {
                                    onClearDhtState()
                                    Toast.makeText(context, tr("Saved DHT cache cleared"), Toast.LENGTH_SHORT).show()
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(tr("Clear Cache"), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            TorrentSettingSwitchRow(
                title = tr("Peer Exchange (PeX)"),
                subtitle = tr("Exchange peer lists directly with connected swarm peers"),
                checked = enablePex,
                onCheckedChange = onEnablePexChange
            )

            Spacer(modifier = Modifier.height(10.dp))

            TorrentSettingSwitchRow(
                title = tr("Local Network Peers (LSD)"),
                subtitle = tr("Find peers on the same Wi-Fi / LAN network"),
                checked = enableLsd,
                onCheckedChange = onEnableLsdChange
            )

            Spacer(modifier = Modifier.height(10.dp))

            TorrentSettingSwitchRow(
                title = tr("Peer Country Flags"),
                subtitle = tr("Sends peer IP addresses to ip-api.com over an unencrypted connection. Not used with a proxy."),
                checked = showPeerCountries,
                onCheckedChange = onShowPeerCountriesChange
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(tr("Protocol Encryption"), style = MaterialTheme.typography.titleSmall)
            }
            Text(
                text = encryptionMode.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TorrentEncryptionMode.entries.forEach { mode ->
                    FilterChip(
                        selected = encryptionMode == mode,
                        onClick = { onEncryptionModeChange(mode) },
                        label = { Text(mode.displayName, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }
    }

    editingLimitKind?.let { kind ->
        val isDl = kind == "DL"
        TorrentSpeedLimitDialog(
            title = if (isDl) tr("Torrent Download Limit") else tr("Torrent Upload Limit"),
            initialKbps = if (isDl) maxDownloadKbps else maxUploadKbps,
            onDismiss = { editingLimitKind = null },
            onSave = { newKbps ->
                if (isDl) onMaxDownloadKbpsChange(newKbps) else onMaxUploadKbpsChange(newKbps)
                editingLimitKind = null
            }
        )
    }
}

@Composable
private fun TorrentSettingSwitchRow(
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
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TorrentSpeedLimitDialog(
    title: String,
    initialKbps: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    var draft by rememberSaveable { mutableStateOf(if (initialKbps > 0) initialKbps.toString() else "") }
    val presets = listOf(
        0 to tr("Unlimited"),
        256 to "256 KB/s",
        512 to "512 KB/s",
        1024 to "1 MB/s",
        2048 to "2 MB/s",
        5120 to "5 MB/s",
        10240 to "10 MB/s"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 500.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { input -> draft = input.filter { it.isDigit() } },
                    label = { Text(tr("Limit in KB/s (0 or blank = Unlimited)")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { (kbps, label) ->
                        val currentVal = draft.toIntOrNull() ?: 0
                        FilterChip(
                            selected = currentVal == kbps,
                            onClick = { draft = if (kbps == 0) "" else kbps.toString() },
                            label = { Text(label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave((draft.toIntOrNull() ?: 0).coerceAtLeast(0)) }) {
                Text(tr("Save"), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel"), maxLines = 1, softWrap = false)
            }
        }
    )
}
