package com.getter.ui.components

import android.content.Context
import android.widget.Toast
import com.getter.core.DownloadManagerCore
import com.getter.core.DuplicateMatch
import com.getter.core.UserPreferencesManager
import com.getter.core.cleanMediaTitle
import com.getter.core.enqueueMediaDownload
import com.getter.core.findExistingMediaDuplicate
import com.getter.core.tr
import com.getter.media.AudioOutputFormat
import com.getter.media.MediaDownloadRequest
import com.getter.media.MediaExtractor
import com.getter.media.MediaFormat
import com.getter.media.MediaItem
import com.getter.media.MediaPreferences
import com.getter.media.MediaSound
import com.getter.media.MediaSounds
import com.getter.media.MediaSubtitle
import com.getter.media.MediaSubtitles
import com.getter.media.PreferredQuality
import com.getter.media.SniffedMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** A page to look for videos on, with all that is needed even after the page was left. */
class VideoSearch(
    val pageUrl: String,
    val pageTitle: String,
    val sniffed: List<SniffedMedia>,
    val pageSubtitles: List<MediaSubtitle>,
    val cookies: String?,
    val userAgent: String?,
    val isIncognito: Boolean,
    val inBrowser: Boolean
) {
    /** What was found before the site itself has answered. */
    val early = MutableStateFlow<MediaExtractor.Outcome?>(null)
    internal lateinit var full: Deferred<MediaExtractor.Outcome>
}

/** One video of "Download without asking", from the tap until its download was added. */
data class QuickVideo(val id: Long, val search: VideoSearch, val question: Question? = null) {
    /** What only the user can answer. */
    sealed interface Question {
        data class Pick(val outcome: MediaExtractor.Outcome, val isQualityMissing: Boolean) : Question
        data class Duplicate(val match: DuplicateMatch, val request: MediaDownloadRequest) : Question
    }
}

/** "Download without asking": looks for videos in the background, so that no window is in the way meanwhile. */
object QuickVideos {
    /** How long the site may take to offer something better once the page's own stream fits. */
    private const val WAIT_FOR_SITE_MS = 15_000L
    /** Shorter ones that a page loads are often ads or previews. */
    private const val SHORTEST_EARLY_SEC = 60.0

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val jobs = HashMap<Long, Job>()
    private var lastId = 0L

    private val _videos = MutableStateFlow<List<QuickVideo>>(emptyList())
    val videos = _videos.asStateFlow()

    private val _opened = MutableStateFlow<QuickVideo?>(null)
    /** The one whose window is open. */
    val opened = _opened.asStateFlow()

    /** Not while a link is refreshed: that needs the old choice. */
    fun isOn(context: Context): Boolean {
        MediaPreferences.init(context)
        return MediaPreferences.quickDownload.value && DownloadManagerCore.refreshingTaskId.value == null
    }

    fun start(context: Context, search: VideoSearch) {
        val app = context.applicationContext
        val earlier = _videos.value.firstOrNull { it.search.pageUrl == search.pageUrl && it.search.isIncognito == search.isIncognito }
        if (earlier != null) {
            if (earlier.question == null) return
            stop(earlier.id)
        }
        val video = QuickVideo(++lastId, search)
        search.full = scope.async(start = CoroutineStart.LAZY) { extract(app, search) }
        _videos.update { it + video }
        val job = scope.launch {
            val outcome = outcomeToUse(search.full, search.early, WAIT_FOR_SITE_MS) { early ->
                val choice = quickChoice(early)
                choice != null && choice.item.durationSec >= SHORTEST_EARLY_SEC && choice.format.vcodec?.startsWith("av01") != true
            }
            // The rest of the search is of no use anymore.
            search.full.cancel()
            finish(app, video, outcome)
            jobs.remove(video.id)
        }
        jobs[video.id] = job
    }

    private suspend fun extract(app: Context, search: VideoSearch): MediaExtractor.Outcome = try {
        MediaExtractor.extract(
            app,
            MediaExtractor.Request(
                pageUrl = search.pageUrl,
                pageTitle = search.pageTitle,
                sniffed = search.sniffed,
                cookies = search.cookies,
                userAgent = search.userAgent,
                referer = null,
                incognito = search.isIncognito,
                inBrowser = search.inBrowser,
                pageSubtitles = search.pageSubtitles
            ),
            onPartial = { search.early.value = it }
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        MediaExtractor.Outcome(emptyList(), listOf(tr("Couldn't read this page. Check your connection and tap Search again.")))
    }

    private fun finish(app: Context, video: QuickVideo, outcome: MediaExtractor.Outcome) {
        val choice = quickChoice(outcome)
        if (choice == null) {
            ask(video, QuickVideo.Question.Pick(outcome, isQualityMissing = isOnlyQualityMissing(outcome)))
            return
        }
        val request = requestFor(choice.item, choice.format, video.search.cookies, video.search.userAgent, video.search.isIncognito)
        val existing = if (UserPreferencesManager.smartDuplicateDetection.value) DownloadManagerCore.findExistingMediaDuplicate(request) else null
        if (existing != null) ask(video, QuickVideo.Question.Duplicate(existing, request)) else download(app, video.id, request)
    }

    fun download(context: Context, id: Long, request: MediaDownloadRequest) {
        remove(id)
        queueVideo(context, request, startNow = true) { title, startNow ->
            Toast.makeText(context, videoAddedText(title, startNow), Toast.LENGTH_SHORT).show()
        }
    }

    private fun ask(video: QuickVideo, question: QuickVideo.Question) {
        _videos.update { all -> all.map { if (it.id == video.id) it.copy(question = question) else it } }
    }

    /** Lets the user pick, also while the search is still going on. */
    fun open(id: Long) {
        val video = _videos.value.firstOrNull { it.id == id } ?: return
        // The window waits for the search itself from now on.
        jobs.remove(id)?.cancel()
        _opened.value = video
        _videos.update { all -> all.filterNot { it.id == id } }
    }

    fun close() {
        _opened.value?.search?.full?.cancel()
        _opened.value = null
    }

    fun stop(id: Long) {
        _videos.value.firstOrNull { it.id == id }?.search?.full?.cancel()
        remove(id)
    }

    private fun remove(id: Long) {
        _videos.update { all -> all.filterNot { it.id == id } }
        jobs.remove(id)?.takeIf { it.isActive }?.cancel()
    }
}

/** [format] of [item], with the subtitles and file types that are usually wanted. */
internal fun requestFor(item: MediaItem, format: MediaFormat, cookies: String?, userAgent: String?, isIncognito: Boolean): MediaDownloadRequest {
    val subtitles = if (format.isAudioOnly) emptyList() else MediaSubtitles.remembered(item.subtitles, MediaPreferences.subtitleLanguages)
    val (resolved, container) = resolveChoice(
        format, MediaPreferences.container.value, MediaPreferences.audioFormat.value == AudioOutputFormat.MP3,
        subtitles.isNotEmpty(), MediaPreferences.subtitleFiles
    )
    return MediaDownloadRequest(
        title = cleanMediaTitle(item.title),
        format = resolved,
        item = item,
        cookies = cookies,
        userAgent = userAgent,
        refererUrl = null,
        container = container,
        incognito = isIncognito,
        subtitles = subtitles,
        subtitleFiles = MediaPreferences.subtitleFiles
    )
}

/** The languages that are usually wanted, as far as [item] has them. */
internal fun usualSounds(item: MediaItem, languages: List<String> = MediaPreferences.soundLanguages): List<MediaSound> =
    MediaSounds.remembered(MediaSounds.offered(item, item.videoFormats.firstOrNull { it.sounds.isNotEmpty() }), languages)

internal class QuickChoice(val item: MediaItem, val format: MediaFormat)

/** What to download of [outcome] without asking, or null when only the user can tell. */
internal fun quickChoice(
    outcome: MediaExtractor.Outcome,
    preferred: PreferredQuality = MediaPreferences.preferredQuality.value,
    soundLanguages: List<String> = MediaPreferences.soundLanguages
): QuickChoice? {
    val video = quickVideoOf(outcome) ?: return null
    if (video.isLive || cleanMediaTitle(video.title).isBlank()) return null
    val sounds = usualSounds(video, soundLanguages)
    val format = MediaExtractor.preferredChoice(video, preferred, sounds) ?: return null
    return QuickChoice(video, MediaSounds.pick(format, sounds))
}

/** The video a page is about: its only one, or the only one that its site names. The others are ads and previews then. */
private fun quickVideoOf(outcome: MediaExtractor.Outcome): MediaItem? {
    if (outcome.playlist != null) return null
    val items = outcome.items.filter { it.formats.isNotEmpty() }
    return items.singleOrNull() ?: items.singleOrNull { MediaExtractor.isFromKnownSite(it) }
}

private fun isOnlyQualityMissing(outcome: MediaExtractor.Outcome): Boolean =
    quickVideoOf(outcome)?.let { !it.isLive && !it.drmProtected && quickChoice(outcome) == null } == true

/**
 * The result of [full]. When something in [early] is good enough, [full] only gets [waitMs] more: a slow site must not
 * hold up a download that could already run.
 */
internal suspend fun outcomeToUse(
    full: Deferred<MediaExtractor.Outcome>,
    early: Flow<MediaExtractor.Outcome?>,
    waitMs: Long,
    isEnough: (MediaExtractor.Outcome) -> Boolean
): MediaExtractor.Outcome = coroutineScope {
    full.start()
    val firstGood = async { early.first { it != null && isEnough(it) }!! }
    val complete = select<MediaExtractor.Outcome?> {
        full.onAwait { it }
        firstGood.onAwait { null }
    }
    if (complete != null) {
        firstGood.cancel()
        complete
    } else {
        withTimeoutOrNull(waitMs) { full.await() }?.takeIf { it.items.isNotEmpty() } ?: firstGood.await()
    }
}
