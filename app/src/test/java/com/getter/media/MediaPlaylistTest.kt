package com.getter.media

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaPlaylistTest {
    private fun ref(id: String, title: String, duration: Double = 60.0, ieKey: String = "Youtube") = JSONObject().apply {
        put("_type", "url")
        put("ie_key", ieKey)
        put("id", id)
        put("url", "https://www.youtube.com/watch?v=$id")
        put("title", title)
        put("duration", duration)
    }

    private fun playlist(vararg entries: JSONObject, count: Int = entries.size) = JSONObject().apply {
        put("_type", "playlist")
        put("title", "My list")
        put("uploader", "Someone")
        put("webpage_url", "https://www.youtube.com/playlist?list=PL1")
        put("playlist_count", count)
        put("entries", JSONArray().apply { entries.forEach { put(it) } })
    }

    @Test
    fun recognisesPlaylistLinks() {
        assertTrue(MediaPlaylists.hasPlaylistHint("https://www.youtube.com/watch?v=abc&list=PL123"))
        assertTrue(MediaPlaylists.hasPlaylistHint("https://www.youtube.com/playlist?list=PL123"))
        assertFalse(MediaPlaylists.hasPlaylistHint("https://www.youtube.com/watch?v=abc"))
        assertFalse(MediaPlaylists.hasPlaylistHint("https://www.youtube.com/watch?v=abc&list="))
        assertFalse(MediaPlaylists.hasPlaylistHint("https://example.com/video?playlist=1"))
        assertFalse(MediaPlaylists.hasPlaylistHint("not a link"))
    }

    @Test
    fun readsAFlatPlaylist() {
        val json = playlist(ref("a", "First", 61.0), ref("b", "Second", 30.0))
        val list = MediaPlaylists.parse(json, "https://www.youtube.com/playlist?list=PL1")
        assertNotNull(list)
        list!!
        assertEquals("My list", list.title)
        assertEquals("Someone", list.uploader)
        assertEquals(2, list.downloadable.size)
        assertEquals("https://www.youtube.com/watch?v=a", list.entries[0].url)
        assertEquals(1, list.entries[0].index)
        assertEquals(2, list.entries[1].index)
        assertEquals(91.0, MediaPlaylists.totalDurationSec(list.videos), 0.001)
        assertFalse(list.truncated)
    }

    @Test
    fun privateAndDeletedVideosAreListedButNotPickable() {
        val json = playlist(ref("a", "Fine"), ref("b", "[Private video]"), ref("c", "[Deleted video]"))
        val list = MediaPlaylists.parse(json, "https://x")!!
        assertEquals(3, list.videos.size)
        assertEquals(listOf("https://www.youtube.com/watch?v=a"), list.downloadable.map { it.url })
    }

    @Test
    fun duplicatesAreDroppedAndIdOnlyEntriesGetALink() {
        val idOnly = JSONObject().apply {
            put("_type", "url"); put("ie_key", "Youtube"); put("id", "z"); put("title", "Id only")
        }
        val unknown = JSONObject().apply { put("_type", "url"); put("ie_key", "Other"); put("id", "q") }
        val json = playlist(ref("a", "A"), ref("a", "A again"), idOnly, unknown)
        val list = MediaPlaylists.parse(json, "https://x")!!
        assertEquals(listOf("https://www.youtube.com/watch?v=a", "https://www.youtube.com/watch?v=z"), list.entries.map { it.url })
    }

    @Test
    fun channelTabsOpenAsListsInstead() {
        val tab = JSONObject().apply {
            put("_type", "url"); put("ie_key", "YoutubeTab"); put("url", "https://www.youtube.com/@x/videos"); put("title", "Videos")
        }
        val list = MediaPlaylists.parse(playlist(tab), "https://www.youtube.com/@x")!!
        assertTrue(list.entries.single().isPlaylist)
        assertTrue(list.downloadable.isEmpty())
    }

    @Test
    fun longerPlaylistsAreMarkedAsCut() {
        val list = MediaPlaylists.parse(playlist(ref("a", "A"), count = 900), "https://x")!!
        assertTrue(list.truncated)
    }

    @Test
    fun laterPagesKeepTheirPlaylistPositions() {
        val page = playlist(ref("x", "X"), ref("y", "Y"), count = 800).apply {
            put("requested_entries", JSONArray().put(501).put(502))
        }
        val list = MediaPlaylists.parse(page, "https://x", start = 501)!!
        assertEquals(listOf(501, 502), list.entries.map { it.index })
        assertEquals(800, list.totalCount)
        assertEquals(503, list.nextStart)
        // Without the reported positions, numbering follows the requested start.
        val bare = MediaPlaylists.parse(playlist(ref("x", "X"), count = 800), "https://x", start = 501)!!
        assertEquals(501, bare.entries.single().index)
    }

    @Test
    fun lastPageHasNothingMore() {
        val list = MediaPlaylists.parse(playlist(ref("a", "A"), ref("b", "B"), count = 2), "https://x")!!
        assertFalse(list.truncated)
        assertNull(list.nextStart)
        val cut = MediaPlaylists.parse(playlist(ref("a", "A"), count = 3), "https://x")!!
        assertEquals(2, cut.nextStart)
    }

    @Test
    fun pagesAreJoinedWithoutRepeats() {
        val first = MediaPlaylists.parse(playlist(ref("a", "A"), ref("b", "B"), count = 6), "https://x")!!
        val second = MediaPlaylists.parse(
            playlist(ref("b", "B"), ref("c", "C"), count = 6).apply { put("requested_entries", JSONArray().put(3).put(4)) },
            "https://x", start = 3
        )!!
        val joined = MediaPlaylists.append(first, second)
        assertEquals(listOf("a", "b", "c").map { "https://www.youtube.com/watch?v=$it" }, joined.entries.map { it.url })
        assertEquals(5, joined.nextStart)
        // A page that brings nothing new ends the listing instead of asking for it again.
        assertNull(MediaPlaylists.append(joined, second).nextStart)
    }

    @Test
    fun onlyListedEntriesMakeAPlaylist() {
        assertTrue(MediaPlaylists.hasUnresolvedEntries(playlist(ref("a", "A"))))
        val full = JSONObject().apply {
            put("title", "Clip"); put("url", "https://cdn.example/clip.mp4"); put("ext", "mp4"); put("protocol", "https")
        }
        val page = JSONObject().apply {
            put("_type", "playlist"); put("entries", JSONArray().put(full))
        }
        assertFalse(MediaPlaylists.hasUnresolvedEntries(page))
        assertFalse(MediaPlaylists.hasUnresolvedEntries(full))
        assertNull(MediaPlaylists.parse(full, "https://x"))
    }

    @Test
    fun listedEntriesAreNotTurnedIntoFakeVideos() {
        assertTrue(MediaExtractor.parseYtdlpInfo(playlist(ref("a", "A"), ref("b", "B")), "https://x").isEmpty())
    }

    @Test
    fun formatRules() {
        val mp4 = MediaPlaylists.selectorFor(720, audioOnly = false, container = "mp4")
        assertTrue(mp4, mp4.startsWith("bv*[aspect_ratio<1][width<=720][vcodec^=avc1]+ba[ext=m4a]/"))
        assertTrue(mp4, mp4.endsWith(
            "/bv*[height<=720][vcodec^=avc1]+ba[ext=m4a]/b[height<=720][ext=mp4]/bv*[height<=720]+ba/b[height<=720]/wv*+ba/w"
        ))
        assertEquals("bv*+ba/b", MediaPlaylists.selectorFor(0, audioOnly = false, container = "mkv"))
        assertEquals("bv*[aspect_ratio<1][width<=480]+ba/b[aspect_ratio<1][width<=480]/bv*[height<=480]+ba/b[height<=480]/wv*+ba/w", MediaPlaylists.selectorFor(480, audioOnly = false, container = "mkv"))
        assertEquals("ba[ext=m4a]/ba/b", MediaPlaylists.selectorFor(0, audioOnly = true, container = "m4a"))
        assertEquals("ba/b", MediaPlaylists.selectorFor(1080, audioOnly = true, container = "mp3"))
    }

    @Test
    fun fileNamesAreNumberedInOrder() {
        val e = MediaPlaylistEntry("https://x/3", "Song", 3, 0.0, null, isPlaylist = false, available = true)
        assertEquals("03 - Song", MediaPlaylists.fileTitle(e, numbered = true, highestIndex = 12))
        assertEquals("003 - Song", MediaPlaylists.fileTitle(e, numbered = true, highestIndex = 120))
        assertEquals("Song", MediaPlaylists.fileTitle(e, numbered = false, highestIndex = 12))
        assertEquals("03 - Video 3", MediaPlaylists.fileTitle(e.copy(title = ""), numbered = true, highestIndex = 9))
    }

    @Test
    fun aVideoHasANameBeforeItsTitleIsKnown() {
        assertEquals("youtube.com abc123", MediaPlaylists.placeholderTitle("https://www.youtube.com/watch?v=abc123&t=5"))
        assertEquals("vimeo.com 76979871", MediaPlaylists.placeholderTitle("https://vimeo.com/76979871/"))
        assertEquals("Video", MediaPlaylists.placeholderTitle("not a link"))
    }

    @Test
    fun onlyLinksToAWholePlaylistAreTakenForOne() {
        assertTrue(MediaPlaylists.isPlaylistOnly("https://www.youtube.com/playlist?list=PL1"))
        assertFalse(MediaPlaylists.isPlaylistOnly("https://www.youtube.com/watch?v=a&list=PL1"))
        assertFalse(MediaPlaylists.isPlaylistOnly("https://www.youtube.com/watch?v=a"))
        assertTrue(MediaPlaylists.isPlaylistOnly("https://soundcloud.com/someone/sets/my-set"))
        assertTrue(MediaPlaylists.isPlaylistOnly("https://vimeo.com/showcase/123"))
        assertTrue(MediaPlaylists.isPlaylistOnly("https://www.dailymotion.com/playlist/x1"))
        assertFalse(MediaPlaylists.isPlaylistOnly("https://vimeo.com/showcase/123/video/456"))
        assertFalse(MediaPlaylists.isPlaylistOnly("https://soundcloud.com/someone/sets"))
        assertFalse(MediaPlaylists.isPlaylistOnly("https://soundcloud.com/someone/a-song"))
    }

    @Test
    fun theVideosOfAChannelAreReadFromTheirOwnPage() {
        fun page(url: String) = if (MediaPlaylists.isPlaylistOnly(url)) MediaPlaylists.listingUrl(url) else null
        assertEquals("https://www.youtube.com/@name/videos", page("https://m.youtube.com/@name?si=1"))
        assertEquals("https://www.youtube.com/channel/UC1/videos", page("https://www.youtube.com/channel/UC1/"))
        assertEquals("https://www.youtube.com/@name/shorts", page("https://www.youtube.com/@name/shorts"))
        assertNull(page("https://www.youtube.com/shorts/abc"))
        assertNull(page("https://example.com/@name"))
    }

    @Test
    fun oneChoiceForSeveralVideos() {
        val video = MediaPlaylistOptions.of(720, audioOnly = false, videoContainer = "mkv", audioFormat = AudioOutputFormat.MP3)
        assertEquals(720 to "mkv", video.maxHeight to video.container)
        val audio = MediaPlaylistOptions.of(720, audioOnly = true, videoContainer = "mkv", audioFormat = AudioOutputFormat.MP3)
        assertEquals(0 to "mp3", audio.maxHeight to audio.container)
    }

    @Test
    fun folderNamesAreSafe() {
        fun named(t: String) = MediaPlaylists.folderName(MediaPlaylist(t, "https://x", null, emptyList(), false))
        assertEquals("Best of 2026 Live", named("Best of: 2026 / Live"))
        assertEquals("Playlist", named(" ... "))
        assertEquals(80, named("x".repeat(200)).length)
    }
}
