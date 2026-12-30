package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URL

class RedirectDomainTest {

    private fun same(a: String, b: String) = NetworkConnectionFactory.isSameRegistrableDomain(a, b)

    @Test
    fun subdomainsOfOneSiteShareCookies() {
        assertTrue(same("example.com", "cdn.example.com"))
        assertTrue(same("dl.example.com", "www.example.com"))
        assertTrue(same("files.example.co.in", "example.co.in"))
        assertTrue(same("Example.COM.", "example.com"))
    }

    @Test
    fun differentOwnersOnSharedSuffixesDont() {
        assertFalse(same("alice.github.io", "bob.github.io"))
        assertFalse(same("d111.cloudfront.net", "d222.cloudfront.net"))
        assertFalse(same("shop.co.in", "evil.co.in"))
        assertFalse(same("bbc.co.uk", "evil.co.uk"))
        assertFalse(same("example.com", "example.org"))
    }

    @Test
    fun ipAddressesMustMatchExactly() {
        assertFalse(same("192.168.1.5", "10.0.1.5"))
        assertTrue(same("192.168.1.5", "192.168.1.5"))
        assertFalse(same("[::1]", "[::2]"))
    }

    @Test
    fun aLoginOnlyGoesToTheServerItWasGivenFor() {
        fun same(a: String, b: String) = NetworkConnectionFactory.isSameServer(URL(a), URL(b))
        assertTrue(same("https://dl.example.com/a", "https://dl.example.com/b"))
        assertTrue(same("http://example.com/a", "https://example.com:443/a"))
        assertTrue(same("http://192.168.1.5:9117/a", "http://192.168.1.5:9117/b"))
        assertFalse(same("https://dl.example.com/a", "https://cdn.example.com/a"))
        assertFalse(same("https://example.com/a", "http://example.com/a"))
        assertFalse(same("http://192.168.1.5:9117/a", "http://192.168.1.5:8080/a"))
    }

    @Test
    fun onlyCookiesOfTheWholeSiteGoToItsOtherHosts() {
        fun kept(cookies: String, atOrigin: String?, atTarget: String?) =
            NetworkConnectionFactory.cookiesForOtherHost(cookies, atOrigin, atTarget)
        assertEquals("site=1", kept("site=1; own=2", atOrigin = "site=1; own=2", atTarget = "site=1; cdn=3"))
        assertEquals("site=old", kept("site=old; own=2", atOrigin = "site=new; own=2", atTarget = "site=new"))
        assertNull(kept("own=2", atOrigin = "own=2", atTarget = null))
        assertEquals("not from the browser", "a=1; b=2", kept("a=1; b=2; __Host-c=3", atOrigin = null, atTarget = null))
    }

    @Test
    fun registrableBaseKeepsOwnerLabel() {
        assertEquals("example.co.in", PublicSuffixHints.registrableBase("cdn.example.co.in"))
        assertEquals("alice.github.io", PublicSuffixHints.registrableBase("x.alice.github.io"))
        assertEquals("example.com", PublicSuffixHints.registrableBase("a.b.example.com"))
    }

    @Test
    fun onlyWikimediaIsToldThatGetterIsAnApp() {
        assertEquals(NetworkConnectionFactory.APP_USER_AGENT, NetworkConnectionFactory.defaultUserAgent("thumb.wikimedia.org"))
        assertTrue(NetworkConnectionFactory.defaultUserAgent("example.org").startsWith("Mozilla/5.0"))
        assertTrue(NetworkConnectionFactory.defaultUserAgent("notwikimedia.org").startsWith("Mozilla/5.0"))
    }
}
