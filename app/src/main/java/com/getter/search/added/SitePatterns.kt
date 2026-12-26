package com.getter.search.added

import java.util.concurrent.ConcurrentHashMap

// Site files are written for .NET, whose patterns and CSS selectors differ a little from the ones here.

private val patterns = ConcurrentHashMap<String, Regex>()
private const val MOST_KEPT = 600

internal fun sitePattern(pattern: String): Regex = patterns[pattern] ?: run {
    if (patterns.size > MOST_KEPT) patterns.clear()
    Regex(fromDotNet(pattern)).also { patterns[pattern] = it }
}

/**
 * .NET names Unicode blocks \p{IsCyrillic} instead of \p{InCyrillic}, and takes "[" inside brackets, and braces that
 * don't count anything, as plain characters.
 */
internal fun fromDotNet(pattern: String): String = buildString {
    var at = 0
    var inBrackets = false
    while (at < pattern.length) {
        val c = pattern[at]
        val braces = if (c == '\\') NAMED.matchAt(pattern, at) else if (c == '{' && !inBrackets) COUNT.matchAt(pattern, at) else null
        when {
            braces != null -> append(UNICODE_BLOCK.replace(braces.value) { "\\${it.groupValues[1]}{In" })
            c == '\\' && at + 1 < pattern.length -> append(c).append(pattern[at + 1])
            inBrackets && c == '[' -> append("\\[")
            !inBrackets && (c == '{' || c == '}') -> append('\\').append(c)
            else -> append(c)
        }
        if (braces == null && c == '[' && !inBrackets) {
            inBrackets = true
            // A "]" right at the start is a plain character.
            val start = Regex("""\^?]""").matchAt(pattern, at + 1)
            if (start != null) {
                append(start.value.replace("]", "\\]"))
                at += start.value.length
            }
        } else if (braces == null && c == ']') {
            inBrackets = false
        }
        at += braces?.value?.length ?: if (c == '\\') 2 else 1
    }
}

private val UNICODE_BLOCK = Regex("""\\([pP])\{Is(?=[A-Z])""")
private val NAMED = Regex("""\\[pPxukN]\{[^}]*\}""")
private val COUNT = Regex("""\{\d+(?:,\d*)?\}""")

/** Replaces as .NET does: "$1" is a group, and any other "$" or "\" is just that character. */
internal fun replacePattern(text: String, pattern: String, replacement: String): String =
    sitePattern(pattern).replace(text) { match ->
        GROUP.replace(replacement) { group ->
            val number = group.groupValues[1].ifEmpty { group.groupValues[2] }.toInt()
            if (number < match.groupValues.size) match.groupValues[number] else group.value
        }
    }

private val GROUP = Regex("""\$(?:(\d)|\{(\d+)\})""")

/** Fits a CSS selector to the reader here: `:contains("it's")` has no quotes, and "\00a0" is an ordinary space. */
internal fun siteSelector(selector: String): String =
    QUOTED.replace(NUMBERED.replace(selector) { character(it.groupValues[1]) }) { quoted ->
        val (name, doubleQuoted, singleQuoted) = quoted.destructured
        val text = doubleQuoted.ifEmpty { singleQuoted }
        if (name == "contains") ":contains(${text.replace(SPECIAL) { "\\" + it.value }})" else ":$name($text)"
    }

private fun character(code: String): String =
    code.toInt(16).let { if (it == 0xA0 || !Character.isValidCodePoint(it)) " " else String(Character.toChars(it)) }

private val NUMBERED = Regex("""\\([0-9a-fA-F]{2,6})\s?""")
private val QUOTED = Regex(""":(contains|has|not)\((?:"([^"]*)"|'([^']*)')\)""")
private val SPECIAL = Regex("""['"()\\]""")
