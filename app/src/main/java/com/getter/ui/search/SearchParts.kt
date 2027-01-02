package com.getter.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.getter.core.tr
import com.getter.search.SearchCategory
import com.getter.search.SearchResult
import com.getter.search.SearchSourceId
import com.getter.ui.components.MediaPreviewLoader
import com.getter.ui.navigation.LocalTabIsShown

private const val IMAGE_PX = 480

/** A picture from the web, with the category's icon until it is there or when there is none. */
@Composable
internal fun ResultImage(result: SearchResult, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val url = result.imageUrl
    var bitmap by remember(url) { mutableStateOf(url?.let { MediaPreviewLoader.getCached("$IMAGE_PX|thumb:$it") }) }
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
                maxDimensionPx = IMAGE_PX
            )
        }
    }
    Box(contentAlignment = Alignment.Center, modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        val loaded = bitmap
        if (loaded != null) {
            Image(bitmap = loaded.asImageBitmap(), contentDescription = null, contentScale = contentScale, modifier = Modifier.fillMaxSize())
        } else {
            val kind = result.contents ?: result.category
            if (result.source == SearchSourceId.ARXIV) {
                // Papers have no cover, and a book without one looks the same.
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Article, contentDescription = null, tint = kind.color, modifier = Modifier.size(32.dp))
                    Quiet(tr("Paper"))
                }
            } else {
                Icon(kind.icon, contentDescription = null, tint = kind.color, modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
internal fun SearchField(text: String, onTextChange: (String) -> Unit, onSearch: () -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    val hint = tr("Search for any file")
    val focus = LocalFocusManager.current
    BasicTextField(
        value = text,
        onValueChange = onTextChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = {
                // Closes the keyboard, which would cover half of the results.
                focus.clearFocus()
                onSearch()
            }
        ),
        modifier = modifier.semantics { contentDescription = hint },
        decorationBox = { field ->
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(26.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(52.dp).padding(start = 16.dp, end = 4.dp)) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        if (text.isEmpty()) {
                            Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        field()
                    }
                    if (text.isNotEmpty()) {
                        IconButton(onClick = onClear) {
                            Icon(Icons.Filled.Clear, contentDescription = tr("Clear search"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    )
}

/** Round above, where the picture is; almost square below, so the text isn't cut off. */
private fun tileShape(top: Dp) = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = 3.dp, bottomEnd = 3.dp)

/** Starts the download; a spinner while the file is looked up, a tick once it has started. */
@Composable
internal fun DownloadTile(started: Boolean, busy: Boolean, title: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = !busy,
        shape = RoundedCornerShape(14.dp),
        color = if (started) scheme.tertiaryContainer else scheme.primaryContainer,
        contentColor = if (started) scheme.onTertiaryContainer else scheme.onPrimaryContainer,
        modifier = Modifier.size(48.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            when {
                busy && LocalTabIsShown.current -> CircularProgressIndicator(strokeWidth = 2.dp, color = scheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                started -> Icon(Icons.Filled.Check, contentDescription = tr("Download started"))
                else -> Icon(Icons.Filled.Download, contentDescription = tr("Download {0}", title))
            }
        }
    }
}

/** An app, a song or a torrent, with a button that downloads it without opening it first. */
@Composable
internal fun ResultRow(result: SearchResult, started: Boolean, busy: Boolean, onOpen: () -> Unit, onDownload: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(12.dp)) {
            ResultImage(result, Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)))
            Column(modifier = Modifier.weight(1f)) {
                // Songs and torrents often differ only in how their name ends.
                Text(result.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = if (result.category == SearchCategory.APPS) 1 else 2, overflow = TextOverflow.Ellipsis)
                Quiet(rowSubtitle(result))
                Quiet(rowSource(result))
            }
            DownloadTile(started, busy, result.title, onDownload)
        }
    }
}

@Composable
internal fun BookTile(result: SearchResult, started: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.clip(tileShape(10.dp)).clickable(onClick = onOpen)) {
        Box {
            ResultImage(result, Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)))
            if (started) StartedMark(Modifier.align(Alignment.TopEnd))
        }
        Spacer(Modifier.height(6.dp))
        Text(result.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Quiet(result.subtitle)
    }
}

@Composable
internal fun VideoTile(result: SearchResult, started: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.clip(tileShape(14.dp)).clickable(onClick = onOpen)) {
        Box {
            ResultImage(result, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)))
            result.durationSeconds?.let { Length(it, Modifier.align(Alignment.BottomStart)) }
            if (started) StartedMark(Modifier.align(Alignment.TopEnd))
        }
        Spacer(Modifier.height(8.dp))
        Text(result.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Quiet(listOf(result.subtitle, result.source.displayName).filter { it.isNotBlank() }.joinToString(" · "))
    }
}

@Composable
private fun Length(seconds: Int, modifier: Modifier) {
    Text(
        text = durationText(seconds),
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
        modifier = modifier
            .padding(8.dp)
            .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

/** A song or an album in the row of the overview. */
@Composable
internal fun MusicTile(result: SearchResult, started: Boolean, onOpen: () -> Unit) {
    Column(modifier = Modifier.width(SQUARE_TILE).clip(tileShape(14.dp)).clickable(onClick = onOpen)) {
        Box {
            ResultImage(result, Modifier.size(SQUARE_TILE).clip(RoundedCornerShape(14.dp)))
            result.durationSeconds?.let { Length(it, Modifier.align(Alignment.BottomStart)) }
            if (started) StartedMark(Modifier.align(Alignment.TopEnd))
        }
        Spacer(Modifier.height(6.dp))
        Text(result.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Quiet(result.subtitle)
    }
}

/** Only the picture: it says more than its name. */
@Composable
internal fun PictureTile(result: SearchResult, started: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpen).semantics { contentDescription = result.title }) {
        ResultImage(result, Modifier.fillMaxSize())
        if (started) StartedMark(Modifier.align(Alignment.TopEnd))
    }
}

/** An app in the row of the overview. */
@Composable
internal fun AppTile(result: SearchResult, started: Boolean, onOpen: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(80.dp).clip(tileShape(18.dp)).clickable(onClick = onOpen)
    ) {
        Box {
            ResultImage(result, Modifier.size(68.dp).clip(RoundedCornerShape(18.dp)))
            if (started) StartedMark(Modifier.align(Alignment.TopEnd))
        }
        Spacer(Modifier.height(5.dp))
        Text(result.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StartedMark(modifier: Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.padding(6.dp).size(24.dp).background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(12.dp))
    ) {
        Icon(Icons.Filled.Check, contentDescription = tr("Download started"), tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(16.dp))
    }
}

@Composable
internal fun Quiet(text: String, modifier: Modifier = Modifier, maxLines: Int = 1) {
    if (text.isBlank()) return
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

/** Grey shapes where results will be. */
@Composable
internal fun Placeholder(category: SearchCategory, modifier: Modifier = Modifier) {
    val shape = when (category) {
        SearchCategory.APPS -> Modifier.size(68.dp)
        SearchCategory.BOOKS -> Modifier.width(100.dp).aspectRatio(2f / 3f)
        SearchCategory.VIDEOS -> Modifier.width(212.dp).aspectRatio(16f / 9f)
        SearchCategory.MUSIC, SearchCategory.PICTURES -> Modifier.size(SQUARE_TILE)
        SearchCategory.TORRENTS -> Modifier.width(TORRENT_CARD).height(100.dp)
    }
    Box(modifier.then(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(14.dp)))
}

/**
 * Results of slow sources can belong above the ones already shown. Until the user scrolls, stay at the start
 * so the best ones are seen; after that, leave the list where it is.
 */
@Composable
internal fun StayAtStart(dragSource: InteractionSource, results: List<SearchResult>, isAtStart: () -> Boolean, scrollToStart: suspend () -> Unit) {
    val dragged by dragSource.collectIsDraggedAsState()
    var touched by remember { mutableStateOf(!isAtStart()) }
    LaunchedEffect(dragged) { if (dragged) touched = true }
    LaunchedEffect(results) { if (!touched) scrollToStart() }
}

internal val SQUARE_TILE: Dp = 128.dp
internal val TORRENT_CARD: Dp = 300.dp

/** The height a text field, chips and one row of results need; a phone on its side has less. */
internal val SHORT_SCREEN: Dp = 420.dp
