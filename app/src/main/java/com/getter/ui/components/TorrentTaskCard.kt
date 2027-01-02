package com.getter.ui.components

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.FileScanReport
import com.getter.core.MdmFileUtils
import com.getter.core.TransferPriority
import com.getter.core.tr
import com.getter.core.trDynamic
import com.getter.torrent.TorrentFileHelper
import com.getter.torrent.TorrentFileItem
import com.getter.torrent.TorrentPieceMap
import com.getter.torrent.TorrentStatusState
import com.getter.torrent.TorrentTask
import com.getter.ui.theme.LocalTransferCardSize
import com.getter.ui.theme.TransferCardScale
import com.getter.ui.theme.TransferCardSize
import java.util.Locale
import kotlinx.coroutines.isActive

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
                if (task.status == TorrentStatusState.ERROR) {
                    TorrentProblemText(task, maxLines = if (compact) 1 else 3, isEnabled = !isMultiSelectMode, onRetry = onPauseResume)
                } else Text(
                    text = trDynamic(task.errorMessage),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
