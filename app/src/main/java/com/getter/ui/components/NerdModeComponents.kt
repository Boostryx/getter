package com.getter.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.window.DialogProperties
import com.getter.core.DownloadCategory
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadStatus
import com.getter.core.MdmFileUtils
import com.getter.core.PreFlightProbeResult
import com.getter.core.SegmentSnapshot
import com.getter.core.SystemFileIntegration
import com.getter.core.UserPreferencesManager
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt
import com.getter.core.tr

private val THREAD_PALETTE = listOf(
    Color(0xFF00E5FF),
    Color(0xFF00E676),
    Color(0xFFFFB300),
    Color(0xFFFF3D71),
    Color(0xFFAA00FF),
    Color(0xFF2979FF),
    Color(0xFFFF6D00),
    Color(0xFF1DE9B6),
    Color(0xFFF50057),
    Color(0xFF76FF03),
    Color(0xFF651FFF),
    Color(0xFFFFC400),
    Color(0xFF00B0FF),
    Color(0xFFFF1744),
    Color(0xFF64FFDA),
    Color(0xFFD500F9)
)

fun threadColorForIndex(segmentIndex: Int): Color {
    return THREAD_PALETTE[segmentIndex % THREAD_PALETTE.size]
}

fun latencyColor(latencyMs: Long): Color {
    return when {
        latencyMs < 60L -> Color(0xFF10B981)
        latencyMs < 200L -> Color(0xFFF59E0B)
        else -> Color(0xFFEF4444)
    }
}

@Composable
fun NerdModeToggleButton(
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true
) {
    val haptics = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (enabled) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = BorderStroke(
            width = if (enabled) 1.5.dp else 1.dp,
            color = if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggle()
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = if (showLabel) 11.dp else 9.dp, vertical = 7.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Bolt,
                contentDescription = tr("Nerd Mode"),
                tint = if (enabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(15.dp)
            )
            if (showLabel) Text(
                text = tr("Nerd"),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (enabled) FontWeight.Bold else FontWeight.Medium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServerTelemetryStrip(
    latencyMs: Long,
    detectedCdn: String?,
    supportsRanges: Boolean,
    activeThreads: Int,
    requestedThreads: Int,
    hasRawHeaders: Boolean,
    onViewHeaders: () -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        if (latencyMs >= 0L) {
            val dotColor = latencyColor(latencyMs)
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = dotColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, dotColor.copy(alpha = 0.45f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = "${latencyMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (!detectedCdn.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Dns,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = detectedCdn,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(7.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Text(
                text = if (supportsRanges) {
                    val tCount = if (activeThreads > 0) activeThreads else requestedThreads
                    "206 · ${tCount}T"
                } else {
                    tr("Single")
                },
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
            )
        }

        if (hasRawHeaders) {
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .clickable { onViewHeaders() }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Code,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = tr("Headers"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
fun DynamicChunkVisualizerBar(
    segments: List<SegmentSnapshot>,
    totalBytes: Long,
    status: DownloadStatus,
    modifier: Modifier = Modifier
) {
    if (segments.isEmpty() || totalBytes <= 0L) return

    val isDownloading = status == DownloadStatus.DOWNLOADING
    val infiniteTransition = rememberInfiniteTransition(label = "chunk_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "write_head_pulse"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
    val dividerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val completedBorderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)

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
            val canvasWidth = size.width
            val canvasHeight = size.height
            val safeTotal = max(1L, totalBytes).toFloat()

            drawRoundRect(
                color = trackColor,
                size = size,
                cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
            )

            segments.forEach { seg ->
                val segColor = threadColorForIndex(seg.workerSlot)
                val startFraction = (seg.startByte.toFloat() / safeTotal).coerceIn(0f, 1f)
                val segCap = seg.capacityBytes.toFloat()
                val segFullWidthFrac = (segCap / safeTotal).coerceIn(0f, 1f - startFraction)
                val segDoneFrac = seg.progressFraction * segFullWidthFrac

                val xStart = startFraction * canvasWidth
                val filledWidth = (segDoneFrac * canvasWidth).coerceAtLeast(if (seg.downloadedBytes > 0L) 2.5f else 0f)

                if (seg.segmentIndex > 0 && xStart > 1f) {
                    drawLine(
                        color = dividerColor,
                        start = Offset(xStart, 2f),
                        end = Offset(xStart, canvasHeight - 2f),
                        strokeWidth = 0.75.dp.toPx()
                    )
                }

                if (filledWidth > 0f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                segColor.copy(alpha = if (isDownloading) 0.98f else 0.85f),
                                segColor.copy(alpha = if (isDownloading) 0.72f else 0.62f)
                            )
                        ),
                        topLeft = Offset(xStart, 0f),
                        size = Size(filledWidth, canvasHeight)
                    )
                }

                if (isDownloading && !seg.isCompleted && seg.downloadedBytes < seg.capacityBytes) {
                    val pointerX = (xStart + filledWidth).coerceIn(1f, canvasWidth - 2f)
                    drawRect(
                        color = segColor.copy(alpha = 0.35f * pulseAlpha),
                        topLeft = Offset((pointerX - 2f).coerceAtLeast(0f), 0f),
                        size = Size(4f, canvasHeight)
                    )
                    drawRect(
                        color = Color.White.copy(alpha = 0.9f * pulseAlpha),
                        topLeft = Offset(pointerX, 1f),
                        size = Size(1.5.dp.toPx(), canvasHeight - 2f)
                    )
                }
            }

            if (status == DownloadStatus.COMPLETED) {
                drawRoundRect(
                    color = completedBorderColor,
                    size = size,
                    cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
                    alpha = 0.25f
                )
            }
        }
    }
}

@Composable
fun PerThreadSocketMatrix(
    segments: List<SegmentSnapshot>,
    isDownloading: Boolean,
    compact: Boolean = false,
    maxThreads: Int = 32,
    modifier: Modifier = Modifier
) {
    if (segments.isEmpty()) return

    val slotCount = minOf(maxThreads.coerceIn(1, 32), segments.size)
    val slotSummaries = remember(segments, slotCount) {
        val grouped = segments.groupBy { seg ->
            val mod = seg.workerSlot % slotCount
            if (mod < 0) mod + slotCount else mod
        }
        (0 until slotCount).map { slotIdx ->
            val owned = grouped[slotIdx].orEmpty()
            val totalCap = owned.sumOf { it.capacityBytes }.coerceAtLeast(1L)
            val totalDone = owned.sumOf { it.downloadedBytes.coerceIn(0L, it.capacityBytes) }
            val allDone = owned.isNotEmpty() && owned.all { it.isCompleted || it.downloadedBytes >= it.capacityBytes }
            val frac = if (allDone) 1f else (totalDone.toFloat() / totalCap.toFloat()).coerceIn(0f, 1f)
            Triple(slotIdx, frac, allDone)
        }
    }

    val columns = 4
    Column(
        verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 6.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        slotSummaries.chunked(columns).forEach { rowSlots ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                rowSlots.forEach { (slotIdx, targetFrac, isDone) ->
                    val segColor = threadColorForIndex(slotIdx)
                    val animatedFrac by animateFloatAsState(
                        targetValue = targetFrac,
                        animationSpec = tween(durationMillis = 220),
                        label = "slot_bar_$slotIdx"
                    )
                    val trackBg = MaterialTheme.colorScheme.outline.copy(alpha = 0.42f)

                    Surface(
                        shape = RoundedCornerShape(if (compact) 7.dp else 8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (compact) 0.84f else 1f),
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = when {
                                isDone -> segColor.copy(alpha = 0.45f)
                                isDownloading -> segColor.copy(alpha = 0.24f)
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp),
                            modifier = Modifier.padding(
                                horizontal = if (compact) 7.dp else 8.dp,
                                vertical = if (compact) 5.dp else 6.dp
                            )
                        ) {
                            Text(
                                text = "#${slotIdx + 1}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = if (compact) 10.5.sp else 11.sp
                                ),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isDownloading || isDone) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (compact) 3.5.dp else 4.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(trackBg)
                            ) {
                                if (animatedFrac > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(animatedFrac)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(segColor)
                                    )
                                }
                            }
                        }
                    }
                }
                repeat(columns - rowSlots.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun RawHeadersDialog(
    taskTitle: String,
    statusLine: String?,
    latencyMs: Long,
    detectedCdn: String?,
    rawHeaders: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val fullPayload = buildString {
        if (!statusLine.isNullOrBlank()) appendLine(statusLine)
        if (latencyMs >= 0L) appendLine("X-OPD-Probe-Latency: ${latencyMs}ms")
        if (!detectedCdn.isNullOrBlank()) appendLine("X-OPD-Detected-CDN: $detectedCdn")
        append(rawHeaders.ifBlank { tr("(No headers captured)") })
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 560.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Code,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = tr("Raw HTTP Headers"),
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = taskTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xFF0B1018),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 280.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        if (!statusLine.isNullOrBlank()) {
                            Text(
                                text = statusLine,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF34D399)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Text(
                            text = rawHeaders.ifBlank { tr("No response headers returned.") },
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFFD5E1F2)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    SystemFileIntegration.copyToClipboard(context, tr("HTTP Headers"), fullPayload)
                }
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(tr("Copy All"), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(tr("Close"), maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun FileIntegrityVerifierCard(
    filePath: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checksums by remember(filePath) { mutableStateOf<SystemFileIntegration.FileChecksums?>(null) }
    var computing by remember(filePath) { mutableStateOf(false) }
    var computeFailed by remember(filePath) { mutableStateOf(false) }
    var expectedHash by rememberSaveable(filePath) { mutableStateOf("") }

    val normalizedExpected = remember(expectedHash) {
        expectedHash.trim().lowercase().replace(Regex("\\s+"), "")
    }
    val verificationState = remember(checksums, normalizedExpected) {
        val c = checksums ?: return@remember null
        if (normalizedExpected.isEmpty()) return@remember null
        when {
            normalizedExpected == c.sha256.lowercase() -> true to "SHA-256"
            normalizedExpected == c.md5.lowercase() -> true to "MD5"
            else -> false to ""
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .align(Alignment.CenterVertically)
                ) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = tr("File Integrity & Checksum"),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                if (checksums == null && !computing) {
                    Button(
                        onClick = {
                            computing = true
                            computeFailed = false
                            scope.launch {
                                val result = SystemFileIntegration.computeFileChecksums(context, filePath)
                                checksums = result
                                computeFailed = result == null
                                computing = false
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 34.dp)
                    ) {
                        Text(
                            text = tr("Calculate Hashes"),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (computing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            }

            if (computeFailed) {
                Text(
                    text = tr("File could not be read from storage."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            checksums?.let { hashes ->
                HashValueRow(
                    algorithm = "SHA-256",
                    value = hashes.sha256,
                    onCopy = { SystemFileIntegration.copyToClipboard(context, "SHA-256", hashes.sha256) }
                )
                HashValueRow(
                    algorithm = "MD5",
                    value = hashes.md5,
                    onCopy = { SystemFileIntegration.copyToClipboard(context, "MD5", hashes.md5) }
                )

                OutlinedTextField(
                    value = expectedHash,
                    onValueChange = { expectedHash = it },
                    label = { Text(tr("Expected Hash (SHA-256 or MD5)")) },
                    placeholder = { Text(tr("Paste hash from website to verify")) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    trailingIcon = {
                        Row {
                            if (expectedHash.isNotEmpty()) {
                                IconButton(onClick = { expectedHash = "" }) {
                                    Icon(Icons.Filled.Clear, contentDescription = tr("Clear"), modifier = Modifier.size(17.dp))
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                        val txt = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                                            ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                        if (!txt.isNullOrBlank()) expectedHash = txt
                                    }
                                ) {
                                    Icon(Icons.Filled.ContentPaste, contentDescription = tr("Paste"), modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                verificationState?.let { (isMatch, matchedAlgo) ->
                    val bannerColor = if (isMatch) Color(0xFF10B981) else MaterialTheme.colorScheme.error
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = bannerColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = if (isMatch) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
                                contentDescription = null,
                                tint = bannerColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isMatch) {
                                    tr("MATCH! File is 100% verified and uncorrupted ({0})", matchedAlgo)
                                } else {
                                    tr("MISMATCH! Hash does not match")
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = bannerColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HashValueRow(
    algorithm: String,
    value: String,
    onCopy: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = algorithm,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.ContentCopy, contentDescription = tr("Copy {0}", algorithm), modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun PreFlightDownloadDialog(
    url: String,
    initialFileName: String?,
    initialNameIsUserProvided: Boolean = false,
    cookies: String?,
    userAgent: String?,
    refererUrl: String?,
    defaultThreads: Int,
    showFilePreviews: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: (
        url: String,
        fileName: String,
        category: DownloadCategory,
        threads: Int,
        refererUrl: String,
        startImmediately: Boolean,
        probeResult: PreFlightProbeResult?,
        customDirectoryPath: String?,
        customTreeUri: String?,
        // True only when the user typed the name; otherwise the server's own file name may replace it.
        nameChosenByUser: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val configuration = LocalConfiguration.current
    val isLandscape = (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
        configuration.screenWidthDp >= 520) ||
        configuration.screenWidthDp >= 640

    val defaultDirectory by UserPreferencesManager.downloadDirectory.collectAsState()
    val defaultTreeUri by UserPreferencesManager.downloadDirectoryTreeUri.collectAsState()

    var probeAttempt by remember { mutableIntStateOf(0) }
    var isProbing by remember { mutableStateOf(true) }
    var probeResult by remember { mutableStateOf<PreFlightProbeResult?>(null) }
    var probeError by remember { mutableStateOf<String?>(null) }

    val fallbackGuess = remember(url, initialFileName) {
        val raw = initialFileName?.takeIf { it.isNotBlank() }
            ?: url.substringBefore("?").substringBefore("#").substringAfterLast("/").ifBlank { "download.bin" }
        raw
    }

    var fileName by rememberSaveable(url) { mutableStateOf(fallbackGuess) }
    var userEditedName by rememberSaveable(url) { mutableStateOf(initialNameIsUserProvided) }
    var selectedCategory by rememberSaveable(url) {
        mutableStateOf(MdmFileUtils.classifyCategory(fallbackGuess, url, null))
    }
    var userPickedCategory by rememberSaveable(url) { mutableStateOf(false) }
    var threads by rememberSaveable(url) { mutableIntStateOf(defaultThreads.coerceIn(1, 32)) }
    var refererDraft by rememberSaveable(url) { mutableStateOf(refererUrl.orEmpty()) }
    var customDirectoryPath by rememberSaveable(url) { mutableStateOf<String?>(null) }
    var customTreeUri by rememberSaveable(url) { mutableStateOf<String?>(null) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var showRawHeadersDialog by remember { mutableStateOf(false) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val picked = SystemFileIntegration.persistAndResolvePickedFolder(context, uri)
            customDirectoryPath = picked.fileSystemPath
            customTreeUri = picked.treeUriString
        }
    }

    LaunchedEffect(url, probeAttempt) {
        isProbing = true
        probeError = null
        val result = DownloadManagerCore.probeForPreFlight(
            url = url,
            cookies = cookies,
            userAgent = userAgent,
            refererUrl = refererDraft.ifBlank { null },
            fallbackName = initialFileName
        )
        isProbing = false
        result.onSuccess { res ->
            probeResult = res
            if (!userEditedName && res.resolvedFileName.isNotBlank()) {
                fileName = res.resolvedFileName
            }
            if (!userPickedCategory) {
                selectedCategory = res.suggestedCategory
            }
        }.onFailure { err ->
            probeError = err.message ?: tr("Probe failed")
        }
    }

    val effectiveExt = remember(fileName, probeResult) {
        fileName.substringAfterLast('.', "").uppercase().takeIf { it.isNotBlank() && it.length <= 8 }
            ?: probeResult?.fileExtension
            ?: "FILE"
    }

    val isUsingCustomFolder = !customDirectoryPath.isNullOrBlank() || !customTreeUri.isNullOrBlank()
    val displayedFolderPath = customDirectoryPath ?: defaultDirectory
    val displayedTreeUri = customTreeUri ?: defaultTreeUri

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(if (isLandscape) 0.90f else 0.94f)
            .widthIn(max = if (isLandscape) 720.dp else 480.dp),
        title = {
            val probedSize = probeResult?.contentLength ?: -1L
            val sizeText = when {
                isProbing -> tr("Checking file size...")
                probedSize > 0L -> MdmFileUtils.formatByteCount(probedSize)
                else -> tr("Size unknown")
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (showFilePreviews) {
                    FilePreviewTile(
                        fileName = fileName,
                        category = selectedCategory,
                        mimeType = probeResult?.mimeType,
                        directUrl = probeResult?.url ?: url,
                        showPreviews = true,
                        size = 50.dp,
                        cornerRadius = 12.dp
                    )
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = tr("Download File Info"),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!showFilePreviews) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = effectiveExt,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = sizeText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isProbing) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        }
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = tr("Close"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        },
        text = {
            val primaryFieldsSection: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    probeResult?.let { res ->
                        probeResult?.debridProvider?.let { provider ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Bolt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = tr("Unlocked via {0} CDN", provider),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }

                        ServerTelemetryStrip(
                            latencyMs = res.latencyMs,
                            detectedCdn = res.detectedCdn,
                            supportsRanges = res.supportsRanges,
                            activeThreads = if (res.supportsRanges) threads else 1,
                            requestedThreads = threads,
                            hasRawHeaders = res.rawResponseHeaders.isNotBlank() || !res.httpStatusLine.isNullOrBlank(),
                            onViewHeaders = { showRawHeadersDialog = true }
                        )

                        if (res.isHtmlWarning) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.WarningAmber,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = tr("Server returned a webpage instead of a direct binary."),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (probeError != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = tr("Probe: {0}", probeError.orEmpty()),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { probeAttempt++ },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = tr("Retry Probe"),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = fileName,
                        onValueChange = {
                            fileName = it
                            userEditedName = true
                        },
                        label = { Text(tr("Save as")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    SaveLocationSelectorRow(
                        selectedDirectoryPath = displayedFolderPath,
                        selectedTreeUri = displayedTreeUri,
                        isCustomLocation = isUsingCustomFolder,
                        onPickFolderClick = {
                            runCatching { folderPickerLauncher.launch(null) }
                        },
                        onResetDefaultClick = {
                            customDirectoryPath = null
                            customTreeUri = null
                        }
                    )
                }
            }

            val optionsSection: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column {
                        Text(
                            text = tr("Category"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            DownloadCategory.entries.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = {
                                        selectedCategory = cat
                                        userPickedCategory = true
                                    },
                                    label = { Text(cat.displayName, maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("Threads"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (probeResult?.supportsRanges == false) {
                                    tr("{0} (server uses 1 stream)", threads)
                                } else {
                                    "$threads connections"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Slider(
                            value = threads.toFloat(),
                            onValueChange = { threads = it.roundToInt() },
                            valueRange = 1f..32f,
                            steps = 30
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAdvanced = !showAdvanced }
                            .padding(vertical = 2.dp)
                    ) {
                        Text(
                            text = tr("Download Link & Source Page"),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (showAdvanced) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = url,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = refererDraft,
                                onValueChange = { refererDraft = it },
                                label = { Text(tr("Source Page URL")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (isLandscape) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        primaryFieldsSection()
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        optionsSection()
                    }
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    primaryFieldsSection()
                    optionsSection()
                }
            }
        },
        confirmButton = {
            Button(
                enabled = fileName.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onConfirm(
                        probeResult?.url ?: url,
                        fileName.trim(),
                        selectedCategory,
                        threads,
                        refererDraft.trim(),
                        true,
                        probeResult,
                        customDirectoryPath,
                        customTreeUri,
                        userEditedName
                    )
                }
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("Download Now"),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            OutlinedButton(
                enabled = fileName.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onConfirm(
                        probeResult?.url ?: url,
                        fileName.trim(),
                        selectedCategory,
                        threads,
                        refererDraft.trim(),
                        false,
                        probeResult,
                        customDirectoryPath,
                        customTreeUri,
                        userEditedName
                    )
                }
            ) {
                Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("Later"),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    )

    if (showRawHeadersDialog && probeResult != null) {
        RawHeadersDialog(
            taskTitle = fileName,
            statusLine = probeResult?.httpStatusLine,
            latencyMs = probeResult?.latencyMs ?: -1L,
            detectedCdn = probeResult?.detectedCdn,
            rawHeaders = probeResult?.rawResponseHeaders.orEmpty(),
            onDismiss = { showRawHeadersDialog = false }
        )
    }
}
