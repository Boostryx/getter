package com.getter.browser

import com.getter.core.BrowserSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSuggestionsTest {
    @Test
    fun parsesOpenSearchFormat() {
        val json = """["kotl",["kotlin","kotlin flow","Kotlin","kotl"],[],{"google:suggesttype":["QUERY"]}]"""
        assertEquals(listOf("kotlin", "kotlin flow"), SearchSuggestions.parse(json, "kotl"))
    }

    @Test
    fun parsesDuckDuckGoPhraseObjects() {
        val json = """[{"phrase":"android webview"},{"phrase":"android studio"},{"phrase":""}]"""
        assertEquals(listOf("android webview", "android studio"), SearchSuggestions.parse(json, "android"))
    }

    @Test
    fun dropsBlankRepeatedAndControlCharacterEntriesAndRespectsLimit() {
        val json = """["q",["a"," ","b","B","c\u0007","d","e","f","g","h"]]"""
        assertEquals(listOf("a", "b", "d"), SearchSuggestions.parse(json, "q", limit = 3))
    }

    @Test
    fun malformedRepliesGiveNothing() {
        assertTrue(SearchSuggestions.parse("<html>blocked</html>", "x").isEmpty())
        assertTrue(SearchSuggestions.parse("{\"a\":1}", "x").isEmpty())
        assertTrue(SearchSuggestions.parse("", "x").isEmpty())
    }

    @Test
    fun neverFetchesInIncognitoForUrlsOrWhenDisabled() {
        assertTrue(SearchSuggestions.shouldFetch("weather", isIncognito = false, enabled = true, looksLikeUrl = false))
        assertFalse(SearchSuggestions.shouldFetch("weather", isIncognito = true, enabled = true, looksLikeUrl = false))
        assertFalse(SearchSuggestions.shouldFetch("bank.example.com/acct", isIncognito = false, enabled = true, looksLikeUrl = true))
        assertFalse(SearchSuggestions.shouldFetch("weather", isIncognito = false, enabled = false, looksLikeUrl = false))
        assertFalse(SearchSuggestions.shouldFetch("   ", isIncognito = false, enabled = true, looksLikeUrl = false))
    }

    @Test
    fun suggestUrlEncodesQueryPerEngine() {
        assertEquals(
            "https://suggestqueries.google.com/complete/search?client=firefox&oe=utf-8&q=a+b%26c",
            SearchSuggestions.suggestUrl(BrowserSearchEngine.GOOGLE, " a b&c ")
        )
        assertEquals("https://duckduckgo.com/ac/?type=list&q=x", SearchSuggestions.suggestUrl(BrowserSearchEngine.DUCKDUCKGO, "x"))
    }
}

class ScrollCollapseTrackerTest {
    private fun tracker() = ScrollCollapseTracker(collapseThresholdPx = 80f, expandThresholdPx = 40f, cooldownMs = 200L)

    @Test
    fun smallJitterNeverCollapses() {
        val t = tracker()
        var now = 1_000L
        repeat(20) { i ->
            val dy = if (i % 2 == 0) 30 else -30
            assertNull(t.onScroll(dy, atTop = false, atBottom = false, nowMs = now))
            now += 16
        }
        assertFalse(t.collapsed)
    }

    @Test
    fun collapsesAfterThresholdAndExpandsOnScrollUp() {
        val t = tracker()
        assertNull(t.onScroll(50, atTop = false, atBottom = false, nowMs = 1_000))
        assertEquals(true, t.onScroll(40, atTop = false, atBottom = false, nowMs = 1_016))
        // Inside the cooldown nothing changes, even a big move up.
        assertNull(t.onScroll(-100, atTop = false, atBottom = false, nowMs = 1_100))
        assertNull(t.onScroll(-30, atTop = false, atBottom = false, nowMs = 1_300))
        assertEquals(false, t.onScroll(-15, atTop = false, atBottom = false, nowMs = 1_316))
    }

    @Test
    fun directionChangeRestartsCounting() {
        val t = tracker()
        assertNull(t.onScroll(70, atTop = false, atBottom = false, nowMs = 1_000))
        assertNull(t.onScroll(-5, atTop = false, atBottom = false, nowMs = 1_016))
        assertNull(t.onScroll(70, atTop = false, atBottom = false, nowMs = 1_032))
        assertEquals(true, t.onScroll(20, atTop = false, atBottom = false, nowMs = 1_048))
    }

    @Test
    fun topAndBottomAlwaysShowTheToolbars() {
        val t = tracker()
        assertEquals(true, t.onScroll(200, atTop = false, atBottom = false, nowMs = 1_000))
        assertEquals(false, t.onScroll(5, atTop = false, atBottom = true, nowMs = 1_010))
        assertEquals(true, t.onScroll(200, atTop = false, atBottom = false, nowMs = 2_000))
        assertEquals(false, t.onScroll(-5, atTop = true, atBottom = false, nowMs = 2_010))
        assertNull(t.reset(3_000))
    }
}

class BookmarkUrlsTest {
    @Test
    fun normalizesSchemeHostDefaultPortSlashAndFragment() {
        assertEquals("https://example.com", BookmarkUrls.normalize("HTTPS://Example.COM/"))
        assertEquals("https://example.com", BookmarkUrls.normalize("https://example.com:443/#top"))
        assertEquals("http://example.com:8080/a/B?x=1", BookmarkUrls.normalize(" http://user@EXAMPLE.com:8080/a/B?x=1#frag "))
        assertEquals("https://[::1]:8443/p", BookmarkUrls.normalize("https://[::1]:8443/p"))
        assertNull(BookmarkUrls.normalize("about:newtab"))
        assertNull(BookmarkUrls.normalize("ftp://example.com"))
    }

    @Test
    fun equivalentAddressesMatch() {
        val stored = setOf("https://news.example.org/story", "https://example.com").mapNotNull { BookmarkUrls.normalize(it) }.toSet()
        assertTrue(BookmarkUrls.normalize("https://NEWS.example.org/story#comments") in stored)
        assertTrue(BookmarkUrls.normalize("https://example.com/") in stored)
        assertFalse(BookmarkUrls.normalize("https://example.com/other") in stored)
    }
}

class TabListOpsTest {
    private fun tab(id: String, url: String = "https://$id.example", parent: String? = null) =
        BrowserTab(id = id, url = url, title = id, parentTabId = parent)

    @Test
    fun closingTheActiveTabAndUndoingRestoresPositionAndSelection() {
        val tabs = listOf(tab("a"), tab("b"), tab("c"))
        val (closed, snapshot) = TabListOps.close(tabs, tabs[1], "b") { tab("blank", BrowserTab.NEW_TAB_URL) }!!
        assertEquals(listOf("a", "c"), closed.tabs.map { it.id })
        assertEquals("c", closed.activeTab.id)
        assertEquals(1, snapshot.index)

        val restored = TabListOps.restore(closed.tabs, closed.activeTab, snapshot)!!
        assertEquals(listOf("a", "b", "c"), restored.tabs.map { it.id })
        assertEquals("b", restored.activeTab.id)
        assertEquals("https://b.example", restored.activeTab.url)
    }

    @Test
    fun closingABackgroundTabKeepsTheActiveOne() {
        val tabs = listOf(tab("a"), tab("b"), tab("c"))
        val (closed, snapshot) = TabListOps.close(tabs, tabs[2], "a") { tab("blank", BrowserTab.NEW_TAB_URL) }!!
        assertEquals("c", closed.activeTab.id)
        val restored = TabListOps.restore(closed.tabs, closed.activeTab, snapshot)!!
        assertEquals(listOf("a", "b", "c"), restored.tabs.map { it.id })
        assertEquals("c", restored.activeTab.id)
    }

    @Test
    fun closingTheActiveChildReturnsToItsParent() {
        val tabs = listOf(tab("p"), tab("x"), tab("child", parent = "p"))
        val (closed, _) = TabListOps.close(tabs, tabs[2], "child") { tab("blank", BrowserTab.NEW_TAB_URL) }!!
        assertEquals("p", closed.activeTab.id)
    }

    @Test
    fun undoingTheLastTabRemovesTheUnusedBlankReplacement() {
        val only = listOf(tab("solo"))
        val (closed, snapshot) = TabListOps.close(only, only[0], "solo") { tab("blank", BrowserTab.NEW_TAB_URL) }!!
        assertEquals(listOf("blank"), closed.tabs.map { it.id })
        assertEquals("blank", snapshot.replacementTabId)
        val restored = TabListOps.restore(closed.tabs, closed.activeTab, snapshot)!!
        assertEquals(listOf("solo"), restored.tabs.map { it.id })
        assertEquals("solo", restored.activeTab.id)
    }

    @Test
    fun undoKeepsTheReplacementOnceItWasUsedAndRefusesDuplicates() {
        val only = listOf(tab("solo"))
        val (closed, snapshot) = TabListOps.close(only, only[0], "solo") { tab("blank", BrowserTab.NEW_TAB_URL) }!!
        val used = closed.tabs.map { it.copy(url = "https://used.example") }
        val restored = TabListOps.restore(used, used[0], snapshot)!!
        assertEquals(listOf("solo", "blank"), restored.tabs.map { it.id })
        assertNull(TabListOps.restore(restored.tabs, restored.activeTab, snapshot))
        assertNotNull(restored.tabs.firstOrNull { it.id == "solo" })
        assertNull(TabListOps.close(used, used[0], "missing") { tab("z") })
    }
}
