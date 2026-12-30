package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SideFileNameTest {
    @Test
    fun `subtitles take the name the video was saved with`() {
        assertEquals("Film (1).en.srt", sideFileName("Film.en.srt", "Film.mp4", "Film (1).mp4"))
        assertEquals("A. B. (1) (1).zh-Hans.srt", sideFileName("A. B. (1).zh-Hans.srt", "A. B. (1).mkv", "A. B. (1) (1).mkv"))
        assertEquals("Film.en.srt", sideFileName("Film.en.srt", "Film.mp4", "Film.mp4"))
        assertEquals("Other.srt", sideFileName("Other.srt", "Film.mp4", "Film (1).mp4"))
    }
}
