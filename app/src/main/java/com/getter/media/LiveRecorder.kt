package com.getter.media

import android.os.StatFs
import android.util.Log
import com.getter.core.NetworkConnectionFactory
import com.getter.core.NetworkMonitor
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Records a live stream: asks for its list of pieces again and again and puts the new ones behind each other, until
 * the stream ends, someone stops it, or there are [limitBytes]. What is recorded survives a pause and the end of the app.
 */
internal class LiveRecorder(
    private val job: MediaJob,
    private val host: MediaTransferHost,
    private val work: File,
    private val limitBytes: Long
) {
    private val folder = folderIn(work).apply { mkdirs() }
    private val stateFile = File(folder, STATE)
    private val recording: LiveRecording = runCatching { LiveRecording.fromJson(JSONObject(stateFile.readText())) }.getOrNull() ?: LiveRecording()
    private val lock = Any()
    private val keys = ConcurrentHashMap<String, ByteArray>()
    private val keyLock = Mutex()
    private val inits = ConcurrentHashMap<HlsInit, String>()
    private var secondsAtStart = 0.0

    /** Pieces are gone or the stream began anew, so all tracks have to begin a new section. */
    private class LostTrackException : Exception()

    private val isStopped: Boolean get() = stopMark(work).exists()

    /** [found] are the streams, if they were just loaded: the picture, then the sounds. */
    suspend fun record(found: List<MediaDownloader.Track>?, soundUrl: String?): List<File> {
        dropHalfWritten()
        host.counter.set(recording.bytes)
        secondsAtStart = recording.seconds(PICTURE)
        if (recording.soundUrl == null) recording.soundUrl = soundUrl
        host.onRecording(isGoingWell = false)
        host.setConnections(1)
        if (recording.sections.isEmpty() && freeBytes() < RESERVED_BYTES) throw IOException("No space left on device")
        val picked = job.source?.sounds.orEmpty().mapNotNull { it.url }
        val urls = listOf(job.url) + picked.ifEmpty { listOfNotNull(job.audioUrl ?: recording.soundUrl) }
        var tracks = found
        while (!isStopped) {
            val current = tracks ?: load(urls) ?: break
            try {
                follow(current, urls)
                break
            } catch (e: LostTrackException) {
                Log.i(TAG, "Lost the live stream; going on with what comes now")
                tracks = null
                rest(1_000L)
            }
        }
        return finish()
    }

    /** Null when the stream is gone. */
    private suspend fun load(urls: List<String>): List<MediaDownloader.Track>? {
        host.setStage("Connecting…")
        return urls.mapIndexed { i, url ->
            val playlist = reload(url)?.takeIf { it.segments.isNotEmpty() } ?: return null
            if (playlist.hasDrm) throw MediaFailure("This video is copy-protected and can't be downloaded")
            MediaDownloader.Track(trackName(i), playlist)
        }
    }

    private suspend fun follow(tracks: List<MediaDownloader.Track>, urls: List<String>) {
        val playlists = tracks.associateTo(LinkedHashMap()) { it.name to it.playlist }
        synchronized(lock) {
            if (!recording.canGoOn(playlists)) recording.startSection(playlists)
            save()
        }
        showTime()
        coroutineScope {
            val loops = tracks.zip(urls).map { (track, url) -> launch(Dispatchers.IO) { followTrack(track, url) } }
            val watcher = launch {
                while (!isStopped) delay(300)
                host.setStage(SAVING)
                // Pieces that are nearly there may still arrive.
                delay(STOP_GRACE_MS)
                loops.forEach { it.cancel() }
                NetworkConnectionFactory.cancelTaskConnections(host.taskId)
            }
            loops.joinAll()
            watcher.cancel()
        }
    }

    private suspend fun followTrack(track: MediaDownloader.Track, url: String) {
        var playlist = track.playlist
        var loadedAt = now()
        var changedAt = now()
        while (!isStopped) {
            val last = synchronized(lock) { recording.last.getValue(track.name) }
            val pieces = LivePlan.newPieces(playlist, last) ?: throw LostTrackException()
            for (group in pieces.chunked(PIECES_AT_ONCE)) {
                if (isStopped) return
                take(track.copy(playlist = playlist), group)
                changedAt = now()
            }
            if (!playlist.isLive) return
            val pieceMs = (playlist.targetDurationSec * 1000).toLong().coerceIn(1_000L, 30_000L)
            if (now() - changedAt > maxOf(END_AFTER_MS, pieceMs * 5)) {
                Log.i(TAG, "Nothing new in the live stream; it has ended")
                return
            }
            // As the standard asks: a whole piece after a change, else half of one.
            rest((if (pieces.isEmpty()) pieceMs / 2 else pieceMs) - (now() - loadedAt))
            val offlineBefore = offlineMs
            playlist = reload(url) ?: return
            changedAt += offlineMs - offlineBefore
            loadedAt = now()
        }
    }

    @Volatile private var offlineMs = 0L
    @Volatile private var isStored = false

    /** Null when the stream can't be reached any more, although the phone is online. */
    private suspend fun reload(url: String): HlsMediaPlaylist? {
        var failingSince = 0L
        while (!isStopped) {
            try {
                return MediaDownloader.loadMedia(url, job.session, host.taskId, allowStored = false).first
            } catch (e: IOException) {
                if (e is MediaLinkExpiredException) throw e
                Log.w(TAG, "Couldn't load the live playlist: $e")
                if (!isOnline()) {
                    val from = now()
                    host.awaitNetwork()
                    rest(1_000L)
                    offlineMs += now() - from
                    failingSince = 0L
                    continue
                }
            }
            if (failingSince == 0L) failingSince = now()
            if (now() - failingSince > END_AFTER_MS) return null
            rest(2_000L)
        }
        return null
    }

    private suspend fun take(track: MediaDownloader.Track, pieces: List<HlsSegment>) {
        val loaded = coroutineScope {
            pieces.map { piece ->
                async(Dispatchers.IO) { piece.init?.let { initName(track, it) } to load(track, piece) }
            }.awaitAll()
        }
        synchronized(lock) {
            pieces.zip(loaded).forEach { (piece, found) -> append(track, piece, found.first, found.second) }
            save()
        }
        if (!isStored && synchronized(lock) { recording.bytes } > 0) {
            isStored = true
            host.onRecordingStored()
        }
        checkSpace()
        showTime()
    }

    /** Null when the piece can't be had any more. */
    private suspend fun load(track: MediaDownloader.Track, piece: HlsSegment): File? {
        val file = File(folder, "${track.name}.${piece.sequence}.seg")
        while (true) {
            try {
                return file.takeIf { MediaDownloader.fetchSegment(job, host, piece, it, keys, keyLock) >= 0 }
            } catch (e: IOException) {
                if (e is MediaLinkExpiredException || MediaDownloader.isStorageError(e)) throw e
                if (isOnline() || isStopped) return null
                host.awaitNetwork()
            }
        }
    }

    /** Start blocks are kept by what is in them, as their addresses may change. */
    private suspend fun initName(track: MediaDownloader.Track, init: HlsInit): String {
        inits[init]?.let { return it }
        val bytes = withContext(Dispatchers.IO) {
            MediaDownloader.retrying(host) { MediaHttp.fetchBytes(init.uri, job.session, init.byteRange, host.taskId, 32 * 1024 * 1024) }
        }
        val open = MediaDownloader.unlockInit(job, host, track, init, bytes, folder)
        val name = "init_" + MessageDigest.getInstance("SHA-256").digest(open).take(8).joinToString("") { "%02x".format(it) } + ".mp4"
        synchronized(lock) { File(folder, name).let { if (!it.exists()) MediaDownloader.writeAtomically(it, open) } }
        inits[init] = name
        return name
    }

    private fun append(track: MediaDownloader.Track, piece: HlsSegment, init: String?, loaded: File?) {
        val section = recording.sections.lastIndex
        val parts = recording.sections[section].parts.getValue(track.name)
        val before = track.playlist.segments.getOrNull(piece.index - 1)
        if (before != null && before.discontinuity != piece.discontinuity) parts.lastOrNull()?.isClosed = true
        recording.last[track.name] = piece.sequence
        if (loaded == null || loaded.length() == 0L) {
            loaded?.delete()
            // Keeps its time, so that sound and picture stay together.
            parts.lastOrNull()?.let { it.seconds += piece.durationSec; it.isClosed = true }
            return
        }
        val open = parts.lastOrNull()?.takeIf { !it.isClosed && it.init == init }
        val part = open ?: LivePart("${track.name}_${section}_${parts.size}.${if (init != null) "mp4" else "ts"}", init).also { new ->
            File(folder, new.file).delete()
            parts += new
        }
        val file = File(folder, part.file)
        FileOutputStream(file, true).use { out ->
            if (open == null && init != null) File(folder, init).inputStream().use { it.copyTo(out) }
            loaded.inputStream().use { it.copyTo(out, 256 * 1024) }
        }
        loaded.delete()
        part.length = file.length()
        part.seconds += piece.durationSec
    }

    private fun save() = MediaDownloader.writeAtomically(stateFile, recording.toJson().toString().toByteArray())

    /** What was being written when the app ended isn't in the list yet. */
    private fun dropHalfWritten() {
        folder.listFiles()?.filter { ".seg" in it.name }?.forEach { it.delete() }
        for (part in recording.sections.flatMap { it.parts.values.flatten() }) {
            val file = File(folder, part.file)
            if (part.ready == null && file.length() > part.length) RandomAccessFile(file, "rw").use { it.setLength(part.length) }
        }
    }

    private fun checkSpace() {
        if (isStopped) return
        val size = synchronized(lock) { recording.bytes }
        val reason = when {
            limitBytes in 1..size -> LIMIT_REACHED
            // Saving needs the same room again.
            freeBytes() < size + RESERVED_BYTES -> STORAGE_FULL
            else -> return
        }
        Log.i(TAG, "Recording stopped at $size bytes: $reason")
        stop(work)
        host.onRecordingStopped(reason)
    }

    private fun freeBytes(): Long = listOfNotNull(folder, job.output.parentFile)
        .mapNotNull { runCatching { StatFs(it.path).availableBytes }.getOrNull() }.minOrNull() ?: Long.MAX_VALUE

    private fun showTime() {
        if (isStopped) return
        val seconds = synchronized(lock) { recording.seconds(PICTURE) }
        host.setStage("Recording · " + MediaClip.clock(seconds.toInt()))
        if (seconds - secondsAtStart > 60) {
            secondsAtStart = seconds
            host.onRecording(isGoingWell = true)
        }
    }

    /** One file for each track, all beginning at the same moment. */
    private suspend fun finish(): List<File> {
        val sections = recording.sections.filter { it.parts[PICTURE].orEmpty().isNotEmpty() }
        if (sections.isEmpty()) {
            // Trying again then records again.
            folder.deleteRecursively()
            stopMark(work).delete()
            throw MediaFailure("Nothing was recorded. The stream may be over")
        }
        host.onFinalizing(SAVING)
        measureSounds(sections)
        return sections.first().parts.keys.sorted().sortedByDescending { it == PICTURE }.map { joinTrack(it, sections) }
    }

    private suspend fun measureSounds(sections: List<LiveSection>) {
        for (section in sections.filter { it.skip == null }) {
            suspend fun startOf(track: String) = section.parts[track]?.firstOrNull()?.takeIf { it.ready == null }
                ?.let { MediaCutter.timesOf(host.context, File(folder, it.file)) }?.start
            val sounds = section.parts.keys - PICTURE
            val picture = if (sounds.isEmpty()) null else startOf(PICTURE)
            section.skip = sounds.associateWith { track ->
                val measured = if (picture == null) null else startOf(track)?.let { picture - it }
                LivePlan.skipOf(section.early[track] ?: 0.0, measured, CLOCK_TOLERANCE_SEC)
            }
        }
        save()
    }

    private suspend fun joinTrack(track: String, sections: List<LiveSection>): File {
        val isSound = track != PICTURE
        val parts = sections.flatMap { section ->
            val own = section.parts[track].orEmpty()
            val total = section.parts[PICTURE].orEmpty().sumOf { it.seconds }
            if (isSound) own.zip(LivePlan.cutSound(own.map { it.seconds }, section.skip?.get(track) ?: 0.0, total))
            else own.map { it to LivePlan.Cut(0.0, it.seconds, it.seconds) }
        }.mapNotNull { (part, cut) -> cut?.let { part to it } }
        if (parts.isEmpty()) throw MediaFailure("Nothing was recorded. The stream may be over")
        if (parts.size == 1 && !isSound) return File(folder, parts[0].first.file)

        val blocks = parts.mapNotNull { it.first.init }.distinct().map { File(folder, it).readBytes() }
        val useTs = blocks.all(MediaMuxer::fitsIntoTs)
        // One sound track can't change its format midway: players would play the rest too slow or too fast.
        val oneSound = blocks.mapNotNull(MediaMuxer::soundFormatOf).distinct().size > 1
        val type = if (useTs) "ts" else "mkv"
        for ((part, cut) in parts) {
            if (part.ready != null) continue
            val ready = File(folder, part.file.substringBeforeLast('.') + ".ready.$type")
            val raw = File(folder, part.file)
            MediaMuxer.cutPart(host.context, raw, ready, if (isSound) cut else null, oneSound)
            // Listed before the original goes, so that nothing is lost if the app ends right now.
            part.ready = ready.name
            save()
            raw.delete()
        }
        if (parts.size == 1) return File(folder, parts[0].first.ready!!)
        val joined = File(folder, "$track.joined.$type")
        val files = parts.map { (part, cut) -> MediaMuxer.StreamPart(File(folder, part.ready!!), cut.duration) }
        MediaMuxer.joinParts(host.context, files, File(folder, "$track.txt"), joined)
        return joined
    }

    /** Makes room once [files] are all that is needed. */
    fun keepOnly(files: List<File>) {
        folder.listFiles()?.filterNot { it in files }?.forEach { it.delete() }
    }

    private suspend fun rest(ms: Long) {
        val until = now() + ms
        while (!isStopped && now() < until) delay(minOf(250L, (until - now()).coerceAtLeast(1L)))
    }

    private fun isOnline() = NetworkMonitor.currentSnapshot(host.context).isConnected

    private fun now() = System.nanoTime() / 1_000_000

    companion object {
        private const val TAG = "GetterMedia"
        private const val FOLDER = "live"
        private const val STATE = "recording.json"
        private const val PICTURE = "v"
        private const val PIECES_AT_ONCE = 3
        private const val STOP_GRACE_MS = 5_000L
        private const val END_AFTER_MS = 60_000L
        private const val RESERVED_BYTES = 500L * 1024 * 1024
        private const val CLOCK_TOLERANCE_SEC = 20.0
        const val SAVING = "Saving recording…"
        const val LIMIT_REACHED = "The recording reached its limit and was saved"
        const val STORAGE_FULL = "Your storage is nearly full, so the recording was stopped and saved"

        fun trackName(index: Int) = when (index) { 0 -> PICTURE; 1 -> "a"; else -> "a$index" }

        private fun folderIn(work: File) = File(work, FOLDER)

        private fun stopMark(work: File) = File(work, "stop")

        fun hasRecording(work: File): Boolean = File(folderIn(work), STATE).exists()

        /** Ends the recording in [work]; also one that is paused, as soon as it goes on. */
        fun stop(work: File) {
            work.mkdirs()
            stopMark(work).createNewFile()
        }
    }
}
