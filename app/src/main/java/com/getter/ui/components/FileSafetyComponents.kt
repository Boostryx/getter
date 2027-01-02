package com.getter.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.FileScanReport
import com.getter.core.FindingSeverity
import com.getter.core.SafetyVerdict
import com.getter.core.tr
import com.getter.core.trDynamic
import com.getter.ui.navigation.LocalTabIsShown

private val SafeGreenColor = Color(0xFF16A34A)
private val CautionAmberColor = Color(0xFFD97706)
private val DangerRedColor = Color(0xFFDC2626)

@Composable
fun FileSafetyBadge(
    report: FileScanReport,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (bgColor, tintColor, icon, label) = when (report.verdict) {
        SafetyVerdict.SCANNING -> Quad(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Filled.Security,
            tr("Scanning…")
        )
        SafetyVerdict.SAFE -> Quad(
            SafeGreenColor.copy(alpha = 0.14f),
            SafeGreenColor,
            Icons.Filled.VerifiedUser,
            tr("Safe")
        )
        SafetyVerdict.CAUTION -> Quad(
            CautionAmberColor.copy(alpha = 0.16f),
            CautionAmberColor,
            Icons.Filled.GppMaybe,
            tr("Caution")
        )
        SafetyVerdict.DANGEROUS -> Quad(
            DangerRedColor.copy(alpha = 0.16f),
            DangerRedColor,
            Icons.Filled.GppBad,
            tr("Harmful")
        )
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(0.75.dp, tintColor.copy(alpha = 0.4f)),
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (report.verdict == SafetyVerdict.SCANNING && LocalTabIsShown.current) {
                CircularProgressIndicator(
                    strokeWidth = 1.6.dp,
                    color = tintColor,
                    modifier = Modifier.size(12.dp)
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tintColor,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = tintColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun FileSafetyDetailsCard(
    report: FileScanReport?,
    onScanNow: () -> Unit,
    onViewReport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = when (report?.verdict) {
        SafetyVerdict.SAFE -> SafeGreenColor
        SafetyVerdict.CAUTION -> CautionAmberColor
        SafetyVerdict.DANGEROUS -> DangerRedColor
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when (report?.verdict) {
                            SafetyVerdict.SAFE -> Icons.Filled.VerifiedUser
                            SafetyVerdict.CAUTION -> Icons.Filled.GppMaybe
                            SafetyVerdict.DANGEROUS -> Icons.Filled.GppBad
                            else -> Icons.Filled.Security
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = when (report?.verdict) {
                                SafetyVerdict.SAFE -> tr("Safety Scan: Safe")
                                SafetyVerdict.CAUTION -> tr("Safety Scan: Caution")
                                SafetyVerdict.DANGEROUS -> tr("Safety Scan: Potentially Harmful")
                                SafetyVerdict.SCANNING -> tr("Scanning Offline…")
                                null -> tr("Native Safety Scanner")
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = report?.summary?.let { trDynamic(it) } ?: tr("Not scanned yet. Tap Scan Now to check offline."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (report != null && report.verdict != SafetyVerdict.SCANNING) {
                    FilledTonalButton(
                        onClick = onViewReport
                    ) {
                        Text(
                            text = tr("View Report"),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                OutlinedButton(
                    onClick = onScanNow,
                    enabled = report?.verdict != SafetyVerdict.SCANNING
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (report == null) tr("Scan Now") else tr("Re-scan"),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun FileSafetyReportDialog(
    report: FileScanReport,
    onRescan: () -> Unit,
    onDismiss: () -> Unit
) {
    val accent = when (report.verdict) {
        SafetyVerdict.SAFE -> SafeGreenColor
        SafetyVerdict.CAUTION -> CautionAmberColor
        SafetyVerdict.DANGEROUS -> DangerRedColor
        SafetyVerdict.SCANNING -> MaterialTheme.colorScheme.primary
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = when (report.verdict) {
                    SafetyVerdict.SAFE -> Icons.Filled.VerifiedUser
                    SafetyVerdict.CAUTION -> Icons.Filled.GppMaybe
                    SafetyVerdict.DANGEROUS -> Icons.Filled.GppBad
                    SafetyVerdict.SCANNING -> Icons.Filled.Security
                },
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(30.dp)
            )
        },
        title = {
            Text(
                text = when (report.verdict) {
                    SafetyVerdict.SAFE -> tr("File Appears Safe")
                    SafetyVerdict.CAUTION -> tr("Caution Recommended")
                    SafetyVerdict.DANGEROUS -> tr("Potentially Harmful File")
                    SafetyVerdict.SCANNING -> tr("Scanning Offline…")
                },
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = report.targetName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Surface(
                    color = accent.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = trDynamic(report.summary),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = tr("Offline Native Scan • {0} file(s) • {1} ms", report.scannedFilesCount, report.scanDurationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (report.findings.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    report.findings.forEach { finding ->
                        val fColor = when (finding.severity) {
                            FindingSeverity.HIGH -> DangerRedColor
                            FindingSeverity.WARNING -> CautionAmberColor
                            FindingSeverity.INFO -> MaterialTheme.colorScheme.primary
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(0.75.dp, fColor.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = finding.severity.label.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = fColor
                                    )
                                    Text(
                                        text = trDynamic(finding.title),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (!finding.fileName.isNullOrBlank()) {
                                    Text(
                                        text = tr("File: {0}", finding.fileName),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = trDynamic(finding.detail),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Close"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onRescan,
                enabled = report.verdict != SafetyVerdict.SCANNING
            ) {
                Text(tr("Re-scan"))
            }
        }
    )
}

@Composable
fun HarmfulFileOpenWarningDialog(
    report: FileScanReport,
    onViewReport: () -> Unit,
    onOpenAnyway: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 460.dp),
        icon = {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = DangerRedColor,
                modifier = Modifier.size(30.dp)
            )
        },
        title = {
            Text(
                text = tr("Harmful File Warning"),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = tr("\"{0}\" was flagged as potentially harmful by the native safety scanner.", report.targetName),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = trDynamic(report.summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = DangerRedColor,
                    fontWeight = FontWeight.Medium
                )
                OutlinedButton(
                    onClick = onViewReport,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(tr("View Full Scan Report"))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onOpenAnyway,
                colors = ButtonDefaults.textButtonColors(contentColor = DangerRedColor)
            ) {
                Text(tr("Open Anyway"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel"))
            }
        }
    )
}

@Composable
fun FileSafetySettingsCard(
    enabled: Boolean,
    cachedReportsCount: Int,
    onToggleEnabled: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = if (enabled) SafeGreenColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = tr("Security & File Scanner"),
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
                    Text(
                        text = tr("Offline File Safety Check"),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = tr("Automatically scans finished downloads and torrents on your device for disguised extensions, risky installers, and unsafe archives"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggleEnabled
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("100% private & offline • Runs automatically"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (cachedReportsCount > 0) {
                        TextButton(
                            onClick = onClearHistory
                        ) {
                            Text(
                                text = tr("Clear ({0})", cachedReportsCount),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)
