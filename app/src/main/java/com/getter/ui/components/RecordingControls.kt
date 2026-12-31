package com.getter.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadStatus
import com.getter.core.DownloadTask
import com.getter.core.MdmFileUtils
import com.getter.core.cleanMediaTitle
import com.getter.core.isLiveSource
import com.getter.core.stopRecording
import com.getter.core.tr
import com.getter.media.MediaFormat
import com.getter.media.MediaItem
import com.getter.media.MediaPreferences
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Whether [item] records a live stream and isn't finished. */
@Composable
internal fun rememberIsRecording(item: DownloadTask): Boolean {
    val isLive = remember(item.extractorSourceUrl) { isLiveSource(item.extractorSourceUrl) }
    return isLive && item.status != DownloadStatus.COMPLETED
}

/** Whether there is something to save, and saving hasn't begun. */
internal fun canSaveRecording(item: DownloadTask): Boolean = item.downloadedBytes > 0L &&
    item.status != DownloadStatus.MERGING && item.status != DownloadStatus.QUEUED &&
    item.errorMessage?.startsWith("Saving") != true

/** Ends the recording [item] and saves it. */
@Composable
internal fun SaveRecordingButton(item: DownloadTask, modifier: Modifier = Modifier) {
    FilledTonalButton(
        onClick = { DownloadManagerCore.stopRecording(item.id) },
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        modifier = modifier
    ) {
        Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            if (item.status == DownloadStatus.DOWNLOADING) tr("Stop and save") else tr("Save recording"),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Says that a video is live, and lets people choose how big its recording may get. */
@Composable
internal fun LiveOptions() {
    var limit by remember { mutableIntStateOf(MediaPreferences.recordLimitGb) }
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        Icon(Icons.Filled.FiberManualRecord, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
        Text(tr("This is live. Getter records it from now on, until it ends or you tap Stop."), style = MaterialTheme.typography.bodyMedium)
    }
    OutlinedButton(onClick = { isOpen = true }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.SdStorage, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (limit > 0) tr("Stop at {0} GB", limit) else tr("No size limit"), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (isOpen) {
        AlertDialog(
            onDismissRequest = { isOpen = false },
            title = { Text(tr("Size limit")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        tr("The recording is saved when it gets this big. It also stops before your storage is full."),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    for (choice in LIMITS_GB) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(selected = choice == limit, role = Role.RadioButton) {
                                    limit = choice
                                    MediaPreferences.recordLimitGb = choice
                                    isOpen = false
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            RadioButton(selected = choice == limit, onClick = null)
                            Spacer(Modifier.width(10.dp))
                            Text(if (choice > 0) "$choice GB" else tr("No size limit"), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { isOpen = false }) { Text(tr("Close")) } }
        )
    }
}

private val LIMITS_GB = listOf(1, 2, 5, 10, 20, 0)

/** How much a recording in this quality needs. */
internal fun sizePerHour(format: MediaFormat): String? {
    if (format.bitrateKbps <= 0) return null
    return tr("≈ {0} per hour", MdmFileUtils.formatByteCount((format.bitrateKbps * 125 * 3600).toLong()))
}

private val dateInName = Regex("""\d{4}-\d{2}-\d{2}""")

/** The name a video gets. The same live stream is often recorded more than once, so those have the time in it. */
internal fun fileTitleOf(item: MediaItem, now: LocalDateTime = LocalDateTime.now()): String {
    val title = cleanMediaTitle(item.title)
    if (!item.isLive || dateInName.containsMatchIn(title)) return title
    return title + now.format(DateTimeFormatter.ofPattern(" yyyy-MM-dd HH.mm", Locale.ROOT))
}
