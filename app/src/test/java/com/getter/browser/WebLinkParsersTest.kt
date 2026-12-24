package com.getter.browser

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class DataUriParserTest {

    @Test
    fun parsesBase64Payload() {
        val bytes = ByteArray(300_000) { (it * 31 % 251).toByte() }
        val uri = DataUriParser.parse("data:image/png;base64," + Base64.getEncoder().encodeToString(bytes))
        assertNotNull(uri)
        assertEquals("image/png", uri!!.mimeType)
        assertTrue(uri.isBase64)
        assertArrayEquals(bytes, uri.decodeToBytes())
        assertEquals(bytes.size.toLong(), uri.estimatedSize)
        assertEquals(24L, DataUriParser.parse("data:text/plain;base64,SGVsbG8gZnJvbSBhIGRhdGE6IGxpbmsh")!!.estimatedSize)
    }

    @Test
    fun base64ToleratesWhitespacePercentEscapesAndUrlSafeAlphabet() {
        val bytes = byteArrayOf(-5, -17, 0, 1, 2, 62, 63, -1)
        val std = Base64.getEncoder().encodeToString(bytes)
        val messy = std.chunked(3).joinToString(" \n").replace("+", "%2B").replace("=", "%3D")
        assertArrayEquals(bytes, DataUriParser.parse("data:application/octet-stream;base64,$messy")!!.decodeToBytes())
        val urlSafe = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        assertArrayEquals(bytes, DataUriParser.parse("data:;base64,$urlSafe")!!.decodeToBytes())
    }

    @Test
    fun plainPayloadIsPercentDecodedAndKeepsPlus() {
        val uri = DataUriParser.parse("data:text/csv;charset=utf-8,a%2Cb%0A1+2,%E2%9C%93")!!
        assertEquals("text/csv", uri.mimeType)
        assertEquals("utf-8", uri.charset)
        assertFalse(uri.isBase64)
        assertEquals("a,b\n1+2,✓", String(uri.decodeToBytes(), Charsets.UTF_8))
    }

    @Test
    fun defaultsAndInvalidTypes() {
        assertEquals("text/plain", DataUriParser.parse("data:,hello")!!.mimeType)
        assertEquals("application/octet-stream", DataUriParser.parse("data:not a mime;base64,AAAA")!!.mimeType)
        assertEquals("image/svg+xml", DataUriParser.parse("DATA:Image/SVG+XML,<svg/>")!!.mimeType)
        assertNull(DataUriParser.parse("data:text/plain"))
        assertNull(DataUriParser.parse("https://example.com/a.png"))
        assertNull(DataUriParser.parse(null))
    }

    @Test
    fun readsNameParameter() {
        val uri = DataUriParser.parse("data:application/pdf;name=Quarterly%20Report.pdf;base64,JVBERi0=")!!
        assertEquals("Quarterly Report.pdf", uri.suggestedName)
    }

    @Test
    fun fileNamesGetSafeNamesAndExtensions() {
        assertEquals("report.pdf", WebFileNames.chooseName("report.pdf", mimeType = "application/pdf"))
        assertEquals("chart.png", WebFileNames.chooseName("", null, "chart", mimeType = "image/png"))
        assertEquals("download.json", WebFileNames.chooseName(null, mimeType = "application/json"))
        assertEquals("download.bin", WebFileNames.chooseName(null, mimeType = "application/x-unknown"))
        assertEquals("passwd.txt", WebFileNames.chooseName("../../etc/passwd", mimeType = "text/plain"))
        assertEquals("a_b_.csv", WebFileNames.chooseName("a:b?.csv", mimeType = "text/csv"))
        assertEquals("x.jpg", WebFileNames.chooseName("x", mimeType = "image/jpeg; charset=binary"))
        val long = "n".repeat(400) + ".mp4"
        val chosen = WebFileNames.chooseName(long, mimeType = "video/mp4")
        assertTrue(chosen.length <= 181)
        assertTrue(chosen.endsWith(".mp4"))
    }
}

class IntentUrlParserTest {

    @Test
    fun readsFallbackPackageAndScheme() {
        val url = "intent://scan/#Intent;scheme=zxing;package=com.google.zxing.client.android;" +
            "S.browser_fallback_url=https%3A%2F%2Fexample.com%2Fscan%3Fa%3D1%2B2;end"
        val info = IntentUrlParser.parse(url)!!
        assertEquals("zxing", info.scheme)
        assertEquals("com.google.zxing.client.android", info.packageName)
        assertEquals("https://example.com/scan?a=1+2", info.fallbackUrl)
        assertEquals("zxing://scan/", info.dataUrl)
        assertEquals("https://example.com/scan?a=1+2", IntentUrlParser.safeFallbackUrl(info))
        assertFalse(IntentUrlParser.isPlayStoreTarget(info))
    }

    @Test
    fun unsafeFallbacksAreRefused() {
        fun fallbackOf(target: String) = IntentUrlParser.safeFallbackUrl(
            IntentUrlParser.parse("intent://x#Intent;scheme=app;S.browser_fallback_url=$target;end")
        )
        assertNull(fallbackOf("javascript%3Aalert(1)"))
        assertNull(fallbackOf("market%3A%2F%2Fdetails%3Fid%3Dcom.ad"))
        assertNull(fallbackOf("file%3A%2F%2F%2Fsdcard%2Fx"))
        assertNull(fallbackOf("https%3A%2F%2F"))
        assertNull(fallbackOf("https%3A%2F%2Fexample.com%2Fa%20b"))
        assertNull(IntentUrlParser.safeFallbackUrl(IntentUrlParser.parse("intent://x#Intent;scheme=app;end")))
    }

    @Test
    fun recognisesPlayStoreTargets() {
        assertTrue(IntentUrlParser.isPlayStoreTarget(IntentUrlParser.parse("intent://details?id=com.x#Intent;scheme=market;end")))
        assertTrue(
            IntentUrlParser.isPlayStoreTarget(
                IntentUrlParser.parse("intent://details?id=com.x#Intent;scheme=https;package=com.android.vending;end")
            )
        )
    }

    @Test
    fun nonIntentLinksAreIgnored() {
        assertNull(IntentUrlParser.parse("https://example.com"))
        assertFalse(IntentUrlParser.isIntentUrl("market://details?id=x"))
        assertTrue(IntentUrlParser.isIntentUrl("INTENT://x#Intent;end"))
        val bare = IntentUrlParser.parse("intent:#Intent;action=android.intent.action.SEND;end")!!
        assertEquals("android.intent.action.SEND", bare.action)
        assertNull(bare.fallbackUrl)
    }
}

class CosmeticFilterGateTest {

    @Test
    fun activeOnlyWhileShieldIsOnForTheSite() {
        val allowed = setOf("news.example.org", "www.shop.test")
        assertTrue(ShieldHostRules.isCosmeticFilterActive(true, "https://www.example.com/page", allowed))
        assertFalse(ShieldHostRules.isCosmeticFilterActive(false, "https://www.example.com/page", allowed))
        // "Allow ads on <host>" covers the host and its subdomains, with or without www.
        assertFalse(ShieldHostRules.isCosmeticFilterActive(true, "https://news.example.org/x", allowed))
        assertFalse(ShieldHostRules.isCosmeticFilterActive(true, "https://m.news.example.org/x", allowed))
        assertFalse(ShieldHostRules.isCosmeticFilterActive(true, "https://shop.test/cart", allowed))
        // A look-alike host is not covered.
        assertTrue(ShieldHostRules.isCosmeticFilterActive(true, "https://evilnews.example.org/x", allowed))
        assertTrue(ShieldHostRules.isCosmeticFilterActive(true, "https://example.org/x", allowed))
    }

    @Test
    fun skipsNonWebPages() {
        assertFalse(ShieldHostRules.isCosmeticFilterActive(true, "about:blank", emptySet()))
        assertFalse(ShieldHostRules.isCosmeticFilterActive(true, "file:///sdcard/a.html", emptySet()))
        assertFalse(ShieldHostRules.isCosmeticFilterActive(true, "", emptySet()))
        assertFalse(ShieldHostRules.isCosmeticFilterActive(true, null, emptySet()))
    }

    @Test
    fun hostParsing() {
        assertEquals("example.com", ShieldHostRules.hostOf("https://user:pw@Example.COM.:8443/a?b#c"))
        assertEquals("::1", ShieldHostRules.hostOf("http://[::1]:8080/"))
        assertEquals("", ShieldHostRules.hostOf("mailto:a@b.c"))
    }

    @Test
    fun ruleListBecomesOneRulePerSelector() {
        val css = CosmeticRules.toCss(
            """
            ! comment
            #onetrust-consent-sdk
              .smartbanner

            body.didomi-popup-open { overflow: auto !important; }
            """.trimIndent()
        )
        val lines = css.trim().lines()
        assertEquals(3, lines.size)
        assertEquals("#onetrust-consent-sdk{display:none!important;}", lines[0])
        assertEquals(".smartbanner{display:none!important;}", lines[1])
        assertEquals("body.didomi-popup-open { overflow: auto !important; }", lines[2])
    }
}
