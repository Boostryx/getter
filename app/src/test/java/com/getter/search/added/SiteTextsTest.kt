package com.getter.search.added

import com.getter.search.SearchCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteTextsTest {
    private val template = SiteTemplate {
        when (it) {
            "Keywords" -> "big film"
            "Config.off" -> ""
            "Config.sort" -> "size"
            "Categories" -> listOf("1", "2")
            "True" -> "True"
            else -> null
        }
    }

    private fun render(text: String) = template.render(text)

    @Test
    fun fillsInValuesConditionsAndLoops() {
        assertEquals("plain", render("plain"))
        assertEquals("/s/big film/", render("/s/{{ .Keywords }}/"))
        assertEquals("/s/BIG FILM/", template.render("/s/{{ .Keywords }}/") { it.uppercase() })
        assertEquals("yes", render("{{ if .Keywords }}yes{{ else }}no{{ end }}"))
        assertEquals("no", render("{{ if .Config.off }}yes{{ else }}no{{ end }}"))
        assertEquals("a-c", render("a{{ if .Nothing }}{{ if .Keywords }}b{{ end }}{{ else }}-{{ end }}c"))
        assertEquals("c=1&c=2&", render("{{ range .Categories }}c={{ . }}&{{ end }}"))
        assertEquals("c=1&c=2&", render("{{ range \$i, \$e := .Categories }}c={{ . }}&{{ end }}"))
        assertEquals("1;2", render("""{{ join .Categories ";" }}"""))
        assertEquals("big-film", render("""{{ re_replace .Keywords "\\s" "-" }}"""))
        assertEquals("both", render("""{{ if and (.Keywords) (eq .Config.sort "size") }}both{{ end }}"""))
        assertEquals("off", render("{{ if eq .Config.off .False }}off{{ end }}"))
        assertEquals("size", render("{{ or .Nothing .Config.sort }}"))
        assertEquals("", render("{{ if ne .Config.sort \"size\" }}other{{ else }}{{ end }}"))
    }

    @Test
    fun understandsPatternsWrittenForDotNet() {
        assertEquals("a.b", replacePattern("a[]{b", """[\[\]{]+""", "."))
        assertEquals("x", replacePattern("[(]", """[()[\]]+""", "x"))
        assertEquals("""\p{InCyrillic}+ \{Tags:\d{2,4}\}""", fromDotNet("""\p{IsCyrillic}+ {Tags:\d{2,4}}"""))
        assertEquals("film  2026", replacePattern("фильм film  2026", """[\p{IsCyrillic}]+ """, ""))
        assertEquals("b-a", replacePattern("a b", """(\w) (\w)""", "$2-$1"))
        assertEquals("""cost $ \1 $9""", replacePattern("cost 5", """5""", """$ \1 $9"""))
    }

    @Test
    fun fitsSelectorsToTheReader() {
        assertEquals("""td:contains(it\'s)""", siteSelector("""td:contains("it's")"""))
        assertEquals("""td:not(:contains(\())""", siteSelector("""td:not(:contains("("))"""))
        assertEquals("td:contains( GB)", siteSelector("""td:contains(\00a0GB)"""))
        assertEquals("""a[href^="/x"]""", siteSelector("""a[href^="/x"]"""))
    }

    @Test
    fun readsSizesNumbersAndYears() {
        assertEquals(1_503_238_553L, sizeInBytes("1.4 GB"))
        assertEquals(1_503_238_553L, sizeInBytes("1,4\u00A0ГБ"))
        assertEquals(1_294_991_360L, sizeInBytes("1,235 MiB"))
        assertEquals(1_294_991_360L, sizeInBytes("Size: 1235.0MB, 3 files"))
        assertEquals(3_654_957_056L, sizeInBytes("3654957056"))
        assertEquals(512L, sizeInBytes("512 bytes"))
        assertEquals(-1L, sizeInBytes("unknown"))
        assertEquals(-1L, sizeInBytes(null))
        assertEquals(12_345, countIn("12,345 seeders"))
        assertNull(countIn("-"))
        assertEquals(2026, yearIn("2026-12-26 10:00"))
        assertEquals(2026, yearIn("1798243200"))
        assertNull(yearIn("3 hours ago"))
        assertNull(yearIn("120265"))
    }

    @Test
    fun encodesWhatServersDoNotTake() {
        assertEquals("https://example.org/a%20b/%5B1%5D%7C?q=%F0%9F%98%80%C3%A9&x=%20", safeAddress("https://example.org/a b/[1]|?q=😀é&x=%20"))
        assertEquals("https://example.org/a?b=c#d", safeAddress("https://example.org/a?b=c#d"))
    }

    @Test
    fun knowsWhatIsInATorrent() {
        assertEquals(SearchCategory.VIDEOS, contentsOf("TV/Anime"))
        assertEquals(SearchCategory.BOOKS, contentsOf("Audio/Audiobook"))
        assertEquals(SearchCategory.MUSIC, contentsOf("Audio/MP3"))
        assertEquals(SearchCategory.APPS, contentsOf("PC/Games"))
        assertNull(contentsOf("Other"))
        assertNull(contentsOf(null))
    }

    @Test
    fun knowsBothFormsOfAHash() {
        val hex = "dd8255ecdc7ca55fb0bbf81323d87062db1f6d1c"
        assertEquals(hex, infoHash(hex.uppercase()))
        assertEquals(hex, infoHashIn("magnet:?xt=urn:btih:3WBFL3G4PSSV7MF37AJSHWDQMLNR63I4&dn=x"))
        assertNull(infoHash("no hash"))
        assertTrue(magnetFor(hex, "Big & small").startsWith("magnet:?xt=urn:btih:$hex&dn=Big+%26+small&tr=udp%3A%2F%2F"))
    }
}
