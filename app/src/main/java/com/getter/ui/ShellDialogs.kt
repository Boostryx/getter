package com.getter.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.BackgroundPermissionsHelper
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadScheduler
import com.getter.core.DownloadStatus
import com.getter.core.DownloadTask
import com.getter.core.MdmFileUtils
import com.getter.core.UserPreferencesManager
import com.getter.core.cancelDirectStreamPrep
import com.getter.core.onNetworkOrPolicyChanged
import com.getter.core.refreshDynamicRateLimits
import com.getter.core.refreshSchedulerState
import com.getter.core.tr
import com.getter.torrent.TorrentEngineManager
import com.getter.torrent.cancelStreamBuffering
import com.getter.torrent.forceLaunchBufferedStream
import com.getter.ui.browser.BrowserDownload
import com.getter.ui.components.DirectStreamPrepDialog
import com.getter.ui.components.DownloadSchedulerDialog
import com.getter.ui.components.FreeNightDataDialog
import com.getter.ui.components.GlobalSpeedLimitDialog
import com.getter.ui.components.MediaFinderSheet
import com.getter.ui.components.TorrentStreamBufferingDialog
import com.getter.ui.components.videoAddedText

@Composable
internal fun SpeedLimitSettingDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val globalSpeedLimitKbps by UserPreferencesManager.globalSpeedLimitKbps.collectAsStateWithLifecycle()
    val throttleOnlyOnMetered by UserPreferencesManager.throttleOnlyOnMetered.collectAsStateWithLifecycle()

    GlobalSpeedLimitDialog(
        currentLimitKbps = globalSpeedLimitKbps,
        throttleOnlyOnMetered = throttleOnlyOnMetered,
        onDismiss = onDismiss,
        onSave = { limitKbps, meteredOnly ->
            UserPreferencesManager.setGlobalSpeedLimitKbps(limitKbps)
            UserPreferencesManager.setThrottleOnlyOnMetered(meteredOnly)
            DownloadManagerCore.refreshDynamicRateLimits()
            onDismiss()
            Toast.makeText(
                context,
                if (limitKbps <= 0) tr("Speed limit disabled") else tr("Limit set to {0}", MdmFileUtils.formatSpeedLimitKbps(limitKbps)),
                Toast.LENGTH_SHORT
            ).show()
        }
    )
}

@Composable
internal fun SchedulerSettingDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val schedulerEnabled by UserPreferencesManager.schedulerEnabled.collectAsStateWithLifecycle()
    val schedulerStartMinute by UserPreferencesManager.schedulerStartMinute.collectAsStateWithLifecycle()
    val schedulerEndMinute by UserPreferencesManager.schedulerEndMinute.collectAsStateWithLifecycle()

    DownloadSchedulerDialog(
        enabled = schedulerEnabled,
        startMinute = schedulerStartMinute,
        endMinute = schedulerEndMinute,
        onDismiss = onDismiss,
        onSave = { enabled, startMin, endMin ->
            UserPreferencesManager.setSchedulerConfig(enabled, startMin, endMin)
            DownloadScheduler.syncScheduleAlarms(context)
            DownloadManagerCore.refreshSchedulerState()
            onDismiss()
            Toast.makeText(
                context,
                if (enabled) tr("Overnight scheduler armed") else tr("Overnight scheduler paused"),
                Toast.LENGTH_SHORT
            ).show()
        }
    )
}

@Composable
internal fun FreeNightSettingDialog(canScheduleExactAlarms: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val freeNightDataEnabled by UserPreferencesManager.freeNightDataEnabled.collectAsStateWithLifecycle()
    val freeNightStartMinute by UserPreferencesManager.freeNightStartMinute.collectAsStateWithLifecycle()
    val freeNightEndMinute by UserPreferencesManager.freeNightEndMinute.collectAsStateWithLifecycle()

    FreeNightDataDialog(
        enabled = freeNightDataEnabled,
        startMinute = freeNightStartMinute,
        endMinute = freeNightEndMinute,
        canScheduleExactAlarms = canScheduleExactAlarms,
        onRequestExactAlarms = {
            BackgroundPermissionsHelper.openExactAlarmSettings(context)
        },
        onDismiss = onDismiss,
        onSave = { enabled, startMin, endMin ->
            UserPreferencesManager.setFreeNightDataConfig(enabled, startMin, endMin)
            DownloadScheduler.syncScheduleAlarms(context)
            DownloadManagerCore.onNetworkOrPolicyChanged()
            onDismiss()
            Toast.makeText(
                context,
                if (enabled) tr("Free Night Data hours saved") else tr("Free Night Data turned off"),
                Toast.LENGTH_SHORT
            ).show()
        }
    )
}

/** Asked when the user taps Cancel on a download notification. */
@Composable
internal fun CancelDownloadsDialog(
    request: NotificationCancelRequest,
    downloads: List<DownloadTask>,
    onDismiss: () -> Unit
) {
    val targets = downloads.filter { it.id in request.taskIds && it.status != DownloadStatus.COMPLETED }
    if (targets.isEmpty()) {
        LaunchedEffect(request) { onDismiss() }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            modifier = Modifier.widthIn(max = 520.dp),
            icon = {
                Icon(
                    imageVector = Icons.Filled.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    text = if (targets.size == 1) tr("Cancel this download?") else tr("Cancel {0} downloads?", targets.size)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (targets.size == 1) {
                            tr("This removes the download and permanently deletes the data downloaded so far. Torrents are not affected.")
                        } else {
                            tr("This removes these downloads and permanently deletes the data downloaded so far. Torrents are not affected.")
                        }
                    )
                    targets.take(4).forEach { task ->
                        Text(
                            text = "• ${task.title}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (targets.size > 4) {
                        Text(
                            text = tr("+ {0} more", targets.size - 4),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDismiss()
                        targets.forEach { DownloadManagerCore.cancelDownload(it.id) }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(tr("Delete"), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = onDismiss) {
                    Text(tr("Keep"), maxLines = 1, softWrap = false)
                }
            }
        )
    }
}

@Composable
internal fun DeleteAllDownloadsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 520.dp),
        icon = {
            Icon(
                imageVector = Icons.Filled.DeleteSweep,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(text = tr("Delete All Downloads?"))
        },
        text = {
            Text(
                text = tr("This will cancel any ongoing downloads and permanently delete all downloaded files from storage and the list.")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    DownloadManagerCore.deleteAllDownloads(deleteFilesFromStorage = true)
                    Toast.makeText(
                        context,
                        tr("All downloads and files deleted"),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(tr("Delete All"), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss
            ) {
                Text(tr("Cancel"), maxLines = 1, softWrap = false)
            }
        }
    )
}

/** Shown while a torrent video loads enough to start playing. */
@Composable
internal fun TorrentStreamBufferingWindow() {
    val torrentStreamBuffering by TorrentEngineManager.streamBufferingState.collectAsState()
    torrentStreamBuffering?.let { bufferingState ->
        TorrentStreamBufferingDialog(
            state = bufferingState,
            onOpenAnyway = { TorrentEngineManager.forceLaunchBufferedStream() },
            onCancel = { TorrentEngineManager.cancelStreamBuffering() }
        )
    }
}

/** Shown while a download is prepared for playing before it is finished. */
@Composable
internal fun DirectStreamPrepWindow() {
    val directStreamPrep by DownloadManagerCore.directStreamPrepState.collectAsState()
    directStreamPrep?.let { prepState ->
        DirectStreamPrepDialog(
            state = prepState,
            onCancel = { DownloadManagerCore.cancelDirectStreamPrep() }
        )
    }
}

/** Looks for videos behind a link in the browser, with the sign-in of its tab. */
@Composable
internal fun BrowserLinkVideoSheet(link: BrowserDownload, onDismiss: () -> Unit, onOpenPage: (String) -> Unit) {
    val context = LocalContext.current
    MediaFinderSheet(
        pageUrl = link.url,
        pageTitle = "",
        sniffed = { emptyList() },
        cookies = link.cookies.ifBlank { null },
        userAgent = link.userAgent.ifBlank { null },
        onDismiss = onDismiss,
        onQueued = { title, startNow ->
            onDismiss()
            Toast.makeText(context, videoAddedText(title, startNow), Toast.LENGTH_SHORT).show()
        },
        isIncognito = link.isIncognito,
        inBrowser = false,
        onOpenPage = {
            onDismiss()
            onOpenPage(it)
        }
    )
}
