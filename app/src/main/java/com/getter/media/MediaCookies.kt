package com.getter.media

import java.io.File

object MediaCookies {
    private val siblingDomains = listOf(
        listOf("twitter.com", "x.com"),
        listOf("youtube.com", "youtu.be"),
        listOf("facebook.com", "fb.watch")
    )

    private const val LIFETIME_SECONDS = 7L * 24 * 3600

    fun enabled(): Boolean = MediaPreferences.useBrowserCookies.value

    fun writeNetscapeFile(file: File, pageUrl: String, cookieHeader: String?): File? {
        if (!enabled()) return null
        return runCatching {
            val host = MediaHttp.hostOf(pageUrl)?.lowercase() ?: return null
            val pairs = cookieHeader.orEmpty().split(';').map { it.trim() }.filter { it.contains('=') }
            if (pairs.isEmpty()) return null
            val secureUrl = pageUrl.startsWith("https", ignoreCase = true)
            val expiry = System.currentTimeMillis() / 1000 + LIFETIME_SECONDS
            val base = host.removePrefix("www.")
            val domains = linkedSetOf(base)
            siblingDomains.firstOrNull { group -> group.any { base == it || base.endsWith(".$it") } }
                ?.let { group -> domains.addAll(group) }

            val text = buildString {
                append("# Netscape HTTP Cookie File\n")
                for (p in pairs) {
                    val name = p.substringBefore('=').trim()
                    val value = p.substringAfter('=').trim()
                    if (name.isEmpty() || name.any { it == '\t' || it == '\n' || it == '\r' } ||
                        value.any { it == '\t' || it == '\n' || it == '\r' }
                    ) continue
                    val hostOnly = name.startsWith("__Host-")
                    val secure = secureUrl || hostOnly || name.startsWith("__Secure-")
                    for (d in domains) {
                        val domain = if (hostOnly) d else ".$d"
                        append(domain).append('\t').append(if (hostOnly) "FALSE" else "TRUE").append("\t/\t")
                            .append(if (secure) "TRUE" else "FALSE").append('\t').append(expiry).append('\t')
                            .append(name).append('\t').append(value).append('\n')
                    }
                }
            }
            file.parentFile?.mkdirs()
            file.writeText(text)
            file
        }.getOrNull()
    }
}
