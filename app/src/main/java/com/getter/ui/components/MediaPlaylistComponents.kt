package com.getter.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.tr
import com.getter.media.AudioOutputFormat
import com.getter.media.MediaPlaylist
import com.getter.media.MediaPlaylistEntry
import com.getter.media.MediaClip
import com.getter.media.MediaPlaylistOptions
import com.getter.media.MediaPlaylists
import com.getter.media.MediaPreferences
import com.getter.media.PreferredQuality
import java.util.Locale

// Adding this many downloads at once asks first.

/** What was picked in one playlist; kept while the sheet is open, so opening a video and coming back keeps it. */
@Stable
class PlaylistPicks(selected: Set<String>, maxHeight: Int, audioOnly: Boolean, videoContainer: String, audioFormat: AudioOutputFormat) {
    var selected by mutableStateOf(selected)
    var maxHeight by mutableIntStateOf(maxHeight)
    var audioOnly by mutableStateOf(audioOnly)
    var videoContainer by mutableStateOf(videoContainer)
    var audioFormat by mutableStateOf(audioFormat)
    var useFolder by mutableStateOf(true)
    var numberFiles by mutableStateOf(true)
    var clip by mutableStateOf<MediaClip?>(null)
}

private fun playlistDuration(sec: Double): String {
    if (sec <= 0) return ""
    val s = sec.toLong()
    val h = s / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, r) else "%d:%02d".format(Locale.ROOT, m, r)
}

/** Offer shown above a single video when the link also names a playlist. */
@Composable
fun PlaylistOfferCard(
    knownCount: Int?,
    loading: Boolean,
    onShow: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
        ) {
            Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                if (knownCount != null) tr("Playlist · {0} videos", knownCount) else tr("This video is part of a playlist"),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
                maxLines = 2
            )
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
            } else {
                TextButton(onClick = onShow) { Text(tr("Show playlist"), maxLines = 1, softWrap = false) }
            }
        }
    }
}

/**
 * Lists a playlist with a checkbox per video and one quality / format choice for all of them.
 * Nested lists (a channel's tabs) open in place; the tune button picks quality for one video.
 */
@Composable
fun PlaylistPanel(
    playlist: MediaPlaylist,
    canGoBack: Boolean,
    openingUrl: String?,
    // Picks per playlist link, owned by the sheet.
    picksStore: MutableMap<String, PlaylistPicks>,
    loadingMore: Boolean,
    // Adding the picked videos to the queue is under way.
    adding: Boolean,
    onLoadMore: () -> Unit,
    onBack: () -> Unit,
    onOpenList: (MediaPlaylistEntry) -> Unit,
    onOpenVideo: (MediaPlaylistEntry) -> Unit,
    onDownload: (List<MediaPlaylistEntry>, MediaPlaylistOptions, startNow: Boolean) -> Unit
) {
    val prefContainer by MediaPreferences.container.collectAsStateWithLifecycle()
    val prefAudio by MediaPreferences.audioFormat.collectAsStateWithLifecycle()
    val prefQuality by MediaPreferences.preferredQuality.collectAsStateWithLifecycle()
    val picks = remember(playlist) {
        picksStore.getOrPut(playlist.pageUrl) {
            PlaylistPicks(
                selected = playlist.downloadable.map { it.url }.toSet(),
                maxHeight = prefQuality.maxHeight.coerceAtLeast(0),
                audioOnly = prefQuality == PreferredQuality.AUDIO,
                videoContainer = prefContainer,
                audioFormat = prefAudio
            )
        }
    }
    var selected by picks::selected
    var maxHeight by picks::maxHeight
    var audioOnly by picks::audioOnly
    var videoContainer by picks::videoContainer
    var audioFormat by picks::audioFormat
    var useFolder by picks::useFolder
    var numberFiles by picks::numberFiles
    var clip by picks::clip
    var confirmCount by remember(playlist) { mutableStateOf<Int?>(null) }
    var confirmStartNow by remember(playlist) { mutableStateOf(true) }

    val videos = playlist.videos
    val pickable = playlist.downloadable
    val pickedEntries = pickable.filter { it.url in selected }

    fun options() = MediaPlaylistOptions.of(maxHeight, audioOnly, videoContainer, audioFormat, useFolder, numberFiles, clip)

    // The options and button sit below the list; on short screens the panel scrolls so they stay reachable.
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (canGoBack) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back"))
                }
            } else {
                Icon(
                    Icons.AutoMirrored.Filled.PlaylistPlay,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 10.dp)
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    playlist.title.ifBlank { tr("Playlist") },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val total = playlistDuration(MediaPlaylists.totalDurationSec(videos))
                val countText = when {
                    !playlist.truncated -> tr("{0} videos", videos.size)
                    playlist.totalCount > videos.size -> tr("{0} of {1} videos", videos.size, playlist.totalCount)
                    else -> tr("First {0} videos", videos.size)
                }
                Text(
                    listOfNotNull(countText, total.ifBlank { null }, playlist.uploader).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (pickable.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr("{0} of {1} selected", pickedEntries.size, pickable.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = {
                    selected = if (pickedEntries.size == pickable.size) emptySet() else pickable.map { it.url }.toSet()
                }) {
                    Text(if (pickedEntries.size == pickable.size) tr("Select none") else tr("Select all"), maxLines = 1)
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
        ) {
            items(playlist.entries, key = { it.url }) { entry ->
                if (entry.isPlaylist) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = openingUrl == null) { onOpenList(entry) }
                            .padding(vertical = 10.dp, horizontal = 4.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            entry.title.ifBlank { tr("Playlist") },
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (openingUrl == entry.url) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = tr("Open"))
                        }
                    }
                } else {
                    val checked = entry.url in selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = entry.available) {
                                selected = if (checked) selected - entry.url else selected + entry.url
                            }
                    ) {
                        Checkbox(
                            checked = checked && entry.available,
                            enabled = entry.available,
                            onCheckedChange = { on -> selected = if (on) selected + entry.url else selected - entry.url }
                        )
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            Text(
                                "${entry.index}. " + entry.title.ifBlank { tr("Video {0}", entry.index) },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (entry.available) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val detail = if (!entry.available) tr("Unavailable") else playlistDuration(entry.durationSec)
                            if (detail.isNotBlank()) {
                                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (entry.available) {
                            IconButton(onClick = { onOpenVideo(entry) }) {
                                Icon(Icons.Default.Tune, contentDescription = tr("Choose quality for this video"), modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
            if (playlist.nextStart != null) {
                item(key = "load-more") {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    ) {
                        if (loadingMore) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(tr("Loading more videos…"), style = MaterialTheme.typography.bodyMedium)
                        } else {
                            val left = playlist.totalCount - videos.size
                            TextButton(onClick = onLoadMore) {
                                Text(
                                    if (left > 0) tr("Load more ({0} left)", left) else tr("Load more"),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        if (pickable.isEmpty()) {
            if (videos.isNotEmpty()) {
                Text(
                    tr("None of these videos can be downloaded"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        } else {
            Spacer(Modifier.height(8.dp))
            QualityPicker(
                maxHeight = maxHeight,
                audioOnly = audioOnly,
                videoContainer = videoContainer,
                audioFormat = audioFormat,
                onQuality = { height, audio ->
                    audioOnly = audio
                    if (!audio) maxHeight = height
                },
                onVideoContainer = { videoContainer = it },
                onAudioFormat = { audioFormat = it }
            )
            CheckRow(tr("Save in a folder named after the playlist"), useFolder) { useFolder = it }
            CheckRow(tr("Number files in playlist order"), numberFiles) { numberFiles = it }
            ClipButton(clip, videoSec = 0, loadsAll = false, forSeveral = true) { clip = it }
            Spacer(Modifier.height(6.dp))
            VideoDownloadButtons(
                label = when {
                    adding -> tr("Adding downloads…")
                    pickedEntries.size == 1 -> tr("Download 1 video")
                    else -> tr("Download {0} videos", pickedEntries.size)
                },
                enabled = pickedEntries.isNotEmpty() && !adding,
                isBusy = adding
            ) { startNow ->
                if (pickedEntries.size > MediaPlaylists.MANY_ENTRIES) {
                    confirmStartNow = startNow
                    confirmCount = pickedEntries.size
                } else {
                    onDownload(pickedEntries, options(), startNow)
                }
            }
        }
    }

    confirmCount?.let { n ->
        AlertDialog(
            onDismissRequest = { confirmCount = null },
            title = { Text(tr("Add {0} downloads?", n)) },
            text = if (confirmStartNow) ({ Text(tr("They wait in the download queue and run a few at a time.")) }) else null,
            confirmButton = {
                TextButton(onClick = {
                    confirmCount = null
                    onDownload(pickedEntries, options(), confirmStartNow)
                }) { Text(tr("Add")) }
            },
            dismissButton = { TextButton(onClick = { confirmCount = null }) { Text(tr("Cancel")) } }
        )
    }
}

/** One quality and format for several videos. */
@Composable
internal fun QualityPicker(
    maxHeight: Int,
    audioOnly: Boolean,
    videoContainer: String,
    audioFormat: AudioOutputFormat,
    onQuality: (maxHeight: Int, audioOnly: Boolean) -> Unit,
    onVideoContainer: (String) -> Unit,
    onAudioFormat: (AudioOutputFormat) -> Unit
) {
    val preferred by MediaPreferences.preferredQuality.collectAsStateWithLifecycle()
    val heights = remember(preferred) {
        (listOf(1080, 720, 480, 360) + preferred.maxHeight).filter { it > 0 }.distinct().sortedDescending()
    }
    // The usual color of a chosen chip can hardly be seen in a window.
    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primary,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimary
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        (listOf(0) + heights).forEach { h ->
            FilterChip(
                selected = !audioOnly && maxHeight == h,
                onClick = { onQuality(h, false) },
                colors = chipColors,
                label = { Text(if (h == 0) tr("Best") else "${h}p", maxLines = 1) }
            )
        }
        FilterChip(
            selected = audioOnly,
            onClick = { onQuality(maxHeight, true) },
            colors = chipColors,
            label = { Text(tr("Audio only"), maxLines = 1) }
        )
    }
    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (audioOnly) tr("Save as") else tr("Format"),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.width(72.dp)
        )
        val choices = if (audioOnly) AudioOutputFormat.entries.map { it.label } else listOf("MP4", "MKV")
        val selected = if (audioOnly) audioFormat.ordinal else (if (videoContainer == "mkv") 1 else 0)
        SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
            choices.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = selected == i,
                    onClick = { if (audioOnly) onAudioFormat(AudioOutputFormat.entries[i]) else onVideoContainer(if (i == 1) "mkv" else "mp4") },
                    shape = SegmentedButtonDefaults.itemShape(i, choices.size),
                    label = { AutoFitText(label) }
                )
            }
        }
    }
    if (audioOnly) {
        Text(audioFormat.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
