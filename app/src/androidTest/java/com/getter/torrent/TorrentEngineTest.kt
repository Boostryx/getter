package com.getter.torrent

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.getter.core.TestFile
import com.getter.core.TestFileServer
import com.getter.core.TransferPriority
import com.getter.core.UserPreferencesManager
import com.getter.data.AppDatabase
import com.getter.data.TorrentTaskEntity
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val KB = 1024L
private const val MB = 1024L * 1024L
private const val NAME = "getter-test-"

/** Runs the real torrent engine against [TestSeeder]. Needs a phone or an emulator that is online. */
@RunWith(AndroidJUnit4::class)
class TorrentEngineTest {
    private lateinit var context: Context
    private lateinit var seeder: TestSeeder
    private lateinit var folder: File
    private val hashes = ArrayList<String>()
    private val name = "$NAME${System.nanoTime()}"

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        TorrentEngineManager.init(context)
        runBlocking { TorrentEngineManager.awaitInitialized() }
        // A test run that was stopped halfway leaves torrents behind, which would take up the download slots.
        TorrentEngineManager.torrents.value.filter { it.name.startsWith(NAME) }.forEach { delete(it.infoHash) }
        // The cache folder counts as a normal folder, so nothing is copied to the public Downloads folder.
        folder = File(context.cacheDir, "torrent-test").apply {
            deleteRecursively()
            mkdirs()
        }
        seeder = TestSeeder(File(folder, "seeder").apply { mkdirs() })
    }

    @After
    fun tearDown() {
        hashes.forEach { delete(it) }
        Thread.sleep(300)
        seeder.close()
        folder.deleteRecursively()
    }

    // ---- Reading torrents ----

    @Test
    fun readsATorrentFile() {
        val torrent = seeder.share(name, mapOf("video.mp4" to 100 * KB, "notes/readme.txt" to 5 * KB))
        val file = File(folder, "test.torrent").apply { writeBytes(torrent.bytes) }
        val preview = runBlocking {
            TorrentEngineManager.parseTorrentSource(context, contentUri = Uri.fromFile(file)).getOrThrow()
        }
        assertEquals(torrent.hash, preview.infoHash)
        assertEquals(name, preview.name)
        assertEquals(105 * KB, preview.files.sumOf { it.sizeBytes })
        val files = preview.files.associateBy { it.name }
        assertEquals(setOf("video.mp4", "readme.txt"), files.keys)
        assertTrue(files.getValue("video.mp4").isMediaFile)
        assertFalse(files.getValue("readme.txt").isMediaFile)
        assertEquals("$name/notes/readme.txt", files.getValue("readme.txt").relativePath)
    }

    @Test
    fun badSourcesAreRefused() {
        val file = File(folder, "bad.torrent").apply { writeBytes(ByteArray(500) { 7 }) }
        val server = TestFileServer()
        val missing = server.add("missing.torrent", TestFile(size = 10, status = 404))
        runBlocking {
            assertTrue(TorrentEngineManager.parseTorrentSource(context, contentUri = Uri.fromFile(file)).isFailure)
            assertTrue(TorrentEngineManager.parseTorrentSource(context, magnetOrUrl = missing).isFailure)
            assertTrue(TorrentEngineManager.parseTorrentSource(context, magnetOrUrl = "hello").isFailure)
            assertTrue(TorrentEngineManager.parseTorrentSource(context, magnetOrUrl = "").isFailure)
        }
        server.close()
    }

    @Test
    fun magnetLinkGetsItsFileList() = withoutPublicTrackers {
        val torrent = seeder.share(name, mapOf("a.bin" to 200 * KB, "b.bin" to 40 * KB), isPrivate = false)
        val magnet = "magnet:?xt=urn:btih:${torrent.hash}&dn=$name&tr=${Uri.encode(seeder.trackerUrl)}"
        val preview = runBlocking { TorrentEngineManager.parseTorrentSource(context, magnetOrUrl = magnet).getOrThrow() }
        assertEquals(torrent.hash, preview.infoHash)
        assertEquals(setOf("a.bin", "b.bin"), preview.files.map { it.name }.toSet())
        hashes.add(torrent.hash)
        add(preview)
        assertComplete(torrent)
    }

    @Test
    fun magnetOfADeletedTorrentCanBeAddedAgain() = withoutPublicTrackers {
        val torrent = seeder.share(name, mapOf("a.bin" to 200 * KB, "b.bin" to 40 * KB), isPrivate = false)
        val magnet = "magnet:?xt=urn:btih:${torrent.hash}&dn=$name&tr=${Uri.encode(seeder.trackerUrl)}"
        hashes.add(torrent.hash)
        add(preview(torrent))
        assertComplete(torrent)
        delete(torrent.hash)
        waitUntil("saved file list deleted") { !File(TorrentEngineManager.metaDir(), "${torrent.hash}.torrent").exists() }

        val again = runBlocking { TorrentEngineManager.parseTorrentSource(context, magnetOrUrl = magnet).getOrThrow() }
        assertEquals(setOf("a.bin", "b.bin"), again.files.map { it.name }.toSet())
        add(again)
        assertComplete(torrent)
    }

    @Test
    fun magnetAddedDirectlyDownloads() = withoutPublicTrackers {
        val torrent = seeder.share(name, mapOf("a.bin" to 300 * KB), isPrivate = false)
        hashes.add(torrent.hash)
        TorrentEngineManager.addMagnetDirectly(
            magnetUri = "magnet:?xt=urn:btih:${torrent.hash}&dn=$name&tr=${Uri.encode(seeder.trackerUrl)}",
            saveDirectoryPath = File(folder, "saved").absolutePath,
            sequentialDownload = false,
            context = context,
            destinationTreeUri = null
        )
        waitUntil("added") { TorrentEngineManager.findTorrent(torrent.hash) != null }
        assertComplete(torrent)
        waitUntil("details saved") { saved(torrent.hash)?.pieceCount == torrent.info.numPieces() }
    }

    // ---- Downloading ----

    @Test
    fun downloadsEveryFile() {
        val torrent = add(mapOf("one.bin" to 700 * KB, "sub/two.bin" to 123_457L, "sub/deep/three.bin" to 1L))
        assertComplete(torrent)
        val saved = saved(torrent.hash)!!
        assertEquals(torrent.info.totalSize(), saved.totalSizeBytes)
        val task = task(torrent.hash)
        assertEquals(100, task.progressPercent)
        waitFor(torrent.hash, "full piece map") { it.pieceMap?.completionRatio == 1f }
        val size = 700 * KB + 123_457L + 1L
        // On mobile data seeding stops at once, which must not leave the last size, or the notification, out.
        waitFor(torrent.hash, "full size") { it.downloadedBytes == size }
        waitUntil("full size saved") { saved(torrent.hash)?.downloadedBytes == size }
        waitUntil("notified") { torrent.hash in TorrentEngineManager.completionNotifiedHashes }
        waitFor(torrent.hash, "files complete") { t -> t.files.size == 3 && t.files.all { it.progressPercent == 100 } }
        assertTrue(TorrentEngineManager.isPieceReady(torrent.hash, 0))
        assertTrue(seeder.announces.any { "event=completed" in it })
    }

    @Test
    fun onlyChosenFilesAreDownloaded() {
        val torrent = add(mapOf("a.bin" to 256 * KB, "b.bin" to 256 * KB, "c.bin" to 256 * KB), chosen = setOf("b.bin"))
        waitForEnd(torrent.hash)
        assertSame(torrent, "b.bin")
        assertFalse(isSame(torrent, "a.bin"))
        assertFalse(isSame(torrent, "c.bin"))
        assertEquals(256 * KB, task(torrent.hash).selectedSizeBytes)
        assertEquals(listOf("b.bin"), task(torrent.hash).files.filter { it.selected }.map { it.name })
    }

    @Test
    fun aFileCanBeChosenLater() {
        val torrent = add(mapOf("a.bin" to 256 * KB, "b.bin" to 256 * KB), chosen = setOf("a.bin"))
        waitForEnd(torrent.hash)
        TorrentEngineManager.updateFileSelection(torrent.hash, setOf(0, 1))
        waitUntil("choice saved") { saved(torrent.hash)?.selectedSizeBytes == 512 * KB }
        // A new start asks the tracker again; otherwise the client waits a minute before it reconnects.
        runBlocking { TorrentEngineManager.pauseTorrentSuspend(torrent.hash) }
        TorrentEngineManager.resumeTorrent(torrent.hash)
        waitUntil("second file") { isSame(torrent, "a.bin") && isSame(torrent, "b.bin") }
    }

    @Test
    fun filePriorityIsKept() {
        val torrent = add(mapOf("a.bin" to 128 * KB, "b.bin" to 128 * KB), start = false)
        val (a, b) = listOf("a.bin", "b.bin").map { name -> task(torrent.hash).files.first { it.name == name }.index }
        TorrentEngineManager.updateFilePriority(torrent.hash, a, TorrentFilePriority.HIGH)
        waitFor(torrent.hash, "high priority") { t -> t.files.any { it.index == a && it.priority == TorrentFilePriority.HIGH } }
        TorrentEngineManager.updateFilePriority(torrent.hash, b, TorrentFilePriority.SKIP)
        waitFor(torrent.hash, "skipped") { t -> t.files.any { it.index == b && !it.selected } }
        TorrentEngineManager.resumeTorrent(torrent.hash)
        waitForEnd(torrent.hash)
        assertSame(torrent, "a.bin")
        assertFalse(isSame(torrent, "b.bin"))
    }

    // ---- Pause, resume and delete ----

    @Test
    fun startsOnlyWhenAsked() {
        val torrent = add(mapOf("a.bin" to 300 * KB), start = false)
        Thread.sleep(1_500)
        assertEquals(TorrentStatusState.PAUSED, task(torrent.hash).status)
        assertFalse(isSame(torrent, "a.bin"))
        TorrentEngineManager.resumeTorrent(torrent.hash)
        assertComplete(torrent)
    }

    @Test
    fun pauseStopsAndResumeContinues() {
        seeder.limitUpload(400 * 1024)
        val torrent = add(mapOf("a.bin" to 3 * MB))
        waitFor(torrent.hash, "some progress") { it.downloadedBytes > 400 * KB }
        runBlocking { TorrentEngineManager.pauseTorrentSuspend(torrent.hash) }
        assertEquals(TorrentStatusState.PAUSED, task(torrent.hash).status)
        assertEquals("PAUSED", saved(torrent.hash)?.status)
        Thread.sleep(1_500)
        val before = task(torrent.hash).downloadedBytes
        Thread.sleep(2_000)
        assertEquals("Still downloading", before, task(torrent.hash).downloadedBytes)
        assertEquals(0L, task(torrent.hash).downloadSpeedBps)
        waitUntil("resume data") { saved(torrent.hash)?.resumeDataPath?.let { File(it).length() > 0L } == true }
        seeder.limitUpload(0)
        TorrentEngineManager.resumeTorrent(torrent.hash)
        waitFor(torrent.hash, "running") { it.status != TorrentStatusState.PAUSED }
        assertTrue("Started over", task(torrent.hash).downloadedBytes >= before)
        assertComplete(torrent)
    }

    @Test
    fun pauseAllAndResumeAll() {
        seeder.limitUpload(200 * 1024)
        val torrents = (1..2).map { add(mapOf("a.bin" to 1 * MB), torrentName = "$name-$it") }
        torrents.forEach { t -> waitFor(t.hash, "progress") { it.downloadedBytes > 0L } }
        assertTrue(TorrentEngineManager.hasAnyActiveTorrents())
        runBlocking { TorrentEngineManager.pauseAllActiveSuspend() }
        torrents.forEach { assertEquals(TorrentStatusState.PAUSED, task(it.hash).status) }
        assertFalse(TorrentEngineManager.hasActiveTorrentDownloads())
        seeder.limitUpload(0)
        TorrentEngineManager.resumeAllPaused()
        torrents.forEach { assertComplete(it) }
    }

    @Test
    fun deleteKeepsOrRemovesFiles() {
        val kept = add(mapOf("a.bin" to 200 * KB), torrentName = "$name-kept")
        val removed = add(mapOf("a.bin" to 200 * KB), torrentName = "$name-removed")
        assertComplete(kept)
        assertComplete(removed)
        TorrentEngineManager.deleteTorrents(listOf(kept.hash), deleteFilesFromDisk = false)
        TorrentEngineManager.deleteTorrents(listOf(removed.hash), deleteFilesFromDisk = true)
        assertNull(TorrentEngineManager.findTorrent(kept.hash))
        waitUntil("rows deleted") { saved(kept.hash) == null && saved(removed.hash) == null }
        waitUntil("files deleted") { !target(removed, "a.bin").exists() }
        val details = File(context.filesDir, "torrents_meta")
        waitUntil("details deleted") { !File(details, "${kept.hash}.torrent").exists() }
        assertSame(kept, "a.bin")
        // Adding it again must work, and find the files that are still there.
        add(preview(kept))
        assertComplete(kept)
    }

    @Test
    fun recheckFindsADamagedFile() {
        val torrent = add(mapOf("a.bin" to 1 * MB))
        assertComplete(torrent)
        TorrentEngineManager.pauseTorrent(torrent.hash)
        waitFor(torrent.hash, "paused") { it.status == TorrentStatusState.PAUSED }
        target(torrent, "a.bin").let { file ->
            val bytes = file.readBytes()
            for (i in 100_000 until 200_000) bytes[i] = 0
            file.writeBytes(bytes)
        }
        TorrentEngineManager.forceRecheck(torrent.hash)
        Thread.sleep(500)
        TorrentEngineManager.resumeTorrent(torrent.hash)
        waitUntil("repaired") { isSame(torrent, "a.bin") }
    }

    // ---- Settings of one torrent ----

    @Test
    fun speedLimitIsKept() {
        val torrent = add(mapOf("a.bin" to 1536 * KB), start = false)
        TorrentEngineManager.setTorrentSpeedLimits(torrent.hash, maxDownloadKbps = 256, maxUploadKbps = 64)
        waitUntil("limit saved") { saved(torrent.hash)?.let { it.maxDownloadKbps == 256 && it.maxUploadKbps == 64 } == true }
        waitFor(torrent.hash, "limit shown") { it.maxDownloadKbps == 256 && it.maxUploadKbps == 64 }
        val startedAt = System.nanoTime()
        TorrentEngineManager.resumeTorrent(torrent.hash)
        assertComplete(torrent)
        val seconds = (System.nanoTime() - startedAt) / 1e9
        assertTrue("1.5 MB at 256 KB/s took only $seconds s", seconds > 3.5)
    }

    @Test
    fun inOrderDownloadsStartAtTheBeginning() {
        seeder.limitUpload(400 * 1024)
        val torrent = add(mapOf("video.mp4" to 6 * MB), sequential = true, pieceSize = 256 * 1024)
        assertTrue(saved(torrent.hash)!!.sequentialDownload)
        waitUntil("first pieces") { (0..3).all { TorrentEngineManager.isPieceReady(torrent.hash, it) } }
        assertFalse("The middle came too early", (8..18).any { TorrentEngineManager.isPieceReady(torrent.hash, it) })
        TorrentEngineManager.setSequentialForTorrents(listOf(torrent.hash), false)
        waitFor(torrent.hash, "normal order") { !it.sequentialDownload }
        seeder.limitUpload(0)
        assertComplete(torrent)
    }

    @Test
    fun inOrderDownloadsKeepGoing() {
        // Small pieces: the first few arrive at once. Running out of them would look like a finished torrent,
        // and the client then leaves its seeds for a minute.
        assertComplete(add(mapOf("video.mp4" to 4 * MB), sequential = true))
    }

    @Test
    fun inOrderDownloadsGoOnWithTheNextVideo() {
        assertComplete(add(mapOf("one.mp4" to 3 * MB, "two.mp4" to 3 * MB, "three.mp4" to 2 * MB), sequential = true))
    }

    @Test
    fun inOrderDownloadsIncludeOtherBigFiles() {
        assertComplete(add(mapOf("video.mp4" to 3 * MB, "extras.zip" to 5 * MB, "readme.txt" to 4 * KB), sequential = true))
    }

    @Test
    fun trackersAndPeersAreListed() {
        seeder.limitUpload(200 * 1024)
        val torrent = add(mapOf("a.bin" to 2 * MB))
        waitUntil("a peer") { TorrentEngineManager.getPeersSnapshot(torrent.hash).isNotEmpty() }
        val peers = TorrentEngineManager.getPeersSnapshot(torrent.hash)
        assertTrue("$peers", peers.all { "127.0.0." in it.ip })
        waitUntil("tracker works") {
            TorrentEngineManager.getTrackersSnapshot(torrent.hash).any {
                it.url == seeder.trackerUrl && it.status == TorrentTrackerStatus.WORKING
            }
        }
        // A private torrent must never be given public trackers.
        assertEquals(1, TorrentEngineManager.getTrackersSnapshot(torrent.hash).size)
        assertEquals(1, TorrentEngineManager.addCustomTrackers(torrent.hash, "http://127.0.0.1:1/announce\nnot a tracker"))
        waitUntil("tracker added") { TorrentEngineManager.getTrackersSnapshot(torrent.hash).size == 2 }
        val before = seeder.announces.size
        TorrentEngineManager.forceReannounce(torrent.hash)
        waitUntil("asked the tracker again") { seeder.announces.size > before }
    }

    @Test
    fun priorityAndScheduleAreKept() {
        val torrent = add(mapOf("a.bin" to 200 * KB), start = false)
        TorrentEngineManager.setTorrentPriority(listOf(torrent.hash), TransferPriority.HIGH)
        waitFor(torrent.hash, "priority") { it.priority == TransferPriority.HIGH }
        waitUntil("priority saved") { saved(torrent.hash)?.priority == TransferPriority.HIGH.code }
        val time = System.currentTimeMillis() + 3_600_000L
        TorrentEngineManager.scheduleTorrentStart(torrent.hash, time, context)
        waitFor(torrent.hash, "scheduled") { it.scheduledStartTime == time && it.errorMessage != null }
        TorrentEngineManager.cancelTorrentSchedule(torrent.hash, context)
        waitFor(torrent.hash, "not scheduled") { it.scheduledStartTime == null && it.errorMessage == null }
        // A start time that has passed starts the torrent.
        TorrentEngineManager.scheduleTorrentStart(torrent.hash, time, context)
        waitFor(torrent.hash, "scheduled again") { it.scheduledStartTime == time && it.errorMessage != null }
        runBlocking { TorrentEngineManager.startScheduledTorrentSuspend(torrent.hash) }
        assertNull(task(torrent.hash).scheduledStartTime)
        assertComplete(torrent)
    }

    @Test
    fun pausedByTheScheduleContinuesAfterIt() {
        seeder.limitUpload(200 * 1024)
        val running = add(mapOf("a.bin" to 1 * MB), torrentName = "$name-running")
        val paused = add(mapOf("a.bin" to 200 * KB), start = false, torrentName = "$name-paused")
        waitFor(running.hash, "progress") { it.downloadedBytes > 0L }
        TorrentEngineManager.pauseDownloadingForSchedule()
        waitFor(running.hash, "paused") { it.status == TorrentStatusState.PAUSED }
        seeder.limitUpload(0)
        TorrentEngineManager.resumeAfterSchedule()
        assertComplete(running)
        assertEquals("Paused by the user", TorrentStatusState.PAUSED, task(paused.hash).status)
    }

    @Test
    fun changingSettingsDoesNotStopATorrent() {
        val before = UserPreferencesManager.torrentMaxUploadKbps.value
        seeder.limitUpload(400 * 1024)
        val torrent = add(mapOf("a.bin" to 1 * MB))
        waitFor(torrent.hash, "progress") { it.downloadedBytes > 0L }
        try {
            UserPreferencesManager.setTorrentMaxUploadKbps(100)
            TorrentEngineManager.applyEngineSettings()
            runBlocking { TorrentEngineManager.onNetworkOrPolicyChangedSuspend() }
            assertNull(TorrentEngineManager.engineError.value)
            seeder.limitUpload(0)
            assertComplete(torrent)
        } finally {
            UserPreferencesManager.setTorrentMaxUploadKbps(before)
            TorrentEngineManager.applyEngineSettings()
        }
    }

    // ---- App storage ----

    @Test
    fun torrentInAppStorageIsCopiedToDownloads() {
        val appFolder = File(context.getExternalFilesDir(null), "torrent-test")
        val torrent = add(mapOf("a.bin" to 200 * KB, "b.bin" to 50 * KB), saveIn = appFolder)
        waitFor(torrent.hash, "copied") { it.exportedToPublic }
        assertEquals(2, publicCopies())
        TorrentEngineManager.deleteTorrent(torrent.hash, deleteFilesFromDisk = true)
        waitUntil("copies deleted") { publicCopies() == 0 }
        waitUntil("files deleted") { !File(appFolder, "$name/a.bin").exists() }
        appFolder.deleteRecursively()
    }

    // ---- Helpers ----

    private fun delete(hash: String) {
        TorrentEngineManager.deleteTorrent(hash, deleteFilesFromDisk = true)
        waitUntil("$hash deleted") { saved(hash) == null }
    }

    private fun withoutPublicTrackers(block: () -> Unit) {
        val before = UserPreferencesManager.torrentAutoInjectPublicTrackers.value
        UserPreferencesManager.setTorrentAutoInjectPublicTrackers(false)
        try {
            block()
        } finally {
            UserPreferencesManager.setTorrentAutoInjectPublicTrackers(before)
        }
    }

    private fun publicCopies(): Int = context.contentResolver.query(
        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        arrayOf("_id"), "relative_path LIKE ?", arrayOf("%$name%"), null
    )?.use { it.count } ?: 0

    private fun preview(torrent: TestTorrent): TorrentMetadataPreview {
        val file = File(folder, "${torrent.hash}.torrent").apply { writeBytes(torrent.bytes) }
        return runBlocking { TorrentEngineManager.parseTorrentSource(context, contentUri = Uri.fromFile(file)).getOrThrow() }
    }

    private fun add(
        files: Map<String, Long>,
        chosen: Set<String>? = null,
        start: Boolean = true,
        sequential: Boolean = false,
        torrentName: String = name,
        saveIn: File = File(folder, "saved"),
        pieceSize: Int = 16 * 1024
    ): TestTorrent {
        val torrent = seeder.share(torrentName, files, pieceSize = pieceSize)
        hashes.add(torrent.hash)
        add(preview(torrent), chosen, start, sequential, saveIn)
        return torrent
    }

    private fun add(
        preview: TorrentMetadataPreview,
        chosen: Set<String>? = null,
        start: Boolean = true,
        sequential: Boolean = false,
        saveIn: File = File(folder, "saved")
    ) {
        TorrentEngineManager.addTorrent(
            preview = preview,
            selectedFileIndices = chosen?.let { names -> preview.files.filter { it.name in names }.map { it.index }.toSet() },
            saveDirectoryPath = saveIn.absolutePath,
            sequentialDownload = sequential,
            startImmediately = start,
            context = context
        )
        waitUntil("added") { TorrentEngineManager.findTorrent(preview.infoHash) != null }
    }

    private fun task(hash: String): TorrentTask =
        TorrentEngineManager.findTorrent(hash) ?: throw AssertionError("Torrent $hash is gone")

    private fun saved(hash: String): TorrentTaskEntity? =
        runBlocking { AppDatabase.getInstance(context).torrentDao().getTorrentByHash(hash) }

    private fun waitFor(hash: String, what: String, condition: (TorrentTask) -> Boolean) =
        waitUntil(what) { condition(task(hash)) }

    private fun waitUntil(what: String, timeoutMs: Long = 20_000, condition: () -> Boolean) {
        val end = System.nanoTime() + timeoutMs * 1_000_000L
        while (!condition()) {
            if (System.nanoTime() > end) {
                val tasks = TorrentEngineManager.torrents.value.filter { it.infoHash in hashes }
                    .map { "${it.status} ${it.downloadedBytes}/${it.selectedSizeBytes} ${it.errorMessage}" }
                throw AssertionError("Never reached: $what $tasks")
            }
            Thread.sleep(50)
        }
    }

    private fun waitForEnd(hash: String) = waitFor(hash, "finished") {
        if (it.status == TorrentStatusState.ERROR) throw AssertionError(it.errorMessage)
        it.status == TorrentStatusState.COMPLETED || it.status == TorrentStatusState.SEEDING
    }

    private fun assertComplete(torrent: TestTorrent) {
        waitForEnd(torrent.hash)
        torrent.folder.walkTopDown().filter { it.isFile }.forEach { assertSame(torrent, it.relativeTo(torrent.folder).path) }
    }

    private fun target(torrent: TestTorrent, path: String) = File(folder, "saved/${torrent.folder.name}/$path")

    private fun isSame(torrent: TestTorrent, path: String): Boolean {
        val file = target(torrent, path)
        return file.exists() && file.readBytes().contentEquals(File(torrent.folder, path).readBytes())
    }

    private fun assertSame(torrent: TestTorrent, path: String) {
        // The last blocks can still be on their way to the disk.
        runCatching { waitUntil(path, 5_000) { isSame(torrent, path) } }
        assertArrayEquals(path, File(torrent.folder, path).readBytes(), target(torrent, path).readBytes())
    }
}
