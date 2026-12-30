package com.getter.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.tr
import com.getter.media.MediaHttp
import com.getter.media.MediaPreferences

private const val MOST_SHOWN = 3

/** The searches of "Download without asking", small enough to go on with something else. */
@Composable
internal fun QuickVideoNotices(modifier: Modifier = Modifier) {
    val videos by QuickVideos.videos.collectAsStateWithLifecycle()
    val quality by MediaPreferences.preferredQuality.collectAsStateWithLifecycle()
    if (videos.isEmpty()) return
    Column(modifier.widthIn(max = 520.dp).fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Those with a question must not be hidden by newer searches.
        videos.sortedBy { it.question == null }.take(MOST_SHOWN).forEach { video ->
            QuickVideoNotice(video, quality.shortLabel)
        }
    }
}

@Composable
private fun QuickVideoNotice(video: QuickVideo, quality: String) {
    val question = video.question
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (question == null) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.secondaryContainer,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp)) {
            if (question == null) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.VideoLibrary, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(textOf(question, quality), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(MediaHttp.hostOf(video.search.pageUrl), quality.takeIf { question == null }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = { QuickVideos.open(video.id) }) {
                Text(if (question.needsLook()) tr("Show") else tr("Choose"), maxLines = 1, softWrap = false)
            }
            IconButton(onClick = { QuickVideos.stop(video.id) }) {
                Icon(Icons.Default.Close, contentDescription = tr("Cancel"), modifier = Modifier.size(20.dp))
            }
        }
    }
}

private fun QuickVideo.Question?.needsLook(): Boolean =
    this is QuickVideo.Question.Duplicate || (this is QuickVideo.Question.Pick && outcome.items.none { it.formats.isNotEmpty() } && outcome.playlist == null)

@Composable
private fun textOf(question: QuickVideo.Question?, quality: String): String = when (question) {
    null -> tr("Looking for videos…")
    is QuickVideo.Question.Duplicate -> tr("File Already Exists")
    is QuickVideo.Question.Pick -> when {
        question.needsLook() -> tr("No downloadable video found")
        question.isQualityMissing -> tr("Not offered in your preferred quality ({0})", quality)
        else -> tr("Pick what to download")
    }
}

/** The window for a video that couldn't be downloaded without asking after all. */
@Composable
internal fun QuickVideoWindow(onOpenPage: (String) -> Unit) {
    val context = LocalContext.current
    val video = QuickVideos.opened.collectAsStateWithLifecycle().value ?: return
    val question = video.question
    if (question is QuickVideo.Question.Duplicate) {
        DuplicateDownloadConfirmDialog(
            duplicateMatch = question.match,
            onDismiss = QuickVideos::close,
            onDownloadAnyway = {
                QuickVideos.close()
                QuickVideos.download(context.applicationContext, video.id, question.request)
            }
        )
        return
    }
    val search = video.search
    MediaFinderSheet(
        pageUrl = search.pageUrl,
        pageTitle = search.pageTitle,
        sniffed = { search.sniffed },
        pageSubtitles = { search.pageSubtitles },
        cookies = search.cookies,
        userAgent = search.userAgent,
        onDismiss = QuickVideos::close,
        onQueued = { title, startNow ->
            QuickVideos.close()
            android.widget.Toast.makeText(context, videoAddedText(title, startNow), android.widget.Toast.LENGTH_SHORT).show()
        },
        isIncognito = search.isIncognito,
        inBrowser = search.inBrowser,
        onOpenPage = if (search.inBrowser) null else { url ->
            QuickVideos.close()
            onOpenPage(url)
        },
        running = video
    )
}
