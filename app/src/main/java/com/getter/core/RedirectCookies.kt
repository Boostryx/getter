package com.getter.core

import java.net.URL
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The cookies that servers hand out while they pass a request on to another address. Browsers send them back, and
 * some sites refuse the file without them.
 */
internal class RedirectCookies {
    /** [value] is null for a cookie that the server took back. */
    private class Cookie(val name: String, val value: String?, val domain: String, val onlyThisHost: Boolean, val path: String, val secure: Boolean) {
        fun isFor(url: URL): Boolean {
            val host = url.host.lowercase(Locale.ROOT)
            if (host != domain && (onlyThisHost || !host.endsWith(".$domain"))) return false
            if (secure && !url.protocol.equals("https", ignoreCase = true)) return false
            val target = url.path.ifEmpty { "/" }
            return target == path || target.startsWith(if (path.endsWith("/")) path else "$path/")
        }
    }

    private val cookies = ArrayList<Cookie>()

    /** Reads the "Set-Cookie" [headers] of an answer from [from]. */
    @Synchronized
    fun remember(from: URL, headers: List<String>) {
        for (cookie in headers.mapNotNull { parse(from, it) }) {
            cookies.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
            cookies += cookie
        }
    }

    /** The cookies for a request to [to]: [own], and those handed out on the way, which are newer. */
    @Synchronized
    fun headerFor(to: URL, own: String?): String? {
        val all = LinkedHashMap<String, String?>()
        own.orEmpty().split(';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { all[it.substringBefore('=').trim()] = it }
        cookies.filter { it.isFor(to) }.forEach { all[it.name] = it.value?.let { value -> "${it.name}=$value" } }
        return all.values.filterNotNull().joinToString("; ").ifEmpty { null }
    }

    private fun parse(from: URL, header: String): Cookie? {
        val parts = header.split(';').map { it.trim() }
        val name = parts[0].substringBefore('=', "").trim()
        val value = parts[0].substringAfter('=').trim()
        if (name.isEmpty() || (name + value).any { it < ' ' }) return null
        val attributes = parts.drop(1).associate { it.substringBefore('=').trim().lowercase(Locale.ROOT) to it.substringAfter('=', "").trim() }
        val host = from.host.lowercase(Locale.ROOT)
        val domain = attributes["domain"]?.trimStart('.')?.lowercase(Locale.ROOT)?.ifEmpty { null }
        if (domain != null && domain != host) {
            // A server may only speak for its own site.
            if (!host.endsWith(".$domain") || !NetworkConnectionFactory.isSameRegistrableDomain(domain, host)) return null
        }
        val isOver = attributes["max-age"]?.toLongOrNull()?.let { it <= 0 } ?: attributes["expires"]?.let(::isPast) ?: false
        return Cookie(
            name = name,
            value = value.takeUnless { isOver },
            domain = domain ?: host,
            onlyThisHost = domain == null,
            path = attributes["path"]?.takeIf { it.startsWith("/") } ?: from.path.substringBeforeLast('/', "").ifEmpty { "/" },
            secure = "secure" in attributes
        )
    }

    private fun isPast(date: String): Boolean = runCatching {
        ZonedDateTime.parse(date.replace('-', ' '), DateTimeFormatter.RFC_1123_DATE_TIME).isBefore(ZonedDateTime.now())
    }.getOrDefault(false)
}
