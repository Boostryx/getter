package com.getter.media

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SongTagsTest {
    private fun tags(json: String) = SongTags.from(JSONObject(json))
    private fun video(title: String, channel: String, music: Boolean = true) =
        tags(JSONObject().put("title", title).put("channel", channel).put("categories", org.json.JSONArray(listOf(if (music) "Music" else "People"))).toString())
            .let { it.artist to it.title }

    @Test
    fun `a song's own details are used`() {
        val song = tags(
            """{"title":"Never Gonna Give You Up","track":"Never Gonna Give You Up","artists":["Rick Astley","B","B"],"album":"Whenever You Need Somebody",
            "release_year":1987,"upload_date":"20210721","channel":"Rick Astley - Topic","categories":["Music"],"thumbnail":"https://i.example/a.webp","track_number":null}"""
        )
        assertEquals(
            SongTags("Never Gonna Give You Up", "Rick Astley, B", "Whenever You Need Somebody", null, "1987", 0, "https://i.example/a.webp"), song
        )
        assertEquals(song, SongTags.fromJson(JSONObject(song.toJson().toString())))
        assertEquals("2012", tags("""{"title":"x","upload_date":"20121011","album":"NA"}""").year)
    }

    @Test
    fun `artist and song are found in the title of a music video`() {
        assertEquals("Rick Astley" to "Never Gonna Give You Up", video("Rick Astley - Never Gonna Give You Up (Official Video) (4K Remaster)", "Rick Astley"))
        assertEquals("Peso Pluma, Anitta" to "BELLAKEO", video("BELLAKEO (Video Oficial) - Peso Pluma, Anitta", "Peso Pluma"))
        assertEquals("Arcángel" to "FN8", video("Arcángel - FN8 ( Video Lyric )", "Arcangel"))
        assertEquals("Alan Walker" to "Fade [NCS Release]", video("Alan Walker - Fade [NCS Release]", "NoCopyrightSounds"))
        assertEquals("Queen" to "Song (Live) (feat. X)", video("Queen – Song (Live) (feat. X) [Official HD Audio]", "QueenVEVO"))
        assertEquals("Queen" to "Re-Make", video("Re-Make", "Queen - Topic"))
        assertEquals("Queen" to "(Official Video)", video("(Official Video)", "Queen"))
    }

    @Test
    fun `only a whole name tells the artist`() {
        assertEquals("Linkin Park" to "In The End", video("Linkin Park - In The End", "The"))
        assertEquals("Foals" to "Museum", video("Foals - Museum", "Muse"))
        assertEquals("Muse" to "Uprising", video("Uprising - Muse (Live)", "Muse").let { it.first?.removeSuffix(" (Live)") to it.second })
        assertEquals("Earth, Wind & Fire" to "September", video("September - Earth, Wind & Fire", "Earth, Wind & Fire"))
        assertEquals("Me" to "One x Two", video("One x Two", "Me"))
    }

    @Test
    fun `titles that aren't music keep their dash`() {
        assertEquals("Talks" to "Episode 5 - Space (Video)", video("Episode 5 - Space (Video)", "Talks", music = false))
        assertEquals("Talks" to "Space", video("Talks - Space", "Talks", music = false))
    }

    @Test
    fun `a page that isn't known gives no number and no date`() {
        val song = tags("""{"title":"Demo (1)","upload_date":"20261231","extractor_key":"HTML5MediaEmbed"}""")
        assertEquals(SongTags("Demo"), song)
    }

    @Test
    fun `details from the list fill what the video doesn't say`() {
        val song = SongTags(title = "One", artist = "A").orElse(SongTags(title = "x", album = "Album", track = 3))
        assertEquals(SongTags("One", "A", "Album", track = 3), song)
    }

    @Test
    fun `an album is told from other lists`() {
        fun list(title: String, url: String) = MediaPlaylists.albumOf(MediaPlaylist(title, url, null, emptyList(), false))?.album
        assertEquals("Discovery", list("Album - Discovery", "https://www.youtube.com/playlist?list=OLAK5uy_x"))
        assertEquals("Blue", list("Blue", "https://a.bandcamp.com/album/blue"))
        assertNull(list("Popular Music Videos", "https://music.youtube.com/playlist?list=PLx"))
    }

    @Test
    fun `playlists take the best sound unless another type is picked`() {
        fun selector(format: AudioOutputFormat) = MediaPlaylistOptions.of(0, true, "mp4", format).let { it.container to MediaPlaylists.selectorFor(0, true, it.container) }
        assertEquals("opus" to "ba/b", selector(AudioOutputFormat.ORIGINAL))
        assertEquals("m4a" to "ba[ext=m4a]/ba/b", selector(AudioOutputFormat.M4A))
        assertEquals("mp3" to "ba/b", selector(AudioOutputFormat.MP3))
    }

    @Test
    fun `the quality is the size over the length`() {
        assertEquals("Opus · 129 kbps", SongFiles.qualityLabel("audio/opus", 3_434_000, 213.0))
        assertEquals("AAC", SongFiles.qualityLabel("audio/mp4a-latm", 1000, 0.0))
        assertNull(SongFiles.qualityLabel("audio/strange", 1000, 10.0))
    }

    @Test
    fun `details go where each type keeps them`() {
        val song = SongTags("T;=1", "A", track = 2)
        val picture = File("/w/p")
        val m4a = SongFiles.arguments(File("/w/s.m4a"), "m4a", song, picture)
        assertTrue(m4a.containsAll(listOf("attached_pic", "title=T;=1", "artist=A", "track=2", "+faststart")))
        assertFalse(m4a.any { it.startsWith("album=") })
        assertTrue("-id3v2_version" in SongFiles.arguments(File("/w/s.mp3"), "mp3", song, null))
        assertTrue("attached_pic" !in SongFiles.arguments(File("/w/s.opus"), "opus", song, picture))
        assertEquals("-metadata:s:a:0", SongFiles.arguments(File("/w/s.opus"), "opus", song, null).let { it[it.indexOf("artist=A") - 1] })
        val opus = SongFiles.arguments(File("/w/s.opus"), "opus", song, picture)
        assertTrue("what the file already says stays", "0:s:a:0" in opus && "1:g" in opus)
        assertTrue("0:a:0" in SongFiles.arguments(File("/w/s.opus"), "opus", song, null))
    }

    @Test
    fun `details and quality stay with the download`() {
        val ref = MediaSourceRef("https://music.youtube.com/watch?v=x", "251", 0, true, song = SongTags("T", "A", track = 4), quality = "Opus · 129 kbps")
        assertEquals(ref, MediaSourceRef.decode(ref.encode()))
    }
}
