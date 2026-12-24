package com.getter.core

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class I18nTest {

    @After
    fun reset() {
        I18n.useTableForTest(AppLanguage.ENGLISH, emptyMap())
    }

    @Test
    fun englishFillsPlaceholders() {
        I18n.useTableForTest(AppLanguage.ENGLISH, emptyMap())
        assertEquals("Paused 3 download(s)", tr("Paused {0} download(s)", 3))
        assertEquals("Settings", tr("Settings"))
    }

    @Test
    fun translatesAndReordersArguments() {
        I18n.useTableForTest(
            AppLanguage.FRENCH,
            mapOf("Search {0} for \"{1}\"" to "Rechercher « {1} » sur {0}"),
        )
        assertEquals("Rechercher « chats » sur Google", tr("Search {0} for \"{1}\"", "Google", "chats"))
    }

    @Test
    fun missingEntryFallsBackToEnglish() {
        I18n.useTableForTest(AppLanguage.GERMAN, mapOf("Settings" to "Einstellungen"))
        assertEquals("Einstellungen", tr("Settings"))
        assertEquals("Unknown 5", tr("Unknown {0}", 5))
    }

    @Test
    fun droppedPluralSuffixIsIgnored() {
        I18n.useTableForTest(AppLanguage.RUSSIAN, mapOf("{0} Connected Peer{1}" to "Подключено пиров: {0}"))
        assertEquals("Подключено пиров: 4", tr("{0} Connected Peer{1}", 4, "s"))
    }

    @Test
    fun dynamicTranslatesComposedMessages() {
        I18n.useTableForTest(
            AppLanguage.SPANISH,
            mapOf(
                "Paused" to "En pausa",
                "Server returned HTTP {0}" to "El servidor devolvió HTTP {0}",
                "{0} Connected Peer{1}" to "{0} pares conectados",
                "Limit {0}" to "Límite {0}",
            ),
        )
        assertEquals("En pausa", trDynamic("Paused"))
        assertEquals("El servidor devolvió HTTP 503", trDynamic("Server returned HTTP 503"))
        assertEquals("1 pares conectados", trDynamic("1 Connected Peer"))
        assertEquals("3 pares conectados", trDynamic("3 Connected Peers"))
        assertEquals("Something else entirely", trDynamic("Something else entirely"))
        assertEquals("", trDynamic(null))
    }

    @Test
    fun localeMapping() {
        assertEquals(AppLanguage.PORTUGUESE_BR, AppLanguage.forLocale(Locale("pt", "PT")))
        assertEquals(AppLanguage.INDONESIAN, AppLanguage.forLocale(Locale("in", "ID")))
        assertEquals(AppLanguage.CHINESE_SIMPLIFIED, AppLanguage.forLocale(Locale.SIMPLIFIED_CHINESE))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.forLocale(Locale.TRADITIONAL_CHINESE))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.forLocale(Locale("ar")))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.JAPANESE, AppLanguage.fromTag("ja"))
    }

    @Test
    fun bundledTranslationsAreWellFormed() {
        val dir = File("src/main/assets/i18n")
        val placeholder = Regex("\\{\\d+\\}")
        for (language in AppLanguage.entries) {
            if (language == AppLanguage.SYSTEM || language == AppLanguage.ENGLISH) continue
            val file = File(dir, "${language.tag}.json")
            assertTrue("missing ${file.path}", file.isFile)
            val json = JSONObject(file.readText(Charsets.UTF_8))
            assertTrue("${language.tag} is nearly empty", json.length() > 1000)
            for (key in json.keys()) {
                val value = json.getString(key)
                assertTrue("${language.tag}: empty value for \"$key\"", value.isNotBlank())
                val sourceHolders = placeholder.findAll(key).map { it.value }.toSet()
                val holders = placeholder.findAll(value).map { it.value }.toSet()
                assertTrue(
                    "${language.tag}: \"$value\" uses placeholders not in \"$key\"",
                    sourceHolders.containsAll(holders),
                )
            }
        }
    }
}
