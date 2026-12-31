package com.getter.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Song details and covers in real files, read back the way music players do. */
class SongFilesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "song-files-test")
    private val song = SongTags("Tür; = Ω", "Söng & Co", "The Album", "All", "1987", 3)

    @Before
    fun prepare() {
        folder.deleteRecursively()
        folder.mkdirs()
        assertTrue(runBlocking { MediaRuntime.ensureReady(context) })
    }

    @After
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun sound(name: String, vararg codec: String): File {
        val file = File(folder, name)
        val (code, log) = runBlocking { MediaRuntime.runFfmpeg(context, listOf("-y", "-f", "lavfi", "-i", "sine=f=440:d=6", *codec, file.absolutePath)) }
        assertEquals(log, 0, code)
        return file
    }

    private fun check(file: File, quality: String) {
        val label = runBlocking { SongFiles.qualityOf(file) }
        assertTrue("$label", label.orEmpty().startsWith(quality))
        val cover = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        runBlocking { SongFiles.write(context, file, song, cover) }
        MediaMetadataRetriever().run {
            setDataSource(file.absolutePath)
            assertEquals(song.title, extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
            assertEquals(song.artist, extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
            assertEquals(song.album, extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM))
            assertTrue(extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).orEmpty().startsWith("3"))
            assertTrue(extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() in 5_900..6_200)
            val picture = embeddedPicture
            assertNotNull(picture)
            assertEquals(300, BitmapFactory.decodeByteArray(picture, 0, picture!!.size).width)
            release()
        }
        assertEquals("nothing else may stay in the folder", listOf(file.name), folder.list()!!.toList())
        // Without a cover, the one in the file stays.
        runBlocking { SongFiles.write(context, file, SongTags(title = "Other"), null) }
        MediaMetadataRetriever().run {
            setDataSource(file.absolutePath)
            assertEquals("Other", extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
            assertEquals(song.artist, extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
            assertNotNull(embeddedPicture)
            release()
        }
    }

    @Test
    fun m4a() = check(sound("a.m4a", "-c:a", "aac", "-b:a", "128k"), "AAC · ")

    @Test
    fun mp3() = check(sound("a.mp3", "-c:a", "libmp3lame", "-b:a", "128k"), "MP3 · ")

    @Test
    fun opus() = check(sound("a.opus", "-c:a", "libopus", "-b:a", "96k"), "Opus · ")

    @Test
    fun aBrokenFileStaysAsItIs() {
        val file = File(folder, "b.m4a").apply { writeText("not a sound") }
        runBlocking { SongFiles.write(context, file, song, null) }
        assertEquals("not a sound", file.readText())
    }
}
