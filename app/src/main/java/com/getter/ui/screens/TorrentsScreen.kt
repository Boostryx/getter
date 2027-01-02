package com.getter.ui.screens

import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items as staggeredItems
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EnergySavingsLeaf
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getter.core.FileSafetyScanner
import com.getter.core.NetworkSnapshot
import com.getter.core.SystemFileIntegration
import com.getter.core.TransferPriority
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.TorrentFileHelper
import com.getter.torrent.TorrentFileItem
import com.getter.torrent.TorrentSortOption
import com.getter.torrent.TorrentStatusState
import com.getter.torrent.TorrentTask
import com.getter.torrent.setTorrentPriority
import com.getter.torrent.streamOrOpenTorrentFile
import com.getter.ui.components.FileSafetyReportDialog
import com.getter.ui.components.NerdModeToggleButton
import com.getter.ui.components.PriorityPickerDialog
import com.getter.ui.components.ScheduleStatusBanner
import com.getter.ui.components.ShowNewItemAtTop
import com.getter.ui.components.SingleLineFitText
import com.getter.ui.components.TorrentBatchDeleteDialog
import com.getter.ui.components.TorrentTaskCard
import com.getter.ui.components.TorrentVlcStreamingTipDialog
import com.getter.ui.components.VLC_PACKAGE_NAME
import com.getter.ui.components.menuMaxHeight
import com.getter.ui.navigation.WhenTabIsShown
import com.getter.ui.theme.LocalTransferCardSize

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
                            text = tr("{0} selected", selectedHashes.size),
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
            val gridState = rememberLazyStaggeredGridState()
            ShowNewItemAtTop(torrents.map { it.infoHash }, filteredTorrents.firstOrNull()?.infoHash) { gridState.animateScrollToItem(0) }
            LazyVerticalStaggeredGrid(
                state = gridState,
                columns = StaggeredGridCells.Fixed(cardColumns),
                verticalItemSpacing = cardSize.listSpacing,
                horizontalArrangement = Arrangement.spacedBy(cardSize.listSpacing),
                contentPadding = PaddingValues(bottom = if (isLandscape && configuration.screenHeightDp >= 480) 20.dp else 96.dp),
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
            val listState = rememberLazyListState()
            ShowNewItemAtTop(torrents.map { it.infoHash }, filteredTorrents.firstOrNull()?.infoHash) { listState.animateScrollToItem(0) }
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(cardSize.listSpacing),
                contentPadding = PaddingValues(bottom = if (isLandscape && configuration.screenHeightDp >= 480) 20.dp else 96.dp),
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

    WhenTabIsShown {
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
}
