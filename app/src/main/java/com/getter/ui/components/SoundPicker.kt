package com.getter.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.I18n
import com.getter.core.tr
import com.getter.media.MediaSound
import java.util.Locale

/**
 * The button that shows the language of the sound, and opens the list to pick another one. A video can keep
 * several; with [onlyOne], as for a sound file, a new one replaces the last.
 */
@Composable
internal fun SoundButton(offered: List<MediaSound>, picked: List<MediaSound>, onlyOne: Boolean, onPick: (List<MediaSound>) -> Unit) {
    val locale = Locale.forLanguageTag(I18n.activeLanguage.tag)
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(tr("Sound: {0}", picked.joinToString { it.label(locale) }), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (!open) return
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(tr("Sound language")) },
        text = {
            Column {
                if (!onlyOne) {
                    Text(
                        tr("Tick several to keep them all in the video. You can switch between them in players such as VLC."),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                LazyColumn(Modifier.padding(top = 8.dp).heightIn(max = 360.dp)) {
                    items(offered, key = { it.key }) { sound ->
                        val isPicked = picked.any { it.key == sound.key }
                        SoundRow(sound.label(locale), detailOf(sound, picked), isPicked, onlyOne) {
                            val others = picked.filter { it.key != sound.key }
                            when {
                                onlyOne -> onPick(listOf(sound))
                                !isPicked -> onPick(picked + sound)
                                // A video without any sound is never what someone wants here.
                                others.isNotEmpty() -> onPick(others)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(tr("Done")) } }
    )
}

@Composable
private fun detailOf(sound: MediaSound, picked: List<MediaSound>): String = listOfNotNull(
    if (sound.isOriginal) tr("Original") else null,
    if (picked.size > 1 && picked.first().key == sound.key) tr("Plays first") else null
).joinToString(" · ")

@Composable
private fun SoundRow(label: String, detail: String, isPicked: Boolean, onlyOne: Boolean, onClick: () -> Unit) {
    val press = if (onlyOne) {
        Modifier.selectable(isPicked, role = Role.RadioButton, onClick = onClick)
    } else {
        Modifier.toggleable(isPicked, role = Role.Checkbox, onValueChange = { onClick() })
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().then(press).padding(vertical = 10.dp)) {
        if (onlyOne) RadioButton(selected = isPicked, onClick = null) else Checkbox(checked = isPicked, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}
