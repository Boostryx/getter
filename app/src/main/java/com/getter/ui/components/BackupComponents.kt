package com.getter.ui.components

import android.content.Context
import android.net.Uri
import android.text.format.DateFormat
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.getter.core.backup.Backup
import com.getter.core.backup.BackupException
import com.getter.core.backup.BackupManager
import com.getter.core.backup.RestoreResult
import com.getter.core.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val TAG = "Backup"

/** What the panel shows on top of itself. */
private sealed interface BackupStep {
    class Ask(val backup: Backup) : BackupStep
    data object Restoring : BackupStep
    /** [result] is null when the restore stopped halfway. */
    class Done(val backup: Backup, val result: RestoreResult?) : BackupStep
}

@Composable
fun BackupSettingsPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var withSecrets by rememberSaveable { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf<BackupStep?>(null) }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            working = true
            toast(context, if (save(context, uri, withSecrets)) tr("Backup saved") else tr("Couldn't save the backup"))
            working = false
        }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            working = true
            try {
                step = BackupStep.Ask(BackupManager.open(context, uri))
            } catch (e: BackupException) {
                toast(
                    context,
                    if (e.isFromNewerApp) tr("This backup was made by a newer version of Getter. Update Getter first.")
                    else tr("This file isn't a Getter backup, or it's damaged.")
                )
            }
            working = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            tr("A backup holds your settings, search sources, bookmarks, and the lists of your downloads and torrents. The downloaded files themselves are not in it."),
            style = MaterialTheme.typography.bodyMedium
        )
        SecretsSwitch(withSecrets) { withSecrets = it }
        FilledTonalButton(
            onClick = { saver.launch("Getter-backup-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}.json") },
            enabled = !working,
            modifier = Modifier.fillMaxWidth()
        ) { ButtonContent(Icons.Default.FileDownload, tr("Save backup")) }
        OutlinedButton(
            // Phones disagree about the type of a .json file, so all files can be picked.
            onClick = { opener.launch(arrayOf("*/*")) },
            enabled = !working,
            modifier = Modifier.fillMaxWidth()
        ) { ButtonContent(Icons.Default.SettingsBackupRestore, tr("Restore backup")) }
        Text(
            tr("The file shows what you downloaded, so keep it to yourself."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    when (val now = step) {
        null -> Unit
        is BackupStep.Ask -> AskDialog(
            backup = now.backup,
            onDismiss = { step = null },
            onRestore = {
                step = BackupStep.Restoring
                scope.launch { step = BackupStep.Done(now.backup, restore(context, now.backup)) }
            }
        )
        BackupStep.Restoring -> AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text(tr("Restoring…")) },
            properties = stayOpen
        )
        is BackupStep.Done -> DoneDialog(now.backup, now.result) { BackupManager.restart(context) }
    }
}

private val stayOpen = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

private suspend fun save(context: Context, uri: Uri, withSecrets: Boolean): Boolean = try {
    BackupManager.save(context, uri, withSecrets)
    true
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w(TAG, "Backup not saved", e)
    false
}

private suspend fun restore(context: Context, backup: Backup): RestoreResult? = try {
    BackupManager.restore(context, backup)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w(TAG, "Backup not fully restored", e)
    null
}

@Composable
private fun ButtonContent(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text(text)
}

@Composable
private fun SecretsSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(14.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(tr("Include passwords and keys"), style = MaterialTheme.typography.titleSmall)
                Text(
                    tr("Proxy password, debrid keys, search server keys and website sign-ins. Anyone who opens the file can read them."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
private fun AskDialog(backup: Backup, onDismiss: () -> Unit, onRestore: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Restore this backup?")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (backup.createdAt > 0L) Text(tr("Saved on {0}", DateFormat.getMediumDateFormat(context).format(Date(backup.createdAt))))
                Counts(backup.sources.size, backup.bookmarks.size, backup.downloads.size, backup.torrents.size)
                Text(tr("Your settings are replaced. Your lists stay as they are, and what's missing is added."))
            }
        },
        confirmButton = { Button(onClick = onRestore) { Text(tr("Restore")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } }
    )
}

@Composable
private fun DoneDialog(backup: Backup, result: RestoreResult?, onRestart: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        properties = stayOpen,
        title = { Text(if (result != null) tr("Backup restored") else tr("Not everything was restored")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (result == null) {
                    Text(tr("Something went wrong on the way. You can try it again after the restart."))
                } else {
                    Text(tr("Added to your lists:"))
                    Counts(result.sources, result.bookmarks, result.downloads, result.torrents)
                    if (backup.secretsLeftOut) Text(tr("Passwords and keys weren't in this backup. Enter them again where you need them."))
                    if (result.folderLeftOut) Text(tr("The backup's download folder can't be used here, so your current one stays. You can pick another in Settings."))
                }
                Text(tr("Getter has to restart to finish."))
            }
        },
        confirmButton = { Button(onClick = onRestart) { Text(tr("Restart")) } }
    )
}

@Composable
private fun Counts(sources: Int, bookmarks: Int, downloads: Int, torrents: Int) {
    Column {
        Text(tr("Downloads: {0}", downloads))
        Text(tr("Torrents: {0}", torrents))
        Text(tr("Bookmarks: {0}", bookmarks))
        Text(tr("Search sources: {0}", sources))
    }
}
