package com.getter.core

import android.content.Context
import android.content.res.Resources
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.util.Locale

/**
 * Languages the app can be shown in. [tag] is the BCP-47 tag and also the asset file name
 * (assets/i18n/<tag>.json). English is the source language and has no file.
 */
enum class AppLanguage(val tag: String, val nativeName: String) {
    SYSTEM("", "System default"),
    ENGLISH("en", "English"),
    SPANISH("es", "Español"),
    PORTUGUESE_BR("pt-BR", "Português (Brasil)"),
    FRENCH("fr", "Français"),
    GERMAN("de", "Deutsch"),
    RUSSIAN("ru", "Русский"),
    HINDI("hi", "हिन्दी"),
    INDONESIAN("id", "Bahasa Indonesia"),
    CHINESE_SIMPLIFIED("zh-CN", "简体中文"),
    JAPANESE("ja", "日本語");

    companion object {
        fun fromTag(raw: String?): AppLanguage =
            entries.firstOrNull { it != SYSTEM && it.tag.equals(raw, ignoreCase = true) } ?: SYSTEM

        /** Best match for a device locale, or English when the app has no translation for it. */
        fun forLocale(locale: Locale): AppLanguage {
            val lang = locale.language.lowercase(Locale.ROOT)
            return when (lang) {
                "es" -> SPANISH
                "pt" -> PORTUGUESE_BR
                "fr" -> FRENCH
                "de" -> GERMAN
                "ru" -> RUSSIAN
                "hi" -> HINDI
                "in", "id" -> INDONESIAN
                "zh" -> if (isTraditionalChinese(locale)) ENGLISH else CHINESE_SIMPLIFIED
                "ja" -> JAPANESE
                else -> ENGLISH
            }
        }

        private fun isTraditionalChinese(locale: Locale): Boolean {
            if (locale.script.equals("Hant", ignoreCase = true)) return true
            return locale.script.isBlank() && locale.country.uppercase(Locale.ROOT) in setOf("TW", "HK", "MO")
        }
    }
}

/**
 * Runtime UI translation. Source strings are the English text itself, so anything without a translation
 * simply shows in English. Placeholders are written {0}, {1}, … and filled from [tr]'s arguments.
 *
 * Reading [tr] inside a composable subscribes it to the language, so switching language in Settings
 * re-renders the UI in place without restarting the activity.
 */
object I18n {
    private const val TAG = "I18n"
    internal const val PREFS_NAME = "getter_user_prefs"
    internal const val KEY_APP_LANGUAGE = "pref_app_language_v1"
    private const val DYNAMIC_CACHE_SIZE = 256

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var table: Map<String, String> = emptyMap()

    @Volatile
    private var templates: List<Template>? = null

    private val dynamicCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > DYNAMIC_CACHE_SIZE
    }

    /** The language picked in Settings (may be [AppLanguage.SYSTEM]). Observable from Compose. */
    var selectedLanguage by mutableStateOf(AppLanguage.SYSTEM)
        private set

    /** The language actually being shown. Observable from Compose. */
    var activeLanguage by mutableStateOf(AppLanguage.ENGLISH)
        private set

    fun init(context: Context) {
        if (appContext != null) return
        synchronized(this) {
            if (appContext != null) return
            val app = context.applicationContext
            appContext = app
            val stored = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_APP_LANGUAGE, null)
            applyLanguage(app, AppLanguage.fromTag(stored))
        }
    }

    fun setLanguage(context: Context, language: AppLanguage) {
        val app = context.applicationContext
        appContext = app
        app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_APP_LANGUAGE, language.tag)
            .apply()
        synchronized(this) { applyLanguage(app, language) }
    }

    /** Re-resolves "System default" after the device language changes. */
    fun onSystemLocaleChanged(context: Context) {
        if (selectedLanguage != AppLanguage.SYSTEM) return
        if (AppLanguage.forLocale(systemLocale()) == activeLanguage) return
        synchronized(this) { applyLanguage(context.applicationContext, AppLanguage.SYSTEM) }
    }

    private fun applyLanguage(context: Context, language: AppLanguage) {
        val effective = if (language == AppLanguage.SYSTEM) {
            AppLanguage.forLocale(systemLocale())
        } else {
            language
        }
        val newTable = if (effective == AppLanguage.ENGLISH) emptyMap() else loadTable(context, effective.tag)
        table = newTable
        templates = null
        synchronized(dynamicCache) { dynamicCache.clear() }
        selectedLanguage = language
        activeLanguage = effective
    }

    /** Test hook: shows [translations] as [language] without reading assets or preferences. */
    internal fun useTableForTest(language: AppLanguage, translations: Map<String, String>) {
        synchronized(this) {
            table = translations
            templates = null
            synchronized(dynamicCache) { dynamicCache.clear() }
            selectedLanguage = language
            activeLanguage = language
        }
    }

    private fun systemLocale(): Locale {
        val locales = Resources.getSystem().configuration.locales
        return if (locales.isEmpty) Locale.getDefault() else locales[0]
    }

    private fun loadTable(context: Context, tag: String): Map<String, String> = try {
        val json = context.assets.open("i18n/$tag.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val obj = JSONObject(json)
        HashMap<String, String>(obj.length() * 2).apply {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key)
                if (value.isNotEmpty()) put(key, value)
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "No translations for $tag: ${e.message}")
        emptyMap()
    }

    /** Translates [text] (an English source string) and fills {0}, {1}, … with [args]. */
    fun t(text: String, args: Array<out Any?>): String {
        // Reading the state ties composables to the current language.
        @Suppress("UNUSED_VARIABLE")
        val language = activeLanguage
        val translated = table[text] ?: text
        return if (args.isEmpty()) translated else fill(translated, args)
    }

    /**
     * Translates text that was built elsewhere in English, such as a download's status message, by matching
     * it against the source strings that contain placeholders. Unknown text is returned unchanged.
     */
    fun dynamic(text: String?): String {
        @Suppress("UNUSED_VARIABLE")
        val language = activeLanguage
        if (text.isNullOrEmpty()) return text.orEmpty()
        val current = table
        if (current.isEmpty()) return text
        current[text]?.let { return it }
        synchronized(dynamicCache) { dynamicCache[text] }?.let { return it }
        val result = matchTemplate(current, text) ?: text
        synchronized(dynamicCache) { dynamicCache[text] = result }
        return result
    }

    private class Template(val regex: Regex, val translated: String, val literalLength: Int)

    private fun matchTemplate(current: Map<String, String>, text: String): String? {
        val list = templates ?: buildTemplates(current).also { templates = it }
        for (template in list) {
            val match = template.regex.matchEntire(text) ?: continue
            val args = match.groupValues.drop(1).map { part -> current[part] ?: part }.toTypedArray()
            return fill(template.translated, args)
        }
        return null
    }

    private fun buildTemplates(current: Map<String, String>): List<Template> {
        val out = ArrayList<Template>()
        for ((source, translated) in current) {
            if (!source.contains('{')) continue
            val pieces = PLACEHOLDER.split(source)
            if (pieces.size < 2) continue
            val literal = pieces.sumOf { it.length }
            if (literal < 3) continue
            val pattern = buildString {
                append('^')
                val holders = PLACEHOLDER.findAll(source).toList()
                pieces.forEachIndexed { index, piece ->
                    append(Regex.escape(piece))
                    if (index < holders.size) {
                        // A placeholder glued to a word ("Peer{1}") is a plural suffix and may be empty.
                        append(if (piece.lastOrNull()?.isLetter() == true) "(.*?)" else "(.+?)")
                    }
                }
                append('$')
            }
            val regex = try {
                Regex(pattern, RegexOption.DOT_MATCHES_ALL)
            } catch (_: Exception) {
                continue
            }
            out += Template(regex, translated, literal)
        }
        out.sortByDescending { it.literalLength }
        return out
    }

    private fun fill(template: String, args: Array<out Any?>): String {
        if (args.isEmpty() || !template.contains('{')) return template
        val sb = StringBuilder(template.length + 16)
        var i = 0
        while (i < template.length) {
            val c = template[i]
            if (c == '{') {
                val close = template.indexOf('}', i + 1)
                if (close > i + 1) {
                    val index = template.substring(i + 1, close).toIntOrNull()
                    if (index != null && index in args.indices) {
                        sb.append(args[index]?.toString() ?: "")
                        i = close + 1
                        continue
                    }
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    private val PLACEHOLDER = Regex("\\{\\d+\\}")
}

/** Translate an English UI string. Use {0}, {1}, … for values: `tr("Paused {0} downloads", count)`. */
fun tr(text: String, vararg args: Any?): String = I18n.t(text, args)

/** Translate an English message that was composed elsewhere (status lines, errors). */
fun trDynamic(text: String?): String = I18n.dynamic(text)
