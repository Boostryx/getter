package com.getter.search.added

import com.getter.search.SearchCategory
import com.getter.search.encodeQuery
import com.getter.torrent.TorrentFileHelper
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.pow

// Turns the texts found on torrent sites into sizes, numbers, years and links.

/** "1.4 GB", "3,7 ГБ", "1,234 MB" or a plain number of bytes. -1 when there's no size in it. */
internal fun sizeInBytes(text: String?): Long {
    val match = SIZE.find(text.orEmpty()) ?: return -1L
    val unit = match.groupValues[2].uppercase(Locale.ROOT)
    val power = when {
        unit.isEmpty() -> 0
        unit[0] in "KК" -> 1
        unit[0] in "MМ" -> 2
        unit[0] in "GГ" -> 3
        unit[0] in "TТ" -> 4
        else -> 0
    }
    val number = plainNumber(match.groupValues[1]).toDoubleOrNull() ?: return -1L
    val bytes = number * 1024.0.pow(power)
    return if (bytes >= 1 && bytes < Long.MAX_VALUE) bytes.toLong() else -1L
}

/** The second letters are Cyrillic, as on Russian sites. */
private val SIZE = Regex("""(\d[\d.,\u00A0 ]*)(?:([KMGTКМГТ])(?:i?[BБ]|\b)|(?=[BБ\s]|$))""", RegexOption.IGNORE_CASE)

/** "1,234.5" and "1 234,5" as "1234.5" */
private fun plainNumber(text: String): String {
    val number = text.filter { it.isDigit() || it == '.' || it == ',' }.trimEnd('.', ',')
    val last = number.indexOfLast { it == '.' || it == ',' }
    if (last < 0) return number
    val isThousands = number.count { it == number[last] } > 1 || (number[last] == ',' && number.length - last == 4)
    val whole = number.substring(0, last).filter { it.isDigit() }
    val rest = number.substring(last + 1)
    return if (isThousands) whole + rest else "$whole.$rest"
}

/** "1,234" and "12 seeders" as a number; null when there's none. */
internal fun countIn(text: String?): Int? =
    COUNT.find(text.orEmpty())?.value?.filter { it.isDigit() }?.toLongOrNull()?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()

private val COUNT = Regex("""\d[\d,.\u00A0 ]*""")

/** The year in a date of any style, or in seconds since 1970. */
internal fun yearIn(text: String?): Int? {
    val date = text.orEmpty().trim()
    if (SECONDS.matches(date)) return Instant.ofEpochSecond(date.toLong()).atOffset(ZoneOffset.UTC).year
    return YEAR.find(date)?.value?.toIntOrNull()
}

private val SECONDS = Regex("""\d{9,10}""")
private val YEAR = Regex("""(?<!\d)(?:19|20)\d\d(?!\d)""")

/** "TV/Anime" as videos; null for what has no place of its own in Search. */
internal fun contentsOf(category: String?): SearchCategory? = when (category?.substringBefore('/')?.trim()) {
    "Movies", "TV" -> SearchCategory.VIDEOS
    "Audio" -> if (category.endsWith("Audiobook")) SearchCategory.BOOKS else SearchCategory.MUSIC
    "Books" -> SearchCategory.BOOKS
    "PC", "Console" -> SearchCategory.APPS
    else -> null
}

internal fun isMagnet(link: String?): Boolean = link != null && link.startsWith("magnet:?", ignoreCase = true)
internal fun isWebLink(link: String?): Boolean =
    link != null && (link.startsWith("https://", ignoreCase = true) || link.startsWith("http://", ignoreCase = true))

private val INFO_HASH = Regex("""[0-9a-fA-F]{40}|[A-Za-z2-7]{32}""")

/** Always in the same form, though magnet links have two. */
internal fun infoHashIn(magnet: String?): String? = magnet?.let { TorrentFileHelper.extractInfoHashFromMagnet(it) }?.let(::infoHash)
internal fun infoHash(text: String?): String? = text?.trim()?.takeIf { INFO_HASH.matches(it) }?.lowercase(Locale.ROOT)

/** Open trackers that have been around for years. A site that gives only the hash leaves finding people to them. */
private val TRACKERS = listOf(
    "udp://tracker.opentrackr.org:1337/announce",
    "udp://open.stealth.si:80/announce",
    "udp://tracker.torrent.eu.org:451/announce",
    "udp://exodus.desync.com:6969/announce",
    "udp://open.demonii.com:1337/announce"
)

internal fun magnetFor(hash: String, title: String): String =
    "magnet:?xt=urn:btih:$hash&dn=${encodeQuery(title)}" + TRACKERS.joinToString("") { "&tr=" + encodeQuery(it) }

/** Reads "a Public site for ANIME" and categories such as "PC/Games". */
internal fun topicsOf(description: String, kinds: List<String>): Set<SiteTopic> {
    fun says(words: String) = Regex("""\b($words)\b""", RegexOption.IGNORE_CASE).containsMatchIn(description)
    // It has anime series, music and books, which is not what people look for under those names.
    if (says("anime")) return setOf(SiteTopic.ANIME)
    val told = buildSet {
        for (kind in kinds) when {
            kind.startsWith("Movies") || kind.startsWith("TV") -> add(SiteTopic.VIDEOS)
            kind.startsWith("Audio/Audiobook") || kind.startsWith("Books") -> add(SiteTopic.BOOKS)
            kind.startsWith("Audio") -> add(SiteTopic.MUSIC)
            kind.startsWith("Console") || kind == "PC/Games" -> add(SiteTopic.GAMES)
            kind.startsWith("PC") -> add(SiteTopic.APPS)
        }
        if (says("movies?|tv|films?")) add(SiteTopic.VIDEOS)
        if (says("music|mixtapes")) add(SiteTopic.MUSIC)
        if (says("e-?books?")) add(SiteTopic.BOOKS)
        if (says("games|roms")) add(SiteTopic.GAMES)
        if (says("software|apps|linux")) add(SiteTopic.APPS)
    }
    return told.sorted().toSet()
}
