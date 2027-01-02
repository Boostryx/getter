package com.getter.core

import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RedirectCookiesTest {
    private val start = URL("https://dl.example.com/get/file?id=1")
    private fun after(vararg headers: String) = RedirectCookies().apply { remember(start, headers.toList()) }

    @Test
    fun aCookieComesBackToItsServer() {
        val cookies = after("pass=a=b; Path=/; HttpOnly; Secure")
        assertEquals("pass=a=b", cookies.headerFor(URL("https://dl.example.com/x.mp4"), null))
        assertNull(cookies.headerFor(URL("http://dl.example.com/x.mp4"), null))
        assertNull(cookies.headerFor(URL("https://cdn.example.com/x.mp4"), null))
        assertNull(cookies.headerFor(URL("https://other.com/x.mp4"), null))
    }

    @Test
    fun aCookieForTheWholeSiteGoesToItsOtherServers() {
        val cookies = after("pass=1; Domain=.Example.com; Path=/")
        assertEquals("pass=1", cookies.headerFor(URL("https://cdn.example.com/x.mp4"), null))
        assertNull(cookies.headerFor(URL("https://badexample.com/x.mp4"), null))
    }

    @Test
    fun aServerCantSpeakForOthers() {
        assertNull(after("a=1; Domain=other.com; Path=/").headerFor(URL("https://other.com/"), null))
        assertNull(after("a=1; Domain=com; Path=/").headerFor(URL("https://other.com/"), null))
        val shared = RedirectCookies().apply { remember(URL("https://alice.github.io/"), listOf("a=1; Domain=github.io; Path=/")) }
        assertNull(shared.headerFor(URL("https://bob.github.io/"), null))
    }

    @Test
    fun newCookiesReplaceOldOnes() {
        val to = URL("https://dl.example.com/x.mp4")
        assertEquals("session=new; lang=en", after("session=new; Path=/").headerFor(to, "session=old; lang=en"))
        assertEquals("lang=en", after("session=gone; Path=/; Max-Age=0").headerFor(to, "session=old; lang=en"))
        assertEquals("lang=en", after("session=; Path=/; Expires=Thu, 01-Jan-1970 00:00:01 GMT").headerFor(to, "session=old; lang=en"))
        assertEquals("a=2", after("a=1; Path=/", "a=2; Path=/; Expires=Fri, 01 Jan 2100 00:00:01 GMT").headerFor(to, null))
        assertEquals("session=old", after("broken", "").headerFor(to, "session=old"))
    }

    @Test
    fun aCookieStaysInItsFolder() {
        val cookies = after("a=1", "b=2; Path=/files")
        assertEquals("a=1", cookies.headerFor(URL("https://dl.example.com/get/other"), null))
        assertEquals("b=2", cookies.headerFor(URL("https://dl.example.com/files/x"), null))
        assertNull(cookies.headerFor(URL("https://dl.example.com/files2/x"), null))
    }

    @Test
    fun eachDownloadRemembersItsOwnRedirect() {
        val link = "https://dl.example.com/x.mp4"
        assertNotEquals(NetworkConnectionFactory.resolvedTargetKey("a", link, null), NetworkConnectionFactory.resolvedTargetKey("b", link, null))
    }

    @Test
    fun aStorageThatIsSwitchedOffIsToldFromOneThatRefuses() {
        assertTrue(StorageRefusal.isSwitchedOff("<?xml version=\"1.0\"?>\n<Error><Code>UserProjectAccountProblem</Code><Message>x</Message></Error>"))
        assertFalse(StorageRefusal.isSwitchedOff("<Error><Code>AccessDenied</Code><Message>Access denied.</Message></Error>"))
        assertFalse(StorageRefusal.isSwitchedOff("<Error><Code>SignatureDoesNotMatch</Code></Error>"))
    }

    @Test
    fun theMessageAboutTheStorageIsShownAsItIs() {
        assertEquals(StorageRefusal.MESSAGE, DownloadProblem.reasonOf(IllegalStateException(StorageRefusal.MESSAGE)))
    }
}
