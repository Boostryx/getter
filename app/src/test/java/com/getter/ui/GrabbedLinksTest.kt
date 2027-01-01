package com.getter.ui

import com.getter.core.leadsToFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GrabbedLinksTest {
    @Test
    fun pagesAreNotFiles() {
        for (page in listOf("https://a.example/", "https://a.example/home", "https://a.example/search?genre=Action", "https://a.example/a.html", "https://a.example/get.php?id=3", "https://a.example/version-1.2")) {
            assertFalse(page, leadsToFile(page))
        }
        for (file in listOf("https://a.example/film.mp4?token=1", "https://a.example/film.srt", "https://a.example/a.7z")) {
            assertTrue(file, leadsToFile(file))
        }
    }
}
