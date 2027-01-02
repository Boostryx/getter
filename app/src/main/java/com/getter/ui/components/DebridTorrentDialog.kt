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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.DownloadManagerCore
import com.getter.core.DownloadProblem
import com.getter.core.MdmFileUtils
import com.getter.core.UserPreferencesManager
import com.getter.core.debrid.DebridBusy
import com.getter.core.debrid.DebridFile
import com.getter.core.debrid.DebridService
import com.getter.core.debrid.DebridTorrent
import com.getter.core.debrid.DebridTorrentId
import com.getter.core.debrid.DebridTorrents
import com.getter.core.enqueueDebridFiles
import com.getter.core.enqueueDebridTorrent
import com.getter.core.takeBackDebridTorrent
import com.getter.core.tr
import com.getter.core.trDynamic
import com.getter.torrent.TorrentFileHelper
import com.getter.torrent.TorrentMetadataPreview
import com.getter.torrent.magnetForOthers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A torrent that [service] should load. */
data class DebridRequest(val service: DebridService, val magnet: String)

/** The services people have a key for. */
@Composable
internal fun rememberDebridServices(): List<DebridService> {
    val realDebridKey by UserPreferencesManager.realDebridApiKey.collectAsStateWithLifecycle()
    val allDebridKey by UserPreferencesManager.allDebridApiKey.collectAsStateWithLifecycle()
    return buildList {
        if (realDebridKey.isNotBlank()) add(DebridService.REAL_DEBRID)
        if (allDebridKey.isNotBlank()) add(DebridService.ALL_DEBRID)
    }
}

/** Offers the services people have a key for. Shows nothing without one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DebridOffer(magnet: String?, onPick: (DebridRequest) -> Unit, modifier: Modifier = Modifier) {
    val services = rememberDebridServices()
    if (magnet == null || services.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                Text(tr("Use your debrid account"), style = MaterialTheme.typography.titleSmall)
            }
            Text(
                tr("The service loads the torrent, and you get its files as normal downloads."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (service in services) {
                    OutlinedButton(onClick = { onPick(DebridRequest(service, magnet)) }) { Text(service.label, maxLines = 1) }
                }
            }
        }
    }
}

/** The same for a torrent whose files are known. */
@Composable
internal fun DebridOffer(preview: TorrentMetadataPreview, onPick: (DebridRequest) -> Unit) {
    var magnet by remember(preview) { mutableStateOf<String?>(null) }
    LaunchedEffect(preview) { magnet = withContext(Dispatchers.IO) { magnetForOthers(preview) } }
    DebridOffer(magnet, onPick)
}

private sealed interface DebridStep {
    data object Asking : DebridStep
    data class Pick(val id: String, val name: String, val files: List<DebridFile>, val isReady: Boolean, val missing: Int = 0) : DebridStep
    data class NotThere(val id: String, val name: String) : DebridStep
    data class Failed(val message: String) : DebridStep
}

/** Hands a torrent to a debrid service, and lets people pick its files. [onAdded] is called once there are downloads. */
@Composable
fun DebridTorrentDialog(request: DebridRequest, onDismiss: () -> Unit, onAdded: () -> Unit) {
    val service = request.service
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember(request) { mutableStateOf<DebridStep>(DebridStep.Asking) }
    var attempt by remember(request) { mutableIntStateOf(0) }
    // Set while the torrent is only at the service because this window asked for its files.
    var addedHere by remember(request) { mutableStateOf<String?>(null) }
    var isSending by remember(request) { mutableStateOf(false) }
    val linkName = remember(request) { TorrentFileHelper.extractDisplayNameFromMagnet(request.magnet) }

    LaunchedEffect(request, attempt) {
        step = DebridStep.Asking
        step = askService(request, linkName, onAdded = { addedHere = if (it.isNew) it.id else null })
    }

    fun close() {
        // Without picked files it would only take up a place in the account.
        addedHere?.let { DownloadManagerCore.takeBackDebridTorrent(service, it) }
        onDismiss()
    }

    val picking = step as? DebridStep.Pick
    var picked by remember(picking) { mutableStateOf(picking?.files.orEmpty().map { it.id }.toSet()) }

    fun download(pick: DebridStep.Pick) {
        if (pick.isReady) {
            DownloadManagerCore.enqueueDebridFiles(context, service, request.magnet, pick.name, pick.files.filter { it.id in picked })
            onAdded()
            return
        }
        isSending = true
        scope.launch {
            try {
                DebridTorrents.of(service).pick(pick.id, picked)
                addedHere = null
                DownloadManagerCore.enqueueDebridTorrent(context, service, pick.id, request.magnet, pick.name)
                onAdded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                step = DebridStep.Failed(problemText(e))
            } finally {
                isSending = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 560.dp),
        icon = { Icon(Icons.Filled.Bolt, contentDescription = null) },
        title = { Text(service.label) },
        text = {
            when (val now = step) {
                DebridStep.Asking -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                    Text(tr("Asking for the files of this torrent…"), style = MaterialTheme.typography.bodyMedium)
                }
                is DebridStep.Pick -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (now.missing > 0) MissingFiles(service, now.missing, onRetry = { attempt++ })
                    DebridFileList(now.name, now.files, picked, onPicked = { picked = it })
                }
                is DebridStep.NotThere -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(now.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        tr("{0} has to load this torrent first. That can take minutes or hours. Getter waits for it and then downloads the files.", service.label),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                is DebridStep.Failed -> Text(trDynamic(now.message), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.verticalScroll(rememberScrollState()))
            }
        },
        confirmButton = {
            when (val now = step) {
                DebridStep.Asking -> Unit
                is DebridStep.Pick -> Button(onClick = { download(now) }, enabled = picked.isNotEmpty() && !isSending) { Text(tr("Download"), maxLines = 1) }
                is DebridStep.NotThere -> Button(onClick = {
                    DownloadManagerCore.enqueueDebridTorrent(context, service, now.id, request.magnet, now.name)
                    onAdded()
                }) { Text(tr("Wait for it"), maxLines = 1) }
                is DebridStep.Failed -> Button(onClick = { attempt++ }) { Text(tr("Retry"), maxLines = 1) }
            }
        },
        dismissButton = { TextButton(onClick = ::close) { Text(tr("Cancel"), maxLines = 1) } }
    )
}

@Composable
private fun MissingFiles(service: DebridService, count: Int, onRetry: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            tr("Files of this torrent that {0} gives no link for: {1}", service.label, count),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onRetry) { Text(tr("Retry"), maxLines = 1) }
    }
}

@Composable
private fun DebridFileList(name: String, files: List<DebridFile>, picked: Set<Int>, onPicked: (Set<Int>) -> Unit) {
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.5f).dp
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            val size = files.filter { it.id in picked && it.size > 0 }.sumOf { it.size }
            Text(
                tr("Files ({0}/{1})", picked.size, files.size) + if (size > 0) " · " + MdmFileUtils.formatByteCount(size) else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (files.size > 1) {
                TextButton(onClick = { onPicked(files.map { it.id }.toSet()) }) { Text(tr("All")) }
                TextButton(onClick = { onPicked(emptySet()) }) { Text(tr("None")) }
            }
        }
        LazyColumn(Modifier.heightIn(max = maxHeight)) {
            items(files, key = { it.id }) { file ->
                val isPicked = file.id in picked
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .clickable { onPicked(if (isPicked) picked - file.id else picked + file.id) }
                        .padding(vertical = 6.dp)
                ) {
                    Checkbox(checked = isPicked, onCheckedChange = null)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val about = listOfNotNull(
                            file.size.takeIf { it > 0 }?.let { MdmFileUtils.formatByteCount(it) }, file.folder.takeIf { it.isNotBlank() && it != name }
                        )
                        if (about.isNotEmpty()) Text(
                            about.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** Asks until the files are known or it is clear that the service has to load the torrent first. */
private suspend fun askService(request: DebridRequest, linkName: String, onAdded: (DebridTorrentId) -> Unit): DebridStep = try {
    val torrents = DebridTorrents.of(request.service)
    val torrent = torrents.add(request.magnet)
    onAdded(torrent)
    var step: DebridStep? = null
    while (step == null) {
        when (val now = torrents.look(torrent.id)) {
            is DebridTorrent.NeedsFiles -> step = DebridStep.Pick(torrent.id, now.name.ifBlank { linkName }, now.files, isReady = false)
            is DebridTorrent.Ready -> step = DebridStep.Pick(torrent.id, now.name.ifBlank { linkName }, now.files, isReady = true, missing = now.missing)
            // Real-Debrid is still looking for the list of files.
            is DebridTorrent.Loading -> if (now.percent == null) delay(1_500) else step = DebridStep.NotThere(torrent.id, now.name.ifBlank { linkName })
        }
    }
    step
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    DebridStep.Failed(problemText(e))
}

private fun problemText(e: Exception): String = if (e is DebridBusy) e.message.orEmpty() else DownloadProblem.reasonOf(e)
