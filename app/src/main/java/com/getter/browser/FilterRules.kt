package com.getter.browser

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * The domains one filter list blocks and the exceptions it makes. Lists have up to several hundred thousand
 * domains, so only a 64-bit number per domain is kept, which needs a tenth of the memory.
 */
internal class FilterRules(private val blocked: LongArray, private val allowed: LongArray) {
    val size: Int get() = blocked.size

    /** [hashes] come from [hashesOf]. The most exact rule wins: an exception for a.b.com beats a block of b.com. */
    fun blocks(hashes: LongArray): Boolean {
        for (i in hashes.indices.reversed()) {
            if (allowed.binarySearch(hashes[i]) >= 0) return false
            if (blocked.binarySearch(hashes[i]) >= 0) return true
        }
        return false
    }

    fun write(to: File) {
        val temporary = File(to.path + ".tmp")
        DataOutputStream(temporary.outputStream().buffered(1 shl 16)).use { out ->
            out.writeInt(FORMAT)
            for (part in listOf(blocked, allowed)) {
                out.writeInt(part.size)
                part.forEach(out::writeLong)
            }
        }
        if (!temporary.renameTo(to)) {
            temporary.delete()
            throw IOException("Can't save the filter list")
        }
    }

    /** Reads the lines of a list, one after another, in any of the usual formats. */
    class Builder {
        private val blocked = Hashes()
        private val allowed = Hashes()

        /** The list's own name, when it has one. */
        var title: String? = null
            private set

        val isFull: Boolean get() = blocked.size >= MOST_RULES

        fun add(rawLine: String) {
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) return
            if (line[0] == '!' || line[0] == '#') {
                if (title == null) title = titleLine.find(line)?.groupValues?.get(1)?.trim()?.take(60)?.ifEmpty { null }
                return
            }
            when {
                // "example.com##.ad" hides a part of example.com. It must not block the whole site.
                pageRule.containsMatchIn(line) -> Unit
                line.startsWith("@@||") -> ruleDomain(line.substring(4))?.let { allowed.add(hashOf(it)) }
                line.startsWith("||") -> ruleDomain(line.substring(2))?.let { blocked.add(hashOf(it)) }
                else -> {
                    val words = line.substringBefore(" #").substringBefore("\t#").trim().split(spaces)
                    val names = if (words[0] in hostsFileAddresses) words.drop(1) else words.takeIf { it.size == 1 }.orEmpty()
                    names.forEach { name -> domain(name.removePrefix("*."))?.let { blocked.add(hashOf(it)) } }
                }
            }
        }

        fun build() = FilterRules(blocked.sorted(), allowed.sorted())

        /** The domain of "domain^" and "domain^|". Rules for only some requests of a domain are left out. */
        private fun ruleDomain(rule: String): String? {
            val end = rule.indexOf('^').takeIf { it > 0 } ?: return null
            val rest = rule.substring(end + 1).removePrefix("|")
            if (rest.isNotEmpty() && (rest[0] != '$' || rest.drop(1).split(',').any { it !in wholeDomainOptions })) return null
            return domain(rule.substring(0, end))
        }

        private fun domain(text: String): String? {
            val name = text.lowercase(Locale.ROOT).trimEnd('.').removePrefix("www.")
            return name.takeIf { it.length <= 253 && domainName.matches(it) }
        }
    }

    /** A growing list of numbers without an object for each one. */
    private class Hashes {
        private var values = LongArray(1024)
        var size = 0
            private set

        fun add(value: Long) {
            if (size == values.size) values = values.copyOf(size * 2)
            values[size++] = value
        }

        fun sorted(): LongArray {
            values.sort(0, size)
            var kept = 0
            for (i in 0 until size) if (kept == 0 || values[i] != values[kept - 1]) values[kept++] = values[i]
            return values.copyOf(kept)
        }
    }

    companion object {
        private const val FORMAT = 1
        private const val MOST_RULES = 2_000_000

        private val titleLine = Regex("""^[!#]\s*Title:\s*(.+)$""", RegexOption.IGNORE_CASE)
        private val pageRule = Regex("""#[@?$%]{0,3}#""")
        private val spaces = Regex("""\s+""")
        private val hostsFileAddresses = setOf("0.0.0.0", "127.0.0.1", "::", "::1")
        private val wholeDomainOptions = setOf("important", "all")
        private val domainName = Regex("""(?:[a-z0-9_](?:[a-z0-9_-]*[a-z0-9_])?\.)+[a-z](?:[a-z0-9-]*[a-z0-9])""")

        /** One number for the host and each domain above it, from the last part to the whole host. */
        fun hashesOf(host: String): LongArray {
            val found = LongArray(host.count { it == '.' } + 1)
            var count = 0
            var hash = -0x340d631b7bdddcdbL
            for (i in host.indices.reversed()) {
                hash = (hash xor host[i].code.toLong()) * 0x100000001b3L
                if (i == 0 || host[i - 1] == '.') found[count++] = hash
            }
            return found.copyOf(count)
        }

        private fun hashOf(domain: String): Long = hashesOf(domain).last()

        fun read(from: File): FilterRules = DataInputStream(from.inputStream().buffered(1 shl 16)).use { input ->
            if (input.readInt() != FORMAT) throw IOException("Unknown filter list file")
            fun part(): LongArray {
                val size = input.readInt()
                if (size !in 0..MOST_RULES) throw IOException("Damaged filter list file")
                return LongArray(size) { input.readLong() }
            }
            FilterRules(part(), part())
        }
    }
}
