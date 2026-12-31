package com.getter.core

import java.net.HttpURLConnection

/** Tells a file storage that its owner lost, where nothing helps, from one that only refuses this request. */
internal object StorageRefusal {
    const val MESSAGE = "The site's storage is switched off, so nobody can download this file right now."

    private const val MOST_BYTES = 2048

    // As Google, Amazon and Microsoft call it.
    private val codes = setOf("UserProjectAccountProblem", "AccountProblem", "AllAccessDisabled", "AccountIsDisabled")
    private val code = Regex("<Code>\\s*(\\w+)\\s*</Code>")

    fun isSwitchedOff(answer: String): Boolean = code.find(answer)?.groupValues?.get(1) in codes

    fun isSwitchedOff(connection: HttpURLConnection): Boolean = runCatching {
        if (connection.responseCode != HttpURLConnection.HTTP_FORBIDDEN) return false
        if (connection.contentType?.contains("xml", ignoreCase = true) != true) return false
        val bytes = ByteArray(MOST_BYTES)
        var size = 0
        val body = connection.errorStream ?: return false
        while (size < bytes.size) {
            val n = body.read(bytes, size, bytes.size - size)
            if (n < 0) break
            size += n
        }
        isSwitchedOff(String(bytes, 0, size, Charsets.UTF_8))
    }.getOrDefault(false)
}
