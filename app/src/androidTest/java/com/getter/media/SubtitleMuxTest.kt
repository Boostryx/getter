package com.getter.media

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Puts subtitles into a short video with the app's own FFmpeg. Needs a phone, tablet or emulator, but no internet. */
@RunWith(AndroidJUnit4::class)
class SubtitleMuxTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.cacheDir, "subtitle-test")
    private val video = File(folder, "video.ts")
    private val english = "1\n00:00:01,000 --> 00:00:02,000\nHello there\n"
    private val hindi = "WEBVTT\n\n00:01.500 --> 00:02.500\nनमस्ते\n"

    @Before
    fun makeVideo() {
        folder.deleteRecursively()
        folder.mkdirs()
        val (code, log) = ffmpeg(
            "-f", "lavfi", "-i", "testsrc=d=3:s=160x90:r=10", "-f", "lavfi", "-i", "sine=d=3",
            "-c:v", "mpeg4", "-c:a", "aac", "-f", "mpegts", video.absolutePath
        )
        assertEquals(log, 0, code)
    }

    @After
    fun clean() {
        folder.deleteRecursively()
    }

    @Test
    fun subtitlesAreInTheSavedVideo() {
        for (ext in listOf("mp4", "mkv")) {
            var leftOut = false
            val saved = runBlocking {
                MediaMuxer.mux(context, video, emptyList(), File(folder, "saved.$ext"), listOf(file("en", "srt", english), file("hi", "vtt", hindi))) { leftOut = true }
            }
            assertEquals(false, leftOut)
            assertEquals("saved.$ext", saved.name)
            assertTrue(textOf(saved, 0).contains("Hello there"))
            assertTrue(textOf(saved, 1).contains("नमस्ते"))
        }
    }

    @Test
    fun brokenSubtitlesDoNotCostTheVideo() {
        var leftOut = false
        val saved = runBlocking {
            MediaMuxer.mux(context, video, emptyList(), File(folder, "saved.mp4"), listOf(file("en", "srt", "\u0000\u0001 not subtitles"))) { leftOut = true }
        }
        assertTrue(leftOut)
        assertTrue(saved.length() > 0)
        assertEquals(0, ffmpeg("-i", saved.absolutePath, "-map", "0:v:0", "-f", "null", "-").first)
    }

    @Test
    fun allPickedLanguagesAreInTheSavedVideo() {
        val dub = File(folder, "dub.m4a")
        assertEquals(0, ffmpeg("-f", "lavfi", "-i", "sine=f=880:d=3", "-c:a", "aac", dub.absolutePath).first)
        val sounds = listOf(SoundTrack(dub, MediaSound("de")), SoundTrack(null, MediaSound("en")))
        for (ext in listOf("mp4", "mkv")) {
            val saved = runBlocking { MediaMuxer.mux(context, video, sounds, File(folder, "two.$ext"), listOf(file("en", "srt", english))) }
            val log = ffmpegInfo(saved)
            val tracks = log.lines().filter { "Stream #" in it && "Audio:" in it }
            assertEquals(log, 2, tracks.size)
            assertTrue(log, "(ger)" in tracks[0] || "(deu)" in tracks[0])
            assertTrue(log, "(eng)" in tracks[1])
            assertTrue(textOf(saved, 0).contains("Hello there"))
        }
    }

    private fun ffmpegInfo(file: File): String = runBlocking { MediaRuntime.runFfmpeg(context, listOf("-hide_banner", "-i", file.absolutePath)) }.second

    private fun file(lang: String, ext: String, text: String) =
        SubtitleFile(File(folder, "$lang.$ext").apply { writeText(text) }, MediaSubtitle(lang))

    private fun textOf(saved: File, track: Int): String {
        val text = File(folder, "text.srt")
        val (code, log) = ffmpeg("-i", saved.absolutePath, "-map", "0:s:$track", text.absolutePath)
        assertEquals(log, 0, code)
        return text.readText()
    }

    private fun ffmpeg(vararg args: String): Pair<Int, String> =
        runBlocking { MediaRuntime.runFfmpeg(context, listOf("-y", "-nostdin", "-loglevel", "error") + args) }
}
