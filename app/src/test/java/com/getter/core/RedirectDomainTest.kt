package com.getter.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
