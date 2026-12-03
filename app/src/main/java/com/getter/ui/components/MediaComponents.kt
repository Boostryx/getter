package com.getter.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.DownloadManagerCore
import com.getter.core.MdmFileUtils
import com.getter.media.AudioOutputFormat
import com.getter.media.MediaDownloadMode
import com.getter.media.MediaDownloadRequest
import com.getter.media.MediaExtractor
import com.getter.media.MediaFormat
import com.getter.media.MediaItem
import com.getter.media.MediaPreferences
import com.getter.media.MediaRuntime
import com.getter.media.PreferredQuality
import com.getter.media.SniffedMedia
import com.getter.media.YtdlpChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Floating button over a web page that has playable media. */
@Composable
fun MediaDetectedButton(
    visible: Boolean,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.8f),
        exit = fadeOut() + scaleOut(targetScale = 0.8f),
        modifier = modifier
    ) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shadowElevation = 6.dp,
            tonalElevation = 2.dp
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    text = if (count > 1) "Download video ($count)" else "Download video",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

private fun formatDuration(sec: Double): String {
    if (sec <= 0) return ""
    val s = sec.toLong()
    val h = s / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, r) else "%d:%02d".format(Locale.ROOT, m, r)
}

private fun sizeLabel(f: MediaFormat): String? {
    if (f.sizeBytes <= 0) return null
    val s = MdmFileUtils.formatByteCount(f.sizeBytes)
    return if (f.sizeIsEstimate) "≈ $s" else s
}

/**
 * Finds the videos on [pageUrl] (with what the browser saw it load) and lets the user pick a quality.
 * Queues the download itself and reports through [onQueued].
 */
@Composable
fun MediaFinderSheet(
    pageUrl: String,
    pageTitle: String,
    /** Streams the browser saw, read again on every search */
    sniffed: () -> List<SniffedMedia>,
    cookies: String?,
    userAgent: String?,
    onDismiss: () -> Unit,
    onQueued: (title: String) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var runNonce by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    // Showing the browser's streams while yt-dlp is still looking for more
    var refining by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf("Looking for videos…") }
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var notes by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedItem by remember { mutableIntStateOf(0) }
    var updatingTools by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(pageUrl, runNonce) {
        loading = true
        refining = false
        stage = "Looking for videos…"
        val outcome = try {
            MediaExtractor.extract(
                context,
                MediaExtractor.Request(
                    pageUrl = pageUrl,
                    pageTitle = pageTitle,
                    sniffed = sniffed(),
                    cookies = cookies,
                    userAgent = userAgent,
                    referer = null
                ),
                onStage = { msg -> stage = msg },
                onPartial = { early ->
                    items = early.items
                    notes = early.notes
                    selectedItem = 0
                    loading = false
                    refining = true
                }
            )
        } catch (e: CancellationException) {
            // Sheet closed or a new search started: that one owns the state now
            throw e
        } catch (e: Exception) {
            MediaExtractor.Outcome(emptyList(), listOf("Couldn't read this page. Check your connection and tap Search again."))
        }
        if (refining) {
            // Keep the video the user is looking at when the final list still has it
            val current = items.getOrNull(selectedItem)
            if (outcome.items != items) {
                items = outcome.items
                selectedItem = outcome.items.indexOf(current).coerceAtLeast(0)
            }
        } else {
            items = outcome.items
            selectedItem = 0
        }
        notes = outcome.notes
        loading = false
        refining = false
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Download video", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = runCatching { java.net.URL(pageUrl).host }.getOrDefault(pageUrl),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!loading && !refining) {
                    TextButton(onClick = { runNonce++ }) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Search again", maxLines = 1, softWrap = false)
                    }
                }
            }
            if (refining) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    "Checking the site for more quality options…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(Modifier.height(12.dp))

            when {
                loading -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(stage, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "The first time takes a little longer while the video tools are set up.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                items.isEmpty() -> NothingFound(
                    notes = notes,
                    updating = updatingTools,
                    canUpdate = MediaPreferences.useYtdlp.value,
                    onUpdateAndRetry = {
                        if (!updatingTools) {
                            updatingTools = true
                            scope.launch {
                                // Finishes even if the sheet is closed, so an update is never cut off half way
                                val result = withContext(NonCancellable) { MediaRuntime.updateYtdlp(context) }
                                updatingTools = false
                                result.onSuccess {
                                    Toast.makeText(context, "$it. Searching again…", Toast.LENGTH_SHORT).show()
                                    runNonce++
                                }.onFailure {
                                    Toast.makeText(context, it.message ?: "Couldn't update the video tools", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }
                )

                else -> {
                    if (items.size > 1) {
                        Text(
                            "${items.size} videos on this page",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items.forEachIndexed { i, it ->
                                val sel = i == selectedItem
                                Surface(
                                    onClick = { selectedItem = i },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (sel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = if (sel) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        it.title.ifBlank { "Video ${i + 1}" }.take(28),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    val itemIndex = selectedItem.coerceIn(0, items.lastIndex)
                    val item = items[itemIndex]
                    MediaItemChooser(
                        item = item,
                        stateKey = "${item.pageUrl}|$itemIndex",
                        onDownload = { format, title, container ->
                            val req = MediaDownloadRequest(
                                title = title,
                                format = format,
                                item = item,
                                cookies = cookies,
                                userAgent = userAgent,
                                refererUrl = null,
                                container = container
                            )
                            runCatching { DownloadManagerCore.enqueueMediaDownload(context, req) }
                                .onSuccess { onQueued(title) }
                                .onFailure { Toast.makeText(context, "Couldn't start the download. Please try again.", Toast.LENGTH_LONG).show() }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun NothingFound(
    notes: List<String>,
    updating: Boolean,
    canUpdate: Boolean,
    onUpdateAndRetry: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("No downloadable video found", style = MaterialTheme.typography.titleMedium)
            notes.forEach {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                "Tip: open the page in Getter's browser and press play. Getter picks up the video as the page loads it, even on sites it doesn't officially support.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (canUpdate) {
                Text(
                    "Websites change often. If this keeps failing, updating the video tools may fix it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onUpdateAndRetry, enabled = !updating) {
                    if (updating) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Updating…", maxLines = 1, softWrap = false)
                    } else {
                        Icon(Icons.Default.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Update video tools and retry", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaItemChooser(
    item: MediaItem,
    /** Same for the quick list and the final list of the same video, so choices survive the update */
    stateKey: String,
    onDownload: (MediaFormat, String, String) -> Unit
) {
    if (item.drmProtected && item.formats.isEmpty()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                Spacer(Modifier.width(12.dp))
                Text(
                    "This video is protected with DRM (like Netflix or Disney+) and can't be downloaded.",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        return
    }
    val prefContainer by MediaPreferences.container.collectAsStateWithLifecycle()
    val prefAudio by MediaPreferences.audioFormat.collectAsStateWithLifecycle()
    var showAll by remember(stateKey) { mutableStateOf(false) }
    val recommended = remember(item) { MediaExtractor.recommended(item) }
    val shown = remember(item, showAll) { (if (showAll) item.formats else recommended).distinctBy { it.id } }
    // The user's pick, kept when the list is refreshed (by id; the default when it's gone)
    var pickedId by remember(stateKey) { mutableStateOf<String?>(null) }
    val selected = remember(item, pickedId) {
        item.formats.firstOrNull { it.id == pickedId } ?: MediaExtractor.defaultChoice(recommended)
    }
    var title by remember(stateKey) { mutableStateOf(item.title.trim().take(150)) }
    var titleEdited by remember(stateKey) { mutableStateOf(false) }
    // A better title arrived (the site's own, after the quick list): take it unless the user typed one
    LaunchedEffect(item.title) { if (!titleEdited) title = item.title.trim().take(150) }
    var videoContainer by remember(stateKey) { mutableStateOf(prefContainer) }
    var audioMp3 by remember(stateKey) { mutableStateOf(prefAudio == AudioOutputFormat.MP3) }

    OutlinedTextField(
        value = title,
        onValueChange = { title = it; titleEdited = true },
        label = { Text("File name") },
        singleLine = true,
        supportingText = {
            val d = formatDuration(item.durationSec)
            val src = if (item.extractor.isNotBlank() && !item.extractor.equals("generic", true)) item.extractor else null
            Text(listOfNotNull(d.ifBlank { null }, src).joinToString(" · "))
        },
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(6.dp))

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 340.dp)
    ) {
        val video = shown.filterNot { it.isAudioOnly }
        val audio = shown.filter { it.isAudioOnly }
        if (video.isNotEmpty()) {
            item { SectionLabel("Video") }
            items(video, key = { "v_" + it.id }) { f ->
                FormatRow(f, selected?.id == f.id) { pickedId = f.id }
            }
        }
        if (audio.isNotEmpty()) {
            item { SectionLabel("Audio only") }
            items(audio, key = { "a_" + it.id }) { f ->
                FormatRow(f, selected?.id == f.id) { pickedId = f.id }
            }
        }
        if (item.formats.size > recommended.size) {
            item {
                TextButton(onClick = { showAll = !showAll }) {
                    Text(if (showAll) "Show recommended options" else "Show all ${item.formats.size} options", maxLines = 1)
                }
            }
        }
    }

    val sel = selected
    Spacer(Modifier.height(8.dp))
    if (sel != null) {
        val isAudio = sel.isAudioOnly
        val needsAssembly = sel.mode != null
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (isAudio) "Save as" else "Format",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.width(72.dp)
            )
            if (isAudio) {
                val options = listOf(false to "Original", true to "MP3")
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    options.forEachIndexed { i, (mp3, label) ->
                        SegmentedButton(
                            selected = audioMp3 == mp3,
                            onClick = { audioMp3 = mp3 },
                            shape = SegmentedButtonDefaults.itemShape(i, options.size),
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                }
            } else if (needsAssembly) {
                val options = listOf("mp4" to "MP4", "mkv" to "MKV")
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    options.forEachIndexed { i, (c, label) ->
                        SegmentedButton(
                            selected = videoContainer == c,
                            onClick = { videoContainer = c },
                            shape = SegmentedButtonDefaults.itemShape(i, options.size),
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                }
            } else {
                Text(
                    "${sel.ext.uppercase(Locale.ROOT)} (original file)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    Button(
        enabled = sel != null && title.isNotBlank(),
        onClick = {
            val f = sel ?: return@Button
            val (format, container) = resolveChoice(f, videoContainer, audioMp3)
            onDownload(format, title.trim(), container)
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
    ) {
        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        val label = sel?.let { listOfNotNull(it.qualityLabel, sizeLabel(it)).joinToString(" · ") }.orEmpty()
        Text(if (label.isBlank()) "Download" else "Download $label", maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The format and output container for a choice (MP3 audio from a plain file needs the media engine). */
private fun resolveChoice(f: MediaFormat, videoContainer: String, audioMp3: Boolean): Pair<MediaFormat, String> {
    if (f.isAudioOnly) {
        if (audioMp3) {
            val mode = f.mode ?: MediaDownloadMode.HTTP
            return f.copy(mode = mode) to "mp3"
        }
        val ext = when {
            f.mode == null -> f.ext
            f.mode == MediaDownloadMode.HLS -> "m4a"
            f.acodec?.startsWith("opus", true) == true -> "opus"
            f.acodec?.startsWith("mp4a", true) == true -> "m4a"
            else -> f.ext.ifBlank { "m4a" }
        }
        return f to ext
    }
    if (f.mode == null) return f to f.ext.ifBlank { "mp4" }
    return f to videoContainer
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun FormatRow(f: MediaFormat, selected: Boolean, onSelect: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(vertical = 4.dp)
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(10.dp))
        if (f.isAudioOnly) {
            Icon(Icons.Default.Audiotrack, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(f.qualityLabel, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1)
            val detail = listOfNotNull(
                f.codecLabel.takeIf { it.isNotBlank() },
                f.note?.takeIf { it.isNotBlank() && !it.equals(f.qualityLabel, true) },
                if (f.mode == MediaDownloadMode.YTDLP) "from the site" else null
            ).joinToString(" · ")
            if (detail.isNotBlank()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        sizeLabel(f)?.let {
            Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
        }
    }
}

// =================================================================== Settings

@Composable
fun mediaSettingsSummary(): String {
    val state by MediaRuntime.state.collectAsStateWithLifecycle()
    val quality by MediaPreferences.preferredQuality.collectAsStateWithLifecycle()
    val status = if (state.ytdlpVersion != null) "Ready" else "Sets up on first use"
    return "$status · ${quality.label}"
}

@Composable
fun MediaSettingsPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { MediaPreferences.init(context) }
    val state by MediaRuntime.state.collectAsStateWithLifecycle()
    val sniffer by MediaPreferences.snifferEnabled.collectAsStateWithLifecycle()
    val useYtdlp by MediaPreferences.useYtdlp.collectAsStateWithLifecycle()
    val useBrowserCookies by MediaPreferences.useBrowserCookies.collectAsStateWithLifecycle()
    val autoUpdate by MediaPreferences.autoUpdateYtdlp.collectAsStateWithLifecycle()
    val channel by MediaPreferences.channel.collectAsStateWithLifecycle()
    val quality by MediaPreferences.preferredQuality.collectAsStateWithLifecycle()
    val container by MediaPreferences.container.collectAsStateWithLifecycle()
    val audioFormat by MediaPreferences.audioFormat.collectAsStateWithLifecycle()
    val connections by MediaPreferences.segmentConnections.collectAsStateWithLifecycle()
    val preferH264 by MediaPreferences.preferH264.collectAsStateWithLifecycle()
    var showInfo by remember { mutableStateOf(false) }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text("What are yt-dlp and FFmpeg?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "yt-dlp finds the real video behind a web page. It's what lets Getter list every quality " +
                            "on sites like YouTube, Vimeo or Reddit. Websites change often, so it needs regular updates.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "FFmpeg handles video and audio files. Getter uses it to join a video and its sound into one " +
                            "file, and to turn audio into MP3.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "Both are free, open-source tools that run on your phone. They set themselves up the first " +
                            "time you need them, so you don't have to do anything unless you want to change the options below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text("Got it") } }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Engine status + update
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Video tools", style = MaterialTheme.typography.titleSmall)
                            IconButton(onClick = { showInfo = true }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    Icons.Outlined.Info,
                                    contentDescription = "What are yt-dlp and FFmpeg?",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Text(
                            when {
                                state.initializing -> "Setting up…"
                                state.ytdlpVersion != null -> "yt-dlp version ${state.ytdlpVersion}"
                                state.initError != null -> state.initError!!
                                else -> "Sets itself up the first time it's needed"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.initError != null && !state.ytdlpReady) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            if (state.ffmpegReady) "FFmpeg ready" else "FFmpeg included",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (state.updating || state.initializing) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    } else if (!state.ytdlpReady) {
                        OutlinedButton(onClick = { scope.launch { MediaRuntime.ensureReady(context) } }) {
                            Text("Set up", maxLines = 1, softWrap = false)
                        }
                    } else {
                        Button(onClick = {
                            scope.launch {
                                val r = MediaRuntime.updateYtdlp(context, channel)
                                Toast.makeText(context, r.fold({ it }, { it.message ?: "Update failed" }), Toast.LENGTH_LONG).show()
                            }
                        }) {
                            Icon(Icons.Default.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Update", maxLines = 1, softWrap = false)
                        }
                    }
                }
                state.lastUpdateMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("Which updates to get", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    YtdlpChannel.entries.forEachIndexed { i, c ->
                        SegmentedButton(
                            selected = channel == c,
                            onClick = { MediaPreferences.setChannel(c) },
                            shape = SegmentedButtonDefaults.itemShape(i, YtdlpChannel.entries.size),
                            label = { Text(c.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
                Text(channel.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SettingSwitch(
                    "Keep video tools up to date",
                    "Checks every few days. Sites change often, and updates keep downloads working",
                    autoUpdate
                ) { MediaPreferences.setAutoUpdateYtdlp(it) }
            }
        }

        SettingSwitch(
            "Detect videos in the browser",
            "Shows a Download video button when a page plays a video, even on sites Getter doesn't directly support",
            sniffer
        ) { MediaPreferences.setSnifferEnabled(it) }
        SettingSwitch(
            "Smart lookup for popular sites (yt-dlp)",
            "Real titles and every quality on 1800+ sites (YouTube, Vimeo, X, Reddit…). Turn off to use only what the browser detects",
            useYtdlp
        ) { MediaPreferences.setUseYtdlp(it) }
        SettingSwitch(
            "Use my browser sign-in",
            "Lets downloads use the sites you're signed in to in Getter's browser, for members-only or age-restricted videos. It is only shared with the site you download from. Turn off to download without signing in",
            useBrowserCookies
        ) { MediaPreferences.setUseBrowserCookies(it) }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Preferred quality
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Preferred quality", style = MaterialTheme.typography.titleSmall)
                Text("Chosen by default when the download list opens", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            var open by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { open = true }) { Text(quality.label, maxLines = 1, softWrap = false) }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    PreferredQuality.entries.forEach { q ->
                        DropdownMenuItem(text = { Text(q.label) }, onClick = { MediaPreferences.setPreferredQuality(q); open = false })
                    }
                }
            }
        }

        Text("Video file type", style = MaterialTheme.typography.titleSmall)
        Text(
            "Used when a video's picture and sound have to be joined into one file",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            // Short labels so they fit on small phones; what each one means is spelled out below
            listOf("mp4" to "MP4", "mkv" to "MKV").forEachIndexed { i, (c, label) ->
                SegmentedButton(
                    selected = container == c,
                    onClick = { MediaPreferences.setContainer(c) },
                    shape = SegmentedButtonDefaults.itemShape(i, 2),
                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
        Text(
            if (container == "mkv") "Holds any video and sound format; some players can't open it"
            else "Plays everywhere: phones, TVs and editors",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text("Audio-only downloads", style = MaterialTheme.typography.titleSmall)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            AudioOutputFormat.entries.forEachIndexed { i, a ->
                SegmentedButton(
                    selected = audioFormat == a,
                    onClick = { MediaPreferences.setAudioFormat(a) },
                    shape = SegmentedButtonDefaults.itemShape(i, AudioOutputFormat.entries.size),
                    label = { Text(a.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
        Text(audioFormat.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SettingSwitch(
            "Prefer the most compatible video (H.264)",
            "At the same quality, picks H.264 over VP9 / AV1 so it plays on every phone, TV and editor",
            preferH264
        ) { MediaPreferences.setPreferH264(it) }

        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Parallel connections", style = MaterialTheme.typography.titleSmall)
                    Text("How many pieces of a video download at once. More is faster, but some sites limit it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("$connections", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            var sliderValue by remember(connections) { mutableStateOf(connections.toFloat()) }
            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { MediaPreferences.setSegmentConnections(sliderValue.toInt()) },
                valueRange = 1f..16f,
                steps = 14
            )
        }
    }
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Switch) { onChange(!checked) }
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
