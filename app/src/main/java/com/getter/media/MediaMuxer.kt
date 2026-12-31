package com.getter.media

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.Locale

object MediaMuxer {
    private const val TAG = "GetterMedia"

    internal fun formatFor(ext: String): String = when (ext.lowercase(Locale.ROOT)) {
        "mkv" -> "matroska"
        "webm" -> "webm"
        "m4a", "mp4", "mov", "m4v" -> "mp4"
        "mp3" -> "mp3"
        "opus" -> "opus"
        "ogg" -> "ogg"
        "ts" -> "mpegts"
        "aac" -> "adts"
        "flac" -> "flac"
        "wav" -> "wav"
        else -> "mp4"
    }

    private val audioExts = setOf("m4a", "mp3", "opus", "ogg", "aac", "flac", "wav")

    internal fun baseArgs() = mutableListOf(
        "-y", "-hide_banner", "-nostdin", "-loglevel", "error",
        "-fflags", "+genpts+discardcorrupt"
    )

    /**
     * Joins the parts into [output]. Subtitles that don't fit must not cost the video: it is then saved
     * without them, and [onSubtitlesLeftOut] is called.
     */
    suspend fun mux(
        context: Context,
        video: File?,
        sounds: List<SoundTrack>,
        output: File,
        subtitles: List<SubtitleFile> = emptyList(),
        onSubtitlesLeftOut: () -> Unit = {}
    ): File {
        val audio = sounds.firstNotNullOfOrNull { it.file }
        require(video != null || audio != null)
        val ext = output.extension.lowercase(Locale.ROOT)
        output.parentFile?.mkdirs()

        if (video == null || ext in audioExts) {
            if (subtitles.isNotEmpty()) onSubtitlesLeftOut()
            return audioOnly(context, audio ?: video!!, output)
        }

        if (subtitles.isNotEmpty()) {
            joinWithSubtitles(context, video, sounds, output, subtitles)?.let { return it }
            Log.w(TAG, "The subtitles don't fit into this video; saving it without them")
            onSubtitlesLeftOut()
        }

        val attempts = mutableListOf<Pair<String, List<String>>>()
        val isMp4Family = formatFor(ext) == "mp4"
        val soundNames = soundNames(sounds, isMp4Family)
        fun inputArgs(): List<String> = buildList {
            (listOf(video) + sounds.mapNotNull { it.file }).forEach { add("-i"); add(it.absolutePath) }
            add("-map"); add("0:v:0")
            addAll(soundMaps(sounds))
            add("-dn"); add("-sn")
            addAll(soundNames)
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
            val (code, log) = runIntoTemp(context, tmp, baseArgs() + args + listOf("-f", formatFor(ext), tmp.absolutePath))
            if (code == 0 && tmp.length() > 0L) return publish(tmp, output)
            tmp.delete()
            lastError = log
            Log.w(TAG, "mux attempt $label failed ($code): ${log.takeLast(400)}")
            // A sound file that neither its address nor the server called one.
            if (audio == null && "matches no streams" in log) {
                // Of a stream, such as a radio station, the sound is taken out of its pieces.
                val type = guessAudioExt(video).let { if (it == "ts") "m4a" else it }
                return audioOnly(context, video, uniqueTarget(File(output.parentFile, output.nameWithoutExtension + "." + type)))
            }
        }
        if (isMp4Family) {
            val mkv = File(output.parentFile, output.nameWithoutExtension + ".mkv")
            val tmp = tempFor(mkv, "mkv")
            val (code, log) = runIntoTemp(context, tmp, baseArgs() + inputArgs() + listOf("-c", "copy", "-f", "matroska", tmp.absolutePath))
            if (code == 0 && tmp.length() > 0L) return publish(tmp, uniqueTarget(mkv))
            tmp.delete()
            lastError = log
        }
        if (audio == null) {
            val rawExt = if (sniffIsMp4(video)) "mp4" else "ts"
            val raw = uniqueTarget(File(output.parentFile, output.nameWithoutExtension + "." + rawExt))
            moveFile(video, raw)
            return raw
        }
        Log.w(TAG, "Couldn't join video and audio: ${lastError.takeLast(400)}")
        throw MediaFailure("Couldn't combine the video and its sound. Try another quality")
    }

    /** Null when FFmpeg can't do it with these subtitles. */
    private suspend fun joinWithSubtitles(context: Context, video: File, sounds: List<SoundTrack>, output: File, subtitles: List<SubtitleFile>): File? {
        val ext = output.extension.lowercase(Locale.ROOT)
        for (args in subtitleAttempts(video, sounds, ext, subtitles)) {
            val tmp = tempFor(output, ext)
            val (code, log) = runIntoTemp(context, tmp, baseArgs() + args + listOf("-f", formatFor(ext), tmp.absolutePath))
            if (code == 0 && tmp.length() > 0L) return publish(tmp, output)
            tmp.delete()
            Log.w(TAG, "mux attempt with subtitles failed ($code): ${log.takeLast(400)}")
        }
        return null
    }

    internal fun subtitleAttempts(video: File, sounds: List<SoundTrack>, ext: String, subtitles: List<SubtitleFile>): List<List<String>> {
        val format = formatFor(ext)
        val inputs = listOf(video) + sounds.mapNotNull { it.file } + subtitles.map { it.file }
        val base = buildList {
            inputs.forEach { add("-i"); add(it.absolutePath) }
            add("-map"); add("0:v:0")
            addAll(soundMaps(sounds))
            val first = inputs.size - subtitles.size
            subtitles.indices.forEach { add("-map"); add("${first + it}:0") }
            add("-dn")
        }
        val names = soundNames(sounds, format == "mp4") + buildList {
            subtitles.forEachIndexed { i, it ->
                val name = it.subtitle.label(Locale.ENGLISH) + if (it.subtitle.isAuto) " (auto)" else ""
                add("-metadata:s:s:$i"); add("language=${it.subtitle.fileCode}")
                add("-metadata:s:s:$i"); add("title=$name")
                // Where MP4 players look for the name.
                if (format == "mp4") { add("-metadata:s:s:$i"); add("handler_name=$name") }
            }
            // Whoever picks subtitles wants to see them, so players show the first one.
            add("-disposition:s:0"); add("default")
        }
        val codec = listOf("-c:s", when (format) { "mp4" -> "mov_text"; "webm" -> "webvtt"; else -> "srt" })
        val copy = listOf("-c", "copy")
        val newSound = listOf("-c:v", "copy", "-c:a", "aac", "-b:a", "192k")
        val end = if (format == "mp4") {
            listOf("-movflags", "+faststart", "-strict", "experimental", "-avoid_negative_ts", "make_zero")
        } else {
            emptyList()
        }
        val fixedSound = copy + listOf("-bsf:a", "aac_adtstoasc")
        return (if (format == "mp4") listOf(fixedSound, copy, newSound) else listOf(copy, newSound)).map { base + it + codec + names + end }
    }

    /** One part of a stream whose parts can't simply be put behind each other. */
    class StreamPart(val file: File, val durationSec: Double)

    // MPEG-TS repeats the start block inside the video, so parts with different ones fit into one file. It can't
    // hold these; they are joined as they are, which works when the parts were made alike.
    private val notForTs = listOf("vp08", "vp09", "av01", "fLaC", "alac")

    fun fitsIntoTs(init: ByteArray): Boolean {
        val text = String(init, Charsets.ISO_8859_1)
        return notForTs.none { it in text }
    }

    /** The kind, channels and sample rate of the sound in a start block, or null without one. */
    fun soundFormatOf(init: ByteArray): String? {
        val text = String(init, Charsets.ISO_8859_1)
        val kind = listOf("mp4a", "ac-3", "ec-3", "Opus").firstOrNull { it in text } ?: return null
        val at = text.indexOf(kind) + 4
        fun number(offset: Int) = if (init.size < at + offset + 2) 0 else (init[at + offset].toInt() and 0xFF shl 8) or (init[at + offset + 1].toInt() and 0xFF)
        return "$kind ${number(16)} ${number(24)}"
    }

    /** With [oneSound], the sound is converted to a format that is the same for all parts. */
    suspend fun toTs(context: Context, part: File, out: File, oneSound: Boolean) {
        val sound = if (oneSound) listOf("-c:a", "aac", "-b:a", "192k", "-ar", "48000", "-ac", "2") else emptyList()
        val args = listOf("-i", part.absolutePath, "-map", "0:v?", "-map", "0:a?", "-c", "copy") + sound + listOf("-f", "mpegts", out.absolutePath)
        runPieces(context, args, out)
    }

    /** Copies [part] into [out], which can then be joined with others. Of a sound only [cut] is used. */
    internal suspend fun cutPart(context: Context, part: File, out: File, cut: LivePlan.Cut?, oneSound: Boolean) {
        fun seconds(value: Double) = "%.3f".format(Locale.ROOT, value)
        val maps = if (cut == null) listOf("-map", "0:v?", "-map", "0:a?") else listOf("-map", "0:a:0", "-ss", seconds(cut.skip), "-t", seconds(cut.length))
        val sound = if (oneSound) listOf("-c:a", "aac", "-b:a", "192k", "-ar", "48000", "-ac", "2") else emptyList()
        val args = listOf("-i", part.absolutePath) + maps + listOf("-c", "copy") + sound + listOf("-f", formatFor(out.extension), out.absolutePath)
        runPieces(context, args, out)
    }

    /** Joins [parts] in their order. Their times may start over in each; [list] is a scratch file. */
    suspend fun joinParts(context: Context, parts: List<StreamPart>, list: File, out: File) {
        list.writeText(partList(parts))
        val format = if (out.extension == "ts") "mpegts" else "matroska"
        val args = listOf("-f", "concat", "-safe", "0", "-i", list.absolutePath, "-map", "0", "-c", "copy", "-f", format, out.absolutePath)
        runPieces(context, args, out)
        list.delete()
    }

    /** The length of each part keeps video and sound, which are joined on their own, in step. */
    internal fun partList(parts: List<StreamPart>): String = parts.joinToString("") { part ->
        val name = part.file.absolutePath.replace("'", "'\\''")
        "file '$name'\n" + if (part.durationSec > 0) "duration %.6f\n".format(Locale.ROOT, part.durationSec) else ""
    }

    private suspend fun runPieces(context: Context, args: List<String>, out: File) {
        val (code, log) = runIntoTemp(context, out, baseArgs() + args)
        if (code == 0 && out.length() > 0L) return
        out.delete()
        Log.w(TAG, "Couldn't join the parts of a stream ($code): ${log.takeLast(400)}")
        throw MediaFailure("Couldn't put the pieces of this video together. Try another quality")
    }

    private fun soundMaps(sounds: List<SoundTrack>): List<String> {
        if (sounds.isEmpty()) return listOf("-map", "0:a?")
        var input = 0
        return sounds.flatMap { listOf("-map", if (it.file == null) "0:a:0" else "${++input}:a:0") }
    }

    /** Players show the language of each sound, and start with the first one. */
    private fun soundNames(sounds: List<SoundTrack>, isMp4: Boolean): List<String> = buildList {
        sounds.forEachIndexed { i, track ->
            val sound = track.sound ?: return@forEachIndexed
            val name = sound.label(Locale.ENGLISH)
            add("-metadata:s:a:$i"); add("language=${sound.fileCode}")
            add("-metadata:s:a:$i"); add("title=$name")
            if (isMp4) { add("-metadata:s:a:$i"); add("handler_name=$name") }
            add("-disposition:a:$i"); add(if (i == 0) "default" else "0")
        }
    }

    /** Null when FFmpeg can't read it. */
    suspend fun toSrt(context: Context, subtitles: File): File? {
        val out = File(subtitles.parentFile, subtitles.nameWithoutExtension + ".converted.srt")
        val (code, log) = runIntoTemp(context, out, baseArgs() + listOf("-i", subtitles.absolutePath, "-c:s", "srt", "-f", "srt", out.absolutePath))
        if (code == 0 && out.length() > 0L) return out
        out.delete()
        Log.w(TAG, "Couldn't convert subtitles ($code): ${log.takeLast(300)}")
        return null
    }

    private suspend fun audioOnly(context: Context, input: File, output: File): File {
        val ext = output.extension.lowercase(Locale.ROOT)
        val attempts = mutableListOf<List<String>>()
        val inArgs = listOf("-i", input.absolutePath, "-map", "0:a:0", "-vn", "-dn", "-sn")
        when (ext) {
            "mp3" -> {
                // What is inside a cut part ("webm" here) only shows by trying.
                if (guessAudioExt(input) in setOf("mp3", "webm")) attempts += inArgs + listOf("-c:a", "copy")
                attempts += inArgs + listOf("-c:a", "libmp3lame", "-q:a", "2")
            }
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
            val (code, log) = runIntoTemp(context, tmp, baseArgs() + args + listOf("-f", formatFor(ext), tmp.absolutePath))
            if (code == 0 && tmp.length() > 0L) return publish(tmp, output)
            tmp.delete()
            Log.w(TAG, "audio attempt failed ($code): ${log.takeLast(300)}")
        }
        val fallback = uniqueTarget(File(output.parentFile, output.nameWithoutExtension + "." + guessAudioExt(input)))
        moveFile(input, fallback)
        return fallback
    }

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
        return soundTypeOf(head.copyOf(maxOf(n, 0))) ?: when {
            n >= 4 && head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() && head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte() -> "webm"
            n >= 1 && head[0] == 0x47.toByte() -> "ts"
            else -> "m4a"
        }
    }

    /** The kind of sound file that starts with [head] (12 bytes are enough), or null when it isn't surely one. */
    fun soundTypeOf(head: ByteArray): String? {
        fun text(from: Int, length: Int) = if (head.size >= from + length) String(head, from, length, Charsets.ISO_8859_1) else ""
        val second = if (head.size >= 2 && head[0] == 0xFF.toByte()) head[1].toInt() else 0
        return when {
            text(4, 8) == "ftypM4A " -> "m4a"
            text(0, 4) == "OggS" -> "ogg"
            text(0, 4) == "fLaC" -> "flac"
            text(0, 4) == "RIFF" && text(8, 4) == "WAVE" -> "wav"
            text(0, 3) == "ID3" -> "mp3"
            second and 0xF6 == 0xF0 -> "aac"
            // Layer 3; without an ID3 tag it starts right with the sound.
            second and 0xE6 == 0xE2 -> "mp3"
            else -> null
        }
    }

    private fun sniffIsMp4(f: File): Boolean {
        val head = ByteArray(8)
        val n = runCatching { f.inputStream().use { it.read(head) } }.getOrDefault(0)
        return n >= 8 && String(head, 4, 4, Charsets.ISO_8859_1) in setOf("ftyp", "styp", "moof", "sidx")
    }

    // Runs FFmpeg writing into [tmp]. If the job is cancelled or FFmpeg throws, the half-written temp
    // file is removed instead of being left next to the user's downloads.
    private suspend fun runIntoTemp(context: Context, tmp: File, args: List<String>): Pair<Int, String> {
        try {
            return MediaRuntime.runFfmpeg(context, args)
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    internal fun tempFor(output: File, ext: String): File {
        val tag = Integer.toHexString(output.absolutePath.hashCode())
        return File(output.parentFile, ".getter-mux-$tag.$ext").also { it.delete() }
    }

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
