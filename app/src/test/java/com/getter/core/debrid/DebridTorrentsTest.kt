package com.getter.core.debrid

import com.getter.core.UserPreferencesManager
import com.getter.torrent.magnetOf
import com.getter.torrent.trackersIn
import java.net.URLDecoder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DebridTorrentsTest {
    private val hash = "0123456789abcdef0123456789abcdef01234567"
    private val magnet = "magnet:?xt=urn:btih:${hash.uppercase()}&dn=Show"
    private val asked = ArrayList<String>()
    private val answers = HashMap<String, DebridAnswer>()
    private val http = DebridHttp { method, url, key, form ->
        assertEquals("secret", key)
        assertFalse("The key must not be in the address", "secret" in url)
        val path = url.removePrefix(DebridService.REAL_DEBRID.api).removePrefix(DebridService.ALL_DEBRID.api)
        asked.add("$method $path" + form?.let { " " + URLDecoder.decode(it, "UTF-8") }.orEmpty())
        answers["$method $path"] ?: DebridAnswer(404, """{"error":"unknown_ressource","error_code":7}""")
    }
    private val realDebrid = DebridTorrents.of(DebridService.REAL_DEBRID, http)
    private val allDebrid = DebridTorrents.of(DebridService.ALL_DEBRID, http)

    @Before
    fun setKeys() {
        UserPreferencesManager.setRealDebridApiKey("secret")
        UserPreferencesManager.setAllDebridApiKey("secret")
    }

    @After
    fun clearKeys() {
        UserPreferencesManager.setRealDebridApiKey("")
        UserPreferencesManager.setAllDebridApiKey("")
    }

    private fun answer(request: String, text: String, code: Int = 200) {
        answers[request] = DebridAnswer(code, text)
    }

    private fun failure(block: suspend () -> Unit): String = assertThrows(DebridFailure::class.java) { runBlocking { block() } }.message.orEmpty()

    @Test
    fun realDebridFilesArePickedBeforeItLoads() = runBlocking {
        answer("GET /torrents?limit=1000&page=1", "", 204)
        answer("POST /torrents/addMagnet", """{"id":"A1","uri":"x"}""", 201)
        assertEquals(DebridTorrentId("A1", isNew = true), realDebrid.add(magnet))
        answer(
            "GET /torrents/info/A1",
            """{"original_filename":"Show","filename":"Show","status":"waiting_files_selection","links":[],
               "files":[{"id":1,"path":"/S1/one.mkv","bytes":10,"selected":0},{"id":2,"path":"/S1/two.mkv","bytes":20,"selected":0}]}"""
        )
        val torrent = realDebrid.look("A1") as DebridTorrent.NeedsFiles
        assertEquals(listOf("one.mkv", "two.mkv"), torrent.files.map { it.name })
        assertEquals("S1", torrent.files[0].folder)
        answer("POST /torrents/selectFiles/A1", "", 204)
        realDebrid.pick("A1", setOf(2, 1))
        assertEquals("POST /torrents/selectFiles/A1 files=1,2", asked.last())
    }

    @Test
    fun realDebridLinksBelongToThePickedFiles() = runBlocking {
        answer(
            "GET /torrents/info/A1",
            """{"filename":"Show","status":"downloaded","links":["https://real-debrid.com/d/AAA"],
               "files":[{"id":1,"path":"/one.mkv","bytes":10,"selected":0},{"id":2,"path":"/two.mkv","bytes":20,"selected":1}]}"""
        )
        val ready = realDebrid.look("A1") as DebridTorrent.Ready
        assertEquals(listOf(DebridFile(2, "two.mkv", 20, "https://real-debrid.com/d/AAA")), ready.files)
    }

    @Test
    fun filesPackedIntoArchivesHaveNoKnownSize() = runBlocking {
        answer(
            "GET /torrents/info/A1",
            """{"filename":"Show","status":"downloaded","links":["https://real-debrid.com/d/AAA"],
               "files":[{"id":1,"path":"/one.mkv","bytes":10,"selected":1},{"id":2,"path":"/two.mkv","bytes":20,"selected":1}]}"""
        )
        assertEquals(listOf(DebridFile(1, "Show", -1, "https://real-debrid.com/d/AAA")), (realDebrid.look("A1") as DebridTorrent.Ready).files)
    }

    @Test
    fun goesOnWithATorrentThatIsBeingLoaded() = runBlocking {
        answer(
            "GET /torrents?limit=1000&page=1",
            """[{"id":"old","hash":"$hash","status":"dead","added":"2026-01-01"},{"id":"now","hash":"$hash","status":"downloading","added":"2026-02-01"},
                {"id":"other","hash":"ffff","status":"downloading","added":"2026-03-01"}]"""
        )
        assertEquals(DebridTorrentId("now", isNew = false), realDebrid.add(magnet))
        assertFalse(asked.any { "addMagnet" in it })
    }

    @Test
    fun addsATorrentAgainWhenOnlyAPartOfItWasLoaded() = runBlocking {
        answer("GET /torrents?limit=1000&page=1", """[{"id":"part","hash":"$hash","status":"downloaded","added":"2026-01-01"}]""")
        answer("GET /torrents/info/part", """{"status":"downloaded","files":[{"id":1,"path":"/a","bytes":1,"selected":1},{"id":2,"path":"/b","bytes":1,"selected":0}]}""")
        answer("POST /torrents/addMagnet", """{"id":"new"}""", 201)
        assertEquals("new", realDebrid.add(magnet).id)
        answer("GET /torrents/info/part", """{"status":"downloaded","files":[{"id":1,"path":"/a","bytes":1,"selected":1}]}""")
        assertEquals("part", realDebrid.add(magnet).id)
    }

    @Test
    fun realDebridStates() = runBlocking {
        fun status(name: String) = answer("GET /torrents/info/A1", """{"filename":"Show","status":"$name","progress":40}""")
        status("magnet_conversion")
        assertNull((realDebrid.look("A1") as DebridTorrent.Loading).percent)
        status("queued")
        assertEquals(0, (realDebrid.look("A1") as DebridTorrent.Loading).percent)
        status("downloading")
        assertEquals(40, (realDebrid.look("A1") as DebridTorrent.Loading).percent)
        status("dead")
        assertTrue("nobody shares" in failure { realDebrid.look("A1") })
    }

    @Test
    fun saysWhyAServiceRefuses() {
        answer("GET /torrents?limit=1000&page=1", """{"error":"bad_token","error_code":8}""", 401)
        assertEquals("Real-Debrid doesn't accept your key. Check it in Settings.", failure { realDebrid.add(magnet) })
        answer("GET /torrents?limit=1000&page=1", "[]")
        answer("POST /torrents/addMagnet", """{"error":"infringing_file","error_code":35}""", 451)
        assertEquals("Real-Debrid blocks this torrent.", failure { realDebrid.add(magnet) })
        answer("POST /v4/magnet/upload", """{"status":"error","error":{"code":"AUTH_BAD_APIKEY","message":"The auth apikey is invalid"}}""")
        assertEquals("AllDebrid doesn't accept your key. Check it in Settings.", failure { allDebrid.add(magnet) })
        answer("POST /v4/magnet/upload", """{"status":"success","data":{"magnets":[{"magnet":"x","error":{"code":"MAGNET_MUST_BE_PREMIUM","message":"no"}}]}}""")
        assertEquals("AllDebrid only loads torrents for paid accounts.", failure { allDebrid.add(magnet) })
    }

    @Test
    fun aBusyServiceIsNotARefusal() {
        answer("GET /torrents/info/A1", "<html>Bad gateway</html>", 502)
        assertThrows(DebridBusy::class.java) { runBlocking { realDebrid.look("A1") } }
        answer("GET /torrents/info/A1", """{"error":"too_many_requests","error_code":34}""", 429)
        assertThrows(DebridBusy::class.java) { runBlocking { realDebrid.look("A1") } }
    }

    @Test
    fun allDebridListsFilesInFolders() = runBlocking {
        answer("POST /v4/magnet/upload", """{"status":"success","data":{"magnets":[{"id":77,"ready":true,"name":"Show"}]}}""")
        assertEquals("77", allDebrid.add(magnet).id)
        answer("POST /v4.1/magnet/status", """{"status":"success","data":{"magnets":[{"id":77,"filename":"Show","statusCode":4,"size":30}]}}""")
        answer(
            "POST /v4/magnet/files",
            """{"status":"success","data":{"magnets":[{"id":"77","files":[
               {"n":"Show","e":[{"n":"one.mkv","s":10,"l":"https://alldebrid.com/f/a"},{"n":"Extra","e":[{"n":"two.srt","s":20,"l":"https://alldebrid.com/f/b"}]}]}]}]}}"""
        )
        val files = (allDebrid.look("77") as DebridTorrent.Ready).files
        assertEquals(listOf("Show/one.mkv", "Show/Extra/two.srt"), files.map { it.path })
        assertEquals(listOf("https://alldebrid.com/f/a", "https://alldebrid.com/f/b"), files.map { it.link })
        assertEquals(listOf(1, 2), files.map { it.id })
    }

    @Test
    fun allDebridStartsAFailedTorrentAgain() = runBlocking {
        answer("POST /v4/magnet/upload", """{"status":"success","data":{"magnets":[{"id":77,"ready":false}]}}""")
        // The answer for a single torrent can come without a list around it.
        answer("POST /v4.1/magnet/status", """{"status":"success","data":{"magnets":{"id":77,"statusCode":7}}}""")
        answer("POST /v4/magnet/restart", """{"status":"success","data":{"message":"ok"}}""")
        allDebrid.add(magnet)
        assertEquals("POST /v4/magnet/restart id=77", asked.last())
        answer("POST /v4.1/magnet/status", """{"status":"success","data":{"magnets":{"id":77,"statusCode":1,"size":200,"downloaded":50}}}""")
        assertEquals(25, (allDebrid.look("77") as DebridTorrent.Loading).percent)
    }

    @Test
    fun readsTheHashTheServicesUse() {
        assertEquals(hash, magnetHash(magnet))
        assertEquals(hash, magnetHash("magnet:?xt=urn:btmh:1220${"ab".repeat(32)}&xt=urn:btih:$hash"))
        assertNull(magnetHash("magnet:?xt=urn:btmh:1220${"ab".repeat(32)}"))
    }

    @Test
    fun makesAMagnetLinkOfATorrentFile() {
        val file = "d8:announce18:udp://one.test:80/13:announce-listll18:udp://one.test:80/el21:https://two.test/a?b=el" +
            "e7:comment19:https://not.a/track4:infod4:name1:aee"
        val trackers = trackersIn(file.toByteArray())
        assertEquals("udp://one.test:80/", trackers.first())
        assertEquals(2, trackers.size)
        assertEquals(
            "magnet:?xt=urn:btih:$hash&dn=My%20Show%26&tr=udp%3A%2F%2Fone.test%3A80%2F",
            magnetOf(hash, "My Show&", trackers.take(1))
        )
    }

    @Test
    fun looksThroughAllPagesOfALongList() = runBlocking {
        val first = (1..1000).joinToString(",", "[", "]") { """{"id":"o$it","hash":"ffff","status":"downloaded","added":"2026-03-01"}""" }
        answer("GET /torrents?limit=1000&page=1", first)
        answer("GET /torrents?limit=1000&page=2", """[{"id":"mine","hash":"$hash","status":"downloading","added":"2026-01-01"}]""")
        assertEquals(DebridTorrentId("mine", isNew = false), realDebrid.add(magnet))
        // A full last page is followed by an empty answer.
        answer("GET /torrents?limit=1000&page=2", "", 204)
        answer("POST /torrents/addMagnet", """{"id":"new"}""", 201)
        assertEquals("new", realDebrid.add(magnet).id)
        // A server that doesn't know pages is not asked again and again.
        answer("GET /torrents?limit=1000&page=2", first)
        asked.clear()
        realDebrid.add(magnet)
        assertEquals(2, asked.count { "/torrents?" in it })
    }

    @Test
    fun allDebridFilesWithoutALinkAreCounted() = runBlocking {
        answer("POST /v4.1/magnet/status", """{"status":"success","data":{"magnets":[{"id":77,"filename":"Show","statusCode":4,"size":30}]}}""")
        answer(
            "POST /v4/magnet/files",
            """{"status":"success","data":{"magnets":[{"id":"77","files":[{"n":"one.mkv","s":10},{"n":"empty.txt","s":0},
               {"n":"two.mkv","s":20,"l":"https://alldebrid.com/f/b"}]}]}}"""
        )
        val ready = allDebrid.look("77") as DebridTorrent.Ready
        assertEquals(listOf("two.mkv"), ready.files.map { it.name })
        assertEquals(1, ready.missing)
    }

    @Test
    fun allDebridAnswerWithoutAnIdIsNoTorrent() {
        answer("POST /v4/magnet/upload", """{"status":"success","data":{"magnets":[{"ready":false}]}}""")
        assertTrue("couldn't load" in failure { allDebrid.add(magnet) })
    }
}
