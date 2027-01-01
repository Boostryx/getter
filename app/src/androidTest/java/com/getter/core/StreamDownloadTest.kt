package com.getter.core

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat as AndroidMediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.getter.media.MediaDownloadMode
import com.getter.media.MediaDownloadRequest
import com.getter.media.MediaFormat
import com.getter.media.MediaItem
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Loads a short stream (six pieces with ten pictures each) from a server that does something wrong, and counts the
 * pictures in the saved video. Needs a phone, tablet or emulator, but no internet.
 */
@RunWith(AndroidJUnit4::class)
class StreamDownloadTest {
    private lateinit var context: Context
    private lateinit var server: TestFileServer
    private lateinit var folder: File
    private lateinit var pieces: List<ByteArray>
    private val taskIds = CopyOnWriteArrayList<String>()
    private val sizes = listOf(7896, 7144, 8084, 7708, 8460, 7708)
    private val errorPage = "<!DOCTYPE html><html><head><title>Error</title></head><body>Sorry</body></html>"

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        context = instrumentation.targetContext
        DownloadManagerCore.init(context)
        runBlocking { DownloadManagerCore.awaitTaskListLoaded() }
        folder = File(context.getExternalFilesDir(null), "stream-test").apply {
            deleteRecursively()
            mkdirs()
        }
        server = TestFileServer()
        val whole = instrumentation.context.assets.open("six-seconds.ts").use { it.readBytes() }
        var at = 0
        pieces = sizes.map { size -> whole.copyOfRange(at, at + size).also { at += size } }
        assertEquals(whole.size, at)
    }

    @After
    fun tearDown() {
        runBlocking { taskIds.forEach { DownloadManagerCore.deleteDownloadSuspend(it, deleteFileFromDisk = true) } }
        server.close()
        folder.deleteRecursively()
    }

    @Test
    fun aGoodStreamIsSavedWhole() {
        addPieces()
        val task = finished(list(names()))
        assertEquals(60, pictures(task))
        assertNull(task.errorMessage)
    }

    @Test
    fun partsOfOneFile() {
        val file = TestFile(size = 0, data = pieces.reduce(ByteArray::plus))
        server.add("all.ts", file)
        assertEquals(60, pictures(finished(partList())))
        assertEquals(sizes.size, file.requests.count { it.range != null })
    }

    @Test
    fun aServerThatSendsTheWholeFileForEachPart() {
        val file = TestFile(size = 0, data = pieces.reduce(ByteArray::plus), ranges = false)
        server.add("all.ts", file)
        assertEquals(60, pictures(finished(partList())))
        assertEquals("loaded whole", 1, file.requests.count { it.range == null })
    }

    @Test
    fun piecesThatCameAtTheVeryEnd() {
        addPieces()
        val list = TestFile(size = 0, text = listText(names().take(3), isEnded = false))
        val url = server.add("live.m3u8", list)
        val id = start(url)
        waitFor(id, "first look") { list.requests.isNotEmpty() }
        Thread.sleep(1_000)
        server.add("live.m3u8", TestFile(size = 0, text = listText(names(), isEnded = true)))
        assertEquals(60, pictures(finish(id)))
    }

    @Test
    fun aMissingPieceIsSaidOnTheCard() {
        addPieces()
        server.add("2.ts", TestFile(size = 0, status = 404))
        val task = finished(list(names()))
        assertOnlyAGap(task)
        assertEquals("Has gaps: about 1 s are missing", task.errorMessage)
    }

    @Test
    fun anErrorPageIsNotAPiece() {
        addPieces()
        server.add("2.ts", TestFile(size = 0, text = errorPage, contentType = "text/html"))
        val task = finished(list(names()))
        assertOnlyAGap(task)
        assertEquals("Has gaps: about 1 s are missing", task.errorMessage)
    }

    @Test
    fun aVideoThatIsMostlyGapsFails() {
        addPieces()
        for (i in 1..3) server.add("$i.ts", TestFile(size = 0, status = 404))
        val id = start(list(names()))
        waitFor(id, "failed", 90_000) { it.status == DownloadStatus.FAILED }
    }

    @Test
    fun aRecordingHasItsSizeStoredSoon() {
        addPieces()
        // Older pieces are gone already, so this is surely live.
        val text = listText(names(), isEnded = false).replace("#EXT-X-TARGETDURATION:1\n", "#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:900\n")
        val id = start(server.add("live.m3u8", TestFile(size = 0, text = text)), isLive = true)
        waitFor(id, "size in the database") {
            runBlocking { (DownloadManagerCore.downloadDao?.getTaskById(id)?.downloadedBytes ?: 0L) > 0L }
        }
        runBlocking { DownloadManagerCore.pauseDownloadSuspend(id) }
    }

    @Test
    fun aPageInPlaceOfAFileIsNotSaved() {
        val type = "application/pdf"
        val url = server.add("manual.pdf", TestFile(size = 0, text = errorPage, contentType = type))
        assertNotSaved(url)
        // The same when the server also gives it a file name.
        val named = mapOf("Content-Disposition" to "attachment; filename=\"files.zip\"")
        assertNotSaved(server.add("get", TestFile(size = 0, text = errorPage, contentType = "application/zip", headers = named)))
    }

    @Test
    fun anAnswerWithoutContentIsNotAFile() {
        assertNotSaved(server.add("nothing.zip", TestFile(size = 0, status = 204)))
    }

    private fun assertNotSaved(url: String) {
        val id = DownloadManagerCore.enqueueDownload(url = url, customTitle = null, startImmediately = true, customDirectoryPath = folder.absolutePath)
        taskIds += id
        waitFor(id, "stopped") { it.status != DownloadStatus.QUEUED && it.status != DownloadStatus.DOWNLOADING && it.errorMessage != null }
        assertTrue("${task(id).status}", task(id).status != DownloadStatus.COMPLETED)
    }

    /** One piece is missing. FFmpeg also takes the last picture before a gap for a damaged one and may drop it. */
    private fun assertOnlyAGap(task: DownloadTask) {
        val count = pictures(task)
        assertTrue("$count pictures", count in 49..50)
    }

    private fun names() = pieces.indices.map { "$it.ts" }

    private fun addPieces() = pieces.forEachIndexed { i, piece -> server.add("$i.ts", TestFile(size = 0, data = piece, contentType = "video/mp2t")) }

    private fun listText(names: List<String>, isEnded: Boolean) =
        "#EXTM3U\n#EXT-X-VERSION:4\n#EXT-X-TARGETDURATION:1\n" + names.joinToString("") { "#EXTINF:1.0,\n$it\n" } + if (isEnded) "#EXT-X-ENDLIST\n" else ""

    private fun list(names: List<String>) = server.add("list.m3u8", TestFile(size = 0, text = listText(names, isEnded = true)))

    private fun partList(): String {
        var at = 0
        val parts = sizes.joinToString("") { size -> "#EXTINF:1.0,\n#EXT-X-BYTERANGE:$size@$at\nall.ts\n".also { at += size } }
        return server.add("parts.m3u8", TestFile(size = 0, text = "#EXTM3U\n#EXT-X-VERSION:4\n#EXT-X-TARGETDURATION:1\n$parts#EXT-X-ENDLIST\n"))
    }

    private fun start(url: String, isLive: Boolean = false): String {
        val format = MediaFormat(id = "test", url = url, mode = MediaDownloadMode.HLS, source = "hls")
        val item = MediaItem("Stream test", url, null, 6.0, listOf(format), "hls", isLive = isLive)
        val request = MediaDownloadRequest("Stream test", format, item, null, null, null, "mp4")
        return DownloadManagerCore.enqueueMediaDownload(context, request, savePlace = SavePlace(SaveFolder(folder.absolutePath, null))).also { taskIds += it }
    }

    private fun finished(url: String): DownloadTask = finish(start(url))

    private fun finish(id: String): DownloadTask {
        waitFor(id, "finished", 90_000) {
            if (it.status == DownloadStatus.FAILED) throw AssertionError(it.errorMessage)
            it.status == DownloadStatus.COMPLETED
        }
        return task(id)
    }

    private fun task(id: String) = DownloadManagerCore.getTaskById(id) ?: throw AssertionError("Task $id is gone")

    private fun waitFor(id: String, what: String, timeoutMs: Long = 30_000, condition: (DownloadTask) -> Boolean) {
        val reached = runBlocking {
            withTimeoutOrNull(timeoutMs) {
                while (!condition(task(id))) delay(50)
                true
            }
        }
        val now = task(id)
        assertNotNull("Never reached: $what (${now.status}, ${now.downloadedBytes} bytes, ${now.errorMessage})", reached)
    }

    private fun pictures(task: DownloadTask): Int {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(task.destinationPath)
            val video = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(AndroidMediaFormat.KEY_MIME).orEmpty().startsWith("video/")
            }
            extractor.selectTrack(video)
            var count = 0
            while (extractor.sampleTime >= 0) {
                count++
                extractor.advance()
            }
            return count
        } finally {
            extractor.release()
        }
    }
}
