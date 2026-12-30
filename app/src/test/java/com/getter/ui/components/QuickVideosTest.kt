package com.getter.ui.components

import com.getter.media.MediaDownloadMode
import com.getter.media.MediaExtractor.Outcome
import com.getter.media.MediaFormat
import com.getter.media.MediaItem
import com.getter.media.MediaPlaylist
import com.getter.media.MediaSound
import com.getter.media.PreferredQuality
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class QuickVideosTest {
    private fun format(height: Int, sounds: List<MediaSound> = emptyList()) = MediaFormat(
        "f$height", "https://v.example/$height", mode = MediaDownloadMode.HLS, height = height, vcodec = "avc1", acodec = "mp4a", sounds = sounds
    )

    private fun item(title: String, extractor: String, vararg formats: MediaFormat, isLive: Boolean = false) =
        MediaItem(title, "https://p.example/", null, 500.0, formats.toList(), extractor, isLive = isLive)

    private fun choice(vararg items: MediaItem, quality: PreferredQuality = PreferredQuality.P1080, sounds: List<String> = emptyList()) =
        quickChoice(Outcome(items.toList(), emptyList()), quality, sounds)

    private val film = item("Film", "SomeSite", format(1080), format(720))

    @Test
    fun `the preferred quality of the only video is taken`() {
        assertEquals("f1080", choice(film)?.format?.id)
        assertEquals("f720", choice(film, quality = PreferredQuality.P720)?.format?.id)
        assertNull(choice(film, quality = PreferredQuality.P480))
    }

    @Test
    fun `previews and ads don't matter when the site names its video`() {
        val preview = item("Preview", "page", format(1080))
        assertEquals("Film", choice(film, preview, preview)?.item?.title)
        assertEquals("Film", choice(preview, film)?.item?.title)
        assertNull(choice(preview, item("Other", "hls", format(1080))))
        assertNull(choice(film, item("Second", "SomeSite", format(1080))))
        assertNull(choice(preview, item("Found", "HTML5MediaEmbed", format(1080))))
    }

    @Test
    fun `only the user can answer for playlists, live streams and pages without a video`() {
        assertNull(choice())
        assertNull(choice(item("Now", "SomeSite", format(1080), isLive = true)))
        assertNull(choice(item("", "SomeSite", format(1080))))
        val list = MediaPlaylist(title = "List", pageUrl = "https://p.example/", uploader = null, entries = emptyList(), truncated = false)
        assertNull(quickChoice(Outcome(listOf(film), emptyList(), list), PreferredQuality.P1080, emptyList()))
    }

    @Test
    fun `the remembered language is used`() {
        val dubbed = item("Film", "SomeSite", format(1080, listOf(MediaSound("en", url = "https://v.example/en"), MediaSound("de", url = "https://v.example/de"))))
        assertEquals(listOf("de"), choice(dubbed, sounds = listOf("de"))?.format?.pickedSounds?.map { it.lang })
        assertEquals(emptyList<MediaSound>(), choice(dubbed)?.format?.pickedSounds)
    }

    private val early = Outcome(listOf(item("Early", "hls", format(1080))), emptyList())
    private val complete = Outcome(listOf(film), emptyList())
    private val nothing = Outcome(emptyList(), emptyList())

    @Test
    fun `a site that answers in time is waited for`() = runBlocking {
        assertSame(complete, outcomeToUse(async { delay(50); complete }, MutableStateFlow(early), 5_000) { true })
        assertSame(complete, outcomeToUse(async { complete }, MutableStateFlow(null), 0) { true })
    }

    @Test
    fun `a slow or failing site doesn't hold up what was already found`() = runBlocking {
        val never = CompletableDeferred<Outcome>()
        assertSame(early, outcomeToUse(never, MutableStateFlow(early), 50) { true })
        assertSame(early, outcomeToUse(async { delay(20); nothing }, MutableStateFlow(early), 5_000) { true })
    }

    @Test
    fun `what was found early is not used when it doesn't fit`() = runBlocking {
        assertSame(complete, outcomeToUse(async { delay(100); complete }, MutableStateFlow(early), 0) { false })
        assertSame(nothing, outcomeToUse(async { nothing }, MutableStateFlow(null), 0) { true })
    }
}
