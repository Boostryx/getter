package com.getter.core

import android.content.Context
import android.webkit.CookieManager
import com.getter.media.LiveRecorder
import com.getter.media.MediaClip
import com.getter.media.MediaCutter
import com.getter.media.MediaDownloadMode
import com.getter.media.MediaDownloadRequest
import com.getter.media.MediaDownloader
import com.getter.media.MediaExtractor
import com.getter.media.MediaFailure
import com.getter.media.MediaFormat
import com.getter.media.MediaHttp
import com.getter.media.MediaItem
import com.getter.media.MediaJob
import com.getter.media.MediaLinkExpiredException
import com.getter.media.MediaPlaylist
import com.getter.media.MediaPlaylistEntry
import com.getter.media.MediaPlaylistOptions
import com.getter.media.MediaPlaylists
import com.getter.media.MediaPreferences
import com.getter.media.MediaRefreshPolicy
import com.getter.media.MediaSniffer
import com.getter.media.MediaSounds
import com.getter.media.MediaSourceRef
import com.getter.media.MediaTransferHost
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal suspend fun DownloadManagerCore.executeMediaTask(task: DownloadTask, counter: AtomicLong, speedReporterJob: Job, epoch: Long) {
    val ctx = appContext ?: throw IllegalStateException("Download engine not ready")
    val dao = downloadDao
    val source = MediaSourceRef.decode(task.extractorSourceUrl)
    val session = MediaHttp.Session(
        cookies = task.cookies,
        cookieHost = MediaHttp.hostOf(source?.pageUrl ?: task.refererUrl ?: task.url),
        userAgent = task.userAgent,
        referer = task.refererUrl,
        headers = decodeCustomHeadersMap(task.customHeadersJson),
        allowBrowserCookies = source?.incognito != true
    )
    val job = MediaJob(
        mode = task.downloadMode.orEmpty(),
        url = task.url,
        audioUrl = task.companionAudioUrl,
        output = File(task.destinationPath),
        session = session,
        connections = task.requestedThreads.coerceIn(1, 16),
        source = source
    )
    setOverlayFromJob(
        task.id,
        epoch,
        RuntimeTaskOverlay(
            statusOverride = DownloadStatus.DOWNLOADING,
            speedBytesPerSec = 0L,
            activeThreads = job.connections,
            liveDownloadedBytes = counter.get()
        )
    )
    updateInMemoryTask(task.id) { it.copy(status = DownloadStatus.DOWNLOADING, errorCode = null, errorMessage = null) }
    dao?.updateTaskStatus(taskId = task.id, status = DownloadStatus.DOWNLOADING.name, errorCode = null, errorMessage = null)

    val subtitleFiles = ArrayList<File>()
    var missingSeconds = 0.0
    val host = object : MediaTransferHost {
        override val context: Context = ctx
        override val taskId: String = task.id
        override val counter: AtomicLong = counter
        @Volatile private var lastTotal = task.totalBytes
        @Volatile private var lastTotalSavedAt = 0L

        override suspend fun onBytes(bytes: Int) {
            trackTransferredBytes(task.id, bytes.toLong())
            offlineRetryCountsByTaskId.remove(task.id)
            TokenBucketLimiter.consumePair(bytes, globalTokenBucket, taskTokenBuckets[task.id])
        }

        override fun accountOnly(bytes: Long) {
            trackTransferredBytes(task.id, bytes)
            offlineRetryCountsByTaskId.remove(task.id)
        }

        override fun setTotalBytes(bytes: Long) {
            if (bytes <= 0L || bytes == lastTotal) return
            lastTotal = bytes
            updateInMemoryTask(task.id) { it.copy(totalBytes = bytes) }
            val now = System.currentTimeMillis()
            if (now - lastTotalSavedAt >= 5_000L) {
                lastTotalSavedAt = now
                scope.launch { runCatching { dao?.updateTaskTotalBytes(task.id, bytes) } }
            }
        }

        override fun setStage(message: String?) {
            if (message == null) transientStageMessages.remove(task.id) else transientStageMessages[task.id] = message
            updateInMemoryTask(task.id) { cur ->
                if (cur.status == DownloadStatus.DOWNLOADING && cur.errorMessage != message) cur.copy(errorMessage = message) else cur
            }
        }

        override fun onRecording(isGoingWell: Boolean) {
            // A long recording may need a new address many times.
            if (isGoingWell) autoRefreshAttemptsByTaskId.remove(task.id)
            val known = MediaSourceRef.decode(task.extractorSourceUrl)
            if (isGoingWell || known == null || (known.isLive && lastTotal <= 0L)) return
            lastTotal = -1L
            val source = known.copy(isLive = true).encode()
            updateInMemoryTask(task.id) { it.copy(extractorSourceUrl = source, totalBytes = -1L) }
            scope.launch {
                runCatching {
                    dao?.updateTaskSource(task.id, source)
                    dao?.updateTaskTotalBytes(task.id, -1L)
                }
            }
        }

        override fun onGaps(seconds: Double) {
            missingSeconds = seconds
        }

        // Without a size there would be nothing to save if Getter is closed before the next regular update.
        override fun onRecordingStored() {
            val stored = counter.get()
            scope.launch { runCatching { dao?.updateTaskDownloadedBytes(task.id, stored) } }
        }

        override fun onRecordingStopped(reason: String) = toastOnMain(trDynamic(reason))

        override fun onTitle(title: String) {
            val name = title + "." + File(task.destinationPath).extension
            updateInMemoryTask(task.id) { it.copy(title = name) }
            scope.launch {
                runCatching { dao?.updateTaskDestinationMetadata(task.id, name, task.category.name, task.mimeType, task.destinationPath) }
            }
        }

        override fun onSoundSaved(quality: String) {
            val source = (MediaSourceRef.decode(task.extractorSourceUrl) ?: return).copy(quality = quality).encode()
            updateInMemoryTask(task.id) { it.copy(extractorSourceUrl = source) }
            scope.launch { runCatching { dao?.updateTaskSource(task.id, source) } }
        }

        override fun onSubtitlesMissing() = toastOnMain(tr("Some subtitles couldn't be added to {0}", task.title))

        override fun onSubtitleFiles(files: List<File>) {
            subtitleFiles += files
        }

        override fun setConnections(count: Int) {
            updateDownloadingOverlay(task.id) { it.copy(activeThreads = count) }
            updateInMemoryTask(task.id) { it.copy(activeThreads = count) }
        }

        override fun onFinalizing(message: String) {
            speedReporterJob.cancel()
            transientStageMessages.remove(task.id)
            setOverlayFromJob(
                task.id,
                epoch,
                RuntimeTaskOverlay(
                    statusOverride = DownloadStatus.MERGING,
                    speedBytesPerSec = 0L,
                    activeThreads = 0,
                    liveDownloadedBytes = counter.get()
                )
            )
            updateInMemoryTask(task.id) {
                it.copy(
                    status = DownloadStatus.MERGING,
                    speedBytesPerSec = 0L,
                    activeThreads = 0,
                    downloadedBytes = counter.get(),
                    totalBytes = maxOf(it.totalBytes, counter.get()),
                    errorMessage = message
                )
            }
        }

        override fun currentLimitKbps(): Int {
            val g = globalTokenBucket.getRateKbps()
            val t = taskTokenBuckets[task.id]?.getRateKbps() ?: 0
            return when {
                g > 0 && t > 0 -> min(g, t)
                g > 0 -> g
                else -> t
            }
        }

        override suspend fun awaitNetwork() {
            if (!NetworkMonitor.currentSnapshot(appContext).isConnected) {
                setStage("Waiting for connection…")
                NetworkMonitor.awaitConnectivity(45_000L)
                setStage(null)
            }
        }
    }

    val result = try {
        MediaDownloader.run(job, host)
    } catch (expired: MediaLinkExpiredException) {
        throw ExpiredDownloadUrlException(expired.httpCode, expired.message ?: "HTTP ${expired.httpCode}: link expired")
    }
    speedReporterJob.cancel()

    val finalBytes = result.length()
    // Stays on the card, so nobody takes it for the whole video.
    val gaps = if (missingSeconds > 0) "Has gaps: about ${maxOf(1, missingSeconds.roundToInt())} s are missing" else null
    val resolvedMime = inferMimeType(result.name, result.absolutePath)
    val category = MdmFileUtils.classifyCategory(result.name, task.url, resolvedMime)
    if (result.absolutePath != task.destinationPath) {
        updateInMemoryTask(task.id) { it.copy(title = result.name, destinationPath = result.absolutePath, mimeType = resolvedMime, category = category) }
        dao?.updateTaskDestinationMetadata(
            taskId = task.id,
            title = result.name,
            category = category.name,
            mimeType = resolvedMime,
            destinationPath = result.absolutePath
        )
    }
    runtimeOverlays.remove(task.id)
    transientStageMessages.remove(task.id)
    updateInMemoryTask(task.id) { current ->
        current.copy(
            downloadedBytes = finalBytes,
            totalBytes = finalBytes,
            speedBytesPerSec = 0L,
            activeThreads = 0,
            status = DownloadStatus.COMPLETED,
            mimeType = resolvedMime,
            errorCode = null,
            errorMessage = gaps
        )
    }
    dao?.updateTaskProgressAndState(
        taskId = task.id,
        downloadedBytes = finalBytes,
        totalBytes = finalBytes,
        status = DownloadStatus.COMPLETED.name,
        supportsRanges = true,
        mimeType = resolvedMime,
        errorCode = null,
        errorMessage = gaps
    )
    val completedTask = task.copy(
        title = result.name,
        destinationPath = result.absolutePath,
        downloadedBytes = finalBytes,
        totalBytes = finalBytes,
        speedBytesPerSec = 0L,
        activeThreads = 0,
        mimeType = resolvedMime,
        category = category,
        status = DownloadStatus.COMPLETED,
        errorCode = null,
        errorMessage = gaps
    )
    val savedTask = onTaskCompletedCleanly(ctx, completedTask, result, resolvedMime)
    if (!exportSideFiles(ctx, savedTask, result, subtitleFiles)) {
        toastOnMain(tr("Some subtitles couldn't be added to {0}", savedTask.title))
    }
}

fun DownloadManagerCore.enqueueMediaDownload(
    context: Context,
    request: MediaDownloadRequest,
    startImmediately: Boolean = true,
    // Save into this folder instead of the category folder (a playlist's own folder).
    // Where to save it, when not in the usual folder of its type.
    savePlace: SavePlace? = null,
    group: TaskGroup? = null
): String {
    init(context)
    MediaPreferences.init(context)
    val format = request.format
    val taskId = UUID.randomUUID().toString()
    hasExplicitTitle[taskId] = true
    val ext = mediaContainerFor(request)
    val fileName = mediaFileNameFor(request)
    val mimeType = inferMimeType(fileName, format.url)
    val category = MdmFileUtils.classifyCategory(fileName, format.url, mimeType)
    val place = savePlace ?: SaveFolders.placeFor(category)
    val destinationFile = resolveDestinationFile(fileName, place)
    val headers = format.headers
    val userAgent = mediaUserAgentFor(request)
    val referer = mediaRefererFor(request)
    val source = mediaSourceFor(request)
    val now = System.currentTimeMillis()
    val initialStatus = if (startImmediately) DownloadStatus.QUEUED else DownloadStatus.PAUSED
    val task = DownloadTask(
        id = taskId,
        title = destinationFile.name,
        url = format.url,
        refererUrl = referer,
        totalBytes = format.sizeBytes.takeIf { it > 0 && !format.sizeIsEstimate && request.clip == null } ?: -1L,
        downloadedBytes = 0L,
        speedBytesPerSec = 0L,
        activeThreads = 0,
        status = initialStatus,
        category = category,
        mimeType = mimeType,
        destinationPath = destinationFile.absolutePath,
        cookies = request.cookies,
        userAgent = userAgent,
        requestedThreads = MediaPreferences.segmentConnections.value,
        supportsRanges = format.mode != null,
        errorMessage = if (startImmediately) null else DEFERRED_QUEUE_MESSAGE,
        companionAudioUrl = format.audioUrl,
        mergeContainer = ext,
        extractorSourceUrl = source.encode(),
        downloadMode = format.mode,
        thumbnailUrl = request.item.thumbnailUrl,
        destinationTreeUri = place.folder.treeUri,
        customHeadersJson = encodeCustomHeadersJson(headers),
        createdAt = now,
        groupId = group?.id,
        groupName = group?.name
    )
    taskByteCounters[taskId] = AtomicLong(0L)
    runtimeOverlays[taskId] = RuntimeTaskOverlay(statusOverride = initialStatus, liveDownloadedBytes = 0L)
    showNewTasks(listOf(task))
    scope.launch {
        awaitInitialized()
        saveNewTask(task)
        if (startImmediately) pumpQueue() else notifyServiceStateChanged()
    }
    return taskId
}

/**
 * Adds one video-tools download per picked playlist entry, in playlist order. Each is fetched from
 * its own page when its turn in the queue comes, so links can't go stale while the queue is long.
 * Returns how many were added.
 */
fun DownloadManagerCore.enqueueMediaPlaylist(
    context: Context,
    playlist: MediaPlaylist,
    entries: List<MediaPlaylistEntry>,
    options: MediaPlaylistOptions,
    cookies: String?,
    incognito: Boolean,
    startImmediately: Boolean = true
): Int {
    init(context)
    MediaPreferences.init(context)
    val picked = entries.filter { !it.isPlaylist && it.available }.distinctBy { it.url }.sortedBy { it.index }
    if (picked.isEmpty()) return 0
    val container = options.container.lowercase(Locale.ROOT)
    val selector = MediaPlaylists.selectorFor(options.maxHeight, options.audioOnly, container)
    val highestIndex = picked.maxOf { it.index }
    val folder = if (options.useFolder) {
        val sampleName = "playlist.$container"
        val category = MdmFileUtils.classifyCategory(sampleName, sampleName, inferMimeType(sampleName, sampleName))
        SaveFolders.placeFor(category).subfolder(MediaPlaylists.folderName(playlist))
    } else {
        null
    }
    // Videos added later join the ones of the same playlist that are still in the list.
    val groupId = UUID.nameUUIDFromBytes(playlist.pageUrl.toByteArray()).toString()
    val group = TaskGroup(
        id = groupId,
        name = activeDownloads.value.firstOrNull { it.groupId == groupId }?.groupName
            ?: playlist.title.trim().ifBlank { tr("Playlist") }
    )
    val album = MediaPlaylists.albumOf(playlist)
    var added = 0
    for (entry in picked) {
        val format = toolsFormat(entry.url, options, selector)
        val title = MediaPlaylists.fileTitle(entry, options.numberFiles, highestIndex)
        val item = MediaItem(
            title = title,
            pageUrl = entry.url,
            thumbnailUrl = entry.thumbnailUrl,
            durationSec = entry.durationSec,
            formats = listOf(format),
            extractor = "playlist",
            song = album?.copy(track = entry.index)
        )
        val request = MediaDownloadRequest(
            title = title,
            format = format,
            item = item,
            cookies = cookies,
            // The video tools pick their own user agent: a phone browser's makes sites such as
            // YouTube answer with mobile pages the tools can't read.
            userAgent = null,
            refererUrl = null,
            container = container,
            incognito = incognito,
            clip = options.clip?.let { MediaClip.of(it.startSec, it.endSec, entry.durationSec.toInt()) }
        )
        runCatching { enqueueMediaDownload(context, request, startImmediately, savePlace = folder, group = group) }
            .onSuccess { added++ }
            .onFailure { android.util.Log.w("GetterCore", "Couldn't add playlist entry ${entry.index}: $it") }
    }
    return added
}

/** A quality the video tools pick themselves when the download starts. */
private fun toolsFormat(url: String, options: MediaPlaylistOptions, selector: String) = MediaFormat(
    id = "playlist-${options.maxHeight}-${if (options.audioOnly) "a" else "v"}",
    url = url,
    mode = MediaDownloadMode.YTDLP,
    height = if (options.audioOnly) 0 else options.maxHeight,
    ext = options.container.lowercase(Locale.ROOT),
    isAudioOnly = options.audioOnly,
    ytdlpSelector = selector,
    note = if (options.maxHeight <= 0 && !options.audioOnly) "Best" else null,
    source = "yt-dlp-playlist"
)

/** Whether a link leads to a video to look up. Video sites have plain files too: archive.org/download/x/y.zip. */
fun DownloadManagerCore.isVideoLink(url: String): Boolean =
    MediaPreferences.useYtdlp.value && MediaSniffer.isVideoPageUrl(url) &&
        (MediaSniffer.classify(url, null) != null || !MdmFileUtils.isDirectDownloadableUrl(url))

/** The links of all downloads of whole files that aren't recordings, with the pages their videos come from, to find out what is already there. */
fun DownloadManagerCore.linksInList(): Set<String> = buildSet {
    for (task in activeDownloads.value) {
        val source = MediaSourceRef.decode(task.extractorSourceUrl)
        if (source?.clip != null || source?.isLive == true) continue
        add(normalizeComparableUrl(task.url))
        source?.pageUrl?.let { add(normalizeComparableUrl(it)) }
    }
}

/**
 * Adds the videos behind [urls]. Nothing is read before their turn comes, so each is called after its link until
 * then. Playlists are read first and get a folder of their own. Returns how many videos were added right away.
 */
fun DownloadManagerCore.enqueueVideoLinks(
    context: Context,
    urls: List<String>,
    options: MediaPlaylistOptions,
    category: DownloadCategory?,
    startImmediately: Boolean,
    group: TaskGroup? = null,
    fromIncognito: Boolean = false
): Int {
    init(context)
    MediaPreferences.init(context)
    val app = context.applicationContext
    fun cookiesFor(url: String) = if (fromIncognito) null else runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
    val container = options.container.lowercase(Locale.ROOT)
    val selector = MediaPlaylists.selectorFor(options.maxHeight, options.audioOnly, container)
    val folder = category?.let(SaveFolders::placeFor)
    fun addVideo(url: String): Boolean {
        val title = MediaPlaylists.placeholderTitle(url)
        val format = toolsFormat(url, options, selector)
        val request = MediaDownloadRequest(
            title = title,
            format = format,
            item = MediaItem(title, url, null, 0.0, listOf(format), "batch"),
            cookies = cookiesFor(url),
            userAgent = null,
            refererUrl = null,
            container = container,
            incognito = fromIncognito,
            isTitleUnknown = true,
            clip = options.clip
        )
        return runCatching { enqueueMediaDownload(app, request, startImmediately, folder, group) }
            .onFailure { android.util.Log.w("GetterCore", "Couldn't add a video link: $it") }
            .isSuccess
    }
    val (playlists, videos) = urls.partition { MediaPlaylists.isPlaylistOnly(it) }
    val added = videos.count(::addVideo)
    if (playlists.isNotEmpty()) scope.launch {
        for (url in playlists) toastOnMain(addPlaylist(app, url, options, cookiesFor(url), fromIncognito, startImmediately, ::addVideo))
    }
    return added
}

/** Reads the list behind [url] and adds its videos. Returns what to tell about it. */
private suspend fun DownloadManagerCore.addPlaylist(
    app: Context,
    url: String,
    options: MediaPlaylistOptions,
    cookies: String?,
    incognito: Boolean,
    startImmediately: Boolean,
    addVideo: (String) -> Boolean
): String {
    val page = MediaPlaylists.listingUrl(url)
    val found = MediaExtractor.extractPlaylist(app, page, MediaExtractor.Request(pageUrl = page, cookies = cookies, incognito = incognito))
    val list = found.playlist
        // The link only looked like one to a list.
        ?: return if (found.error == MediaExtractor.NO_PLAYLIST && !MediaPlaylists.isChannel(url) && addVideo(url)) {
            tr("1 video added to downloads")
        } else {
            trDynamic(found.error ?: MediaExtractor.NO_PLAYLIST)
        }
    val known = if (UserPreferencesManager.smartDuplicateDetection.value) linksInList() else emptySet()
    val entries = list.downloadable.filter { normalizeComparableUrl(it.url) !in known }
    if (entries.isEmpty() && list.downloadable.isNotEmpty()) return tr("Already in your downloads")
    // A channel can have hundreds of videos: more than anyone expects from one link.
    val startNow = startImmediately && !(MediaPlaylists.isChannel(url) && entries.size > MediaPlaylists.MANY_ENTRIES)
    val count = enqueueMediaPlaylist(app, list, entries, options, cookies, false, startNow)
    return when {
        count == 0 -> tr(MediaExtractor.NO_PLAYLIST)
        !startNow -> tr("Queued {0} downloads for later", count)
        count == 1 -> tr("1 video added to downloads")
        else -> tr("{0} videos added to downloads", count)
    }
}

/**
 * An earlier download of the video in [request], or a file with its name. The links of videos change with every
 * visit, so mostly the name shows it. Another quality of the same page isn't a duplicate by its link alone.
 */
fun DownloadManagerCore.findExistingMediaDuplicate(request: MediaDownloadRequest): DuplicateMatch? {
    val fileName = mediaFileNameFor(request)
    val source = mediaSourceFor(request)
    val tasks = activeDownloads.value
    tasks.firstOrNull { task ->
        val earlier = MediaSourceRef.decode(task.extractorSourceUrl)
        // Of a live stream, each recording is another one, unless the earlier one still runs.
        (!source.isLive || isRecording(task)) &&
            task.url == request.format.url && earlier != null && earlier.height == source.height &&
            earlier.audioOnly == source.audioOnly && earlier.selector == source.selector &&
            earlier.sounds.map { it.key } == source.sounds.map { it.key } && earlier.clip == source.clip
    }?.let { return DuplicateMatch(DuplicateMatchType.SAME_URL, matchedTask = it, matchedFileName = it.title) }
    tasks.firstOrNull { it.title.equals(fileName, ignoreCase = true) }
        ?.let { return DuplicateMatch(DuplicateMatchType.SAME_FILE_NAME, matchedTask = it, matchedFileName = it.title) }
    val category = MdmFileUtils.classifyCategory(fileName, request.format.url, inferMimeType(fileName, request.format.url))
    return findExistingFileOnStorage(fileName, category)
        ?.let { DuplicateMatch(DuplicateMatchType.FILE_ON_DISK, matchedFilePath = it.absolutePath, matchedFileName = fileName) }
}

private fun DownloadManagerCore.mediaContainerFor(request: MediaDownloadRequest): String =
    request.container.lowercase(Locale.ROOT).ifBlank { request.format.ext }

private fun DownloadManagerCore.mediaFileNameFor(request: MediaDownloadRequest): String =
    cleanMediaTitle(request.title).ifBlank { "video" } + request.clip?.nameSuffix.orEmpty() + "." + mediaContainerFor(request)

private fun DownloadManagerCore.mediaUserAgentFor(request: MediaDownloadRequest): String? =
    request.format.headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: request.userAgent

private fun DownloadManagerCore.mediaRefererFor(request: MediaDownloadRequest): String? =
    request.format.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
        ?: request.refererUrl ?: request.item.pageUrl.takeIf { it != request.format.url }

private fun DownloadManagerCore.mediaSourceFor(request: MediaDownloadRequest): MediaSourceRef = MediaSourceRef(
    pageUrl = request.item.pageUrl,
    selector = request.format.ytdlpSelector,
    height = request.format.height,
    audioOnly = request.format.isAudioOnly,
    streamUrl = request.format.url,
    incognito = request.incognito,
    subtitles = if (request.format.isAudioOnly) emptyList() else request.subtitles,
    subtitleFiles = request.subtitleFiles,
    sounds = request.format.pickedSounds,
    soundKey = request.format.sound?.key,
    song = if (request.format.isAudioOnly) request.item.song else null,
    placeholder = if (request.isTitleUnknown) cleanMediaTitle(request.title) else null,
    clip = request.clip,
    availableAt = request.format.availableAt,
    isLive = request.item.isLive,
    recordLimitGb = if (request.item.isLive) MediaPreferences.recordLimitGb else null
)

/** To save only [clip] of the file behind a direct link. */
fun DownloadManagerCore.filePartRequest(
    url: String,
    fileName: String,
    clip: MediaClip,
    cookies: String?,
    userAgent: String?,
    refererUrl: String?,
    incognito: Boolean
): MediaDownloadRequest {
    val session = if (cookies == null && userAgent == null && !incognito) BrowserSession.forLink(appContext, url) else null
    val container = MediaClip.containerFor(fileName)
    val title = fileName.substringBeforeLast('.')
    val format = MediaFormat(
        id = "file",
        url = url,
        mode = MediaDownloadMode.HTTP,
        ext = container,
        isAudioOnly = MediaClip.isSound(fileName),
        source = "file"
    )
    return MediaDownloadRequest(
        title = title,
        format = format,
        item = MediaItem(title, url, null, 0.0, listOf(format), "file"),
        cookies = cookies ?: session?.cookies,
        userAgent = userAgent ?: session?.userAgent,
        refererUrl = refererUrl,
        container = container,
        incognito = incognito,
        clip = clip
    )
}

/** Adds a [request] from [filePartRequest], in the folder that was picked for it or else the one of [category]. */
fun DownloadManagerCore.enqueueFilePart(
    context: Context,
    request: MediaDownloadRequest,
    category: DownloadCategory,
    directoryPath: String?,
    treeUri: String?,
    startImmediately: Boolean
): String {
    val folder = SaveFolder(directoryPath?.trim()?.ifBlank { null }, treeUri?.trim()?.ifBlank { null })
    val place = if (folder.path == null && folder.treeUri == null) SaveFolders.placeFor(category) else SavePlace(folder)
    return enqueueMediaDownload(context, request, startImmediately, place)
}

/** The part of its video that a download saves, or null for all of it. */
fun DownloadManagerCore.clipOf(taskId: String): MediaClip? =
    activeDownloads.value.firstOrNull { it.id == taskId }?.let(::clipOf)

internal fun clipOf(task: DownloadTask): MediaClip? = MediaSourceRef.decode(task.extractorSourceUrl)?.clip

/** Whether [task] records a live stream. */
internal fun isRecording(task: DownloadTask): Boolean = task.status != DownloadStatus.COMPLETED && isLiveSource(task.extractorSourceUrl)

internal fun isLiveSource(source: String?): Boolean =
    source != null && "\"live\"" in source && MediaSourceRef.decode(source)?.isLive == true

/** Ends the recording [taskId] and saves what there is, also when it is paused or has failed. */
fun DownloadManagerCore.stopRecording(taskId: String) {
    val ctx = appContext ?: return
    scope.launch {
        LiveRecorder.stop(MediaDownloader.workDir(ctx, taskId))
        if (runningJobs[taskId]?.isActive != true) resumeDownload(taskId)
    }
}

/** For a stream that can't be reached any more. False when nothing of it was recorded. */
internal suspend fun DownloadManagerCore.saveLostRecording(task: DownloadTask): Boolean {
    val work = MediaDownloader.workDir(appContext ?: return false, task.id)
    if (task.downloadedBytes <= 0 || !LiveRecorder.hasRecording(work)) return false
    LiveRecorder.stop(work)
    downloadDao?.updateTaskStatus(taskId = task.id, status = DownloadStatus.QUEUED.name, errorCode = null, errorMessage = LiveRecorder.SAVING)
    updateInMemoryTask(task.id) { it.copy(status = DownloadStatus.QUEUED, errorCode = null, errorMessage = LiveRecorder.SAVING) }
    return true
}

/** Whether trying [task] again can't help: the video has no such part. */
internal fun isPartMissing(task: DownloadTask): Boolean = task.status == DownloadStatus.FAILED && task.errorMessage == MediaCutter.TOO_SHORT

/** The page to open in the browser to get a fresh link: a video download's own page, else the referring page. */
fun DownloadManagerCore.refreshPageUrlFor(task: DownloadTask): String? {
    val page = MediaSourceRef.decode(task.extractorSourceUrl)?.pageUrl
        ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
    val referer = task.refererUrl?.takeIf { it.isNotBlank() }
    // A part of a file from a direct link: opening that would only start another download.
    if (page == task.url && task.downloadMode == MediaDownloadMode.HTTP) return referer ?: page
    return page ?: referer
}

/**
 * Applies a video picked in "Download video" to the video download whose link is being refreshed
 * ([taskId]) instead of adding a second download. The same quality and format carries on from
 * where it stopped; another quality or format from the same page starts that download over with
 * the new choice. Returns false when the pick isn't for that download (another site, a live
 * broadcast, a download that is running or finished); the caller then adds a new download.
 */
fun DownloadManagerCore.refreshMediaTaskFromPicker(context: Context, taskId: String, request: MediaDownloadRequest): Boolean {
    init(context)
    MediaPreferences.init(context)
    val task = _activeDownloads.value.firstOrNull { it.id == taskId } ?: return false
    val isRecording = isRecording(task)
    if (request.item.isLive != isRecording) return false
    if (task.status != DownloadStatus.NEEDS_REFRESH &&
        task.status != DownloadStatus.FAILED &&
        task.status != DownloadStatus.PAUSED
    ) return false
    val format = request.format
    val oldSource = MediaSourceRef.decode(task.extractorSourceUrl)
    val container = mediaContainerFor(request)
    val action = MediaRefreshPolicy.decide(
        taskMode = task.downloadMode,
        taskContainer = task.mergeContainer,
        source = oldSource,
        taskRefererUrl = task.refererUrl,
        pickedPageUrl = request.item.pageUrl,
        format = format,
        pickedContainer = container,
        pickedClip = request.clip
    )
    if (action == MediaRefreshPolicy.Action.NEW_DOWNLOAD) return false
    // What is recorded can't be loaded again.
    if (isRecording && action == MediaRefreshPolicy.Action.RESTART && task.downloadedBytes > 0) return false

    val restart = action == MediaRefreshPolicy.Action.RESTART
    val newSource = mediaSourceFor(request)
    val userAgent = mediaUserAgentFor(request) ?: task.userAgent
    val referer = mediaRefererFor(request) ?: task.refererUrl
    val title: String
    val destinationPath: String
    val mimeType: String
    val category: DownloadCategory
    var treeUri = task.destinationTreeUri
    if (restart) {
        // Keep the download's current name (it is already unique, and may have been edited);
        // only the extension follows the newly picked container.
        val oldFile = File(task.destinationPath)
        val fileName = oldFile.nameWithoutExtension.ifBlank { cleanMediaTitle(request.title).ifBlank { "video" } } + "." + container
        mimeType = inferMimeType(fileName, format.url)
        category = MdmFileUtils.classifyCategory(fileName, format.url, mimeType)
        val destination = if (fileName.equals(oldFile.name, ignoreCase = true)) {
            oldFile
        } else {
            // Of another type now, it moves to that type's folder, unless it was saved in a special one.
            val place = if (category != task.category && isSavedIn(SaveFolders.placeFor(task.category), task)) {
                SaveFolders.placeFor(category)
            } else {
                SavePlace(SaveFolder(oldFile.parent, task.destinationTreeUri))
            }
            treeUri = place.folder.treeUri
            resolveDestinationFile(fileName, place)
        }
        title = destination.name
        destinationPath = destination.absolutePath
    } else {
        title = task.title
        destinationPath = task.destinationPath
        mimeType = task.mimeType
        category = task.category
    }
    val totalBytes = if (restart) {
        format.sizeBytes.takeIf { it > 0 && !format.sizeIsEstimate && request.clip == null } ?: -1L
    } else {
        task.totalBytes
    }

    _refreshingTaskId.value = null
    stopRunningJob(taskId)
    hasExplicitTitle[taskId] = true
    autoRefreshAttemptsByTaskId.remove(taskId)
    runtimeOverlays[taskId] = RuntimeTaskOverlay(statusOverride = DownloadStatus.QUEUED)
    scope.launch {
        awaitInitialized()
        val dao = downloadDao ?: return@launch
        if (restart) {
            appContext?.let { MediaDownloader.cleanup(it, taskId) }
            taskByteCounters[taskId]?.set(0L)
            dao.updateTaskDownloadedBytes(taskId, 0L)
        }
        dao.updateResolvedMediaTask(
            taskId = taskId,
            title = title,
            url = format.url,
            refererUrl = referer,
            totalBytes = totalBytes,
            category = category.name,
            mimeType = mimeType,
            destinationPath = destinationPath,
            cookies = request.cookies ?: task.cookies,
            userAgent = userAgent,
            supportsRanges = if (restart) format.mode != null else task.supportsRanges,
            companionAudioUrl = format.audioUrl,
            mergeContainer = container,
            extractorSourceUrl = newSource.encode(),
            downloadMode = format.mode,
            thumbnailUrl = request.item.thumbnailUrl,
            customHeadersJson = encodeCustomHeadersJson(format.headers),
            errorMessage = null
        )
        dao.updateTaskTree(taskId, treeUri)
        dao.updateTaskStatus(taskId = taskId, status = DownloadStatus.QUEUED.name, errorCode = null, errorMessage = null)
        updateInMemoryTask(taskId) {
            it.copy(
                destinationTreeUri = treeUri,
                title = title,
                url = format.url,
                refererUrl = referer,
                totalBytes = totalBytes,
                downloadedBytes = if (restart) 0L else it.downloadedBytes,
                category = category,
                mimeType = mimeType,
                destinationPath = destinationPath,
                userAgent = userAgent,
                companionAudioUrl = format.audioUrl,
                mergeContainer = container,
                extractorSourceUrl = newSource.encode(),
                downloadMode = format.mode,
                status = DownloadStatus.QUEUED,
                errorCode = null,
                errorMessage = null
            )
        }
        runtimeOverlays.remove(taskId)
        pumpQueue()
    }
    return true
}

internal suspend fun DownloadManagerCore.tryRefreshMediaTask(task: DownloadTask): Boolean {
    val ctx = appContext ?: return false
    val dao = downloadDao ?: return false
    val source = MediaSourceRef.decode(task.extractorSourceUrl) ?: return false
    val refreshedMsg = "Link refreshed · Resuming…"
    if (task.downloadMode == MediaDownloadMode.YTDLP) {
        dao.updateTaskStatus(taskId = task.id, status = DownloadStatus.QUEUED.name, errorCode = null, errorMessage = refreshedMsg)
        updateInMemoryTask(task.id) { it.copy(status = DownloadStatus.QUEUED, errorCode = null, errorMessage = refreshedMsg) }
        return true
    }
    val outcome = runCatching {
        withTimeoutOrNull(90_000L) {
            MediaExtractor.extract(
                ctx,
                MediaExtractor.Request(
                    pageUrl = source.pageUrl,
                    sniffed = MediaSniffer.streamsForPage(source.pageUrl),
                    cookies = task.cookies,
                    userAgent = task.userAgent,
                    referer = null,
                    incognito = source.incognito,
                    isFresh = true
                )
            )
        }
    }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return false
    val formats = outcome.items.flatMap { it.formats }.map { MediaSounds.pick(it, source.sounds) }
    val match = formats.firstOrNull { source.selector != null && it.ytdlpSelector == source.selector }
        ?: formats.filter { it.isAudioOnly == source.audioOnly && it.height == source.height && (source.soundKey == null || it.sound?.key == source.soundKey) }
            .firstOrNull { (it.mode ?: MediaDownloadMode.HTTP) == task.downloadMode }
        ?: return false
    // Without its languages it would be another video than the one that was started.
    if ((match.mode ?: MediaDownloadMode.HTTP) != task.downloadMode || match.pickedSounds.map { it.key } != source.sounds.map { it.key }) return false
    val newSource = source.copy(streamUrl = match.url, sounds = match.pickedSounds, availableAt = match.availableAt).encode()
    dao.updateResolvedMediaTask(
        taskId = task.id,
        title = task.title,
        url = match.url,
        refererUrl = task.refererUrl,
        totalBytes = task.totalBytes,
        category = task.category.name,
        mimeType = task.mimeType,
        destinationPath = task.destinationPath,
        cookies = task.cookies,
        userAgent = match.headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: task.userAgent,
        supportsRanges = task.supportsRanges,
        companionAudioUrl = match.audioUrl,
        mergeContainer = task.mergeContainer,
        extractorSourceUrl = newSource,
        downloadMode = task.downloadMode,
        errorMessage = refreshedMsg
    )
    dao.updateTaskStatus(taskId = task.id, status = DownloadStatus.QUEUED.name, errorCode = null, errorMessage = refreshedMsg)
    updateInMemoryTask(task.id) {
        it.copy(
            url = match.url,
            companionAudioUrl = match.audioUrl,
            extractorSourceUrl = newSource,
            status = DownloadStatus.QUEUED,
            errorCode = null,
            errorMessage = refreshedMsg
        )
    }
    return true
}
