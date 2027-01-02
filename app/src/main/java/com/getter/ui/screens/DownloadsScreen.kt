package com.getter.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items as staggeredItems
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EnergySavingsLeaf
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getter.core.DownloadCategory
import com.getter.core.DownloadGroup
import com.getter.core.DownloadListItem
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadScheduler
import com.getter.core.DownloadStatus
import com.getter.core.DownloadTask
import com.getter.core.FileSafetyScanner
import com.getter.core.FileScanReport
import com.getter.core.MdmFileUtils
import com.getter.core.NetworkSnapshot
import com.getter.core.SegmentSnapshot
import com.getter.core.SystemFileIntegration
import com.getter.core.TaskGroup
import com.getter.core.downloadGroups
import com.getter.core.groupedList
import com.getter.core.scheduleTasks
import com.getter.core.setTaskGroup
import com.getter.core.tr
import com.getter.ui.components.BatteryOptimizationTipBanner
import com.getter.ui.components.ClipboardGrabberBanner
import com.getter.ui.components.DownloadGroupActions
import com.getter.ui.components.DownloadGroupCard
import com.getter.ui.components.DownloadTaskCard
import com.getter.ui.components.GroupNameDialog
import com.getter.ui.components.InDownloadGroup
import com.getter.ui.components.MultiDeleteConfirmDialog
import com.getter.ui.components.NerdModeToggleButton
import com.getter.ui.components.PriorityPickerDialog
import com.getter.ui.components.RedownloadConfirmDialog
import com.getter.ui.components.RenameDownloadDialog
import com.getter.ui.components.ScheduleDownloadDialog
import com.getter.ui.components.ScheduleStatusBanner
import com.getter.ui.components.ShowNewItemAtTop
import com.getter.ui.components.menuMaxHeight
import com.getter.ui.navigation.WhenTabIsShown
import com.getter.ui.theme.LocalTransferCardSize
import java.util.UUID

enum class DownloadSortOrder(private val labelSource: String) {
    NEWEST("Newest first"),
    NAME("Name A–Z"),
    SIZE("Largest size"),
    PROGRESS("Progress"),
    PRIORITY_HIGH_FIRST("Priority: High to Low"),
    PRIORITY_LOW_FIRST("Priority: Low to High");

    val label: String get() = tr(labelSource)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DownloadsScreen(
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

    var openGroups by rememberSaveable { mutableStateOf(setOf<String>()) }
    var groupToRename by remember { mutableStateOf<DownloadGroup?>(null) }
    var groupToDelete by remember { mutableStateOf<DownloadGroup?>(null) }
    var showNewGroupDialog by remember { mutableStateOf(false) }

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

    val groups = remember(downloads) { downloadGroups(downloads) }
    val listItems = remember(filteredDownloads, groups, openGroups, searchQuery, sortOrder) {
        // A search shows what it found right away.
        groupedList(
            filteredDownloads,
            if (searchQuery.isBlank()) groups else emptyMap(),
            openGroups,
            inAddedOrder = sortOrder == DownloadSortOrder.NEWEST
        )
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
                            text = tr("{0} selected", selectedIds.size),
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
                                    completedList.singleOrNull()?.let(onShareFile)
                                        ?: SystemFileIntegration.shareDownloadedFiles(context, completedList)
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

                                if (selectedTasks.size > 1) {
                                    DropdownMenuItem(
                                        text = { Text(tr("Group together")) },
                                        leadingIcon = { Icon(Icons.Filled.CreateNewFolder, contentDescription = null) },
                                        onClick = {
                                            multiSelectMenuExpanded = false
                                            showNewGroupDialog = true
                                        }
                                    )
                                }

                                if (selectedTasks.any { it.groupId in groups }) {
                                    DropdownMenuItem(
                                        text = { Text(tr("Remove from group")) },
                                        leadingIcon = { Icon(Icons.Filled.FolderOff, contentDescription = null) },
                                        onClick = {
                                            multiSelectMenuExpanded = false
                                            DownloadManagerCore.setTaskGroup(selectedIds, null)
                                            selectedIds = emptySet()
                                        }
                                    )
                                }

                                DropdownMenuItem(
                                    text = { Text(tr("Redownload")) },
                                    leadingIcon = { Icon(Icons.Filled.Replay, contentDescription = null) },
                                    onClick = {
                                        multiSelectMenuExpanded = false
                                        showRedownloadConfirm = true
                                    }
                                )

                                if (selectedTasks.any { it.status != DownloadStatus.COMPLETED }) {
                                    DropdownMenuItem(
                                        text = { Text(tr("Schedule download")) },
                                        leadingIcon = { Icon(Icons.Filled.Schedule, contentDescription = null) },
                                        onClick = {
                                            multiSelectMenuExpanded = false
                                            showScheduleConfirm = true
                                        }
                                    )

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
            val focus = remember { FocusRequester() }
            // Not again after the phone was turned, when something may be typed in already.
            LaunchedEffect(Unit) { if (searchQuery.isEmpty()) runCatching { focus.requestFocus() } }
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
                    .focusRequester(focus)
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

        val listItem: @Composable (DownloadListItem) -> Unit = { line ->
            when (line) {
                is DownloadListItem.Group -> {
                    val group = line.group
                    val ids = group.tasks.map { it.id }.toSet()
                    val isSelected = selectedIds.containsAll(ids)
                    DownloadGroupCard(
                        group = group,
                        isOpen = group.id in openGroups,
                        isSelected = isSelected,
                        isInMultiSelectMode = isMultiSelectMode,
                        actions = DownloadGroupActions(
                            onToggleOpen = { openGroups = if (group.id in openGroups) openGroups - group.id else openGroups + group.id },
                            onToggleSelect = { selectedIds = if (isSelected) selectedIds - ids else selectedIds + ids },
                            onPause = { group.running.forEach { DownloadManagerCore.pauseDownload(it.id) } },
                            onResume = { group.stopped.forEach { DownloadManagerCore.resumeDownload(it.id) } },
                            onRename = { groupToRename = group },
                            onUngroup = { DownloadManagerCore.setTaskGroup(ids, null) },
                            onDelete = { groupToDelete = group }
                        )
                    )
                }
                is DownloadListItem.Single -> InDownloadGroup(line.isInGroup) {
                    val item = line.task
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
            val gridState = rememberLazyStaggeredGridState()
            ShowNewItemAtTop(downloads.map { it.id }, filteredDownloads.firstOrNull()?.id) { gridState.animateScrollToItem(0) }
            LazyVerticalStaggeredGrid(
                state = gridState,
                columns = StaggeredGridCells.Fixed(cardColumns),
                verticalItemSpacing = cardSize.listSpacing,
                horizontalArrangement = Arrangement.spacedBy(cardSize.listSpacing),
                contentPadding = PaddingValues(bottom = if (configuration.screenHeightDp >= 480) 28.dp else 96.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                staggeredItems(
                    listItems,
                    key = { it.key },
                    span = { if (it is DownloadListItem.Group) StaggeredGridItemSpan.FullLine else StaggeredGridItemSpan.SingleLane }
                ) { listItem(it) }
            }
        } else {
            val listState = rememberLazyListState()
            ShowNewItemAtTop(downloads.map { it.id }, filteredDownloads.firstOrNull()?.id) { listState.animateScrollToItem(0) }
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(cardSize.listSpacing),
                contentPadding = PaddingValues(bottom = 96.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(listItems, key = { it.key }) { listItem(it) }
            }
        }

        WhenTabIsShown {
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

            groupToRename?.let { group ->
                GroupNameDialog(group.name, onDismiss = { groupToRename = null }) { name ->
                    groupToRename = null
                    DownloadManagerCore.setTaskGroup(group.tasks.map { it.id }, TaskGroup(group.id, name))
                }
            }

            if (showNewGroupDialog) {
                GroupNameDialog("", onDismiss = { showNewGroupDialog = false }) { name ->
                    showNewGroupDialog = false
                    DownloadManagerCore.setTaskGroup(selectedIds, TaskGroup(UUID.randomUUID().toString(), name))
                    selectedIds = emptySet()
                }
            }

            groupToDelete?.let { group ->
                MultiDeleteConfirmDialog(
                    count = group.tasks.size,
                    onDismiss = { groupToDelete = null },
                    onConfirm = { deleteFromStorage ->
                        groupToDelete = null
                        group.tasks.forEach { DownloadManagerCore.deleteDownload(it.id, deleteFromStorage) }
                        selectedIds = selectedIds - group.tasks.map { it.id }.toSet()
                        Toast.makeText(context, tr("Deleted {0} download(s)", group.tasks.size), Toast.LENGTH_SHORT).show()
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
                val toSchedule = selectedTasks.filter { it.status != DownloadStatus.COMPLETED }
                val count = toSchedule.size
                val singleTitle = if (count == 1) toSchedule.firstOrNull()?.title else null
                ScheduleDownloadDialog(
                    taskCount = count,
                    singleTaskTitle = singleTitle,
                    onDismiss = { showScheduleConfirm = false },
                    onSchedule = { epochMs ->
                        showScheduleConfirm = false
                        DownloadManagerCore.scheduleTasks(toSchedule.map { it.id }, epochMs, context)
                        selectedIds = emptySet()
                        val friendlyTime = DownloadScheduler.formatScheduledEpoch(epochMs)
                        Toast.makeText(context, tr("Scheduled {0} download(s) for {1}", count, friendlyTime), Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }
    }
}
