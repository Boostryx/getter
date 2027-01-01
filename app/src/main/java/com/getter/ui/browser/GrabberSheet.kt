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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.snapshotFlow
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.browser.GrabOrder
import com.getter.browser.GrabType
import com.getter.browser.GrabbedItem
import com.getter.browser.PageScan
import com.getter.core.MdmFileUtils
import com.getter.core.leadsToFile
import com.getter.core.PageCheck
import com.getter.core.tr
import com.getter.core.typeByContent
import com.getter.media.MediaExtractor
import com.getter.media.MediaFormat
import com.getter.media.MediaHttp
import com.getter.media.MediaItem
import com.getter.media.MediaPreferences
import com.getter.ui.components.MediaPreviewLoader
import com.getter.ui.components.usualSounds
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
    val isScanning: Boolean,
    /** The site itself is being asked for its videos, which takes a few seconds. */
    val isAskingSite: Boolean = false,
    /** The one whose button on the page was tapped. */
    val tappedKey: String? = null
)

internal class GrabberActions(
    val download: (GrabbedItem) -> Unit,
    val downloadSeveral: (List<Pair<GrabbedItem, MediaFormat?>>) -> Unit,
    /** Returns whether it was added. */
    val downloadMedia: (GrabbedItem, MediaFormat) -> Boolean,
    val openLink: (String) -> Unit,
    /** Returns whether it turned out to be a stream, which then comes back as one. */
    val onTypeKnown: (GrabbedItem, String?) -> Boolean,
    /** Opens the window with all choices. */
    val showAllChoices: () -> Unit,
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
    var filter by rememberSaveable { mutableStateOf(FILES) }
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
    val shownFilter = filter.takeIf { it == ALL || GrabType.entries.any { type -> type.name == it && type in counts } } ?: FILES
    val pickedFormats = remember { mutableStateMapOf<String, String>() }
    val added = remember { mutableStateListOf<String>() }
    fun formatOf(item: GrabbedItem): MediaFormat? = item.media?.let { media -> formatFor(media, pickedFormats[item.key]) }
    val shown = remember(items, shownFilter, order, words, finds.tappedKey, if (order == GrabOrder.SIZE) sizes.toMap() else null) {
        val matching = items.filter { item ->
            (shownFilter == ALL || if (shownFilter == FILES) item.type.isFile else item.type.name == shownFilter) &&
                (words.isBlank() || item.title.contains(words.trim(), true) || item.url.contains(words.trim(), true))
        }
        PageScan.sorted(matching, order, sizes + matching.mapNotNull { item -> formatOf(item)?.let { item.key to it.sizeBytes } })
            .sortedBy { it.key != finds.tappedKey }
    }

    suspend fun askSize(item: GrabbedItem) {
        if (item.type == GrabType.LINK || item.isStream || item.key in sizes) return
        val found = asking.withPermit {
            if (item.key in sizes) return
            // Asks the WebView, which only answers on the main thread.
            val session = actions.sessionFor(item)
            withContext(Dispatchers.IO) {
                val answer = MediaHttp.probe(item.url, session)
                // Without an ending and a type, only the beginning of the file says what it is.
                val isUnclear = item.extension.isEmpty() && answer.code in 200..299 && MediaExtractor.isKindUnknown(item.url, answer.type)
                if (PageCheck.saysPage(answer.type) && answer.code in 200..299) {
                    val head = MediaHttp.firstBytes(item.url, session, PageCheck.HEAD_BYTES)
                    // Some servers call everything a page.
                    if (PageCheck.isPage(item.url, answer.type, null, null, head)) answer else answer.copy(type = typeByContent(null, head))
                } else if (isUnclear) answer.copy(type = typeByContent(answer.type, MediaHttp.firstBytes(item.url, session, 16))) else answer
            }
        }
        // Some players ask for "video.mp4" and get the list of a stream.
        if (found.code in 200..299 && actions.onTypeKnown(item, found.type)) return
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
                    Text(tr("{0} found", shown.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            TypeChips(counts, shownFilter) { filter = it }
            if (finds.isScanning || finds.isAskingSite) LinearProgressIndicator(Modifier.fillMaxWidth()) else HorizontalDivider()

            val listState = rememberLazyListState()
            var wasScrolled by remember { mutableStateOf(false) }
            LaunchedEffect(listState) { snapshotFlow { listState.isScrollInProgress }.collect { if (it) wasScrolled = true } }
            // What begins to play comes in above the rest, and the list would stay where it is.
            LaunchedEffect(shown.firstOrNull()?.key, finds.isAskingSite) { if (!wasScrolled) listState.scrollToItem(0) }
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (finds.isAskingSite) item(key = "site") { AskingSite() }
                items(shown, key = { it.key }) { item ->
                    LaunchedEffect(item.key) { askSize(item) }
                    val format = formatOf(item)
                    val canChoose = canDownloadAtOnce(item, format)
                    GrabbedRow(
                        item = item,
                        format = format,
                        size = format?.sizeBytes ?: sizes[item.key] ?: -1L,
                        isChosen = item.key in chosen,
                        isTapped = item.key == finds.tappedKey,
                        isAdded = item.key in added,
                        onChoose = if (canChoose) ({ if (!chosen.remove(item.key)) chosen.add(item.key) }) else null,
                        onPickFormat = { pickedFormats[item.key] = it.id },
                        onAllChoices = actions.showAllChoices,
                        onAction = {
                            when {
                                item.type == GrabType.LINK -> actions.openLink(item.url)
                                !item.isStream -> actions.download(item)
                                canChoose && format != null -> if (actions.downloadMedia(item, format)) added.add(item.key)
                                // Live ones have a limit to pick, and of others nothing more is known.
                                else -> actions.showAllChoices()
                            }
                        }
                    )
                }
                if (shown.isEmpty() && !finds.isScanning && !finds.isAskingSite) item(key = "nothing") { NothingFound(words.isNotBlank(), actions.showAllChoices) }
            }

            HorizontalDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                val tickable = shown.filter { canDownloadAtOnce(it, formatOf(it)) }.map { it.key }
                val areAllChosen = tickable.isNotEmpty() && chosen.containsAll(tickable)
                TextButton(enabled = tickable.isNotEmpty(), onClick = {
                    if (areAllChosen) chosen.removeAll(tickable) else chosen.addAll(tickable.filterNot { it in chosen })
                }) { Text(if (areAllChosen) tr("Deselect All") else tr("Select All"), maxLines = 1) }
                val picked = items.filter { it.key in chosen }
                Button(enabled = picked.isNotEmpty(), onClick = {
                    actions.downloadSeveral(picked.filter { it.key !in added }.map { it to formatOf(it) })
                    added.addAll(picked.filter { it.isStream }.map { it.key })
                    chosen.clear()
                }) {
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
            HorizontalDivider()
            // Here too, as whoever is bothered by the button won't look for it in the settings.
            val hasButtons by MediaPreferences.mediaButtons.collectAsStateWithLifecycle()
            DropdownMenuItem(
                text = { Text(tr("Download button on videos")) },
                trailingIcon = { Checkbox(checked = hasButtons, onCheckedChange = null) },
                onClick = { MediaPreferences.setMediaButtons(!hasButtons) }
            )
        }
    }
}

private const val FILES = "files"
private const val ALL = "all"

/** What people come for. Pages are full of pictures and links, which would hide it. */
internal val GrabType.isFile: Boolean get() = this != GrabType.PICTURE && this != GrabType.LINK

@Composable
private fun TypeChips(counts: Map<GrabType, Int>, shown: String, onPick: (String) -> Unit) {
    val files = counts.filterKeys { it.isFile }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp)
    ) {
        @Composable
        fun chip(filter: String, label: String) =
            FilterChip(selected = shown == filter, onClick = { onPick(filter) }, label = { Text(label, maxLines = 1) })
        chip(FILES, "${tr("Files")} (${files.values.sum()})")
        // A single kind is the same as all of them.
        GrabType.entries.filter { it in counts && (!it.isFile || files.size > 1) }.forEach { chip(it.name, "${it.label} (${counts[it]})") }
        if (counts.any { !it.key.isFile }) chip(ALL, tr("All ({0})", counts.values.sum()))
    }
}

@Composable
private fun AskingSite() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
        Spacer(Modifier.width(16.dp))
        Text(tr("Checking the site for videos…"), style = MaterialTheme.typography.bodyMedium)
    }
}

/** The picked quality, or else the preferred one. */
private fun formatFor(media: MediaItem, picked: String?): MediaFormat? {
    val offered = offeredFormats(media)
    return offered.firstOrNull { it.id == picked } ?: MediaExtractor.preferredChoice(media, sounds = usualSounds(media)) ?: offered.firstOrNull()
}

private fun offeredFormats(media: MediaItem): List<MediaFormat> = MediaExtractor.recommended(media, usualSounds(media))

private fun canDownloadAtOnce(item: GrabbedItem, format: MediaFormat?): Boolean =
    item.type != GrabType.LINK && (!item.isStream || (format != null && item.media?.isLive == false))

@Composable
private fun GrabbedRow(
    item: GrabbedItem,
    format: MediaFormat?,
    size: Long,
    isChosen: Boolean,
    /** Its button on the page was tapped. */
    isTapped: Boolean,
    isAdded: Boolean,
    /** Null when it can't be downloaded together with others. */
    onChoose: (() -> Unit)?,
    onPickFormat: (MediaFormat) -> Unit,
    onAllChoices: () -> Unit,
    onAction: () -> Unit
) {
    val isProtected = item.media?.drmProtected == true && format == null
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(
                when {
                    isChosen -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                    isTapped -> MaterialTheme.colorScheme.surfaceContainerHigh
                    else -> MaterialTheme.colorScheme.surface
                }
            )
            .clickable(enabled = !isProtected, onClick = onChoose ?: onAction)
            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
    ) {
        if (onChoose == null) Spacer(Modifier.width(48.dp)) else Checkbox(checked = isChosen, onCheckedChange = { onChoose() })
        GrabbedPicture(item)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val details = if (isProtected) listOf(tr("This video is copy-protected (DRM) and can't be downloaded")) else listOfNotNull(
                when {
                    item.media?.isLive == true -> tr("Live")
                    format != null -> format.ext.uppercase(Locale.ROOT)
                    item.isStream -> null
                    else -> item.extension.ifEmpty { null }
                },
                size.takeIf { it > 0 }?.let { (if (format?.sizeIsEstimate == true) "≈ " else "") + MdmFileUtils.formatByteCount(it) },
                item.durationSec.takeIf { it > 0 }?.let(::timeText),
                if (item.width > 0 && item.height > 0) "${item.width}×${item.height}" else if (item.isStream) null else PageScan.qualityIn(item.url),
                placeOf(item)
            )
            Text(
                details.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (isProtected) 2 else 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.media != null && format != null && !item.media.isLive) QualityButton(item.media, format, onPickFormat, onAllChoices)
        }
        when {
            isProtected -> Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp))
            item.isReading -> CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.5.dp)
            else -> IconButton(onClick = onAction) {
                when {
                    item.type == GrabType.LINK -> Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = tr("Open in New Tab"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    isAdded -> Icon(Icons.Default.Check, contentDescription = tr("Added"), tint = MaterialTheme.colorScheme.primary)
                    else -> Icon(Icons.Default.Download, contentDescription = tr("Download"), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** Shows the quality that the download button gets, and the others on a tap. */
@Composable
private fun QualityButton(media: MediaItem, format: MediaFormat, onPick: (MediaFormat) -> Unit, onAllChoices: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { isOpen = true },
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) {
                Text(qualityName(format), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            offeredFormats(media).forEach { choice ->
                DropdownMenuItem(
                    text = {
                        val size = choice.sizeBytes.takeIf { it > 0 }?.let { " · " + (if (choice.sizeIsEstimate) "≈ " else "") + MdmFileUtils.formatByteCount(it) }.orEmpty()
                        Text(qualityName(choice) + size, maxLines = 1)
                    },
                    leadingIcon = { Icon(if (choice.isAudioOnly) Icons.Default.MusicNote else Icons.Default.Movie, contentDescription = null) },
                    trailingIcon = { if (choice.id == format.id) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = {
                        isOpen = false
                        onPick(choice)
                    }
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(tr("More options…")) },
                leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null) },
                onClick = {
                    isOpen = false
                    onAllChoices()
                }
            )
        }
    }
}

private fun qualityName(format: MediaFormat): String = when {
    format.isAudioOnly && format.bitrateKbps > 0 -> "${tr("Sound")} · ${format.bitrateKbps.toInt()} kbps"
    format.isAudioOnly -> format.sound?.name ?: format.note?.takeIf { it.isNotBlank() && it != "Stream" } ?: tr("Sound")
    format.height > 0 -> format.qualityLabel
    else -> tr("Original")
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
    val url = item.pictureUrl ?: item.url.takeIf { item.type == GrabType.PICTURE }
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
