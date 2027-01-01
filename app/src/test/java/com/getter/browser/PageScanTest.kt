package com.getter.browser

import com.getter.media.SniffedMedia
import com.getter.media.SongTags
import com.getter.media.StreamKind
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageScanTest {
    private val site = "https://a.example"

    private fun item(path: String, title: String = "", kind: String = "link") = PageScan.itemOf("$site/$path", title, kind)

    private fun loaded(path: String, kind: StreamKind = StreamKind.PROGRESSIVE, mime: String? = null, title: String = "A page") =
        SniffedMedia("$site/$path", kind, "$site/", title, mapOf("Referer" to "$site/player"), mime, durationSec = 65.0)

    @Test
    fun everythingGetsItsType() {
        val types = mapOf(
            "film.mp4" to GrabType.VIDEO, "song.mp3?key=1" to GrabType.MUSIC, "book.pdf" to GrabType.DOCUMENT, "all.zip" to GrabType.ARCHIVE,
            "app.apk" to GrabType.PROGRAM, "photo.jpg" to GrabType.PICTURE, "about" to GrabType.LINK, "page.html" to GrabType.LINK, "team/hls.js" to GrabType.LINK,
            "@someone@social.example.de" to GrabType.LINK, "film.srt" to GrabType.FILE, "feed.xml" to GrabType.LINK, "all.7z" to GrabType.ARCHIVE
        )
        for ((path, type) in types) assertEquals(path, type, item(path)?.type)
        assertEquals(GrabType.PICTURE, item("image?id=3", kind = "image")?.type)
        assertEquals(GrabType.MUSIC, item("stream/3", kind = "audio")?.type)
        assertEquals(GrabType.FILE, item("get?id=3", kind = "file")?.type)
        assertTrue(item("live.m3u8")!!.isStream)
    }

    @Test
    fun piecesOfStreamsAreLeftOut() {
        assertNull(item("seg-3.ts", kind = "text"))
        assertNull(item("chunk-1.m4s", kind = "text"))
        assertNull(item("api/next", kind = "text"))
        assertEquals(GrabType.MUSIC, item("track.m4a", kind = "text")?.type)
        assertNull(PageScan.itemOf("blob:$site/1", "", "video"))
    }

    @Test
    fun readsTheAnswerOfThePage() {
        val list = JSONArray().put(JSONObject().put("u", "$site/a.mp3").put("t", "My \"song\"").put("k", "link").put("d", 12.5)).put(JSONObject().put("u", "javascript:1"))
        val items = PageScan.parse(JSONObject.quote(list.toString()))
        assertEquals(listOf("MP3"), items.map { it.extension })
        assertEquals(12.5, items.single().durationSec, 0.0)
        assertEquals(emptyList<GrabbedItem>(), PageScan.parse("null"))
        assertEquals(emptyList<GrabbedItem>(), PageScan.parse(null))
    }

    @Test
    fun whatWasPlayedAndWhatIsOnThePageIsOneList() {
        val scanned = listOfNotNull(item("about", "About us"), item("one.mp3?key=new", "First song"), item("two.mp3", "Second song"), item("film.m3u8"))
        val items = PageScan.merge(scanned, listOf(loaded("one.mp3?key=old"), loaded("play/9", mime = "audio/mpeg"), loaded("film.m3u8", StreamKind.HLS)))
        assertEquals("the newest first", listOf("A page", "First song", "About us", "Second song"), items.map { it.title })
        assertEquals(65.0, items[1].durationSec, 0.0)
        assertEquals(GrabType.MUSIC, items[0].type)
    }

    @Test
    fun sortsTheList() {
        val items = listOfNotNull(item("about", "Zoo"), item("b.zip"), item("a.mp4"), item("c.mp4"))
        fun order(by: GrabOrder) = PageScan.sorted(items, by, mapOf("$site/b.zip" to 5L, items[3].key to 9L)).map { it.title }
        assertEquals(listOf("Zoo", "b.zip", "a.mp4", "c.mp4"), order(GrabOrder.PAGE))
        assertEquals(listOf("a.mp4", "c.mp4", "b.zip", "Zoo"), order(GrabOrder.TYPE))
        assertEquals(listOf("a.mp4", "b.zip", "c.mp4", "Zoo"), order(GrabOrder.NAME))
        assertEquals(listOf("c.mp4", "b.zip", "a.mp4", "Zoo"), order(GrabOrder.SIZE))
    }

    @Test
    fun theServerKnowsTheType() {
        val item = PageScan.merge(emptyList(), listOf(loaded("play/9", mime = "audio/*"))).single()
        assertEquals("MP3", PageScan.withType(item, "audio/mpeg; charset=x").extension)
        assertEquals(GrabType.VIDEO, PageScan.withType(item, "video/webm").type)
        assertEquals(item, PageScan.withType(item, "text/html"))
    }

    @Test
    fun theNameFromThePlayerIsUsed() {
        val song = loaded("x/a81f.mp3").copy(song = SongTags("A song", "Someone"))
        val item = PageScan.merge(listOfNotNull(item("x/a81f.mp3", "Play")), listOf(song)).single()
        assertEquals("Someone - A song", item.title)
        assertTrue(item.isNamed)
    }

    @Test
    fun aSongWithSeveralAddressesIsShownOnce() {
        val list = listOfNotNull(
            item("track/1/stream", "Someone - One", "sound"), item("files/1.mp3", "Someone - One", "data"),
            item("track/2/stream", "Someone - Two", "sound"), item("about", "Someone - One")
        )
        assertEquals(listOf("$site/files/1.mp3", "$site/track/2/stream", "$site/about"), PageScan.merge(list, emptyList()).map { it.url })
    }

    @Test
    fun guessedAddressesThatLeadNowhereAreDropped() {
        val guess = item("files/1.mp3", kind = "text")!!
        assertTrue(PageScan.isGone(guess, 404, null))
        assertTrue(PageScan.isGone(guess, 200, "text/html; charset=utf-8"))
        assertTrue("an article", PageScan.isGone(guess, 206, "text/markdown"))
        assertTrue(!PageScan.isGone(guess, 206, "audio/mpeg"))
        assertTrue("a real link stays", !PageScan.isGone(item("files/1.mp3")!!, 404, null))
    }

    @Test
    fun wordsOnButtonsAreNoNames() {
        for (label in listOf("02:14", "1:00.000", "Download MP3", "download 1 file", "Login to download", "Share url:", "Click here to download", "4.5 MB")) {
            assertEquals(label, "a song.mp3", item("a%20song.mp3", label)?.title)
        }
        for (name in listOf("Play Dead", "Download Festival 2019", "Here Comes the Sun", "99 Problems")) assertEquals(name, item("a.mp3", name)?.title)
        assertEquals("Download", item("about", "Download")?.title)
        val same = PageScan.merge(listOfNotNull(item("a.mp3", "Herunterladen"), item("b.mp3", "Herunterladen"), item("c.mp3", "Herunterladen"), item("d.mp3", "Lied"), item("e.mp3", "Lied")), emptyList())
        assertEquals(listOf("a.mp3", "b.mp3", "c.mp3", "Lied", "Lied"), same.map { it.title })
    }

    @Test
    fun aPageInsteadOfAFileIsALink() {
        assertEquals(GrabType.LINK, PageScan.withType(item("song.flac", "Song")!!, "text/html; charset=utf-8").type)
        assertEquals(GrabType.MUSIC, PageScan.withType(item("song.flac", "Song")!!, "audio/flac").type)
    }

    @Test
    fun whatPlaysIsAtTheTop() {
        val items = PageScan.merge(listOfNotNull(item("ad.mp4"), item("a.zip")), listOf(loaded("play/9", mime = "audio/mpeg")))
        assertEquals(listOf("A page", "ad.mp4", "a.zip"), PageScan.sorted(items.reversed(), GrabOrder.TYPE, emptyMap()).map { it.title })
    }

    @Test
    fun theQualitiesOfAVideoGetTheTitleOfThePage() {
        val files = listOfNotNull(item("x7k/m2-res_480p.mp4", kind = "text"), item("x7k/m2-vp9-res_1280p.mp4", "video player", "video"), item("ads/summer-sale.mp4"))
        assertEquals(listOf("A forest", "A forest", "summer-sale.mp4"), PageScan.merge(files, emptyList(), pageTitle = "A forest").map { it.title })
        val others = files + listOfNotNull(item("b2f/a81fc2d09b.mp4"))
        assertEquals("m2-res_480p.mp4", PageScan.merge(others, emptyList(), pageTitle = "A list").first().title)
    }

    @Test
    fun theAddressOftenSaysTheQuality() {
        assertEquals("392p", PageScan.qualityIn("$site/x7k/m2-res_392p.mp4?m=1080p"))
        assertNull(PageScan.qualityIn("$site/a1234.mp4"))
    }

    @Test
    fun aStreamWithTheNameOfAFileIsOnlyAStream() {
        val stream = PageScan.itemOf("$site/v/film.mp4", "Film", "video")!!.copy(isStream = true)
        assertEquals(listOf(true), PageScan.merge(listOfNotNull(item("v/film.mp4")), emptyList(), listOf(stream)).map { it.isStream })
    }

    @Test
    fun theTappedPlayerIsFound() {
        fun stream(path: String, seconds: Double) = item(path, kind = "video")!!.copy(isStream = true, durationSec = seconds)
        val items = listOf(stream("a.m3u8", 30.0), stream("b.m3u8", 95.2), item("c.mp4")!!, item("about")!!)
        assertEquals("$site/c.mp4", PageScan.tapped(items, TappedMedia("$site/c.mp4?key=2", 95.0))?.url)
        assertEquals("$site/b.m3u8", PageScan.tapped(items, TappedMedia("", 95.0))?.url)
        assertNull("several could be it", PageScan.tapped(items, TappedMedia("", 400.0)))
        assertEquals("only one plays", "$site/a.m3u8", PageScan.tapped(items.filterIndexed { i, _ -> i != 1 }, TappedMedia("", 0.0))?.url)
    }
}
