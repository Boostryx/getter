package com.getter.ui.components

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import android.content.res.Configuration
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.getter.core.BackgroundPermissionsHelper
import com.getter.core.DebridClient
import com.getter.core.DnsProvider
import com.getter.core.DownloadCategory
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadScheduler
import com.getter.core.MdmFileUtils
import com.getter.core.ProxyType
import com.getter.core.UserPreferencesManager
import java.util.Locale
import kotlin.math.roundToInt

private val SPEED_LIMIT_PRESETS_KBPS = listOf(
    0 to "Unlimited",
    1024 to "1 MB/s",
    2048 to "2 MB/s",
    5120 to "5 MB/s",
    10240 to "10 MB/s"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeedLimitControlContent(
    currentLimitKbps: Int,
    onLimitChanged: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            SPEED_LIMIT_PRESETS_KBPS.forEach { (kbps, label) ->
                FilterChip(
                    selected = currentLimitKbps == kbps,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onLimitChanged(kbps)
                    },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Custom Cap",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = MdmFileUtils.formatSpeedLimitKbps(currentLimitKbps),
                style = MaterialTheme.typography.labelLarge,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }

        // Slider range: 0 = Unlimited, 128 KB/s .. 25600 KB/s (25 MB/s) in 128 KB/s steps
        val sliderVal = currentLimitKbps.coerceIn(0, 25600).toFloat()
        Slider(
            value = sliderVal,
            onValueChange = { raw ->
                val snapped = ((raw / 128f).roundToInt() * 128).coerceIn(0, 25600)
                onLimitChanged(snapped)
            },
            valueRange = 0f..25600f
        )
    }
}

@Composable
fun GlobalSpeedLimitDialog(
    currentLimitKbps: Int,
    throttleOnlyOnMetered: Boolean,
    onDismiss: () -> Unit,
    onSave: (limitKbps: Int, meteredOnly: Boolean) -> Unit
) {
    var draftLimit by rememberSaveable { mutableIntStateOf(currentLimitKbps) }
    var draftMeteredOnly by rememberSaveable { mutableStateOf(throttleOnlyOnMetered) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text("Global Speed Limiter")
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Cap combined download bandwidth smoothly without stalling active connections.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                SpeedLimitControlContent(
                    currentLimitKbps = draftLimit,
                    onLimitChanged = { draftLimit = it }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { draftMeteredOnly = !draftMeteredOnly },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mobile / metered data only",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Full speed on Wi-Fi, throttled on cellular",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = draftMeteredOnly,
                        onCheckedChange = { draftMeteredOnly = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(draftLimit, draftMeteredOnly) }) {
                Text("Apply", maxLines = 1, softWrap = false)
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
fun ScheduleStatusBanner(
    statusText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Bedtime,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "Edit",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadSchedulerDialog(
    enabled: Boolean,
    startMinute: Int,
    endMinute: Int,
    onDismiss: () -> Unit,
    onSave: (enabled: Boolean, startMinute: Int, endMinute: Int) -> Unit
) {
    var draftEnabled by rememberSaveable { mutableStateOf(enabled) }
    var draftStart by rememberSaveable { mutableIntStateOf(startMinute) }
    var draftEnd by rememberSaveable { mutableIntStateOf(endMinute) }
    var pickingForStart by remember { mutableStateOf<Boolean?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Bedtime,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text("Overnight Scheduler")
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { draftEnabled = !draftEnabled },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable Night Owl Queue",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Start and pause downloads and torrents on a schedule",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = draftEnabled,
                        onCheckedChange = { draftEnabled = it }
                    )
                }

                ScheduleTimePickerCard(
                    label = "Start queue at",
                    formattedTime = DownloadScheduler.formatMinuteOfDay(draftStart),
                    enabled = draftEnabled,
                    onClick = { pickingForStart = true }
                )

                ScheduleTimePickerCard(
                    label = "Pause queue & sleep at",
                    formattedTime = DownloadScheduler.formatMinuteOfDay(draftEnd),
                    enabled = draftEnabled,
                    onClick = { pickingForStart = false }
                )

                Text(
                    text = "At pause time (or once all tasks complete), active transfers pause cleanly, WakeLocks release, and background service stops so your phone sleeps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(draftEnabled, draftStart, draftEnd) }) {
                Text("Save Schedule", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )

    pickingForStart?.let { isStart ->
        val initialMin = if (isStart) draftStart else draftEnd
        val pickerState = rememberTimePickerState(
            initialHour = (initialMin / 60).coerceIn(0, 23),
            initialMinute = (initialMin % 60).coerceIn(0, 59),
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { pickingForStart = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 420.dp),
            title = {
                Text(if (isStart) "Select Start Time" else "Select Pause Time")
            },
            text = {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    TimePicker(state = pickerState)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val totalMinutes = pickerState.hour * 60 + pickerState.minute
                        if (isStart) {
                            draftStart = totalMinutes
                        } else {
                            draftEnd = totalMinutes
                        }
                        pickingForStart = null
                    }
                ) {
                    Text("Set Time", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pickingForStart = null }) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
            }
        )
    }
}

@Composable
private fun ScheduleTimePickerCard(
    label: String,
    formattedTime: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (enabled) 1f else 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = formattedTime,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchImportDialog(
    defaultThreads: Int,
    initialInput: String = "",
    onDismiss: () -> Unit,
    onConfirmBatch: (
        selectedUrls: List<String>,
        overrideCategory: DownloadCategory?,
        threads: Int,
        startImmediately: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    var rawInput by rememberSaveable(initialInput) { mutableStateOf(initialInput) }
    var selectedCategory by rememberSaveable { mutableStateOf<DownloadCategory?>(null) }
    var threads by rememberSaveable { mutableIntStateOf(defaultThreads.coerceIn(1, 32)) }

    val extractedUrls = remember(rawInput) {
        MdmFileUtils.extractAllHttpUrlsFromText(rawInput)
    }
    val selectionMap = remember { mutableStateMapOf<String, Boolean>() }

    // Default newly discovered URLs to checked
    extractedUrls.forEach { url ->
        if (!selectionMap.containsKey(url)) {
            selectionMap[url] = true
        }
    }

    val chosenUrls = extractedUrls.filter { selectionMap[it] == true }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.PlaylistAdd,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text("Batch Add URLs")
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = rawInput,
                    onValueChange = { rawInput = it },
                    label = { Text("Paste video or file links") },
                    placeholder = { Text("https://example.com/file1.zip\nhttps://example.com/file2.zip") },
                    minLines = 3,
                    maxLines = 5,
                    trailingIcon = {
                        Column {
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val clipText = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                                        ?.getItemAt(0)?.coerceToText(context)?.toString()
                                    if (!clipText.isNullOrBlank()) {
                                        rawInput = if (rawInput.isBlank()) clipText else "$rawInput\n$clipText"
                                    }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Filled.ContentPaste, contentDescription = "Paste", modifier = Modifier.size(17.dp))
                            }
                            if (rawInput.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        rawInput = ""
                                        selectionMap.clear()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Clear", modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (extractedUrls.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val summaryText = "Found ${extractedUrls.size} links (${chosenUrls.size} selected)"
                        Text(
                            text = summaryText,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.align(Alignment.CenterVertically)
                        ) {
                            TextButton(
                                onClick = { extractedUrls.forEach { selectionMap[it] = true } },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("All", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                            TextButton(
                                onClick = { extractedUrls.forEach { selectionMap[it] = false } },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("None", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(vertical = 4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(extractedUrls, key = { it }) { itemUrl ->
                                val isChecked = selectionMap[itemUrl] == true
                                val guessName = itemUrl.substringBefore("?").substringBefore("#")
                                    .substringAfterLast("/").ifBlank { itemUrl }
                                val isDebridSupported = DebridClient.isSupportedDebridHost(itemUrl)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectionMap[itemUrl] = !isChecked }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { selectionMap[itemUrl] = it },
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = guessName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = itemUrl,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isDebridSupported && DebridClient.hasAnyConfiguredKey()) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = "Debrid",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Column {
                        Text(
                            text = "Category Folder",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            FilterChip(
                                selected = selectedCategory == null,
                                onClick = { selectedCategory = null },
                                label = { Text("Auto", maxLines = 1, softWrap = false) }
                            )
                            DownloadCategory.entries.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(cat.displayName, maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Threads per file",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "$threads connections",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = threads.toFloat(),
                            onValueChange = { threads = it.roundToInt() },
                            valueRange = 1f..32f,
                            steps = 30
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Paste direct file links or raw text — HTTP/HTTPS URLs are extracted automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = chosenUrls.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                onClick = {
                    onConfirmBatch(
                        chosenUrls,
                        selectedCategory,
                        threads,
                        true
                    )
                }
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Download (${chosenUrls.size})", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (chosenUrls.isNotEmpty()) {
                    OutlinedButton(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        onClick = {
                            onConfirmBatch(
                                chosenUrls,
                                selectedCategory,
                                threads,
                                false
                            )
                        }
                    ) {
                        Text("Later", maxLines = 1, softWrap = false)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
            }
        }
    )
}

data class GrabbedLinkItem(
    val url: String,
    val title: String,
    val category: DownloadCategory,
    val isMediaStream: Boolean = false,
    val extension: String = ""
)

enum class GrabberFilterType(val label: String) {
    ALL("All"),
    MEDIA("Media"),
    ARCHIVES("Archives"),
    DOCUMENTS("Documents"),
    IMAGES("Images"),
    OTHER("Other")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WebPageGrabberSheet(
    items: List<GrabbedLinkItem>,
    onDismiss: () -> Unit,
    onBatchDownload: (selectedUrls: List<String>) -> Unit
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val listMaxHeight = (configuration.screenHeightDp * if (isLandscape) 0.44f else 0.42f)
        .dp
        .coerceIn(130.dp, 400.dp)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedFilter by remember { mutableStateOf(GrabberFilterType.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    val selectionMap = remember(items) {
        mutableStateMapOf<String, Boolean>().apply {
            items.forEach { this[it.url] = true }
        }
    }

    val filteredItems = remember(items, selectedFilter, searchQuery) {
        items.filter { item ->
            val matchesFilter = when (selectedFilter) {
                GrabberFilterType.ALL -> true
                GrabberFilterType.MEDIA -> item.isMediaStream || item.category == DownloadCategory.VIDEO || item.category == DownloadCategory.MUSIC
                GrabberFilterType.ARCHIVES -> item.category == DownloadCategory.COMPRESSED
                GrabberFilterType.DOCUMENTS -> item.category == DownloadCategory.DOCUMENTS
                GrabberFilterType.IMAGES -> item.extension.lowercase(Locale.ROOT) in setOf("jpg", "jpeg", "png", "webp", "gif", "svg", "bmp", "avif", "ico")
                GrabberFilterType.OTHER -> item.category == DownloadCategory.PROGRAMS || item.category == DownloadCategory.GENERAL
            }
            val matchesSearch = if (searchQuery.isBlank()) true else {
                item.title.contains(searchQuery, ignoreCase = true) || item.url.contains(searchQuery, ignoreCase = true)
            }
            matchesFilter && matchesSearch
        }
    }

    val visibleUrls = remember(filteredItems) { filteredItems.map { it.url } }
    val allVisibleSelected = visibleUrls.isNotEmpty() && visibleUrls.all { selectionMap[it] == true }
    val chosenUrls = items.filter { selectionMap[it.url] == true }.map { it.url }
    val chosenCount = chosenUrls.size

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.TravelExplore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Page Link Grabber",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${items.size} links found on webpage",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Action row: Select All / Deselect All + Selection Count
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        val targetState = !allVisibleSelected
                        visibleUrls.forEach { selectionMap[it] = targetState }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.heightIn(min = 34.dp)
                ) {
                    Icon(
                        imageVector = if (allVisibleSelected) Icons.Default.Deselect else Icons.Default.SelectAll,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (allVisibleSelected) "Deselect All" else "Select All",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = "$chosenCount of ${items.size} selected",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
            }

            // Filter Chips Row
            val mediaCount = remember(items) {
                items.count { it.isMediaStream || it.category == DownloadCategory.VIDEO || it.category == DownloadCategory.MUSIC }
            }
            val archivesCount = remember(items) {
                items.count { it.category == DownloadCategory.COMPRESSED }
            }
            val docsCount = remember(items) {
                items.count { it.category == DownloadCategory.DOCUMENTS }
            }
            val imagesCount = remember(items) {
                items.count { it.extension.lowercase(Locale.ROOT) in setOf("jpg", "jpeg", "png", "webp", "gif", "svg", "bmp", "avif", "ico") }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedFilter == GrabberFilterType.ALL,
                    onClick = { selectedFilter = GrabberFilterType.ALL },
                    label = { Text("All (${items.size})", maxLines = 1) }
                )
                if (mediaCount > 0) {
                    FilterChip(
                        selected = selectedFilter == GrabberFilterType.MEDIA,
                        onClick = { selectedFilter = GrabberFilterType.MEDIA },
                        label = { Text("Media ($mediaCount)", maxLines = 1) }
                    )
                }
                if (archivesCount > 0) {
                    FilterChip(
                        selected = selectedFilter == GrabberFilterType.ARCHIVES,
                        onClick = { selectedFilter = GrabberFilterType.ARCHIVES },
                        label = { Text("Archives ($archivesCount)", maxLines = 1) }
                    )
                }
                if (docsCount > 0) {
                    FilterChip(
                        selected = selectedFilter == GrabberFilterType.DOCUMENTS,
                        onClick = { selectedFilter = GrabberFilterType.DOCUMENTS },
                        label = { Text("Docs ($docsCount)", maxLines = 1) }
                    )
                }
                if (imagesCount > 0) {
                    FilterChip(
                        selected = selectedFilter == GrabberFilterType.IMAGES,
                        onClick = { selectedFilter = GrabberFilterType.IMAGES },
                        label = { Text("Images ($imagesCount)", maxLines = 1) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Items List
            LazyColumn(
                modifier = Modifier
                    .heightIn(min = 120.dp, max = listMaxHeight)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filteredItems, key = { it.url }) { item ->
                    val isChecked = selectionMap[item.url] == true
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isChecked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            }
                        ),
                        border = if (isChecked) {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                        } else null,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectionMap[item.url] = !isChecked }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { selectionMap[item.url] = it },
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))

                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (item.extension.lowercase(Locale.ROOT) in setOf("jpg", "jpeg", "png", "webp", "gif", "svg", "bmp", "avif", "ico")) {
                                        Icons.Default.Image
                                    } else {
                                        categoryIcon(item.category)
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = item.title.ifBlank { item.url },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (item.isMediaStream) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.tertiaryContainer,
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = "STREAM",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = item.url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(top = 8.dp)
            )

            // Bottom Actions: Cancel & Download
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.heightIn(min = 40.dp)
                ) {
                    Text(
                        text = "Cancel",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = {
                        if (chosenUrls.isNotEmpty()) {
                            onBatchDownload(chosenUrls)
                        }
                    },
                    enabled = chosenCount > 0,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.heightIn(min = 40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (chosenCount == 1) "Download 1 link" else "Download ($chosenCount links)",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PowerNetworkSettingsContent(
    globalSpeedLimitKbps: Int,
    throttleOnlyOnMetered: Boolean,
    onOpenSpeedLimitDialog: () -> Unit,
    onThrottleMeteredChange: (Boolean) -> Unit,
    schedulerEnabled: Boolean,
    schedulerStartMinute: Int,
    schedulerEndMinute: Int,
    onSchedulerToggle: (Boolean) -> Unit,
    onOpenSchedulerDialog: () -> Unit,
    dnsProvider: DnsProvider,
    onDnsProviderChange: (DnsProvider) -> Unit,
    proxyType: ProxyType,
    proxyHost: String,
    proxyPort: Int,
    proxyUsername: String,
    proxyPassword: String,
    onSaveProxyConfig: (ProxyType, String, Int, String, String) -> Unit,
    realDebridApiKey: String,
    allDebridApiKey: String,
    onSaveRealDebridKey: (String) -> Unit,
    onSaveAllDebridKey: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Bandwidth & Overnight Scheduler Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Bandwidth & Night Scheduler",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Global Speed Limit",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (globalSpeedLimitKbps <= 0) {
                                "Unlimited bandwidth"
                            } else if (throttleOnlyOnMetered) {
                                "${MdmFileUtils.formatSpeedLimitKbps(globalSpeedLimitKbps)} (Mobile / metered only)"
                            } else {
                                "${MdmFileUtils.formatSpeedLimitKbps(globalSpeedLimitKbps)} (Always active)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    OutlinedButton(
                        onClick = onOpenSpeedLimitDialog,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("Configure", maxLines = 1, softWrap = false)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Throttle only on mobile / metered data",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Download at full speed on Wi-Fi",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = throttleOnlyOnMetered,
                        onCheckedChange = onThrottleMeteredChange
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Overnight Queue (Night Owl)",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = schedulerEnabled,
                            onCheckedChange = onSchedulerToggle
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // One line: the times shrink a little on narrow screens instead of breaking apart
                        SingleLineFitText(
                            text = "${DownloadScheduler.formatMinuteOfDay(schedulerStartMinute)} → ${DownloadScheduler.formatMinuteOfDay(schedulerEndMinute)}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (schedulerEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            minFontSize = 10.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        OutlinedButton(
                            onClick = onOpenSchedulerDialog,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text("Edit Times", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // 2. Encrypted DNS (DoH) & Proxy Card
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
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Encrypted DNS & Proxy",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "DNS-over-HTTPS (DoH)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    DnsProvider.entries.forEach { provider ->
                        FilterChip(
                            selected = dnsProvider == provider,
                            onClick = { onDnsProviderChange(provider) },
                            leadingIcon = if (dnsProvider == provider) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Dns,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            } else null,
                            label = { Text(provider.displayName, maxLines = 1, softWrap = false) }
                        )
                    }
                }
                Text(
                    text = dnsProvider.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                var draftProxyType by remember(proxyType) { mutableStateOf(proxyType) }
                var draftHost by remember(proxyHost) { mutableStateOf(proxyHost) }
                var draftPort by remember(proxyPort) { mutableStateOf(proxyPort.toString()) }
                var draftUser by remember(proxyUsername) { mutableStateOf(proxyUsername) }
                var draftPass by remember(proxyPassword) { mutableStateOf(proxyPassword) }
                var showProxyPass by remember { mutableStateOf(false) }

                Text(
                    text = "Proxy Tunnel",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ProxyType.entries.forEach { type ->
                        FilterChip(
                            selected = draftProxyType == type,
                            onClick = {
                                draftProxyType = type
                                if (type == ProxyType.DIRECT) {
                                    onSaveProxyConfig(ProxyType.DIRECT, draftHost, draftPort.toIntOrNull() ?: 8080, draftUser, draftPass)
                                }
                            },
                            label = { Text(type.displayName, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                AnimatedVisibility(visible = draftProxyType != ProxyType.DIRECT) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = draftHost,
                                onValueChange = { draftHost = it },
                                label = { Text("Proxy Host / IP") },
                                placeholder = { Text("127.0.0.1") },
                                singleLine = true,
                                modifier = Modifier.weight(2f)
                            )
                            OutlinedTextField(
                                value = draftPort,
                                onValueChange = { draftPort = it.filter { ch -> ch.isDigit() }.take(5) },
                                label = { Text("Port") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = draftUser,
                            onValueChange = { draftUser = it },
                            label = { Text("Username (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = draftPass,
                            onValueChange = { draftPass = it },
                            label = { Text("Password (optional)") },
                            singleLine = true,
                            visualTransformation = if (showProxyPass) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showProxyPass = !showProxyPass }) {
                                    Icon(
                                        imageVector = if (showProxyPass) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = "Toggle visibility",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            enabled = draftHost.isNotBlank() && (draftPort.toIntOrNull() in 1..65535),
                            onClick = {
                                onSaveProxyConfig(
                                    draftProxyType,
                                    draftHost.trim(),
                                    (draftPort.toIntOrNull() ?: 8080).coerceIn(1, 65535),
                                    draftUser.trim(),
                                    draftPass
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save ${draftProxyType.displayName} Proxy")
                        }
                    }
                }
            }
        }

        // 3. Debrid Integration Card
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
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Fast Hosters (Debrid)",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Automatically turns supported file-host links (Rapidgator, 1Fichier, Mega, Turbobit, Nitroflare, KatFile) into fast direct downloads using your Debrid account.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(10.dp))

                DebridApiKeyField(
                    label = "Real-Debrid API Token",
                    savedKey = realDebridApiKey,
                    onSaveKey = onSaveRealDebridKey
                )

                Spacer(modifier = Modifier.height(10.dp))

                DebridApiKeyField(
                    label = "AllDebrid API Key",
                    savedKey = allDebridApiKey,
                    onSaveKey = onSaveAllDebridKey
                )
            }
        }
    }
}

@Composable
private fun DebridApiKeyField(
    label: String,
    savedKey: String,
    onSaveKey: (String) -> Unit
) {
    var draftKey by remember(savedKey) { mutableStateOf(savedKey) }
    var visible by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge
            )
            if (savedKey.isNotBlank()) {
                Text(
                    text = "Configured",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = draftKey,
                onValueChange = { draftKey = it },
                placeholder = { Text("Paste API key") },
                leadingIcon = { Icon(Icons.Filled.VpnKey, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    IconButton(onClick = { visible = !visible }) {
                        Icon(
                            imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = "Toggle key",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            if (draftKey.trim() != savedKey) {
                Button(
                    onClick = { onSaveKey(draftKey.trim()) },
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Save", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private val DAILY_MOBILE_CAP_PRESETS_MB = listOf(
    0 to "Off",
    500 to "500 MB",
    1024 to "1 GB",
    2048 to "2 GB",
    5120 to "5 GB",
    10240 to "10 GB"
)

private val TASK_MOBILE_CAP_PRESETS_MB = listOf(
    0 to "Off",
    100 to "100 MB",
    250 to "250 MB",
    500 to "500 MB",
    1024 to "1 GB"
)

@Composable
fun BatteryOptimizationTipBanner(
    onAllow: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Filled.BatteryChargingFull,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Keep downloads running in background",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Text(
                text = "Allow unrestricted background running so Android won't pause your downloads when the screen turns off.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.86f)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Later", maxLines = 1, softWrap = false)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Button(
                    onClick = onAllow,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text("Allow", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
fun BackgroundReliabilitySettingsCard(
    isBatteryUnrestricted: Boolean,
    canScheduleExactAlarms: Boolean,
    autoResumeOnReconnect: Boolean,
    autoRefreshExpiredLinks: Boolean,
    onRequestBatteryExemption: () -> Unit,
    onRequestExactAlarms: () -> Unit,
    onAutoResumeChange: (Boolean) -> Unit,
    onAutoRefreshLinksChange: (Boolean) -> Unit,
    batterySaverEnabled: Boolean = false,
    onBatterySaverChange: (Boolean) -> Unit = {},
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
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Background & Reliability",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Keep downloads uninterrupted when your screen locks or your signal changes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 1. Background Battery Exemption
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Run in Background",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = if (isBatteryUnrestricted) {
                            "Unrestricted · Protected from battery sleep"
                        } else {
                            "Prevent Android from stopping downloads"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                if (isBatteryUnrestricted) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Allowed",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onRequestBatteryExemption,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("Allow", maxLines = 1, softWrap = false)
                    }
                }
            }

            // 2. Exact Alarms (Android 12+ only)
            if (BackgroundPermissionsHelper.requiresExactAlarmPermission()) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Exact Night Schedule",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (canScheduleExactAlarms) {
                                "Allowed · Scheduled downloads start on time"
                            } else {
                                "Let scheduled downloads start right on time"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    if (canScheduleExactAlarms) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Allowed",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = onRequestExactAlarms,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text("Allow", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // 3. Auto-resume on signal drops / switches
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-resume on signal drop",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Quietly wait and resume if Wi-Fi or mobile signal switches",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = autoResumeOnReconnect,
                    onCheckedChange = onAutoResumeChange
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // 4. Auto-refresh expired video/cloud links
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-refresh expired links",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Renew expired links automatically without losing progress",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = autoRefreshExpiredLinks,
                    onCheckedChange = onAutoRefreshLinksChange
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // 5. Battery Saver Mode
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Battery Saver Mode",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Saves battery by downloading fewer items at once and reducing background activity",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = batterySaverEnabled,
                    onCheckedChange = onBatterySaverChange
                )
            }
        }
    }
}

@Composable
fun DataSaverSettingsCard(
    wifiOnlyDownloads: Boolean,
    pauseOnMeteredData: Boolean,
    dailyCellularCapMb: Int,
    dailyCellularUsedBytes: Long,
    perTaskCellularCapMb: Int,
    freeNightDataEnabled: Boolean,
    freeNightStartMinute: Int,
    freeNightEndMinute: Int,
    onWifiOnlyChange: (Boolean) -> Unit,
    onPauseOnMeteredChange: (Boolean) -> Unit,
    onDailyCapChange: (Int) -> Unit,
    onResetDailyUsage: () -> Unit,
    onPerTaskCapChange: (Int) -> Unit,
    onFreeNightToggle: (Boolean) -> Unit,
    onOpenFreeNightDialog: () -> Unit,
    onTurnOffAllLimits: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val anyLimitEnabled = wifiOnlyDownloads ||
        pauseOnMeteredData ||
        dailyCellularCapMb > 0 ||
        perTaskCellularCapMb > 0

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DataSaverOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Mobile Data Saver",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (anyLimitEnabled) {
                    TextButton(onClick = onTurnOffAllLimits) {
                        Text("Turn Off All", maxLines = 1, softWrap = false)
                    }
                } else {
                    Text(
                        text = "All off",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Optional limits for capped mobile plans. Leave off if you have unlimited data.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))

            // 1. Wi-Fi Only
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Wi-Fi Only",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Pause on mobile data and resume automatically on Wi-Fi",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = wifiOnlyDownloads,
                    onCheckedChange = onWifiOnlyChange
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // 2. Pause on Metered Networks / Hotspots
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pause on Metered Hotspots",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Also pause on metered Wi-Fi or tethered hotspots",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = pauseOnMeteredData,
                    onCheckedChange = onPauseOnMeteredChange
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // 3. Daily Mobile Data Limit
            Text(
                text = "Daily Mobile Data Limit",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = "Pause mobile downloads once today's mobile usage reaches this cap",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                DAILY_MOBILE_CAP_PRESETS_MB.forEach { (capMb, label) ->
                    FilterChip(
                        selected = dailyCellularCapMb == capMb,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDailyCapChange(capMb)
                        },
                        label = {
                            Text(
                                text = label,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }
            }

            if (dailyCellularCapMb > 0 || dailyCellularUsedBytes > 0L) {
                Spacer(modifier = Modifier.height(8.dp))
                val capBytes = dailyCellularCapMb.toLong() * 1024L * 1024L
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val usageText = if (dailyCellularCapMb > 0) {
                        "Used today: ${MdmFileUtils.formatByteCount(dailyCellularUsedBytes)} / ${MdmFileUtils.formatByteCount(capBytes)}"
                    } else {
                        "Mobile data used today: ${MdmFileUtils.formatByteCount(dailyCellularUsedBytes)}"
                    }
                    Text(
                        text = usageText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (dailyCellularUsedBytes > 0L) {
                        TextButton(onClick = onResetDailyUsage) {
                            Text("Reset", maxLines = 1, softWrap = false)
                        }
                    }
                }
                if (dailyCellularCapMb > 0 && capBytes > 0L) {
                    val fraction = (dailyCellularUsedBytes.toFloat() / capBytes.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // 4. Per-File Mobile Size Cap
            Text(
                text = "Max File Size on Mobile",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = "Larger files automatically wait for Wi-Fi",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                TASK_MOBILE_CAP_PRESETS_MB.forEach { (capMb, label) ->
                    FilterChip(
                        selected = perTaskCellularCapMb == capMb,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPerTaskCapChange(capMb)
                        },
                        label = {
                            Text(
                                text = label,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // 5. Free Night Data Window
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Free Night Data",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = if (freeNightDataEnabled) {
                            "Limits ignored ${DownloadScheduler.formatMinuteOfDay(freeNightStartMinute)} → ${DownloadScheduler.formatMinuteOfDay(freeNightEndMinute)}"
                        } else {
                            "Ignore mobile limits during free night hours"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = freeNightDataEnabled,
                    onCheckedChange = onFreeNightToggle
                )
            }

            AnimatedVisibility(visible = freeNightDataEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bedtime,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        SingleLineFitText(
                            text = "${DownloadScheduler.formatMinuteOfDay(freeNightStartMinute)} → ${DownloadScheduler.formatMinuteOfDay(freeNightEndMinute)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            minFontSize = 10.sp
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenFreeNightDialog,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text("Edit Hours", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreeNightDataDialog(
    enabled: Boolean,
    startMinute: Int,
    endMinute: Int,
    canScheduleExactAlarms: Boolean,
    onRequestExactAlarms: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (enabled: Boolean, startMinute: Int, endMinute: Int) -> Unit
) {
    var draftEnabled by rememberSaveable { mutableStateOf(enabled) }
    var editingStart by rememberSaveable { mutableStateOf(true) }

    val startPickerState = rememberTimePickerState(
        initialHour = (startMinute / 60).coerceIn(0, 23),
        initialMinute = (startMinute % 60).coerceIn(0, 59),
        is24Hour = false
    )
    val endPickerState = rememberTimePickerState(
        initialHour = (endMinute / 60).coerceIn(0, 23),
        initialMinute = (endMinute % 60).coerceIn(0, 59),
        is24Hour = false
    )

    val currentStartMin = startPickerState.hour * 60 + startPickerState.minute
    val currentEndMin = endPickerState.hour * 60 + endPickerState.minute

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Bedtime,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text("Free Night Data")
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Mobile data caps and Wi-Fi Only pauses are automatically lifted during these hours, then re-enabled when the window ends.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { draftEnabled = !draftEnabled },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Enable Free Night Data",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Switch(
                        checked = draftEnabled,
                        onCheckedChange = { draftEnabled = it }
                    )
                }

                if (BackgroundPermissionsHelper.requiresExactAlarmPermission() && !canScheduleExactAlarms) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Allow exact alarms for exact start time",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            TextButton(onClick = onRequestExactAlarms) {
                                Text("Allow", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = editingStart,
                        onClick = { editingStart = true },
                        label = {
                            Text(
                                text = "Start · ${DownloadScheduler.formatMinuteOfDay(currentStartMin)}",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                    FilterChip(
                        selected = !editingStart,
                        onClick = { editingStart = false },
                        label = {
                            Text(
                                text = "End · ${DownloadScheduler.formatMinuteOfDay(currentEndMin)}",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (editingStart) {
                        TimePicker(state = startPickerState)
                    } else {
                        TimePicker(state = endPickerState)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(draftEnabled, currentStartMin, currentEndMin) }) {
                Text("Save", maxLines = 1, softWrap = false)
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
fun BandwidthPrioritySettingsCard(
    enabled: Boolean,
    isDataUnrestricted: Boolean,
    isBatteryUnrestricted: Boolean,
    onToggle: (Boolean) -> Unit,
    onRequestUnrestrictedData: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onMarkDataGranted: () -> Unit = {},
    onMarkBatteryGranted: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (enabled) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        border = BorderStroke(
            1.dp,
            if (enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "Bandwidth Priority Mode",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (enabled) "Top download speed priority active" else "Default (balanced)",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Gives Getter top network priority when other apps are running. Uses more parallel connections and larger buffers for faster downloads.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            AnimatedVisibility(visible = enabled) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )

                    // 1. Unrestricted Data Status
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Unrestricted Data Access",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (isDataUnrestricted) "Granted · Exempt from Data Saver limits"
                                    else "Restricted · Allow background downloads at full speed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isDataUnrestricted) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.error
                                )
                            }
                            if (isDataUnrestricted) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (!isDataUnrestricted) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = onRequestUnrestrictedData,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 34.dp)
                                ) {
                                    Text(
                                        text = "Grant",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = onMarkDataGranted,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 34.dp)
                                ) {
                                    Text(
                                        text = "I've allowed it",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // 2. Battery Exemption Status
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Background Power & Network",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (isBatteryUnrestricted) "Allowed · Wi-Fi and mobile data stay at full speed"
                                    else "Restricted · Android may slow down background downloads",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isBatteryUnrestricted) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.error
                                )
                            }
                            if (isBatteryUnrestricted) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (!isBatteryUnrestricted) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = onRequestBatteryExemption,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 34.dp)
                                ) {
                                    Text(
                                        text = "Grant",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = onMarkBatteryGranted,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 34.dp)
                                ) {
                                    Text(
                                        text = "I've allowed it",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // 3. Multi-Stream Turbo Indicator
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Speed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Turbo Active: up to 24 parallel connections for maximum speed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BandwidthPriorityPermissionDialog(
    isDataUnrestricted: Boolean,
    isBatteryUnrestricted: Boolean,
    onRequestUnrestrictedData: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onMarkDataGranted: () -> Unit = {},
    onMarkBatteryGranted: () -> Unit = {},
    onConfirmEnable: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 500.dp),
        icon = {
            Icon(
                imageVector = Icons.Filled.Bolt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = "Prioritize Download Speed",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "To let Getter download at full speed while you use other apps, Android needs permission to keep background data and power active.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Row 1: Unrestricted Data
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Unrestricted Data Access",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (isDataUnrestricted) "✓ Already allowed"
                                else "Lets background downloads run at full network speed",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isDataUnrestricted) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!isDataUnrestricted) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = onRequestUnrestrictedData,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 34.dp)
                                ) {
                                    Text(
                                        text = "Grant",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = onMarkDataGranted,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 34.dp)
                                ) {
                                    Text(
                                        text = "I've allowed it",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Row 2: Battery Optimization
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Battery Optimization",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (isBatteryUnrestricted) "✓ Already allowed"
                                else "Keeps Wi-Fi and mobile data running at full speed in the background",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isBatteryUnrestricted) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!isBatteryUnrestricted) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = onRequestBatteryExemption,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 34.dp)
                                ) {
                                    Text(
                                        text = "Grant",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = onMarkBatteryGranted,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 34.dp)
                                ) {
                                    Text(
                                        text = "I've allowed it",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirmEnable) {
                Text(
                    text = if (isDataUnrestricted && isBatteryUnrestricted) "Done" else "I've Allowed / Enable",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Cancel",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    )
}

@Composable
fun FirstInstallBackgroundPermissionDialog(
    isBatteryUnrestricted: Boolean,
    isDataUnrestricted: Boolean,
    areNotificationsEnabled: Boolean,
    onRequestBatteryExemption: () -> Unit,
    onRequestUnrestrictedData: () -> Unit,
    onRequestNotifications: () -> Unit,
    onMarkBatteryGranted: () -> Unit,
    onDismiss: () -> Unit
) {
    val allGranted = isBatteryUnrestricted && isDataUnrestricted && areNotificationsEnabled
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 500.dp),
        icon = {
            Icon(
                imageVector = Icons.Filled.BatteryChargingFull,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = "Keep Downloads Running",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "To finish downloads and torrents reliably when your screen is off, allow Getter to run in the background without battery restrictions.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Unrestricted Battery Usage",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (isBatteryUnrestricted) "✓ Allowed"
                                else "Prevents Android from pausing active downloads",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isBatteryUnrestricted) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!isBatteryUnrestricted) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = onRequestBatteryExemption,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 34.dp)
                                ) {
                                    Text(
                                        text = "Allow",
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = onMarkBatteryGranted,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 34.dp)
                                ) {
                                    Text(
                                        text = "Already allowed",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                if (!isDataUnrestricted) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Unrestricted Background Data",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Lets downloads continue while Data Saver is on",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = onRequestUnrestrictedData,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 34.dp)
                            ) {
                                Text("Allow", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                if (!areNotificationsEnabled) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Download Notifications",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Required for background download status & alerts",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = onRequestNotifications,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 34.dp)
                            ) {
                                Text("Allow", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        allGranted -> onDismiss()
                        !isBatteryUnrestricted -> onRequestBatteryExemption()
                        !isDataUnrestricted -> onRequestUnrestrictedData()
                        else -> onRequestNotifications()
                    }
                }
            ) {
                Text(
                    text = if (allGranted) "Done" else "Allow Now",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            if (!allGranted) {
                TextButton(onClick = onDismiss) {
                    Text(
                        text = "Not Now",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    )
}
