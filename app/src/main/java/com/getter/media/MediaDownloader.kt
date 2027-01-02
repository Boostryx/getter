package com.getter.media

import android.content.Context
import android.os.StatFs
import android.util.Base64
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import com.getter.core.ReadableIOException
import com.getter.core.FilePreallocator
import com.getter.core.PageCheck
import com.getter.core.UserPreferencesManager
import com.getter.core.cleanMediaTitle
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.nio.channels.Channels
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.coroutineContext

interface MediaTransferHost {
    val context: Context
    val taskId: String
    val counter: AtomicLong
    suspend fun onBytes(bytes: Int)
    fun accountOnly(bytes: Long)
    fun setTotalBytes(bytes: Long)
    fun setStage(message: String?)
    /** The video's title, for a download that was added without knowing it. */
    fun onTitle(title: String)
    /** The video is fine, but not all the subtitles that were picked are in it. */
    fun onSubtitlesMissing()
    /** Subtitles that were saved next to the video. */
    fun onSubtitleFiles(files: List<File>)
    /** The [quality] of a finished sound file. */
    fun onSoundSaved(quality: String)
    fun setConnections(count: Int)
    /** This is a live stream. [isGoingWell] when some of it was recorded since the last call. */
    fun onRecording(isGoingWell: Boolean)
    /** The recording ended by itself, for this reason. */
    fun onRecordingStopped(reason: String)
    /** The server didn't have [seconds] of the video. */
    fun onGaps(seconds: Double)
    /** The first pieces of a recording are stored. */
    fun onRecordingStored()
    fun onFinalizing(message: String)
    fun currentLimitKbps(): Int
    suspend fun awaitNetwork()
}

data class MediaJob(
    val mode: String,
    val url: String,
    val audioUrl: String?,
    val output: File,
    val session: MediaHttp.Session,
    val connections: Int,
    val source: MediaSourceRef?
)

object MediaDownloader {
    private const val RANGE_CHUNK = 4L * 1024 * 1024
    private const val MAX_SEGMENT_ATTEMPTS = 8
    private const val TAG = "GetterMedia"
    private const val DETAILS_LIMIT_MS = 90_000L
    /** A part is mostly small, and what is loaded ahead of it at its end is lost. */
    const val MOST_PART_CONNECTIONS = 4
    // A fresh yt-dlp download reports progress long before this much arrives; more on the first line means it resumed.
    private const val RESUME_GRACE_BYTES = 512L * 1024

    private val retryNotices = ConcurrentHashMap.newKeySet<String>()

    private fun noteRetry(host: MediaTransferHost, e: Exception, attempt: Int) {
        val m = e.message.orEmpty()
        val reason = when {
            e is java.net.SocketTimeoutException -> "the video server isn't responding"
            e is java.net.UnknownHostException -> "the video server's address can't be found"
            e is java.net.ConnectException -> "the video server refused the connection"
            m.contains("HTTP 429") || m.contains("HTTP 5") -> "the video server is busy"
            m.contains("HTTP 404") || m.contains("HTTP 400") -> "a part of the video isn't on the server yet"
            m.contains("HTTP 4") -> "the video server refused a request"
            else -> "connection problem"
        }
        retryNotices.add(host.taskId)
        host.setStage("Reconnecting: $reason (try ${attempt + 1} of $MAX_SEGMENT_ATTEMPTS)…")
    }

    private fun clearRetryNotice(host: MediaTransferHost) {
        if (retryNotices.remove(host.taskId)) host.setStage(null)
    }

    fun workDir(context: Context, taskId: String): File {
        val root = context.getExternalFilesDir("media_work") ?: File(context.filesDir, "media_work")
        return File(root, taskId.replace(Regex("[^A-Za-z0-9_-]"), "_"))
    }

    fun cleanup(context: Context, taskId: String) {
        runCatching { workDir(context, taskId).deleteRecursively() }
    }

    fun sweepOrphans(context: Context, keepTaskIds: Set<String>, minAgeMs: Long = 60 * 60 * 1000L): Long {
        var freed = 0L
        runCatching {
            val root = workDir(context, "probe").parentFile ?: return 0L
            val keep = keepTaskIds.map { workDir(context, it).name }.toSet()
            val cutoff = System.currentTimeMillis() - minAgeMs
            root.listFiles()?.filter { it.isDirectory && it.name !in keep && it.lastModified() <= cutoff }?.forEach {
                Log.i(TAG, "Removing leftover work folder ${it.name}")
                val size = it.walkBottomUp().filter { f -> f.isFile }.sumOf { f -> f.length() }
                if (it.deleteRecursively()) freed += size
            }
        }
        return freed
    }

    suspend fun run(job: MediaJob, host: MediaTransferHost): File {
        val work = workDir(host.context, host.taskId).apply { mkdirs() }
        Log.i(TAG, "Task ${host.taskId}: ${job.mode} from ${MediaHttp.hostOf(job.url)}" +
            (job.audioUrl?.let { " + audio from ${MediaHttp.hostOf(it)}" } ?: ""))
        try {
            // Their links expire like the video's, so the subtitles come first, while the links are fresh.
            val wanted = job.source?.subtitles.orEmpty().size
            if (wanted > 0) host.setStage("Getting subtitles…")
            val subtitles = MediaSubtitles.fetch(host.context, job, work)
            val cutter = job.source?.clip?.let { MediaCutter(host.context, it, work) }
            val asFiles = job.source?.subtitleFiles == true
            val inside = if (asFiles) emptyList() else subtitles
            var added = subtitles.size
            val onLeftOut = { added = 0 }
            // The video tools can only load whole videos well, so for a part Getter loads it itself, if it can.
            val direct = if (cutter != null && job.mode == MediaDownloadMode.YTDLP) directJob(job, host, work) else null
            val now = direct ?: job
            if (now.mode != MediaDownloadMode.YTDLP) awaitRelease(now, host)
            val saved = when (now.mode) {
                MediaDownloadMode.HLS -> runHls(now, host, work, inside, cutter, onLeftOut)
                MediaDownloadMode.HTTP -> runHttp(now, host, work, inside, cutter, onLeftOut)
                MediaDownloadMode.YTDLP -> runYtdlp(job, host, work, inside, cutter, onLeftOut)
                else -> throw IllegalArgumentException("Unknown media mode ${now.mode}")
            }
            if (asFiles && subtitles.isNotEmpty()) {
                val fitting = cutter?.fit(subtitles) ?: subtitles
                val files = MediaSubtitles.saveNextTo(host.context, saved, fitting)
                added -= fitting.size - files.size
                host.onSubtitleFiles(files)
            }
            if (job.source?.audioOnly == true) finishSong(job.source, saved, host, work)
            cleanup(host.context, host.taskId)
            if (added < wanted) host.onSubtitlesMissing()
            return saved
        } catch (e: MediaFailure) {
            // Trying again can't help, so nothing is kept for it.
            if (e.message == MediaCutter.TOO_SHORT) {
                cleanup(host.context, host.taskId)
                host.counter.set(0L)
            }
            throw e
        } finally {
            retryNotices.remove(host.taskId)
        }
    }

    /** Before the site releases its addresses, it answers as if they had expired. */
    private suspend fun awaitRelease(job: MediaJob, host: MediaTransferHost) {
        val left = releaseWaitMs(job.source?.availableAt ?: 0L, System.currentTimeMillis())
        if (left <= 0) return
        host.setStage("Connecting…")
        delay(left)
    }

    /** Never long, as the phone's clock may have been changed since. */
    internal fun releaseWaitMs(availableAt: Long, nowMs: Long): Long =
        if (availableAt <= 0) 0L else (availableAt * 1000 + 500 - nowMs).coerceIn(0L, 30_000L)

    private suspend fun finishSong(source: MediaSourceRef, file: File, host: MediaTransferHost, work: File) {
        SongFiles.qualityOf(file)?.let(host::onSoundSaved)
        if (!MediaPreferences.songDetails.value) return
        val told = runCatching { SongTags.from(JSONObject(File(work, SONG_FILE).readLines().last { it.isNotBlank() })) }.getOrNull()
        // The video tools have just read the page; before that, only the list with the song was known.
        val tags = told?.orElse(source.song) ?: source.song ?: return
        SongFiles.write(host.context, file, tags)
    }

    private const val SONG_FILE = "song.json"

    internal data class Track(val name: String, val playlist: HlsMediaPlaylist) {
        val dir: String get() = name
        val fileName: String get() = if (name == "v") "video" else "audio" + name.drop(1)
        val isFmp4: Boolean get() = playlist.isFragmentedMp4
    }

    internal suspend fun loadMedia(url: String, session: MediaHttp.Session, taskId: String, allowStored: Boolean = true): Pair<HlsMediaPlaylist, HlsMaster?> {
        val (text, finalUrl) = withContext(Dispatchers.IO) { MediaHttp.fetchText(url, session, taskId, allowStored) }
        if (!HlsParser.isPlaylist(text)) throw MediaLinkExpiredException(403, "The video link expired. Open the video's page again to refresh it")
        if (!HlsParser.isMaster(text)) return HlsParser.parseMedia(text, finalUrl) to null
        val master = HlsParser.parseMaster(text, finalUrl)
        val best = master.variants.maxByOrNull { it.bandwidth } ?: throw MediaFailure("This stream doesn't list any video quality to download")
        val (mt, mu) = withContext(Dispatchers.IO) { MediaHttp.fetchText(best.uri, session, taskId, allowStored) }
        if (!HlsParser.isPlaylist(mt)) throw MediaLinkExpiredException(403, "The video link expired. Open the video's page again to refresh it")
        return HlsParser.parseMedia(mt, mu) to master.takeIf { it.audioFor(best) != null }?.let {
            HlsMaster(listOf(best), master.renditions)
        }
    }

    private suspend fun runHls(
        job: MediaJob,
        host: MediaTransferHost,
        work: File,
        subtitles: List<SubtitleFile>,
        cutter: MediaCutter?,
        onSubtitlesLeftOut: () -> Unit
    ): File {
        val assembled = File(work, "assembled.json")
        val joined = runCatching {
            val o = JSONObject(assembled.readText())
            val more = o.optJSONArray("more")
            cutter?.startSec = o.getDouble("from")
            if (o.optDouble("gaps", 0.0) > 0) host.onGaps(o.getDouble("gaps"))
            listOf(o.getString("v"), o.optString("a")).plus((0 until (more?.length() ?: 0)).map { more!!.getString(it) })
                .filter { it.isNotBlank() }.map { File(it) }
        }.getOrNull()?.takeIf { files -> files.all { it.length() > 0L } }
        if (joined == null) assembled.delete()
        val picked = job.source?.sounds.orEmpty()
        suspend fun record(tracks: List<Track>?, soundUrl: String?): List<File> {
            val limitGb = job.source?.recordLimitGb ?: MediaPreferences.recordLimitGb
            val recorder = LiveRecorder(job, host, work, limitGb * 1024L * 1024 * 1024)
            val files = recorder.record(tracks, soundUrl)
            assembled.writeText(assembledJson(files, null))
            recorder.keepOnly(files)
            return files
        }
        val outs = if (joined != null) {
            joined
        } else if (LiveRecorder.hasRecording(work)) {
            record(null, null)
        } else {
            host.setStage("Reading video details…")
            val (videoPl, master) = loadMedia(job.url, job.session, host.taskId)
            val soundUrls = if (picked.isNotEmpty()) {
                picked.mapNotNull { it.url }
            } else {
                listOfNotNull(job.audioUrl ?: master?.let { m -> m.audioFor(m.variants.first())?.uri })
            }
            val sounds = soundUrls.mapIndexed { i, url -> Track(if (i == 0) "a" else "a${i + 1}", loadMedia(url, job.session, host.taskId).first) }
            var tracks = listOf(Track("v", videoPl)) + sounds
            for (t in tracks) {
                if (t.playlist.hasDrm) throw MediaFailure("This video is copy-protected and can't be downloaded")
                if (t.playlist.segments.isEmpty()) throw MediaFailure("This stream has no video data to download")
            }
            if (job.source?.isLive == true) return finishHls(job, host, record(tracks, soundUrls.firstOrNull()), subtitles, cutter, onSubtitlesLeftOut)
            if (tracks.any { it.playlist.isLive }) {
                host.setStage("Checking whether this is still live…")
                val ended = coroutineScope {
                    tracks.zip(listOf(job.url) + soundUrls).map { (track, url) ->
                        async { endedList(track.playlist, url, job, host) }
                    }.awaitAll()
                }
                if (null in ended) {
                    if (cutter != null) throw MediaFailure("This is live right now, so a part of it can't be saved yet")
                    return finishHls(job, host, record(tracks, soundUrls.firstOrNull()), subtitles, cutter, onSubtitlesLeftOut)
                }
                tracks = tracks.zip(ended.filterNotNull()) { track, playlist -> track.copy(playlist = playlist) }
                if (tracks.any { it.playlist.hasDrm }) throw MediaFailure("This video is copy-protected and can't be downloaded")
            }
            val pieces = cutter?.let { piecesFor(it.clip, tracks) }
            if (pieces != null) tracks = tracks.zip(pieces) { track, needed -> track.copy(playlist = needed.playlist) }
            discardMismatchedPieces(work, tracks)
            downloadSegments(job, host, work, tracks)
            WholeFile.deleteIn(work)
            val missingSec = tracks.maxOf { missingSeconds(work, it) }
            if (missingSec > 0) host.onGaps(missingSec)
            host.onFinalizing("Putting the video pieces together…")
            val joinedPieces = tracks.map { assemble(host, work, it) }
            val files = if (cutter != null && pieces != null) cutter.cutPieces(joinedPieces, pieces) else joinedPieces
            assembled.writeText(assembledJson(files, cutter, missingSec))
            files
        }
        return finishHls(job, host, outs, subtitles, cutter, onSubtitlesLeftOut)
    }

    private fun assembledJson(files: List<File>, cutter: MediaCutter?, missingSec: Double = 0.0): String = JSONObject().apply {
        if (missingSec > 0) put("gaps", missingSec)
        cutter?.let { put("from", it.startSec) }
        put("v", files[0].absolutePath)
        files.getOrNull(1)?.let { put("a", it.absolutePath) }
        if (files.size > 2) put("more", JSONArray(files.drop(2).map { it.absolutePath }))
    }.toString()

    private suspend fun finishHls(
        job: MediaJob,
        host: MediaTransferHost,
        files: List<File>,
        subtitles: List<SubtitleFile>,
        cutter: MediaCutter?,
        onSubtitlesLeftOut: () -> Unit
    ): File {
        host.onFinalizing(if (files.size > 1) "Merging video and audio…" else "Saving video…")
        val sounds = soundTracks(job.source?.sounds.orEmpty(), files.drop(1))
        return MediaMuxer.mux(host.context, files[0], sounds, job.output, cutter?.fit(subtitles) ?: subtitles, onSubtitlesLeftOut)
    }

    private fun piecesFor(clip: MediaClip, tracks: List<Track>): List<StreamPieces> {
        val end = clip.endSec?.toDouble()
        val video = tracks[0].playlist.piecesBetween(clip.startSec.toDouble(), end) ?: throw MediaCutter.tooShort()
        // The sound begins with the picture, not only where the part does.
        return listOf(video) + tracks.drop(1).map { it.playlist.piecesBetween(video.startSec, end) ?: throw MediaCutter.tooShort() }
    }

    /** The loaded [files] with their languages. A sound that is part of the video has no file. */
    private fun soundTracks(picked: List<MediaSound>, files: List<File>): List<SoundTrack> {
        if (picked.isEmpty()) return files.map { SoundTrack(it) }
        val left = files.iterator()
        return picked.mapNotNull { sound ->
            when {
                sound.url == null -> SoundTrack(null, sound)
                left.hasNext() -> SoundTrack(left.next(), sound)
                else -> null
            }
        }
    }

    /**
     * Many finished videos lack the mark that says so. A live playlist grows with every piece, so one that stays the
     * same for longer than a piece lasts has ended. Returns all its pieces, also those that came at the very end, or
     * null if it goes on.
     */
    private suspend fun endedList(playlist: HlsMediaPlaylist, url: String, job: MediaJob, host: MediaTransferHost): HlsMediaPlaylist? {
        if (!playlist.isLive) return playlist
        val longest = maxOf(playlist.targetDurationSec, playlist.segments.maxOf { it.durationSec })
        delay((longest * 1_600).toLong().coerceIn(4_000L, 60_000L))
        val now = try {
            loadMedia(url, job.session, host.taskId, allowStored = false).first
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't check whether a stream has ended: $e")
            return null
        }
        return when {
            !now.isLive -> now.withDropped(playlist)
            now.hasSameEndAs(playlist) -> playlist
            else -> null
        }
    }

    private val trackDir = Regex("v|a\\d*")

    // Pieces from an earlier try are kept only if they came from the same stream (see HlsResumeCheck).
    // Work folders from before this check have no fingerprint and are kept as they are.
    private fun discardMismatchedPieces(work: File, tracks: List<Track>) {
        val mark = File(work, "stream.fingerprint")
        val now = HlsResumeCheck.fingerprint(tracks.map { it.name to it.playlist })
        val before = runCatching { if (mark.exists()) mark.readText().trim() else null }.getOrNull()
        if (before != null && before != now) {
            Log.i(TAG, "Stream changed since the last try; downloading its pieces again")
            work.listFiles()?.filter { it.isDirectory && trackDir.matches(it.name) }?.forEach { it.deleteRecursively() }
        }
        if (before != now) writeAtomically(mark, now.toByteArray(Charsets.UTF_8))
    }

    private fun segFile(work: File, track: Track, index: Int) = File(File(work, track.dir), "%06d.seg".format(Locale.ROOT, index))
    private fun initFile(work: File, track: Track, n: Int) = File(File(work, track.dir), "init_%03d.mp4".format(Locale.ROOT, n))

    private suspend fun downloadSegments(job: MediaJob, host: MediaTransferHost, work: File, tracks: List<Track>) = coroutineScope {
        val keyCache = ConcurrentHashMap<String, ByteArray>()
        val keyLock = Mutex()
        val totalSegments = tracks.sumOf { it.playlist.segments.size }
        var doneBytes = 0L
        var doneCount = 0
        val pending = ArrayList<Pair<Track, HlsSegment>>()
        for (t in tracks) {
            File(work, t.dir).mkdirs()
            for (s in t.playlist.segments) {
                val f = segFile(work, t, s.index)
                // An empty one marks a piece that was missing. The server may have it by now.
                if (f.length() > 0L) { doneBytes += f.length(); doneCount++ } else pending += t to s
            }
            val inits = t.playlist.segments.mapNotNull { it.init }.distinct()
            inits.forEachIndexed { n, init ->
                val f = initFile(work, t, n)
                if (!f.exists()) {
                    val bytes = withContext(Dispatchers.IO) {
                        retrying(host) { MediaHttp.fetchBytes(init.uri, job.session, init.byteRange, host.taskId, 32 * 1024 * 1024) }
                    }
                    writeAtomically(f, unlockInit(job, host, t, init, bytes, File(work, t.dir)))
                }
            }
        }
        host.counter.set(doneBytes)
        val bytesDone = AtomicLong(doneBytes)
        val countDone = AtomicInteger(doneCount)
        val skipped = AtomicInteger(0)
        fun publishEstimate() {
            val c = countDone.get()
            if (c <= 0) return
            val est = (bytesDone.get().toDouble() / c * totalSegments).toLong()
            host.setTotalBytes(maxOf(est, host.counter.get()))
        }
        publishEstimate()
        host.setStage(null)

        val queue = Channel<Pair<Track, HlsSegment>>(Channel.UNLIMITED)
        pending.forEach { queue.trySend(it) }
        queue.close()
        val workers = job.connections.coerceIn(1, 16).coerceAtMost(maxOf(1, pending.size))
        host.setConnections(workers)
        repeat(workers) {
            launch(Dispatchers.IO) {
                for ((track, seg) in queue) {
                    val f = segFile(work, track, seg.index)
                    val written = fetchSegment(job, host, seg, f, keyCache, keyLock)
                    if (written < 0) {
                        if (skipped.incrementAndGet() > mostMissing(totalSegments)) {
                            throw MediaFailure("Too many parts of this video are missing on the server, so it can't be completed")
                        }
                        writeAtomically(f, ByteArray(0))
                    }
                    bytesDone.addAndGet(maxOf(0L, written))
                    countDone.incrementAndGet()
                    publishEstimate()
                }
            }
        }
    }

    /** A video with a small gap is better than none, but not one that is mostly gaps. */
    internal fun mostMissing(pieces: Int): Int = minOf(maxOf(2, pieces / 100), pieces / 4)

    private fun missingSeconds(work: File, track: Track): Double =
        track.playlist.segments.sumOf { if (segFile(work, track, it.index).length() == 0L) it.durationSec else 0.0 }

    /** In some encrypted streams the start block is encrypted like the pieces. */
    internal suspend fun unlockInit(job: MediaJob, host: MediaTransferHost, track: Track, init: HlsInit, bytes: ByteArray, folder: File): ByteArray {
        val segment = track.playlist.segments.first { it.init == init }
        val key = segment.key?.takeIf { it.isAes128 } ?: return bytes
        val boxName = if (bytes.size >= 8) String(bytes, 4, 4, Charsets.ISO_8859_1) else ""
        if (boxName in setOf("ftyp", "styp", "moov")) return bytes
        val iv = key.iv ?: HlsParser.sequenceIv(segment.sequence)
        val locked = File(folder, "${track.name}.init.locked")
        val open = File(folder, "${track.name}.init.open")
        return try {
            locked.writeBytes(bytes)
            decryptFile(locked, open, fetchKey(job, host, key), iv)
            open.readBytes()
        } finally {
            locked.delete()
            open.delete()
        }
    }

    /** Returns the size, or -1 when the server doesn't have the piece. */
    internal suspend fun fetchSegment(
        job: MediaJob,
        host: MediaTransferHost,
        seg: HlsSegment,
        target: File,
        keyCache: ConcurrentHashMap<String, ByteArray>,
        keyLock: Mutex
    ): Long {
        val raw = File(target.parentFile, target.name + ".part")
        var attempt = 0
        var forbiddenSeen = 0
        while (true) {
            coroutineContext.ensureActive()
            attempt++
            var counted = 0L
            var conn: HttpURLConnection? = null
            try {
                suspend fun receive(from: HttpURLConnection, to: File, most: Long) = FileOutputStream(to).use { out ->
                    from.inputStream.use { input ->
                        val buf = ByteArray(128 * 1024)
                        while (counted < most) {
                            val n = input.read(buf, 0, minOf(buf.size.toLong(), most - counted).toInt())
                            if (n < 0) break
                            out.write(buf, 0, n)
                            counted += n
                            host.counter.addAndGet(n.toLong())
                            host.onBytes(n)
                        }
                    }
                }
                val range = seg.byteRange
                val whole = range?.let { WholeFile.of(target.parentFile!!.parentFile!!, seg.uri) }
                val isLoaded = range != null && whole != null && WholeFile.has(whole, range)
                if (!isLoaded) conn = MediaHttp.open(seg.uri, job.session, range = range?.header, taskId = host.taskId)
                val code = conn?.responseCode ?: 200
                if (code == 404 || code == 400) {
                    if (attempt >= 3) return -1L
                    throw IOException("HTTP $code for a segment")
                }
                if (code == 401 || code == 403 || code == 410) {
                    forbiddenSeen++
                    if (forbiddenSeen >= 2) conn?.let { MediaHttp.checkResponse(it, "a stream segment") }
                    throw IOException("HTTP $code for a segment")
                }
                if (code == 429 || code == 503) throw IOException("HTTP $code (server busy)")
                conn?.let { MediaHttp.checkResponse(it, "a stream segment") }
                val isJustThePiece = range != null && range.offset == 0L && conn?.contentLengthLong == range.length
                if (range != null && whole != null && code == 200 && !isJustThePiece) {
                    MediaHttp.release(conn, host.taskId)
                    // One at a time, so that the others find it loaded.
                    keyLock.withLock {
                        if (!WholeFile.has(whole, range)) {
                            val all = MediaHttp.open(seg.uri, job.session, taskId = host.taskId)
                            conn = all
                            MediaHttp.checkResponse(all, "a stream segment")
                            val unfinished = File(whole.path + ".part")
                            receive(all, unfinished, Long.MAX_VALUE)
                            if (!unfinished.renameTo(whole)) throw IOException("Couldn't write ${whole.name}")
                        }
                    }
                    if (!WholeFile.cut(whole, range, raw)) return -1L
                } else {
                    val from = conn ?: throw IOException("No connection")
                    val start = HlsByteRange.startIn(from.getHeaderField("Content-Range"))
                    if (range != null && start != null && start != range.offset) throw IOException("The server sent another part of the file")
                    receive(from, raw, range?.length ?: Long.MAX_VALUE)
                }
                if (isWebPage(raw)) {
                    if (attempt >= 3) {
                        host.counter.addAndGet(-counted)
                        raw.delete()
                        return -1L
                    }
                    throw IOException("The server sent a web page for a segment")
                }
                val key = seg.key?.takeIf { it.isAes128 }
                val written = finishSegment(job, host, raw, target, seg, key, keyCache, keyLock)
                clearRetryNotice(host)
                return written
            } catch (e: CancellationException) {
                host.counter.addAndGet(-counted)
                raw.delete()
                throw e
            } catch (e: MediaLinkExpiredException) {
                host.counter.addAndGet(-counted)
                raw.delete()
                throw e
            } catch (e: MediaFailure) {
                host.counter.addAndGet(-counted)
                raw.delete()
                throw e
            } catch (e: Exception) {
                host.counter.addAndGet(-counted)
                raw.delete()
                coroutineContext.ensureActive()
                Log.w(TAG, "Segment ${seg.index} from ${MediaHttp.hostOf(seg.uri)} failed (attempt $attempt): $e")
                if (isStorageError(e)) throw e
                if (attempt >= MAX_SEGMENT_ATTEMPTS) throw e
                noteRetry(host, e, attempt)
                host.awaitNetwork()
                delay(minOf(15_000L, 500L * (1L shl minOf(attempt, 5))))
            } finally {
                MediaHttp.release(conn, host.taskId)
            }
        }
    }

    /** Whether [file] is an error page. Some servers put a little other content before the real one, so the start isn't enough. */
    private fun isWebPage(file: File): Boolean = RandomAccessFile(file, "r").use { f ->
        val start = ByteArray(minOf(f.length(), PageCheck.HEAD_BYTES.toLong()).toInt())
        f.readFully(start)
        if (!PageCheck.startsLikePage(start)) return false
        val head = ByteArray(minOf(f.length(), 2L * 1024 * 1024).toInt())
        f.seek(0)
        f.readFully(head)
        SegmentRepair.mediaStartOffset(head) == 0
    }

    private suspend fun finishSegment(
        job: MediaJob,
        host: MediaTransferHost,
        raw: File,
        target: File,
        seg: HlsSegment,
        key: HlsKey?,
        keyCache: ConcurrentHashMap<String, ByteArray>,
        keyLock: Mutex
    ): Long {
        var data = raw
        if (key != null) {
            val cacheKey = key.uri.orEmpty()
            val keyBytes = keyCache[cacheKey] ?: keyLock.withLock {
                keyCache[cacheKey] ?: fetchKey(job, host, key).also { keyCache[cacheKey] = it }
            }
            val iv = key.iv ?: HlsParser.sequenceIv(seg.sequence)
            val dec = File(raw.parentFile, raw.name + ".dec")
            decryptFile(raw, dec, keyBytes, iv)
            raw.delete()
            data = dec
        }
        val offset = RandomAccessFile(data, "r").use { f ->
            val headLen = minOf(f.length(), 2L * 1024 * 1024).toInt()
            val head = ByteArray(headLen)
            f.readFully(head)
            SegmentRepair.mediaStartOffset(head, headLen)
        }
        val finalLen = if (offset > 0) {
            val cut = File(data.parentFile, data.name + ".cut")
            RandomAccessFile(data, "r").use { input ->
                input.seek(offset.toLong())
                FileOutputStream(cut).use { out ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                }
            }
            data.delete()
            data = cut
            cut.length()
        } else data.length()
        if (!data.renameTo(target)) {
            MediaMuxer.moveFile(data, target)
        }
        return finalLen
    }

    private suspend fun fetchKey(job: MediaJob, host: MediaTransferHost, key: HlsKey): ByteArray {
        val uri = key.uri ?: throw MediaFailure("This video is locked and its key is missing, so it can't be downloaded")
        val raw = if (uri.startsWith("data:", true)) {
            Base64.decode(uri.substringAfter(","), Base64.DEFAULT)
        } else {
            withContext(Dispatchers.IO) { retrying(host) { MediaHttp.fetchBytes(uri, job.session, taskId = host.taskId, limit = 4096) } }
        }
        return normalizeKey(raw) ?: throw MediaLinkExpiredException(403, "The video link expired. Open the video's page again to refresh it")
    }

    fun normalizeKey(raw: ByteArray): ByteArray? {
        if (raw.size == 16) return raw
        val text = String(raw, Charsets.ISO_8859_1).trim()
        if (text.length == 32 && text.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
            return ByteArray(16) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        }
        val b64 = runCatching { Base64.decode(text, Base64.DEFAULT) }.getOrNull()
        if (b64 != null && b64.size == 16) return b64
        return null
    }

    private fun decryptFile(src: File, dst: File, key: ByteArray, iv: ByteArray) {
        fun run(transform: String) {
            val cipher = Cipher.getInstance(transform)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            CipherInputStream(src.inputStream().buffered(256 * 1024), cipher).use { input ->
                dst.outputStream().buffered(256 * 1024).use { out -> input.copyTo(out, 256 * 1024) }
            }
        }
        try {
            run("AES/CBC/PKCS5Padding")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            run("AES/CBC/NoPadding")
        }
    }

    private suspend fun assemble(host: MediaTransferHost, work: File, track: Track): File {
        val allInits = track.playlist.segments.mapNotNull { it.init }.distinct()
        val runs = track.playlist.runsWithOneInit { init ->
            java.nio.ByteBuffer.wrap(initFile(work, track, allInits.indexOf(init)).readBytes())
        }
        if (runs.size > 1) return assembleRuns(host, work, track, allInits, runs)
        val out = File(work, track.fileName + if (track.name == "v") ".${if (track.isFmp4) "mp4" else "ts"}" else ".${if (track.isFmp4) "m4a" else "stream"}")
        val inits = track.playlist.segments.mapNotNull { it.init }.distinct()
        FileOutputStream(out).use { os ->
            var lastInit: HlsInit? = null
            for (seg in track.playlist.segments) {
                if (seg.init != null && seg.init != lastInit) {
                    val n = inits.indexOf(seg.init)
                    initFile(work, track, n).inputStream().use { it.copyTo(os, 256 * 1024) }
                    lastInit = seg.init
                }
                val f = segFile(work, track, seg.index)
                if (f.exists()) {
                    f.inputStream().use { it.copyTo(os, 512 * 1024) }
                    f.delete()
                }
            }
        }
        if (out.length() == 0L) throw MediaFailure("The server sent no video data for this stream. Try another quality")
        return out
    }

    private suspend fun assembleRuns(
        host: MediaTransferHost,
        work: File,
        track: Track,
        inits: List<HlsInit>,
        runs: List<List<HlsSegment>>
    ): File {
        Log.i(TAG, "Joining ${runs.size} parts of a stream")
        val useTs = inits.indices.all { MediaMuxer.fitsIntoTs(initFile(work, track, it).readBytes()) }
        // One sound track can't change its format midway: players would play the rest too slow or too fast.
        val oneSound = inits.indices.mapNotNull { MediaMuxer.soundFormatOf(initFile(work, track, it).readBytes()) }.distinct().size > 1
        // With enough room the pieces stay until all are joined, so trying again doesn't load them again.
        val size = track.playlist.segments.sumOf { segFile(work, track, it.index).length() }
        val keepPieces = runCatching { StatFs(work.path).availableBytes }.getOrDefault(0L) > size * 3
        val parts = ArrayList<MediaMuxer.StreamPart>()
        runs.forEachIndexed { n, run ->
            coroutineContext.ensureActive()
            val files = run.map { segFile(work, track, it.index) }.filter { it.length() > 0L }
            if (files.isEmpty()) return@forEachIndexed
            val plain = File(work, "${track.name}_part$n.mp4")
            FileOutputStream(plain).use { os ->
                run.first().init?.let { init -> initFile(work, track, inits.indexOf(init)).inputStream().use { it.copyTo(os) } }
                files.forEach { f -> f.inputStream().use { it.copyTo(os, 512 * 1024) } }
            }
            val part = if (useTs) File(work, "${track.name}_part$n.ts").also { MediaMuxer.toTs(host.context, plain, it, oneSound) } else plain
            if (useTs) plain.delete()
            if (!keepPieces) files.forEach { it.delete() }
            parts += MediaMuxer.StreamPart(part, run.sumOf { it.durationSec })
        }
        if (parts.isEmpty()) throw MediaFailure("The server sent no video data for this stream. Try another quality")
        val out = File(work, track.fileName + if (useTs) ".ts" else ".mkv")
        MediaMuxer.joinParts(host.context, parts, File(work, "${track.name}_parts.txt"), out)
        parts.forEach { it.file.delete() }
        for (segment in track.playlist.segments) segFile(work, track, segment.index).delete()
        return out
    }

    private data class RangedFile(
        val label: String,
        val url: String,
        val file: File,
        val state: File,
        var size: Long = -1L,
        var ranges: Boolean = false
    ) {
        val sequentialMark: File get() = File(file.parentFile, file.name + ".seq")
    }

    private suspend fun runHttp(
        job: MediaJob,
        host: MediaTransferHost,
        work: File,
        subtitles: List<SubtitleFile>,
        cutter: MediaCutter?,
        onSubtitlesLeftOut: () -> Unit
    ): File {
        val picked = job.source?.sounds.orEmpty()
        val sounds = if (picked.isNotEmpty()) picked.mapNotNull { it.url } else listOfNotNull(job.audioUrl)
        val parts = listOf(RangedFile("video", job.url, File(work, "video.bin"), File(work, "video.chunks"))) + sounds.mapIndexed { i, url ->
            val name = if (i == 0) "audio" else "audio${i + 1}"
            RangedFile(name, url, File(work, "$name.bin"), File(work, "$name.chunks"))
        }
        host.setStage("Connecting…")
        val files = if (cutter == null) {
            downloadRanged(job, host, parts)
            parts.map { it.file }
        } else {
            downloadPart(job, host, work, parts, cutter)
        }
        val fitting = cutter?.fit(subtitles) ?: subtitles
        val outExt = job.output.extension.lowercase(Locale.ROOT)
        host.onFinalizing(if (files.size > 1) "Merging video and audio…" else "Saving…")
        return if (files.size > 1) {
            MediaMuxer.mux(host.context, files[0], soundTracks(picked, files.drop(1)), job.output, fitting, onSubtitlesLeftOut)
        } else if (outExt in setOf("mp3", "m4a", "opus", "ogg")) {
            MediaMuxer.mux(host.context, null, listOf(SoundTrack(files[0])), job.output)
        } else {
            MediaMuxer.mux(host.context, files[0], emptyList(), job.output, fitting, onSubtitlesLeftOut)
        }
    }

    /** Loads only what [cutter] needs, if the server lets Getter choose. Otherwise everything, to cut it afterwards. */
    private suspend fun downloadPart(job: MediaJob, host: MediaTransferHost, work: File, parts: List<RangedFile>, cutter: MediaCutter): List<File> {
        for (p in parts) probePart(job, host, p)
        if (parts.any { !it.ranges || it.size <= 0 }) {
            downloadRanged(job, host, parts)
            host.onFinalizing("Cutting out your part…")
            return cutter.cut(parts.map { it.file.absolutePath })
        }
        val pieces = LoadedPieces(File(work, "loaded"))
        host.counter.set(pieces.size())
        val expected = cutter.clip.share?.let { share -> (parts.sumOf { it.size } * share).toLong() } ?: 0L
        fun showTotal() = host.setTotalBytes(maxOf(expected, if (expected > 0) host.counter.get() else 0L))
        showTotal()
        host.setStage(null)
        val connections = job.connections.coerceIn(1, MOST_PART_CONNECTIONS)
        host.setConnections(connections)
        return coroutineScope {
            PartServer(parts.map { it.size }, connections) { file, range ->
                // After a pause, FFmpeg asks for the same pieces again.
                pieces.getOrLoad("$file-${parts[file].size}", range) {
                    val bytes = java.io.ByteArrayOutputStream((range.last - range.first + 1).toInt())
                    fetchRange(job, host, parts[file], range.first, range.last) { bytes.apply { reset() } }
                    showTotal()
                    bytes.toByteArray()
                }
            }.use { server ->
                server.start(this)
                val files = try {
                    cutter.cut(parts.indices.map(server::addressOf))
                } catch (e: MediaFailure) {
                    throw server.failure ?: e
                }
                server.failure?.let { throw it }
                files
            }
        }
    }

    private fun savedSize(p: RangedFile): Long =
        runCatching { if (p.state.exists()) JSONObject(p.state.readText()).optLong("size", -1L) else -1L }.getOrDefault(-1L)

    private suspend fun probePart(job: MediaJob, host: MediaTransferHost, p: RangedFile) {
        var probe = MediaHttp.Probe(-1L, null, false, 0)
        for (attempt in 1..3) {
            coroutineContext.ensureActive()
            probe = withContext(Dispatchers.IO) { MediaHttp.probe(p.url, job.session) }
            if (probe.code != 0) break
            host.awaitNetwork()
            delay(1_000L * attempt)
        }
        if (probe.code == 401 || probe.code == 403 || probe.code == 410) {
            throw MediaLinkExpiredException(probe.code, "The video link expired. Open the video's page again to refresh it")
        }
        val saved = savedSize(p)
        when {
            probe.ranges -> { p.size = probe.size; p.ranges = true }
            probe.code == 0 && saved > 0 -> { p.size = saved; p.ranges = true }
            else -> { p.size = probe.size; p.ranges = false }
        }
    }

    private suspend fun downloadRanged(job: MediaJob, host: MediaTransferHost, parts: List<RangedFile>) = coroutineScope {
        for (p in parts) probePart(job, host, p)
        val chunksByPart = parts.associateWith { p -> if (p.ranges && p.size > 0) ((p.size + RANGE_CHUNK - 1) / RANGE_CHUNK).toInt() else 0 }
        val done = parts.associateWith { p -> loadChunkState(p, chunksByPart.getValue(p)) }
        val total = parts.sumOf { maxOf(0L, it.size) }
        if (total > 0) host.setTotalBytes(total)
        var already = 0L
        for (p in parts) {
            val n = chunksByPart.getValue(p)
            for (i in 0 until n) if (done.getValue(p)[i]) already += chunkLength(p, i)
            if (n == 0 && p.file.exists()) already += p.file.length()
        }
        host.counter.set(already)
        host.setStage(null)

        val queue = Channel<Pair<RangedFile, Int>>(Channel.UNLIMITED)
        for (p in parts) {
            val n = chunksByPart.getValue(p)
            if (n == 0) queue.trySend(p to -1)
            for (i in 0 until n) if (!done.getValue(p)[i]) queue.trySend(p to i)
        }
        queue.close()
        val jobs = parts.sumOf { p -> chunksByPart.getValue(p).let { n -> if (n == 0) 1 else done.getValue(p).count { !it } } }
        val workers = job.connections.coerceIn(1, 16).coerceAtMost(maxOf(1, jobs))
        host.setConnections(workers)
        repeat(workers) {
            launch(Dispatchers.IO) {
                for ((part, index) in queue) {
                    if (index < 0) {
                        fetchWhole(job, host, part)
                    } else {
                        fetchChunk(job, host, part, index)
                        synchronized(part) {
                            done.getValue(part)[index] = true
                            saveChunkState(part, done.getValue(part))
                        }
                    }
                }
            }
        }
    }

    private fun chunkLength(p: RangedFile, i: Int): Long = minOf(RANGE_CHUNK, p.size - i * RANGE_CHUNK)

    /** Gives a ranged part file its full size, reserving the space when the setting is on. */
    private fun sizeRangedFile(p: RangedFile) {
        if (UserPreferencesManager.preallocateDiskSpace.value) {
            when (FilePreallocator.reserve(p.file, p.size)) {
                FilePreallocator.Result.RESERVED -> return
                FilePreallocator.Result.NOT_ENOUGH_SPACE -> throw IOException("Not enough storage space available")
                FilePreallocator.Result.UNSUPPORTED -> Unit
            }
        }
        RandomAccessFile(p.file, "rw").use { it.setLength(p.size) }
    }

    private fun loadChunkState(p: RangedFile, n: Int): BooleanArray {
        val arr = BooleanArray(n)
        if (n == 0) {
            if (!p.sequentialMark.exists()) {
                p.file.delete()
                p.state.delete()
                p.sequentialMark.createNewFile()
            }
            return arr
        }
        p.sequentialMark.delete()
        if (!p.state.exists() || !p.file.exists() || p.file.length() != p.size) {
            p.state.delete()
            sizeRangedFile(p)
            return arr
        }
        runCatching {
            val o = JSONObject(p.state.readText())
            if (o.optLong("size") != p.size) return arr
            val list = o.optJSONArray("done") ?: JSONArray()
            for (k in 0 until list.length()) list.optInt(k, -1).takeIf { it in 0 until n }?.let { arr[it] = true }
        }
        return arr
    }

    private fun saveChunkState(p: RangedFile, done: BooleanArray) {
        val list = JSONArray()
        done.forEachIndexed { i, d -> if (d) list.put(i) }
        val tmp = File(p.state.parentFile, p.state.name + ".tmp")
        tmp.writeText(JSONObject().put("size", p.size).put("done", list).toString())
        if (!tmp.renameTo(p.state)) { p.state.delete(); tmp.renameTo(p.state) }
    }

    private suspend fun fetchChunk(job: MediaJob, host: MediaTransferHost, part: RangedFile, index: Int) {
        val start = index * RANGE_CHUNK
        fetchRange(job, host, part, start, start + chunkLength(part, index) - 1) {
            Channels.newOutputStream(RandomAccessFile(part.file, "rw").apply { seek(start) }.channel)
        }
    }

    /** Loads the bytes from [start] to [end]. Each try begins anew with what [open] gives. */
    private suspend fun fetchRange(job: MediaJob, host: MediaTransferHost, part: RangedFile, start: Long, end: Long, open: () -> OutputStream) {
        var attempt = 0
        while (true) {
            coroutineContext.ensureActive()
            attempt++
            var counted = 0L
            var conn: HttpURLConnection? = null
            try {
                conn = MediaHttp.open(part.url, job.session, range = "bytes=$start-$end", taskId = host.taskId)
                MediaHttp.checkResponse(conn, "the ${part.label} stream")
                val partial = conn.responseCode == 206
                open().use { out ->
                    conn.inputStream.use { input ->
                        val buf = ByteArray(128 * 1024)
                        var skip = if (partial) 0L else start
                        var remaining = end - start + 1
                        while (remaining > 0) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf, 0, minOf(buf.size.toLong(), remaining + skip).toInt())
                            if (n < 0) break
                            var off = 0
                            var len = n
                            if (skip > 0) {
                                val s = minOf(skip, n.toLong()).toInt()
                                skip -= s; off = s; len = n - s
                                if (len == 0) continue
                            }
                            out.write(buf, off, len)
                            remaining -= len
                            counted += len
                            host.counter.addAndGet(len.toLong())
                            host.onBytes(len)
                        }
                        if (remaining > 0) throw IOException("Connection closed early")
                    }
                }
                clearRetryNotice(host)
                return
            } catch (e: CancellationException) {
                host.counter.addAndGet(-counted)
                throw e
            } catch (e: MediaLinkExpiredException) {
                host.counter.addAndGet(-counted)
                throw e
            } catch (e: Exception) {
                host.counter.addAndGet(-counted)
                coroutineContext.ensureActive()
                Log.w(TAG, "Bytes $start-$end of ${part.label} from ${MediaHttp.hostOf(part.url)} failed (attempt $attempt): $e")
                if (isStorageError(e) || attempt >= MAX_SEGMENT_ATTEMPTS) throw e
                noteRetry(host, e, attempt)
                host.awaitNetwork()
                delay(minOf(15_000L, 500L * (1L shl minOf(attempt, 5))))
            } finally {
                MediaHttp.release(conn, host.taskId)
            }
        }
    }

    private suspend fun fetchWhole(job: MediaJob, host: MediaTransferHost, part: RangedFile) {
        var attempt = 0
        while (true) {
            coroutineContext.ensureActive()
            attempt++
            val have = if (part.file.exists()) part.file.length() else 0L
            if (part.size > 0 && have == part.size) return
            var conn: HttpURLConnection? = null
            try {
                conn = MediaHttp.open(part.url, job.session, range = if (have > 0) "bytes=$have-" else null, taskId = host.taskId)
                if (have > 0 && conn.responseCode == 416) return
                MediaHttp.checkResponse(conn, "the ${part.label} stream")
                clearRetryNotice(host)
                val append = have > 0 && conn.responseCode == 206
                if (!append && have > 0) host.counter.addAndGet(-have)
                FileOutputStream(part.file, append).use { out ->
                    conn.inputStream.use { input ->
                        val buf = ByteArray(128 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            host.counter.addAndGet(n.toLong())
                            host.onBytes(n)
                        }
                    }
                }
                if (part.size > 0 && part.file.length() < part.size) throw IOException("Connection closed early")
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: MediaLinkExpiredException) {
                throw e
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                Log.w(TAG, "${part.label} stream from ${MediaHttp.hostOf(part.url)} failed (attempt $attempt): $e")
                if (isStorageError(e)) throw e
                if (part.file.length() > have + 512 * 1024) attempt = 0
                if (attempt >= MAX_SEGMENT_ATTEMPTS) throw e
                noteRetry(host, e, attempt)
                host.awaitNetwork()
                delay(minOf(15_000L, 500L * (1L shl minOf(attempt, 5))))
            } finally {
                MediaHttp.release(conn, host.taskId)
            }
        }
    }

    private val audioTargets = setOf("mp3", "m4a", "opus", "ogg", "flac", "wav")

    private fun selectorFor(source: MediaSourceRef?, audioTarget: Boolean): String {
        val height = source?.height ?: 0
        val fallback = when {
            audioTarget || source?.audioOnly == true -> "ba/b"
            height > 0 -> "bv*[height<=$height]+ba/b[height<=$height]/bv*+ba/b"
            else -> "bv*+ba/b"
        }
        return source?.selector?.takeIf { it.isNotBlank() }?.let { "$it/$fallback" } ?: fallback
    }

    /** Whether the download still has only its stand-in name. */
    private fun isUnnamed(job: MediaJob): Boolean = job.source?.placeholder?.let { job.output.name.startsWith(it) } == true

    /** Gives [request] what the page was opened with. Returns the file with the cookies, to delete it afterwards. */
    private fun addSession(request: YoutubeDLRequest, job: MediaJob, context: Context, work: File): File? {
        job.session.userAgent?.takeIf { it.isNotBlank() }?.let { request.addOption("--user-agent", it) }
        job.session.referer?.takeIf { it.isNotBlank() }?.let { request.addOption("--referer", it) }
        job.session.headers.forEach { (k, v) -> request.addOption("--add-header", "$k:$v") }
        MediaRuntime.applyNetworkOptions(request)
        val cookieFile = job.session.cookies?.takeIf { it.isNotBlank() }?.let { writeCookies(context, job.url, it, work) }
        cookieFile?.let { request.addOption("--cookies", it.absolutePath) }
        return cookieFile
    }

    /** The same download with the addresses of the video itself, or null when only the video tools can load it. */
    private suspend fun directJob(job: MediaJob, host: MediaTransferHost, work: File): MediaJob? {
        val source = job.source ?: return null
        if (source.sounds.size > 1) return null
        host.setStage("Reading video details…")
        val wanted = job.output.extension.lowercase(Locale.ROOT)
        val isSound = wanted in audioTargets
        val request = YoutubeDLRequest(job.url)
        request.addOption("--dump-single-json")
        request.addOption("-f", selectorFor(source, isSound))
        request.addOption("--no-playlist")
        request.addOption("--playlist-items", "1")
        request.addOption("--no-check-formats")
        request.addOption("--no-cache-dir")
        val cookieFile = addSession(request, job, host.context, work)
        val answer = try {
            withTimeoutOrNull(DETAILS_LIMIT_MS) {
                MediaRuntime.runYtdlp(host.context, request, "part-" + host.taskId, cookieFile != null && job.session.allowBrowserCookies)
            }?.out.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't get the addresses for a part: ${e.message?.takeLast(300)}")
            return null
        } finally {
            cookieFile?.delete()
        }
        val info = runCatching { JSONObject(answer.substring(answer.indexOf('{'), answer.lastIndexOf('}') + 1)) }.getOrNull() ?: return null
        val format = MediaExtractor.pickedFormat(info, job.url, isSound) ?: return null
        val extension = if (isSound) MediaClip.soundExtension(wanted, format.acodec) ?: return null else wanted
        if (isSound) File(work, SONG_FILE).writeText(info.apply { remove("formats"); remove("requested_formats") }.toString())
        val title = if (isUnnamed(job)) cleanMediaTitle(info.optString("title")).takeIf { it.isNotBlank() }?.plus(source.clip?.nameSuffix.orEmpty()) else null
        title?.let(host::onTitle)
        fun header(name: String) = format.headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
        return job.copy(
            mode = format.mode ?: MediaDownloadMode.HTTP,
            url = format.url,
            audioUrl = format.audioUrl,
            output = File(job.output.parentFile, (title ?: job.output.nameWithoutExtension) + "." + extension),
            session = job.session.copy(
                userAgent = header("User-Agent") ?: job.session.userAgent,
                referer = header("Referer") ?: job.session.referer ?: job.url,
                headers = format.headers
            ),
            source = source.copy(sounds = emptyList(), availableAt = format.availableAt)
        )
    }

    private val progressRegex = Regex("""\[getter]\s+(\S+)\s+(\S+)\s+(\S+)""")

    private suspend fun runYtdlp(
        job: MediaJob,
        host: MediaTransferHost,
        work: File,
        subtitles: List<SubtitleFile>,
        cutter: MediaCutter?,
        onSubtitlesLeftOut: () -> Unit
    ): File = coroutineScope {
        val ctx = host.context
        host.setStage("Starting download…")
        val outExt = job.output.extension.lowercase(Locale.ROOT)
        val audioTarget = outExt in audioTargets
        val src = job.source
        val request = YoutubeDLRequest(job.url)
        request.addOption("-f", selectorFor(src, audioTarget))
        request.addOption("-o", File(work, "media.%(ext)s").absolutePath)
        request.addOption("--no-playlist")
        // They would go on until the storage is full.
        request.addOption("--match-filters", "!is_live")
        request.addOption("--newline")
        request.addOption("--continue")
        request.addOption("--no-mtime")
        request.addOption("--no-cache-dir")
        request.addOption("--concurrent-fragments", job.connections.coerceIn(1, 16))
        request.addOption("--fragment-retries", 20)
        request.addOption("--file-access-retries", 5)
        request.addOption("--progress-template", "download:[getter] %(progress.downloaded_bytes)s %(progress.total_bytes)s %(progress.total_bytes_estimate)s")
        if (!audioTarget) {
            request.addOption("--merge-output-format", if (outExt == "mkv") "mkv" else "mp4")
            if (src?.sounds.orEmpty().size > 1) {
                request.addOption("--audio-multistreams")
                // Writes the language of each sound into the video.
                request.addOption("--embed-metadata")
                request.addOption("--no-embed-chapters")
                request.addOption("--no-embed-info-json")
            }
        }
        // Someone may have given it a name in the meantime; that one stays.
        val titleFile = File(work, "title.txt")
        val isUnnamed = isUnnamed(job)
        if (isUnnamed) {
            titleFile.delete()
            request.addCommands(listOf("--print-to-file", "before_dl:%(title)s", titleFile.absolutePath))
            // A link to a list by mistake must not write all its videos into the same file.
            request.addOption("--playlist-items", "1")
        }
        var title: String? = null
        fun readTitle() {
            if (!isUnnamed || title != null) return
            title = runCatching { titleFile.useLines { it.firstOrNull() } }.getOrNull()
                ?.let(::cleanMediaTitle)?.takeIf { it.isNotBlank() && it != "NA" }
                ?.plus(cutter?.clip?.nameSuffix.orEmpty())
            title?.let(host::onTitle)
        }
        if (audioTarget) {
            // Some sites only have picture and sound in one file. The sound is copied out of it, not converted.
            request.addOption("-x")
            if (outExt == "mp3") {
                request.addOption("--audio-format", "mp3")
                request.addOption("--audio-quality", "0")
            } else if (outExt == "m4a") {
                // AAC is copied; only other sound has to be converted.
                request.addOption("--audio-format", "m4a")
                request.addOption("--audio-quality", "192K")
            }
            if (MediaPreferences.songDetails.value) {
                val songFile = File(work, SONG_FILE).apply { delete() }
                request.addCommands(listOf("--print-to-file", "before_dl:%(.{${SongTags.FIELDS}})j", songFile.absolutePath))
            }
        }
        val cookieFile = addSession(request, job, ctx, work)
        host.currentLimitKbps().takeIf { it > 0 }?.let { request.addOption("--limit-rate", "${it}K") }

        val base = AtomicLong(0L)
        val lastDownloaded = AtomicLong(0L)
        val lastTotal = AtomicLong(0L)
        val unaccounted = AtomicLong(0L)
        // True until the first progress line for the current file arrives.
        val awaitingFirstLine = java.util.concurrent.atomic.AtomicBoolean(true)
        host.counter.set(0L)
        val accountant = launch {
            while (isActive) {
                delay(500)
                val n = unaccounted.getAndSet(0L)
                if (n > 0) host.accountOnly(n)
            }
        }
        val processId = "dl-" + host.taskId
        try {
            val response = try {
                val browserCookies = cookieFile != null && job.session.allowBrowserCookies
                MediaRuntime.runYtdlp(ctx, request, processId, browserCookies) onLine@{ line ->
                    val m = progressRegex.find(line) ?: return@onLine
                    readTitle()
                    val downloaded = m.groupValues[1].toLongOrNull() ?: return@onLine
                    val total = m.groupValues[2].toLongOrNull() ?: m.groupValues[3].toDoubleOrNull()?.toLong() ?: 0L
                    val prev = lastDownloaded.get()
                    if (downloaded + 1024 * 1024 < prev) {
                        base.addAndGet(maxOf(prev, lastTotal.get()))
                        awaitingFirstLine.set(true)
                    }
                    val delta = if (downloaded >= prev) downloaded - prev else downloaded
                    // When yt-dlp resumes a partial file its first line already counts the bytes on disk;
                    // those were charged to the data allowance last time, so they aren't counted again.
                    val resumedBytes = awaitingFirstLine.getAndSet(false) && downloaded > RESUME_GRACE_BYTES
                    if (delta > 0 && !resumedBytes) unaccounted.addAndGet(delta)
                    lastDownloaded.set(downloaded)
                    if (total > 0) lastTotal.set(total)
                    val now = base.get() + downloaded
                    host.counter.set(now)
                    if (total > 0) host.setTotalBytes(maxOf(now, base.get() + total))
                    host.setStage(null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw ytdlpFailure(e.message.orEmpty(), e)
            }
            if (response.exitCode != 0) throw ytdlpFailure(response.err, null)
            if ("does not pass filter" in response.out) throw MediaFailure("This is live right now. Open its page to record it, or try again after it ends")
        } finally {
            accountant.cancel()
            unaccounted.getAndSet(0L).takeIf { it > 0 }?.let { host.accountOnly(it) }
            cookieFile?.delete()
        }
        val produced = work.listFiles()?.filter {
            it.isFile && it.name.startsWith("media.") && !it.name.endsWith(".part") &&
                !it.name.endsWith(".ytdl") && !it.name.contains(".part-Frag") && !it.name.endsWith(".temp")
        }?.maxByOrNull { it.length() } ?: throw MediaFailure("The download finished, but no file was saved. Try again or pick another quality")
        host.onFinalizing(if (cutter == null) "Saving…" else "Cutting out your part…")
        val part = cutter?.cut(listOf(produced.absolutePath))?.first()
        val fitting = cutter?.fit(subtitles) ?: subtitles
        val producedExt = produced.extension.lowercase(Locale.ROOT)
        readTitle()
        val name = title ?: job.output.nameWithoutExtension
        val target = MediaMuxer.uniqueTarget(
            if (producedExt == outExt && title == null) job.output else File(job.output.parentFile, "$name.$producedExt")
        )
        if (part != null) {
            MediaMuxer.mux(ctx, part, emptyList(), target, fitting, onSubtitlesLeftOut)
        } else if (subtitles.isEmpty()) {
            MediaMuxer.moveFile(produced, target)
            target
        } else {
            MediaMuxer.mux(ctx, produced, emptyList(), target, subtitles, onSubtitlesLeftOut)
        }
    }

    private fun ytdlpFailure(raw: String, cause: Throwable?): Exception {
        if (raw.contains("HTTP Error 403", true) || raw.contains("HTTP Error 410", true) || raw.contains("HTTP Error 401", true)) {
            return MediaLinkExpiredException(403, "The site refused the download link; it will be fetched again from the page")
        }
        val friendly = MediaExtractor.friendlyYtdlpError(raw)
        return if (MediaExtractor.isLastingYtdlpError(raw)) MediaFailure(friendly, cause) else ReadableIOException(friendly, cause)
    }

    private fun writeCookies(ctx: Context, url: String, cookies: String, work: File): File? {
        return MediaCookies.writeNetscapeFile(File(work, "cookies.txt"), url, cookies)
    }

    internal suspend fun <T> retrying(host: MediaTransferHost, block: () -> T): T {
        var attempt = 0
        while (true) {
            attempt++
            try {
                return block()
            } catch (e: MediaLinkExpiredException) {
                throw e
            } catch (e: MediaFailure) {
                throw e
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "Request failed (attempt $attempt): $e")
                if (attempt >= 5 || isStorageError(e)) throw e
                host.awaitNetwork()
                delay(600L * attempt)
            }
        }
    }

    internal fun writeAtomically(f: File, bytes: ByteArray) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw IOException("Couldn't write ${f.name}") }
    }

    internal fun isStorageError(e: Throwable): Boolean {
        val m = e.message.orEmpty()
        return m.contains("ENOSPC", true) || m.contains("No space left", true) || m.contains("EROFS", true) ||
            m.contains("Read-only file system", true) || m.contains("EACCES", true)
    }
}
