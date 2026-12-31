package com.getter.ui.components

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.DownloadCategory
import com.getter.core.SaveFolder
import com.getter.core.SaveFolders
import com.getter.core.SystemFileIntegration
import com.getter.core.UserPreferencesManager
import com.getter.core.tr

/** The way from the settings to the folders for each file type. */
@Composable
fun CategoryFoldersRow(modifier: Modifier = Modifier) {
    val folders by UserPreferencesManager.categoryFolders.collectAsStateWithLifecycle()
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { isOpen = true }
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(tr("Folders by file type"), style = MaterialTheme.typography.titleSmall)
            Text(
                if (folders.isEmpty()) tr("Give videos, music, apps and other files a folder of their own")
                else DownloadCategory.entries.filter { it in folders }.joinToString(", ") { it.displayName },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (isOpen) CategoryFoldersDialog(onDismiss = { isOpen = false })
}

@Composable
private fun CategoryFoldersDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val own by UserPreferencesManager.categoryFolders.collectAsStateWithLifecycle()
    // Kept while the folder picker is in front.
    var picking by rememberSaveable { mutableStateOf<DownloadCategory?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val category = picking
        picking = null
        if (uri != null && category != null) {
            val picked = SystemFileIntegration.persistAndResolvePickedFolder(context, uri)
            UserPreferencesManager.setCategoryFolder(category, SaveFolder(picked.fileSystemPath, picked.treeUriString))
        }
    }

    fun pick(category: DownloadCategory) {
        picking = category
        val current = SaveFolders.placeFor(category).folder
        val start = current.treeUri?.let(Uri::parse) ?: current.path?.let(SystemFileIntegration::documentUriOf)
        runCatching { picker.launch(start) }.onFailure {
            picking = null
            Toast.makeText(context, tr("No system folder picker available"), Toast.LENGTH_SHORT).show()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Folders by file type")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    tr("Files go straight into the folder you pick. Files you already have stay where they are, and torrents keep using the save folder."),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
                DownloadCategory.entries.forEach { category ->
                    CategoryFolderRow(category, isOwn = category in own, onPick = { pick(category) }) {
                        UserPreferencesManager.setCategoryFolder(category, null)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } }
    )
}

@Composable
private fun CategoryFolderRow(category: DownloadCategory, isOwn: Boolean, onPick: () -> Unit, onReset: () -> Unit) {
    val place = SaveFolders.placeFor(category)
    val folder = SystemFileIntegration.formatFolderDisplayName(place.directory?.path.orEmpty(), place.folder.treeUri)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onPick)
            .heightIn(min = 56.dp)
    ) {
        Icon(
            Icons.Filled.FolderOpen,
            contentDescription = null,
            tint = if (isOwn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(Modifier.weight(1f)) {
            Text(category.displayName, style = MaterialTheme.typography.bodyLarge)
            Text(
                folder,
                style = MaterialTheme.typography.bodySmall,
                color = if (isOwn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isOwn) {
            IconButton(onClick = onReset) { Icon(Icons.Filled.Close, contentDescription = tr("Use Default")) }
        }
    }
}
