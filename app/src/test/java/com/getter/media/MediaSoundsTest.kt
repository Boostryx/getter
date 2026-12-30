package com.getter.media

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSoundsTest {
    private fun sound(lang: String, id: String, size: Long = 10) = MediaSound(lang, url = "https://s.example/$id", id = id, codec = "mp4a", sizeBytes = size)

    private val video = MediaFormat(
        id = "yt-137+140", url = "https://s.example/137", audioUrl = "https://s.example/140", mode = MediaDownloadMode.HTTP, height = 1080,
        sizeBytes = 110, ytdlpSelector = "137+140", sounds = listOf(sound("en", "140"), sound("de", "140-1", 20), sound("hi", "140-2"))
    )

    @Test
    fun `the usual language leaves a video as it is`() {
        assertEquals(video, MediaSounds.pick(video, emptyList()))
        assertEquals(video, MediaSounds.pick(video, listOf(MediaSound("en"))))
        assertEquals(video, MediaSounds.pick(video, listOf(MediaSound("fr"))))
    }

    @Test
    fun `picked languages replace the usual one, in their order`() {
        val one = MediaSounds.pick(video, listOf(MediaSound("de")))
        assertEquals("https://s.example/140-1", one.audioUrl)
        assertEquals("137+140-1", one.ytdlpSelector)
        assertEquals(120, one.sizeBytes)
        val two = MediaSounds.pick(video, listOf(MediaSound("hi"), MediaSound("en")))
        assertEquals("137+140-2+140", two.ytdlpSelector)
        assertEquals(listOf("hi", "en"), two.pickedSounds.map { it.lang })
        assertNull(MediaSounds.pick(video.copy(mode = MediaDownloadMode.YTDLP, audioUrl = null), listOf(MediaSound("de"))).audioUrl)
    }

    @Test
    fun `picked languages stay with the download`() {
        val ref = MediaSourceRef("https://p.example/v", "137+140-1", 1080, false, subtitleFiles = true, soundKey = "de|",
            sounds = listOf(MediaSound("de", null, "https://s.example/a", "140-1"), MediaSound("en", "Commentary", isInVideo = true)))
        assertEquals(ref, MediaSourceRef.decode(ref.encode()))
    }

    @Test
    fun `another language starts a refreshed download over`() {
        val source = MediaSourceRef("https://p.example/v", "137+140", 1080, false)
        fun action(format: MediaFormat, source: MediaSourceRef) =
            MediaRefreshPolicy.decide(MediaDownloadMode.HTTP, "mp4", source, null, "https://p.example/v", format, "mp4")
        val german = MediaSounds.pick(video, listOf(MediaSound("de")))
        assertEquals(MediaRefreshPolicy.Action.RESUME, action(video, source))
        assertEquals(MediaRefreshPolicy.Action.RESTART, action(german, source))
        assertEquals(MediaRefreshPolicy.Action.RESUME, action(german, source.copy(sounds = german.pickedSounds)))
    }

    @Test
    fun `the language picked last time is used again, and the usual one is not remembered`() {
        val offered = video.sounds + MediaSound("hi", "Descriptive")
        assertEquals(listOf("hi" to null), MediaSounds.remembered(offered, listOf("hi-IN")).map { it.lang to it.name })
        assertEquals(emptyList<MediaSound>(), MediaSounds.remembered(offered, listOf("ja")))
        assertEquals(emptyList<String>(), MediaSounds.toRemember(offered, offered.take(1)))
        assertEquals(listOf("de", "en"), MediaSounds.toRemember(offered, listOf(offered[1], offered[0])))
        assertEquals("Hindi (Descriptive)", offered.last().label(Locale.ENGLISH))
    }

    @Test
    fun `the remembered country is used before another one of the same language`() {
        val offered = listOf(MediaSound("en"), MediaSound("pt-PT"), MediaSound("pt-BR", "Descriptive"), MediaSound("pt-BR"))
        fun again(vararg languages: String) = MediaSounds.remembered(offered, languages.toList()).map { it.lang to it.name }
        assertEquals(listOf("pt-BR" to null), again("pt-BR"))
        assertEquals(listOf("pt-PT" to null), again("pt-PT"))
        assertEquals(listOf("pt-PT" to null), again("pt"))
        assertEquals(listOf("en" to null), again("en-GB"))
    }

    @Test
    fun `the remembered language is offered for sound without any video`() {
        fun audio(lang: String) = MediaFormat(lang, "https://s.example/$lang", mode = null, acodec = "mp4a", isAudioOnly = true, sound = MediaSound(lang))
        val item = MediaItem("t", "https://p.example/", null, 1.0, listOf(audio("en"), audio("de")), "x")
        assertEquals(listOf("de"), MediaSounds.remembered(MediaSounds.offered(item, null), listOf("de")).map { it.lang })
    }

    @Test
    fun `older and longer language codes become the short ones`() {
        assertEquals(
            listOf("de", "de", "de-AT", "en", "he", "id", "pt-BR", "fil", "en-orig", "xx1"),
            listOf("ger", "DEU", "ger-AT", "English", "heb", "ind", "pt-BR", "fil", "en-orig", "xx1").map(StreamSubtitles::shortCode)
        )
        val found = StreamSubtitles.ofPage(listOf(PageSubtitle("https://p.example/x1.vtt", "ger", "", "https://p.example/", false)))
        assertEquals(listOf("de"), found.map { it.lang })
    }

    @Test
    fun `the only video of a page has no number in its name`() {
        val item = MediaItem("Film (1)", "https://p.example/", null, 1.0, listOf(video), "HTML5MediaEmbed")
        assertEquals("Film", MediaExtractor.withoutNumber(listOf(item)).single().title)
        assertEquals("Film (1)", MediaExtractor.withoutNumber(listOf(item, item)).first().title)
        assertEquals("Film (1)", MediaExtractor.withoutNumber(listOf(item.copy(extractor = "Youtube"))).single().title)
    }

    private val master = HlsParser.parseMaster(
        """#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="English",LANGUAGE="en",DEFAULT=YES
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Deutsch",LANGUAGE="de",URI="de.m3u8"
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="b",NAME="English",LANGUAGE="en",URI="en.m3u8"
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="b",NAME="Commentary",LANGUAGE="en",URI="talk.m3u8"
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="c",NAME="Only",URI="only.m3u8"
#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="English",LANGUAGE="en",URI="s/en.m3u8"
#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="English SDH",LANGUAGE="en",URI="s/sdh.m3u8"
#EXT-X-STREAM-INF:BANDWIDTH=1,AUDIO="a",SUBTITLES="s"
a.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=2,AUDIO="b"
b.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=3,AUDIO="c"
c.m3u8
""", "https://h.example/m.m3u8"
    )

    @Test
    fun `a stream keeps the sound that is in its video, and offers the others`() {
        val (a, b, c) = master.variants
        assertNull(master.audioFor(a))
        assertEquals(listOf("en" to true, "de" to false), master.soundsFor(a).map { it.lang to it.isInVideo })
        assertEquals("https://h.example/en.m3u8", master.audioFor(b)?.uri)
        assertEquals(listOf("English", "Commentary"), master.soundsFor(b).map { it.name })
        assertEquals("https://h.example/only.m3u8", master.audioFor(c)?.uri)
        assertTrue(master.soundsFor(c).isEmpty())
        // English has a file of its own in another quality.
        assertNull(master.soundOnlyInVideo())
        val (variant, sound) = HlsMaster(listOf(a), master.renditions.filter { it.groupId == "a" }).soundOnlyInVideo()!!
        assertEquals(a to "en", variant to sound.lang)
    }

    @Test
    fun `sound without a picture is offered in the picked language`() {
        fun audio(lang: String, kbps: Double) = MediaFormat("$lang$kbps", "https://s.example/$lang", mode = null, acodec = "mp4a", bitrateKbps = kbps, isAudioOnly = true, sound = MediaSound(lang))
        val item = MediaItem("t", "https://p.example/", null, 1.0, listOf(audio("de", 200.0), audio("en", 128.0), video), "x")
        assertEquals(listOf("en"), MediaExtractor.recommended(item).mapNotNull { it.sound?.lang })
        assertEquals(listOf("de"), MediaExtractor.recommended(item, listOf(MediaSound("de"))).mapNotNull { it.sound?.lang })
    }

    @Test
    fun `subtitles of a stream have their own codes`() {
        val found = StreamSubtitles.of(master)
        assertEquals(listOf("en", "en-2"), found.map { it.lang })
        assertEquals(listOf("English", "English SDH"), found.map { it.label(Locale.ENGLISH) })
        assertEquals(listOf("eng", "eng"), found.map { it.fileCode })
        assertEquals(found, MediaSubtitles.fromJson(MediaSubtitles.toJson(found)))
    }

    @Test
    fun `pieces of subtitles are joined at the right time`() {
        fun piece(ticks: Long, vararg lines: String) = "WEBVTT\nX-TIMESTAMP-MAP=MPEGTS:$ticks,LOCAL:00:00:00.000\n\n" + lines.joinToString("\n\n")
        val same = StreamSubtitles.join(listOf(
            piece(900_000, "1\n00:01.000 --> 00:02.000 align:start\nOne", "00:05.500 --> 00:07.000\nTwo\nrows"),
            piece(900_000, "00:05.500 --> 00:07.000\nTwo\nrows", "01:00:08.000 --> 01:00:09.000\nThree")
        ))
        assertEquals(
            "WEBVTT\n\n00:00:01.000 --> 00:00:02.000 align:start\nOne\n\n00:00:05.500 --> 00:00:07.000\nTwo\nrows\n\n01:00:08.000 --> 01:00:09.000\nThree\n", same
        )
        val restarting = StreamSubtitles.join(listOf(piece(900_000, "00:01.000 --> 00:02.000\nA"), piece(1_440_000, "00:01.000 --> 00:02.000\nB")))
        assertTrue(restarting, "00:00:07.000 --> 00:00:08.000\nB" in restarting)
    }

    @Test
    fun `subtitle files of a page are offered, and pictures and pieces are not`() {
        fun seen(url: String, lang: String? = null, name: String? = null) = PageSubtitle("https://p.example/$url", lang, name, "https://p.example/", lang == null)
        assertNull(StreamSubtitles.typeOf("https://p.example/thumbnails.vtt"))
        assertNull(StreamSubtitles.typeOf("https://p.example/film.mp4"))
        assertEquals("vtt", StreamSubtitles.typeOf("https://p.example/en.vtt?x=1"))
        val pieces = (1..9).map { seen("seg-$it.vtt") }
        val found = StreamSubtitles.ofPage(pieces + seen("film.ger.srt") + seen("English.vtt") + seen("x1.vtt", "fr", "French") + seen("abc.vtt"))
        assertEquals(listOf("fr", "de", "en", "und-1"), found.map { it.lang })
        assertEquals("Abc.vtt", found.last().label(Locale.ENGLISH))
        assertEquals(emptyList<MediaSubtitle>(), MediaSubtitles.remembered(found, listOf("und-1")))
    }

    @Test
    fun `subtitles of a page only go with its only video`() {
        val item = MediaItem("t", "https://p.example/", null, 1.0, listOf(video), "page")
        val subtitles = listOf(MediaSubtitle("en"))
        assertEquals(subtitles, MediaExtractor.withPageSubtitles(listOf(item), subtitles).single().subtitles)
        assertTrue(MediaExtractor.withPageSubtitles(listOf(item, item), subtitles).all { it.subtitles.isEmpty() })

        val german = MediaSubtitle("de", url = "https://p.example/de.vtt")
        val seen = listOf(german.copy(name = "Deutsch"), MediaSubtitle("fr", url = "https://p.example/fr.vtt"), MediaSubtitle("de", url = "https://p.example/de2.vtt"))
        fun codes(extractor: String) = MediaExtractor.withPageSubtitles(listOf(item.copy(extractor = extractor, subtitles = listOf(german))), seen).single().subtitles.map { it.lang }
        assertEquals(listOf("de", "fr", "de-2"), codes("Generic"))
        assertEquals(listOf("de", "fr", "de-2"), codes("HTML5MediaEmbed"))
        assertEquals(listOf("de"), codes("Youtube"))
    }
}
