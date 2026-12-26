package com.getter.search.added

/**
 * Fills in the `{{ … }}` parts of a site file: values, conditions and loops, the part of Go's template language
 * these files use. [valueOf] gets a name without its first dot, such as "Keywords" or "Config.sort".
 */
internal class SiteTemplate(private val valueOf: (String) -> Any?) {
    private class Part(val isTag: Boolean, val text: String)

    /** [encode] changes the values that are filled in, not the text around them. */
    fun render(text: String, encode: (String) -> String = { it }): String {
        if ("{{" !in text) return text
        val parts = ArrayList<Part>()
        var at = 0
        for (tag in TAG.findAll(text)) {
            parts += Part(false, text.substring(at, tag.range.first))
            parts += Part(true, tag.groupValues[1])
            at = tag.range.last + 1
        }
        parts += Part(false, text.substring(at))
        val out = StringBuilder()
        block(parts, 0, null, out, encode, shown = true)
        return out.toString()
    }

    /** Writes the parts from [from] up to the "else" or "end" that closes this block, and returns where that is. */
    private fun block(parts: List<Part>, from: Int, dot: Any?, out: StringBuilder, encode: (String) -> String, shown: Boolean): Int {
        var at = from
        while (at < parts.size) {
            val part = parts[at]
            val tag = part.text
            when {
                !part.isTag -> if (shown) out.append(tag)
                tag == "else" || tag == "end" -> return at
                tag.startsWith("if ") -> {
                    val yes = shown && isTrue(evaluate(tag.removePrefix("if "), dot))
                    at = block(parts, at + 1, dot, out, encode, yes)
                    if (parts.getOrNull(at)?.text == "else") at = block(parts, at + 1, dot, out, encode, shown && !yes)
                }
                tag.startsWith("range ") -> {
                    // "range .Categories" or "range $i, $e := .Categories"
                    val items = if (shown) evaluate(tag.removePrefix("range ").substringAfter(":="), dot) as? List<*> else null
                    var end = -1
                    items?.forEach { end = block(parts, at + 1, it, out, encode, shown = true) }
                    at = if (end >= 0) end else block(parts, at + 1, dot, out, encode, shown = false)
                }
                shown -> out.append(encode(asText(evaluate(tag, dot))))
            }
            at++
        }
        return at
    }

    private fun evaluate(expression: String, dot: Any?): Any? {
        val words = WORD.findAll(expression).map { it.value }.toList()
        return if (words.isEmpty()) null else Expression(words, dot).call()
    }

    private inner class Expression(private val words: List<String>, private val dot: Any?) {
        private var at = 0

        fun call(): Any? {
            val name = words.getOrNull(at)
            if (name !in FUNCTIONS) return value()
            at++
            val given = ArrayList<Any?>()
            while (at < words.size && words[at] != ")") given += value()
            val first = given.getOrNull(0)
            val second = given.getOrNull(1)
            return when (name) {
                "and" -> given.firstOrNull { !isTrue(it) } ?: if (given.all(::isTrue)) given.lastOrNull() else null
                "or" -> given.firstOrNull(::isTrue) ?: given.lastOrNull()
                "eq" -> asText(first) == asText(second)
                "ne" -> asText(first) != asText(second)
                "not" -> !isTrue(first)
                "join" -> (first as? List<*>).orEmpty().joinToString(asText(second))
                else -> replacePattern(asText(first), asText(second), asText(given.getOrNull(2)))
            }
        }

        private fun value(): Any? {
            val word = words.getOrNull(at++) ?: return null
            return when {
                word == "(" -> call().also { at++ }
                word.startsWith("\"") -> word.substring(1, word.length - 1).replace(ESCAPED) { it.groupValues[1] }
                word.startsWith("`") -> word.trim('`')
                word == "." -> dot
                word.startsWith(".") -> valueOf(word.substring(1))
                else -> word
            }
        }
    }

    private fun isTrue(value: Any?): Boolean = when (value) {
        null -> false
        is Boolean -> value
        is List<*> -> value.isNotEmpty()
        else -> value.toString().isNotEmpty()
    }

    private fun asText(value: Any?): String = when (value) {
        null -> ""
        is List<*> -> value.joinToString(",")
        else -> value.toString()
    }

    private companion object {
        val TAG = Regex("""\{\{-?\s*(.*?)\s*-?\}\}""", RegexOption.DOT_MATCHES_ALL)
        val WORD = Regex(""""(?:\\.|[^"\\])*"|`[^`]*`|[()]|[^\s()]+""")
        val ESCAPED = Regex("""\\(["\\])""")
        val FUNCTIONS = setOf("and", "or", "eq", "ne", "not", "join", "re_replace")
    }
}
