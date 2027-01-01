package com.getter.ui.browser

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.getter.browser.GrabOrder
import com.getter.browser.GrabType
import com.getter.browser.GrabbedItem
import com.getter.browser.PageScan
import com.getter.core.MdmFileUtils
import com.getter.core.leadsToFile
import com.getter.core.tr
import com.getter.media.MediaHttp
import com.getter.ui.components.MediaPreviewLoader
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Everything on a page that can be downloaded. */
internal class PageFinds(
    val items: List<GrabbedItem>,
    /** The page plays or loads a video whose quality can be picked. */
    val hasVideo: Boolean,
    val isScanning: Boolean
)

internal class GrabberActions(
    val download: (GrabbedItem) -> Unit,
    val downloadSeveral: (List<GrabbedItem>) -> Unit,
    val openLink: (String) -> Unit,
    val pickQuality: () -> Unit,
    /** What is asked with, to find out how large something is. */
    val sessionFor: (GrabbedItem) -> MediaHttp.Session
)

/** More would take long and load much only to sort a list. */
private const val MOST_SIZES = 200
private const val SEARCH_FROM = 12

/** The list behind the button next to the address: all media, files and links of the open page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GrabberSheet(finds: PageFinds, actions: GrabberActions, onDismiss: () -> Unit) {
    var type by rememberSaveable { mutableStateOf<GrabType?>(null) }
    var order by rememberSaveable { mutableStateOf(GrabOrder.TYPE) }
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var words by rememberSaveable { mutableStateOf("") }
    val chosen = remember { mutableStateListOf<String>() }
    val sizes = remember { mutableStateMapOf<String, Long>() }
    val asking = remember { Semaphore(4) }
    val types = remember { mutableStateMapOf<String, String>() }
    val gone = remember { mutableStateListOf<String>() }
    val items = remember(finds.items, types.toMap(), gone.size) { finds.items.filterNot { it.key in gone }.map { item -> types[item.key]?.let { PageScan.withType(item, it) } ?: item } }
    val counts = remember(items) { items.groupingBy { it.type }.eachCount() }
    // The last of a kind can go away while it is being looked at.
    val shownType = type?.takeIf { it in counts }
    val shown = remember(items, shownType, order, words, if (order == GrabOrder.SIZE) sizes.toMap() else null) {
        val matching = items.filter { item ->
            (shownType == null || item.type == shownType) &&
                (words.isBlank() || item.title.contains(words.trim(), true) || item.url.contains(words.trim(), true))
        }
        PageScan.sorted(matching, order, sizes)
    }

    suspend fun askSize(item: GrabbedItem) {
        if (item.type == GrabType.LINK || item.isStream || item.key in sizes) return
        val found = asking.withPermit {
            if (item.key in sizes) return
            // Asks the WebView, which only answers on the main thread.
            val session = actions.sessionFor(item)
            withContext(Dispatchers.IO) { MediaHttp.probe(item.url, session) }
        }
        sizes[item.key] = found.size
        if (PageScan.isGone(item, found.code, found.type)) gone += item.key
        found.type?.takeIf { found.code in 200..299 }?.let { types[item.key] = it }
    }

    if (order == GrabOrder.SIZE) {
        LaunchedEffect(finds.items) {
            coroutineScope { finds.items.filter { it.type != GrabType.LINK }.take(MOST_SIZES).map { async { askSize(it) } }.awaitAll() }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 20.dp, end = 8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Media and links"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(tr("{0} found", items.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (items.size >= SEARCH_FROM || isSearching) {
                    IconButton(onClick = {
                        isSearching = !isSearching
                        words = ""
                    }) { Icon(if (isSearching) Icons.Default.Close else Icons.Default.Search, contentDescription = if (isSearching) tr("Close") else tr("Search")) }
                }
                OrderButton(order) { order = it }
            }
            if (isSearching) {
                val searchField = remember { FocusRequester() }
                LaunchedEffect(Unit) { searchField.requestFocus() }
                OutlinedTextField(
                    value = words,
                    onValueChange = { words = it },
                    singleLine = true,
                    placeholder = { Text(tr("Search")) },
                    modifier = Modifier.focusRequester(searchField).fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }
            TypeChips(counts, items.size, shownType) { type = it }
            if (finds.isScanning) LinearProgressIndicator(Modifier.fillMaxWidth()) else HorizontalDivider()

            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (finds.hasVideo && words.isBlank() && (shownType == null || shownType == GrabType.VIDEO)) {
                    item(key = "video") { PageVideoRow(actions.pickQuality) }
                }
                items(shown, key = { it.key }) { item ->
                    LaunchedEffect(item.key) { askSize(item) }
                    GrabbedRow(
                        item = item,
                        size = sizes[item.key] ?: -1L,
                        isChosen = item.key in chosen,
                        onChoose = { if (!chosen.remove(item.key)) chosen.add(item.key) },
                        onAction = { if (item.type == GrabType.LINK) actions.openLink(item.url) else actions.download(item) }
                    )
                }
                if (shown.isEmpty() && !finds.isScanning && !finds.hasVideo) item(key = "nothing") { NothingFound(words.isNotBlank(), actions.pickQuality) }
            }

            HorizontalDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                // The video window takes one stream at a time.
                val tickable = shown.filterNot { it.isStream }.map { it.key }
                val areAllChosen = tickable.isNotEmpty() && chosen.containsAll(tickable)
                TextButton(enabled = tickable.isNotEmpty(), onClick = {
                    if (areAllChosen) chosen.removeAll(tickable) else chosen.addAll(tickable.filterNot { it in chosen })
                }) { Text(if (areAllChosen) tr("Deselect All") else tr("Select All"), maxLines = 1) }
                val picked = items.filter { it.key in chosen }
                Button(enabled = picked.isNotEmpty(), onClick = { actions.downloadSeveral(picked) }) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (picked.isEmpty()) tr("Download") else tr("Download ({0})", picked.size), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun OrderButton(order: GrabOrder, onPick: (GrabOrder) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = tr("Sort")) }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            GrabOrder.entries.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(choice.label) },
                    trailingIcon = { if (choice == order) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = {
                        isOpen = false
                        onPick(choice)
                    }
                )
            }
        }
    }
}

@Composable
private fun TypeChips(counts: Map<GrabType, Int>, total: Int, shown: GrabType?, onPick: (GrabType?) -> Unit) {
    if (counts.size < 2) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp)
    ) {
        FilterChip(selected = shown == null, onClick = { onPick(null) }, label = { Text(tr("All ({0})", total), maxLines = 1) })
        GrabType.entries.filter { it in counts }.forEach { type ->
            FilterChip(
                selected = shown == type,
                onClick = { onPick(if (shown == type) null else type) },
                label = { Text("${type.label} (${counts[type]})", maxLines = 1) }
            )
        }
    }
}

@Composable
private fun PageVideoRow(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
            Icon(Icons.Default.VideoLibrary, contentDescription = null)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(tr("Video on this page"), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr("Choose quality, sound and subtitles"), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Default.Download, contentDescription = tr("Download"))
        }
    }
}

@Composable
private fun GrabbedRow(item: GrabbedItem, size: Long, isChosen: Boolean, onChoose: () -> Unit, onAction: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isChosen) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface)
            .clickable(onClick = if (item.isStream) onAction else onChoose)
            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
    ) {
        if (item.isStream) Spacer(Modifier.width(48.dp)) else Checkbox(checked = isChosen, onCheckedChange = { onChoose() })
        GrabbedPicture(item)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val details = listOfNotNull(
                if (item.isStream) tr("Stream") else item.extension.ifEmpty { null },
                size.takeIf { it > 0 }?.let(MdmFileUtils::formatByteCount),
                item.durationSec.takeIf { it > 0 }?.let(::timeText),
                "${item.width}×${item.height}".takeIf { item.width > 0 && item.height > 0 },
                placeOf(item)
            )
            Text(
                details.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onAction) {
            if (item.type == GrabType.LINK) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = tr("Open in New Tab"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Icon(Icons.Default.Download, contentDescription = tr("Download"), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** The site, and for media without a name also the end of the address, as they would all look the same. */
private fun placeOf(item: GrabbedItem): String? {
    val site = MediaHttp.hostOf(item.url)?.removePrefix("www.") ?: return null
    if (!item.isMedia || item.isNamed || leadsToFile(item.url)) return site
    val path = item.url.substringAfter("://").substringAfter('/', "").substringBefore('?').trimEnd('/')
    return if (path.isEmpty()) site else "$site/…${path.takeLast(16)}"
}

private fun timeText(seconds: Double): String {
    val s = seconds.toLong()
    return if (s >= 3600) "%d:%02d:%02d".format(Locale.ROOT, s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(Locale.ROOT, s / 60, s % 60)
}

private const val PICTURE_PX = 160

/** A picture shows itself, everything else an icon. */
@Composable
private fun GrabbedPicture(item: GrabbedItem) {
    val context = LocalContext.current
    val url = item.url.takeIf { item.type == GrabType.PICTURE }
    var bitmap by remember(url) { mutableStateOf(url?.let { MediaPreviewLoader.getCached("$PICTURE_PX|thumb:$it") }) }
    LaunchedEffect(url) {
        if (bitmap == null && url != null) {
            bitmap = MediaPreviewLoader.loadPreviewBitmap(
                context = context,
                localFilePath = null,
                isLocalFileReady = false,
                remoteThumbnailUrl = url,
                directUrl = null,
                fileName = "",
                mimeType = null,
                maxDimensionPx = PICTURE_PX
            )
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(loaded.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(item.type.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        }
    }
}

private val GrabType.icon: ImageVector
    get() = when (this) {
        GrabType.VIDEO -> Icons.Default.Movie
        GrabType.MUSIC -> Icons.Default.MusicNote
        GrabType.DOCUMENT -> Icons.Default.Description
        GrabType.ARCHIVE -> Icons.Default.Archive
        GrabType.PROGRAM -> Icons.Default.Android
        GrabType.FILE -> Icons.AutoMirrored.Filled.InsertDriveFile
        GrabType.PICTURE -> Icons.Default.Image
        GrabType.LINK -> Icons.Default.Link
    }

@Composable
private fun NothingFound(wasSearched: Boolean, onLookForVideos: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(32.dp)
    ) {
        if (wasSearched) {
            Text(tr("Nothing found"), style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(
                tr("Nothing found yet. Start playing the video or song, and it shows up here."),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            TextButton(onClick = onLookForVideos) { Text(tr("Find Video")) }
        }
    }
}
