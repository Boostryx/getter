package com.getter.media

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FoundVideosTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val now = 1_798_900_000_000L
    private val hour = 3_600_000L
    private fun inHours(hours: Int) = (now + hours * hour) / 1000

    @Test
    fun `all links to one video are the same`() {
        val video = FoundVideos.keyOf("https://www.youtube.com/watch?v=aqz-KE-bpKQ")
        for (link in listOf("https://youtu.be/aqz-KE-bpKQ?si=abc", "https://m.youtube.com/watch?v=aqz-KE-bpKQ&pp=x&t=12s", "http://youtube.com/shorts/aqz-KE-bpKQ",
            "https://www.youtube.com/watch?list=PL123&v=aqz-KE-bpKQ#x", "https://www.youtube-nocookie.com/embed/aqz-KE-bpKQ")) {
            assertEquals(link, video, FoundVideos.keyOf(link))
        }
        assertNotEquals(video, FoundVideos.keyOf("https://music.youtube.com/watch?v=aqz-KE-bpKQ"))
        assertNotEquals(video, FoundVideos.keyOf("https://youtu.be/aqz-KE-bpKR"))
        val page = FoundVideos.keyOf("https://vimeo.com/76979871")
        assertEquals(page, FoundVideos.keyOf("https://www.vimeo.com/76979871/?utm_source=x&fbclid=1#top"))
        assertNotEquals(FoundVideos.keyOf("https://a.com/v?id=1"), FoundVideos.keyOf("https://a.com/v?id=2"))
        assertNotEquals(FoundVideos.keyOf("https://a.com/#/film/1"), FoundVideos.keyOf("https://a.com/#/film/2"))
        // Paths of other sites can differ in nothing but their capital letters.
        assertNotEquals(FoundVideos.keyOf("https://a.com/Ab"), FoundVideos.keyOf("https://a.com/ab"))
    }

    @Test
    fun `a list is something else than its video, and so is each part of it`() {
        val link = "https://www.youtube.com/watch?v=aqz-KE-bpKQ&list=PL123"
        assertEquals(4, listOf(FoundVideos.keyOf(link), FoundVideos.keyOf(link, true), FoundVideos.keyOf(link, true, 101),
            FoundVideos.keyOf("https://www.youtube.com/playlist?list=PL124", true)).toSet().size)
    }

    @Test
    fun `finds out when an address stops working`() {
        val end = inHours(6)
        for (url in listOf("https://r1.googlevideo.com/videoplayback?expire=$end&ei=x&ip=1.2.3.4", "https://x.com/expire/$end/a.m3u8", "https://x.com/a.mp4?token=exp=$end~acl=/*~hmac=ab",
            "https://x.com/a.mp4?Expires=$end&Signature=abc", "https://x.com/a.mp4?validto=${end}000&x=1", "https://x.com/a.mp4?t=1798800000&e=$end")) {
            assertEquals(url, end * 1000, FoundVideos.expiryOf(url, now))
        }
        assertEquals(now + hour, FoundVideos.expiryOf("https://s3.amazonaws.com/a.mp4?X-Amz-Date=20270102T101112Z&X-Amz-Expires=3600", now))
        for (url in listOf("https://x.com/a.mp4", "https://x.com/1798800000/a.mp4", "https://x.com/v/1234567890.mp4", "https://x.com/a1798910000b.mp4")) {
            assertNull(url, FoundVideos.expiryOf(url, now))
        }
    }

    @Test
    fun `an answer is kept until its first address runs out, and live streams never`() {
        fun json(vararg urls: String, more: String = "") =
            JSONObject("""{"id":"x"$more,"formats":[${urls.joinToString { """{"url":"$it"}""" }}]}""")
        assertEquals(now + 3 * hour, FoundVideos.validUntil(json("https://a.com/1?expire=${inHours(6)}", "https://a.com/2?expire=${inHours(4)}"), now))
        assertEquals(now + 6 * hour, FoundVideos.validUntil(json("https://a.com/1?expire=${inHours(48)}"), now))
        assertEquals(now + hour / 2, FoundVideos.validUntil(json("https://a.com/1.mp4"), now))
        assertNull(FoundVideos.validUntil(json("https://a.com/1.m3u8", more = ""","is_live":true"""), now))
        assertNull(FoundVideos.validUntil(json("https://a.com/1.m3u8", more = ""","live_status":"post_live""""), now))
        assertNull(FoundVideos.validUntil(JSONObject("""{"entries":[{"formats":[]},{"is_live":true}]}"""), now))
    }

    @Test
    fun `answers survive a restart, but not their time, a sign-in or new video tools`() {
        val files = File(folder.root, "found")
        fun store() = FoundVideos { files }
        store().put("a", "{\"title\":\"Für dich\"}", now + hour, setOf("SID"), "2027.01", "wifi", now)
        val again = store()
        val answer = again.get("a", emptySet(), null, now + 1)
        assertEquals("{\"title\":\"Für dich\"}", answer?.text())
        assertNull("the network is not known after a restart", answer?.network)
        assertNotNull(again.get("a", setOf("SID"), "2027.01", now + 1))
        assertNull(again.get("b", emptySet(), null, now + 1))
        assertNull(store().get("a", setOf("SID", "LOGIN_INFO"), "2027.01", now + 1))
        assertTrue("it is gone for good", files.list().orEmpty().isEmpty())
        store().put("a", "{}", now + hour, emptySet(), "2027.01", "wifi", now)
        assertNull(store().get("a", emptySet(), "2027.02", now + 1))
        store().put("a", "{}", now + hour, emptySet(), "2027.01", "wifi", now)
        assertNull(store().get("a", emptySet(), "2027.01", now + hour + 1))
    }

    @Test
    fun `nothing is written without a folder, and everything can be cleared`() {
        val files = File(folder.root, "found")
        val private = FoundVideos { null }
        private.put("a", "{}", now + hour, emptySet(), null, "wifi", now)
        assertNotNull(private.get("a", emptySet(), null, now))
        assertEquals(false, files.exists())
        val store = FoundVideos { files }
        repeat(70) { store.put("$it", "{}", now + hour, emptySet(), null, "wifi", now) }
        assertEquals(60, files.list().orEmpty().size)
        File(files, files.list()!!.first()).writeText("damaged")
        store.clear(files)
        assertNull(store.get("69", emptySet(), null, now))
        assertEquals(false, files.exists())
    }

    @Test
    fun `only cookies of a sign-in count`() {
        assertEquals(setOf("LOGIN_INFO", "__Secure-1PSID"), FoundVideos.signInsIn("YSC=1; VISITOR_INFO1_LIVE=2; GPS=1; LOGIN_INFO=a=b; __Secure-1PSID=x"))
        assertEquals(emptySet<String>(), FoundVideos.signInsIn(null))
    }

    @Test
    fun `read streams are kept on the same network, without live ones`() {
        val item = MediaItem("t", "https://a.com", null, 10.0, listOf(MediaFormat(id = "1", url = "https://a.com/1.m3u8", mode = null)), "hls")
        ReadStreams.put("k", item, "wifi", now)
        assertEquals(item, ReadStreams.get("k", "wifi", now + 60_000))
        assertNull(ReadStreams.get("k", "mobile", now + 60_000))
        assertNull(ReadStreams.get("k", "wifi", now + 11 * 60_000))
        ReadStreams.put("live", item.copy(isLive = true), "wifi", now)
        assertNull(ReadStreams.get("live", "wifi", now))
        ReadStreams.clear()
        assertNull(ReadStreams.get("k", "wifi", now))
    }
}
