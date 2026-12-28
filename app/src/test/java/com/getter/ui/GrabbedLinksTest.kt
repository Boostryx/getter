package com.getter.ui

import com.getter.core.DownloadCategory
import com.getter.core.leadsToFile
import com.getter.ui.components.GrabbedLinkItem
import com.getter.ui.components.linksToTick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GrabbedLinksTest {
    private fun link(url: String) = GrabbedLinkItem(
        url, url, DownloadCategory.GENERAL, extension = url.substringAfterLast('.'), isFile = leadsToFile(url)
    )

    @Test
    fun pagesAreNotFiles() {
        for (page in listOf("https://a.example/", "https://a.example/home", "https://a.example/search?genre=Action", "https://a.example/a.html", "https://a.example/get.php?id=3", "https://a.example/version-1.2")) {
            assertFalse(page, leadsToFile(page))
        }
        for (file in listOf("https://a.example/film.mp4?token=1", "https://a.example/film.srt", "https://a.example/a.7z")) {
            assertTrue(file, leadsToFile(file))
        }
    }

    @Test
    fun ticksFilesAndPicturesOnlyWithoutOtherFiles() {
        val page = link("https://a.example/home")
        val picture = link("https://a.example/logo.png")
        val archive = link("https://a.example/data.zip")
        assertEquals(setOf(archive.url), linksToTick(listOf(page, picture, archive)))
        assertEquals(setOf(picture.url), linksToTick(listOf(page, picture)))
        assertEquals(emptySet<String>(), linksToTick(listOf(page)))
    }
}
