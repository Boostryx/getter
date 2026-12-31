package com.getter.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.tr
import com.getter.media.MediaClip
import kotlin.math.roundToInt

/** The button that shows which part of the video is saved, and opens the window to choose one. */
@Composable
internal fun ClipButton(clip: MediaClip?, videoSec: Int, loadsAll: Boolean, forSeveral: Boolean = false, onPick: (MediaClip?) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { isOpen = true }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        val label = when {
            clip == null -> tr("Save only a part")
            clip.endSec == null -> tr("Part: from {0} to the end", MediaClip.clock(clip.startSec))
            else -> tr("Part: {0} to {1}", MediaClip.clock(clip.startSec), MediaClip.clock(clip.endSec))
        }
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (isOpen) {
        val note = when {
            forSeveral -> tr("The same part is saved of each video. Sites that only give out whole videos take longer, because everything is loaded and then cut.")
            loadsAll -> tr("This site only gives out the whole video, so all of it is loaded and then cut.")
            else -> tr("Only this part is loaded, which saves time and data.")
        }
        ClipDialog(clip, videoSec, note, onDismiss = { isOpen = false }) {
            isOpen = false
            onPick(it)
        }
    }
}

@Composable
private fun ClipDialog(clip: MediaClip?, videoSec: Int, note: String, onDismiss: () -> Unit, onPick: (MediaClip?) -> Unit) {
    var start by rememberSaveable { mutableStateOf(MediaClip.clock(clip?.startSec ?: 0)) }
    var end by rememberSaveable { mutableStateOf((clip?.endSec ?: videoSec.takeIf { it > 0 })?.let(MediaClip::clock).orEmpty()) }
    val startSec = MediaClip.seconds(start) ?: 0
    val endSec = MediaClip.seconds(end)
    val isPossible = MediaClip.isPossible(startSec, endSec, videoSec)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Save only a part")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(note, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TimeField(tr("Start"), start, isError = !isPossible, Modifier.weight(1f)) { start = it }
                    TimeField(tr("End"), end, isError = !isPossible, Modifier.weight(1f)) { end = it }
                }
                if (videoSec > 1) {
                    val from = startSec.coerceIn(0, videoSec)
                    val to = (endSec ?: videoSec).coerceIn(from, videoSec)
                    RangeSlider(
                        value = from.toFloat()..to.toFloat(),
                        onValueChange = {
                            start = MediaClip.clock(it.start.roundToInt())
                            end = MediaClip.clock(it.endInclusive.roundToInt())
                        },
                        valueRange = 0f..videoSec.toFloat()
                    )
                }
                Text(
                    when {
                        isPossible -> tr("It may begin a few seconds before the start you set, because nothing is converted.")
                        videoSec in 1..startSec -> tr("The video is only {0} long.", MediaClip.clock(videoSec))
                        else -> tr("The end has to come after the start.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isPossible) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                )
            }
        },
        confirmButton = {
            TextButton(enabled = isPossible, onClick = { onPick(MediaClip.of(startSec, endSec, videoSec)) }) { Text(tr("Done")) }
        },
        dismissButton = { TextButton(onClick = { onPick(null) }) { Text(tr("Save all of it")) } }
    )
}

/** Digits are enough to type a time; the colons come by themselves. */
@Composable
private fun TimeField(label: String, time: String, isError: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = TextFieldValue(time, TextRange(time.length)),
        onValueChange = { if (it.text != time) onChange(MediaClip.typed(it.text)) },
        label = { Text(label) },
        placeholder = { Text("0:00") },
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        // "1:99" is understood, but reads better as "2:39".
        modifier = modifier.onFocusChanged { focus ->
            val clean = MediaClip.seconds(time)?.let(MediaClip::clock).orEmpty()
            if (!focus.isFocused && clean != time) onChange(clean)
        }
    )
}
