package com.getter.ui.components

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.StorageCleaner
import com.getter.ui.navigation.LocalTabIsShown
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import com.getter.core.tr
import com.getter.core.trDynamic

private val storageReport = MutableStateFlow<StorageCleaner.Report?>(null)

@Volatile
private var lastMeasuredAt = 0L

private const val MIN_CLEANABLE_BYTES = 1024L * 1024L

private suspend fun refreshStorageReport(context: android.content.Context, force: Boolean = false) {
    val now = System.currentTimeMillis()
    if (!force && storageReport.value != null && now - lastMeasuredAt < 10_000L) return
    lastMeasuredAt = now
    storageReport.value = runCatching { StorageCleaner.measure(context) }.getOrNull()
}

@Composable
fun storageSettingsSummary(): String {
    val context = LocalContext.current
    val report by storageReport.collectAsStateWithLifecycle()
    val isShown = LocalTabIsShown.current
    LaunchedEffect(isShown) { if (isShown) refreshStorageReport(context) }
    val r = report ?: return tr("See what Getter keeps on your phone")
    val used = tr("Uses {0}", Formatter.formatShortFileSize(context, r.totalBytes))
    return if (r.leftoverBytes >= MIN_CLEANABLE_BYTES) {
        tr("{0} · {1} can be freed", used, Formatter.formatShortFileSize(context, r.leftoverBytes))
    } else used
}

@Composable
fun StorageSettingsPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val report by storageReport.collectAsStateWithLifecycle()
    var cleaning by remember { mutableStateOf(false) }
    val isShown = LocalTabIsShown.current
    LaunchedEffect(isShown) { if (isShown) refreshStorageReport(context, force = true) }

    fun size(bytes: Long?): String = bytes?.let { Formatter.formatShortFileSize(context, it) } ?: "…"

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StorageRow(
                    title = tr("Video tools"),
                    detail = tr("Needed to save videos from websites"),
                    size = size(report?.videoToolsBytes)
                )
                StorageRow(
                    title = tr("Browser data"),
                    detail = tr("Sign-ins and website data. Clear it from the browser's menu"),
                    size = size(report?.browserBytes)
                )
                StorageRow(
                    title = tr("Downloads list & settings"),
                    detail = tr("Your downloads, torrents, ad-block lists and settings"),
                    size = size(report?.appDataBytes)
                )
                StorageRow(
                    title = tr("Leftover files"),
                    detail = tr("Temporary files from finished or removed downloads and old app updates"),
                    size = size(report?.leftoverBytes),
                    highlight = (report?.leftoverBytes ?: 0L) >= MIN_CLEANABLE_BYTES
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                StorageRow(title = tr("Total"), detail = null, size = size(report?.totalBytes), bold = true)
            }
        }

        FilledTonalButton(
            onClick = {
                if (cleaning) return@FilledTonalButton
                cleaning = true
                scope.launch {
                    val freed = runCatching { StorageCleaner.cleanLeftovers(context) }.getOrDefault(0L)
                    refreshStorageReport(context, force = true)
                    cleaning = false
                    val message = if (freed > 0L) {
                        tr("Freed {0}", Formatter.formatShortFileSize(context, freed))
                    } else {
                        tr("Nothing to clean up")
                    }
                    Toast.makeText(context, trDynamic(message), Toast.LENGTH_SHORT).show()
                }
            },
            enabled = !cleaning,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (cleaning) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (cleaning) tr("Cleaning up…") else tr("Clean up leftover files"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Text(
            tr("Paused or unfinished downloads keep their saved progress. Downloaded files are never touched."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StorageRow(
    title: String,
    detail: String?,
    size: String,
    highlight: Boolean = false,
    bold: Boolean = false
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (bold) FontWeight.Bold else null
            )
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            size,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (bold) FontWeight.Bold else null,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false
        )
    }
}
