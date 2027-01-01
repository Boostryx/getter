package com.getter.core

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.getter.core.debrid.DebridFile
import com.getter.core.debrid.DebridService
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real downloads through the engine, with a server inside the test in the place of the debrid services. */
@RunWith(AndroidJUnit4::class)
class DebridDownloadTest {
    private val rd = DebridService.REAL_DEBRID
    private val ad = DebridService.ALL_DEBRID
    private val magnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=getter-test"
    private lateinit var context: Context
    private lateinit var server: TestFileServer
    private lateinit var apis: Pair<String, String>
    private lateinit var keys: Pair<String, String>
    private val before = HashSet<String>()

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        DownloadManagerCore.init(context)
        runBlocking { DownloadManagerCore.awaitTaskListLoaded() }
        before.addAll(DownloadManagerCore.activeDownloads.value.map { it.id })
        server = TestFileServer()
        apis = rd.api to ad.api
        keys = UserPreferencesManager.realDebridApiKey.value to UserPreferencesManager.allDebridApiKey.value
        val root = server.add("x", TestFile(size = 1)).removeSuffix("/x")
        rd.api = "$root/rd"
        ad.api = "$root/ad"
        UserPreferencesManager.setRealDebridApiKey("made-up")
        UserPreferencesManager.setAllDebridApiKey("made-up")
    }

    @After
    fun tearDown() {
        runBlocking { mine().forEach { DownloadManagerCore.deleteDownloadSuspend(it.id, deleteFileFromDisk = true) } }
        UserPreferencesManager.setRealDebridApiKey(keys.first)
        UserPreferencesManager.setAllDebridApiKey(keys.second)
        rd.api = apis.first
        ad.api = apis.second
        server.close()
    }

    @Test
    fun aCardGoesOnWithTheTorrentWhoseFilesWerePicked() {
        val one = TestFile(size = 6_700, seed = 1)
        val two = TestFile(size = 7_900, seed = 2)
        val first = linkTo("one.bin", one)
        val second = linkTo("two.bin", two)
        val loading = json("rd/torrents/info/A", """{"filename":"getter-test","status":"downloading","progress":10}""")
        json("rd/torrents/info/B", torrent("two.bin", 7_900, second))
        unlocks("rd", one, "one.bin", 6_700)
        DownloadManagerCore.enqueueDebridTorrent(context, rd, "A", magnet, "getter-test")
        await("the service to be asked") { loading.requests.isNotEmpty() }
        json("rd/torrents/info/A", torrent("one.bin", 6_700, first))
        assertSaved(awaitFile(), one)
        assertEquals(1, mine().size)
    }

    @Test
    fun aTorrentThatIsGoneIsNotReplacedByAnother() {
        json("rd/torrents", """[{"id":"B","hash":"0123456789abcdef0123456789abcdef01234567","status":"downloaded","added":"2026-01-01"}]""")
        DownloadManagerCore.enqueueDebridTorrent(context, rd, "A", magnet, "getter-test")
        val card = await("the card to fail") { mine().singleOrNull { it.status == DownloadStatus.FAILED } }
        assertTrue(card.errorMessage.orEmpty(), "no longer has this torrent" in card.errorMessage.orEmpty())
        // Opening the link again takes the place of the failed card.
        json("rd/torrents/info/C", """{"filename":"getter-test","status":"downloading","progress":10}""")
        DownloadManagerCore.enqueueDebridTorrent(context, rd, "C", magnet, "getter-test")
        await("only the new card") { mine().singleOrNull { it.extractorSourceUrl == "C" && it.status == DownloadStatus.DOWNLOADING } }
    }

    @Test
    fun aFileOfTheWrongSizeIsNotComplete() {
        for ((service, path) in listOf(rd to "rd", ad to "ad")) {
            val short = TestFile(size = 73)
            unlocks(path, short, "film.bin", 10_000)
            DownloadManagerCore.enqueueDebridFiles(context, service, magnet, "getter-test", listOf(DebridFile(1, "film.bin", 10_000, linkTo("film.bin", short))))
            val card = await("the download to fail") { mine().firstOrNull { it.downloadMode == service.fileMode && it.status == DownloadStatus.FAILED } }
            assertTrue(card.errorMessage.orEmpty(), "wrong size" in card.errorMessage.orEmpty())
        }
    }

    @Test
    fun aPackedTorrentHasTheSizeItWasUnlockedWith() {
        val pack = TestFile(size = 5_000, seed = 3)
        unlocks("rd", pack, "getter-test.rar", 5_000)
        DownloadManagerCore.enqueueDebridFiles(context, rd, magnet, "getter-test", listOf(DebridFile(1, "getter-test", -1L, linkTo("pack", pack))))
        assertSaved(awaitFile(), pack)
    }

    @Test
    fun theLinkOfTheServiceGoesToNoOtherServer() {
        for ((service, path) in listOf(rd to "rd", ad to "ad")) {
            val file = TestFile(size = 9_000, seed = 4)
            val target = server.add("$path-target.bin", file).replace("127.0.0.1", "localhost")
            val redirect = TestFile(size = 0, status = 302, headers = mapOf("Location" to target))
            unlocks(path, redirect, "film.bin", 9_000)
            DownloadManagerCore.enqueueDebridFiles(context, service, magnet, "getter-test", listOf(DebridFile(1, "film.bin", 9_000, "https://service.test/d/SECRET")))
            await("the file") { mine().firstOrNull { it.downloadMode == service.fileMode && it.status == DownloadStatus.COMPLETED } }
            val requests = redirect.requests + file.requests
            assertTrue(requests.size >= 2)
            for (request in requests) {
                assertNull(request.headers["referer"])
                assertTrue(request.headers.values.none { "SECRET" in it || "made-up" in it })
            }
        }
    }

    @Test
    fun anAddressThatRanOutIsAskedForAgain() {
        val old = TestFile(size = 8_000, status = 403)
        val fresh = TestFile(size = 8_000, seed = 5)
        val asked = unlocks("rd", old, "film.bin", 8_000)
        val good = server.add("fresh.bin", fresh)
        asked.beforeAnswer = { if (it == 1) json("rd/unrestrict/link", """{"download":"$good","filename":"film.bin","filesize":8000}""") }
        DownloadManagerCore.enqueueDebridFiles(context, rd, magnet, "getter-test", listOf(DebridFile(1, "film.bin", 8_000, "https://service.test/d/A")))
        assertSaved(awaitFile(), fresh)
    }

    @Test
    fun twoTorrentsWithoutTheOldHashHaveTheirOwnCards() {
        json("ad/v4.1/magnet/status", """{"status":"success","data":{"magnets":{"id":1,"filename":"x","statusCode":1,"size":100,"downloaded":1}}}""")
        fun newHash(digit: String) = "magnet:?xt=urn:btmh:1220" + digit.repeat(64)
        DownloadManagerCore.enqueueDebridTorrent(context, ad, "1", newHash("a"), "one")
        DownloadManagerCore.enqueueDebridTorrent(context, ad, "2", newHash("b"), "two")
        DownloadManagerCore.enqueueDebridTorrent(context, ad, "2", newHash("b"), "two")
        await("two cards") { mine().takeIf { cards -> cards.size == 2 && cards.all { it.status == DownloadStatus.DOWNLOADING } } }
        assertEquals(setOf("1", "2"), mine().map { it.extractorSourceUrl }.toSet())
    }

    @Test
    fun saysWhichFilesAreMissingAndGetsThemLater() {
        val one = TestFile(size = 4_000, seed = 6)
        val files = { extra: String ->
            """{"status":"success","data":{"magnets":[{"id":"7","files":[{"n":"one.bin","s":4000,"l":"https://service.test/f/1"},{"n":"two.bin","s":4000$extra}]}]}}"""
        }
        json("ad/v4.1/magnet/status", """{"status":"success","data":{"magnets":{"id":7,"filename":"getter-test","statusCode":4,"size":8000}}}""")
        json("ad/v4/magnet/files", files(""))
        unlocks("ad", one, "one.bin", 4_000)
        DownloadManagerCore.enqueueDebridTorrent(context, ad, "7", magnet, "getter-test")
        val card = await("the card to say so", 40) { mine().firstOrNull { it.downloadMode == ad.waitMode && it.status == DownloadStatus.FAILED } }
        assertTrue(card.errorMessage.orEmpty(), "gives no link for: 1" in card.errorMessage.orEmpty())
        await("the first file") { mine().singleOrNull { it.downloadMode == ad.fileMode && it.status == DownloadStatus.COMPLETED } }
        json("ad/v4/magnet/files", files(""","l":"https://service.test/f/2""""))
        DownloadManagerCore.resumeDownload(card.id)
        await("only the other file to be added") { mine().takeIf { all -> all.size == 2 && all.all { it.downloadMode == ad.fileMode && it.status == DownloadStatus.COMPLETED } } }
    }

    private fun json(path: String, text: String) = TestFile(size = 0, text = text, ranges = false, contentType = "application/json").also { server.add(path, it) }

    private fun torrent(name: String, size: Int, link: String) =
        """{"filename":"getter-test","status":"downloaded","links":["$link"],"files":[{"id":1,"path":"/$name","bytes":$size,"selected":1}]}"""

    private fun linkTo(name: String, file: TestFile): String {
        server.add("files/$name", file)
        return "https://service.test/d/$name"
    }

    /** The service [path] hands out [file] for every link, and says it has [size] bytes. */
    private fun unlocks(path: String, file: TestFile, name: String, size: Int): TestFile {
        val address = server.add("direct/$path/$name", file)
        return if (path == "rd") {
            json("rd/unrestrict/link", """{"download":"$address","filename":"$name","filesize":$size}""")
        } else {
            json("ad/v4/link/unlock", """{"status":"success","data":{"link":"$address","filename":"$name","filesize":$size}}""")
        }
    }

    private fun mine() = DownloadManagerCore.activeDownloads.value.filter { it.id !in before }

    private fun awaitFile() = await("the file") { mine().singleOrNull { it.status == DownloadStatus.COMPLETED } }

    private fun assertSaved(task: DownloadTask, file: TestFile) {
        assertEquals(file.size, task.totalBytes)
        val saved = File(task.destinationPath).readBytes()
        assertTrue("other content", saved.contentEquals(ByteArray(file.size.toInt()) { testByte(file.seed, it.toLong()) }))
    }

    private fun <T : Any> await(what: String, seconds: Int = 25, check: () -> T?): T = runBlocking {
        withTimeoutOrNull(seconds * 1000L) {
            var found = check()
            while (found == null || found == false) {
                delay(100)
                found = check()
            }
            found
        } ?: throw AssertionError("Waited for $what: " + mine().map { "${it.title} ${it.status} ${it.errorMessage}" })
    }
}
