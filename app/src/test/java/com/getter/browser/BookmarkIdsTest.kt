package com.getter.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkIdsTest {

    @Test
    fun `restored bookmarks never share an id`() {
        val restored = listOf(bookmark("a"), bookmark("b"), bookmark("b"), bookmark("c"))
        val added = TabManager.withFreeIds(listOf("a"), restored)
        assertEquals(5, (added.map { it.id } + "a").toSet().size)
        assertEquals(restored.map { it.url }, added.map { it.url })
        assertEquals(listOf("b", "c"), listOf(added[1].id, added[3].id))
    }

    private var count = 0
    private fun bookmark(id: String) = BrowserBookmark(id = id, title = id, url = "https://example.com/${count++}")
}
