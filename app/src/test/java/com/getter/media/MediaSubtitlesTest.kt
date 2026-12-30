package com.getter.media

import com.getter.ui.components.inOrder
import java.io.File
import java.util.Locale
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSubtitlesTest {
    private fun youtube(lang: String, translated: Boolean = false) = listOf("json3", "vtt", "srt").joinToString(",", "[", "]") {
        """{"ext":"$it","url":"https://y.example/t?lang=$lang&fmt=$it${if (translated) "&tlang=$lang" else ""}","name":"Name of $lang"}"""
    }

    @Test
    fun `written subtitles are offered with the best file, and translations by machine are not`() {
        val info = JSONObject(
            """{"subtitles":{"en":${youtube("en")},"hi":${youtube("hi")},"live_chat":[{"ext":"json","url":"https://y.example/chat"}]},
                "automatic_captions":{"fr":${youtube("fr", translated = true)},"en-orig":${youtube("en")}}}"""
        )
        val found = MediaSubtitles.parse(info)
        assertEquals(listOf("en", "hi"), found.map { it.lang }.sorted())
        assertTrue(found.all { it.ext == "srt" && it.url!!.endsWith("fmt=srt") && !it.isAuto })
    }

    @Test
    fun `automatic subtitles are offered in the language of the video when nobody wrote any`() {
        val info = JSONObject(
            """{"subtitles":{"de":${youtube("de")}},"automatic_captions":{"en":${youtube("en", translated = true)},"en-orig":${youtube("en")}}}"""
        )
        assertEquals(listOf("de" to false, "en-orig" to true), MediaSubtitles.parse(info).map { it.lang to it.isAuto })
    }

    @Test
    fun `subtitles in pieces are left to the video tools, and unknown kinds are skipped`() {
        val info = JSONObject(
            """{"subtitles":{"en":[{"ext":"vtt","url":"https://t.example/en.m3u8","protocol":"m3u8_native"}],"nl":[{"ext":"ttml","url":"https://t.example/nl"}]}}"""
        )
        assertEquals(listOf(MediaSubtitle("en")), MediaSubtitles.parse(info))
        assertEquals(emptyList<MediaSubtitle>(), MediaSubtitles.parse(JSONObject("{}")))
        assertEquals(emptyList<MediaSubtitle>(), MediaSubtitles.parse(JSONObject("""{"subtitles":null,"automatic_captions":{}}""")))
    }

    @Test
    fun `picked subtitles stay with the download`() {
        val picked = listOf(MediaSubtitle("en-orig", "English (Original)", true, "https://y.example/t", "srt"), MediaSubtitle("pt-br"))
        val ref = MediaSourceRef("https://p.example/v", "137+140", 1080, false, subtitles = picked)
        assertEquals(ref, MediaSourceRef.decode(ref.encode()))
        assertFalse(ref.copy(subtitles = emptyList()).encode().contains("subs"))
    }

    @Test
    fun `languages are shown in words`() {
        assertEquals("English", MediaSubtitle("en-orig", "English (Original)", true).label(Locale.ENGLISH))
        assertEquals("Portuguese (Brazil)", MediaSubtitle("pt-br").label(Locale.ENGLISH))
        assertEquals("Anglais", MediaSubtitle("en").label(Locale.FRENCH))
        assertEquals("Dutch - fixed", MediaSubtitle("nl-3qLcwtbWM-Y", "Dutch - fixed").label(Locale.ENGLISH))
        assertEquals("Commentary", MediaSubtitle("commentary").label(Locale.ENGLISH))
        assertEquals(listOf("eng", "por", "hin", "und"), listOf("en-orig", "pt-br", "hi", "commentary").map { MediaSubtitle(it).fileCode })
    }

    @Test
    fun `the languages picked last time are ticked again`() {
        val offered = listOf("de", "en-GB", "hi", "en-orig").map { MediaSubtitle(it) }
        assertEquals(listOf("en-orig"), MediaSubtitles.remembered(offered, listOf("en")).map { it.lang })
        assertEquals(listOf("hi", "en-GB"), MediaSubtitles.remembered(offered.take(3), listOf("hi", "en", "ja")).map { it.lang })
        assertEquals(emptyList<MediaSubtitle>(), MediaSubtitles.remembered(offered, emptyList()))
    }

    @Test
    fun `ticked subtitles, the app's language and English come first in the list`() {
        val offered = listOf("ar", "en", "fr", "hi", "zh").map { MediaSubtitle(it) }
        assertEquals(listOf("zh", "hi", "en", "ar", "fr"), inOrder(offered, listOf(MediaSubtitle("zh")), Locale.forLanguageTag("hi")).map { it.lang })
    }

    @Test
    fun `an empty answer is not a subtitle file`() {
        assertTrue(MediaSubtitles.hasLines("WEBVTT\n\n00:01.000 --> 00:02.000\nHi"))
        assertTrue(MediaSubtitles.hasLines("[Events]\nDialogue: 0,0:00:01.00"))
        listOf("", "WEBVTT\n", "<html>Sorry</html>").forEach { assertFalse(MediaSubtitles.hasLines(it)) }
    }

    @Test
    fun `lines of spaces end a subtitle`() {
        assertEquals("WEBVTT\n\n00:00.000 --> 00:00.001\n\n00:01.000 --> 00:02.000\n Hi there", MediaSubtitles.withEmptyLines("WEBVTT\r\n\n00:00.000 --> 00:00.001\n \n00:01.000 --> 00:02.000\n Hi there"))
    }

    @Test
    fun `each subtitle becomes its own track with its language`() {
        val subtitles = listOf(MediaSubtitle("en"), MediaSubtitle("hi", isAuto = true)).map { SubtitleFile(File("/w/${it.lang}.srt"), it) }
        val mp4 = MediaMuxer.subtitleAttempts(File("/w/v"), listOf(SoundTrack(File("/w/a"))), "mp4", subtitles).first().joinToString(" ")
        assertTrue(mp4, mp4.startsWith("-i /w/v -i /w/a -i /w/en.srt -i /w/hi.srt -map 0:v:0 -map 1:a:0 -map 2:0 -map 3:0"))
        assertTrue(mp4, mp4.contains("-c:s mov_text") && mp4.contains("-metadata:s:s:1 language=hin -metadata:s:s:1 title=Hindi (auto)"))
        val mkv = MediaMuxer.subtitleAttempts(File("/w/v"), emptyList(), "mkv", subtitles).first().joinToString(" ")
        assertTrue(mkv, mkv.contains("-map 0:a? -map 1:0 -map 2:0") && mkv.contains("-c:s srt"))
    }
}
