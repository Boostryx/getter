package com.getter.media

import com.getter.ui.components.fileTitleOf
import java.time.LocalDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveRecordingTest {
    private fun live(first: Long, count: Int, seconds: Double = 4.0, end: String = "") = HlsParser.parseMedia(
        "#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:$first\n" +
            (0 until count).joinToString("") { "#EXTINF:$seconds,\n${first + it}.ts\n" } + end,
        "https://live.example/list.m3u8"
    )

    @Test
    fun aRunningStreamIsRecordedFromNow() {
        val start = LivePlan.start(listOf(live(100, 10)))
        assertEquals(7, start.single().index)
    }

    @Test
    fun aStreamThatStillHasEverythingIsRecordedFromItsBeginning() {
        assertEquals(0, LivePlan.start(listOf(live(0, 50))).single().index)
        assertEquals(0, LivePlan.start(listOf(live(100, 10, end = "#EXT-X-ENDLIST"))).single().index)
    }

    @Test
    fun theSoundBeginsABitEarlier() {
        val (_, sound) = LivePlan.start(listOf(live(100, 10), live(300, 20, seconds = 2.0)))
        assertEquals(13, sound.index)
        assertEquals(2.0, sound.early, 0.001)
    }

    @Test
    fun onlyNewPiecesAreTaken() {
        assertEquals(listOf(105L, 106L), LivePlan.newPieces(live(100, 7), 104)?.map { it.sequence })
        assertEquals(0, LivePlan.newPieces(live(100, 7), 106)?.size)
        // A list that is a bit old.
        assertEquals(0, LivePlan.newPieces(live(99, 7), 106)?.size)
    }

    @Test
    fun missedPiecesAndANewStreamAreNoticed() {
        assertNull(LivePlan.newPieces(live(200, 7), 104))
        assertNull(LivePlan.newPieces(live(0, 7), 104))
    }

    @Test
    fun theRecordingGoesOnOnlyWithoutAGap() {
        val recording = LiveRecording()
        assertFalse(recording.canGoOn(mapOf("v" to live(100, 10))))
        recording.startSection(mapOf("v" to live(100, 10)))
        assertEquals(106L, recording.last["v"])
        assertTrue(recording.canGoOn(mapOf("v" to live(104, 10))))
        assertFalse(recording.canGoOn(mapOf("v" to live(120, 10))))
        assertFalse(recording.canGoOn(mapOf("v" to live(104, 10), "a" to live(104, 10))))
    }

    @Test
    fun whatWasRecordedIsRemembered() {
        val recording = LiveRecording(soundUrl = "https://live.example/a.m3u8")
        recording.startSection(linkedMapOf("v" to live(100, 10), "a" to live(100, 10)))
        recording.sections[0].parts.getValue("v") += LivePart("v_0_0.ts", null, 1_000, 12.5, isClosed = true)
        recording.sections[0].parts.getValue("a") += LivePart("a_0_0.mp4", "init_1.mp4", 200, 14.0, ready = "a_0_0.ready.ts")
        recording.sections[0].skip = mapOf("a" to 1.5)
        val again = LiveRecording.fromJson(JSONObject(recording.toJson().toString()))
        assertEquals(recording.toJson().toString(), again.toJson().toString())
        assertEquals(1_200L, again.bytes)
        assertEquals(12.5, again.seconds("v"), 0.001)
        assertEquals(recording.last, again.last)
        assertEquals("init_1.mp4", again.sections[0].parts.getValue("a").single().init)
        assertNull(again.sections[0].parts.getValue("v").single().init)
    }

    @Test
    fun soundIsCutToThePicture() {
        assertEquals(listOf(LivePlan.Cut(2.0, 10.0, 10.0)), LivePlan.cutSound(listOf(14.0), 2.0, 10.0))
        // Too short: what follows still begins with its picture.
        assertEquals(listOf(LivePlan.Cut(0.0, 8.0, 10.0)), LivePlan.cutSound(listOf(8.0), 0.0, 10.0))
        assertEquals(
            listOf(null, LivePlan.Cut(1.0, 3.0, 3.0), LivePlan.Cut(0.0, 2.0, 2.0), null),
            LivePlan.cutSound(listOf(2.0, 4.0, 4.0, 4.0), 3.0, 5.0)
        )
    }

    @Test
    fun clocksThatHaveNothingToDoWithEachOtherDontCount() {
        assertEquals(3.2, LivePlan.skipOf(4.0, 3.2, 20.0), 0.001)
        assertEquals(4.0, LivePlan.skipOf(4.0, 95_000.0, 20.0), 0.001)
        assertEquals(4.0, LivePlan.skipOf(4.0, null, 20.0), 0.001)
        assertEquals(0.0, LivePlan.skipOf(0.0, -0.5, 20.0), 0.001)
    }

    @Test
    fun aRecordingIsNamedAfterItsTime() {
        val item = MediaItem("News", "https://live.example/", null, 0.0, emptyList(), "hls", isLive = true)
        val now = LocalDateTime.of(2026, 12, 31, 14, 5)
        assertEquals("News 2026-12-31 14.05", fileTitleOf(item, now))
        assertEquals("News", fileTitleOf(item.copy(isLive = false), now))
        assertEquals("News 2026-12-30", fileTitleOf(item.copy(title = "News 2026-12-30"), now))
    }

    @Test
    fun aStreamOnAPageIsWhatItsOwnListSays() {
        fun format(id: String, audioUrl: String? = null) = MediaFormat(id = id, url = "https://live.example/$id.m3u8", audioUrl = audioUrl, mode = MediaDownloadMode.HLS)
        val item = MediaItem("Cam", "https://live.example/", "https://live.example/p.jpg", 30.0, listOf(format("silent")), "HTML5MediaEmbed")
        val stream = MediaItem("x", "https://live.example/", null, 0.0, listOf(format("v", "https://live.example/a.m3u8")), "hls", isLive = true)
        val merged = MediaExtractor.withStream(item, stream)
        assertEquals("Cam", merged.title)
        assertEquals("HTML5MediaEmbed", merged.extractor)
        assertEquals("https://live.example/a.m3u8", merged.formats.single().audioUrl)
        assertTrue(merged.isLive)
        assertEquals(0.0, merged.durationSec, 0.0)
        assertEquals(30.0, MediaExtractor.withStream(item, stream.copy(isLive = false, durationSec = 28.0)).durationSec, 0.0)
    }

    @Test
    fun theDownloadRemembersThatItRecords() {
        val source = MediaSourceRef("https://live.example/", null, 720, false, isLive = true, recordLimitGb = 0)
        assertEquals(source, MediaSourceRef.decode(source.encode()))
        assertNull(MediaSourceRef.decode(source.copy(isLive = false, recordLimitGb = null).encode())!!.recordLimitGb)
    }
}
