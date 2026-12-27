package com.getter.ui.components

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.ChecksumKind
import com.getter.core.Checksums
import com.getter.core.SystemFileIntegration
import com.getter.core.tr

/** Compares a finished download with the checksum its website gives, and shows the file's own checksums. */
@Composable
fun ChecksumCard(filePath: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var pasted by rememberSaveable(filePath) { mutableStateOf("") }
    var showOwn by rememberSaveable(filePath) { mutableStateOf(false) }
    var own by remember(filePath) { mutableStateOf<Map<ChecksumKind, String>>(emptyMap()) }
    var isUnreadable by remember(filePath) { mutableStateOf(false) }
    val expected = remember(pasted) { Checksums.findIn(pasted) }
    val needed = expected.mapTo(HashSet()) { it.kind } + if (showOwn) setOf(ChecksumKind.SHA256, ChecksumKind.MD5) else emptySet()
    val missing = needed - own.keys

    LaunchedEffect(filePath, missing) {
        if (missing.isEmpty()) return@LaunchedEffect
        isUnreadable = false
        val result = SystemFileIntegration.checksumsOf(context, filePath, missing)
        if (result != null) own = own + result else isUnreadable = true
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                Text(tr("File Integrity & Checksum"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (missing.isNotEmpty() && !isUnreadable) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            Text(
                tr("If the website shows a checksum for this file, paste it to see whether the file arrived complete and unchanged."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PasteField(pasted) {
                // The keyboard would cover the answer. Typing by hand goes on: a longer checksum starts like a shorter one.
                val isPaste = it.length > pasted.length + 1
                pasted = it
                if (isPaste && Checksums.findIn(it).isNotEmpty()) focus.clearFocus()
            }
            when {
                isUnreadable -> Text(
                    tr("File could not be read from storage."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                pasted.isBlank() -> Unit
                expected.isEmpty() -> Text(
                    tr("This isn't a complete checksum. Getter knows MD5, SHA-1, SHA-256 and SHA-512."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                missing.isEmpty() -> {
                    // A pasted list can be for several files; this one only has to be among them.
                    val match = expected.firstOrNull { own[it.kind] == it.value }
                    Verdict(
                        isMatch = match != null,
                        text = if (match != null) tr("Match! The file is complete and unchanged ({0})", match.kind.label)
                        else tr("No match! The file is damaged, was changed, or this checksum is for another file or version.")
                    )
                }
            }
            if (showOwn) {
                for (kind in listOf(ChecksumKind.SHA256, ChecksumKind.MD5)) {
                    own[kind]?.let { value -> HashValueRow(kind.label, value) { SystemFileIntegration.copyToClipboard(context, kind.label, value) } }
                }
            } else {
                TextButton(onClick = { showOwn = true }) { Text(tr("Show this file's checksums")) }
            }
        }
    }
}

@Composable
private fun PasteField(value: String, onChange: (String) -> Unit) {
    val context = LocalContext.current
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(tr("Checksum from the website")) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
                    Icon(Icons.Filled.Clear, contentDescription = tr("Clear"), modifier = Modifier.size(17.dp))
                }
            } else {
                IconButton(onClick = { copiedText(context)?.let(onChange) }) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = tr("Paste"), modifier = Modifier.size(17.dp))
                }
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}

private fun copiedText(context: Context): String? =
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.primaryClip?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotEmpty() }

@Composable
private fun Verdict(isMatch: Boolean, text: String) {
    val color = if (isMatch) Color(0xFF10B981) else MaterialTheme.colorScheme.error
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Icon(if (isMatch) Icons.Filled.CheckCircle else Icons.Filled.Cancel, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = color)
        }
    }
}

@Composable
private fun HashValueRow(
    algorithm: String,
    value: String,
    onCopy: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = algorithm,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.ContentCopy, contentDescription = tr("Copy {0}", algorithm), modifier = Modifier.size(16.dp))
            }
        }
    }
}
