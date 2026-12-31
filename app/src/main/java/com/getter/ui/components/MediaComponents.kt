package com.getter.ui.components

import android.content.Context
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.round
import com.getter.core.DuplicateMatch
import com.getter.core.UserPreferencesManager
import com.getter.core.cleanMediaTitle
import com.getter.core.clipOf
import com.getter.core.findExistingMediaDuplicate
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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.DownloadManagerCore
import com.getter.core.MdmFileUtils
import com.getter.media.AudioOutputFormat
import com.getter.media.MediaClip
import com.getter.media.MediaDownloadMode
import com.getter.media.MediaDownloadRequest
import com.getter.media.MediaExtractor
import com.getter.media.MediaFormat
import com.getter.media.MediaItem
import com.getter.media.MediaPlaylist
import com.getter.media.MediaPlaylists
import com.getter.media.MediaPreferences
import com.getter.media.MediaRuntime
import com.getter.media.MediaSounds
import com.getter.media.SongFiles
import com.getter.media.PreferredQuality
import com.getter.media.MediaSubtitle
import com.getter.media.MediaSubtitles
import com.getter.media.SniffedMedia
import com.getter.media.YtdlpChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import java.util.Locale
import com.getter.core.enqueueMediaDownload
import com.getter.core.enqueueMediaPlaylist
import com.getter.core.refreshMediaTaskFromPicker
import com.getter.core.tr
import com.getter.core.trDynamic

@Composable
fun MediaDetectedButton(
    visible: Boolean,
    count: Int,
    onClick: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier
) {
    // It can cover a page's own buttons, so it can be dragged away. It stays where it was put.
    var dragged by rememberSaveable(stateSaver = OffsetSaver) { mutableStateOf(Offset.Zero) }
    // The place it has by itself, and how far it can go from there to the left and up.
    var room by remember { mutableStateOf(Offset.Zero) }
    fun inside(offset: Offset) = Offset(offset.x.coerceIn(-room.x, 0f), offset.y.coerceIn(-room.y, 0f))
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.8f),
        exit = fadeOut() + scaleOut(targetScale = 0.8f),
        modifier = modifier
            .onPlaced { room = it.positionInParent().let { at -> Offset(at.x.coerceAtLeast(0f), at.y.coerceAtLeast(0f)) } }
            // After turning the phone there may be less room.
            .offset { inside(dragged).round() }
            .pointerInput(Unit) {
                detectDragGestures { change, amount ->
                    change.consume()
                    dragged = inside(inside(dragged) + amount)
                }
            }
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
                modifier = Modifier.padding(start = 16.dp)
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    text = if (count > 1) tr("Download video ({0})", count) else tr("Download video"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
                IconButton(onClick = onHide, modifier = Modifier.size(42.dp)) {
                    Icon(Icons.Default.Close, contentDescription = tr("Hide"), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

private val OffsetSaver = listSaver<Offset, Float>(save = { listOf(it.x, it.y) }, restore = { Offset(it[0], it[1]) })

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

@Composable
fun MediaFinderSheet(
    pageUrl: String,
    pageTitle: String,
    sniffed: () -> List<SniffedMedia>,
    pageSubtitles: () -> List<MediaSubtitle> = { emptyList() },
    cookies: String?,
    userAgent: String?,
    onDismiss: () -> Unit,
    // startNow is false for a video that is kept for later.
    onQueued: (title: String, startNow: Boolean) -> Unit,
    // From an Incognito tab: lookups and downloads use only [cookies], never the normal browser's.
    isIncognito: Boolean = false,
    // Opened from a page in Getter's browser, not with a pasted link.
    inBrowser: Boolean = true,
    // Shows a page in Getter's browser, where a video is found once it plays.
    onOpenPage: ((url: String) -> Unit)? = null,
    // A search that "Download without asking" has begun. Without it, that begins one in place of this window.
    running: QuickVideo? = null
) {
    val context = LocalContext.current
    val isQuick = remember { running == null && QuickVideos.isOn(context) }
    if (isQuick) {
        LaunchedEffect(Unit) {
            QuickVideos.start(context, VideoSearch(pageUrl, pageTitle, sniffed(), pageSubtitles(), cookies, userAgent, isIncognito, inBrowser))
            onDismiss()
        }
        return
    }
    val answer = running?.question as? QuickVideo.Question.Pick
    var duplicate by remember { mutableStateOf<Triple<DuplicateMatch, MediaDownloadRequest, Boolean>?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var runNonce by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var refining by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf(tr("Looking for videos…")) }
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var notes by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedItem by remember { mutableIntStateOf(0) }
    var updatingTools by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Playlist: the list shown, the lists it was opened from, and one video opened from it to pick its quality.
    var playlist by remember { mutableStateOf(answer?.outcome?.playlist) }
    var playlistBack by remember { mutableStateOf<List<MediaPlaylist>>(emptyList()) }
    var showPlaylist by remember { mutableStateOf(answer?.outcome?.playlist != null && answer.outcome.items.isEmpty()) }
    var openingPlaylistUrl by remember { mutableStateOf<String?>(null) }
    var focusUrl by remember { mutableStateOf<String?>(null) }
    var focusTitle by remember { mutableStateOf("") }
    val outcomes = remember { mutableMapOf<String, MediaExtractor.Outcome>().apply { answer?.let { put("$pageUrl|0", it.outcome) } } }
    val playlistPicks = remember { mutableMapOf<String, PlaylistPicks>() }
    var loadMoreFrom by remember { mutableStateOf<Int?>(null) }
    var addingPlaylist by remember { mutableStateOf(false) }
    val targetUrl = focusUrl ?: pageUrl
    val preferredQuality by MediaPreferences.preferredQuality.collectAsStateWithLifecycle()
    val refreshingId by DownloadManagerCore.refreshingTaskId.collectAsStateWithLifecycle()
    val isPreferredMissing = answer?.isQualityMissing == true

    fun download(
        item: MediaItem,
        format: MediaFormat,
        title: String,
        container: String,
        subtitles: List<MediaSubtitle>,
        clip: MediaClip?,
        startNow: Boolean = true
    ) {
        val req = MediaDownloadRequest(
            title = title,
            format = format,
            item = item,
            cookies = cookies,
            userAgent = userAgent,
            refererUrl = null,
            container = container,
            incognito = isIncognito,
            subtitles = subtitles,
            subtitleFiles = MediaPreferences.subtitleFiles,
            clip = clip
        )
        // A video download whose link is being refreshed takes this pick instead of a
        // second download being added.
        val refreshId = DownloadManagerCore.refreshingTaskId.value
        val refreshed = refreshId != null && runCatching {
            DownloadManagerCore.refreshMediaTaskFromPicker(context, refreshId, req)
        }.getOrDefault(false)
        if (refreshed) {
            Toast.makeText(context, tr("Link refreshed & resumed"), Toast.LENGTH_SHORT).show()
            onDismiss()
            return
        }
        val existing = if (UserPreferencesManager.smartDuplicateDetection.value) {
            DownloadManagerCore.findExistingMediaDuplicate(req)
        } else null
        if (existing != null) duplicate = Triple(existing, req, startNow) else queueVideo(context, req, startNow, onQueued)
    }

    LaunchedEffect(targetUrl, runNonce) {
        val cacheKey = "$targetUrl|$runNonce"
        outcomes[cacheKey]?.let { cached ->
            items = cached.items
            notes = cached.notes
            selectedItem = 0
            loading = false
            refining = false
            return@LaunchedEffect
        }
        val isPage = focusUrl == null
        loading = true
        refining = false
        stage = tr("Looking for videos…")
        val showEarly = { early: MediaExtractor.Outcome ->
            items = early.items
            notes = early.notes
            selectedItem = 0
            loading = false
            refining = true
        }
        val outcome = try {
            if (running != null && isPage && runNonce == 0) {
                val earlyJob = launch { showEarly(running.search.early.filterNotNull().first()) }
                running.search.full.await().also { earlyJob.cancel() }
            } else {
                MediaExtractor.extract(
                    context,
                    MediaExtractor.Request(
                        pageUrl = targetUrl,
                        pageTitle = if (isPage) pageTitle else focusTitle,
                        sniffed = if (isPage) sniffed() else emptyList(),
                        cookies = cookies,
                        userAgent = userAgent,
                        referer = null,
                        incognito = isIncognito,
                        inBrowser = inBrowser && isPage,
                        pageSubtitles = if (isPage) pageSubtitles() else emptyList()
                    ),
                    onStage = { msg -> stage = msg },
                    onPartial = showEarly
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MediaExtractor.Outcome(emptyList(), listOf(tr("Couldn't read this page. Check your connection and tap Search again.")))
        }
        if (refining) {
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
        outcomes[cacheKey] = outcome
        if (isPage && outcome.playlist != null) {
            playlist = outcome.playlist
            playlistBack = emptyList()
            if (outcome.items.isEmpty()) showPlaylist = true
        }
        loading = false
        refining = false
    }

    LaunchedEffect(loadMoreFrom) {
        val start = loadMoreFrom ?: return@LaunchedEffect
        val listed = playlist
        if (listed == null) {
            loadMoreFrom = null
            return@LaunchedEffect
        }
        val result = try {
            MediaExtractor.extractPlaylist(
                context,
                listed.pageUrl,
                MediaExtractor.Request(pageUrl = listed.pageUrl, cookies = cookies, userAgent = userAgent, incognito = isIncognito),
                start
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MediaExtractor.PlaylistOutcome(null, "Couldn't read this page. Check your connection and tap Search again.")
        }
        val page = result.playlist
        if (page != null) {
            val merged = MediaPlaylists.append(listed, page)
            // Everything was ticked: keep it that way for the new videos too.
            playlistPicks[listed.pageUrl]?.let { picks ->
                if (picks.selected.size >= listed.downloadable.size) {
                    picks.selected = picks.selected + merged.downloadable.map { it.url }
                }
            }
            if (playlist == listed) playlist = merged
        } else {
            Toast.makeText(context, trDynamic(result.error ?: "No playlist was found at this link"), Toast.LENGTH_LONG).show()
        }
        loadMoreFrom = null
    }

    LaunchedEffect(openingPlaylistUrl) {
        val listUrl = openingPlaylistUrl ?: return@LaunchedEffect
        val result = try {
            MediaExtractor.extractPlaylist(
                context,
                listUrl,
                MediaExtractor.Request(pageUrl = listUrl, cookies = cookies, userAgent = userAgent, incognito = isIncognito)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MediaExtractor.PlaylistOutcome(null, "Couldn't read this page. Check your connection and tap Search again.")
        }
        val found = result.playlist
        if (found != null) {
            val current = playlist
            if (showPlaylist && current != null) playlistBack = playlistBack + current
            playlist = found
            showPlaylist = true
        } else {
            Toast.makeText(context, trDynamic(result.error ?: "No playlist was found at this link"), Toast.LENGTH_LONG).show()
        }
        openingPlaylistUrl = null
    }

    duplicate?.let { (match, request, startNow) ->
        DuplicateDownloadConfirmDialog(
            duplicateMatch = match,
            onDismiss = { duplicate = null },
            onDownloadAnyway = {
                duplicate = null
                queueVideo(context, request, startNow, onQueued)
            }
        )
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
                    Text(tr("Download video"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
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
                        Text(tr("Search again"), maxLines = 1, softWrap = false)
                    }
                }
            }
            if (refining) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    tr("Checking the site for more quality options…"),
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
                        Text(trDynamic(stage), style = MaterialTheme.typography.bodyLarge)
                        if (!MediaRuntime.state.collectAsStateWithLifecycle().value.ytdlpReady) {
                            Text(
                                tr("The first time takes a little longer while the video tools are set up."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                showPlaylist && playlist != null -> PlaylistPanel(
                    playlist = playlist!!,
                    canGoBack = playlistBack.isNotEmpty() || items.isNotEmpty(),
                    openingUrl = openingPlaylistUrl,
                    picksStore = playlistPicks,
                    loadingMore = loadMoreFrom != null,
                    adding = addingPlaylist,
                    onLoadMore = { if (loadMoreFrom == null) loadMoreFrom = playlist?.nextStart },
                    onBack = {
                        if (playlistBack.isNotEmpty()) {
                            playlist = playlistBack.last()
                            playlistBack = playlistBack.dropLast(1)
                        } else {
                            showPlaylist = false
                        }
                    },
                    onOpenList = { entry -> if (openingPlaylistUrl == null) openingPlaylistUrl = entry.url },
                    onOpenVideo = { entry ->
                        focusTitle = entry.title
                        focusUrl = entry.url
                        showPlaylist = false
                    },
                    onDownload = { entries, options, startNow ->
                        val shown = playlist ?: return@PlaylistPanel
                        if (addingPlaylist) return@PlaylistPanel
                        addingPlaylist = true
                        // Hundreds of downloads take a moment to add, so it's done off the main thread.
                        scope.launch {
                            val added = withContext(Dispatchers.IO) {
                                runCatching {
                                    DownloadManagerCore.enqueueMediaPlaylist(
                                        context, shown, entries, options, cookies, isIncognito, startNow
                                    )
                                }.getOrDefault(0)
                            }
                            addingPlaylist = false
                            if (added > 0) {
                                val msg = when {
                                    !startNow -> tr("Added to queue (Download Later)")
                                    added == 1 -> tr("1 video added to downloads")
                                    else -> tr("{0} videos added to downloads", added)
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                onDismiss()
                            } else {
                                Toast.makeText(context, tr("Couldn't start the download. Please try again."), Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                )

                items.isEmpty() -> Column {
                    if (focusUrl != null) {
                        TextButton(onClick = {
                            focusUrl = null
                            showPlaylist = true
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Back to playlist"), maxLines = 1)
                        }
                    } else if (playlist != null || MediaPlaylists.hasPlaylistHint(pageUrl)) {
                        PlaylistOfferCard(
                            knownCount = playlist?.videos?.size,
                            loading = openingPlaylistUrl == pageUrl,
                            onShow = { if (playlist != null) showPlaylist = true else openingPlaylistUrl = pageUrl }
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    NothingFound(
                        notes = notes,
                        inBrowser = inBrowser,
                        onOpenPage = onOpenPage?.let { open -> { open(targetUrl) } },
                        updating = updatingTools,
                        canUpdate = MediaPreferences.useYtdlp.collectAsStateWithLifecycle().value,
                        onUpdateAndRetry = {
                            if (!updatingTools) {
                                updatingTools = true
                                scope.launch {
                                    val result = withContext(NonCancellable) { MediaRuntime.updateYtdlp(context) }
                                    updatingTools = false
                                    result.onSuccess {
                                        Toast.makeText(context, tr("{0}. Searching again…", it), Toast.LENGTH_SHORT).show()
                                        runNonce++
                                    }.onFailure {
                                        Toast.makeText(context, it.message?.let { m -> trDynamic(m) } ?: tr("Couldn't update the video tools"), Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        }
                    )
                }

                else -> {
                    if (focusUrl != null) {
                        TextButton(onClick = {
                            focusUrl = null
                            showPlaylist = true
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Back to playlist"), maxLines = 1)
                        }
                        Spacer(Modifier.height(4.dp))
                    } else if (playlist != null || MediaPlaylists.hasPlaylistHint(pageUrl)) {
                        PlaylistOfferCard(
                            knownCount = playlist?.videos?.size,
                            loading = openingPlaylistUrl == pageUrl,
                            onShow = { if (playlist != null) showPlaylist = true else openingPlaylistUrl = pageUrl }
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    if (items.size > 1) {
                        Text(
                            tr("{0} videos on this page", items.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val labels = remember(items) { MediaExtractor.labelsFor(items) { tr("Video {0}", it) } }
                            labels.forEachIndexed { i, label ->
                                val sel = i == selectedItem
                                Surface(
                                    onClick = { selectedItem = i },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (sel) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = if (sel) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        label,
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
                    if (isPreferredMissing && focusUrl == null && !item.isLive) {
                        Text(
                            tr("This video isn't offered in your preferred quality ({0}). Pick another one.", preferredQuality.shortLabel),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    // With a phone on its side there isn't room for all of it.
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        MediaItemChooser(
                            item = item,
                            stateKey = "${item.pageUrl}|$itemIndex",
                            canWait = refreshingId == null,
                            firstClip = remember(refreshingId) { refreshingId?.let(DownloadManagerCore::clipOf) },
                            onDownload = { format, title, container, subtitles, clip, startNow ->
                                download(item, format, title, container, subtitles, clip, startNow)
                            }
                        )
                    }
                }
            }
        }
    }
}

/** What to say after a video was added. */
internal fun videoAddedText(title: String, startNow: Boolean): String =
    if (startNow) tr("Downloading \u201C{0}\u201D", title) else tr("Added to queue (Download Later)")

internal fun queueVideo(
    context: Context,
    request: MediaDownloadRequest,
    startNow: Boolean,
    onQueued: (title: String, startNow: Boolean) -> Unit
) {
    runCatching { DownloadManagerCore.enqueueMediaDownload(context, request, startImmediately = startNow) }
        .onSuccess { onQueued(request.title, startNow) }
        .onFailure { Toast.makeText(context, tr("Couldn't start the download. Please try again."), Toast.LENGTH_LONG).show() }
}

@Composable
private fun NothingFound(
    notes: List<String>,
    inBrowser: Boolean,
    onOpenPage: (() -> Unit)?,
    updating: Boolean,
    canUpdate: Boolean,
    onUpdateAndRetry: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("No downloadable video found"), style = MaterialTheme.typography.titleMedium)
            notes.forEach {
                Text(trDynamic(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Copy-protected: nothing below would help.
            if (!MediaExtractor.canStillWork(notes)) return@Column
            if (!inBrowser && notes.none { "Getter's browser" in it }) {
                Text(
                    tr("Tip: open the page in Getter's browser and press play. Getter picks up the video as the page loads it, even on sites it doesn't officially support."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (onOpenPage != null) {
                Button(onClick = onOpenPage) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Open page"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (canUpdate) {
                Text(
                    tr("Websites change often. If this keeps failing, updating the video tools may fix it."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onUpdateAndRetry, enabled = !updating) {
                    if (updating) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Updating…"), maxLines = 1, softWrap = false)
                    } else {
                        Icon(Icons.Default.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Update video tools and retry"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaItemChooser(
    item: MediaItem,
    stateKey: String,
    // Not while the link of a download is refreshed: that goes on right away.
    canWait: Boolean,
    // The part that the download whose link is refreshed saves.
    firstClip: MediaClip?,
    onDownload: (MediaFormat, String, String, List<MediaSubtitle>, MediaClip?, startNow: Boolean) -> Unit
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
                    tr("This video is protected with DRM (like Netflix or Disney+) and can't be downloaded."),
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
    val soundsOffered = remember(item) { (item.videoFormats + item.audioFormats.take(1)).map { MediaSounds.offered(item, it) }.maxByOrNull { it.size }.orEmpty() }
    // Empty for the usual language.
    var sounds by remember(stateKey, soundsOffered) { mutableStateOf(MediaSounds.remembered(soundsOffered, MediaPreferences.soundLanguages)) }
    val recommended = remember(item, sounds) { MediaExtractor.recommended(item, sounds) }
    val shown = remember(item, showAll, sounds) { (if (showAll) item.formats else recommended).distinctBy { it.id } }
    var pickedId by remember(stateKey) { mutableStateOf<String?>(null) }
    val selected = remember(item, pickedId, sounds) {
        item.formats.firstOrNull { it.id == pickedId } ?: MediaExtractor.defaultChoice(recommended)
    }
    var title by remember(stateKey) { mutableStateOf(fileTitleOf(item)) }
    var titleEdited by remember(stateKey) { mutableStateOf(false) }
    LaunchedEffect(item.title) { if (!titleEdited) title = fileTitleOf(item) }
    var videoContainer by remember(stateKey) { mutableStateOf(prefContainer) }
    var audioMp3 by remember(stateKey) { mutableStateOf(prefAudio == AudioOutputFormat.MP3) }
    // The site's answer, and with it the subtitles, can come after the first qualities.
    var subtitles by remember(stateKey, item.subtitles) {
        mutableStateOf(MediaSubtitles.remembered(item.subtitles, MediaPreferences.subtitleLanguages))
    }
    var subtitleFiles by remember { mutableStateOf(MediaPreferences.subtitleFiles) }
    var clip by remember(stateKey) { mutableStateOf(firstClip) }

    OutlinedTextField(
        value = title,
        onValueChange = { title = it; titleEdited = true },
        label = { Text(tr("File name")) },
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
            .heightIn(max = minOf(340.dp, (LocalConfiguration.current.screenHeightDp / 2).dp))
    ) {
        val video = shown.filterNot { it.isAudioOnly }
        val audio = shown.filter { it.isAudioOnly }
        if (video.isNotEmpty()) {
            item { SectionLabel(tr("Video")) }
            items(video, key = { "v_" + it.id }) { f ->
                FormatRow(f, selected?.id == f.id, item.isLive) { pickedId = f.id }
            }
        }
        if (audio.isNotEmpty()) {
            item { SectionLabel(tr("Audio only")) }
            items(audio, key = { "a_" + it.id }) { f ->
                FormatRow(f, selected?.id == f.id, item.isLive) { pickedId = f.id }
            }
        }
        if (item.formats.size > recommended.size) {
            item {
                TextButton(onClick = { showAll = !showAll }) {
                    Text(if (showAll) tr("Show recommended options") else tr("Show all {0} options", item.formats.size), maxLines = 1)
                }
            }
        }
    }

    val sel = selected
    Spacer(Modifier.height(8.dp))
    if (sel != null) {
        val isAudio = sel.isAudioOnly
        val needsAssembly = sel.mode != null || (subtitles.isNotEmpty() && !subtitleFiles)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (isAudio) tr("Save as") else tr("Format"),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.width(72.dp)
            )
            if (isAudio && !isPlainMp3(sel)) {
                val options = listOf(false to tr("Original"), true to "MP3")
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    options.forEachIndexed { i, (mp3, label) ->
                        SegmentedButton(
                            selected = audioMp3 == mp3,
                            onClick = { audioMp3 = mp3 },
                            shape = SegmentedButtonDefaults.itemShape(i, options.size),
                            label = { AutoFitText(label) }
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
                    tr("{0} (original file)", sel.ext.uppercase(Locale.ROOT)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        val languages = MediaSounds.offered(item, sel)
        if (languages.size > 1) {
            val current = if (isAudio) listOfNotNull(sel.sound) else MediaSounds.pick(sel, sounds).pickedSounds.ifEmpty { languages.take(1) }
            SoundButton(languages, current, onlyOne = isAudio) { picked ->
                sounds = picked
                MediaPreferences.soundLanguages = MediaSounds.toRemember(languages, picked)
                // The same kind of sound file in the new language.
                if (isAudio) {
                    pickedId = MediaExtractor.recommended(item, picked).filter { it.isAudioOnly }
                        .let { files -> files.firstOrNull { it.ext == sel.ext && it.acodec == sel.acodec } ?: files.firstOrNull() }?.id
                }
            }
        }
        if (!isAudio && item.subtitles.isNotEmpty()) {
            SubtitleButton(item.subtitles, subtitles, subtitleFiles, onAsFiles = {
                subtitleFiles = it
                MediaPreferences.subtitleFiles = it
            }) {
                subtitles = it
                MediaPreferences.subtitleLanguages = it.map { subtitle -> subtitle.language }
            }
        }
        if (item.isLive) {
            LiveOptions()
        } else {
            ClipButton(clip, item.durationSec.toInt(), loadsAll = sel.mode == MediaDownloadMode.YTDLP) { clip = it }
        }
        Spacer(Modifier.height(10.dp))
    }
    fun add(startNow: Boolean) {
        val f = sel?.let { MediaSounds.pick(it, sounds) } ?: return
        val picked = if (f.isAudioOnly) emptyList() else subtitles
        val (format, container) = resolveChoice(f, videoContainer, audioMp3, picked.isNotEmpty(), subtitleFiles, isPart = clip != null)
        onDownload(format, title.trim(), container, picked, clip, startNow)
    }
    val label = sel?.let { MediaSounds.pick(it, sounds) }?.let { listOfNotNull(it.qualityLabel, sizeLabel(it.partOf(clip))).joinToString(" · ") }.orEmpty()
    VideoDownloadButtons(
        label = when {
            item.isLive -> tr("Record {0}", sel?.qualityLabel.orEmpty())
            label.isBlank() -> tr("Download")
            else -> tr("Download {0}", label)
        },
        enabled = sel != null && title.isNotBlank(),
        canWait = canWait && !item.isLive,
        onAdd = ::add
    )
}

/** "Later" and "Download". */
@Composable
internal fun VideoDownloadButtons(
    label: String,
    enabled: Boolean,
    canWait: Boolean = true,
    isBusy: Boolean = false,
    onAdd: (startNow: Boolean) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        if (canWait) {
            OutlinedButton(
                enabled = enabled,
                onClick = { onAdd(false) },
                contentPadding = PaddingValues(horizontal = 14.dp),
                modifier = Modifier.height(52.dp)
            ) {
                Text(tr("Later"), maxLines = 1, softWrap = false)
            }
        }
        Button(
            enabled = enabled,
            onClick = { onAdd(true) },
            contentPadding = PaddingValues(horizontal = 14.dp),
            modifier = Modifier
                .weight(1f)
                .height(52.dp)
        ) {
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(8.dp))
            AutoFitText(label)
        }
    }
}

/** With the size that [clip] will have, as far as that can be told. */
private fun MediaFormat.partOf(clip: MediaClip?): MediaFormat =
    if (clip == null) this else copy(sizeBytes = clip.share?.let { (sizeBytes * it).toLong() } ?: -1L, sizeIsEstimate = true)

/** Already what "MP3" would make of it. */
private fun isPlainMp3(f: MediaFormat): Boolean = f.mode == null && f.ext.equals("mp3", ignoreCase = true)

internal fun resolveChoice(
    f: MediaFormat,
    videoContainer: String,
    audioMp3: Boolean,
    withSubtitles: Boolean,
    subtitleFiles: Boolean,
    isPart: Boolean = false
): Pair<MediaFormat, String> {
    if (f.isAudioOnly) {
        if (audioMp3 && !isPlainMp3(f)) {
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
        // Song details can only be written by Getter's own way of saving.
        val needsDetails = f.mode == null && !isPart && f.source == "yt-dlp" && MediaPreferences.songDetails.value && SongFiles.canHoldTags(ext)
        return (if (needsDetails || (isPart && f.mode == null)) f.copy(mode = MediaDownloadMode.HTTP) else f) to ext
    }
    // A plain file is saved as it is, but subtitles have to be put into it, and a part has to be cut out of it.
    if (f.mode == null && (withSubtitles || isPart)) {
        val keepsFormat = (subtitleFiles || !withSubtitles) && f.ext.lowercase(Locale.ROOT) in setOf("mp4", "mkv", "webm", "mov")
        return f.copy(mode = MediaDownloadMode.HTTP) to if (keepsFormat) f.ext else videoContainer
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
private fun FormatRow(f: MediaFormat, selected: Boolean, isLive: Boolean, onSelect: () -> Unit) {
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
                if (f.mode == MediaDownloadMode.YTDLP) tr("from the site") else null
            ).joinToString(" · ")
            if (detail.isNotBlank()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        (if (isLive) sizePerHour(f) else sizeLabel(f))?.let {
            Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
fun mediaSettingsSummary(): String {
    val state by MediaRuntime.state.collectAsStateWithLifecycle()
    val quality by MediaPreferences.preferredQuality.collectAsStateWithLifecycle()
    val status = if (state.ytdlpVersion != null) tr("Ready") else tr("Sets up on first use")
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
    val quick by MediaPreferences.quickDownload.collectAsStateWithLifecycle()
    val songDetails by MediaPreferences.songDetails.collectAsStateWithLifecycle()
    val container by MediaPreferences.container.collectAsStateWithLifecycle()
    val audioFormat by MediaPreferences.audioFormat.collectAsStateWithLifecycle()
    val connections by MediaPreferences.segmentConnections.collectAsStateWithLifecycle()
    val preferH264 by MediaPreferences.preferH264.collectAsStateWithLifecycle()
    var showInfo by remember { mutableStateOf(false) }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(tr("What are yt-dlp and FFmpeg?")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        tr("yt-dlp finds the real video behind a web page. It's what lets Getter list every quality on sites like YouTube, Vimeo or Reddit. Websites change often, so it needs regular updates."),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        tr("FFmpeg handles video and audio files. Getter uses it to join a video and its sound into one file, and to turn audio into MP3."),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        tr("Both are free, open-source tools that run on your phone. They set themselves up the first time you need them, so you don't have to do anything unless you want to change the options below."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text(tr("Got it")) } }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("Video tools"), style = MaterialTheme.typography.titleSmall)
                            IconButton(onClick = { showInfo = true }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    Icons.Outlined.Info,
                                    contentDescription = tr("What are yt-dlp and FFmpeg?"),
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Text(
                            when {
                                state.initializing -> tr("Setting up…")
                                state.ytdlpVersion != null -> tr("yt-dlp version {0}", state.ytdlpVersion)
                                state.initError != null -> state.initError!!
                                else -> tr("Sets itself up the first time it's needed")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.initError != null && !state.ytdlpReady) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            if (state.ffmpegReady) tr("FFmpeg ready") else tr("FFmpeg included"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (state.updating || state.initializing) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    } else if (!state.ytdlpReady) {
                        OutlinedButton(onClick = { scope.launch { MediaRuntime.ensureReady(context) } }) {
                            Text(tr("Set up"), maxLines = 1, softWrap = false)
                        }
                    } else {
                        Button(onClick = {
                            scope.launch {
                                val r = MediaRuntime.updateYtdlp(context, channel)
                                Toast.makeText(context, r.fold({ trDynamic(it) }, { it.message?.let { m -> trDynamic(m) } ?: tr("Update failed") }), Toast.LENGTH_LONG).show()
                            }
                        }) {
                            Icon(Icons.Default.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Update"), maxLines = 1, softWrap = false)
                        }
                    }
                }
                state.lastUpdateMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(tr("Which updates to get"), style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    YtdlpChannel.entries.forEachIndexed { i, c ->
                        SegmentedButton(
                            selected = channel == c,
                            onClick = { MediaPreferences.setChannel(c) },
                            shape = SegmentedButtonDefaults.itemShape(i, YtdlpChannel.entries.size),
                            label = { AutoFitText(c.label) }
                        )
                    }
                }
                Text(channel.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SettingSwitch(
                    tr("Keep video tools up to date"),
                    tr("Checks once a day. Sites change often, and updates keep downloads working"),
                    autoUpdate
                ) { MediaPreferences.setAutoUpdateYtdlp(it) }
            }
        }

        SettingSwitch(
            tr("Detect videos in the browser"),
            tr("Shows a Download video button when a page plays a video, even on sites Getter doesn't directly support"),
            sniffer
        ) { MediaPreferences.setSnifferEnabled(it) }
        SettingSwitch(
            tr("Smart lookup for popular sites (yt-dlp)"),
            tr("Real titles and every quality on 1800+ sites (YouTube, Vimeo, X, Reddit…). Turn off to use only what the browser detects"),
            useYtdlp
        ) { MediaPreferences.setUseYtdlp(it) }
        SettingSwitch(
            tr("Use my browser sign-in"),
            tr("Lets downloads use the sites you're signed in to in Getter's browser, for members-only or age-restricted videos. It is only shared with the site you download from. Turn off to download without signing in"),
            useBrowserCookies
        ) { MediaPreferences.setUseBrowserCookies(it) }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Preferred quality"), style = MaterialTheme.typography.titleSmall)
                Text(tr("Chosen by default when the download list opens"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            var open by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { open = true }) { Text(quality.label, maxLines = 1, softWrap = false) }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = menuMaxHeight())) {
                    PreferredQuality.entries.forEach { q ->
                        DropdownMenuItem(text = { Text(q.label) }, onClick = { MediaPreferences.setPreferredQuality(q); open = false })
                    }
                }
            }
        }

        SettingSwitch(
            tr("Download without asking"),
            tr("Starts your preferred quality right away. If a video doesn't have it, you pick one as usual"),
            quick
        ) { MediaPreferences.setQuickDownload(it) }

        Text(tr("Video file type"), style = MaterialTheme.typography.titleSmall)
        Text(
            tr("Used when a video's picture and sound have to be joined into one file"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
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
            if (container == "mkv") tr("Holds any video and sound format; some players can't open it")
            else tr("Plays everywhere: phones, TVs and editors"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(tr("Audio-only downloads"), style = MaterialTheme.typography.titleSmall)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            AudioOutputFormat.entries.forEachIndexed { i, a ->
                SegmentedButton(
                    selected = audioFormat == a,
                    onClick = { MediaPreferences.setAudioFormat(a) },
                    shape = SegmentedButtonDefaults.itemShape(i, AudioOutputFormat.entries.size),
                    label = { AutoFitText(a.label) }
                )
            }
        }
        Text(audioFormat.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        SettingSwitch(
            tr("Song details and cover"),
            tr("Writes title, artist, album and cover into sound files, for your music player"),
            songDetails
        ) { MediaPreferences.setSongDetails(it) }
        SettingSwitch(
            tr("Prefer the most compatible video (H.264)"),
            tr("At the same quality, picks H.264 over VP9 / AV1 so it plays on every phone, TV and editor"),
            preferH264
        ) { MediaPreferences.setPreferH264(it) }

        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Parallel connections"), style = MaterialTheme.typography.titleSmall)
                    Text(tr("How many pieces of a video download at once. More is faster, but some sites limit it"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("$connections", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            var sliderValue by remember(connections) { mutableFloatStateOf(connections.toFloat()) }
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
