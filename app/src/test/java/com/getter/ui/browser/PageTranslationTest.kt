package com.getter.ui.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageTranslationTest {
    @Test
    fun theAddressIsPassedOnWhole() {
        assertEquals(
            "https://translate.google.com/translate?sl=auto&tl=de&u=https%3A%2F%2Fexample.com%2Fa%3Fb%3D1%26c%3D2%23d",
            PageTranslation.addressOf("https://example.com/a?b=1&c=2#d", "de")
        )
    }

    @Test
    fun languagesAreNamedAsGoogleNamesThem() {
        assertEquals("zh-CN", PageTranslation.languageFor("zh-CN"))
        assertEquals("zh-TW", PageTranslation.languageFor("zh-TW"))
        assertEquals("zh-TW", PageTranslation.languageFor("zh-Hant"))
        assertEquals("pt", PageTranslation.languageFor("pt-BR"))
        assertEquals("pt-PT", PageTranslation.languageFor("pt-PT"))
        assertEquals("en", PageTranslation.languageFor(""))
        assertEquals("hi", PageTranslation.languageFor("hi"))
    }

    @Test
    fun aTranslationIsNotTranslatedAgain() {
        assertTrue(PageTranslation.canTranslate("https://example.com/"))
        assertFalse(PageTranslation.canTranslate("https://example-com.translate.goog/?_x_tr_sl=auto"))
        assertFalse(PageTranslation.canTranslate("about:blank"))
    }
}
