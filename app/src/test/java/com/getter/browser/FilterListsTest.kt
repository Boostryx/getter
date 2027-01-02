package com.getter.browser

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FilterListsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun rules(vararg lines: String) = FilterRules.Builder().apply { lines.forEach(::add) }.build()
    private fun FilterRules.blocks(host: String) = blocks(FilterRules.hashesOf(host))

    @Test
    fun `reads domain lists, hosts files and AdGuard lists`() {
        for (line in listOf("ads.example.com", "*.ads.example.com", "0.0.0.0 ads.example.com", "127.0.0.1\tads.example.com # ads",
            ":: ads.example.com", "||ads.example.com^", "||ads.example.com^|", "||ads.example.com^\$important", "ADS.example.com ", "www.ads.example.com")) {
            val rules = rules(line)
            assertEquals(line, 1, rules.size)
            assertTrue(line, rules.blocks("ads.example.com") && rules.blocks("deep.ads.example.com"))
            assertFalse(line, rules.blocks("example.com") || rules.blocks("badads.example.com") || rules.blocks("com"))
        }
        assertEquals(2, rules("0.0.0.0 a.example.com b.example.com", "a.example.com").size)
    }

    @Test
    fun `rules for parts of a page never block the whole site`() {
        val lines = listOf(
            "example.com##.ad", "example.com#@#.ad", "example.com#?#div:has(.ad)", "example.com#$#body { color: red }", "example.com,other.com##.ad",
            "||example.com^\$third-party", "||example.com^\$domain=other.com", "||example.com^\$script,important", "||example.com/ads/", "||example.com^ads",
            "||example.com", "|https://example.com", "/ads/*", "example.com/banner", "@@example.com", "! example.com", "# example.com", "example",
            "0.0.0.0 0.0.0.0", "127.0.0.1 localhost", "[Adblock Plus 2.0]", "127.0.0.1", "||*.example.com^", "ex ample.com", "192.168.1.1", ""
        )
        for (line in lines) assertEquals(line, 0, rules(line).size)
    }

    @Test
    fun `an exception wins over the block of its parent domain`() {
        val rules = rules("||example.com^", "@@||good.example.com^|", "||bad.good.example.com^")
        assertTrue(rules.blocks("example.com") && rules.blocks("x.example.com") && rules.blocks("bad.good.example.com"))
        assertFalse(rules.blocks("good.example.com") || rules.blocks("x.good.example.com"))
    }

    @Test
    fun `a list keeps its name and survives being saved`() {
        val builder = FilterRules.Builder()
        listOf("[Adblock Plus]", "! Title: My list ", "! Title: Other", "||a.com^", "@@||b.a.com^").forEach(builder::add)
        assertEquals("My list", builder.title)
        val file = File(folder.root, "list.bin")
        builder.build().write(file)
        val read = FilterRules.read(file)
        assertTrue(read.size == 1 && read.blocks("a.com") && !read.blocks("b.a.com"))
        file.writeBytes(file.readBytes().dropLast(3).toByteArray())
        assertThrows(IOException::class.java) { FilterRules.read(file) }
        assertEquals(listOf("list.bin"), folder.root.list()!!.toList())
    }

    @Test
    fun `the chosen lists come back, and a changed backup can't do harm`() {
        val mine = FilterListState(FilterList("added-x", "Mine", "https://example.com/a.txt"), isOn = true)
        val text = FilterLists.writeChoice(FilterLists.catalog.map { FilterListState(it, it.id == "hagezi-pro") } + mine)
        val (on, added) = FilterLists.readChoice(text)
        assertEquals(setOf("hagezi-pro", "added-x"), on)
        assertEquals(listOf("Mine" to "https://example.com/a.txt"), added.map { it.name to it.url })
        assertEquals(setOf("hagezi-popupads") to emptyList<FilterList>(), FilterLists.readChoice("nonsense"))
        // Chosen before the list of pop-up ads was there.
        assertEquals(setOf("hagezi-popupads", "oisd-big"), FilterLists.readChoice("""{"on":["oisd-big"],"added":[]}""").first)
        val bad = FilterLists.readChoice("""{"added":[{"id":"../../x","url":"https://a.com/l"},{"url":"file:///data/x"},5]}""").second
        assertEquals(1, bad.size)
        assertTrue(bad.single().id, Regex("added-[0-9a-f]+").matches(bad.single().id))
    }

    @Test
    fun `links people copy are turned into the list's address`() {
        val raw = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/pro.txt"
        assertEquals(raw, FilterLists.listAddress(" https://github.com/hagezi/dns-blocklists/blob/main/adblock/pro.txt "))
        assertEquals(raw, FilterLists.listAddress(raw))
        assertEquals(raw, FilterLists.listAddress("GitHub.com/hagezi/dns-blocklists/blob/main/adblock/pro.txt"))
        assertEquals("https://example.com/list.txt", FilterLists.listAddress("example.com/list.txt"))
        val mirror = "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@main/adblock/pro.txt"
        assertEquals(mirror, FilterLists.mirrorOf(raw))
        assertEquals(mirror, FilterLists.mirrorOf(raw.replace("/main/", "/refs/heads/main/")))
        assertNull(FilterLists.mirrorOf("https://example.com/list.txt"))
        for (text in listOf("", "hello", "two words.com", "ftp://example.com/a", "file:///sdcard/a.txt")) assertNull(text, FilterLists.listAddress(text))
    }

    @Test
    fun `lists of one family are marked and every list is explained`() {
        assertEquals(FilterLists.catalog.size, FilterLists.catalog.map { it.id }.toSet().size)
        assertTrue(FilterLists.catalog.all { !it.isAdded && it.url.startsWith("https://") })
        assertEquals(setOf("oisd", "hagezi", null), FilterLists.catalog.map { it.family }.toSet())
    }

    @Test
    fun `the list that comes with the app is complete and has no download sites`() {
        val lines = File("src/main/assets/filters/popup_ads.txt").readLines()
        val rules = rules(*lines.toTypedArray())
        assertTrue("${rules.size}", rules.size > 50_000)
        assertTrue(FilterLists.listDate(lines.asSequence()) > 1_760_000_000_000)
        for (host in listOf("mediafire.com", "pixeldrain.com", "gofile.io", "mega.nz", "github.com", "archive.org", "b-cdn.net", "cloudfront.net", "r2.dev")) {
            assertFalse(host, rules.blocks(host))
        }
    }
}
