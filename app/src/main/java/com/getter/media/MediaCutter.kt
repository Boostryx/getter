package com.getter.media

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cuts [clip] out of a video without converting it, so it is quick and loses no quality. The picture can only
 * begin at certain points, so a part mostly starts a little before the chosen time, and the sound with it.
 */
internal class MediaCutter(private val context: Context, val clip: MediaClip, private val work: File) {
    /** When the saved part really begins in the video. */
    var startSec = clip.startSec.toDouble()

    /** [inputs] are files or addresses: the video (or the only sound), then sounds that belong to it. */
    suspend fun cut(inputs: List<String>): List<File> {
        val first = part(0)
        val length = clip.endSec?.let { listOf("-t", (it - clip.startSec).toString()) }.orEmpty()
        run(listOf("-ss", clip.startSec.toString()) + length + listOf("-copyts", "-i", inputs[0], "-map", "0:V:0?", "-map", "0:a?"), first)
        // The times of the whole video were kept, so they tell where the picture begins.
        val times = timesOf(context, first)
        // After its end, FFmpeg gives the last bit of a video.
        if (times == null || times.endInclusive <= clip.startSec) throw tooShort()
        startSec = times.start
        return listOf(first) + inputs.drop(1).mapIndexed { i, input ->
            part(i + 1).also { run(listOf("-ss", seconds(startSec)) + lengthFrom(startSec) + listOf("-copyts", "-i", input, "-map", "0:a:0"), it) }
        }
    }

    /** Cuts [files] that were made of [pieces], which begin a bit before the part and end after it. */
    suspend fun cutPieces(files: List<File>, pieces: List<StreamPieces>): List<File> {
        startSec = pieces[0].startSec
        val videoClock = timesOf(context, files[0])?.start
        return files.mapIndexed { i, file ->
            val listed = startSec - pieces[i].startSec
            // The lengths in a playlist are rounded. The times inside the files are exact, if both use the same clock.
            val exact = if (i == 0 || videoClock == null) null else timesOf(context, file)?.let { videoClock - it.start }
            val skip = (exact?.takeIf { abs(it - listed) < 1.5 } ?: listed).coerceAtLeast(0.0)
            val skipArgs = if (skip > 0) listOf("-ss", seconds(skip)) else emptyList()
            val maps = if (i == 0) listOf("-map", "0:V:0?", "-map", "0:a?") else listOf("-map", "0:a:0")
            part(i).also { run(listOf("-i", file.absolutePath) + maps + skipArgs + lengthFrom(startSec), it) }
        }
    }

    /** The subtitles of the whole video, made to fit the part. Those that say nothing in it are left out. */
    suspend fun fit(subtitles: List<SubtitleFile>): List<SubtitleFile> = subtitles.mapNotNull { subtitle ->
        val source = subtitle.file
        val srt = (if (source.extension == "srt") source else MediaMuxer.toSrt(context, source)) ?: return@mapNotNull null
        withContext(Dispatchers.IO) {
            val text = cutSrt(srt.readText(), startSec, clip.endSec?.toDouble())
            if (text.isEmpty()) return@withContext null
            SubtitleFile(File(work, source.nameWithoutExtension + ".part.srt").apply { writeText(text) }, subtitle.subtitle)
        }
    }

    private fun lengthFrom(start: Double) = clip.endSec?.let { listOf("-t", seconds(it - start)) }.orEmpty()

    private fun part(n: Int) = File(work, "part$n.mkv")

    private fun seconds(value: Double) = "%.3f".format(Locale.ROOT, value)

    private suspend fun run(args: List<String>, out: File) {
        val (code, log) = MediaRuntime.runFfmpeg(context, MediaMuxer.baseArgs() + args + listOf("-dn", "-sn", "-c", "copy", "-f", "matroska", out.absolutePath))
        if (code == 0 && out.length() > 0L) return
        out.delete()
        Log.w("GetterMedia", "Couldn't cut a part ($code): ${log.takeLast(400)}")
        // Without the addresses, which are only good for this phone.
        throw if ("No space left" in log) IOException("No space left on device") else MediaFailure("Couldn't cut this part out of the video. Try another quality")
    }

    companion object {
        /** When the first picture or sound comes and when the last one ends, by the times inside the file. */
        suspend fun timesOf(context: Context, file: File): ClosedFloatingPointRange<Double>? {
            // Without an output FFmpeg only describes the file, and calls that an error.
            val (_, log) = MediaRuntime.runFfmpeg(context, listOf("-hide_banner", "-nostdin", "-i", file.absolutePath))
            return timesIn(log)
        }

        private val described = Regex("""Duration: (\d+):(\d+):([0-9.]+), start: (-?[0-9.]+)""")

        /** Reads what FFmpeg says about a file. Null when there is nothing in it. */
        fun timesIn(log: String): ClosedFloatingPointRange<Double>? {
            val (hours, minutes, seconds, start) = described.find(log)?.destructured ?: return null
            return start.toDouble()..(hours.toInt() * 3600 + minutes.toInt() * 60 + seconds.toDouble())
        }

        const val TOO_SHORT = "The video ends before the part you picked"

        fun tooShort() = MediaFailure(TOO_SHORT)
    }
}
