package com.getter.search.added

import com.getter.search.SearchException
import com.getter.search.SearchProblem
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SiteListTest {
    private val hash = "0123456789abcdef0123456789abcdef01234567"

    private fun site(description: String, categories: String, link: String = "https://example.org/", more: String = "") = SiteFile.read(
        """
        |id: example
        |name: Example
        |description: "$description"
        |language: fr-FR
        |type: public
        |links:
        |  - $link
        |caps:
        |  categories: {$categories}
        |$more
        |search:
        |  paths:
        |    - path: find
        |  rows:
        |    selector: tr
        |  fields:
        |    title:
        |      selector: a
        |    download:
        |      text: "magnet:?xt=urn:btih:$hash"
        """.trimMargin()
    )!!

    @Test
    fun findsTheFilesOfPublicSites() {
        val readme = """
            <details> <summary> <b> Supported Public Trackers </b> </summary>

             * ØMagnet
             * RuTracker.RU
             * The Pirate Bay (TPB)
             * E-Hentai
             * Zamunda LIFE [Beta]
            </details>
            <details> <summary> <b> Supported Private Trackers </b> </summary>
             * Members Only
            </details>
        """.trimIndent()
        val names = SiteList.namesIn(readme)
        assertEquals(5, names.size)
        assertEquals(listOf("0magnet", "thepiratebay", "zamundalife"), listOf(0, 2, 4).map { names[it].first() })
        assertTrue("rutracker-ru" in names[1])
        assertTrue("ehentai" in names[3])
        assertTrue(SiteList.namesIn("Something else").isEmpty())
    }

    private fun fetch(answer: (name: String, times: Int) -> SiteAnswer): SiteList.Fetched {
        val readme = "Supported Public Trackers\n" + (1..30).joinToString("\n") { " * Site$it" } + "\n</details>"
        val times = ConcurrentHashMap<String, Int>()
        return runBlocking {
            SiteList.fetch({ request ->
                val name = request.url.substringAfterLast('/')
                if (name == "README.md") SiteAnswer(request.url, readme) else answer(name, times.merge(name, 1, Int::plus)!!)
            }) {}
        }
    }

    @Test
    fun aWeakConnectionLosesOnlyAFewSites() {
        val offline = SearchException(SearchProblem.OFFLINE)
        val second = fetch { name, times -> if (name == "site3.yml" && times == 1) throw offline else SiteAnswer("", name) }
        assertEquals(30, second.texts.size)
        assertTrue(second.isComplete)
        val without = fetch { name, _ -> if (name == "site3.yml") throw offline else SiteAnswer("", name) }
        assertEquals(29, without.texts.size)
        assertFalse(without.isComplete)
        // A site without a file is no mistake.
        assertTrue(fetch { name, _ -> SiteAnswer("", name, status = if (name == "site3.yml") 404 else 200) }.isComplete)
        assertFalse(fetch { name, _ -> SiteAnswer("", name, status = if (name == "site3.yml") 429 else 200) }.isComplete)
    }

    @Test
    fun aLostConnectionIsAProblem() {
        try {
            fetch { _, _ -> throw SearchException(SearchProblem.OFFLINE) }
            fail("There should be no list")
        } catch (e: SearchException) {
            assertEquals(SearchProblem.OFFLINE, e.problem)
        }
    }

    @Test
    fun saysWhatASiteIsFor() {
        assertEquals(setOf(SiteTopic.ANIME), site("A Public site for ANIME", "1: TV/Anime, 2: Audio").topics)
        assertEquals(setOf(SiteTopic.VIDEOS, SiteTopic.GAMES), site("A site", "1: Movies/HD, 2: PC/Games").topics)
        assertEquals(setOf(SiteTopic.BOOKS), site("A Public Torrent Tracker for E-BOOKS", "1: Audio/Audiobook").topics)
        assertTrue(site("A Public DHT Crawler", "1: Other").topics.isEmpty())
        assertEquals("fr-FR", site("A site", "1: Other").language)
    }

    @Test
    fun knowsSitesForAdults() {
        assertTrue(site("A Public tracker for 3X", "1: Other").isForAdults)
        assertTrue(site("A site", "1: XXX, 2: XXX/Other").isForAdults)
        assertFalse(site("A site for movies", "1: Movies, 2: XXX").isForAdults)
    }

    @Test
    fun listsOnlySitesAnybodyCanSearch() {
        assertTrue(site("A site", "1: Other").isOpen)
        assertFalse(site("A site", "1: Other", link = "http://localhost:4000/").isOpen)
        assertFalse(site("A site", "1: Other", link = "http://tracker2.postman.i2p/").isOpen)
        val members = "settings:\n  - name: username\n    type: text\n  - name: password\n    type: password\nlogin:\n  path: login\n  inputs:\n    user: \"{{ .Config.username }}\""
        assertFalse(site("A site", "1: Other", more = members).isOpen)
    }

    @Test
    fun knowsTheFolderWithAllSites() {
        assertTrue(SourceChecker.isSiteFolderLink(SiteList.PAGE))
        assertFalse(SourceChecker.isSiteFolderLink("https://github.com/Jackett/Jackett/tree/master/src"))
        assertFalse(SourceChecker.isSiteFolderLink(SiteList.PAGE.replace("/tree/", "/blob/") + "/a.yml"))
    }

    @Test
    fun tellsABlockFromACheck() {
        // Cloudflare's page for people it blocks shares a script with its check.
        val blocked = SiteAnswer("https://example.org/", "Sorry, you have been blocked /cdn-cgi/challenge-platform/", status = 403)
        assertEquals(SearchProblem.BLOCKED, SiteHttp.problemOf(blocked))
        assertEquals(SearchProblem.HUMAN_CHECK, SiteHttp.problemOf(SiteAnswer("https://example.org/", "", status = 403, headers = mapOf("cf-mitigated" to "challenge"))))
        assertEquals(SearchProblem.FAILED, SiteHttp.problemOf(SiteAnswer("https://example.org/", "Just a moment...", status = 404)))
    }

    @Test
    fun readsWhatTheBrowserEngineGot() {
        val answer = SiteBrowser.answerIn("""{"status":403,"url":"https://example.org/a","headers":{"CF-Mitigated":"challenge"},"body":"0J/RgNC40LLQtdGC"}""", Charsets.UTF_8)
        assertEquals("Привет", answer.body)
        assertEquals("challenge", answer.headers["cf-mitigated"])
        assertTrue(answer.isFromBrowser)
        assertEquals(SearchProblem.HUMAN_CHECK, SiteHttp.problemOf(answer))
    }

    @Test
    fun staysWithTheSite() {
        assertTrue(isSameSite(hostIn("https://www.example.org/a"), "example.org"))
        assertTrue(isSameSite("search.example.org", "example.org"))
        assertFalse(isSameSite("badexample.org", "example.org"))
        assertFalse(isSameSite("", ""))
    }
}
