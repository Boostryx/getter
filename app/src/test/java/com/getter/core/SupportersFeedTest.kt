package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SupportersFeedTest {

    @Test
    fun readsRecentSupporters() {
        val json = """
            {"updated":"2026-12-10T10:00:00Z",
             "recent":[{"id":"a1","name":"Aarav","day":"2026-12-09"},{"id":"b2","name":null,"day":"2026-12-08"}],
             "wall":["Aarav"]}
        """.trimIndent()
        val list = SupportersFeed.parse(json)
        assertEquals(2, list.size)
        assertEquals(Supporter("a1", "Aarav", LocalDate.of(2026, 12, 9)), list[0])
        assertNull(list[1].name)
    }

    @Test
    fun showsAtMostFive() {
        val items = (1..8).joinToString(",") { """{"id":"$it","name":"N$it","day":"2026-12-0$it"}""" }
        val list = SupportersFeed.parse("""{"recent":[$items]}""")
        assertEquals(SupportersFeed.MAX_SHOWN, list.size)
        assertEquals("N1", list.first().name)
    }

    @Test
    fun oddEntriesAreSkippedOrKeptSafe() {
        val list = SupportersFeed.parse("""{"recent":[5,"x",{"name":"Lin","day":"not a date"},{}]}""")
        assertEquals(2, list.size)
        assertEquals("Lin", list[0].name)
        assertNull(list[0].day)
        assertNull(list[1].name)
        assertTrue(SupportersFeed.parse("""{"wall":[]}""").isEmpty())
    }

    @Test
    fun namesAreCleaned() {
        assertEquals("Priya Sharma", SupportersFeed.cleanName("  Priya \n  Sharma "))
        assertEquals("Abcd", SupportersFeed.cleanName("Ab‮cd"))
        assertEquals("Mia 💜", SupportersFeed.cleanName("Mia 💜"))
        assertEquals("田中 太郎", SupportersFeed.cleanName("田中 太郎"))
        assertNull(SupportersFeed.cleanName("💜💜"))
        assertNull(SupportersFeed.cleanName("   "))
        assertNull(SupportersFeed.cleanName(null))
        assertEquals(30, SupportersFeed.cleanName("x".repeat(80))!!.length)
        // Cutting never splits an emoji in half.
        val cut = SupportersFeed.cleanName("a".repeat(29) + "💜💜")!!
        assertEquals(30, cut.codePointCount(0, cut.length))
    }

    @Test
    fun daysAgoNeverGoesNegative() {
        val today = LocalDate.of(2026, 12, 10)
        assertEquals(0, SupportersFeed.daysAgo(today, today))
        assertEquals(1, SupportersFeed.daysAgo(LocalDate.of(2026, 12, 9), today))
        assertEquals(0, SupportersFeed.daysAgo(LocalDate.of(2026, 12, 11), today))
    }

    @Test
    fun feedbackLinkCarriesOnlyVersionAndDevice() {
        val url = SupporterManager.feedbackFormUrl("https://tally.so/r/abc", "1.0.0", "10", "vivo 1935")
        assertEquals("https://tally.so/r/abc?app_version=1.0.0&android=10&device=vivo%201935", url)
        assertEquals(
            "https://tally.so/r/abc?x=1&app_version=1.0.0&android=10&device=vivo%201935#top",
            SupporterManager.feedbackFormUrl("https://tally.so/r/abc?x=1#top", "1.0.0", "10", "vivo 1935")
        )
        assertEquals("https://tally.so/r/abc?app_version=1.0.0", SupporterManager.feedbackFormUrl("https://tally.so/r/abc", "1.0.0", "", ""))
        assertEquals("", SupporterManager.feedbackFormUrl("", "1.0.0", "10", "x"))
    }

    @Test
    fun deviceNameDoesNotRepeatTheBrand() {
        assertEquals("vivo 1935", SupporterManager.deviceName("vivo", "vivo 1935"))
        assertEquals("samsung SM-A515F", SupporterManager.deviceName("samsung", "SM-A515F"))
        assertEquals("Pixel 8", SupporterManager.deviceName("", "Pixel 8"))
        assertEquals("Google", SupporterManager.deviceName("Google", null))
    }
}
