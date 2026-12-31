package com.getter.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor as SoundReader
import android.media.MediaFormat as SoundFormat
import android.media.MediaMetadataRetriever
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** Finished sound files: writes song details and cover into them, and tells how good they are. */
object SongFiles {
    private const val TAG = "GetterMedia"
    private const val COVER_SIZE = 1000
    // Opus files hold the picture as text, which players read as a whole at the start.
    private const val COVER_SIZE_OPUS = 600
    private const val MOST_COVER_BYTES = 10 * 1024 * 1024

    private val taggable = setOf("m4a", "mp3", "opus", "ogg", "flac")

    fun canHoldTags(ext: String): Boolean = ext.lowercase(Locale.ROOT) in taggable

    /** Such as "Opus · 129 kbps", or null when the file can't be read. Has to be asked before the cover is in the file. */
    suspend fun qualityOf(file: File): String? = withContext(Dispatchers.IO) {
        val reader = SoundReader()
        try {
            reader.setDataSource(file.absolutePath)
            val format = (0 until reader.trackCount).map { reader.getTrackFormat(it) }
                .firstOrNull { it.getString(SoundFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return@withContext null
            val seconds = if (format.containsKey(SoundFormat.KEY_DURATION)) format.getLong(SoundFormat.KEY_DURATION) / 1_000_000.0 else 0.0
            qualityLabel(format.getString(SoundFormat.KEY_MIME).orEmpty(), file.length(), seconds)
        } catch (e: IOException) {
            null
        } catch (e: RuntimeException) {
            null
        } finally {
            reader.release()
        }
    }

    internal fun qualityLabel(mime: String, bytes: Long, seconds: Double): String? {
        val type = when (mime.lowercase(Locale.ROOT)) {
            "audio/mp4a-latm" -> "AAC"
            "audio/mpeg" -> "MP3"
            "audio/opus" -> "Opus"
            "audio/vorbis" -> "Vorbis"
            "audio/flac" -> "FLAC"
            "audio/ac3" -> "AC-3"
            "audio/eac3" -> "E-AC-3"
            else -> return null
        }
        return if (seconds < 1) type else "$type · ${(bytes * 8 / seconds / 1000).roundToInt()} kbps"
    }

    /** Writes [tags] into [file]. Whatever goes wrong here must not cost the song: it then stays as it is. */
    suspend fun write(context: Context, file: File, tags: SongTags) {
        val ext = file.extension.lowercase(Locale.ROOT)
        if (!canHoldTags(ext)) return
        val isOgg = ext == "opus" || ext == "ogg"
        val own = ownCover(file)
        val picture = when {
            own == null -> tags.coverUrl?.let { cover(it, if (isOgg) COVER_SIZE_OPUS else COVER_SIZE) }
            // FFmpeg can't copy the cover of an Ogg file, so it is written anew.
            isOgg -> withContext(Dispatchers.Default) { square(own, COVER_SIZE_OPUS) }
            else -> null
        }
        write(context, file, tags, picture, own?.size ?: 0)
    }

    private suspend fun ownCover(file: File): ByteArray? = withContext(Dispatchers.IO) {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(file.absolutePath)
            reader.embeddedPicture
        } catch (e: RuntimeException) {
            null
        } finally {
            reader.release()
        }
    }

    /** [ownCoverBytes] is the size of the cover that [file] already has. */
    internal suspend fun write(context: Context, file: File, tags: SongTags, picture: Bitmap?, ownCoverBytes: Int = 0) {
        val ext = file.extension.lowercase(Locale.ROOT)
        val isOgg = ext == "opus" || ext == "ogg"
        val pictureFile = File(file.parentFile, ".getter-cover-${Integer.toHexString(file.absolutePath.hashCode())}")
        try {
            if (picture != null && saveCover(picture, pictureFile, asText = isOgg) && tryWrite(context, file, ext, tags, pictureFile, ownCoverBytes)) return
            tryWrite(context, file, ext, tags, null, ownCoverBytes)
        } finally {
            pictureFile.delete()
        }
    }

    private suspend fun saveCover(picture: Bitmap, target: File, asText: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val jpeg = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
            if (asText) target.writeText(";FFMETADATA1\nMETADATA_BLOCK_PICTURE=" + pictureBlock(jpeg, picture.width, picture.height).replace("=", "\\=") + "\n")
            else target.writeBytes(jpeg)
            true
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't save the cover: $e")
            false
        }
    }

    /** How Ogg files hold a front cover. */
    private fun pictureBlock(jpeg: ByteArray, width: Int, height: Int): String {
        val bytes = ByteArrayOutputStream()
        val mime = "image/jpeg".toByteArray(Charsets.US_ASCII)
        DataOutputStream(bytes).run {
            writeInt(3)
            writeInt(mime.size); write(mime)
            writeInt(0)
            writeInt(width); writeInt(height); writeInt(24); writeInt(0)
            writeInt(jpeg.size); write(jpeg)
        }
        return Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    }

    private suspend fun tryWrite(context: Context, file: File, ext: String, tags: SongTags, picture: File?, ownCoverBytes: Int): Boolean {
        val tmp = MediaMuxer.tempFor(file, ext)
        try {
            val (code, log) = MediaRuntime.runFfmpeg(context, arguments(file, ext, tags, picture) + listOf("-f", MediaMuxer.formatFor(ext), tmp.absolutePath))
            // Much smaller means that a part of the sound is missing. Ogg files hold a cover as text, a third longer.
            val sound = file.length() - ownCoverBytes * 4L / 3
            if (code == 0 && tmp.length() > sound * 9 / 10 && tmp.renameTo(file)) return true
            Log.w(TAG, "Couldn't write the song details ($code): ${log.takeLast(300)}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't write the song details", e)
        } finally {
            tmp.delete()
        }
        return false
    }

    internal fun arguments(file: File, ext: String, tags: SongTags, picture: File?): List<String> = buildList {
        addAll(listOf("-y", "-hide_banner", "-nostdin", "-loglevel", "error", "-i", file.absolutePath))
        val isOgg = ext == "opus" || ext == "ogg"
        when {
            picture == null -> addAll(listOf("-map", if (isOgg) "0:a:0" else "0", "-dn", "-c", "copy"))
            // The picture is a text in the second file here. It is added to the details that the sound already has.
            isOgg -> addAll(listOf("-i", picture.absolutePath, "-map", "0:a:0", "-c", "copy", "-map_metadata:s:a:0", "0:s:a:0", "-map_metadata:s:a:0", "1:g"))
            else -> addAll(
                listOf(
                    "-i", picture.absolutePath, "-map", "0:a:0", "-map", "1:v:0", "-c", "copy", "-disposition:v:0", "attached_pic",
                    "-metadata:s:v:0", "title=Album cover", "-metadata:s:v:0", "comment=Cover (front)"
                )
            )
        }
        // Ogg files have their details at the sound itself.
        val where = if (isOgg) "-metadata:s:a:0" else "-metadata"
        listOf(
            "title" to tags.title, "artist" to tags.artist, "album" to tags.album, "album_artist" to tags.albumArtist,
            "date" to tags.year, "track" to tags.track.takeIf { it > 0 }?.toString()
        ).forEach { (key, value) -> if (!value.isNullOrBlank()) { add(where); add("$key=$value") } }
        // Version 3 is the one that every player and car knows.
        if (ext == "mp3") addAll(listOf("-id3v2_version", "3"))
        if (ext == "m4a") addAll(listOf("-movflags", "+faststart"))
    }

    /** The middle of the picture at [url]: covers are square, and YouTube puts them into a wide picture. */
    private suspend fun cover(url: String, size: Int): Bitmap? = try {
        val bytes = runInterruptible(Dispatchers.IO) {
            MediaHttp.fetchBytes(url, MediaHttp.Session(cookies = null, cookieHost = null, userAgent = null, referer = null, headers = emptyMap(), allowBrowserCookies = false), limit = MOST_COVER_BYTES)
        }
        withContext(Dispatchers.Default) { square(bytes, size) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't load the cover from ${MediaHttp.hostOf(url)}: $e")
        null
    }

    private fun square(bytes: ByteArray, size: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        val shorter = minOf(options.outWidth, options.outHeight)
        if (shorter <= 0) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (shorter / (options.inSampleSize * 2) >= size) options.inSampleSize *= 2
        val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val side = minOf(picture.width, picture.height)
        val middle = Bitmap.createBitmap(picture, (picture.width - side) / 2, (picture.height - side) / 2, side, side)
        return if (side > size) Bitmap.createScaledBitmap(middle, size, size, true) else middle
    }
}
