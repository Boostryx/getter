package com.getter.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdBlockEngineTest {
    private val lists = object : BlockedHosts {
        override val version = 1
        override fun judge(host: String) = when {
            host.endsWith("pop-ads.com") -> HostVerdict.AD
            host.endsWith("fast-files.net") || host.endsWith("widgets.io") -> HostVerdict.STRONG_LIST
            else -> HostVerdict.FINE
        }
    }
    private val page = "https://films.example/watch/1"
    private val engine = AdBlockEngine(lists = lists, isGentleSite = { it == "gentle.example" })

    @Test
    fun `pop-up ads are blocked, and pages only a strong list knows can be opened anyway`() {
        assertEquals(NavigationVerdict.BLOCK, engine.judgeNavigation("https://x.pop-ads.com/go?id=1", page))
        assertEquals(NavigationVerdict.BLOCK, engine.judgeNavigation("https://x.pop-ads.com/setup.apk", page))
        assertEquals(NavigationVerdict.OFFER, engine.judgeNavigation("https://dl.fast-files.net/get/abc", page))
        assertEquals(NavigationVerdict.ALLOW, engine.judgeNavigation("https://other.example/", page))
    }

    @Test
    fun `files and streams on servers of a strong list load`() {
        assertEquals(NavigationVerdict.ALLOW, engine.judgeNavigation("https://dl.fast-files.net/abc/Film.MKV?token=1", page))
        for (path in listOf("film/seg-1.ts", "master.m3u8?t=1", "app.apk", "pack.zip")) {
            assertFalse(path, engine.shouldBlockRequest("https://dl.fast-files.net/$path", page))
            assertTrue(path, engine.shouldBlockRequest("https://x.pop-ads.com/$path", page))
        }
        assertTrue(engine.shouldBlockRequest("https://dl.fast-files.net/track.js", page))
        assertTrue(engine.shouldBlockRequest("https://dl.fast-files.net/p.gif", page))
    }

    @Test
    fun `a listed site that was opened on purpose works, but not as part of other pages`() {
        val own = "https://www.widgets.io/home"
        assertFalse(engine.shouldBlockRequest("https://cdn.widgets.io/app.js", own))
        assertEquals(NavigationVerdict.ALLOW, engine.judgeNavigation("https://widgets.io/next", own))
        assertTrue(engine.shouldBlockRequest("https://cdn.widgets.io/app.js", page))
        assertTrue(engine.shouldBlockRequest("https://x.pop-ads.com/a.js", own))
    }

    @Test
    fun `strong lists can be off for a site`() {
        val gentle = "https://gentle.example/"
        assertFalse(engine.shouldBlockRequest("https://dl.fast-files.net/track.js", gentle))
        assertEquals(NavigationVerdict.ALLOW, engine.judgeNavigation("https://dl.fast-files.net/get/abc", gentle))
        assertEquals(NavigationVerdict.BLOCK, engine.judgeNavigation("https://x.pop-ads.com/go", gentle))
    }
}
