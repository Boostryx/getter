package com.getter.media

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * Turns downloaded stream data into a normal video / audio file with FFmpeg, without re-encoding when
 * possible. Every step has fallbacks, because streams in the wild are often slightly broken:
 *  1. stream copy with the AAC fix-up HLS audio needs in MP4 (ADTS -> MP4 headers);
 *  2. stream copy without it (audio that isn't AAC);
 *  3. video copied, audio re-encoded to AAC (audio codecs MP4 can't hold);
 *  4. MKV instead of MP4 (holds almost any codec);
 * and finally, for a single stream, the joined stream file itself (plays in VLC and most players).
 */
object MediaMuxer {
    private const val TAG = "GetterMedia"

    private fun formatFor(ext: String): String = when (ext.lowercase(Locale.ROOT)) {
        "mkv" -> "matroska"
        "webm" -> "webm"
        "m4a", "mp4", "mov", "m4v" -> "mp4"
        "mp3" -> "mp3"
        "opus" -> "opus"
        "ogg" -> "ogg"
        "ts" -> "mpegts"
        "aac" -> "adts"
        "flac" -> "flac"
        else -> "mp4"
    }

    private val audioExts = setOf("m4a", "mp3", "opus", "ogg", "aac", "flac", "wav")

    private fun baseArgs() = mutableListOf(
        "-y", "-hide_banner", "-nostdin", "-loglevel", "error",
        "-fflags", "+genpts+discardcorrupt"
    )

    /**
     * Writes [output] from [video] (a stream with video, maybe audio) and/or [audio].
     * Returns the file actually written (its extension can differ after a fallback).
     */
    suspend fun mux(context: Context, video: File?, audio: File?, output: File): File {
        require(video != null || audio != null)
        val ext = output.extension.lowercase(Locale.ROOT)
        output.parentFile?.mkdirs()

        if (video == null || ext in audioExts) {
            return audioOnly(context, audio ?: video!!, output)
        }

        val attempts = mutableListOf<Pair<String, List<String>>>()
        val isMp4Family = formatFor(ext) == "mp4"
        fun inputArgs(): List<String> = buildList {
            add("-i"); add(video.absolutePath)
            if (audio != null) { add("-i"); add(audio.absolutePath) }
            add("-map"); add("0:v:0")
            if (audio != null) { add("-map"); add("1:a:0") } else { add("-map"); add("0:a?") }
            // No data / timed-metadata / subtitle streams: MP4 can't hold the ones HLS carries
            add("-dn"); add("-sn")
        }
        val mp4Flags = listOf("-movflags", "+faststart", "-strict", "experimental", "-avoid_negative_ts", "make_zero")
        if (isMp4Family) {
            attempts += "copy+aacfix" to (inputArgs() + listOf("-c", "copy", "-bsf:a", "aac_adtstoasc") + mp4Flags)
            attempts += "copy" to (inputArgs() + listOf("-c", "copy") + mp4Flags)
            attempts += "copy+aac" to (inputArgs() + listOf("-c:v", "copy", "-c:a", "aac", "-b:a", "192k") + mp4Flags)
        } else {
            attempts += "copy" to (inputArgs() + listOf("-c", "copy"))
            attempts += "copy+aac" to (inputArgs() + listOf("-c:v", "copy", "-c:a", "aac", "-b:a", "192k"))
        }

        var lastError = ""
        for ((label, args) in attempts) {
            val tmp = tempFor(output, ext)
            val (code, log) = MediaRuntime.runFfmpeg(context, baseArgs() + args + listOf("-f", formatFor(ext), tmp.absolutePath))
            if (code == 0 && tmp.length() > 0L) return publish(tmp, output)
            tmp.delete()
            lastError = log
            Log.w(TAG, "mux attempt $label failed ($code): ${log.takeLast(400)}")
        }
        if (isMp4Family) {
            val mkv = File(output.parentFile, output.nameWithoutExtension + ".mkv")
            val tmp = tempFor(mkv, "mkv")
            val (code, log) = MediaRuntime.runFfmpeg(context, baseArgs() + inputArgs() + listOf("-c", "copy", "-f", "matroska", tmp.absolutePath))
            if (code == 0 && tmp.length() > 0L) return publish(tmp, uniqueTarget(mkv))
            tmp.delete()
            lastError = log
        }
        if (audio == null) {
            // Deliver the joined stream as it is: it plays in VLC and most players
            val rawExt = if (sniffIsMp4(video)) "mp4" else "ts"
            val raw = uniqueTarget(File(output.parentFile, output.nameWithoutExtension + "." + rawExt))
            moveFile(video, raw)
            return raw
        }
        Log.w(TAG, "Couldn't join video and audio: ${lastError.takeLast(400)}")
        throw MediaFailure("Couldn't combine the video and its sound. Try another quality")
    }

    private suspend fun audioOnly(context: Context, input: File, output: File): File {
        val ext = output.extension.lowercase(Locale.ROOT)
        val attempts = mutableListOf<List<String>>()
        val inArgs = listOf("-i", input.absolutePath, "-map", "0:a:0", "-vn", "-dn", "-sn")
        when (ext) {
            "mp3" -> attempts += inArgs + listOf("-c:a", "libmp3lame", "-q:a", "2")
            "m4a" -> {
                attempts += inArgs + listOf("-c:a", "copy", "-bsf:a", "aac_adtstoasc", "-movflags", "+faststart")
                attempts += inArgs + listOf("-c:a", "copy", "-movflags", "+faststart")
                attempts += inArgs + listOf("-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart")
            }
            else -> {
                attempts += inArgs + listOf("-c:a", "copy")
            }
        }
        for (args in attempts) {
            val tmp = tempFor(output, ext)
            val (code, log) = MediaRuntime.runFfmpeg(context, baseArgs() + args + listOf("-f", formatFor(ext), tmp.absolutePath))
            if (code == 0 && tmp.length() > 0L) return publish(tmp, output)
            tmp.delete()
            Log.w(TAG, "audio attempt failed ($code): ${log.takeLast(300)}")
        }
        // Keep the audio as downloaded, under a matching extension
        val fallback = uniqueTarget(File(output.parentFile, output.nameWithoutExtension + "." + guessAudioExt(input)))
        moveFile(input, fallback)
        return fallback
    }

    /** Converts a finished audio file (for "MP3" downloads). Returns the converted file, or the input on failure. */
    suspend fun convertAudio(context: Context, input: File, targetExt: String): File {
        if (input.extension.equals(targetExt, true)) return input
        val out = uniqueTarget(File(input.parentFile, input.nameWithoutExtension + "." + targetExt))
        val result = runCatching { audioOnly(context, input, out) }.getOrNull()
        if (result != null && result.extension.equals(targetExt, true)) {
            input.delete()
            return result
        }
        return result ?: input
    }

    private fun guessAudioExt(f: File): String {
        val head = ByteArray(12)
        val n = runCatching { f.inputStream().use { it.read(head) } }.getOrDefault(0)
        return when {
            n >= 8 && String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp" -> "m4a"
            n >= 4 && String(head, 0, 4, Charsets.ISO_8859_1) == "OggS" -> "ogg"
            n >= 4 && head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() && head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte() -> "webm"
            n >= 3 && String(head, 0, 3, Charsets.ISO_8859_1) == "ID3" -> "mp3"
            n >= 1 && head[0] == 0x47.toByte() -> "ts"
            n >= 2 && head[0] == 0xFF.toByte() && (head[1].toInt() and 0xF6) == 0xF0 -> "aac"
            else -> "m4a"
        }
    }

    private fun sniffIsMp4(f: File): Boolean {
        val head = ByteArray(8)
        val n = runCatching { f.inputStream().use { it.read(head) } }.getOrDefault(0)
        return n >= 8 && String(head, 4, 4, Charsets.ISO_8859_1) in setOf("ftyp", "styp", "moof", "sidx")
    }

    /** A hidden work file next to [output]; a short fixed-length name, so long titles never exceed the name limit. */
    private fun tempFor(output: File, ext: String): File {
        val tag = Integer.toHexString(output.absolutePath.hashCode())
        return File(output.parentFile, ".getter-mux-$tag.$ext").also { it.delete() }
    }

    /** Moves the finished file into place; an existing file of the same name is kept (the new one gets a number). */
    private fun publish(tmp: File, target: File): File {
        val dest = uniqueTarget(target)
        moveFile(tmp, dest)
        return dest
    }

    fun uniqueTarget(f: File): File {
        if (!f.exists()) return f
        var i = 1
        while (true) {
            val c = File(f.parentFile, "${f.nameWithoutExtension} ($i).${f.extension}")
            if (!c.exists()) return c
            i++
        }
    }

    fun moveFile(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        if (src.renameTo(dst)) return
        src.inputStream().use { input -> dst.outputStream().use { input.copyTo(it, 1024 * 1024) } }
        if (dst.length() != src.length()) {
            dst.delete()
            throw IOException("Couldn't save the file (copy incomplete)")
        }
        src.delete()
    }
}
