package com.getter.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.res.Configuration
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.DirectStreamPrepState
import com.getter.core.DownloadCategory
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadScheduler
import com.getter.core.DownloadStatus
import com.getter.core.TransferPriority
import com.getter.core.DownloadTask
import com.getter.core.FileScanReport
import com.getter.core.DuplicateMatch
import com.getter.core.DuplicateMatchType
import com.getter.core.MdmFileUtils
import com.getter.core.SegmentSnapshot
import com.getter.core.SystemFileIntegration
import com.getter.core.UserPreferencesManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

fun categoryIcon(category: DownloadCategory): ImageVector {
    return when (category) {
        DownloadCategory.VIDEO -> Icons.Filled.VideoFile
        DownloadCategory.MUSIC -> Icons.Filled.AudioFile
        DownloadCategory.COMPRESSED -> Icons.Filled.FolderZip
        DownloadCategory.PROGRAMS -> Icons.Filled.Android
        DownloadCategory.DOCUMENTS -> Icons.Filled.Description
        DownloadCategory.GENERAL -> Icons.AutoMirrored.Filled.InsertDriveFile
    }
}

@Composable
fun CategoryIconBadge(
    category: DownloadCategory,
    status: DownloadStatus,
    modifier: Modifier = Modifier
) {
    val containerColor = when (status) {
        DownloadStatus.COMPLETED -> MaterialTheme.colorScheme.tertiaryContainer
        DownloadStatus.FAILED, DownloadStatus.NEEDS_REFRESH -> MaterialTheme.colorScheme.errorContainer
        DownloadStatus.DOWNLOADING, DownloadStatus.MERGING -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val tintColor = when (status) {
        DownloadStatus.COMPLETED -> MaterialTheme.colorScheme.tertiary
        DownloadStatus.FAILED, DownloadStatus.NEEDS_REFRESH -> MaterialTheme.colorScheme.error
        DownloadStatus.DOWNLOADING, DownloadStatus.MERGING -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.size(40.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = categoryIcon(category),
                contentDescription = category.displayName,
                tint = tintColor,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
fun ClipboardGrabberBanner(
    clipboardUrl: String,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentPaste,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Clipboard Link Ready",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = onDownload,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text(
                            text = "Inspect",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Dismiss",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Text(
                text = clipboardUrl,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Whether an interrupted direct download can continue where it stopped, for the info line on its card.
 * Null while that isn't known yet (the server hasn't been asked) or when it no longer matters.
 */
private fun resumeSupportInfo(item: DownloadTask): Boolean? {
    if (item.status == DownloadStatus.COMPLETED) return null
    // Nothing is known about the server until the download has started
    if (item.downloadedBytes <= 0L && item.totalBytes <= 0L) return null
    // Streams and merged videos keep the finished parts on disk, so they carry on from them
    if (com.getter.media.MediaDownloadMode.isMedia(item.downloadMode)) return true
    return item.supportsRanges
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun DownloadTaskCard(
    item: DownloadTask,
    nerdModeEnabled: Boolean,
    showFilePreviews: Boolean = true,
    segments: List<SegmentSnapshot>,
    isSelected: Boolean = false,
    isInMultiSelectMode: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onLongClick: () -> Unit = {},
    onTogglePauseResume: () -> Unit,
    onDelete: () -> Unit,
    onRefreshAddress: () -> Unit,
    onOpenFile: () -> Unit,
    onShareFile: () -> Unit,
    onOpenFolder: () -> Unit,
    onOpenDetails: () -> Unit,
    onViewHeaders: () -> Unit,
    onStreamMedia: () -> Unit = {},
    safetyReport: FileScanReport? = null,
    onClickSafetyBadge: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val isExpired = item.status == DownloadStatus.NEEDS_REFRESH ||
        item.errorCode == 401 || item.errorCode == 403 || item.errorCode == 410
    val animatedProgress by animateFloatAsState(
        targetValue = (item.progressPercent / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "download_progress"
    )
    val hasTelemetry = item.serverLatencyMs >= 0L ||
        !item.detectedCdn.isNullOrBlank() ||
        !item.rawResponseHeaders.isNullOrBlank() ||
        item.supportsRanges

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 2.dp else if (nerdModeEnabled && item.status == DownloadStatus.DOWNLOADING) 1.25.dp else 1.dp,
            color = when {
                isSelected -> MaterialTheme.colorScheme.primary
                isExpired -> MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                item.status == DownloadStatus.FAILED -> MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                nerdModeEnabled && item.status == DownloadStatus.DOWNLOADING ->
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = {
                    if (isInMultiSelectMode) {
                        onToggleSelect()
                    } else {
                        onOpenDetails()
                    }
                },
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            )
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .animateContentSize(animationSpec = tween(durationMillis = 220))
        ) {
            // Top Row: File/Media Preview (or compact badge) + Spacious Title + Primary/Delete Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isInMultiSelectMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelect() },
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }

                if (showFilePreviews) {
                    FilePreviewTile(
                        fileName = item.title,
                        category = item.category,
                        mimeType = item.mimeType,
                        directUrl = item.url,
                        remoteThumbnailUrl = item.thumbnailUrl,
                        localFilePath = item.destinationPath,
                        isLocalFileReady = item.status == DownloadStatus.COMPLETED,
                        showPreviews = true,
                        size = 48.dp,
                        cornerRadius = 12.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                } else {
                    CategoryIconBadge(
                        category = item.category,
                        status = item.status,
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }

                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (!isInMultiSelectMode) {
                    Spacer(modifier = Modifier.width(6.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        when (item.status) {
                            DownloadStatus.COMPLETED -> {
                                IconButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOpenFile()
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = "Open File",
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            DownloadStatus.QUEUED -> {
                                IconButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onTogglePauseResume()
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.HourglassTop,
                                        contentDescription = "Pause Queued",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            DownloadStatus.MERGING -> {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.HourglassTop,
                                        contentDescription = "Finalizing download",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            else -> {
                                IconButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onTogglePauseResume()
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    AnimatedContent(
                                        targetState = item.status == DownloadStatus.DOWNLOADING,
                                        transitionSpec = {
                                            fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                                        },
                                        label = "play_pause_icon"
                                    ) { isRunning ->
                                        Icon(
                                            imageVector = if (isRunning) {
                                                Icons.Filled.Pause
                                            } else {
                                                Icons.Filled.PlayArrow
                                            },
                                            contentDescription = "Pause or Resume",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Pause/Resume and the destructive Delete sit side by side: keep both at the 48 dp
                        // minimum touch target with a gap, so a slightly-off tap on Pause cannot hit Delete.
                        Spacer(modifier = Modifier.width(6.dp))
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDelete()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Remove",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Full-Width Telemetry Row: Size / Status on left, Speed / ETA / Cap on right
            val speedPart = "${MdmFileUtils.formatByteCount(item.speedBytesPerSec)}/s"
            val etaPart = MdmFileUtils.formatDuration(item.remainingSeconds)
            val capTag = if (item.speedLimitKbps > 0) "Cap ${MdmFileUtils.formatSpeedLimitKbps(item.speedLimitKbps)}" else ""

            val primaryInfoText = when (item.status) {
                DownloadStatus.DOWNLOADING -> {
                    val stageHint = item.errorMessage?.takeIf { it.isNotBlank() }
                    val isTransientStage = stageHint != null && (
                        item.downloadedBytes <= 0L ||
                            stageHint.startsWith("Saving", ignoreCase = true) ||
                            stageHint.startsWith("Waiting", ignoreCase = true) ||
                            stageHint.startsWith("Reconnecting", ignoreCase = true) ||
                            stageHint.startsWith("Refreshing", ignoreCase = true) ||
                            stageHint.startsWith("Link refreshed", ignoreCase = true)
                        )
                    when {
                        isTransientStage && stageHint != null -> stageHint
                        item.totalBytes > 0L ->
                            "${MdmFileUtils.formatByteCount(item.downloadedBytes)} / ${MdmFileUtils.formatByteCount(item.totalBytes)}"
                        item.downloadedBytes > 0L ->
                            "${MdmFileUtils.formatByteCount(item.downloadedBytes)} downloaded"
                        else -> "Connecting…"
                    }
                }
                DownloadStatus.QUEUED -> item.errorMessage?.takeIf { it.isNotBlank() } ?: "Queued · Waiting for slot"
                DownloadStatus.MERGING -> item.errorMessage ?: "Finalizing file…"
                DownloadStatus.PAUSED -> {
                    if (item.errorMessage != null) {
                        if (item.totalBytes > 0L && item.errorMessage == DownloadManagerCore.DEFERRED_QUEUE_MESSAGE) {
                            "Queued · ${MdmFileUtils.formatByteCount(item.totalBytes)}"
                        } else if (item.downloadedBytes > 0L && item.totalBytes > 0L) {
                            "${item.errorMessage} · ${item.progressPercent}%"
                        } else {
                            item.errorMessage
                        }
                    } else if (item.totalBytes > 0L) {
                        "Paused · ${MdmFileUtils.formatByteCount(item.downloadedBytes)} / ${MdmFileUtils.formatByteCount(item.totalBytes)}"
                    } else {
                        "Paused"
                    }
                }
                DownloadStatus.COMPLETED -> {
                    "${MdmFileUtils.formatByteCount(item.totalBytes.coerceAtLeast(item.downloadedBytes))} · ${item.category.displayName}"
                }
                DownloadStatus.NEEDS_REFRESH -> if (nerdModeEnabled) {
                    "Link expired (HTTP ${item.errorCode ?: 403})"
                } else {
                    "Download link expired"
                }
                DownloadStatus.FAILED -> item.errorMessage ?: "Download failed"
            }

            val secondaryMetricsText = when (item.status) {
                DownloadStatus.DOWNLOADING -> {
                    val msg = item.errorMessage.orEmpty()
                    val isFinalizing = msg.startsWith("Saving", ignoreCase = true) ||
                        msg.startsWith("Finalizing", ignoreCase = true)
                    val isWaiting = msg.startsWith("Waiting", ignoreCase = true) ||
                        msg.startsWith("Refreshing", ignoreCase = true)
                    when {
                        isFinalizing -> "Finalizing"
                        isWaiting -> if (item.totalBytes > 0L) "${item.progressPercent}%" else ""
                        item.downloadedBytes <= 0L && item.speedBytesPerSec == 0L -> capTag
                        else -> buildList {
                            add(speedPart)
                            if (etaPart.isNotEmpty()) add(etaPart)
                            if (capTag.isNotEmpty()) add(capTag)
                        }.joinToString(" · ")
                    }
                }
                DownloadStatus.MERGING -> "Finalizing"
                else -> capTag
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = primaryInfoText,
                    style = MaterialTheme.typography.bodySmall,
                    color = when (item.status) {
                        DownloadStatus.FAILED, DownloadStatus.NEEDS_REFRESH -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .padding(end = if (secondaryMetricsText.isNotEmpty()) 10.dp else 0.dp)
                )

                if (secondaryMetricsText.isNotEmpty()) {
                    Text(
                        text = secondaryMetricsText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.status == DownloadStatus.DOWNLOADING) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }
            }

            val isScheduled = item.scheduledStartTime != null &&
                item.scheduledStartTime > System.currentTimeMillis() &&
                item.status != DownloadStatus.COMPLETED

            val showPriorityBadge = item.priority != TransferPriority.NORMAL &&
                item.status != DownloadStatus.COMPLETED
            if (isScheduled || showPriorityBadge) {
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isScheduled) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = DownloadScheduler.formatScheduledEpoch(item.scheduledStartTime ?: 0L),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    if (showPriorityBadge) {
                        PriorityBadge(priority = item.priority)
                    }
                }
            }

            // Info only: whether an interrupted download can carry on where it stopped
            val resumeSupported = resumeSupportInfo(item)
            if (resumeSupported != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = if (resumeSupported) {
                            "Resume supported"
                        } else {
                            "Resume not supported · restarts from the beginning if interrupted"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (item.status == DownloadStatus.COMPLETED && safetyReport != null) {
                Spacer(modifier = Modifier.height(6.dp))
                FileSafetyBadge(
                    report = safetyReport,
                    onClick = onClickSafetyBadge
                )
            }

            // Nerd Mode Telemetry Strip
            AnimatedVisibility(visible = nerdModeEnabled && hasTelemetry) {
                Column {
                    Spacer(modifier = Modifier.height(10.dp))
                    ServerTelemetryStrip(
                        latencyMs = item.serverLatencyMs,
                        detectedCdn = item.detectedCdn,
                        supportsRanges = item.supportsRanges,
                        activeThreads = item.activeThreads,
                        requestedThreads = item.requestedThreads,
                        hasRawHeaders = !item.rawResponseHeaders.isNullOrBlank() || !item.httpStatusLine.isNullOrBlank(),
                        onViewHeaders = onViewHeaders
                    )
                }
            }

            // Progress Bar OR Dynamic Chunk Visualizer Bar (in Nerd Mode)
            if (item.status != DownloadStatus.COMPLETED) {
                Spacer(modifier = Modifier.height(10.dp))

                if (nerdModeEnabled && segments.isNotEmpty() && item.totalBytes > 0L) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DynamicChunkVisualizerBar(
                            segments = segments,
                            totalBytes = item.totalBytes,
                            status = item.status,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${item.progressPercent}%",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (item.status == DownloadStatus.MERGING ||
                            (item.status == DownloadStatus.DOWNLOADING && item.totalBytes <= 0L)
                        ) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                strokeCap = StrokeCap.Round
                            )
                        } else {
                            val barColor = when (item.status) {
                                DownloadStatus.PAUSED, DownloadStatus.QUEUED -> MaterialTheme.colorScheme.secondary
                                DownloadStatus.DOWNLOADING, DownloadStatus.MERGING -> MaterialTheme.colorScheme.primary
                                DownloadStatus.FAILED, DownloadStatus.NEEDS_REFRESH -> MaterialTheme.colorScheme.error
                                DownloadStatus.COMPLETED -> MaterialTheme.colorScheme.tertiary
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            ) {
                                if (animatedProgress > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(animatedProgress)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(barColor)
                                    )
                                }
                            }
                        }

                        Text(
                            text = if (item.totalBytes > 0L) "${item.progressPercent}%" else "...",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Nerd Mode Live Compact Per-Thread Socket Matrix (progress bars only, zero % numbers)
            AnimatedVisibility(
                visible = nerdModeEnabled &&
                    item.status == DownloadStatus.DOWNLOADING &&
                    segments.size > 1
            ) {
                Column {
                    Spacer(modifier = Modifier.height(10.dp))
                    PerThreadSocketMatrix(
                        segments = segments,
                        isDownloading = true,
                        compact = true,
                        maxThreads = item.requestedThreads.coerceIn(1, 32)
                    )
                }
            }

            // Failed Retry / Expired Link Refresh Action Row (wraps gracefully if needed, never crushes text)
            if (isExpired || item.status == DownloadStatus.FAILED) {
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.align(Alignment.CenterVertically)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (item.downloadedBytes > 0L) {
                                "Resume from ${MdmFileUtils.formatByteCount(item.downloadedBytes)}"
                            } else {
                                "Ready to retry"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isExpired) {
                            FilledTonalButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRefreshAddress()
                                },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Refresh Address",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        } else {
                            if (!item.refererUrl.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onRefreshAddress()
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Text(
                                        text = "Refresh URL",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onTogglePauseResume()
                                },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Retry",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            // Live Stream Now pill for in-progress / paused video & audio downloads
            if (DownloadManagerCore.isStreamableMediaTask(item)) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onStreamMedia()
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayCircleFilled,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Stream Now",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Spacious Completed Actions
            if (item.status == DownloadStatus.COMPLETED) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenFile()
                        },
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(min = 36.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Open",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenFolder()
                        },
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(min = 36.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Folder",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onShareFile()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadDetailsBottomSheet(
    task: DownloadTask,
    segments: List<SegmentSnapshot>,
    showFilePreviews: Boolean = true,
    nerdModeEnabled: Boolean = false,
    onDismiss: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onOpenFile: () -> Unit,
    onOpenFolder: () -> Unit,
    onShareFile: () -> Unit,
    onRefreshAddress: () -> Unit,
    onViewHeaders: () -> Unit,
    onSetSpeedLimit: (Int) -> Unit,
    onSchedule: (() -> Unit)? = null,
    onCancelSchedule: (() -> Unit)? = null,
    onSetPriority: ((TransferPriority) -> Unit)? = null,
    onStreamMedia: () -> Unit = {},
    safetyReport: FileScanReport? = null,
    onScanSafety: () -> Unit = {},
    onViewSafetyReport: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val hasRawHeaders = !task.rawResponseHeaders.isNullOrBlank() || !task.httpStatusLine.isNullOrBlank()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (showFilePreviews) {
                        FilePreviewTile(
                            fileName = task.title,
                            category = task.category,
                            mimeType = task.mimeType,
                            directUrl = task.url,
                            remoteThumbnailUrl = task.thumbnailUrl,
                            localFilePath = task.destinationPath,
                            isLocalFileReady = task.status == DownloadStatus.COMPLETED,
                            showPreviews = true,
                            size = 54.dp,
                            cornerRadius = 14.dp
                        )
                    } else {
                        CategoryIconBadge(category = task.category, status = task.status)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = if (nerdModeEnabled) {
                                "${task.category.displayName} · ${task.mimeType}"
                            } else {
                                task.category.displayName
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (task.status == DownloadStatus.COMPLETED) {
                item {
                    FileSafetyDetailsCard(
                        report = safetyReport,
                        onScanNow = onScanSafety,
                        onViewReport = onViewSafetyReport
                    )
                }
            }

            // Server Telemetry & Raw Headers Button (Nerd Mode only)
            if (nerdModeEnabled) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ServerTelemetryStrip(
                            latencyMs = task.serverLatencyMs,
                            detectedCdn = task.detectedCdn,
                            supportsRanges = task.supportsRanges,
                            activeThreads = task.activeThreads,
                            requestedThreads = task.requestedThreads,
                            hasRawHeaders = hasRawHeaders,
                            onViewHeaders = onViewHeaders
                        )
                        if (hasRawHeaders) {
                            OutlinedButton(
                                onClick = onViewHeaders,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("View Raw HTTP Headers", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        DetailInfoRow(
                            "Progress",
                            "${task.progressPercent}% (${MdmFileUtils.formatByteCount(task.downloadedBytes)} / ${if (task.totalBytes > 0) MdmFileUtils.formatByteCount(task.totalBytes) else "Unknown"})"
                        )
                        DetailInfoRow(
                            "Connections",
                            when {
                                nerdModeEnabled && task.supportsRanges -> "${task.requestedThreads} threads (Range supported)"
                                nerdModeEnabled -> "Single stream"
                                task.supportsRanges -> "Multi-part supported"
                                else -> "Single connection"
                            }
                        )
                        if (nerdModeEnabled && !task.serverETag.isNullOrBlank()) {
                            DetailInfoRow("ETag", task.serverETag)
                        }
                        DetailInfoRow("Saved Path", task.destinationPath)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Source URL",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = task.url,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            IconButton(
                                onClick = { SystemFileIntegration.copyToClipboard(context, "URL", task.url) }
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy URL", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            if (task.status != DownloadStatus.COMPLETED && onSetPriority != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        PrioritySelector(
                            current = task.priority,
                            onChange = onSetPriority,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            if (task.status != DownloadStatus.COMPLETED) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Text(
                                text = "Per-Download Speed Limit",
                                style = MaterialTheme.typography.titleSmall
                            )
                            SpeedLimitControlContent(
                                currentLimitKbps = task.speedLimitKbps,
                                onLimitChanged = onSetSpeedLimit
                            )
                        }
                    }
                }
            }

            if (segments.isNotEmpty()) {
                item {
                    val displayThreadCount = minOf(task.requestedThreads.coerceIn(1, 32), segments.size)
                    val matrixHeader = if (nerdModeEnabled) {
                        if (segments.size > displayThreadCount) {
                            "Download Progress Map ($displayThreadCount connections · ${segments.size} parts)"
                        } else {
                            "Download Progress Map ($displayThreadCount connections)"
                        }
                    } else {
                        "Download Progress"
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = matrixHeader,
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (task.totalBytes > 0L) {
                            DynamicChunkVisualizerBar(
                                segments = segments,
                                totalBytes = task.totalBytes,
                                status = task.status
                            )
                        }
                        if (nerdModeEnabled) {
                            PerThreadSocketMatrix(
                                segments = segments,
                                isDownloading = task.status == DownloadStatus.DOWNLOADING,
                                compact = false,
                                maxThreads = displayThreadCount
                            )
                        }
                    }
                }
            }

            if (task.status == DownloadStatus.COMPLETED) {
                item {
                    FileIntegrityVerifierCard(filePath = task.destinationPath)
                }

                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenFile()
                            },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .weight(1f, fill = false)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Open",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenFolder()
                            },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .weight(1f, fill = false)
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Folder",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onShareFile()
                            },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = "Share", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            } else if (task.status == DownloadStatus.NEEDS_REFRESH) {
                item {
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRefreshAddress()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Refresh Download Address", maxLines = 1, softWrap = false)
                    }
                }
            } else if (task.status == DownloadStatus.FAILED) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTogglePauseResume()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Retry Download", maxLines = 1, softWrap = false)
                        }
                        if (!task.refererUrl.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRefreshAddress()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Refresh Download Address", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            } else {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (DownloadManagerCore.isStreamableMediaTask(task)) {
                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onStreamMedia()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayCircleFilled,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Stream While Downloading", maxLines = 1, softWrap = false)
                            }
                        }
                        val isPaused = task.status == DownloadStatus.PAUSED
                        FilledTonalButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTogglePauseResume()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = if (isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isPaused) "Resume Download" else "Pause Download", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            if (task.status != DownloadStatus.COMPLETED) {
                val isScheduled = task.scheduledStartTime != null &&
                    task.scheduledStartTime > System.currentTimeMillis()

                if (isScheduled) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Schedule,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "Scheduled Start",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                        Text(
                                            text = DownloadScheduler.formatScheduledEpoch(task.scheduledStartTime ?: 0L),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                    }
                                }
                                if (onCancelSchedule != null) {
                                    TextButton(onClick = onCancelSchedule) {
                                        Text("Cancel", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }

                if (onSchedule != null) {
                    item {
                        OutlinedButton(
                            onClick = onSchedule,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isScheduled) "Change Scheduled Time" else "Schedule Download",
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

@Composable
private fun DetailInfoRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun DualOptionDeleteDialog(
    task: DownloadTask,
    onDismiss: () -> Unit,
    onConfirmDelete: (deleteFileFromDisk: Boolean, rememberChoice: Boolean) -> Unit
) {
    var deleteFromStorage by rememberSaveable { mutableStateOf(false) }
    var rememberChoice by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Remove Download",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (!deleteFromStorage) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (!deleteFromStorage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { deleteFromStorage = false }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(10.dp)
                    ) {
                        RadioButton(
                            selected = !deleteFromStorage,
                            onClick = { deleteFromStorage = false }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = "Remove from list only",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Keeps file on storage",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (deleteFromStorage) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (deleteFromStorage) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { deleteFromStorage = true }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(10.dp)
                    ) {
                        RadioButton(
                            selected = deleteFromStorage,
                            onClick = { deleteFromStorage = true }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = "Also delete file from storage",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (deleteFromStorage) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Erases record and file permanently",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { rememberChoice = !rememberChoice }
                ) {
                    Checkbox(
                        checked = rememberChoice,
                        onCheckedChange = { rememberChoice = it }
                    )
                    Text(
                        text = "Remember my choice",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmDelete(deleteFromStorage, rememberChoice) }
            ) {
                Text(if (deleteFromStorage) "Delete" else "Remove", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun RenameDownloadDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (newName: String) -> Unit
) {
    var nameInput by rememberSaveable { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 460.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text("Rename Download", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("File Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = nameInput.trim()
                    if (clean.isNotBlank()) {
                        onConfirm(clean)
                    }
                },
                enabled = nameInput.isNotBlank() && nameInput.trim() != currentName
            ) {
                Text("Rename", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun MultiDeleteConfirmDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: (deleteFromStorage: Boolean) -> Unit
) {
    var deleteFromStorage by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 520.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = if (count == 1) "Remove 1 Download" else "Remove $count Downloads",
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Are you sure you want to remove ${if (count == 1) "this download" else "these $count downloads"}?",
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (!deleteFromStorage) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (!deleteFromStorage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { deleteFromStorage = false }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(10.dp)
                    ) {
                        RadioButton(
                            selected = !deleteFromStorage,
                            onClick = { deleteFromStorage = false }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text("Remove from list only", style = MaterialTheme.typography.titleSmall)
                            Text("Keeps files on storage", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (deleteFromStorage) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (deleteFromStorage) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { deleteFromStorage = true }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(10.dp)
                    ) {
                        RadioButton(
                            selected = deleteFromStorage,
                            onClick = { deleteFromStorage = true }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                "Also delete files from storage",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (deleteFromStorage) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            Text("Erases records and files permanently", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(deleteFromStorage) }
            ) {
                Text(if (deleteFromStorage) "Delete" else "Remove", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun RedownloadConfirmDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 480.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Replay,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = if (count == 1) "Redownload file?" else "Redownload $count files?",
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "This will restart ${if (count == 1) "this download" else "these $count downloads"} from 0%. Existing progress and partial files will be reset.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text("Redownload", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun ScheduleDownloadDialog(
    taskCount: Int,
    singleTaskTitle: String? = null,
    onDismiss: () -> Unit,
    onSchedule: (epochMs: Long) -> Unit
) {
    val context = LocalContext.current
    var selectedPresetIndex by rememberSaveable { mutableStateOf(0) }
    var customDayOffset by rememberSaveable { mutableStateOf(0) }
    var customDateSelected by rememberSaveable { mutableStateOf(false) }
    var customYear by rememberSaveable { mutableStateOf<Int?>(null) }
    var customMonth by rememberSaveable { mutableStateOf<Int?>(null) }
    var customDayOfMonth by rememberSaveable { mutableStateOf<Int?>(null) }

    var customHour12 by rememberSaveable { mutableStateOf(2) }
    var customMinute by rememberSaveable { mutableStateOf(0) }
    var isPm by rememberSaveable { mutableStateOf(false) }

    fun showDatePicker() {
        val nowCal = Calendar.getInstance()
        val initYear = customYear ?: nowCal.get(Calendar.YEAR)
        val initMonth = customMonth ?: nowCal.get(Calendar.MONTH)
        val initDay = customDayOfMonth ?: nowCal.get(Calendar.DAY_OF_MONTH)

        val picker = DatePickerDialog(
            context,
            { _, year, month, dayOfMonth ->
                customYear = year
                customMonth = month
                customDayOfMonth = dayOfMonth
                customDateSelected = true
            },
            initYear,
            initMonth,
            initDay
        )
        picker.datePicker.minDate = nowCal.timeInMillis - 1000L
        picker.show()
    }

    fun showTimePicker() {
        val currentHour24 = when {
            isPm && customHour12 < 12 -> customHour12 + 12
            !isPm && customHour12 == 12 -> 0
            else -> customHour12
        }
        val picker = TimePickerDialog(
            context,
            { _, hourOfDay, minute ->
                isPm = hourOfDay >= 12
                customHour12 = when {
                    hourOfDay == 0 -> 12
                    hourOfDay > 12 -> hourOfDay - 12
                    else -> hourOfDay
                }
                customMinute = minute
            },
            currentHour24,
            customMinute,
            false
        )
        picker.show()
    }

    val computedEpoch = remember(
        selectedPresetIndex,
        customDayOffset,
        customDateSelected,
        customYear,
        customMonth,
        customDayOfMonth,
        customHour12,
        customMinute,
        isPm
    ) {
        val now = Calendar.getInstance()
        when (selectedPresetIndex) {
            0 -> now.timeInMillis + 30 * 60 * 1000L
            1 -> now.timeInMillis + 60 * 60 * 1000L
            2 -> now.timeInMillis + 3 * 60 * 60 * 1000L
            3 -> {
                val cal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 2)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                    if (timeInMillis <= now.timeInMillis) {
                        add(Calendar.DAY_OF_YEAR, 1)
                    }
                }
                cal.timeInMillis
            }
            4 -> {
                val cal = Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, 1)
                    set(Calendar.HOUR_OF_DAY, 8)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                cal.timeInMillis
            }
            else -> {
                val cal = Calendar.getInstance()
                val yr = customYear
                val mo = customMonth
                val dy = customDayOfMonth
                if (customDateSelected && yr != null && mo != null && dy != null) {
                    cal.set(Calendar.YEAR, yr)
                    cal.set(Calendar.MONTH, mo)
                    cal.set(Calendar.DAY_OF_MONTH, dy)
                } else {
                    cal.add(Calendar.DAY_OF_YEAR, customDayOffset)
                }
                val hour24 = when {
                    isPm && customHour12 < 12 -> customHour12 + 12
                    !isPm && customHour12 == 12 -> 0
                    else -> customHour12
                }
                cal.set(Calendar.HOUR_OF_DAY, hour24)
                cal.set(Calendar.MINUTE, customMinute)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                if (!customDateSelected && customDayOffset == 0 && cal.timeInMillis <= now.timeInMillis) {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
                cal.timeInMillis
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 520.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = if (taskCount <= 1) "Schedule Download" else "Schedule $taskCount Downloads",
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!singleTaskTitle.isNullOrBlank()) {
                    Text(
                        text = singleTaskTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = "Quick Presets",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val presets = listOf(
                    "In 30 mins",
                    "In 1 hour",
                    "In 3 hours",
                    "Tonight (2 AM)",
                    "Tomorrow (8 AM)",
                    "Custom"
                )

                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    presets.forEachIndexed { index, label ->
                        FilterChip(
                            selected = selectedPresetIndex == index,
                            onClick = { selectedPresetIndex = index },
                            label = { Text(label, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                if (selectedPresetIndex == 5) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "Choose Date",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilterChip(
                            selected = !customDateSelected && customDayOffset == 0,
                            onClick = {
                                customDateSelected = false
                                customDayOffset = 0
                            },
                            label = { Text("Today", maxLines = 1, softWrap = false) }
                        )

                        FilterChip(
                            selected = !customDateSelected && customDayOffset == 1,
                            onClick = {
                                customDateSelected = false
                                customDayOffset = 1
                            },
                            label = { Text("Tomorrow", maxLines = 1, softWrap = false) }
                        )

                        FilterChip(
                            selected = !customDateSelected && customDayOffset == 2,
                            onClick = {
                                customDateSelected = false
                                customDayOffset = 2
                            },
                            label = { Text("In 2 days", maxLines = 1, softWrap = false) }
                        )

                        val customDateLabel = remember(customDateSelected, customYear, customMonth, customDayOfMonth) {
                            val yr = customYear
                            val mo = customMonth
                            val dy = customDayOfMonth
                            if (customDateSelected && yr != null && mo != null && dy != null) {
                                val c = Calendar.getInstance().apply {
                                    set(Calendar.YEAR, yr)
                                    set(Calendar.MONTH, mo)
                                    set(Calendar.DAY_OF_MONTH, dy)
                                }
                                SimpleDateFormat("MMM d, yyyy", Locale.US).format(c.time)
                            } else {
                                "Pick date…"
                            }
                        }

                        FilterChip(
                            selected = customDateSelected,
                            onClick = { showDatePicker() },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.CalendarMonth,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(customDateLabel, maxLines = 1, softWrap = false) }
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "Choose Time",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                IconButton(
                                    onClick = { customHour12 = if (customHour12 <= 1) 12 else customHour12 - 1 },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Decrease hour", modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    text = String.format(Locale.US, "%02d", customHour12),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                IconButton(
                                    onClick = { customHour12 = if (customHour12 >= 12) 1 else customHour12 + 1 },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Increase hour", modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        Text(
                            text = ":",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp),
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                IconButton(
                                    onClick = { customMinute = (customMinute - 5 + 60) % 60 },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = "Decrease minute", modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    text = String.format(Locale.US, "%02d", customMinute),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                IconButton(
                                    onClick = { customMinute = (customMinute + 5) % 60 },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Increase minute", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(modifier = Modifier.padding(3.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (!isPm) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { isPm = false }
                                ) {
                                    Text(
                                        text = "AM",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (!isPm) FontWeight.Bold else FontWeight.Medium,
                                        color = if (!isPm) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isPm) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { isPm = true }
                                ) {
                                    Text(
                                        text = "PM",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isPm) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isPm) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        OutlinedButton(
                            onClick = { showTimePicker() },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.height(42.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AccessTime,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Pick Time", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccessTime,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "Start Time",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = DownloadScheduler.formatScheduledEpoch(computedEpoch),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSchedule(computedEpoch) }) {
                Text("Schedule", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DuplicateDownloadConfirmDialog(
    duplicateMatch: DuplicateMatch,
    onDismiss: () -> Unit,
    onDownloadAnyway: () -> Unit,
    onRedownloadExisting: (() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 520.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text("File Already Exists", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                val description = when (duplicateMatch.matchType) {
                    DuplicateMatchType.SAME_URL ->
                        "A download with this exact link already exists in your list: \"${duplicateMatch.matchedFileName}\"."
                    DuplicateMatchType.SAME_FILE_NAME ->
                        "A download with the filename \"${duplicateMatch.matchedFileName}\" is already in your download list."
                    DuplicateMatchType.FILE_ON_DISK ->
                        "A file named \"${duplicateMatch.matchedFileName}\" already exists on your storage."
                }
                Text(text = description, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = "Would you like to download a copy, or cancel?",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = onDownloadAnyway) {
                Text(
                    text = "Download Anyway",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (onRedownloadExisting != null && duplicateMatch.matchedTask != null) {
                    OutlinedButton(onClick = onRedownloadExisting) {
                        Text(
                            text = "Restart Existing",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(
                        text = "Cancel",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddDownloadUrlDialog(
    onDismiss: () -> Unit,
    onContinueToPreFlight: (url: String, customFileName: String, refererUrl: String) -> Unit,
    onOpenTorrentSource: ((String) -> Unit)? = null,
    onOpenBatchImport: () -> Unit,
    /** Looks for videos on the page (yt-dlp + stream detection) instead of downloading the link itself */
    onFindVideo: ((url: String) -> Unit)? = null
) {
    val context = LocalContext.current
    var url by rememberSaveable { mutableStateOf("") }
    var fileName by rememberSaveable { mutableStateOf("") }
    var refererUrl by rememberSaveable { mutableStateOf("") }

    fun extractFirstHttpUrl(rawText: String): String {
        val trimmed = rawText.trim()
        com.getter.torrent.TorrentFileHelper.extractMagnetFromText(trimmed)?.let { return it }
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            return trimmed.substringBefore(" ").substringBefore("\n").trim()
        }
        val httpRegex = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
        httpRegex.find(trimmed)?.value?.trimEnd('.', ',', ')', ']', ';')?.let { return it }

        // Support bare links pasted without scheme (e.g. www.site.com/videoId or site.com/watch/123)
        val bareDomainRegex = Regex(
            """(?:^|[\s(])((?:www\.)?[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+(?::\d+)?(?:/[^\s"'<>)]*)?)""",
            RegexOption.IGNORE_CASE
        )
        val bareMatch = bareDomainRegex.find(trimmed)?.groupValues?.getOrNull(1)
            ?.trimEnd('.', ',', ')', ']', ';')
        if (!bareMatch.isNullOrBlank() && !bareMatch.contains("@")) {
            return "https://$bareMatch"
        }
        return trimmed
    }

    LaunchedEffect(Unit) {
        if (url.isBlank()) {
            val clip = SystemFileIntegration.readAnyClipboardHttpUrl(context)
            if (!clip.isNullOrBlank()) {
                url = extractFirstHttpUrl(clip)
            }
        }
    }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp >= 600
    val showFilePreviews by UserPreferencesManager.showFilePreviews.collectAsState()

    val resolvedMagnet = remember(url) {
        com.getter.torrent.TorrentFileHelper.extractMagnetFromText(url)
    }
    val resolvedHttpUrl = remember(url) { extractFirstHttpUrl(url) }
    val isValidHttpUrl = resolvedHttpUrl.startsWith("http://", ignoreCase = true) ||
        resolvedHttpUrl.startsWith("https://", ignoreCase = true)
    val isTorrentLink = resolvedMagnet != null ||
        (isValidHttpUrl && com.getter.torrent.TorrentFileHelper.isTorrentUrl(resolvedHttpUrl))
    val previewFileName = remember(resolvedHttpUrl, fileName) {
        fileName.trim().ifBlank {
            resolvedHttpUrl.substringBefore("?").substringBefore("#").substringAfterLast("/").ifBlank { "download" }
        }
    }
    val previewCategory = remember(previewFileName, resolvedHttpUrl) {
        MdmFileUtils.classifyCategory(previewFileName, resolvedHttpUrl, null)
    }
    // A video-site page or a stream playlist: "Find Video" becomes the main action
    val preferFindVideo = remember(resolvedHttpUrl, isValidHttpUrl, isTorrentLink) {
        onFindVideo != null && isValidHttpUrl && !isTorrentLink && com.getter.media.MediaSniffer.isVideoPageUrl(resolvedHttpUrl)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(if (isLandscape) 0.84f else 0.92f)
            .widthIn(max = 540.dp),
        title = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "New Download",
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                OutlinedButton(
                    onClick = onOpenBatchImport,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(32.dp)
                        .align(Alignment.CenterVertically)
                ) {
                    Text(
                        text = "Batch",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Download URL or Magnet") },
                    placeholder = { Text("Paste any direct file URL or magnet link…") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val clip = SystemFileIntegration.readAnyClipboardHttpUrl(context)
                                if (!clip.isNullOrBlank()) {
                                    url = extractFirstHttpUrl(clip)
                                }
                            }
                        ) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = "Paste URL")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (showFilePreviews && isValidHttpUrl) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            FilePreviewTile(
                                fileName = previewFileName,
                                category = previewCategory,
                                directUrl = resolvedHttpUrl,
                                showPreviews = true,
                                size = 40.dp,
                                cornerRadius = 10.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = previewFileName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (preferFindVideo) "Video page · Find Video picks the quality" else "${previewCategory.displayName} file",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (isTorrentLink && onOpenTorrentSource != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = if (resolvedMagnet != null) "Magnet Link Detected" else "Torrent File Link Detected",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Tap Inspect Torrent to fetch metadata, choose files, and configure sequential streaming.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = { Text("File name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = refererUrl,
                        onValueChange = { refererUrl = it },
                        label = { Text("Source Page URL (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = isValidHttpUrl || (isTorrentLink && onOpenTorrentSource != null),
                onClick = {
                    if (isTorrentLink && onOpenTorrentSource != null) {
                        onOpenTorrentSource(resolvedMagnet ?: resolvedHttpUrl)
                    } else if (preferFindVideo) {
                        onFindVideo?.invoke(resolvedHttpUrl)
                    } else if (isValidHttpUrl) {
                        onContinueToPreFlight(resolvedHttpUrl, fileName.trim(), refererUrl.trim())
                    }
                }
            ) {
                Text(
                    text = when {
                        isTorrentLink && onOpenTorrentSource != null -> "Inspect Torrent"
                        preferFindVideo -> "Find Video"
                        else -> "Next"
                    },
                    maxLines = 1,
                    softWrap = false
                )
            }
        },
        dismissButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
                if (preferFindVideo) {
                    // Still possible to fetch the link itself
                    TextButton(onClick = { onContinueToPreFlight(resolvedHttpUrl, fileName.trim(), refererUrl.trim()) }) {
                        Text("Download Link", maxLines = 1, softWrap = false)
                    }
                } else if (onFindVideo != null && isValidHttpUrl && !isTorrentLink) {
                    TextButton(onClick = { onFindVideo(resolvedHttpUrl) }) {
                        Text("Find Video", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    )
}

@Composable
fun DirectStreamPrepDialog(
    state: DirectStreamPrepState,
    onCancel: () -> Unit
) {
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
                text = "Opening Live Stream",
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
                    text = state.statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}
