package com.getter.media

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaCoreTest {

    @Test
    fun qualitiesWithTheSameIdAreListedOnce() {
        fun format(id: String, height: Int, url: String) = MediaFormat(id = id, url = url, mode = null, height = height, ext = "mp4")
        val sorted = MediaExtractor.sortFormats(listOf(format("a", 480, "u1"), format("b", 1080, "u2"), format("a", 480, "u3")))
        assertEquals(listOf("b", "a"), sorted.map { it.id })
    }

    @Test
    fun theFileTypeOnlyComesFromAnAddressThatEndsInOne() {
        assertEquals("webm", MediaExtractor.extensionOf("https://example.com/clip.WEBM?x=1", "video/mp4"))
        assertEquals("mp4", MediaExtractor.extensionOf("https://example.com/video.php?id=1", "video/mp4"))
        assertEquals("mp3", MediaExtractor.extensionOf("https://example.com/listen.aspx", "audio/mpeg"))
        assertEquals("mp4", MediaExtractor.extensionOf("https://example.com/v1.2", null))
        fun sound(type: String) = MediaExtractor.extensionOf("https://example.com/listen?id=1", type)
        assertEquals(listOf("aac", "ogg", "m4a", "flac", "wav", "opus"),
            listOf("audio/aac", "application/ogg", "audio/x-m4a", "audio/flac", "audio/x-wav", "audio/webm").map(::sound))
    }

    @Test
    fun videoToolsAreCheckedOnceADay() {
        val hour = 60L * 60 * 1000
        val now = 1_800_000_000_000L
        assertTrue(MediaRuntime.isAutoUpdateDue(0L, now))
        assertFalse(MediaRuntime.isAutoUpdateDue(now - 23 * hour, now))
        assertTrue(MediaRuntime.isAutoUpdateDue(now - 24 * hour, now))
        assertTrue("the clock was ahead then", MediaRuntime.isAutoUpdateDue(now + hour, now))
    }

    @Test
    fun masterPlaylistGivesEveryQualityWithItsAudio() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="audio/en.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Deutsch",LANGUAGE="de",DEFAULT=NO,URI="audio/de.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,AVERAGE-BANDWIDTH=4500000,RESOLUTION=1920x1080,FRAME-RATE=29.970,CODECS="avc1.640028,mp4a.40.2",AUDIO="aud"
            1080/index.m3u8?token=a,b
            #EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2",AUDIO="aud"
            https://cdn.example.com/720/index.m3u8
        """.trimIndent()
        assertTrue(HlsParser.isPlaylist(text))
        assertTrue(HlsParser.isMaster(text))
        val m = HlsParser.parseMaster(text, "https://site.example/v/master.m3u8")
        assertEquals(2, m.variants.size)
        val hd = m.variants[0]
        assertEquals(1080, hd.height)
        assertEquals(1920, hd.width)
        assertEquals(4_500_000L, hd.averageBandwidth)
        assertEquals("avc1.640028,mp4a.40.2", hd.codecs)
        assertEquals("https://site.example/v/1080/index.m3u8?token=a,b", hd.uri)
        assertEquals("https://cdn.example.com/720/index.m3u8", m.variants[1].uri)
        val audio = m.audioFor(hd)
        assertNotNull(audio)
        assertEquals("English", audio!!.name)
        assertEquals("https://site.example/v/audio/en.m3u8", audio.uri)
    }

    @Test
    fun mediaPlaylistKeysRangesMapsAndEnd() {
        val text = """
            #EXTM3U
            #EXT-X-VERSION:7
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:100
            #EXT-X-PLAYLIST-TYPE:VOD
            #EXT-X-MAP:URI="init.mp4",BYTERANGE="720@0"
            #EXT-X-KEY:METHOD=AES-128,URI="key.bin",IV=0x0000000000000000000000000000ABCD
            #EXTINF:6.0,
            #EXT-X-BYTERANGE:1000@720
            media.mp4
            #EXTINF:6.0,
            #EXT-X-BYTERANGE:2000
            media.mp4
            #EXT-X-KEY:METHOD=NONE
            #EXT-X-DISCONTINUITY
            #EXTINF:4.5,
            ../other/seg3.m4s
            #EXT-X-ENDLIST
        """.trimIndent()
        val p = HlsParser.parseMedia(text, "https://h.example/a/b/prog.m3u8")
        assertEquals(3, p.segments.size)
        assertTrue(p.isEnded)
        assertFalse(p.isLive)
        assertTrue(p.isFragmentedMp4)
        assertFalse(p.hasDrm)
        assertEquals(16.5, p.durationSec, 0.001)
        val s0 = p.segments[0]
        assertEquals(HlsByteRange(720, 1000), s0.byteRange)
        assertEquals("bytes=720-1719", s0.byteRange!!.header)
        assertEquals(100L, s0.sequence)
        assertEquals("https://h.example/a/b/key.bin", s0.key!!.uri)
        assertTrue(s0.key!!.isAes128)
        assertEquals(0xCD.toByte(), s0.key!!.iv!![15])
        assertEquals(HlsInit("https://h.example/a/b/init.mp4", HlsByteRange(0, 720)), s0.init)
        assertEquals(HlsByteRange(1720, 2000), p.segments[1].byteRange)
        assertNull(p.segments[2].key)
        assertEquals(1, p.segments[2].discontinuity)
        assertEquals("https://h.example/a/other/seg3.m4s", p.segments[2].uri)
    }

    @Test
    fun drmAndLiveAreRecognized() {
        val drm = HlsParser.parseMedia(
            "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://x\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n#EXTINF:6,\na.ts\n#EXT-X-ENDLIST",
            "https://x.example/p.m3u8"
        )
        assertTrue(drm.hasDrm)
        val live = HlsParser.parseMedia("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\na.ts\n", "https://x.example/p.m3u8")
        assertTrue(live.isLive)
    }

    @Test
    fun sequenceIvIsBigEndian() {
        val iv = HlsParser.sequenceIv(0x0102L)
        val expected = ByteArray(16).also { it[14] = 1; it[15] = 2 }
        assertArrayEquals(expected, iv)
    }

    private fun tsPackets(count: Int): ByteArray {
        val out = ByteArray(188 * count)
        for (i in 0 until count) {
            out[i * 188] = 0x47
            out[i * 188 + 1] = 0x40
            for (j in 4 until 188) out[i * 188 + j] = ((i + j) % 200 + 1).toByte()
        }
        return out
    }

    private val pngHeader: ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0, 0x1F, 0x15, 0xC4.toByte(), 0x89.toByte(),
        0x47, 0x11, 0x22, 0, 0, 0, 0, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte()
    )

    @Test
    fun pngDisguisedTsSegmentIsCutAtTheFirstPacket() {
        val ts = tsPackets(10)
        val data = pngHeader + ts
        assertTrue(SegmentRepair.hasImageSignature(data, data.size))
        assertEquals(pngHeader.size, SegmentRepair.mediaStartOffset(data))
    }

    @Test
    fun cleanTsSegmentIsLeftAlone() {
        assertEquals(0, SegmentRepair.mediaStartOffset(tsPackets(5)))
    }

    @Test
    fun jpegDisguisedFmp4SegmentIsCutAtItsFirstBox() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0x10, 0x4A, 0x46, 0x49, 0x46, 0, 1, 1, 0, 0, 1)
        val moof = byteArrayOf(0, 0, 0, 24, 'm'.code.toByte(), 'o'.code.toByte(), 'o'.code.toByte(), 'f'.code.toByte()) + ByteArray(16)
        val mdat = byteArrayOf(0, 0, 0, 16, 'm'.code.toByte(), 'd'.code.toByte(), 'a'.code.toByte(), 't'.code.toByte()) + ByteArray(8)
        val data = jpeg + moof + mdat
        assertEquals(jpeg.size, SegmentRepair.mediaStartOffset(data))
    }

    @Test
    fun gifDisguisedAacAudioIsCutAtTheFirstFrame() {
        val gif = "GIF89a".toByteArray() + byteArrayOf(1, 0, 1, 0, 0, 0, 0, 0x3B)
        fun adtsFrame(len: Int): ByteArray {
            val f = ByteArray(len)
            f[0] = 0xFF.toByte(); f[1] = 0xF1.toByte(); f[2] = 0x50
            f[3] = (0x80 or ((len shr 11) and 0x03)).toByte()
            f[4] = ((len shr 3) and 0xFF).toByte()
            f[5] = (((len and 0x07) shl 5) or 0x1F).toByte()
            f[6] = 0xFC.toByte()
            return f
        }
        val data = gif + adtsFrame(200) + adtsFrame(210) + adtsFrame(190)
        assertEquals(gif.size, SegmentRepair.mediaStartOffset(data))
    }

    @Test
    fun unrecognizedDataIsNotCut() {
        val junk = ByteArray(5000) { (it * 31 % 251).toByte() }
        assertEquals(0, SegmentRepair.mediaStartOffset(junk))
    }

    @Test
    fun snifferClassifiesStreamsAndSkipsPieces() {
        assertEquals(StreamKind.HLS, MediaSniffer.classify("https://a.example/x/master.m3u8?t=1", null))
        assertEquals(StreamKind.HLS, MediaSniffer.classify("https://a.example/api/source?id=5", "application/vnd.apple.mpegurl"))
        assertEquals(StreamKind.DASH, MediaSniffer.classify("https://a.example/v/manifest.mpd", null))
        assertEquals(StreamKind.PROGRESSIVE, MediaSniffer.classify("https://a.example/v/movie.mp4?sig=abc", null))
        assertNull(MediaSniffer.classify("https://a.example/v/seg-12-v1-a1.ts", null))
        assertNull(MediaSniffer.classify("https://a.example/v/chunk_003.m4s", null))
        assertNull(MediaSniffer.classify("https://a.example/v/fake001.png", null))
        assertNull(MediaSniffer.classify("https://rr1.googlevideo.com/videoplayback?range=0-1000", null))
        assertNull(MediaSniffer.classify("https://a.example/v/init.mp4", null))
        assertEquals(MediaSniffer.dedupeKey("https://A.example/x.m3u8?t=1"), MediaSniffer.dedupeKey("https://a.example/x.m3u8?t=2"))
    }

    @Test
    fun ytdlpFormatsBecomeDownloadChoices() {
        val json = JSONObject(
            """
            {"title":"A video","webpage_url":"https://video.example/watch?v=1","duration":100,"extractor_key":"Example",
             "thumbnail":"https://img.example/t.jpg",
             "formats":[
              {"format_id":"140","url":"https://cdn.example/a140","protocol":"https","ext":"m4a","vcodec":"none","acodec":"mp4a.40.2","abr":128,"tbr":128,"filesize":1600000},
              {"format_id":"251","url":"https://cdn.example/a251","protocol":"https","ext":"webm","vcodec":"none","acodec":"opus","abr":140,"tbr":140,"filesize":1700000},
              {"format_id":"137","url":"https://cdn.example/v137","protocol":"https","ext":"mp4","vcodec":"avc1.640028","acodec":"none","height":1080,"width":1920,"fps":30,"tbr":4000,"filesize":50000000},
              {"format_id":"248","url":"https://cdn.example/v248","protocol":"https","ext":"webm","vcodec":"vp9","acodec":"none","height":1080,"width":1920,"fps":30,"tbr":3000},
              {"format_id":"18","url":"https://cdn.example/v18","protocol":"https","ext":"mp4","vcodec":"avc1.42001E","acodec":"mp4a.40.2","height":360,"width":640,"fps":30,"tbr":600},
              {"format_id":"hls-720","url":"https://cdn.example/720.m3u8","protocol":"m3u8_native","ext":"mp4","height":720,"tbr":2000},
              {"format_id":"dash-480","url":"https://cdn.example/m.mpd","protocol":"http_dash_segments","ext":"mp4","vcodec":"avc1","acodec":"none","height":480,"tbr":900},
              {"format_id":"sb0","url":"https://cdn.example/sb","protocol":"mhtml","ext":"mhtml","vcodec":"none","acodec":"none"}
             ]}
            """.trimIndent()
        )
        val items = MediaExtractor.parseYtdlpInfo(json, "https://video.example/watch?v=1")
        assertEquals(1, items.size)
        val item = items[0]
        assertEquals("A video", item.title)
        val byId = item.formats.associateBy { it.id }
        val hd = byId.getValue("yt-137+140")
        assertEquals(MediaDownloadMode.HTTP, hd.mode)
        assertEquals("https://cdn.example/a140", hd.audioUrl)
        assertEquals(51_600_000L, hd.sizeBytes)
        assertNull(byId.getValue("yt-18").mode)
        assertEquals(MediaDownloadMode.HLS, byId.getValue("yt-hls-720").mode)
        val dash = item.formats.first { it.ytdlpSelector?.startsWith("dash-480") == true }
        assertEquals(MediaDownloadMode.YTDLP, dash.mode)
        assertEquals("https://video.example/watch?v=1", dash.url)
        assertTrue(item.formats.none { it.id.contains("sb0") })
        assertEquals(2, item.audioFormats.size)
        val rec = MediaExtractor.recommended(item)
        assertEquals("yt-137+140", rec.first { it.height == 1080 }.id)
        assertEquals(1, rec.count { it.height == 1080 })
    }

    @Test
    fun heightIsReadFromStreamUrls() {
        assertEquals(720, MediaExtractor.heightFromUrl("https://x.example/hls/720p/index.m3u8"))
        assertEquals(1080, MediaExtractor.heightFromUrl("https://x.example/video_1080.mp4"))
        assertEquals(0, MediaExtractor.heightFromUrl("https://x.example/v/12345678.mp4"))
    }

    @Test
    fun sourceRefRoundTrips() {
        val ref = MediaSourceRef("https://p.example/v", "137+140", 1080, false, "https://cdn/x")
        assertEquals(ref, MediaSourceRef.decode(ref.encode()))
        assertEquals("https://old.example/page", MediaSourceRef.decode("https://old.example/page")!!.pageUrl)
    }

    @Test
    fun videoPageLinksPreferFindVideo() {
        assertTrue(MediaSniffer.isVideoPageUrl("https://www.youtube.com/watch?v=jNQXAC9IVRw"))
        assertTrue(MediaSniffer.isVideoPageUrl("https://youtu.be/jNQXAC9IVRw"))
        assertTrue(MediaSniffer.isVideoPageUrl("https://vimeo.com/76979871"))
        assertTrue(MediaSniffer.isVideoPageUrl("https://cdn.example.com/live/master.m3u8?token=1"))
        assertTrue(MediaSniffer.isVideoPageUrl("https://cdn.example.com/manifest.mpd"))
        assertFalse(MediaSniffer.isVideoPageUrl("https://cdn.example.com/movie.mp4"))
        assertFalse(MediaSniffer.isVideoPageUrl("https://example.com/setup.exe"))
        assertFalse(MediaSniffer.isVideoPageUrl("https://notyoutube.com/watch"))
        assertFalse(MediaSniffer.isVideoPageUrl("not a url"))
    }

    @Test
    fun ytdlpErrorsAreWordedOnceAndClassified() {
        val raw = "WARNING: something\nERROR: [generic] abc: Video unavailable. This video is not available"
        val once = MediaExtractor.friendlyYtdlpError(raw)
        assertEquals("The video isn't available (removed, private or region-locked)", once)
        assertEquals(once, MediaExtractor.friendlyYtdlpError(once))
        for (r in listOf("ERROR: Unsupported URL: https://x.example/", "", "ERROR: HTTP Error 429: Too Many Requests", "ERROR: Private video")) {
            val f = MediaExtractor.friendlyYtdlpError(r)
            assertEquals(f, MediaExtractor.friendlyYtdlpError(f))
        }
        assertTrue(MediaExtractor.isLastingYtdlpError(raw))
        assertTrue(MediaExtractor.isLastingYtdlpError("ERROR: Unsupported URL: https://x.example/"))
        assertFalse(MediaExtractor.isLastingYtdlpError("ERROR: Unable to download webpage: Connection reset by peer"))
        assertFalse(MediaExtractor.isLastingYtdlpError("ERROR: unable to download video data: HTTP Error 503"))
        assertEquals(
            "The chosen quality isn't offered anymore. Search for the video again and pick another one",
            MediaExtractor.friendlyYtdlpError("ERROR: [youtube] x: Requested format is not available")
        )
    }

    @Test
    fun refusedAndMissingPagesAreExplained() {
        for (code in listOf(403, 404)) {
            val text = MediaExtractor.friendlyYtdlpError(
                "ERROR: [generic] sample: Unable to download webpage: HTTP Error $code: No (caused by <HTTPError $code: No>)"
            )
            assertTrue(text, "(error $code)" in text && "HTTPError" !in text)
            assertEquals(text, MediaExtractor.friendlyYtdlpError(text))
        }
        assertFalse(MediaExtractor.canStillWork(listOf(MediaExtractor.friendlyYtdlpError("ERROR: This video is DRM protected"))))
        assertTrue(MediaExtractor.canStillWork(listOf(MediaExtractor.friendlyYtdlpError("ERROR: Unsupported URL: https://x.example/"))))
    }

    private fun video(title: String, vararg endings: String) = MediaItem(
        title, "https://x.example/", null, 0.0,
        endings.map { MediaFormat(id = it, url = "https://x.example/v.$it", mode = null, ext = it) }, "generic"
    )

    private fun sized(width: Int, height: Int) =
        MediaFormat(id = "$width-$height", url = "https://x.example/$width-$height.mp4", mode = null, width = width, height = height, ext = "mp4")

    private fun withSizes(vararg formats: MediaFormat) =
        MediaItem("a", "https://x.example/", null, 0.0, formats.toList(), "generic")

    @Test
    fun qualityNamesFitUprightAndWideVideos() {
        assertEquals(1080, sized(1920, 1080).qualityClass)
        assertEquals(1080, sized(1080, 1920).qualityClass)
        assertEquals(1080, sized(1920, 804).qualityClass)
        assertEquals(720, sized(0, 720).qualityClass)
        assertEquals(0, sized(0, 0).qualityClass)
    }

    @Test
    fun onlyThePreferredQualityStartsWithoutAsking() {
        val item = withSizes(sized(1920, 1080), sized(1280, 720))
        assertEquals(720, MediaExtractor.preferredChoice(item, PreferredQuality.P720)?.height)
        assertEquals(1080, MediaExtractor.preferredChoice(item, PreferredQuality.BEST)?.height)
        assertNull(MediaExtractor.preferredChoice(item, PreferredQuality.P480))
        assertNull(MediaExtractor.preferredChoice(item, PreferredQuality.AUDIO))
        assertNull(MediaExtractor.preferredChoice(item.copy(isLive = true), PreferredQuality.BEST))
        assertNull(MediaExtractor.preferredChoice(item.copy(drmProtected = true), PreferredQuality.BEST))
        assertEquals(804, MediaExtractor.preferredChoice(withSizes(sized(1920, 804)), PreferredQuality.P1080)?.height)
    }

    @Test
    fun audioOnlyIsPreferredWhenChosen() {
        val sound = MediaFormat(id = "s", url = "https://x.example/s.m4a", mode = null, ext = "m4a", isAudioOnly = true)
        assertEquals("s", MediaExtractor.preferredChoice(withSizes(sized(1280, 720), sound), PreferredQuality.AUDIO)?.id)
        assertEquals("a song has no video quality", "s", MediaExtractor.preferredChoice(withSizes(sound), PreferredQuality.P1080)?.id)
    }

    @Test
    fun oggVideosAreTheLastChoice() {
        assertEquals("mp4", MediaExtractor.recommended(video("a", "ogv", "mp4")).first().ext)
        assertEquals("ogv", MediaExtractor.recommended(video("a", "ogv")).first().ext)
    }

    @Test
    fun videosWithTheSameTitleGetNumbers() {
        val items = listOf("Elephants Dream", "Trailer", "Elephants Dream", "").map { video(it, "mp4") }
        assertEquals(
            listOf("Elephants Dream · 1", "Trailer", "Elephants Dream · 2", "Video 4"),
            MediaExtractor.labelsFor(items) { "Video $it" }
        )
    }

    @Test
    fun sniffedStreamsFollowTheCurrentPage() {
        val tab = "audit-tab"
        MediaSniffer.clearTab(tab)
        val ep1 = "https://anime.example/watch/show/ep-1"
        val ep2 = "https://anime.example/watch/show/ep-2"
        MediaSniffer.onPageStarted(tab, ep1)
        MediaSniffer.onNetworkRequest(tab, "https://cdn.example/a/master.m3u8?token=old", emptyMap(), ep1, "Ep 1")
        MediaSniffer.onNetworkRequest(tab, "https://cdn.example/b/master.m3u8?token=1", emptyMap(), ep2, "Ep 2")
        assertEquals(listOf("https://cdn.example/b/master.m3u8?token=1"), MediaSniffer.streamsFor(tab, ep2).map { it.url })
        assertEquals(listOf("https://cdn.example/a/master.m3u8?token=old"), MediaSniffer.streamsFor(tab, ep1).map { it.url })
        assertEquals(2, MediaSniffer.streamsFor(tab, "https://anime.example/other").size)
        MediaSniffer.onNetworkRequest(tab, "https://cdn.example/a/master.m3u8?token=new", emptyMap(), ep1, "Ep 1")
        assertEquals("https://cdn.example/a/master.m3u8?token=new", MediaSniffer.streamsForPage(ep1).single().url)
        MediaSniffer.clearTab(tab)
    }

    @Test
    fun webmOpusAudioIsSavedAsRealOpusFile() {
        val json = JSONObject(
            """
            {"title":"Song","duration":200,"webpage_url":"https://v.example/w/1","extractor_key":"Example","formats":[
              {"format_id":"251","url":"https://v.example/a.webm","ext":"webm","vcodec":"none","acodec":"opus","abr":130,"protocol":"https"},
              {"format_id":"250","url":"https://v.example/b.webm","ext":"webm","vcodec":"none","acodec":"vorbis","abr":70,"protocol":"https"}
            ]}
            """.trimIndent()
        )
        val formats = MediaExtractor.parseYtdlpInfo(json, "https://v.example/w/1").single().formats
        val opus = formats.first { it.ytdlpSelector == "251" }
        assertEquals("opus", opus.ext)
        assertEquals(MediaDownloadMode.HTTP, opus.mode)
        val vorbis = formats.first { it.ytdlpSelector == "250" }
        assertEquals("webm", vorbis.ext)
        assertNull(vorbis.mode)
    }

    @Test
    fun separateSoundWithAnUnknownCodecIsKept() {
        fun sound(id: String) = """{"format_id":"$id","protocol":"m3u8_native","url":"https://v.example/$id.m3u8","ext":"mp4","vcodec":"none"}"""
        val json = JSONObject(
            """{"title":"Clip","extractor_key":"Vimeo","duration":60,"formats":[${sound("low")},${sound("high")},
            {"format_id":"720","protocol":"m3u8_native","url":"https://v.example/720.m3u8","ext":"mp4","vcodec":"avc1.64001F","acodec":"none","height":720}]}"""
        )
        val formats = MediaExtractor.parseYtdlpInfo(json, "https://v.example/w/2").single().formats
        val video = formats.single { !it.isAudioOnly }
        assertEquals("yt-720+high", video.id)
        assertEquals("https://v.example/high.m3u8", video.audioUrl)
        assertEquals(MediaDownloadMode.HLS, video.mode)
        assertEquals(listOf("m4a", "m4a"), formats.filter { it.isAudioOnly }.map { it.ext })
    }

    @Test
    fun soundCloudIsRecognised() {
        assertTrue(MediaExtractor.isSoundCloud("https://soundcloud.com/a/b"))
        assertTrue(MediaExtractor.isSoundCloud("https://on.soundcloud.com/x"))
        assertFalse(MediaExtractor.isSoundCloud("https://notsoundcloud.com/a"))
        assertFalse(MediaExtractor.isSoundCloud("not a link"))
    }

    private fun playlist(text: String) = HlsParser.parseMedia("#EXTM3U\n#EXT-X-TARGETDURATION:4\n$text", "https://h.example/a/p.m3u8")

    @Test
    fun aStreamIsOnlySplitWhereItsStartBlockReallyChanges() {
        val p = playlist(
            "#EXT-X-MAP:URI=\"film.mp4\"\n#EXTINF:4,\n1.m4s\n#EXTINF:4,\n2.m4s\n" +
                "#EXT-X-MAP:URI=\"copy.mp4\"\n#EXTINF:4,\n3.m4s\n" +
                "#EXT-X-MAP:URI=\"ad.mp4\"\n#EXTINF:4,\n4.m4s\n#EXT-X-MAP:URI=\"film.mp4\"\n#EXTINF:4,\n5.m4s\n"
        )
        val runs = p.runsWithOneInit { if (it.uri.endsWith("ad.mp4")) "ad" else "film" }
        assertEquals(listOf(listOf(0, 1, 2), listOf(3), listOf(4)), runs.map { run -> run.map { it.index } })
        assertEquals(1, playlist("#EXTINF:4,\n1.ts\n#EXT-X-DISCONTINUITY\n#EXTINF:4,\n2.ts\n").runsWithOneInit { it }.size)
    }

    @Test
    fun aListThatMovedOnKeepsItsFirstPieces() {
        val first = playlist("#EXTINF:4,\n1.ts\n#EXTINF:4,\n2.ts\n#EXTINF:4,\n3.ts\n")
        val later = playlist("#EXT-X-MEDIA-SEQUENCE:2\n#EXTINF:4,\n3.ts\n#EXTINF:4,\n4.ts\n#EXT-X-ENDLIST\n").withDropped(first)
        assertEquals(listOf("1.ts", "2.ts", "3.ts", "4.ts"), later.segments.map { it.uri.substringAfterLast('/') })
        assertEquals(listOf(0, 1, 2, 3), later.segments.map { it.index })
        assertFalse(later.isLive)
        assertEquals(first, first.withDropped(first))
    }

    @Test
    fun cutsAPieceOutOfAWholeFile() {
        val file = java.io.File.createTempFile("whole", null).apply { deleteOnExit(); writeBytes(ByteArray(300_000) { (it % 251).toByte() }) }
        val target = java.io.File.createTempFile("piece", null).apply { deleteOnExit() }
        val range = HlsByteRange(100_000, 150_000)
        val expected = ByteArray(150_000) { ((it + 100_000) % 251).toByte() }
        assertTrue(WholeFile.has(file, range))
        assertTrue(WholeFile.cut(file, range, target))
        assertArrayEquals(expected, target.readBytes())
        val out = java.io.ByteArrayOutputStream()
        file.inputStream().use { WholeFile.cut(it, range, out) }
        assertArrayEquals(expected, out.toByteArray())
        assertFalse(WholeFile.has(file, HlsByteRange(200_000, 150_000)))
        assertFalse("nothing there", WholeFile.cut(file, HlsByteRange(300_000, 10), target))
    }

    @Test
    fun readsWhichPartAServerSent() {
        assertEquals(500L, HlsByteRange.startIn("bytes 500-999/2000"))
        assertNull(HlsByteRange.startIn(null))
        assertNull(HlsByteRange.startIn("bytes */2000"))
    }

    @Test
    fun fewPiecesMayBeMissing() {
        assertEquals(listOf(0, 1, 1, 2, 2, 10), listOf(3, 4, 6, 8, 100, 1000).map(MediaDownloader::mostMissing))
    }

    @Test
    fun aPlaylistThatStoppedGrowingHasEnded() {
        val first = playlist("#EXTINF:4,\n1.ts?token=a\n#EXTINF:3,\n2.ts?token=a\n")
        assertTrue(playlist("#EXTINF:4,\n1.ts?token=b\n#EXTINF:3,\n2.ts?token=b\n").hasSameEndAs(first))
        assertFalse(playlist("#EXTINF:4,\n1.ts\n#EXTINF:3,\n2.ts\n#EXTINF:4,\n3.ts\n").hasSameEndAs(first))
        assertFalse("moved on", playlist("#EXT-X-MEDIA-SEQUENCE:1\n#EXTINF:3,\n2.ts\n#EXTINF:3,\n3.ts\n").hasSameEndAs(first))
        assertFalse(first.isSurelyLive)
        assertTrue(playlist("#EXT-X-MEDIA-SEQUENCE:900\n#EXTINF:4,\n1.ts\n").isSurelyLive)
    }

    @Test
    fun aFileWithoutATypeIsKnownByItsFirstBytes() {
        fun type(vararg bytes: Int) = MediaMuxer.soundTypeOf(ByteArray(bytes.size) { bytes[it].toByte() })
        fun type(text: String) = MediaMuxer.soundTypeOf(text.toByteArray(Charsets.ISO_8859_1))
        assertEquals("mp3", type(0xFF, 0xFB, 0x90, 0x00))
        assertEquals("aac", type(0xFF, 0xF1, 0x50, 0x80))
        assertEquals(listOf("mp3", "ogg", "flac", "wav", "m4a"), listOf("ID3.........", "OggS........", "fLaC........", "RIFF....WAVE", "....ftypM4A ").map { type(it) })
        assertNull("a video", type("....ftypisom"))
        assertNull(type(""))
        assertTrue(MediaExtractor.isKindUnknown("https://example.com/listen?id=1", "application/octet-stream"))
        assertFalse(MediaExtractor.isKindUnknown("https://example.com/a.mp4", "application/octet-stream"))
        assertFalse(MediaExtractor.isKindUnknown("https://example.com/listen?id=1", "video/mp4"))
    }

    @Test
    fun aChangeOfTheSoundFormatIsSeenInTheStartBlock() {
        fun init(channels: Int, rate: Int) = "....avc1....mp4a".toByteArray() + ByteArray(17) + channels.toByte() + ByteArray(6) +
            byteArrayOf((rate shr 8).toByte(), rate.toByte(), 0, 0)
        assertEquals("mp4a 2 44100", MediaMuxer.soundFormatOf(init(2, 44_100)))
        assertEquals("mp4a 1 48000", MediaMuxer.soundFormatOf(init(1, 48_000)))
        assertNull(MediaMuxer.soundFormatOf("....avc1....".toByteArray()))
    }

    @Test
    fun partsAreListedWithTheirLength() {
        val parts = listOf(MediaMuxer.StreamPart(java.io.File("/w/a.ts"), 6.0), MediaMuxer.StreamPart(java.io.File("/w/it's.ts"), 0.0))
        assertEquals("file '/w/a.ts'\nduration 6.000000\nfile '/w/it'\\''s.ts'\n", MediaMuxer.partList(parts))
        assertTrue(MediaMuxer.fitsIntoTs("....avc1....mp4a".toByteArray()))
        assertFalse(MediaMuxer.fitsIntoTs("....av01....".toByteArray()))
    }

    @Test
    fun aStreamSeenBeforeItsPageStartedIsKept() {
        val old = "https://film.example/old"
        val new = "https://film.example/new"
        MediaSniffer.onPageStarted("early", old)
        MediaSniffer.onNetworkRequest("early", "https://film.example/old.m3u8", mapOf("Referer" to old), old, "Old")
        MediaSniffer.onNetworkRequest("early", "https://film.example/new.m3u8", mapOf("Referer" to new), old, "Old")
        MediaSniffer.onNetworkRequest("early", "https://film.example/de.vtt", mapOf("Referer" to old), old, "Old")
        MediaSniffer.onNetworkRequest("early", "https://film.example/fr.vtt", mapOf("Referer" to new), old, "Old")
        MediaSniffer.onPageStarted("early", new)
        assertEquals(listOf("fr"), MediaSniffer.subtitlesFor("early", new).map { it.lang })
        val streams = MediaSniffer.streamsFor("early", new)
        assertEquals(listOf("https://film.example/new.m3u8" to new), streams.map { it.url to it.pageUrl })
        assertEquals("", streams.single().pageTitle)
        MediaSniffer.clearTab("early")
    }

    @Test
    fun aFileSeenWithTheNewAddressBeforeThePageStartedIsKept() {
        val old = "https://film.example/old"
        val new = "https://film.example/new"
        val from = mapOf("Referer" to new)
        MediaSniffer.onPageStarted("between", old)
        MediaSniffer.onNetworkRequest("between", "https://film.example/fr.vtt", from, new, "Old")
        MediaSniffer.onNetworkRequest("between", "https://film.example/new.m3u8", from, new, "Old")
        MediaSniffer.onPageStarted("between", new)
        assertEquals(listOf("fr"), MediaSniffer.subtitlesFor("between", new).map { it.lang })
        assertEquals(listOf("https://film.example/new.m3u8"), MediaSniffer.streamsFor("between", new).map { it.url })
        MediaSniffer.clearTab("between")
    }

    @Test
    fun aFileSeenWhileTheTabStillHasItsOldAddressBelongsToTheNewPage() {
        val old = "https://film.example/old"
        val new = "https://film.example/new"
        MediaSniffer.onPageStarted("late", old)
        MediaSniffer.onPageStarted("late", new)
        MediaSniffer.onNetworkRequest("late", "https://film.example/fr.vtt", mapOf("Referer" to new), old, "Old")
        MediaSniffer.onNetworkRequest("late", "https://film.example/new.m3u8", mapOf("Referer" to new), old, "Old")
        assertEquals(listOf("fr"), MediaSniffer.subtitlesFor("late", new).map { it.lang })
        assertEquals(listOf(new to ""), MediaSniffer.streamsFor("late", new).map { it.pageUrl to it.pageTitle })
        MediaSniffer.clearTab("late")
    }

    @Test
    fun aBackgroundRequestBelongsToATabOfItsSite() {
        val tabs = listOf("a" to "https://film.example/1", "b" to "https://news.example/", "c" to "https://film.example/2")
        fun tab(referer: String?, active: String) =
            MediaSniffer.tabOfBackgroundRequest(referer?.let { mapOf("referer" to it) }.orEmpty(), tabs, active)
        assertEquals("a", tab("https://film.example/sw.js", active = "a"))
        assertEquals("c", tab("https://film.example/sw.js", active = "b"))
        assertEquals("b", tab(null, active = "b"))
        assertNull(tab("https://other.example/", active = "b"))
        assertNull(MediaSniffer.tabOfBackgroundRequest(emptyMap(), tabs, activeId = null))
    }
}
