package com.getter.core

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.getter.core.backup.BackupManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Runs real downloads through the engine, from a server inside the test that can be slow, drop
 * connections or change its files. Every finished file is compared byte by byte.
 *
 * Needs a phone, tablet or emulator: ./gradlew connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class DownloadEngineTest {

    private lateinit var context: Context
    private lateinit var server: TestFileServer
    private lateinit var folder: File
    private val taskIds = CopyOnWriteArrayList<String>()
    private var maxConcurrentBefore = 0

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        DownloadManagerCore.init(context)
        runBlocking { DownloadManagerCore.awaitTaskListLoaded() }
        maxConcurrentBefore = UserPreferencesManager.maxConcurrentDownloads.value
        UserPreferencesManager.setMaxConcurrentDownloads(3)
        folder = File(context.getExternalFilesDir(null), "engine-test").apply {
            deleteRecursively()
            mkdirs()
        }
        server = TestFileServer()
    }

    @After
    fun tearDown() {
        runBlocking { taskIds.forEach { DownloadManagerCore.deleteDownloadSuspend(it, deleteFileFromDisk = true) } }
        UserPreferencesManager.setMaxConcurrentDownloads(maxConcurrentBefore)
        server.close()
        folder.deleteRecursively()
    }

    // ---- Getting every byte ----

    @Test
    fun severalConnectionsMakeOneCorrectFile() {
        val file = TestFile(size = 9 * MB + 123)
        val id = download(server.add("parts.bin", file), threads = 6)
        assertComplete(id, file)
        assertTrue(dataRequests(file).map { it.rangeStart }.toSet().size >= 6)
        assertFalse(partFile(id).exists())
    }

    @Test
    fun smallFileUsesOneConnection() {
        val file = TestFile(size = 700_001)
        val id = download(server.add("small.bin", file), threads = 8)
        assertComplete(id, file)
        assertEquals(2, file.requests.size)
    }

    @Test
    fun serverWithoutRanges() {
        val file = TestFile(size = 3 * MB + 7, ranges = false)
        val id = download(server.add("no-ranges.bin", file))
        assertComplete(id, file)
        assertFalse(task(id).supportsRanges)
    }

    @Test
    fun serverThatOnlyClaimsToSupportRanges() {
        val file = TestFile(size = 3 * MB + 7, ranges = false, headers = mapOf("Accept-Ranges" to "bytes"), bytesPerSecond = MB)
        val id = download(server.add("claims-ranges.bin", file), threads = 4)
        waitFor(id, "some progress", 40_000) { it.downloadedBytes > MB }
        assertFalse(task(id).supportsRanges)
        // It has to start over, but must not fail.
        pause(id)
        file.bytesPerSecond = 0L
        DownloadManagerCore.resumeDownload(id)
        assertComplete(id, file)
    }

    @Test
    fun serverThatDoesNotSayTheSize() {
        val file = TestFile(size = 2 * MB + 11, ranges = false, sendLength = false)
        val id = download(server.add("no-size.bin", file))
        assertComplete(id, file)
        assertEquals(file.size, task(id).totalBytes)
    }

    @Test
    fun aSiteWithALoginIsAskedOnceAndThenLoggedInTo() {
        val file = TestFile(size = 6 * MB + 5, login = "me:pass wörd")
        val url = server.add("login.bin", file)
        val site = SiteLogins.siteOf(url)!!
        val id = download(url, threads = 4)
        waitFor(id, "login needed") { it.loginSite == site }
        try {
            SiteLogins.put(SiteLogin(site, "me", "pass wörd"), save = false)
            DownloadManagerCore.resumeDownload(id)
            assertComplete(id, file)
            assertEquals(2, file.requests.count { "authorization" !in it.headers })
        } finally {
            SiteLogins.remove(site)
        }
    }

    @Test
    fun aLoginDoesNotFollowARedirectToAnotherSite() {
        val file = TestFile(size = 500_000)
        val target = server.add("elsewhere.bin", file).replace("127.0.0.1", "localhost")
        val url = server.add("redirect", TestFile(size = 0, status = 302, headers = mapOf("Location" to target)))
        val other = TestFile(size = 1_000, login = "me:secret")
        val known = server.add("known.bin", other)
        val site = SiteLogins.siteOf(url)!!
        try {
            SiteLogins.put(SiteLogin(site, "me", "secret"), save = false)
            assertComplete(download(known), other)
            assertComplete(download(url), file)
            assertTrue(file.requests.isNotEmpty() && file.requests.none { "authorization" in it.headers })
        } finally {
            SiteLogins.remove(site)
        }
    }

    @Test
    fun aSavedLoginIsStoredEncrypted() {
        val login = SiteLogin("https://getter-test.example", "test-user", "test-password")
        try {
            assertTrue(SiteLogins.put(login, save = true))
            assertEquals(login, SiteLogins.find("https://getter-test.example/file.zip"))
            val stored = context.getSharedPreferences("site_logins", 0).all.values.joinToString()
            assertTrue(stored.isNotEmpty())
            assertFalse(stored.contains("test-") || stored.contains("getter-test"))
            // A backup only has it when passwords are wanted, and doesn't replace the one on the phone.
            val file = Uri.fromFile(File(folder, "backup.json"))
            val (with, without) = runBlocking {
                listOf(true, false).map { secrets ->
                    BackupManager.save(context, file, withSecrets = secrets)
                    BackupManager.open(context, file).logins.filter { it.site == login.site }
                }
            }
            assertEquals(listOf(login), with)
            assertTrue(without.isEmpty())
            assertEquals(0, SiteLogins.addMissing(listOf(login.copy(password = "test-other"))))
            assertEquals(login, SiteLogins.find(login.site))
            SiteLogins.remove(login.site)
            assertEquals(1, SiteLogins.addMissing(with))
            assertEquals(login, SiteLogins.find(login.site))
        } finally {
            assertTrue(SiteLogins.remove(login.site))
        }
        assertEquals(null, SiteLogins.find("https://getter-test.example/"))
    }

    @Test
    fun droppedConnectionsAreRetried() {
        val file = TestFile(size = 8 * MB, cutAfterBytes = 300_000, cuts = 6)
        val id = download(server.add("drops.bin", file), threads = 4)
        assertComplete(id, file)
        assertTrue(file.cutsLeft.get() <= 0)
    }

    @Test
    fun droppedSingleConnectionContinuesWhereItStopped() {
        val file = TestFile(size = 900_000, cutAfterBytes = 400_000, cuts = 1)
        val id = download(server.add("one-drop.bin", file))
        assertComplete(id, file)
        assertEquals(400_000L, file.requests.last().rangeStart)
    }

    @Test
    fun busyServerIsTriedAgain() {
        val file = TestFile(size = 2 * MB, headers = mapOf("Retry-After" to "1"))
        file.beforeAnswer = { count -> file.status = if (count in 2..4) 503 else 0 }
        val id = download(server.add("busy.bin", file), threads = 2)
        assertComplete(id, file)
        assertTrue(file.requests.size > 4)
    }

    @Test
    fun fasterConnectionsHelpTheSlowOne() {
        val file = TestFile(size = 12 * MB, bytesPerSecond = 3 * MB)
        val id = download(server.add("split.bin", file), threads = 4)
        assertComplete(id, file)
    }

    @Test
    fun partsNearThePlayerComeFirstAndTheFileStaysCorrect() {
        val file = TestFile(size = 60 * MB, bytesPerSecond = MB)
        val id = download(server.add("watch.mp4", file), threads = 4)
        waitFor(id, "started") { it.downloadedBytes > MB }
        val playhead = 38 * MB
        val nearPlayhead = {
            dataRequests(file).any { it.rangeStart in playhead - MB until playhead + 2 * MB }
        }
        assertTrue(DownloadManagerCore.canSteerSegmentsToPlayhead(id))
        waitFor(id, "a connection near the player", 15_000) {
            DownloadManagerCore.reportStreamPlayhead(id, "MAIN", playhead)
            nearPlayhead()
        }
        waitFor(id, "readable data at the player", 10_000) {
            DownloadManagerCore.getWrittenRangesSnapshot(id, "MAIN", partFile(id)).any { playhead in it }
        }
        DownloadManagerCore.clearStreamPlayhead(id)
        file.bytesPerSecond = 0L
        assertComplete(id, file)
    }

    // ---- Pausing and resuming ----

    @Test
    fun pauseAndResumeKeepsWhatWasDownloaded() {
        val file = TestFile(size = 8 * MB, bytesPerSecond = MB)
        val id = download(server.add("pause.bin", file), threads = 4)
        waitFor(id, "some progress") { it.downloadedBytes > 2 * MB }
        pause(id)
        val saved = task(id).downloadedBytes
        val requestsBefore = file.requests.size
        assertTrue(partFile(id).exists())
        Thread.sleep(1_000)
        assertEquals("No request may follow a pause", requestsBefore, file.requests.size)
        assertEquals(saved, task(id).downloadedBytes)

        file.bytesPerSecond = 0L
        DownloadManagerCore.resumeDownload(id)
        assertComplete(id, file)
        val restarted = dataRequests(file).any { it.rangeStart == 0L && file.requests.indexOf(it) >= requestsBefore }
        assertFalse("Resuming started from the beginning", restarted)
    }

    @Test
    fun pausingAgainAndAgainStillGivesACorrectFile() {
        val file = TestFile(size = 8 * MB, bytesPerSecond = MB)
        val id = download(server.add("pause-often.bin", file), threads = 3)
        repeat(4) {
            Thread.sleep(400)
            pause(id)
            DownloadManagerCore.resumeDownload(id)
        }
        file.bytesPerSecond = 0L
        assertComplete(id, file)
    }

    @Test
    fun changedFileStartsAgain() {
        val file = TestFile(size = 6 * MB, eTag = "one", bytesPerSecond = MB)
        val id = download(server.add("changed.bin", file), threads = 3)
        waitFor(id, "some progress") { it.downloadedBytes > MB }
        pause(id)
        file.seed = 99
        file.size = 5 * MB
        file.eTag = "two"
        file.bytesPerSecond = 0L
        DownloadManagerCore.resumeDownload(id)
        assertComplete(id, file)
    }

    @Test
    fun fileThatChangesDuringTheDownloadIsNotMixed() {
        val file = TestFile(size = 6 * MB, bytesPerSecond = MB, cutAfterBytes = 500_000, cuts = 3)
        val id = download(server.add("swap.bin", file), threads = 3)
        waitFor(id, "some progress") { it.downloadedBytes > MB }
        file.seed = 50
        file.size = 7 * MB
        waitFor(id, "the change is noticed", 30_000) { it.status == DownloadStatus.FAILED }
        assertTrue(task(id).errorMessage.orEmpty().contains("changed on the server"))
        assertFalse(partFile(id).exists())

        file.bytesPerSecond = 0L
        DownloadManagerCore.resumeDownload(id)
        assertComplete(id, file)
    }

    @Test
    fun missingPartFileStartsAgain() {
        val file = TestFile(size = 5 * MB, bytesPerSecond = MB)
        val id = download(server.add("lost.bin", file), threads = 3)
        waitFor(id, "some progress") { it.downloadedBytes > MB }
        pause(id)
        assertTrue(partFile(id).delete())
        file.bytesPerSecond = 0L
        DownloadManagerCore.resumeDownload(id)
        assertComplete(id, file)
    }

    // ---- When a download can't work ----

    @Test
    fun expiredLinkAsksForANewOneAndContinues() {
        val file = TestFile(size = 4 * MB, bytesPerSecond = MB)
        val id = download(server.add("expired.bin", file), threads = 3)
        waitFor(id, "some progress") { it.downloadedBytes > MB }
        pause(id)
        val saved = task(id).downloadedBytes
        file.status = 403
        DownloadManagerCore.resumeDownload(id)
        waitFor(id, "needs a new link") { it.status == DownloadStatus.NEEDS_REFRESH }
        assertEquals(403, task(id).errorCode)
        assertTrue(task(id).downloadedBytes >= saved)

        val fresh = TestFile(size = file.size)
        DownloadManagerCore.refreshTaskDownloadUrl(id, server.add("fresh.bin", fresh), null, null, null)
        assertComplete(id, fresh)
        assertFalse(0L in dataRequests(fresh).map { it.rangeStart })
    }

    @Test
    fun missingFileFails() {
        val file = TestFile(size = MB, status = 404)
        val id = download(server.add("missing.bin", file))
        waitFor(id, "failed") { it.status == DownloadStatus.FAILED }
        assertEquals("File unavailable or removed", task(id).errorMessage)
    }

    @Test
    fun aFileThatDisappearsFailsAtOnce() {
        val file = TestFile(size = 600_000)
        file.beforeAnswer = { count -> file.status = if (count > 1) 404 else 0 }
        val id = download(server.add("gone.bin", file))
        waitFor(id, "failed", 5_000) { it.status == DownloadStatus.FAILED }
        assertEquals(2, file.requests.size)
    }

    @Test
    fun aWebPageCanBeSavedOnPurpose() {
        val text = "<!doctype html><title>Page</title>"
        listOf("page.html", "page.htm").forEach { name ->
            val id = download(server.add(name, TestFile(size = 0, contentType = "text/html", text = text)))
            waitFor(id, "finished") { it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.FAILED }
            assertEquals(name, DownloadStatus.COMPLETED, task(id).status)
            assertEquals(text, File(task(id).destinationPath).readText())
        }
    }

    @Test
    fun webPageIsNotSavedAsAFile() {
        val page = TestFile(size = 0, contentType = "text/html", text = "<!doctype html><title>Sign in</title>")
        val id = download(server.add("page.zip", page))
        waitFor(id, "failed") { it.status == DownloadStatus.FAILED }
        assertTrue(task(id).errorMessage.orEmpty().contains("webpage"))
        assertFalse(File(task(id).destinationPath).exists())
    }

    @Test
    fun redirectsAreFollowed() {
        val file = TestFile(size = 3 * MB)
        val target = server.add("real.bin", file)
        val id = download(server.add("moved.bin", TestFile(size = 0, status = 302, headers = mapOf("Location" to target))))
        assertComplete(id, file)
    }

    // ---- Names and details ----

    @Test
    fun serverNameIsUsedUnlessTheUserChoseOne() {
        val headers = mapOf("Content-Disposition" to "attachment; filename=\"Real name.pdf\"")
        val url = server.add("get", TestFile(size = 600_000, headers = headers))
        val named = download(url)
        waitFor(named, "finished") { it.status == DownloadStatus.COMPLETED }
        assertEquals("Real_name.pdf", task(named).title)

        val second = download(url)
        waitFor(second, "finished") { it.status == DownloadStatus.COMPLETED }
        assertEquals("Real_name_(1).pdf", task(second).title)

        val chosen = download(url, title = "Mine.pdf")
        waitFor(chosen, "finished") { it.status == DownloadStatus.COMPLETED }
        assertEquals("Mine.pdf", task(chosen).title)
    }

    @Test
    fun namesAreMadeSafe() {
        val names = mapOf(
            "a/b\\c:d*e?.txt" to "a_b_c_d_e_.txt",
            "  two   words.zip " to "two_words.zip",
            "..hidden.txt" to "hidden.txt",
            "right\u202Eto\u2066left.mp3" to "righttoleft.mp3",
            "no extension" to "no_extension.bin",
            "Ünïcödé 文件.txt" to "Ünïcödé_文件.txt"
        )
        names.forEach { (raw, expected) ->
            assertEquals(expected, task(add("http://127.0.0.1:1/x", title = raw)).title)
        }
        assertEquals("My_file.zip", task(add("http://127.0.0.1:1/dir/My%20file.zip?key=1#top")).title)
        assertEquals("résumé.pdf", task(add("http://127.0.0.1:1/r%C3%A9sum%C3%A9.pdf")).title)
        val long = task(add("http://127.0.0.1:1/x", title = "ж".repeat(300) + ".mkv")).title
        assertTrue(long.toByteArray().size <= 210)
        assertTrue(long.endsWith("ж.mkv"))
    }

    @Test
    fun loginDetailsAreSentWithEveryRequest() {
        val file = TestFile(size = 3 * MB)
        val id = DownloadManagerCore.enqueueDownload(
            url = server.add("private.bin", file),
            customTitle = null,
            threads = 3,
            cookies = "session=abc",
            userAgent = "Test browser",
            refererUrl = "http://127.0.0.1/page",
            customDirectoryPath = folder.absolutePath
        ).also { taskIds.add(it) }
        assertComplete(id, file)
        file.requests.forEach {
            assertEquals("session=abc", it.headers["cookie"])
            assertEquals("Test browser", it.headers["user-agent"])
            assertEquals("http://127.0.0.1/page", it.headers["referer"])
        }
    }

    @Test
    fun checkingALinkReportsWhatTheServerSays() {
        val file = TestFile(size = 5 * MB, eTag = "v1", contentType = "application/zip")
        val result = runBlocking { DownloadManagerCore.probeForPreFlight(server.add("look.zip", file)) }.getOrThrow()
        assertEquals("look.zip", result.resolvedFileName)
        assertEquals(5 * MB, result.contentLength)
        assertTrue(result.supportsRanges)
        assertFalse(result.isHtmlWarning)
        assertEquals("application/zip", result.mimeType)
        assertEquals("\"v1\"", result.eTag)
        assertEquals(1, file.requests.size)
    }

    @Test
    fun aFileThatIsCalledAPageIsDownloaded() {
        val file = TestFile(size = 3 * MB, contentType = "text/html; charset=utf-8")
        val url = server.add("app.apk", file)
        val result = runBlocking { DownloadManagerCore.probeForPreFlight(url) }.getOrThrow()
        assertFalse(result.isHtmlWarning)
        assertFalse(result.isRefused)
        assertEquals("application/vnd.android.package-archive", result.mimeType)
        assertComplete(add(url, start = true), file)
        val oneConnection = TestFile(size = 3 * MB, contentType = "text/html", ranges = false)
        assertComplete(add(server.add("other.apk", oneConnection), start = true), oneConnection)
    }

    @Test
    fun aPageAndAnErrorAreToldApart() {
        val page = TestFile(size = 0, contentType = "text/html", text = "<!DOCTYPE html><html></html>")
        val gone = TestFile(size = 0, contentType = "text/html", text = "<html>Not found</html>", status = 404)
        val onPage = runBlocking { DownloadManagerCore.probeForPreFlight(server.add("page.apk", page)) }.getOrThrow()
        assertTrue(onPage.isHtmlWarning)
        assertFalse(onPage.isRefused)
        val onError = runBlocking { DownloadManagerCore.probeForPreFlight(server.add("gone.apk", gone)) }.getOrThrow()
        assertFalse(onError.isHtmlWarning)
        assertTrue(onError.isRefused)
        assertEquals(404, onError.responseCode)
        assertEquals(-1L, onError.contentLength)
    }

    // ---- The queue and the user's actions ----

    @Test
    fun queueKeepsToTheLimit() {
        UserPreferencesManager.setMaxConcurrentDownloads(1)
        val file = TestFile(size = 1_500_000, bytesPerSecond = MB)
        val ids = (1..3).map { download(server.add("queue$it.bin", file), threads = 1) }
        var mostAtOnce = 0
        waitFor(ids.last(), "all finished", 30_000) {
            val now = ids.map { id -> task(id).status }
            mostAtOnce = maxOf(mostAtOnce, now.count { status -> status == DownloadStatus.DOWNLOADING })
            now.all { status -> status == DownloadStatus.COMPLETED }
        }
        assertEquals(1, mostAtOnce)
        ids.forEach { assertComplete(it, file) }
    }

    @Test
    fun pauseAllAndResumeAll() {
        val file = TestFile(size = 4 * MB, bytesPerSecond = MB)
        val ids = (1..2).map { download(server.add("all$it.bin", file), threads = 2) }
        ids.forEach { id -> waitFor(id, "started") { it.downloadedBytes > 0 } }
        runBlocking { DownloadManagerCore.pauseAllActiveSuspend() }
        ids.forEach { id -> waitFor(id, "paused") { it.status == DownloadStatus.PAUSED } }
        file.bytesPerSecond = 0L
        DownloadManagerCore.resumeAllPaused()
        ids.forEach { assertComplete(it, file) }
    }

    @Test
    fun scheduleOnlyResumesWhatItPaused() {
        val file = TestFile(size = 4 * MB, bytesPerSecond = MB)
        val running = download(server.add("night.bin", file), threads = 2)
        val pausedByUser = download(server.add("mine.bin", file), threads = 2)
        listOf(running, pausedByUser).forEach { id -> waitFor(id, "started") { it.downloadedBytes > 0 } }
        pause(pausedByUser)
        runBlocking { DownloadManagerCore.pauseAllForScheduleSuspend() }
        waitFor(running, "paused") { it.status == DownloadStatus.PAUSED }
        file.bytesPerSecond = 0L
        runBlocking { DownloadManagerCore.resumeScheduledQueueSuspend() }
        assertComplete(running, file)
        assertEquals(DownloadStatus.PAUSED, task(pausedByUser).status)
    }

    @Test
    fun speedLimitIsKept() {
        val file = TestFile(size = 2 * MB)
        val id = add(server.add("limited.bin", file), threads = 2)
        DownloadManagerCore.setTaskSpeedLimit(id, 512)
        waitFor(id, "limit saved") { it.speedLimitKbps == 512 }
        val startedAt = System.nanoTime()
        DownloadManagerCore.resumeDownload(id)
        assertComplete(id, file)
        val seconds = (System.nanoTime() - startedAt) / 1e9
        assertTrue("2 MB at 512 KB/s took only $seconds s", seconds > 2.5)
    }

    @Test
    fun smallFilesWorkWithASpeedLimit() {
        listOf(1L, 700L, 2_047L, 2_049L, 40_001L).forEach { size ->
            val file = TestFile(size = size)
            val id = add(server.add("tiny$size.bin", file))
            DownloadManagerCore.setTaskSpeedLimit(id, 256)
            waitFor(id, "limit saved") { it.speedLimitKbps == 256 }
            DownloadManagerCore.resumeDownload(id)
            assertComplete(id, file)
        }
    }

    @Test
    fun aCanceledStartTimeIsForgotten() {
        val id = add(server.add("later.bin", TestFile(size = 600_000)))
        waitFor(id, "saved") { savedTask(id) != null }
        DownloadManagerCore.scheduleTasks(listOf(id), System.currentTimeMillis() + 3_600_000L, context)
        waitFor(id, "scheduled") { savedTask(id)?.scheduledStartTime != null && savedTask(id)?.errorMessage.orEmpty().startsWith("Scheduled for") }
        DownloadManagerCore.cancelTaskSchedule(id, context)
        waitFor(id, "canceled") { savedTask(id)?.scheduledStartTime == null }
        Thread.sleep(300)
        assertNull(savedTask(id)?.errorMessage)
        assertNull(task(id).errorMessage)
        assertEquals(DownloadStatus.PAUSED, task(id).status)
    }

    @Test
    fun aFinishedDownloadCannotBeScheduled() {
        val file = TestFile(size = 600_000)
        val id = download(server.add("done.bin", file))
        assertComplete(id, file)
        DownloadManagerCore.scheduleTasks(listOf(id), System.currentTimeMillis() + 3_600_000L, context)
        Thread.sleep(500)
        assertEquals(DownloadStatus.COMPLETED, task(id).status)
        assertEquals(DownloadStatus.COMPLETED.name, savedTask(id)?.status)
        assertNull(savedTask(id)?.scheduledStartTime)
    }

    @Test
    fun downloadingAScheduledFileAgainStartsNow() {
        val file = TestFile(size = 600_000)
        val id = add(server.add("not-later.bin", file))
        DownloadManagerCore.scheduleTasks(listOf(id), System.currentTimeMillis() + 3_600_000L, context)
        waitFor(id, "scheduled") { savedTask(id)?.scheduledStartTime != null }
        DownloadManagerCore.redownloadTask(id)
        assertComplete(id, file)
        assertNull(savedTask(id)?.scheduledStartTime)
    }

    @Test
    fun aNewFileDoesNotTakeOverAPausedOneWithTheSameName() {
        val movie = TestFile(size = 6 * MB, bytesPerSecond = MB)
        val id = download(server.add("a/film.mp4", movie), threads = 2)
        waitFor(id, "some progress") { it.downloadedBytes > MB }
        pause(id)
        val saved = task(id).downloadedBytes
        fun refresh(name: String, url: String) =
            DownloadManagerCore.tryRefreshOrMatchExpiredTask(null, name, url, null, null, null)
        assertFalse(refresh("film.srt", server.add("a/film.srt", TestFile(size = 900))))
        assertFalse(refresh("film.mp4", server.add("b/film.mp4", TestFile(size = 900_000))))
        assertEquals(DownloadStatus.PAUSED, task(id).status)
        assertEquals(saved, task(id).downloadedBytes)
        movie.bytesPerSecond = 0L
        assertTrue(refresh("film.mp4", server.add("a/film.mp4", movie) + "?key=2"))
        assertComplete(id, movie)
    }

    @Test
    fun deletingStopsTheDownloadAndRemovesItsFiles() {
        val file = TestFile(size = 8 * MB, bytesPerSecond = MB)
        val id = download(server.add("delete.bin", file), threads = 4)
        waitFor(id, "some progress") { it.downloadedBytes > MB }
        val part = partFile(id)
        assertTrue(part.exists())
        runBlocking { DownloadManagerCore.deleteDownloadSuspend(id, deleteFileFromDisk = true) }
        Thread.sleep(500)
        assertFalse(part.exists())
        assertNull(DownloadManagerCore.getTaskById(id))
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
    }

    @Test
    fun deletingFromTheListCanKeepTheFile() {
        val file = TestFile(size = 600_000)
        val id = download(server.add("keep.bin", file))
        assertComplete(id, file)
        val saved = File(task(id).destinationPath)
        runBlocking { DownloadManagerCore.deleteDownloadSuspend(id, deleteFileFromDisk = false) }
        assertNull(DownloadManagerCore.getTaskById(id))
        assertTrue(saved.exists())
    }

    @Test
    fun renamingAFinishedDownloadRenamesTheFile() {
        val file = TestFile(size = 600_000)
        val id = download(server.add("before.bin", file))
        assertComplete(id, file)
        val old = File(task(id).destinationPath)
        assertNotNull(DownloadManagerCore.renameTask(id, "after.bin"))
        waitFor(id, "renamed") { it.title == "after.bin" }
        assertFalse(old.exists())
        assertComplete(id, file)

        // Only the case, which is the same name for Android's shared storage.
        assertNotNull(DownloadManagerCore.renameTask(id, "After.bin"))
        waitFor(id, "renamed") { it.title == "After.bin" }
        assertEquals(listOf("After.bin"), folder.list().orEmpty().toList())
        assertComplete(id, file)
    }

    @Test
    fun downloadingAgainGetsAFreshCopy() {
        val file = TestFile(size = 2 * MB)
        val id = download(server.add("again.bin", file))
        assertComplete(id, file)
        val requestsBefore = file.requests.size
        file.seed = 7
        DownloadManagerCore.redownloadTask(id)
        waitFor(id, "downloading again") { file.requests.size > requestsBefore + 1 }
        assertComplete(id, file)
    }

    @Test
    fun sameLinkIsFoundAsADuplicate() {
        val file = TestFile(size = 600_000)
        val url = server.add("twice.bin", file)
        val id = download(url)
        assertComplete(id, file)
        assertEquals(id, DownloadManagerCore.findExistingDuplicate(url)?.matchedTask?.id)
        assertNull(DownloadManagerCore.findExistingDuplicate(server.add("other.bin", file)))
    }

    // ---- The list on screen ----

    @Test
    fun aNewDownloadNeverDisappearsFromTheList() {
        val lists = recordLists {
            repeat(60) { add("http://127.0.0.1:1/new$it.bin") }
            Thread.sleep(500)
        }
        taskIds.forEach { id ->
            val firstShown = lists.indexOfFirst { list -> list.any { it.id == id } }
            assertTrue("Never shown", firstShown >= 0)
            val missing = lists.drop(firstShown).count { list -> list.none { it.id == id } }
            assertEquals("Lists without a download that was already shown", 0, missing)
        }
    }

    @Test
    fun aDeletedDownloadNeverComesBack() {
        val ids = (1..40).map { add("http://127.0.0.1:1/old$it.bin") }
        Thread.sleep(500)
        val lists = recordLists {
            ids.forEach { DownloadManagerCore.deleteDownload(it, deleteFileFromDisk = false) }
            Thread.sleep(1_000)
        }
        ids.forEach { id ->
            val gone = lists.indexOfFirst { list -> list.none { it.id == id } }
            assertTrue("Never deleted", gone >= 0)
            assertEquals("Lists with a deleted download", 0, lists.drop(gone).count { list -> list.any { it.id == id } })
        }
    }

    @Test
    fun theStatusNeverGoesBack() {
        val file = TestFile(size = 20_000, status = 404)
        val url = server.add("status.bin", file)
        repeat(25) { round ->
            file.status = 404
            var id = ""
            val lists = recordLists {
                id = download(url, title = "status$round.bin")
                waitFor(id, "failed") { it.status == DownloadStatus.FAILED }
                Thread.sleep(60)
                file.status = 0
                DownloadManagerCore.resumeDownload(id)
                waitFor(id, "finished") { it.status == DownloadStatus.COMPLETED }
                Thread.sleep(60)
            }
            val seen = ArrayList<DownloadStatus>()
            lists.mapNotNull { list -> list.firstOrNull { it.id == id }?.status }.forEach { if (seen.lastOrNull() != it) seen.add(it) }
            val allowed = listOf(
                DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.FAILED,
                DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.COMPLETED
            )
            var at = 0
            seen.forEach { status ->
                while (at < allowed.size && allowed[at] != status) at++
                assertTrue("Round $round went back: $seen", at < allowed.size)
            }
        }
    }

    // ---- Changes made right after adding ----

    @Test
    fun changesRightAfterAddingAreSaved() {
        val ids = (1..40).map { round ->
            val id = add("http://127.0.0.1:1/changed$round.bin")
            DownloadManagerCore.setTaskSpeedLimit(id, 512)
            DownloadManagerCore.setTaskPriority(listOf(id), TransferPriority.LOW)
            id
        }
        Thread.sleep(1_000)
        val saved = ids.map { savedTask(it) }
        assertEquals("Lost speed limits", 0, saved.count { it?.speedLimitKbps != 512 })
        assertEquals("Lost priorities", 0, saved.count { it?.priority != TransferPriority.LOW.code })
    }

    @Test
    fun pausingRightAfterAddingWorks() {
        val url = server.add("paused.bin", TestFile(size = 8 * MB))
        val ids = (1..20).map { round -> add(url, title = "paused$round.bin", start = true).also { pause(it) } }
        Thread.sleep(1_000)
        assertEquals("Not saved as paused", 0, ids.count { savedTask(it)?.status != DownloadStatus.PAUSED.name })
        assertEquals("Not shown as paused", 0, ids.count { task(it).status != DownloadStatus.PAUSED })
    }

    @Test
    fun deletingRightAfterAddingWorks() {
        val ids = (1..40).map { round ->
            val id = add("http://127.0.0.1:1/deleted$round.bin")
            runBlocking { DownloadManagerCore.deleteDownloadSuspend(id, deleteFileFromDisk = false) }
            id
        }
        Thread.sleep(1_000)
        assertEquals("Still saved", 0, ids.count { savedTask(it) != null })
        assertEquals("Still shown", 0, ids.count { DownloadManagerCore.getTaskById(it) != null })
    }

    // ---- Helpers ----

    private fun savedTask(id: String) = runBlocking { DownloadManagerCore.downloadDao?.getTaskById(id) }


    /** Every list the app would show while [block] runs. */
    private fun recordLists(block: () -> Unit): List<List<DownloadTask>> {
        val lists = CopyOnWriteArrayList<List<DownloadTask>>()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { DownloadManagerCore.activeDownloads.collect { lists.add(it) } }
        try {
            block()
        } finally {
            scope.cancel()
        }
        return lists
    }

    private fun download(url: String, title: String? = null, threads: Int = 4): String =
        add(url, title, threads, start = true)

    private fun add(url: String, title: String? = null, threads: Int = 4, start: Boolean = false): String =
        DownloadManagerCore.enqueueDownload(
            url = url,
            customTitle = title,
            threads = threads,
            startImmediately = start,
            customDirectoryPath = folder.absolutePath
        ).also { taskIds.add(it) }

    private fun pause(id: String) {
        runBlocking { DownloadManagerCore.pauseDownloadSuspend(id) }
        waitFor(id, "paused") { it.status == DownloadStatus.PAUSED }
    }

    private fun task(id: String): DownloadTask =
        DownloadManagerCore.getTaskById(id) ?: throw AssertionError("Task $id is gone")

    /** Requests for the file itself, without the short first look at it. */
    private fun dataRequests(file: TestFile) = file.requests.filter { it.range != "bytes=0-511" }

    private fun partFile(id: String) = File("${task(id).destinationPath}.part")

    private fun waitFor(id: String, what: String, timeoutMs: Long = 20_000, condition: (DownloadTask) -> Boolean) {
        val reached = runBlocking {
            withTimeoutOrNull(timeoutMs) {
                while (!condition(task(id))) delay(25)
                true
            }
        }
        val now = DownloadManagerCore.getTaskById(id)
        assertNotNull("Never reached: $what (${now?.status}, ${now?.downloadedBytes} bytes, ${now?.errorMessage})", reached)
    }

    private fun assertComplete(id: String, file: TestFile) {
        waitFor(id, "finished", 60_000) {
            if (it.status == DownloadStatus.FAILED) throw AssertionError(it.errorMessage)
            it.status == DownloadStatus.COMPLETED
        }
        val saved = File(task(id).destinationPath)
        assertEquals("Size", file.size, saved.length())
        var offset = 0L
        val buffer = ByteArray(256 * 1024)
        saved.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                for (i in 0 until read) {
                    if (buffer[i] != testByte(file.seed, offset + i)) throw AssertionError("Wrong byte at ${offset + i}")
                }
                offset += read
            }
        }
        assertEquals(file.size, offset)
        assertEquals(file.size, task(id).downloadedBytes)
    }

    private companion object {
        const val MB = 1024L * 1024L
    }
}
