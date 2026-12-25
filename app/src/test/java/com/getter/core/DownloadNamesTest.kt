package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNamesTest {

    @Test
    fun `reserved and hidden characters are replaced or removed`() {
        assertEquals("a_b_c_d_e_.txt", sanitizeFileName("a/b\\c:d*e?.txt"))
        assertEquals("two_words.zip", sanitizeFileName("  two   words.zip "))
        assertEquals("invoice_gpj.exe", sanitizeFileName("invoice_\u202Egpj.exe"))
    }

    @Test
    fun `a name can't leave its folder`() {
        assertEquals("etc_passwd", sanitizeFileName("../../etc/passwd"))
        assertEquals("", sanitizeFileName(".."))
        assertEquals("_.._up.txt", cleanRenameTitle("../../up.txt"))
        assertNull(cleanRenameTitle(" .. "))
    }

    @Test
    fun `long names are cut but keep their extension`() {
        val name = sanitizeFileName("文".repeat(200) + ".mp4")
        assertTrue(name.toByteArray().size <= 210)
        assertTrue(name.endsWith("文.mp4"))
    }

    @Test
    fun `the name comes from the address when there is no title`() {
        assertEquals("My_file.zip", resolveCleanFileName("https://example.com/dir/My%20file.zip?key=1#top", null))
        assertEquals("résumé.pdf", resolveCleanFileName("https://example.com/r%C3%A9sum%C3%A9.pdf", " "))
        assertEquals("100%_real.txt", resolveCleanFileName("https://example.com/100%25_real.txt", null))
        assertEquals("chosen.pdf", resolveCleanFileName("https://example.com/other.zip", "chosen.pdf"))
    }

    @Test
    fun `renaming keeps spaces`() {
        assertEquals("My holiday video.mp4", cleanRenameTitle("  My holiday video.mp4 "))
        assertNull(cleanRenameTitle("a".repeat(241)))
    }

    @Test
    fun `video titles stay readable and are never cut inside an emoji`() {
        assertEquals("Part 1 2 The end", cleanMediaTitle(" Part 1/2: The end. "))
        val cut = cleanMediaTitle("😀".repeat(100))
        assertTrue(cut.toByteArray().size <= 180)
        assertEquals("", cut.replace("😀", ""))
    }
}
