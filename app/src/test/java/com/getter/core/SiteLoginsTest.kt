package com.getter.core

import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteLoginsTest {
    private val login = SiteLogin("https://example.org", "Mufasa", "Circle of Life")

    private class Refusal(url: String, private val code: Int, private vararg val offers: String) : HttpURLConnection(URL(url)) {
        override fun getResponseCode() = code
        override fun getHeaderFields(): Map<String?, List<String>> = mapOf(null to listOf("HTTP/1.1 $code"), "Www-Authenticate" to offers.toList())
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
    }

    @Test
    fun aLoginBelongsToOneExactSite() {
        assertEquals("https://nas.example", SiteLogins.siteOf("https://NAS.example:443/files/a.zip?x=1"))
        assertEquals("https://nas.example:8443", SiteLogins.siteOf(" nas.example:8443/files "))
        assertEquals("http://192.168.1.5:8080", SiteLogins.siteOf("http://192.168.1.5:8080"))
        assertEquals("https://nas.example", SiteLogins.siteOf("https://me:secret@nas.example/"))
        assertEquals("https://nas.example", SiteLogins.siteOf("https://other.example@nas.example/"))
        listOf("", "   ", "https://", "ftp://nas.example", "two words").forEach { assertNull(it, SiteLogins.siteOf(it)) }
    }

    @Test
    fun loginsSurviveBeingWrittenAndRead() {
        val logins = listOf(login, SiteLogin("http://nas:81", "jürgen", "\"q\"\\ß"))
        assertEquals(logins, SiteLogins.fromJson(SiteLogins.toJson(logins).toString()))
        assertEquals(emptyList<SiteLogin>(), SiteLogins.fromJson("""[{"site":"ftp://x","user":"a"},5]"""))
        assertFalse(login.toString().contains("Mufasa") || login.toString().contains("Circle"))
    }

    @Test
    fun basicLoginIsWrittenAsTheStandardSays() {
        val answer = LoginChallenge.of(listOf("Basic realm=\"files\""))!!.answer(SiteLogin("", "Aladdin", "open sesame"), "GET", "/")
        assertEquals("Basic QWxhZGRpbjpvcGVuIHNlc2FtZQ==", answer)
    }

    @Test
    fun digestLoginGivesTheAnswersOfTheStandard() {
        val nonce = "7ypf/xlj9XXwfDPEoM4URrv/xwf94BcCAzFZH4GiTo0v"
        val clientNonce = "f2/wE4q74E6zIJEtWaHKaf5wv/H5QzzpXusqGemxURZJ"
        mapOf(
            "MD5" to "8ca523f5e9506fed4657c9700eebdbec",
            "SHA-256" to "753927fa0e85d155564e2e272a28d1802ca10daf4496794697cf8db5856cb6c1"
        ).forEach { (algorithm, response) ->
            val answer = LoginChallenge.Digest("http-auth@example.org", nonce, "FQhe", algorithm, true) { clientNonce }
                .answer(login, "GET", "/dir/index.html")
            assertTrue(answer, answer.startsWith("Digest username=\"Mufasa\"") && answer.contains("response=\"$response\""))
            assertTrue(answer, answer.contains("qop=auth, nc=00000001") && answer.contains("opaque=\"FQhe\""))
        }
        // The older form without qop, from RFC 2069.
        val old = LoginChallenge.of(listOf("Digest realm=\"testrealm@host.com\", nonce=\"dcd98b7102dd2f0e8b11d0f600bfb0c093\""))!!
            .answer(SiteLogin("", "Mufasa", "CircleOfLife"), "GET", "/dir/index.html")
        assertTrue(old, old.contains("response=\"1949323746fe6a43ef61f9606e7febea\"") && !old.contains("cnonce"))
    }

    @Test
    fun findsAnOfferItCanAnswer() {
        fun kind(vararg headers: String) = LoginChallenge.of(headers.toList())?.javaClass?.simpleName
        assertEquals("Digest", kind("Basic realm=\"a, Digest b=c\", Digest realm=\"x\", nonce=\"n\", qop=\"auth,auth-int\""))
        assertEquals("Digest", kind("Basic realm=a", "digest realm=\"x\", nonce=\"n\""))
        assertEquals("Basic", kind("Digest realm=\"x\", nonce=\"n\", algorithm=SHA-512-256", "Basic realm=\"x\""))
        assertEquals("Basic", kind("Basic"))
        assertEquals("Basic", kind("Negotiate, Basic realm=\"a, Digest nonce=1\""))
        assertNull(kind("Bearer realm=\"Basic x=y\""))
        assertNull(kind("NTLM"))
        assertNull(kind())
    }

    @Test
    fun aPasswordIsOnlySentAfterItsSiteAskedForIt() {
        val logins = RequestLogins { url -> login.copy(site = "https://a.test").takeIf { SiteLogins.siteOf(url) == it.site } }
        assertNull(logins.headerFor("https://a.test/file", "GET"))
        assertFalse(logins.shouldRetry("https://a.test/file", Refusal("https://a.test/file", 403, "Basic realm=x"), null))
        assertFalse(logins.shouldRetry("https://b.test/file", Refusal("https://b.test/file", 401, "Basic realm=x"), null))
        assertFalse(logins.shouldRetry("http://a.test/file", Refusal("http://a.test/file", 401, "Basic realm=x"), null))
        assertTrue(logins.shouldRetry("https://a.test/file", Refusal("https://a.test/file", 401, "Basic realm=x"), null))
        val header = logins.headerFor("https://a.test/file", "GET")
        assertNotNull(header)
        listOf("http://a.test/file", "https://a.test:8443/file", "https://b.a.test/file").forEach { assertNull(it, logins.headerFor(it, "GET")) }
        // A wrong password isn't sent twice, not by the next request either.
        assertFalse(logins.shouldRetry("https://a.test/file", Refusal("https://a.test/file", 401, "Basic realm=x"), header))
        val next = RequestLogins { login }
        assertFalse(next.shouldRetry("https://a.test/file", Refusal("https://a.test/file", 401, "Basic realm=x"), header))
    }

    @Test
    fun aDownloadRemembersWhichSiteWantsTheLogin() {
        assertEquals("http://nas:81", LoginNeeded.siteIn(LoginNeeded.messageFor("http://nas:81")))
        assertNull(LoginNeeded.siteIn("HTTP 401: Link expired"))
        assertNull(LoginNeeded.siteIn(null))
    }
}
