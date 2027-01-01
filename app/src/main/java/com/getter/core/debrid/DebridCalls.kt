package com.getter.core.debrid

import com.getter.core.NetworkConnectionFactory
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal class DebridAnswer(val code: Int, val text: String)

internal fun interface DebridHttp {
    fun send(method: String, url: String, key: String, form: String?): DebridAnswer

    object Default : DebridHttp {
        override fun send(method: String, url: String, key: String, form: String?): DebridAnswer {
            val conn = NetworkConnectionFactory.openConnection(url).apply {
                requestMethod = method
                connectTimeout = 15_000
                readTimeout = 25_000
                // The key must not go anywhere else.
                instanceFollowRedirects = false
                setRequestProperty("Authorization", "Bearer $key")
            }
            try {
                if (form != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    conn.outputStream.use { it.write(form.toByteArray()) }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                return DebridAnswer(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
            } finally {
                conn.disconnect()
            }
        }
    }
}

/** Talks to a service, and turns its error codes into messages people understand. */
internal class DebridCalls(private val service: DebridService, private val http: DebridHttp) {
    suspend fun get(path: String): Any? = call("GET", path, null)

    suspend fun delete(path: String): Any? = call("DELETE", path, null)

    suspend fun post(path: String, vararg form: Pair<String, String>): Any? =
        call("POST", path, form.joinToString("&") { (name, value) -> "${encode(name)}=${encode(value)}" })

    fun failure(problem: Problem, said: String = ""): DebridFailure {
        val name = service.label
        return DebridFailure(
            when (problem) {
                Problem.KEY -> "$name doesn't accept your key. Check it in Settings."
                Problem.NEEDS_PAID -> "$name only loads torrents for paid accounts."
                Problem.TOO_MANY -> "$name already loads as many torrents as your account allows. Try again later."
                Problem.BLOCKED -> "$name blocks this torrent."
                Problem.TOO_BIG -> "This torrent is too big for $name."
                Problem.ADDRESS -> "$name doesn't allow your internet address. A VPN can be the reason."
                Problem.BAD_LINK -> "$name can't read this torrent."
                Problem.NOBODY_SHARES -> "$name couldn't load this torrent because nobody shares it right now."
                Problem.NOT_LOADED -> "$name couldn't load this torrent."
                Problem.GONE -> "$name no longer has this torrent. Open its link again."
                Problem.OTHER -> if (said.isBlank()) "$name couldn't load this torrent." else "$name: ${said.take(120)}"
            }
        )
    }

    enum class Problem { KEY, NEEDS_PAID, TOO_MANY, BLOCKED, TOO_BIG, ADDRESS, BAD_LINK, NOBODY_SHARES, NOT_LOADED, GONE, OTHER }

    private suspend fun call(method: String, path: String, form: String?): Any? = withContext(Dispatchers.IO) {
        val key = service.savedKey.ifEmpty { throw failure(Problem.KEY) }
        val answer = http.send(method, service.api + path, key, form)
        val json = try {
            if (answer.text.isBlank()) null else if (answer.text.trimStart().startsWith("[")) JSONArray(answer.text) else JSONObject(answer.text)
        } catch (e: JSONException) {
            throw DebridBusy("${service.label} isn't answering right now. Try again later.")
        }
        when (service) {
            DebridService.REAL_DEBRID -> checkRealDebrid(answer, json)
            DebridService.ALL_DEBRID -> checkAllDebrid(answer, json)
        }
    }

    private fun checkRealDebrid(answer: DebridAnswer, json: Any?): Any? {
        if (answer.code in 200..299) return json
        val error = json as? JSONObject
        throw when (error?.optInt("error_code", 0) ?: 0) {
            8, 12, 13, 14, 15 -> failure(Problem.KEY)
            9, 20 -> failure(Problem.NEEDS_PAID)
            21 -> failure(Problem.TOO_MANY)
            22 -> failure(Problem.ADDRESS)
            33 -> AlreadyThere()
            35 -> failure(Problem.BLOCKED)
            29 -> failure(Problem.TOO_BIG)
            2, 30 -> failure(Problem.BAD_LINK)
            7 -> failure(Problem.GONE)
            else -> otherFailure(answer.code, error?.optString("error").orEmpty())
        }
    }

    private fun checkAllDebrid(answer: DebridAnswer, json: Any?): Any? {
        val root = json as? JSONObject
        val error = root?.optJSONObject("error")
        if (answer.code in 200..299 && root != null && error == null) return root.optJSONObject("data") ?: JSONObject()
        throw allDebridFailure(error, answer.code)
    }

    /** AllDebrid also puts errors next to a single torrent. */
    fun allDebridFailure(error: JSONObject?, code: Int = 200): Exception {
        val name = error?.optString("code").orEmpty()
        return when (name) {
            "AUTH_MISSING_APIKEY", "AUTH_BAD_APIKEY", "AUTH_USER_BANNED" -> failure(Problem.KEY)
            "AUTH_BLOCKED", "NO_SERVER", "MAGNET_NO_SERVER" -> failure(Problem.ADDRESS)
            "MUST_BE_PREMIUM", "MAGNET_MUST_BE_PREMIUM", "FREE_TRIAL_LIMIT_REACHED" -> failure(Problem.NEEDS_PAID)
            "MAGNET_TOO_MANY_ACTIVE", "MAGNET_TOO_MANY" -> failure(Problem.TOO_MANY)
            "MAGNET_TOO_LARGE", "MAGNET_MAGNET_TOO_BIG" -> failure(Problem.TOO_BIG)
            "MAGNET_NO_URI", "MAGNET_INVALID_URI" -> failure(Problem.BAD_LINK)
            "MAGNET_INVALID_ID" -> failure(Problem.GONE)
            "MAINTENANCE" -> DebridBusy("${service.label} isn't answering right now. Try again later.")
            else -> otherFailure(code, error?.optString("message").orEmpty())
        }
    }

    private fun otherFailure(code: Int, said: String): Exception = when {
        code == 401 -> failure(Problem.KEY)
        code == 404 -> failure(Problem.GONE)
        code == 429 || code >= 500 -> DebridBusy("${service.label} isn't answering right now. Try again later.")
        else -> failure(Problem.OTHER, said)
    }

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")
}

/** Real-Debrid loads this torrent already. */
internal class AlreadyThere : Exception()
