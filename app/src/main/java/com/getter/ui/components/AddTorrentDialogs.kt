package com.getter.ui.components

import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.getter.core.MdmFileUtils
import com.getter.core.SystemFileIntegration
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.core.trDynamic
import com.getter.torrent.TorrentFileHelper
import com.getter.torrent.TorrentMetadataPreview
import com.getter.torrent.TorrentParseState
import kotlinx.coroutines.launch

@Composable
fun AddTorrentSourceDialog(
    onDismiss: () -> Unit,
    onParseMagnet: (String) -> Unit,
    onPickTorrentFile: () -> Unit
) {
    val context = LocalContext.current
    var magnetInput by rememberSaveable { mutableStateOf("") }

    val extractedMagnet = remember(magnetInput) {
        TorrentFileHelper.extractMagnetFromText(magnetInput) ?: magnetInput.trim()
    }
    val isValidSource = TorrentFileHelper.isMagnetUri(extractedMagnet) ||
        TorrentFileHelper.isTorrentUrl(extractedMagnet)

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 500.dp),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Hub,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(tr("Add Torrent"), style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = magnetInput,
                    onValueChange = { magnetInput = it },
                    label = { Text(tr("Magnet Link or .torrent URL")) },
                    placeholder = { Text("magnet:?xt=urn:btih:…") },
                    singleLine = true,
                    // A keyboard that corrects words would change the address.
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                val txt = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                if (!txt.isNullOrBlank()) {
                                    magnetInput = TorrentFileHelper.extractMagnetFromText(txt) ?: txt
                                }
                            }
                        ) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = tr("Paste"))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onPickTorrentFile()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Browse .torrent File"), maxLines = 1)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onParseMagnet(extractedMagnet) },
                enabled = isValidSource
            ) {
                Text(tr("Inspect Metadata"), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel"), maxLines = 1, softWrap = false)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddTorrentPreFlightDialog(
    parseState: TorrentParseState,
    onDismiss: () -> Unit,
    onAddMagnetWithoutWaiting: (String) -> Unit,
    onRetryMetadata: ((String) -> Unit)? = null,
    onUseDebrid: (DebridRequest) -> Unit,
    onConfirmStart: (
        preview: TorrentMetadataPreview,
        selectedFileIndices: Set<Int>?,
        saveDir: String?,
        destinationTreeUri: String?,
        sequential: Boolean,
        startImmediately: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp >= 600
    val dialogListMaxHeight = if (isLandscape) {
        (configuration.screenHeightDp * 0.42f).dp.coerceIn(140.dp, 360.dp)
    } else {
        440.dp
    }

    val defaultDir by UserPreferencesManager.downloadDirectory.collectAsState()
    val defaultTreeUri by UserPreferencesManager.downloadDirectoryTreeUri.collectAsState()
    val defaultSequential by UserPreferencesManager.torrentDefaultSequential.collectAsState()

    var customDir by rememberSaveable { mutableStateOf<String?>(null) }
    var customTreeUri by rememberSaveable { mutableStateOf<String?>(null) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val picked = SystemFileIntegration.persistAndResolvePickedFolder(context, uri)
            customDir = picked.fileSystemPath
            customTreeUri = picked.treeUriString
        }
    }

    when (parseState) {
        TorrentParseState.Idle -> Unit
        is TorrentParseState.Parsing -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                properties = DialogProperties(usePlatformDefaultWidth = false),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 520.dp),
                title = {
                    Text(text = tr("Fetching Torrent Metadata"), style = MaterialTheme.typography.titleLarge)
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Spacer(modifier = Modifier.height(6.dp))
                        CircularProgressIndicator()
                        Text(
                            text = parseState.stageText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = parseState.sourceLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        DebridOffer(parseState.rawMagnetUri, onUseDebrid)
                    }
                },
                confirmButton = {
                    if (!parseState.rawMagnetUri.isNullOrBlank()) {
                        FilledTonalButton(onClick = { onAddMagnetWithoutWaiting(parseState.rawMagnetUri) }) {
                            Text(tr("Start in Background"), maxLines = 1, softWrap = false)
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) {
                        Text(tr("Cancel"), maxLines = 1, softWrap = false)
                    }
                }
            )
        }

        is TorrentParseState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                properties = DialogProperties(usePlatformDefaultWidth = false),
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .widthIn(max = 520.dp),
                title = { Text(tr("Could Not Parse Torrent"), style = MaterialTheme.typography.titleLarge) },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = trDynamic(parseState.message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        DebridOffer(parseState.rawMagnetUri, onUseDebrid, Modifier.padding(top = 12.dp))
                    }
                },
                confirmButton = {
                    if (!parseState.rawMagnetUri.isNullOrBlank()) {
                        Button(onClick = { onAddMagnetWithoutWaiting(parseState.rawMagnetUri) }) {
                            Text(tr("Add Anyway"), maxLines = 1, softWrap = false)
                        }
                    } else {
                        Button(onClick = onDismiss) {
                            Text(tr("OK"), maxLines = 1, softWrap = false)
                        }
                    }
                },
                dismissButton = {
                    if (!parseState.rawMagnetUri.isNullOrBlank()) {
                        TextButton(onClick = onDismiss) {
                            Text(tr("Cancel"), maxLines = 1, softWrap = false)
                        }
                    }
                }
            )
        }

        is TorrentParseState.Ready -> {
            val preview = parseState.preview
            var selectedIndices by remember(preview.infoHash, preview.files.size) {
                mutableStateOf(preview.files.map { it.index }.toSet())
            }
            var sequential by remember(preview.infoHash, preview.files.size) {
                mutableStateOf(defaultSequential)
            }

            val selectedSizeBytes = remember(preview.files, selectedIndices) {
                if (preview.files.isEmpty()) preview.totalSizeBytes
                else preview.files.filter { it.index in selectedIndices }.sumOf { it.sizeBytes }
            }
            val hasMediaFiles = remember(preview.files) { preview.files.any { it.isMediaFile } }
            val canStart = preview.files.isEmpty() || selectedIndices.isNotEmpty()
            val hasDebrid = rememberDebridServices().isNotEmpty()

            AlertDialog(
                onDismissRequest = onDismiss,
                properties = DialogProperties(usePlatformDefaultWidth = false),
                modifier = Modifier
                    .fillMaxWidth(if (isLandscape) 0.90f else 0.94f)
                    .widthIn(max = if (isLandscape) 720.dp else 500.dp),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Hub,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preview.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val pieceMeta = if (preview.pieceCount > 0) {
                                tr("{0} · {1} pcs ({2})", MdmFileUtils.formatByteCount(selectedSizeBytes), preview.pieceCount, MdmFileUtils.formatByteCount(preview.pieceLength.toLong()))
                            } else {
                                tr("Metadata will load from peers")
                            }
                            Text(
                                text = pieceMeta,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = tr("Close"), modifier = Modifier.size(18.dp))
                        }
                    }
                },
                text = {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = dialogListMaxHeight)
                    ) {
                        if (hasDebrid) item(key = "debrid") { DebridOffer(preview, onUseDebrid) }

                        item(key = "sequential_toggle") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sequential) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (sequential) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.LiveTv,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = tr("Sequential Download"),
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                        }
                                        Text(
                                            text = tr("Download pieces in order so you can stream videos while downloading"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Switch(
                                        checked = sequential,
                                        onCheckedChange = { sequential = it }
                                    )
                                }
                            }
                        }

                        item(key = "save_location") {
                            SaveLocationSelectorRow(
                                selectedDirectoryPath = customDir ?: defaultDir,
                                selectedTreeUri = customTreeUri ?: defaultTreeUri,
                                isCustomLocation = !customDir.isNullOrBlank() || !customTreeUri.isNullOrBlank(),
                                onPickFolderClick = {
                                    runCatching { folderPicker.launch(null) }
                                },
                                onResetDefaultClick = if (!customDir.isNullOrBlank() || !customTreeUri.isNullOrBlank()) {
                                    {
                                        customDir = null
                                        customTreeUri = null
                                    }
                                } else null
                            )
                        }

                        if (preview.files.isNotEmpty()) {
                            item(key = "files_header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("Files ({0}/{1})", selectedIndices.size, preview.files.size),
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        TextButton(
                                            onClick = { selectedIndices = preview.files.map { it.index }.toSet() },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(28.dp)
                                        ) {
                                            Text(tr("All"), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                        }
                                        if (hasMediaFiles) {
                                            TextButton(
                                                onClick = {
                                                    selectedIndices = preview.files.filter { it.isMediaFile }.map { it.index }.toSet()
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                modifier = Modifier.height(28.dp)
                                            ) {
                                                Text(tr("Media"), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                            }
                                        }
                                        TextButton(
                                            onClick = { selectedIndices = emptySet() },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.height(28.dp)
                                        ) {
                                            Text(tr("None"), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }

                            items(preview.files, key = { "file_${it.index}" }) { fileItem ->
                                val checked = fileItem.index in selectedIndices
                                val subFolder = fileItem.relativePath
                                    .substringBeforeLast('/', "")
                                    .takeIf { it.isNotBlank() && it != preview.name }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (checked) {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (checked) {
                                            MaterialTheme.colorScheme.outlineVariant
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                        }
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedIndices = if (checked) {
                                                    selectedIndices - fileItem.index
                                                } else {
                                                    selectedIndices + fileItem.index
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { isChecked ->
                                                selectedIndices = if (isChecked) {
                                                    selectedIndices + fileItem.index
                                                } else {
                                                    selectedIndices - fileItem.index
                                                }
                                            },
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = when {
                                                TorrentFileHelper.isVideoFileName(fileItem.name) -> Icons.Filled.VideoFile
                                                fileItem.isMediaFile -> Icons.Filled.AudioFile
                                                else -> Icons.AutoMirrored.Filled.InsertDriveFile
                                            },
                                            contentDescription = null,
                                            tint = if (fileItem.isMediaFile) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = fileItem.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = if (checked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val metaSub = buildString {
                                                append(MdmFileUtils.formatByteCount(fileItem.sizeBytes))
                                                if (!subFolder.isNullOrBlank()) {
                                                    append(" · ")
                                                    append(subFolder)
                                                }
                                            }
                                            Text(
                                                text = metaSub,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            item(key = "metadata_pending_notice") {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(12.dp)
                                    ) {
                                        Text(
                                            text = tr("File list not received from swarm yet"),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = tr("You can retry fetching metadata now to pick individual files, or tap Download to fetch metadata in the background and manage files from the Torrents tab."),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val magnetForRetry = preview.magnetUri
                                        if (!magnetForRetry.isNullOrBlank() && onRetryMetadata != null) {
                                            FilledTonalButton(
                                                onClick = { onRetryMetadata(magnetForRetry) },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Refresh,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(tr("Retry Metadata"), maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onConfirmStart(
                                    preview,
                                    if (preview.files.isEmpty()) null else selectedIndices,
                                    customDir,
                                    customTreeUri ?: defaultTreeUri,
                                    sequential,
                                    false
                                )
                            },
                            enabled = canStart
                        ) {
                            Text(tr("Add Paused"), maxLines = 1, softWrap = false)
                        }
                        Button(
                            onClick = {
                                onConfirmStart(
                                    preview,
                                    if (preview.files.isEmpty()) null else selectedIndices,
                                    customDir,
                                    customTreeUri ?: defaultTreeUri,
                                    sequential,
                                    true
                                )
                            },
                            enabled = canStart
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("Download"), maxLines = 1, softWrap = false)
                        }
                    }
                },
                dismissButton = null
            )
        }
    }
}
