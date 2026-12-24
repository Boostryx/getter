package com.getter.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeTokenTest {
    @Test
    fun newTokenIs32HexCharsAndDiffersEachTime() {
        val a = BridgeToken.newToken()
        val b = BridgeToken.newToken()
        assertTrue(a.matches(Regex("[0-9a-f]{32}")))
        assertNotEquals(a, b)
    }

    @Test
    fun injectReplacesEveryPlaceholder() {
        val script = "var t='${BridgeToken.PLACEHOLDER}'; f('${BridgeToken.PLACEHOLDER}');"
        assertEquals("var t='abc'; f('abc');", BridgeToken.inject(script, "abc"))
    }

    @Test
    fun matchesOnlyTheExactToken() {
        val token = BridgeToken.newToken()
        assertTrue(BridgeToken.matches(token, token))
        assertFalse(BridgeToken.matches(token, null))
        assertFalse(BridgeToken.matches(token, ""))
        assertFalse(BridgeToken.matches(token, token.dropLast(1)))
        assertFalse(BridgeToken.matches(token, BridgeToken.PLACEHOLDER))
        assertFalse(BridgeToken.matches("", ""))
    }
}
