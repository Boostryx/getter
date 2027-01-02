package com.getter.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.getter.core.DownloadScheduler
import com.getter.core.FileSafetyScanner
import com.getter.core.MdmFileUtils
import com.getter.core.SystemFileIntegration
import com.getter.core.TransferPriority
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.TorrentFileHelper
import com.getter.torrent.TorrentFileItem
import com.getter.torrent.TorrentFilePriority
import com.getter.torrent.TorrentPeerInfo
import com.getter.torrent.TorrentStatusState
import com.getter.torrent.TorrentTask
import com.getter.torrent.TorrentTrackerInfo
import com.getter.torrent.TorrentTrackerStatus
import com.getter.torrent.addCustomTrackers
import com.getter.torrent.exportTorrentToPublicDownloads
import com.getter.torrent.forceReannounce
import com.getter.torrent.getPeersSnapshot
import com.getter.torrent.getTrackersSnapshot
import com.getter.torrent.setTorrentPriority
import com.getter.torrent.setTorrentSpeedLimits
import com.getter.torrent.streamOrOpenTorrentFile
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class TorrentInspectorTab(private val labelSource: String) {
    OVERVIEW("Overview"),
    FILES("Files"),
    TRACKERS("Trackers"),
    PEERS("Peers");

    val label: String get() = tr(labelSource)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TorrentDetailsBottomSheet(
    task: TorrentTask,
    onDismiss: () -> Unit,
    onPauseResume: () -> Unit,
    onToggleSequential: (Boolean) -> Unit,
    onUpdateSelectedFiles: (Set<Int>) -> Unit,
    onUpdateFilePriority: (Int, TorrentFilePriority) -> Unit = { idx, p ->
        TorrentEngineManager.updateFilePriority(task.infoHash, idx, p)
    },
    onUpdateSpeedLimits: (Int, Int) -> Unit = { dl, ul ->
        TorrentEngineManager.setTorrentSpeedLimits(task.infoHash, dl, ul)
    },
    onForceReannounce: () -> Unit = {
        TorrentEngineManager.forceReannounce(task.infoHash)
    },
    onAddCustomTrackers: (String) -> Int = { raw ->
        TorrentEngineManager.addCustomTrackers(task.infoHash, raw)
    },
    onExportToPublicDownloads: () -> Unit = {
        TorrentEngineManager.exportTorrentToPublicDownloads(task.infoHash)
    },
    onPlayOrOpenFile: (TorrentFileItem) -> Unit,
    onForceRecheck: () -> Unit,
    onDelete: () -> Unit,
    onSchedule: (() -> Unit)? = null,
    onCancelSchedule: (() -> Unit)? = null,
    onSetPriority: (TransferPriority) -> Unit = { p -> TorrentEngineManager.setTorrentPriority(listOf(task.infoHash), p) }
) {
    val context = LocalContext.current
    val sheetScope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by rememberSaveable(task.infoHash) { mutableStateOf(TorrentInspectorTab.OVERVIEW) }

    var liveTrackers by remember(task.infoHash) { mutableStateOf<List<TorrentTrackerInfo>>(emptyList()) }
    var livePeers by remember(task.infoHash) { mutableStateOf<List<TorrentPeerInfo>>(emptyList()) }
    var editingLimitKind by remember { mutableStateOf<String?>(null) }
    var showAddTrackersDialog by remember { mutableStateOf(false) }
    val vlcTipDismissed by UserPreferencesManager.torrentVlcTipDismissed.collectAsState()
    var pendingDetailVlcTip by remember { mutableStateOf<TorrentFileItem?>(null) }

    LaunchedEffect(task.infoHash, activeTab) {
        while (isActive) {
            when (activeTab) {
                TorrentInspectorTab.TRACKERS -> {
                    liveTrackers = withContext(Dispatchers.IO) {
                        TorrentEngineManager.getTrackersSnapshot(task.infoHash)
                    }
                }
                TorrentInspectorTab.PEERS -> {
                    livePeers = withContext(Dispatchers.IO) {
                        TorrentEngineManager.getPeersSnapshot(task.infoHash)
                    }
                }
                else -> Unit
            }
            delay(2_000L)
        }
    }

    val detailSafetyReports by FileSafetyScanner.scanReports.collectAsState()
    val detailSafetyReport = detailSafetyReports[FileSafetyScanner.torrentKey(task.infoHash)]
    var showDetailSafetyDialog by remember { mutableStateOf(false) }

    if (showDetailSafetyDialog && detailSafetyReport != null) {
        FileSafetyReportDialog(
            report = detailSafetyReport,
            onRescan = {
                FileSafetyScanner.scanTorrentAsync(
                    context = context,
                    infoHash = task.infoHash,
                    savePath = task.savePath,
                    torrentName = task.name,
                    explicitFilePaths = task.files.filter { it.selected }.map { it.fullPath }
                )
            },
            onDismiss = { showDetailSafetyDialog = false }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            item(key = "header_title") {
                Text(
                    text = task.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            item(key = "inspector_tabs") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    TorrentInspectorTab.entries.forEach { tab ->
                        val badge = when (tab) {
                            TorrentInspectorTab.FILES -> if (task.files.isNotEmpty()) " (${task.files.size})" else ""
                            TorrentInspectorTab.TRACKERS -> if (liveTrackers.isNotEmpty()) " (${liveTrackers.size})" else ""
                            TorrentInspectorTab.PEERS -> " (${task.connectedPeers})"
                            TorrentInspectorTab.OVERVIEW -> ""
                        }
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = {
                                Text(
                                    text = "${tab.label}$badge",
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                }
            }

            when (activeTab) {
                TorrentInspectorTab.OVERVIEW -> {
                    item(key = "overview_safety") {
                        FileSafetyDetailsCard(
                            report = detailSafetyReport,
                            onScanNow = {
                                FileSafetyScanner.scanTorrentAsync(
                                    context = context,
                                    infoHash = task.infoHash,
                                    savePath = task.savePath,
                                    torrentName = task.name,
                                    explicitFilePaths = task.files.filter { it.selected }.map { it.fullPath }
                                )
                            },
                            onViewReport = { showDetailSafetyDialog = true }
                        )
                    }

                    item(key = "overview_telemetry") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("Status"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = task.status.displayName,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("Downloaded / Selected"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${MdmFileUtils.formatByteCount(task.downloadedBytes)} / ${MdmFileUtils.formatByteCount(task.effectiveTotalBytes)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("Uploaded · Ratio"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${MdmFileUtils.formatByteCount(task.uploadedBytes)} · ${TorrentFileHelper.formatRatio(task.shareRatio)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("Seeds / Peers"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${task.connectedSeeds} (${task.totalSeeds}) / ${task.connectedPeers} (${task.totalPeers})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("Torrent ID"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = task.infoHash.take(16).uppercase(Locale.ROOT),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("Save Folder"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = SystemFileIntegration.formatFolderDisplayName(task.savePath),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    task.pieceMap?.let { pMap ->
                        item(key = "overview_piecemap") {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(
                                    text = tr("Piece Map ({0} / {1} · {2})", pMap.completedPieces, pMap.totalPieces, MdmFileUtils.formatByteCount(pMap.pieceLengthBytes.toLong())),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                TorrentPieceVisualizerBar(
                                    pieceMap = pMap,
                                    isActive = task.status == TorrentStatusState.DOWNLOADING
                                )
                            }
                        }
                    }

                    item(key = "overview_sequential") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tr("Sequential Download"), style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        tr("Download pieces in order for smooth video playback while downloading"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = task.sequentialDownload,
                                    onCheckedChange = onToggleSequential
                                )
                            }
                        }
                    }

                    val isFinished = task.status == TorrentStatusState.SEEDING ||
                        task.status == TorrentStatusState.COMPLETED ||
                        (task.effectiveTotalBytes > 0L && task.downloadedBytes >= task.effectiveTotalBytes)
                    val scheduledAt = task.scheduledStartTime?.takeIf { it > System.currentTimeMillis() }
                    if (!isFinished && (scheduledAt != null || onSchedule != null)) {
                        item(key = "overview_schedule") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (scheduledAt != null) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Schedule,
                                        contentDescription = null,
                                        tint = if (scheduledAt != null) {
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (scheduledAt != null) tr("Starts") else tr("Start later"),
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (scheduledAt != null) {
                                                DownloadScheduler.formatScheduledEpoch(scheduledAt)
                                            } else {
                                                tr("Pick a time to start this torrent")
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (scheduledAt != null && onCancelSchedule != null) {
                                        TextButton(onClick = onCancelSchedule) {
                                            Text(tr("Cancel"), color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                                        }
                                    } else if (scheduledAt == null && onSchedule != null) {
                                        TextButton(onClick = onSchedule) {
                                            Text(tr("Set time"), maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!isFinished) {
                        item(key = "overview_priority") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                PrioritySelector(
                                    current = task.priority,
                                    onChange = onSetPriority,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    item(key = "overview_speed") {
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
                                        imageVector = Icons.Filled.Speed,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(tr("Per-Torrent Speed Limits"), style = MaterialTheme.typography.titleSmall)
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        onClick = { editingLimitKind = "DL" },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Filled.ArrowDownward, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = tr("Down: {0}", MdmFileUtils.formatSpeedLimitKbps(task.maxDownloadKbps)),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { editingLimitKind = "UL" },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Filled.ArrowUpward, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = tr("Up: {0}", MdmFileUtils.formatSpeedLimitKbps(task.maxUploadKbps)),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (task.status == TorrentStatusState.COMPLETED || task.status == TorrentStatusState.SEEDING || task.progressPercent >= 100) {
                        item(key = "overview_export") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (task.exportedToPublic) {
                                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (task.exportedToPublic) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (task.exportedToPublic) tr("Exported to Public Downloads") else tr("Export to Public Downloads"),
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = if (task.exportedToPublic) {
                                                tr("Saved in Download/Getter & visible in Gallery/Files")
                                            } else {
                                                tr("Copy finished files into Download/Getter so Gallery & Video apps see them")
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    FilledTonalButton(
                                        onClick = onExportToPublicDownloads,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Filled.DownloadDone, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = if (task.exportedToPublic) tr("Re-export") else tr("Export"),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "overview_controls") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(onClick = onPauseResume) {
                                Icon(
                                    imageVector = if (task.status.isActiveTransfer) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (task.status.isActiveTransfer) tr("Pause") else tr("Resume"), maxLines = 1, softWrap = false)
                            }

                            FilledTonalButton(
                                onClick = {
                                    val copyPayload = task.magnetUri?.takeIf { it.isNotBlank() } ?: task.infoHash
                                    SystemFileIntegration.copyToClipboard(context, tr("Magnet / Hash"), copyPayload)
                                }
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("Copy Magnet"), maxLines = 1, softWrap = false)
                            }

                            OutlinedButton(
                                onClick = {
                                    onForceRecheck()
                                    Toast.makeText(context, tr("Rechecking pieces…"), Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("Recheck"), maxLines = 1, softWrap = false)
                            }

                            OutlinedButton(
                                onClick = onDelete,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("Delete"), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                TorrentInspectorTab.FILES -> {
                    if (task.files.isEmpty()) {
                        item(key = "files_empty") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = tr("Waiting for torrent metadata to populate file list…"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        item(key = "files_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("{0}/{1} selected", task.files.count { it.selected }, task.files.size),
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(
                                        onClick = { onUpdateSelectedFiles(task.files.map { it.index }.toSet()) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.height(28.dp)
                                    ) {
                                        Text(tr("Select All"), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                    }
                                    TextButton(
                                        onClick = { onUpdateSelectedFiles(emptySet()) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.height(28.dp)
                                    ) {
                                        Text(tr("Skip All"), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }

                        items(task.files, key = { "detail_file_${it.index}" }) { fileItem ->
                            var priorityMenuOpen by remember(fileItem.index) { mutableStateOf(false) }
                            val priorityColor = when (fileItem.priority) {
                                TorrentFilePriority.HIGH -> MaterialTheme.colorScheme.primary
                                TorrentFilePriority.NORMAL -> MaterialTheme.colorScheme.onSurface
                                TorrentFilePriority.LOW -> MaterialTheme.colorScheme.onSurfaceVariant
                                TorrentFilePriority.SKIP -> MaterialTheme.colorScheme.error
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Checkbox(
                                            checked = fileItem.selected,
                                            onCheckedChange = { isChecked ->
                                                onUpdateFilePriority(
                                                    fileItem.index,
                                                    if (isChecked) TorrentFilePriority.NORMAL else TorrentFilePriority.SKIP
                                                )
                                            },
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = fileItem.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${MdmFileUtils.formatByteCount(fileItem.downloadedBytes)} / ${MdmFileUtils.formatByteCount(fileItem.sizeBytes)} (${fileItem.progressPercent}%)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Box {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                border = BorderStroke(1.dp, priorityColor.copy(alpha = 0.45f)),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { priorityMenuOpen = true }
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Tune,
                                                        contentDescription = null,
                                                        tint = priorityColor,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = tr("Priority: {0}", fileItem.priority.shortLabel),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = priorityColor,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                            DropdownMenu(
                                                modifier = Modifier.heightIn(max = menuMaxHeight()),
                                                expanded = priorityMenuOpen,
                                                onDismissRequest = { priorityMenuOpen = false }
                                            ) {
                                                TorrentFilePriority.entries.forEach { prio ->
                                                    DropdownMenuItem(
                                                        text = { Text(prio.displayName) },
                                                        trailingIcon = if (fileItem.priority == prio) {
                                                            {
                                                                Icon(
                                                                    imageVector = Icons.Filled.Check,
                                                                    contentDescription = null,
                                                                    tint = MaterialTheme.colorScheme.primary,
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                            }
                                                        } else null,
                                                        onClick = {
                                                            priorityMenuOpen = false
                                                            onUpdateFilePriority(fileItem.index, prio)
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        if (fileItem.selected && (fileItem.isMediaFile || fileItem.progressPercent >= 100)) {
                                            FilledTonalButton(
                                                onClick = {
                                                    if (fileItem.isMediaFile && !vlcTipDismissed) {
                                                        pendingDetailVlcTip = fileItem
                                                    } else {
                                                        onPlayOrOpenFile(fileItem)
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier.height(30.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (fileItem.isMediaFile) Icons.Filled.PlayArrow else Icons.Filled.FolderOpen,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = when {
                                                        fileItem.progressPercent >= 100 && fileItem.isMediaFile -> tr("Play")
                                                        fileItem.isMediaFile -> tr("Stream")
                                                        else -> tr("Open")
                                                    },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }

                                    if (fileItem.selected) {
                                        LinearProgressIndicator(
                                            progress = { (fileItem.progressPercent / 100f).coerceIn(0f, 1f) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(999.dp)),
                                            strokeCap = StrokeCap.Round
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                TorrentInspectorTab.TRACKERS -> {
                    item(key = "trackers_controls") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    onForceReannounce()
                                    Toast.makeText(context, tr("Refreshing trackers & peers…"), Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("Force Re-announce"), maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(onClick = { showAddTrackersDialog = true }) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("Add Custom Tracker"), maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (liveTrackers.isEmpty()) {
                        item(key = "trackers_empty") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = tr("No active trackers yet. Resume the torrent or add custom trackers above."),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(liveTrackers.distinctBy { it.tier to it.url }, key = { "tr_${it.tier}_${it.url}" }) { tr ->
                            val badgeColor = when (tr.status) {
                                TorrentTrackerStatus.WORKING -> MaterialTheme.colorScheme.tertiary
                                TorrentTrackerStatus.UPDATING -> Color(0xFFF59E0B)
                                TorrentTrackerStatus.ERROR -> MaterialTheme.colorScheme.error
                                TorrentTrackerStatus.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(
                                        text = tr.url,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = badgeColor.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = tr.status.displayName,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = badgeColor,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = tr("Tier {0}", tr.tier),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (tr.seeds >= 0 || tr.peers >= 0) {
                                            val sText = if (tr.seeds >= 0) tr.seeds.toString() else "—"
                                            val pText = if (tr.peers >= 0) tr.peers.toString() else "—"
                                            Text(
                                                text = tr("Seeds: {0} · Peers: {1}", sText, pText),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = FontFamily.Monospace,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    if (tr.message.isNotBlank()) {
                                        Text(
                                            text = tr.message,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (tr.status == TorrentTrackerStatus.ERROR) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = if (tr.status == TorrentTrackerStatus.ERROR) Int.MAX_VALUE else 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                TorrentInspectorTab.PEERS -> {
                    item(key = "peers_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("{0} Connected Peer{1}", livePeers.size, if (livePeers.size == 1) "" else "s"),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "↓ ${TorrentFileHelper.formatSpeed(task.downloadSpeedBps)} · ↑ ${TorrentFileHelper.formatSpeed(task.uploadSpeedBps)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (livePeers.isEmpty()) {
                        item(key = "peers_empty") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (task.status.isActiveTransfer) {
                                        tr("Finding peers…")
                                    } else {
                                        tr("Torrent is paused. Resume to connect to peers.")
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(livePeers.distinctBy { it.ip }, key = { "peer_${it.ip}" }) { peer ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            if (peer.countryCode.isNotBlank()) {
                                                val flag = TorrentFileHelper.countryCodeToFlagEmoji(peer.countryCode)
                                                Text(
                                                    text = if (flag.isNotEmpty()) "$flag ${peer.countryCode}" else peer.countryCode,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                            Text(
                                                text = peer.ip,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            if (peer.isEncrypted) {
                                                Icon(
                                                    imageVector = Icons.Filled.Lock,
                                                    contentDescription = tr("Encrypted peer"),
                                                    tint = MaterialTheme.colorScheme.tertiary,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(5.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                                            ) {
                                                Text(
                                                    text = if (peer.isUtp) "uTP" else "TCP",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                            if (peer.isSeed) {
                                                Surface(
                                                    shape = RoundedCornerShape(5.dp),
                                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                                ) {
                                                    Text(
                                                        text = tr("Seed"),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = peer.client,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${peer.progressPercent}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "↓ ${TorrentFileHelper.formatSpeed(peer.downloadSpeedBps)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = if (peer.downloadSpeedBps > 0L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "↑ ${TorrentFileHelper.formatSpeed(peer.uploadSpeedBps)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = if (peer.uploadSpeedBps > 0L) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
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

    pendingDetailVlcTip?.let { tipFile ->
        TorrentVlcStreamingTipDialog(
            fileName = tipFile.name,
            onDismiss = { pendingDetailVlcTip = null },
            onStreamWithVlc = { dontShowAgain ->
                if (dontShowAgain) UserPreferencesManager.setTorrentVlcTipDismissed(true)
                pendingDetailVlcTip = null
                TorrentEngineManager.streamOrOpenTorrentFile(
                    context = context,
                    infoHash = task.infoHash,
                    fileItem = tipFile,
                    preferredPlayerPackage = VLC_PACKAGE_NAME
                )
            },
            onContinueDefault = { dontShowAgain ->
                if (dontShowAgain) UserPreferencesManager.setTorrentVlcTipDismissed(true)
                pendingDetailVlcTip = null
                onPlayOrOpenFile(tipFile)
            }
        )
    }

    editingLimitKind?.let { kind ->
        val isDl = kind == "DL"
        TorrentSpeedLimitDialog(
            title = if (isDl) tr("Per-Torrent Download Limit") else tr("Per-Torrent Upload Limit"),
            initialKbps = if (isDl) task.maxDownloadKbps else task.maxUploadKbps,
            onDismiss = { editingLimitKind = null },
            onSave = { newKbps ->
                if (isDl) {
                    onUpdateSpeedLimits(newKbps, task.maxUploadKbps)
                } else {
                    onUpdateSpeedLimits(task.maxDownloadKbps, newKbps)
                }
                editingLimitKind = null
            }
        )
    }

    if (showAddTrackersDialog) {
        AddCustomTrackersDialog(
            onDismiss = { showAddTrackersDialog = false },
            onAddTrackers = { raw ->
                val added = onAddCustomTrackers(raw)
                showAddTrackersDialog = false
                if (added > 0) {
                    Toast.makeText(context, tr("Added {0} tracker(s) & re-announced", added), Toast.LENGTH_SHORT).show()
                    sheetScope.launch {
                        delay(350L)
                        liveTrackers = withContext(Dispatchers.IO) {
                            TorrentEngineManager.getTrackersSnapshot(task.infoHash)
                        }
                    }
                } else {
                    Toast.makeText(context, tr("No valid udp:// or http(s):// tracker URLs found"), Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}

@Composable
fun AddCustomTrackersDialog(
    onDismiss: () -> Unit,
    onAddTrackers: (String) -> Unit
) {
    val context = LocalContext.current
    var trackerText by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 520.dp),
        title = { Text(tr("Add Custom Trackers"), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr("Paste one or more tracker URLs (udp://, http://, or https://), separated by new lines."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = trackerText,
                    onValueChange = { trackerText = it },
                    label = { Text(tr("Tracker URLs")) },
                    placeholder = { Text("udp://tracker.opentrackr.org:1337/announce") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                        if (!clip.isNullOrBlank()) {
                            trackerText = if (trackerText.isBlank()) clip else "$trackerText\n$clip"
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("Paste from Clipboard"), maxLines = 1, softWrap = false)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAddTrackers(trackerText) },
                enabled = trackerText.isNotBlank()
            ) {
                Text(tr("Add Trackers"), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel"), maxLines = 1, softWrap = false)
            }
        }
    )
}
