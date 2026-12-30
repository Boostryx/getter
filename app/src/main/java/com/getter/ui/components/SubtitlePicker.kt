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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import com.getter.media.MediaSubtitle
import java.util.Locale

/** The button that shows which subtitles go into the video, and opens the list to pick them. */
@Composable
internal fun SubtitleButton(
    offered: List<MediaSubtitle>,
    picked: List<MediaSubtitle>,
    // Next to the video instead of inside it.
    asFiles: Boolean,
    onAsFiles: (Boolean) -> Unit,
    onPick: (List<MediaSubtitle>) -> Unit
) {
    val locale = Locale.forLanguageTag(I18n.activeLanguage.tag)
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            when {
                picked.isEmpty() -> tr("Add subtitles")
                asFiles -> tr("Subtitles as files: {0}", picked.joinToString { it.label(locale) })
                else -> tr("Subtitles: {0}", picked.joinToString { it.label(locale) })
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    if (open) SubtitleDialog(offered, picked, locale, asFiles, onAsFiles, onPick) { open = false }
}

@Composable
private fun SubtitleDialog(
    offered: List<MediaSubtitle>,
    picked: List<MediaSubtitle>,
    locale: Locale,
    asFiles: Boolean,
    onAsFiles: (Boolean) -> Unit,
    onPick: (List<MediaSubtitle>) -> Unit,
    onDismiss: () -> Unit
) {
    // Ordered once, so that rows don't jump away while ticking them.
    val rows = remember(offered, locale) { inOrder(offered, picked, locale) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Subtitles")) },
        text = {
            Column {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(false to tr("In the video"), true to tr("As files")).forEachIndexed { i, (files, label) ->
                        SegmentedButton(
                            selected = asFiles == files,
                            onClick = { onAsFiles(files) },
                            shape = SegmentedButtonDefaults.itemShape(i, 2),
                            label = { AutoFitText(label) }
                        )
                    }
                }
                Text(
                    if (asFiles) {
                        tr("They are saved next to the video with the same name, so most players and TVs find them.")
                    } else {
                        tr("They are saved inside the video. Players such as VLC can show them and switch them off.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp)
                )
                LazyColumn(Modifier.padding(top = 8.dp).heightIn(max = 360.dp)) {
                    items(rows, key = { it.lang + it.isAuto }) { subtitle ->
                        SubtitleRow(subtitle, locale, subtitle in picked) { on ->
                            onPick(if (on) picked + subtitle else picked - subtitle)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Done")) } }
    )
}

/** What is ticked comes first, then the app's language and English, then the others by name. */
internal fun inOrder(offered: List<MediaSubtitle>, picked: List<MediaSubtitle>, locale: Locale): List<MediaSubtitle> {
    fun rank(subtitle: MediaSubtitle): Int {
        val language = subtitle.language.substringBefore('-')
        return when {
            subtitle in picked -> 0
            language == Locale.forLanguageTag(locale.language).language -> 1
            language == "en" -> 2
            else -> 3
        }
    }
    return offered.sortedWith(compareBy({ rank(it) }, { it.label(locale) }))
}

@Composable
private fun SubtitleRow(subtitle: MediaSubtitle, locale: Locale, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(vertical = 10.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(subtitle.label(locale), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle.isAuto) {
                Text(tr("Made automatically, so expect some mistakes"), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
