package com.getter.ui.components

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items as staggeredItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.EnergySavingsLeaf
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.getter.core.DownloadScheduler
import com.getter.core.FileSafetyScanner
import com.getter.core.FileScanReport
import com.getter.core.MdmFileUtils
import com.getter.core.NetworkSnapshot
import com.getter.core.SystemFileIntegration
import com.getter.core.TorrentEncryptionMode
import com.getter.core.TransferPriority
import com.getter.core.UserPreferencesManager
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.TorrentFileHelper
import com.getter.torrent.TorrentFileItem
import com.getter.torrent.TorrentFilePriority
import com.getter.torrent.TorrentMetadataPreview
import com.getter.torrent.TorrentParseState
import com.getter.torrent.TorrentPeerInfo
import com.getter.torrent.TorrentPieceMap
import com.getter.torrent.TorrentSortOption
import com.getter.torrent.TorrentStatusState
import com.getter.torrent.TorrentStreamBufferingState
import com.getter.torrent.TorrentTask
import com.getter.torrent.TorrentTrackerInfo
import com.getter.torrent.TorrentTrackerStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.getter.core.tr
import com.getter.ui.theme.LocalTransferCardSize
import com.getter.ui.theme.TransferCardScale
import com.getter.ui.theme.TransferCardSize
import com.getter.core.trDynamic

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TorrentsScreen(
    torrents: List<TorrentTask>,
    engineError: String?,
    networkSnapshot: NetworkSnapshot,
    nerdModeEnabled: Boolean,
    onToggleNerdMode: () -> Unit,
    batterySaverEnabled: Boolean,
    onOpenAddMagnet: () -> Unit,
    onPickTorrentFile: () -> Unit,
    onPauseResume: (TorrentTask) -> Unit,
    onToggleSequential: (TorrentTask, Boolean) -> Unit,
    onPlayMedia: (TorrentTask, TorrentFileItem) -> Unit,
    onOpenDetails: (TorrentTask) -> Unit,
    onRequestDelete: (TorrentTask) -> Unit,
    onPauseAll: () -> Unit,
    onResumeAll: () -> Unit,
    onBatchPause: (Set<String>) -> Unit = { hashes -> TorrentEngineManager.pauseTorrents(hashes) },
    onBatchResume: (Set<String>) -> Unit = { hashes -> TorrentEngineManager.resumeTorrents(hashes) },
    onBatchDelete: (Set<String>, Boolean) -> Unit = { hashes, del -> TorrentEngineManager.deleteTorrents(hashes, del) },
    onBatchForceRecheck: (Set<String>) -> Unit = { hashes -> TorrentEngineManager.forceRecheckTorrents(hashes) },
    onBatchSetSequential: (Set<String>, Boolean) -> Unit = { hashes, en -> TorrentEngineManager.setSequentialForTorrents(hashes, en) },
    onBatchSetPriority: (Set<String>, TransferPriority) -> Unit = { hashes, p -> TorrentEngineManager.setTorrentPriority(hashes, p) },
    scheduleBannerText: String? = null,
    onOpenSchedulerDialog: () -> Unit = {}
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val haptics = LocalHapticFeedback.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val cardSize = LocalTransferCardSize.current
    val cardColumns = cardSize.columnsFor(configuration.screenWidthDp)
    val useTwoColumns = cardColumns > 1

    val vlcTipDismissed by UserPreferencesManager.torrentVlcTipDismissed.collectAsState()
    var pendingVlcTip by remember { mutableStateOf<Pair<TorrentTask, TorrentFileItem>?>(null) }

    val handlePlayMediaWithTip: (TorrentTask, TorrentFileItem) -> Unit = { task, media ->
        if (media.isMediaFile && !vlcTipDismissed) {
            pendingVlcTip = task to media
        } else {
            onPlayMedia(task, media)
        }
    }

    var selectedFilter by rememberSaveable { mutableStateOf("All") }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }

    var selectedHashes by remember { mutableStateOf(emptySet<String>()) }
    var multiSelectMenuExpanded by remember { mutableStateOf(false) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }
    var showBatchPriorityDialog by remember { mutableStateOf(false) }
    val isMultiSelectMode = selectedHashes.isNotEmpty()

    val sortOptionRaw by UserPreferencesManager.torrentSortOption.collectAsState()
    val sortAscending by UserPreferencesManager.torrentSortAscending.collectAsState()
    val safetyReports by FileSafetyScanner.scanReports.collectAsState()
    var activeSafetyReportTorrent by remember { mutableStateOf<TorrentTask?>(null) }
    val currentSortOption = remember(sortOptionRaw) { TorrentSortOption.fromName(sortOptionRaw) }

    LaunchedEffect(torrents) {
        if (selectedHashes.isNotEmpty()) {
            val validHashes = torrents.map { it.infoHash }.toSet()
            val pruned = selectedHashes.intersect(validHashes)
            if (pruned.size != selectedHashes.size) {
                selectedHashes = pruned
            }
        }
    }

    BackHandler(enabled = isMultiSelectMode) {
        selectedHashes = emptySet()
    }

    BackHandler(enabled = !isMultiSelectMode && searchExpanded) {
        searchExpanded = false
        searchQuery = ""
    }

    val filters = listOf("All", "Active", "Seeding", "Completed", "Paused")
    val filteredTorrents = remember(torrents, selectedFilter, searchQuery, currentSortOption, sortAscending) {
        val statusFiltered = when (selectedFilter) {
            "Active" -> torrents.filter {
                it.status == TorrentStatusState.DOWNLOADING ||
                    it.status == TorrentStatusState.FETCHING_METADATA ||
                    it.status == TorrentStatusState.CHECKING
            }
            "Seeding" -> torrents.filter { it.status == TorrentStatusState.SEEDING }
            "Completed" -> torrents.filter { it.status == TorrentStatusState.COMPLETED }
            "Paused" -> torrents.filter { it.status == TorrentStatusState.PAUSED || it.status == TorrentStatusState.ERROR }
            else -> torrents
        }

        val q = searchQuery.trim()
        val searched = if (q.isBlank()) {
            statusFiltered
        } else {
            statusFiltered.filter { task ->
                task.name.contains(q, ignoreCase = true) ||
                    task.infoHash.contains(q, ignoreCase = true) ||
                    task.files.any { f -> f.name.contains(q, ignoreCase = true) }
            }
        }

        val comparator: Comparator<TorrentTask> = when (currentSortOption) {
            TorrentSortOption.DATE_ADDED -> compareBy<TorrentTask> { it.createdAt }
            TorrentSortOption.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            TorrentSortOption.SIZE -> compareBy<TorrentTask> { it.effectiveTotalBytes }
            TorrentSortOption.PROGRESS -> compareBy<TorrentTask> { it.progressFraction }
            TorrentSortOption.DOWNLOAD_SPEED -> compareBy<TorrentTask> { it.downloadSpeedBps }
            TorrentSortOption.UPLOAD_SPEED -> compareBy<TorrentTask> { it.uploadSpeedBps }
            TorrentSortOption.SEEDS_PEERS -> compareBy<TorrentTask> { it.connectedSeeds * 1000 + it.connectedPeers }
            TorrentSortOption.SHARE_RATIO -> compareBy<TorrentTask> { it.shareRatio }
            TorrentSortOption.PRIORITY -> compareBy<TorrentTask> { it.priority.code }
        }
        if (sortAscending) searched.sortedWith(comparator) else searched.sortedWith(comparator.reversed())
    }

    val selectedTasks = remember(torrents, selectedHashes) {
        torrents.filter { it.infoHash in selectedHashes }
    }
    val allVisibleSelected = filteredTorrents.isNotEmpty() &&
        filteredTorrents.all { it.infoHash in selectedHashes }

    val totalDownBps = torrents.sumOf { it.downloadSpeedBps }
    val totalUpBps = torrents.sumOf { it.uploadSpeedBps }
    val activeCount = torrents.count { it.status.isActiveTransfer }
    val pausedCount = torrents.count { it.status == TorrentStatusState.PAUSED || it.status == TorrentStatusState.ERROR }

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
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = { selectedHashes = emptySet() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = tr("Exit multi-select"),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = "${selectedHashes.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onBatchPause(selectedHashes)
                                Toast.makeText(context, tr("Paused {0} torrent(s)", selectedHashes.size), Toast.LENGTH_SHORT).show()
                                selectedHashes = emptySet()
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Pause,
                                contentDescription = tr("Pause selected"),
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onBatchResume(selectedHashes)
                                Toast.makeText(context, tr("Resumed {0} torrent(s)", selectedHashes.size), Toast.LENGTH_SHORT).show()
                                selectedHashes = emptySet()
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = tr("Resume selected"),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showBatchDeleteDialog = true
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = tr("Delete selected"),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { multiSelectMenuExpanded = true },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = tr("More batch actions"),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            DropdownMenu(
                                modifier = Modifier.heightIn(max = menuMaxHeight()),
                                expanded = multiSelectMenuExpanded,
                                onDismissRequest = { multiSelectMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(if (allVisibleSelected) tr("Deselect All") else tr("Select All")) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (allVisibleSelected) Icons.Filled.Close else Icons.Filled.CheckCircle,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        multiSelectMenuExpanded = false
                                        selectedHashes = if (allVisibleSelected) {
                                            emptySet()
                                        } else {
                                            filteredTorrents.map { it.infoHash }.toSet()
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Invert Selection")) },
                                    leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                                    onClick = {
                                        multiSelectMenuExpanded = false
                                        val visibleSet = filteredTorrents.map { it.infoHash }.toSet()
                                        selectedHashes = visibleSet - selectedHashes
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(tr("Copy Magnet / Info-Hashes")) },
                                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        multiSelectMenuExpanded = false
                                        val payload = selectedTasks.joinToString("\n") { t ->
                                            t.magnetUri?.takeIf { it.isNotBlank() } ?: t.infoHash
                                        }
                                        if (payload.isNotBlank()) {
                                            SystemFileIntegration.copyToClipboard(context, tr("Torrent Magnets"), payload)
                                        }
                                        selectedHashes = emptySet()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Force Recheck")) },
                                    leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                                    onClick = {
                                        multiSelectMenuExpanded = false
                                        onBatchForceRecheck(selectedHashes)
                                        Toast.makeText(context, tr("Rechecking {0} torrent(s)…", selectedHashes.size), Toast.LENGTH_SHORT).show()
                                        selectedHashes = emptySet()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Set Priority")) },
                                    leadingIcon = { Icon(Icons.Filled.Speed, contentDescription = null) },
                                    onClick = {
                                        multiSelectMenuExpanded = false
                                        showBatchPriorityDialog = true
                                    }
                                )
                                val anySequentialOff = selectedTasks.any { !it.sequentialDownload }
                                DropdownMenuItem(
                                    text = { Text(if (anySequentialOff) tr("Enable Sequential Download") else tr("Disable Sequential Download")) },
                                    leadingIcon = { Icon(Icons.Filled.LiveTv, contentDescription = null) },
                                    onClick = {
                                        multiSelectMenuExpanded = false
                                        onBatchSetSequential(selectedHashes, anySequentialOff)
                                        Toast.makeText(
                                            context,
                                            if (anySequentialOff) tr("Sequential enabled for {0} torrent(s)", selectedHashes.size)
                                            else tr("Sequential disabled for {0} torrent(s)", selectedHashes.size),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        selectedHashes = emptySet()
                                    }
                                )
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
                SingleLineFitText(
                    text = tr("Torrents"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    minFontSize = 20.sp,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    NerdModeToggleButton(
                        enabled = nerdModeEnabled,
                        onToggle = onToggleNerdMode,
                        modifier = Modifier.padding(end = 2.dp),
                        showLabel = roomyHeader
                    )

                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            searchExpanded = !searchExpanded
                            if (!searchExpanded) searchQuery = ""
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (searchExpanded) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = tr("Search torrents"),
                            tint = if (searchExpanded || searchQuery.isNotBlank()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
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
                                contentDescription = tr("Sort torrents"),
                                tint = if (currentSortOption != TorrentSortOption.DATE_ADDED || sortAscending) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            modifier = Modifier.heightIn(max = menuMaxHeight()),
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false }
                        ) {
                            TorrentSortOption.entries.forEach { option ->
                                val isSelectedSort = option == currentSortOption
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = option.displayName,
                                                fontWeight = if (isSelectedSort) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSelectedSort) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                            if (isSelectedSort) {
                                                Text(
                                                    text = if (sortAscending) "↑" else "↓",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    },
                                    trailingIcon = if (isSelectedSort) {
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
                                        sortMenuExpanded = false
                                        val nextAsc = if (isSelectedSort) !sortAscending else option.defaultAscending
                                        UserPreferencesManager.setTorrentSortConfig(option.name, nextAsc)
                                    }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPickTorrentFile()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FileOpen,
                            contentDescription = tr("Open .torrent file"),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = tr("Torrent actions"),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            modifier = Modifier.heightIn(max = menuMaxHeight()),
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(tr("Add Magnet Link")) },
                                leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenAddMagnet()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(tr("Open .torrent File")) },
                                leadingIcon = { Icon(Icons.Filled.FileOpen, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onPickTorrentFile()
                                }
                            )
                            if (activeCount > 0) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(tr("Pause All Active")) },
                                    leadingIcon = { Icon(Icons.Filled.PauseCircleOutline, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onPauseAll()
                                    }
                                )
                            }
                            if (pausedCount > 0) {
                                DropdownMenuItem(
                                    text = { Text(tr("Resume All Paused")) },
                                    leadingIcon = { Icon(Icons.Filled.PlayCircleOutline, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onResumeAll()
                                    }
                                )
                            }
                        }
                    }
                }
            }
            }
        }

        AnimatedVisibility(visible = searchExpanded && !isMultiSelectMode) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(tr("Search name, file, or info-hash…"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = tr("Clear search"), modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
        }

        AnimatedVisibility(visible = torrents.isNotEmpty() && (totalDownBps > 0L || totalUpBps > 0L || activeCount > 0)) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = tr("{0} active · {1} total", activeCount, torrents.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                if (totalDownBps > 0L || totalUpBps > 0L) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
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
                                text = "↓ ${TorrentFileHelper.formatSpeed(totalDownBps)}  ↑ ${TorrentFileHelper.formatSpeed(totalUpBps)}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (!scheduleBannerText.isNullOrBlank()) {
            ScheduleStatusBanner(
                statusText = scheduleBannerText,
                onClick = onOpenSchedulerDialog
            )
        }

        if (!engineError.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = engineError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        if (batterySaverEnabled) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.EnergySavingsLeaf,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = tr("Battery Saver active · Reduced background speed & peer limit"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 10.dp)
        ) {
            filters.forEach { label ->
                FilterChip(
                    selected = selectedFilter == label,
                    onClick = { selectedFilter = label },
                    label = {
                        Text(
                            text = tr(label),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                )
            }
        }

        if (filteredTorrents.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = if (isLandscape) 16.dp else 64.dp),
                contentAlignment = Alignment.Center
            ) {
                val emptyTitle = when {
                    searchQuery.isNotBlank() -> tr("No matching torrents")
                    selectedFilter == "All" -> tr("No torrents yet")
                    selectedFilter == "Active" -> tr("No active torrents")
                    selectedFilter == "Seeding" -> tr("No seeding torrents")
                    selectedFilter == "Completed" -> tr("No completed torrents")
                    else -> tr("No paused torrents")
                }
                val emptyBody = when {
                    searchQuery.isNotBlank() -> tr("Try a different torrent name, file name, or info-hash")
                    selectedFilter == "All" -> tr("Paste a magnet link, tap a magnet in the browser, or open a .torrent file from storage")
                    else -> tr("Switch filters or add a new torrent to get started")
                }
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
                                        imageVector = Icons.Filled.Hub,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = emptyTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = emptyBody,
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
                                onClick = onOpenAddMagnet,
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(tr("Add Magnet Link"), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                            }
                            FilledTonalButton(
                                onClick = onPickTorrentFile,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("Open .torrent File"), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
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
                            modifier = Modifier.size(72.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Hub,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = emptyTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = emptyBody,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 310.dp)
                        )
                        Spacer(modifier = Modifier.height(18.dp))

                        Button(
                            onClick = onOpenAddMagnet,
                            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 11.dp)
                        ) {
                            Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr("Add Magnet Link"), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        FilledTonalButton(
                            onClick = onPickTorrentFile,
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr("Open .torrent File"), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        } else if (useTwoColumns) {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(cardColumns),
                verticalItemSpacing = cardSize.listSpacing,
                horizontalArrangement = Arrangement.spacedBy(cardSize.listSpacing),
                contentPadding = PaddingValues(bottom = if (isLandscape) 20.dp else 96.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                staggeredItems(filteredTorrents, key = { it.infoHash }) { item ->
                    val isSelected = item.infoHash in selectedHashes
                    TorrentTaskCard(
                        task = item,
                        nerdModeEnabled = nerdModeEnabled,
                        safetyReport = safetyReports[FileSafetyScanner.torrentKey(item.infoHash)],
                        onClickSafetyBadge = { activeSafetyReportTorrent = item },
                        isSelected = isSelected,
                        isMultiSelectMode = isMultiSelectMode,
                        onLongPress = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectedHashes = if (isSelected) selectedHashes - item.infoHash else selectedHashes + item.infoHash
                        },
                        onPauseResume = { onPauseResume(item) },
                        onToggleSequential = { onToggleSequential(item, it) },
                        onPlayMedia = { media -> handlePlayMediaWithTip(item, media) },
                        onOpenDetails = {
                            if (isMultiSelectMode) {
                                selectedHashes = if (isSelected) selectedHashes - item.infoHash else selectedHashes + item.infoHash
                            } else {
                                onOpenDetails(item)
                            }
                        },
                        onDelete = { onRequestDelete(item) }
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(cardSize.listSpacing),
                contentPadding = PaddingValues(bottom = if (isLandscape) 20.dp else 96.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredTorrents, key = { it.infoHash }) { item ->
                    val isSelected = item.infoHash in selectedHashes
                    TorrentTaskCard(
                        task = item,
                        nerdModeEnabled = nerdModeEnabled,
                        safetyReport = safetyReports[FileSafetyScanner.torrentKey(item.infoHash)],
                        onClickSafetyBadge = { activeSafetyReportTorrent = item },
                        isSelected = isSelected,
                        isMultiSelectMode = isMultiSelectMode,
                        onLongPress = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            selectedHashes = if (isSelected) selectedHashes - item.infoHash else selectedHashes + item.infoHash
                        },
                        onPauseResume = { onPauseResume(item) },
                        onToggleSequential = { onToggleSequential(item, it) },
                        onPlayMedia = { media -> handlePlayMediaWithTip(item, media) },
                        onOpenDetails = {
                            if (isMultiSelectMode) {
                                selectedHashes = if (isSelected) selectedHashes - item.infoHash else selectedHashes + item.infoHash
                            } else {
                                onOpenDetails(item)
                            }
                        },
                        onDelete = { onRequestDelete(item) }
                    )
                }
            }
        }
    }

    pendingVlcTip?.let { (tipTask, tipMedia) ->
        TorrentVlcStreamingTipDialog(
            fileName = tipMedia.name,
            onDismiss = { pendingVlcTip = null },
            onStreamWithVlc = { dontShowAgain ->
                if (dontShowAgain) UserPreferencesManager.setTorrentVlcTipDismissed(true)
                pendingVlcTip = null
                TorrentEngineManager.streamOrOpenTorrentFile(
                    context = context,
                    infoHash = tipTask.infoHash,
                    fileItem = tipMedia,
                    preferredPlayerPackage = VLC_PACKAGE_NAME
                )
            },
            onContinueDefault = { dontShowAgain ->
                if (dontShowAgain) UserPreferencesManager.setTorrentVlcTipDismissed(true)
                pendingVlcTip = null
                onPlayMedia(tipTask, tipMedia)
            }
        )
    }

    activeSafetyReportTorrent?.let { targetTorrent ->
        val currentReport = safetyReports[FileSafetyScanner.torrentKey(targetTorrent.infoHash)]
        if (currentReport != null) {
            FileSafetyReportDialog(
                report = currentReport,
                onRescan = {
                    FileSafetyScanner.scanTorrentAsync(
                        context = context,
                        infoHash = targetTorrent.infoHash,
                        savePath = targetTorrent.savePath,
                        torrentName = targetTorrent.name,
                        explicitFilePaths = targetTorrent.files.filter { it.selected }.map { it.fullPath }
                    )
                },
                onDismiss = { activeSafetyReportTorrent = null }
            )
        }
    }

    if (showBatchPriorityDialog && selectedHashes.isNotEmpty()) {
        val shared = selectedTasks.map { it.priority }.distinct().singleOrNull()
        PriorityPickerDialog(
            itemCount = selectedHashes.size,
            current = shared,
            onDismiss = { showBatchPriorityDialog = false },
            onPick = { priority ->
                val count = selectedHashes.size
                onBatchSetPriority(selectedHashes, priority)
                showBatchPriorityDialog = false
                selectedHashes = emptySet()
                Toast.makeText(context, tr("{0} priority for {1} torrent(s)", priority.label, count), Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showBatchDeleteDialog && selectedHashes.isNotEmpty()) {
        TorrentBatchDeleteDialog(
            count = selectedHashes.size,
            onDismiss = { showBatchDeleteDialog = false },
            onConfirmDelete = { deleteFiles ->
                val count = selectedHashes.size
                onBatchDelete(selectedHashes, deleteFiles)
                showBatchDeleteDialog = false
                selectedHashes = emptySet()
                Toast.makeText(
                    context,
                    if (deleteFiles) tr("Deleted {0} torrent(s) and files", count) else tr("Removed {0} torrent(s) from list", count),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun TorrentTaskCard(
    task: TorrentTask,
    nerdModeEnabled: Boolean,
    isSelected: Boolean = false,
    isMultiSelectMode: Boolean = false,
    onLongPress: () -> Unit = {},
    onPauseResume: () -> Unit,
    onToggleSequential: (Boolean) -> Unit,
    onPlayMedia: (TorrentFileItem) -> Unit,
    onOpenDetails: () -> Unit,
    onDelete: () -> Unit,
    safetyReport: FileScanReport? = null,
    onClickSafetyBadge: () -> Unit = {},
    modifier: Modifier = Modifier
) = TransferCardScale {
    val haptics = LocalHapticFeedback.current
    val cardSize = LocalTransferCardSize.current
    // Small drops secondary rows and shrinks the header so many more cards fit on screen.
    val compact = cardSize == TransferCardSize.SMALL
    val cardCorner = if (compact) 14.dp else 18.dp
    val animatedProgress by animateFloatAsState(
        targetValue = task.progressFraction,
        animationSpec = tween(durationMillis = 240),
        label = "torrent_progress"
    )

    val statusColor = when (task.status) {
        TorrentStatusState.DOWNLOADING -> MaterialTheme.colorScheme.primary
        TorrentStatusState.SEEDING -> MaterialTheme.colorScheme.tertiary
        TorrentStatusState.COMPLETED -> MaterialTheme.colorScheme.tertiary
        TorrentStatusState.FETCHING_METADATA, TorrentStatusState.CHECKING -> Color(0xFFF59E0B)
        TorrentStatusState.ERROR -> MaterialTheme.colorScheme.error
        TorrentStatusState.PAUSED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        shape = RoundedCornerShape(cardCorner),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 2.dp else if (task.status == TorrentStatusState.DOWNLOADING || task.status == TorrentStatusState.SEEDING) 1.25.dp else 1.dp,
            color = when {
                isSelected -> MaterialTheme.colorScheme.primary
                task.status == TorrentStatusState.ERROR -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                task.status == TorrentStatusState.DOWNLOADING -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                task.status == TorrentStatusState.SEEDING -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardCorner))
            .combinedClickable(
                onClick = { onOpenDetails() },
                onLongClick = { onLongPress() }
            )
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = cardSize.contentPaddingHorizontal,
                vertical = cardSize.contentPaddingVertical
            )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = if (isSelected) MaterialTheme.colorScheme.primary else statusColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(if (compact) 10.dp else 12.dp),
                    modifier = Modifier.size(if (compact) 34.dp else 42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = when {
                                isSelected -> Icons.Filled.Check
                                task.primaryMediaFile != null -> Icons.Filled.VideoFile
                                else -> Icons.Filled.Hub
                            },
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else statusColor,
                            modifier = Modifier.size(if (compact) 18.dp else 21.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(if (compact) 10.dp else 12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.name,
                        style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (compact) 1 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    FlowRow(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = task.status.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = statusColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (compact) {
                            Text(
                                text = "· ${torrentSizeLabel(task)}",
                                style = MaterialTheme.typography.labelSmall.withTabularDigits(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        // Small shows the size here instead of the file count, which is in the details sheet.
                        if (!compact && task.files.size > 1) {
                            Text(
                                text = tr("· {0}/{1} files", task.files.count { it.selected }, task.files.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    if (safetyReport != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        FileSafetyBadge(
                            report = safetyReport,
                            onClick = onClickSafetyBadge
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPauseResume()
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        AnimatedContent(
                            targetState = task.status.isActiveTransfer,
                            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) },
                            label = "torrent_pause_resume"
                        ) { running ->
                            Icon(
                                imageVector = if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (running) tr("Pause") else tr("Resume"),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDelete()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = tr("Delete torrent"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (compact) 6.dp else 10.dp))

            if (task.status == TorrentStatusState.FETCHING_METADATA || task.status == TorrentStatusState.CHECKING) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (compact) 4.dp else 6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = statusColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round
                )
            } else {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (compact) 4.dp else 6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = statusColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round
                )
            }

            Spacer(modifier = Modifier.height(if (compact) 4.dp else 8.dp))

            val sizeLabel = torrentSizeLabel(task)
            val percentStyle = (if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge).copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            val percentText: @Composable () -> Unit = {
                Text(
                    text = "${task.progressPercent}%",
                    style = percentStyle,
                    color = statusColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.stableWidth(
                        resetKey = task.status,
                        template = "100%",
                        style = percentStyle,
                        alignEnd = true
                    )
                )
            }
            val metricStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
            val showEta = task.status == TorrentStatusState.DOWNLOADING || task.etaSeconds > 0L
            val metricItems: @Composable () -> Unit = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowDownward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = TorrentFileHelper.formatSpeed(task.downloadSpeedBps),
                        style = metricStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.stableWidth(task.status, "000.0 KB/s", metricStyle)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ArrowUpward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = TorrentFileHelper.formatSpeed(task.uploadSpeedBps),
                        style = metricStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.stableWidth(task.status, "000.0 KB/s", metricStyle)
                    )
                }

                if (!compact) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.People,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "S:${task.connectedSeeds}(${task.totalSeeds}) · P:${task.connectedPeers}(${task.totalPeers})",
                        style = metricStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.stableWidth(task.status, "S:00(000) · P:00(000)", metricStyle)
                    )
                }

                // Small shows the share ratio only when there is no ETA to show.
                if (!compact || !showEta) Text(
                    text = "R:${TorrentFileHelper.formatRatio(task.shareRatio)}",
                    style = metricStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.stableWidth(task.status, "R:0.00", metricStyle)
                )

                if (showEta) {
                    Text(
                        text = if (task.etaSeconds > 0L) {
                            "ETA ${MdmFileUtils.formatDuration(task.etaSeconds)}"
                        } else {
                            tr("ETA ∞")
                        },
                        style = metricStyle,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.stableWidth(task.status, "ETA 00m 00s", metricStyle)
                    )
                }
            }

            if (compact) {
                // Small: the size is in the status line, so speeds and percent share one row.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        metricItems()
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    percentText()
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = sizeLabel,
                        style = MaterialTheme.typography.labelMedium.withTabularDigits(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    percentText()
                }

                Spacer(modifier = Modifier.height(6.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    metricItems()
                }
            }

            if (!task.errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(if (compact) 4.dp else 6.dp))
                Text(
                    text = trDynamic(task.errorMessage),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (task.status == TorrentStatusState.ERROR) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = if (compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            AnimatedVisibility(visible = !compact && nerdModeEnabled && task.pieceMap != null) {
                task.pieceMap?.let { pMap ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(top = 10.dp)
                    ) {
                        TorrentPieceVisualizerBar(
                            pieceMap = pMap,
                            isActive = task.status == TorrentStatusState.DOWNLOADING
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("{0}/{1} pieces · {2}", pMap.completedPieces, pMap.totalPieces, MdmFileUtils.formatByteCount(pMap.pieceLengthBytes.toLong())),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = task.infoHash.take(8).uppercase(Locale.ROOT),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Small keeps only the Play chip and the priority badge; Sequential, Inspect,
            // speed caps and Exported are in the details sheet the card opens.
            val showPriorityChip = task.priority != TransferPriority.NORMAL &&
                task.status != TorrentStatusState.SEEDING &&
                task.status != TorrentStatusState.COMPLETED
            if (!compact || task.primaryMediaFile != null || showPriorityChip) {
                Spacer(modifier = Modifier.height(if (compact) 6.dp else 10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val primaryMedia = task.primaryMediaFile
                    if (primaryMedia != null) {
                        val readyToStream = task.canStreamOrPlayMedia
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (readyToStream) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            border = if (readyToStream) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (!task.sequentialDownload && task.status == TorrentStatusState.DOWNLOADING) {
                                        onToggleSequential(true)
                                    }
                                    onPlayMedia(primaryMedia)
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayCircleFilled,
                                    contentDescription = null,
                                    tint = if (readyToStream) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (task.status == TorrentStatusState.COMPLETED || task.status == TorrentStatusState.SEEDING) {
                                        tr("Play")
                                    } else if (readyToStream) {
                                        tr("Stream Now")
                                    } else {
                                        tr("Play (Buffering)")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (readyToStream) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (!compact) Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (task.sequentialDownload) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (task.sequentialDownload) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleSequential(!task.sequentialDownload)
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LiveTv,
                                contentDescription = null,
                                tint = if (task.sequentialDownload) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (task.sequentialDownload) tr("Sequential ON") else tr("Sequential"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (task.sequentialDownload) FontWeight.Bold else FontWeight.Medium,
                                color = if (task.sequentialDownload) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (!compact) Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenDetails() }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = tr("Inspect"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (showPriorityChip) {
                        PriorityBadge(
                            priority = task.priority,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }

                    if (!compact && (task.maxDownloadKbps > 0 || task.maxUploadKbps > 0)) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        ) {
                            val capLabel = buildString {
                                if (task.maxDownloadKbps > 0) append("↓${MdmFileUtils.formatSpeedLimitKbps(task.maxDownloadKbps)}")
                                if (task.maxDownloadKbps > 0 && task.maxUploadKbps > 0) append(" ")
                                if (task.maxUploadKbps > 0) append("↑${MdmFileUtils.formatSpeedLimitKbps(task.maxUploadKbps)}")
                            }
                            Text(
                                text = capLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }

                    if (!compact && task.exportedToPublic) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DownloadDone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = tr("Exported"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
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
}

private fun torrentSizeLabel(task: TorrentTask): String =
    if (task.effectiveTotalBytes > 0L) {
        "${MdmFileUtils.formatByteCount(task.downloadedBytes)} / ${MdmFileUtils.formatByteCount(task.effectiveTotalBytes)}"
    } else {
        tr("Resolving size…")
    }

@Composable
fun TorrentPieceVisualizerBar(
    pieceMap: TorrentPieceMap,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    if (pieceMap.buckets.isEmpty()) return

    val infiniteTransition = rememberInfiniteTransition(label = "piece_head_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "piece_cursor"
    )

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val completeColor = MaterialTheme.colorScheme.tertiary
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(trackColor)
            .border(1.dp, borderColor, RoundedCornerShape(7.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
        ) {
            val w = size.width
            val h = size.height
            val count = pieceMap.buckets.size.coerceAtLeast(1)
            val cellWidth = w / count.toFloat()

            drawRoundRect(
                color = trackColor,
                size = size,
                cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
            )

            pieceMap.buckets.forEachIndexed { idx, fillRatio ->
                if (fillRatio > 0f) {
                    val x = idx * cellWidth
                    val color = if (fillRatio >= 0.999f) completeColor else primaryColor
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                color.copy(alpha = (0.35f + 0.65f * fillRatio).coerceIn(0f, 1f)),
                                color.copy(alpha = (0.25f + 0.55f * fillRatio).coerceIn(0f, 1f))
                            )
                        ),
                        topLeft = Offset(x, 0f),
                        size = Size((cellWidth + 0.6f).coerceAtMost(w - x), h)
                    )
                }
            }

            if (isActive && pieceMap.sequentialHeadBucket in 0 until count) {
                val headX = pieceMap.sequentialHeadBucket * cellWidth
                drawRect(
                    color = Color.White.copy(alpha = 0.92f * pulseAlpha),
                    topLeft = Offset(headX, 1f),
                    size = Size(2.dp.toPx(), h - 2f)
                )
            }
        }
    }
}

@Composable
fun AddTorrentSourceDialog(
    onDismiss: () -> Unit,
    onParseMagnet: (String) -> Unit,
    onPickTorrentFile: () -> Unit
) {
    val context = LocalContext.current
    var magnetInput by rememberSaveable { mutableStateOf("") }

    val extractedMagnet = remember(magnetInput) {
        TorrentFileHelper.extractMagnetFromText(magnetInput) ?: magnetInput.trim()
    }
    val isValidSource = TorrentFileHelper.isMagnetUri(extractedMagnet) ||
        TorrentFileHelper.isTorrentUrl(extractedMagnet)

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 500.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Hub,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(tr("Add Torrent"), style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = magnetInput,
                    onValueChange = { magnetInput = it },
                    label = { Text(tr("Magnet Link or .torrent URL")) },
                    placeholder = { Text("magnet:?xt=urn:btih:…") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                val txt = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                if (!txt.isNullOrBlank()) {
                                    magnetInput = TorrentFileHelper.extractMagnetFromText(txt) ?: txt
                                }
                            }
                        ) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = tr("Paste"))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onPickTorrentFile()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Browse .torrent File"), maxLines = 1)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onParseMagnet(extractedMagnet) },
                enabled = isValidSource
            ) {
                Text(tr("Inspect Metadata"), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel"), maxLines = 1, softWrap = false)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddTorrentPreFlightDialog(
    parseState: TorrentParseState,
    onDismiss: () -> Unit,
    onAddMagnetWithoutWaiting: (String) -> Unit,
    onRetryMetadata: ((String) -> Unit)? = null,
    onConfirmStart: (
        preview: TorrentMetadataPreview,
        selectedFileIndices: Set<Int>?,
        saveDir: String?,
        destinationTreeUri: String?,
        sequential: Boolean,
        startImmediately: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp >= 600
    val dialogListMaxHeight = if (isLandscape) {
        (configuration.screenHeightDp * 0.42f).dp.coerceIn(140.dp, 360.dp)
    } else {
        440.dp
    }

    val defaultDir by UserPreferencesManager.downloadDirectory.collectAsState()
    val defaultTreeUri by UserPreferencesManager.downloadDirectoryTreeUri.collectAsState()
    val defaultSequential by UserPreferencesManager.torrentDefaultSequential.collectAsState()

    var customDir by rememberSaveable { mutableStateOf<String?>(null) }
    var customTreeUri by rememberSaveable { mutableStateOf<String?>(null) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val picked = SystemFileIntegration.persistAndResolvePickedFolder(context, uri)
            customDir = picked.fileSystemPath
            customTreeUri = picked.treeUriString
        }
    }

    when (parseState) {
        TorrentParseState.Idle -> Unit
        is TorrentParseState.Parsing -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                properties = DialogProperties(usePlatformDefaultWidth = false),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 520.dp),
                title = {
                    Text(text = tr("Fetching Torrent Metadata"), style = MaterialTheme.typography.titleLarge)
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Spacer(modifier = Modifier.height(6.dp))
                        CircularProgressIndicator()
                        Text(
                            text = parseState.stageText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = parseState.sourceLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                },
                confirmButton = {
                    if (!parseState.rawMagnetUri.isNullOrBlank()) {
                        FilledTonalButton(onClick = { onAddMagnetWithoutWaiting(parseState.rawMagnetUri) }) {
                            Text(tr("Start in Background"), maxLines = 1, softWrap = false)
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(tr("Cancel"), maxLines = 1, softWrap = false)
                    }
                }
            )
        }

        is TorrentParseState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                properties = DialogProperties(usePlatformDefaultWidth = false),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 520.dp),
                title = { Text(tr("Could Not Parse Torrent"), style = MaterialTheme.typography.titleLarge) },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = trDynamic(parseState.message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    if (!parseState.rawMagnetUri.isNullOrBlank()) {
                        Button(onClick = { onAddMagnetWithoutWaiting(parseState.rawMagnetUri) }) {
                            Text(tr("Add Anyway"), maxLines = 1, softWrap = false)
                        }
                    } else {
                        Button(onClick = onDismiss) {
                            Text(tr("OK"), maxLines = 1, softWrap = false)
                        }
                    }
                },
                dismissButton = {
                    if (!parseState.rawMagnetUri.isNullOrBlank()) {
                        TextButton(onClick = onDismiss) {
                            Text(tr("Cancel"), maxLines = 1, softWrap = false)
                        }
                    }
                }
            )
        }

        is TorrentParseState.Ready -> {
            val preview = parseState.preview
            var selectedIndices by remember(preview.infoHash, preview.files.size) {
                mutableStateOf(preview.files.map { it.index }.toSet())
            }
            var sequential by remember(preview.infoHash, preview.files.size) {
                mutableStateOf(defaultSequential || preview.files.any { it.isMediaFile })
            }

            val selectedSizeBytes = remember(preview.files, selectedIndices) {
                if (preview.files.isEmpty()) preview.totalSizeBytes
                else preview.files.filter { it.index in selectedIndices }.sumOf { it.sizeBytes }
            }
            val hasMediaFiles = remember(preview.files) { preview.files.any { it.isMediaFile } }
            val canStart = preview.files.isEmpty() || selectedIndices.isNotEmpty()

            AlertDialog(
                onDismissRequest = onDismiss,
                properties = DialogProperties(usePlatformDefaultWidth = false),
                modifier = Modifier
                    .fillMaxWidth(if (isLandscape) 0.90f else 0.94f)
                    .widthIn(max = if (isLandscape) 720.dp else 500.dp),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Hub,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preview.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val pieceMeta = if (preview.pieceCount > 0) {
                                tr("{0} · {1} pcs ({2})", MdmFileUtils.formatByteCount(selectedSizeBytes), preview.pieceCount, MdmFileUtils.formatByteCount(preview.pieceLength.toLong()))
                            } else {
                                tr("Metadata will load from peers")
                            }
                            Text(
                                text = pieceMeta,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = tr("Close"), modifier = Modifier.size(18.dp))
                        }
                    }
                },
                text = {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = dialogListMaxHeight)
                    ) {
                        item(key = "sequential_toggle") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sequential) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (sequential) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.LiveTv,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = tr("Sequential Download"),
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                        }
                                        Text(
                                            text = tr("Download pieces in order so you can stream videos while downloading"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Switch(
                                        checked = sequential,
                                        onCheckedChange = { sequential = it }
                                    )
                                }
                            }
                        }

                        item(key = "save_location") {
                            SaveLocationSelectorRow(
                                selectedDirectoryPath = customDir ?: defaultDir,
                                selectedTreeUri = customTreeUri ?: defaultTreeUri,
                                isCustomLocation = !customDir.isNullOrBlank() || !customTreeUri.isNullOrBlank(),
                                onPickFolderClick = {
                                    runCatching { folderPicker.launch(null) }
                                },
                                onResetDefaultClick = if (!customDir.isNullOrBlank() || !customTreeUri.isNullOrBlank()) {
                                    {
                                        customDir = null
                                        customTreeUri = null
                                    }
                                } else null
                            )
                        }

                        if (preview.files.isNotEmpty()) {
                            item(key = "files_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("Files ({0}/{1})", selectedIndices.size, preview.files.size),
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        TextButton(
                                            onClick = { selectedIndices = preview.files.map { it.index }.toSet() },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(28.dp)
                                        ) {
                                            Text("All", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                        }
                                        if (hasMediaFiles) {
                                            TextButton(
                                                onClick = {
                                                    selectedIndices = preview.files.filter { it.isMediaFile }.map { it.index }.toSet()
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                modifier = Modifier.height(28.dp)
                                            ) {
                                                Text(tr("Media"), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                            }
                                        }
                                        TextButton(
                                            onClick = { selectedIndices = emptySet() },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(28.dp)
                                        ) {
                                            Text(tr("None"), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }

                            items(preview.files, key = { "file_${it.index}" }) { fileItem ->
                                val checked = fileItem.index in selectedIndices
                                val subFolder = fileItem.relativePath
                                    .substringBeforeLast('/', "")
                                    .takeIf { it.isNotBlank() && it != preview.name }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (checked) {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (checked) {
                                            MaterialTheme.colorScheme.outlineVariant
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedIndices = if (checked) {
                                                    selectedIndices - fileItem.index
                                                } else {
                                                    selectedIndices + fileItem.index
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { isChecked ->
                                                selectedIndices = if (isChecked) {
                                                    selectedIndices + fileItem.index
                                                } else {
                                                    selectedIndices - fileItem.index
                                                }
                                            },
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = when {
                                                TorrentFileHelper.isVideoFileName(fileItem.name) -> Icons.Filled.VideoFile
                                                fileItem.isMediaFile -> Icons.Filled.AudioFile
                                                else -> Icons.AutoMirrored.Filled.InsertDriveFile
                                            },
                                            contentDescription = null,
                                            tint = if (fileItem.isMediaFile) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = fileItem.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = if (checked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val metaSub = buildString {
                                                append(MdmFileUtils.formatByteCount(fileItem.sizeBytes))
                                                if (!subFolder.isNullOrBlank()) {
                                                    append(" · ")
                                                    append(subFolder)
                                                }
                                            }
                                            Text(
                                                text = metaSub,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            item(key = "metadata_pending_notice") {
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
                                        Text(
                                            text = tr("File list not received from swarm yet"),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = tr("You can retry fetching metadata now to pick individual files, or tap Download to fetch metadata in the background and manage files from the Torrents tab."),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val magnetForRetry = preview.magnetUri
                                        if (!magnetForRetry.isNullOrBlank() && onRetryMetadata != null) {
                                            FilledTonalButton(
                                                onClick = { onRetryMetadata(magnetForRetry) },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Refresh,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(tr("Retry Metadata"), maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onConfirmStart(
                                    preview,
                                    if (preview.files.isEmpty()) null else selectedIndices,
                                    customDir,
                                    customTreeUri ?: defaultTreeUri,
                                    sequential,
                                    false
                                )
                            },
                            enabled = canStart
                        ) {
                            Text(tr("Add Paused"), maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = {
                                onConfirmStart(
                                    preview,
                                    if (preview.files.isEmpty()) null else selectedIndices,
                                    customDir,
                                    customTreeUri ?: defaultTreeUri,
                                    sequential,
                                    true
                                )
                            },
                            enabled = canStart
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("Download"), maxLines = 1, softWrap = false)
                        }
                    }
                },
                dismissButton = null
            )
        }
    }
}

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
                        items(liveTrackers, key = { "tr_${it.tier}_${it.url}" }) { tr ->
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
                                            maxLines = 2,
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
                        items(livePeers, key = { "peer_${it.ip}" }) { peer ->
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

@Composable
fun TorrentBatchDeleteDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirmDelete: (deleteFilesFromDisk: Boolean) -> Unit
) {
    var alsoDeleteFiles by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 520.dp),
        title = { Text(tr("Remove {0} Torrent{1}?", count, if (count == 1) "" else "s"), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = tr("Choose whether to remove the selected torrents from the list only or permanently delete their downloaded files too."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (alsoDeleteFiles) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (alsoDeleteFiles) MaterialTheme.colorScheme.error.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { alsoDeleteFiles = !alsoDeleteFiles }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Checkbox(
                            checked = alsoDeleteFiles,
                            onCheckedChange = { alsoDeleteFiles = it }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Also delete files from storage"),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = tr("Permanently deletes downloaded torrent data from disk"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmDelete(alsoDeleteFiles) },
                colors = if (alsoDeleteFiles) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                } else {
                    ButtonDefaults.buttonColors()
                }
            ) {
                Text(
                    text = if (alsoDeleteFiles) tr("Delete Files") else tr("Remove from List"),
                    maxLines = 1,
                    softWrap = false
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel"), maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun TorrentDeleteDialog(
    task: TorrentTask,
    onDismiss: () -> Unit,
    onConfirmDelete: (deleteFilesFromDisk: Boolean) -> Unit
) {
    var alsoDeleteFiles by rememberSaveable(task.infoHash) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 520.dp),
        title = { Text(tr("Remove Torrent?"), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = task.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (alsoDeleteFiles) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (alsoDeleteFiles) MaterialTheme.colorScheme.error.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { alsoDeleteFiles = !alsoDeleteFiles }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Checkbox(
                            checked = alsoDeleteFiles,
                            onCheckedChange = { alsoDeleteFiles = it }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Also delete downloaded files from storage"),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = tr("Permanently removes downloaded data from disk"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmDelete(alsoDeleteFiles) },
                colors = if (alsoDeleteFiles) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                } else {
                    ButtonDefaults.buttonColors()
                }
            ) {
                Text(
                    text = if (alsoDeleteFiles) tr("Delete Files") else tr("Remove"),
                    maxLines = 1,
                    softWrap = false
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel"), maxLines = 1, softWrap = false)
            }
        }
    )
}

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
private fun TorrentSpeedLimitDialog(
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

const val VLC_PACKAGE_NAME = "org.videolan.vlc"

private fun isVlcPlayerInstalled(context: android.content.Context): Boolean {
    return runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(VLC_PACKAGE_NAME, 0)
        true
    }.getOrDefault(false)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TorrentVlcStreamingTipDialog(
    fileName: String,
    recommendationText: String = tr("For the smoothest playback and seeking while streaming torrents live, we recommend VLC Media Player."),
    onDismiss: () -> Unit,
    onStreamWithVlc: (dontShowAgain: Boolean) -> Unit,
    onContinueDefault: (dontShowAgain: Boolean) -> Unit
) {
    val context = LocalContext.current
    val vlcInstalled = remember(context) { isVlcPlayerInstalled(context) }
    var dontShowAgain by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 480.dp),
        icon = {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.LiveTv,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = tr("Recommended Player for Streaming"),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = recommendationText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (fileName.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = fileName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { dontShowAgain = !dontShowAgain }
                        .padding(vertical = 2.dp)
                ) {
                    Checkbox(
                        checked = dontShowAgain,
                        onCheckedChange = { dontShowAgain = it }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = tr("Don't show this tip again"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (vlcInstalled) {
                    TextButton(onClick = { onContinueDefault(dontShowAgain) }) {
                        Text(tr("Other Player"), maxLines = 1, softWrap = false)
                    }
                    Button(onClick = { onStreamWithVlc(dontShowAgain) }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("Open in VLC"), maxLines = 1, softWrap = false)
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            if (dontShowAgain) UserPreferencesManager.setTorrentVlcTipDismissed(true)
                            onDismiss()
                            val marketIntent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("market://details?id=$VLC_PACKAGE_NAME")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            val openedMarket = runCatching { context.startActivity(marketIntent) }.isSuccess
                            if (!openedMarket) {
                                val webIntent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://play.google.com/store/apps/details?id=$VLC_PACKAGE_NAME")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(webIntent) }
                            }
                        }
                    ) {
                        Text(tr("Get VLC"), maxLines = 1, softWrap = false)
                    }
                    Button(onClick = { onContinueDefault(dontShowAgain) }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("Continue"), maxLines = 1, softWrap = false)
                    }
                }
            }
        },
        dismissButton = null
    )
}

@Composable
fun TorrentStreamBufferingDialog(
    state: TorrentStreamBufferingState,
    onOpenAnyway: () -> Unit,
    onCancel: () -> Unit
) {
    val progress = if (state.totalBootstrapBytes > 0L) {
        (state.downloadedBootstrapBytes.toFloat() / state.totalBootstrapBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    AlertDialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false),
        icon = {
            Icon(
                imageVector = Icons.Filled.LiveTv,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = tr("Preparing Smooth Stream"),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = state.fileName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = trDynamic(state.statusText),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${MdmFileUtils.formatByteCount(state.downloadedBootstrapBytes)} / ${MdmFileUtils.formatByteCount(state.totalBootstrapBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${TorrentFileHelper.formatSpeed(state.downloadSpeedBps)} · S:${state.connectedSeeds} P:${state.connectedPeers}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = tr("VLC will open automatically as soon as the video header and seek index finish."),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenAnyway) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(tr("Open VLC Now"), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(tr("Cancel"), maxLines = 1, softWrap = false)
            }
        }
    )
}
