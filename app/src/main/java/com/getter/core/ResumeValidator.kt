package com.getter.core

/** Decides whether a partly downloaded file is still the same file on the server. */
object ResumeValidator {
    /**
     * True when the server's ETag shows the file was replaced.
     *
     * A weak ETag (`W/"..."`) only promises "roughly the same content", and many CDNs hand out a
     * different weak tag per edge server or per compression setting. When either tag is weak and the
     * file size is known and unchanged, the change is ignored rather than throwing away the
     * downloaded part. Strong tags that differ still count as a change.
     */
    fun eTagChanged(previous: String?, current: String?, sizeKnownAndUnchanged: Boolean): Boolean {
        val prev = previous?.trim().orEmpty()
        val now = current?.trim().orEmpty()
        if (prev.isEmpty() || now.isEmpty()) return false
        val prevWeak = isWeak(prev)
        val nowWeak = isWeak(now)
        if (opaque(prev) == opaque(now)) return false
        if ((prevWeak || nowWeak) && sizeKnownAndUnchanged) return false
        return true
    }

    private fun isWeak(tag: String): Boolean = tag.startsWith("W/", ignoreCase = true)

    private fun opaque(tag: String): String = if (isWeak(tag)) tag.substring(2).trim() else tag
}
