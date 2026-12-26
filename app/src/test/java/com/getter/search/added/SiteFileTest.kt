package com.getter.search.added

import com.getter.search.SearchCategory
import com.getter.search.SearchException
import com.getter.search.SearchProblem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Site files for made-up sites, in the format of Jackett and Prowlarr. */
class SiteFileTest {
    private val source = AddedSource("site:example", "Example", isServer = false)
    private val hash = "0123456789abcdef0123456789abcdef01234567"

    private fun siteFile(search: String, more: String = "", path: String = "find/{{ .Keywords }}/{{ .Config.sort }}/") = """
        |id: example
        |name: Example
        |type: public
        |links:
        |  - https://example.org/
        |  - https://mirror.example.org/
        |caps:
        |  categorymappings:
        |    - {id: 1, cat: Movies/HD, desc: Films}
        |    - {id: 2, cat: Audio, desc: Music}
        |settings:
        |  - name: sort
        |    type: select
        |    default: seeders
        |  - name: old
        |    type: checkbox
        |    default: false
        |$more
        |search:
        |  paths:
        |    - path: "$path"
        |$search
    """.trimMargin()

    private val rows = """
        |  keywordsfilters:
        |    - name: re_replace
        |      args: ["\\s+", " "]
        |  rows:
        |    selector: table > tbody > tr:has(a.name)
        |  fields:
        |    category:
        |      selector: a.kind
        |      attribute: href
        |      filters:
        |        - name: querystring
        |          args: cat
        |    title:
        |      selector: a.name
        |      remove: span
        |    details:
        |      selector: a.name
        |      attribute: href
        |    download:
        |      selector: a[href$=".torrent"], a[href^="magnet:"]
        |      attribute: href
        |      optional: true
        |    size:
        |      selector: td:nth-child(3)
        |    date:
        |      selector: td:nth-child(4)
        |    seeders:
        |      selector: td:contains("up")
    """.trimMargin()

    private val page = """
        <table><tbody>
        <tr><td><a class="kind" href="/browse?cat=1">Films</a></td>
          <td><a class="name" href="/torrent/7/open-film">Open <span>new</span> Film</a> <a href="/get/7.torrent">get</a></td>
          <td>1.5 GB</td><td>26 Dec 2026</td><td>1,234 up</td></tr>
        <tr><td><a class="kind" href="/browse?cat=2">Music</a></td>
          <td><a class="name" href="/torrent/8/song">A Song</a> <a href="magnet:?xt=urn:btih:$hash&amp;dn=song">m</a></td>
          <td>7,5 МБ</td><td>yesterday</td><td>0 up</td></tr>
        <tr><td>An advert</td></tr>
        </tbody></table>
    """.trimIndent()

    private fun search(file: SiteFile, query: String, answer: String, asked: MutableList<SiteRequest> = ArrayList()) = runBlocking {
        file.search(source, query, "https://example.org/") { request ->
            asked += request
            SiteAnswer(request.url, answer)
        }
    }

    @Test
    fun readsAPageOfResults() {
        val file = SiteFile.read(siteFile(rows))!!
        val asked = ArrayList<SiteRequest>()
        val (film, song) = search(file, "open  film", page, asked)

        assertEquals("https://example.org/find/open+film/seeders/", asked.single().url)
        assertEquals("Open Film", film.title)
        assertEquals("https://example.org/torrent/7/open-film", film.pageUrl)
        assertEquals("https://example.org/get/7.torrent", film.files.single().url)
        assertTrue(film.files.single().isTorrent)
        assertEquals(1_610_612_736L, film.sizeBytes)
        assertEquals(1234, film.seeders)
        assertEquals(2026, film.year)
        assertEquals(SearchCategory.VIDEOS, film.contents)

        assertEquals(hash, song.sourceKey)
        assertTrue(song.files.single().url.startsWith("magnet:?xt=urn:btih:$hash"))
        assertEquals(7_864_320L, song.sizeBytes)
        assertEquals(0, song.seeders)
        assertNull(song.year)
        assertEquals(SearchCategory.MUSIC, song.contents)
    }

    @Test
    fun readsJsonWithSeveralTorrentsInEachResult() {
        val file = SiteFile.read(
            siteFile(
                """
                |  inputs:
                |    q: "{{ .Keywords }}"
                |    empty: "{{ .Config.none }}"
                |  rows:
                |    selector: data.films
                |    attribute: torrents
                |    multiple: true
                |    count:
                |      selector: data.count
                |  fields:
                |    title:
                |      selector: ..name
                |    title|append:
                |      selector: quality
                |      filters:
                |        - name: prepend
                |          args: " "
                |    category:
                |      text: 1
                |    infohash:
                |      selector: hash
                |    size:
                |      selector: bytes
                |    date:
                |      selector: added
                |    seeders:
                |      selector: seeds
                """.trimMargin().replace("    - path", "    - path"),
                path = "api"
            ).replace("""    - path: "api"""", "    - path: api\n      response:\n        type: json")
        )!!
        val asked = ArrayList<SiteRequest>()
        val json = """{"data":{"count":1,"films":[{"name":"Film","torrents":[
            {"quality":"720p","hash":"$hash","bytes":1000000,"added":1798243200,"seeds":3},
            {"quality":"1080p","hash":"${hash.reversed()}","bytes":2000000,"added":1798243200,"seeds":9}]},{"name":"None yet","torrents":null}]}}"""
        val results = search(file, "a b", json, asked)

        assertEquals("https://example.org/api?q=a+b", asked.single().url)
        assertEquals(listOf("Film 720p", "Film 1080p"), results.map { it.title })
        assertEquals(listOf(3, 9), results.map { it.seeders })
        assertEquals(2026, results.first().year)
        assertTrue(results.first().files.single().url.startsWith("magnet:?xt=urn:btih:$hash&dn=Film+720p&tr="))
        assertEquals(0, search(file, "a", """{"data":{"count":0,"films":[{"name":"No results","torrents":[]}]}}""").size)
    }

    @Test
    fun findsATorrentOnItsSecondPage() = runBlocking {
        val more = """
            |download:
            |  selectors:
            |    - selector: a.none
            |      attribute: href
            |    - selector: a.magnet
            |      attribute: href
        """.trimMargin()
        val file = SiteFile.read(siteFile(rows, more))!!
        val film = search(file, "film", page).first()
        assertTrue(film.files.isEmpty())
        assertEquals("https://example.org/get/7.torrent", film.linkPage)

        val magnet = "magnet:?xt=urn:btih:$hash"
        suspend fun behind(answer: SiteAnswer) = file.torrentBehind(film.linkPage!!, film.title, "https://example.org/") { answer }
        assertEquals(magnet, behind(SiteAnswer(film.linkPage!!, """<a class="magnet" href="$magnet">get</a>""")))
        assertEquals("https://example.org/dl/7", behind(SiteAnswer(film.linkPage!!, """<a class="magnet" href="/dl/7">get</a>""")))
        assertEquals(magnet, behind(SiteAnswer(magnet, "")))
        assertNull(behind(SiteAnswer(film.linkPage!!, """<a class="magnet" href="javascript:void(0)">get</a>""")))
    }

    @Test
    fun usesTheHashOnASecondPage() = runBlocking {
        val more = """
            |download:
            |  before:
            |    path: info
            |    inputs:
            |      id: '{{ re_replace .DownloadUri.AbsolutePath "/get/" "" }}'
            |  infohash:
            |    usebeforeresponse: true
            |    hash:
            |      selector: ":root"
            |      filters:
            |        - name: regexp
            |          args: "([a-f0-9]{40})"
            |    title:
            |      selector: ":root"
            |      filters:
            |        - name: regexp
            |          args: "name: (\\w+)"
        """.trimMargin()
        val asked = ArrayList<String>()
        val magnet = SiteFile.read(siteFile(rows, more))!!.torrentBehind("https://example.org/get/7.torrent", "Film", "https://example.org/") {
            asked += it.url
            SiteAnswer(it.url, "name: Better hash: $hash")
        }
        assertEquals(listOf("https://example.org/info?id=7.torrent"), asked)
        assertTrue(magnet!!.startsWith("magnet:?xt=urn:btih:$hash&dn=Better&tr="))
    }

    @Test
    fun asksForSeveralPagesUnlessTheSiteWantsAPause() {
        val paths = "\n    - path: \"two?q={{ .Keywords }}\"\n    - path: \"two?q={{ .Keywords }}\"\n  headers:\n    x-asked-by: [me]\n"
        fun asked(more: String): List<SiteRequest> {
            val requests = ArrayList<SiteRequest>()
            search(SiteFile.read(siteFile(paths.trimEnd().drop(1) + "\n" + rows, more, path = "one"))!!, "é", page, requests)
            return requests
        }
        assertEquals(setOf("https://example.org/one", "https://example.org/two?q=%C3%A9"), asked("").map { it.url }.toSet())
        assertEquals("https://example.org/two?q=%E9", asked("encoding: ISO-8859-1").last { "two" in it.url }.url)
        assertEquals(listOf("https://example.org/one"), asked("requestDelay: 2").map { it.url })
        assertEquals("me", asked("").first().headers["x-asked-by"])
    }

    @Test
    fun oneFailedPageDoesNotHideTheOthers() = runBlocking {
        val file = SiteFile.read(siteFile("    - path: two\n$rows", path = "one"))!!
        val results = file.search(source, "film", "https://example.org/") {
            if ("one" in it.url) throw SearchException(SearchProblem.BUSY) else SiteAnswer(it.url, page)
        }
        assertEquals(2, results.size)
        try {
            file.search(source, "film", "https://example.org/") { throw SearchException(SearchProblem.HUMAN_CHECK) }
            fail()
        } catch (e: SearchException) {
            assertEquals(SearchProblem.HUMAN_CHECK, e.problem)
        }
    }

    @Test
    fun aMistakeInAFileIsAProblemOfThatSource() {
        val broken = SiteFile.read(siteFile(rows.replace("tr:has(a.name)", "tr:has(((")))!!
        try {
            search(broken, "film", page)
            fail()
        } catch (e: SearchException) {
            assertEquals(SearchProblem.FAILED, e.problem)
        }
    }

    @Test
    fun knowsWhatIsNotASiteFile() {
        assertNull(SiteFile.read(""))
        assertNull(SiteFile.read("hello"))
        assertNull(SiteFile.read("name: something else\nsteps: [1, 2]"))
        assertNull(SiteFile.read("a: [unclosed"))
        assertNull(SiteFile.read("!!javax.script.ScriptEngineManager [x]"))
        // Without an address there is nothing to search.
        assertNull(SiteFile.read(siteFile(rows).replace("https://", "file://")))
    }

    @Test
    fun knowsSitesForMembers() {
        assertFalse(SiteFile.read(siteFile(rows))!!.needsAccount)
        assertTrue(SiteFile.read(siteFile(rows).replace("type: public", "type: private"))!!.needsAccount)
        assertTrue(SiteFile.read(siteFile(rows).replace("name: old", "name: password"))!!.needsAccount)
    }
}
