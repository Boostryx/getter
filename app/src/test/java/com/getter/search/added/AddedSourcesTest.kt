package com.getter.search.added

import com.getter.search.FreeMark
import com.getter.search.SearchCategory
import com.getter.search.SearchProblem
import com.getter.search.SearchResult
import com.getter.search.SearchSourceId
import com.getter.search.mergeResults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddedSourcesTest {
    private val server = AddedSource("server:http://192.168.1.5:9117/x", "Jackett", isServer = true, link = "http://192.168.1.5:9117/x", apiKey = "key")
    private val site = AddedSource("site:example", "Example", isServer = false, link = "https://example.org/a.yml", address = "https://example.org/", isOn = false, checkedAt = 5L)

    @Test
    fun keepsSources() {
        assertEquals(listOf(server, site), AddedSources.fromJson(AddedSources.toJson(listOf(server, site))))
    }

    @Test
    fun readsAnAnswerOfAServer() {
        val hash = "0123456789abcdef0123456789abcdef01234567"
        val results = SearchServer.parse(
            server,
            """<?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:torznab="http://torznab.com/schemas/2015/feed"><channel><title>All</title>
            <item><title>Film</title><guid>https://example.org/1</guid><jackettindexer id="a">Site A</jackettindexer>
              <pubDate>Sat, 26 Dec 2026 10:00:00 +0000</pubDate><size>2000</size><link>http://192.168.1.5:9117/dl/a/?path=1</link>
              <category>2040</category><torznab:attr name="seeders" value="7" /></item>
            <item><title>Song</title><guid>magnet:?xt=urn:btih:$hash</guid><prowlarrindexer id="1">Site B</prowlarrindexer>
              <torznab:attr name="category" value="3010" /><torznab:attr name="magneturl" value="magnet:?xt=urn:btih:$hash" />
              <enclosure url="magnet:?xt=urn:btih:$hash" length="3000" type="application/x-bittorrent" /></item>
            <item><title>Nothing to open</title><guid>5</guid></item></channel></rss>"""
        )
        assertEquals(listOf("Film", "Song"), results.map { it.title })
        val (film, song) = results
        assertEquals("http://192.168.1.5:9117/dl/a/?path=1", film.linkPage)
        assertTrue(film.files.isEmpty())
        assertEquals("Site A", film.site)
        assertEquals("https://example.org/1", film.pageUrl)
        assertEquals(SearchCategory.VIDEOS, film.contents)
        assertEquals(7, film.seeders)
        assertEquals(2026, film.year)
        assertNull(song.linkPage)
        assertEquals("magnet:?xt=urn:btih:$hash", song.files.single().url)
        assertEquals("Site B", song.site)
        assertEquals("", song.pageUrl)
        assertEquals(3000L, song.sizeBytes)
        assertEquals(SearchCategory.MUSIC, song.contents)
    }

    @Test
    fun knowsServerLinks() {
        assertTrue(SearchServer.looksLikeOne("http://192.168.1.5:9117/api/v2.0/indexers/example/results/torznab/"))
        assertTrue(SearchServer.looksLikeOne("http://192.168.1.5:9696/3/api?apikey=abc"))
        assertFalse(SearchServer.looksLikeOne("https://example.org/apidocs"))
        assertEquals("http://pc.lan:9696/3/api" to "abc", SearchServer.addressAndKey("http://pc.lan:9696/3/api?t=search&apikey=abc&q=x"))
        assertEquals("https://example.org/api?user=1" to "", SearchServer.addressAndKey("https://example.org/api?user=1"))
        assertEquals("http://pc.lan:9117/api/v2.0/indexers/all/results/torznab", SearchServer.jackettLink("http://pc.lan:9117/UI/Dashboard"))
        assertEquals("http://pc.lan/jackett/api/v2.0/indexers/all/results/torznab", SearchServer.jackettLink("http://pc.lan/jackett/UI/Login"))
        assertEquals("Jackett (example)", SourceChecker.nameWithSite("Jackett", "http://pc.lan/api/v2.0/indexers/example/results/torznab"))
        assertEquals("Jackett", SourceChecker.nameWithSite("Jackett", "http://pc.lan/api/v2.0/indexers/all/results/torznab"))
    }

    @Test
    fun findsTheLinkInWhatWasPasted() {
        assertEquals("https://example.org/a.yml", SourceChecker.linkIn(" Look: https://example.org/a.yml. "))
        assertEquals("https://example.org", SourceChecker.linkIn("example.org"))
        assertEquals("http://192.168.1.5:9117/x", SourceChecker.linkIn("192.168.1.5:9117/x"))
        assertEquals("http://pc.local:9117", SourceChecker.linkIn("pc.local:9117"))
        assertNull(SourceChecker.linkIn("example"))
        assertNull(SourceChecker.linkIn("two words.here"))
        assertNull(SourceChecker.linkIn(""))
    }

    @Test
    fun opensTheFileInsteadOfItsPage() {
        val raw = "https://raw.githubusercontent.com/Someone/Sites/main/files/a.yml"
        assertEquals(raw, SourceChecker.rawLink("https://github.com/Someone/Sites/blob/main/files/a.yml?plain=1#L3"))
        assertEquals(raw, SourceChecker.rawLink("https://github.com/Someone/Sites/raw/main/files/a.yml"))
        assertEquals(raw, SourceChecker.rawLink(raw))
        assertEquals("https://gist.githubusercontent.com/me/0a1b/raw", SourceChecker.rawLink("https://gist.github.com/me/0a1b"))
        assertEquals("https://gitlab.com/me/x/-/raw/main/a.yml", SourceChecker.rawLink("https://gitlab.com/me/x/-/blob/main/a.yml"))
        assertTrue(SourceChecker.isFolder("https://github.com/Someone/Sites/tree/main/files"))
        assertFalse(SourceChecker.isFolder("https://github.com/Someone/Sites/blob/main/files/a.yml"))
        assertTrue(SourceChecker.isThisPhone("http://localhost:9117/x"))
        assertTrue(SourceChecker.isThisPhone("http://127.0.0.1:9117/x"))
        assertFalse(SourceChecker.isThisPhone("http://192.168.1.5:9117/x"))
        assertTrue(SourceChecker.isSiteFileLink("https://github.com/Someone/Sites/blob/main/src/Definitions/a.yml"))
        assertFalse(SourceChecker.isSiteFileLink("https://example.org/docker-compose.yml"))
    }

    @Test
    fun seesACheckForHumans() {
        val check = SiteAnswer("https://example.org/", "<title>Just a moment...</title>", status = 403)
        assertEquals(SearchProblem.HUMAN_CHECK, SiteHttp.problemOf(check))
        assertEquals(SearchProblem.BLOCKED, SiteHttp.problemOf(SiteAnswer("https://example.org/", "Forbidden", status = 403)))
        assertEquals(SearchProblem.BUSY, SiteHttp.problemOf(SiteAnswer("https://example.org/", "", status = 503)))
    }

    @Test
    fun mixesAddedSourcesWithTheOthers() {
        fun torrent(source: AddedSource, key: String, title: String, seeders: Int?) =
            SearchResult(source = source, sourceKey = key, title = title, pageUrl = "", seeders = seeders)
        val archive = SearchResult(SearchSourceId.ARCHIVE_TORRENTS, "a", "Open Film", pageUrl = "", freeMark = FreeMark.FREE_TO_SHARE)
        val merged = mergeResults(
            "open film",
            mapOf(
                server to listOf(torrent(server, "h1", "Open Film 720p", 2), torrent(server, "h2", "Open Film 1080p", 90), torrent(server, "h3", "Newest", 500)),
                site to listOf(torrent(site, "h2", "Open Film 1080p", 80)),
                SearchSourceId.ARCHIVE_TORRENTS to listOf(archive)
            )
        )
        // Most shared first, a torrent that two sources have once, and nothing that wasn't searched for.
        assertEquals(listOf("a", "h2", "h1"), merged.map { it.sourceKey })
    }
}
