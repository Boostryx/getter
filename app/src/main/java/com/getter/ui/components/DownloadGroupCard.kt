package com.getter.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.DownloadGroup
import com.getter.core.MdmFileUtils
import com.getter.core.tr
import com.getter.ui.theme.LocalTransferCardSize
import com.getter.ui.theme.TransferCardScale
import com.getter.ui.theme.TransferCardSize

/** What can be done with all downloads of a group at once. */
class DownloadGroupActions(
    val onToggleOpen: () -> Unit,
    val onToggleSelect: () -> Unit,
    val onPause: () -> Unit,
    val onResume: () -> Unit,
    val onRename: () -> Unit,
    val onUngroup: () -> Unit,
    val onDelete: () -> Unit
)

/** One card for all downloads of a playlist or batch. A tap shows or hides them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadGroupCard(
    group: DownloadGroup,
    isOpen: Boolean,
    isSelected: Boolean,
    isInMultiSelectMode: Boolean,
    actions: DownloadGroupActions
) = TransferCardScale {
    val haptics = LocalHapticFeedback.current
    val cardSize = LocalTransferCardSize.current
    val isCompact = cardSize == TransferCardSize.SMALL
    val shape = RoundedCornerShape(if (isCompact) 14.dp else 18.dp)
    var isMenuOpen by remember { mutableStateOf(false) }
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            else MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        border = BorderStroke(
            if (isSelected) 2.dp else 1.dp,
            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = if (isInMultiSelectMode) actions.onToggleSelect else actions.onToggleOpen,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    actions.onToggleSelect()
                }
            )
    ) {
        Column(
            Modifier.padding(
                start = cardSize.contentPaddingHorizontal,
                end = 4.dp,
                top = cardSize.contentPaddingVertical,
                bottom = if (isCompact) 2.dp else 6.dp
            )
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 12.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(
                        Icons.AutoMirrored.Filled.PlaylistPlay,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(8.dp).size(if (isCompact) 20.dp else 26.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        group.name.ifBlank { tr("Group") },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val speed = group.speedBytesPerSec
                    Text(
                        listOfNotNull(
                            tr("{0} of {1} done", group.doneCount, group.tasks.size),
                            group.savedBytes.takeIf { it > 0 }?.let { MdmFileUtils.formatByteCount(it) },
                            speed.takeIf { it > 0 }?.let { "${MdmFileUtils.formatByteCount(it)}/s" }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (group.failedCount > 0) {
                        Text(
                            tr("{0} failed", group.failedCount),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            if (!group.isDone) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { group.progress },
                    // The usual track has the color of the card.
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                    drawStopIndicator = {},
                    modifier = Modifier.fillMaxWidth().padding(end = 12.dp)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Also opens the group while downloads are being selected, to pick single ones.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = actions.onToggleOpen)
                        .padding(vertical = 10.dp)
                ) {
                    Icon(
                        if (isOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (isOpen) tr("Hide downloads") else tr("Show {0} downloads", group.tasks.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (group.running.isNotEmpty()) {
                    IconButton(onClick = actions.onPause) {
                        Icon(Icons.Filled.Pause, contentDescription = tr("Pause all"), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (group.stopped.isNotEmpty()) {
                    IconButton(onClick = actions.onResume) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = tr("Resume all"), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Box {
                    IconButton(onClick = { isMenuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = tr("More Actions"))
                    }
                    DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                        @Composable
                        fun entry(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, isDanger: Boolean = false, onClick: () -> Unit) {
                            val color = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            DropdownMenuItem(
                                text = { Text(text, color = color) },
                                leadingIcon = { Icon(icon, contentDescription = null, tint = color) },
                                onClick = {
                                    isMenuOpen = false
                                    onClick()
                                }
                            )
                        }
                        entry(tr("Select all"), Icons.Filled.SelectAll, onClick = actions.onToggleSelect)
                        entry(tr("Rename"), Icons.Filled.Edit, onClick = actions.onRename)
                        entry(tr("Ungroup"), Icons.Filled.FolderOff, onClick = actions.onUngroup)
                        entry(tr("Delete all"), Icons.Filled.Delete, isDanger = true, onClick = actions.onDelete)
                    }
                }
            }
        }
    }
}

/** A download inside an open group: a little smaller, and moved in. */
@Composable
fun InDownloadGroup(isInGroup: Boolean, content: @Composable () -> Unit) {
    if (!isInGroup) return content()
    val size = if (LocalTransferCardSize.current == TransferCardSize.LARGE) TransferCardSize.MEDIUM else TransferCardSize.SMALL
    CompositionLocalProvider(LocalTransferCardSize provides size) {
        Box(Modifier.padding(start = 14.dp)) { content() }
    }
}

@Composable
fun GroupNameDialog(currentName: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    // All of it is selected, so typing replaces the old name.
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(currentName, TextRange(0, currentName.length)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (currentName.isBlank()) tr("New group") else tr("Rename group")) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.text.length <= 120) name = it },
                label = { Text(tr("Group name")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
        },
        confirmButton = {
            Button(enabled = name.text.isNotBlank(), onClick = { onConfirm(name.text.trim()) }) { Text(tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } }
    )
}
