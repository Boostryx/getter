package com.getter.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.core.MdmFileUtils
import com.getter.core.tr
import com.getter.search.SearchCategory
import com.getter.search.SearchFile
import com.getter.search.SearchResult
import com.getter.ui.screens.FilesState

/** One result: what it is, where it's from, and its files. Shown in a sheet, or beside the results on wide screens. */
@Composable
internal fun SearchDetails(
    result: SearchResult,
    files: FilesState?,
    started: Boolean,
    onRetry: () -> Unit,
    onDownload: (SearchFile) -> Unit,
    onOpenPage: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val picture = when (result.category) {
                SearchCategory.APPS -> Modifier.size(80.dp)
                SearchCategory.BOOKS -> Modifier.size(width = 96.dp, height = 144.dp)
                SearchCategory.VIDEOS -> Modifier.size(width = 144.dp, height = 81.dp)
            }
            ResultImage(result, picture.clip(RoundedCornerShape(14.dp)))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                Text(result.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Quiet(makerAndYear(result), maxLines = 4)
                Quiet(listOfNotNull(result.source.displayName, result.freeMark?.label()).joinToString(" · "), maxLines = 2)
            }
        }
        when (files) {
            null, FilesState.Loading -> Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().height(120.dp)) {
                CircularProgressIndicator()
            }
            is FilesState.Problem -> {
                Quiet(problemText(result.source, files.problem), maxLines = 4)
                OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text(tr("Retry")) }
            }
            is FilesState.Ready ->
                if (files.files.isEmpty()) {
                    Quiet(
                        if (result.category == SearchCategory.APPS) tr("There's no app file for this device here. Its page may have more.")
                        else tr("There's no file to download here. Its page may have more."),
                        maxLines = 4
                    )
                } else {
                    FileChoice(result.id, files.files, started, onDownload)
                }
        }
        TextButton(onClick = onOpenPage, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(tr("Open page in browser")) }
    }
}

@Composable
private fun FileChoice(resultId: String, files: List<SearchFile>, started: Boolean, onDownload: (SearchFile) -> Unit) {
    var chosen by rememberSaveable(resultId) { mutableIntStateOf(0) }
    val current = files.getOrElse(chosen) { files.first() }
    Text(if (files.size > 1) tr("Choose a file") else tr("File"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.selectableGroup()) {
        files.forEachIndexed { index, file ->
            val selected = file === current
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { chosen = index })
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                    if (files.size > 1) RadioButton(selected = selected, onClick = null)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(file.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Quiet(fileHint(file), maxLines = 2)
                    }
                    if (file.sizeBytes > 0) {
                        Text(MdmFileUtils.formatByteCount(file.sizeBytes), style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(76.dp), textAlign = TextAlign.End)
                    }
                }
            }
        }
    }
    Button(onClick = { onDownload(current) }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Icon(if (started) Icons.Filled.Check else Icons.Filled.Download, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
        Text(if (started) tr("Download again") else tr("Download"))
    }
}
