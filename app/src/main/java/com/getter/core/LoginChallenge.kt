package com.getter.core

import java.net.HttpURLConnection
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** How a server wants to receive a user name and password (RFC 7617 and RFC 7616). */
internal sealed interface LoginChallenge {
    /** The Authorization header for one request. [target] is the path and query of its address. */
    fun answer(login: SiteLogin, method: String, target: String): String

    data object Basic : LoginChallenge {
        override fun answer(login: SiteLogin, method: String, target: String): String =
            "Basic " + Base64.getEncoder().encodeToString("${login.user}:${login.password}".toByteArray())
    }

    class Digest(
        private val realm: String,
        private val nonce: String,
        private val opaque: String?,
        private val algorithm: String?,
        private val withQop: Boolean,
        private val newClientNonce: () -> String = ::randomNonce
    ) : LoginChallenge {
        private val uses = AtomicInteger()
        private val hashName = if (algorithm.orEmpty().startsWith("SHA-256", ignoreCase = true)) "SHA-256" else "MD5"
        private val perSession = algorithm.orEmpty().endsWith("-sess", ignoreCase = true)

        override fun answer(login: SiteLogin, method: String, target: String): String {
            val count = "%08x".format(Locale.ROOT, uses.incrementAndGet())
            val clientNonce = newClientNonce()
            var secret = hash("${login.user}:$realm:${login.password}")
            if (perSession) secret = hash("$secret:$nonce:$clientNonce")
            val request = hash("$method:$target")
            val response = hash(if (withQop) "$secret:$nonce:$count:$clientNonce:auth:$request" else "$secret:$nonce:$request")
            return buildList {
                add("username=${quoted(login.user)}")
                add("realm=${quoted(realm)}")
                add("nonce=${quoted(nonce)}")
                add("uri=${quoted(target)}")
                add("response=\"$response\"")
                algorithm?.let { add("algorithm=$it") }
                opaque?.let { add("opaque=${quoted(it)}") }
                if (withQop) add("qop=auth, nc=$count")
                if (withQop || perSession) add("cnonce=\"$clientNonce\"")
            }.joinToString(", ", prefix = "Digest ")
        }

        private fun hash(text: String): String =
            MessageDigest.getInstance(hashName).digest(text.toByteArray()).joinToString("") { "%02x".format(Locale.ROOT, it) }

        private fun quoted(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }

    companion object {
        private val schemeStart = Regex("""(?:^|,)\s*([A-Za-z][A-Za-z0-9_-]*)(?=\s+[A-Za-z0-9_-]+\s*=|\s*(?:,|$))""")
        private val parameter = Regex("""([A-Za-z0-9_-]+)\s*=\s*(?:"((?:[^"\\]|\\.)*)"|([^\s,"]+))""")
        private val quotedText = Regex(""""(?:[^"\\]|\\.)*"""")
        private val algorithms = setOf("MD5", "MD5-SESS", "SHA-256", "SHA-256-SESS")

        /** What a refused request asks for; null when a user name and password wouldn't help. */
        fun of(connection: HttpURLConnection): LoginChallenge? {
            if (connection.responseCode != HttpURLConnection.HTTP_UNAUTHORIZED) return null
            return of(connection.headerFields.filterKeys { it.equals("WWW-Authenticate", ignoreCase = true) }.values.flatten())
        }

        /** Digest is preferred, as it doesn't send the password itself. */
        fun of(headers: List<String>): LoginChallenge? {
            val offers = headers.flatMap(::split)
            return offers.firstNotNullOfOrNull { (scheme, rest) -> if (scheme.equals("Digest", true)) digest(rest) else null }
                ?: Basic.takeIf { offers.any { (scheme, _) -> scheme.equals("Basic", true) } }
        }

        /** One header can hold several offers: `Digest realm="a, b", nonce="x", Basic realm="a"`. */
        private fun split(header: String): List<Pair<String, String>> {
            // Commas inside quotes don't separate anything.
            val outline = quotedText.replace(header) { "\"" + "x".repeat(it.value.length - 2) + "\"" }
            val starts = schemeStart.findAll(outline).toList()
            return starts.mapIndexed { index, start ->
                val end = starts.getOrNull(index + 1)?.range?.first ?: header.length
                start.groupValues[1] to header.substring(start.range.last + 1, end)
            }
        }

        private fun digest(text: String): Digest? {
            val values = parameter.findAll(text).associate { match ->
                val value = match.groups[2]?.value?.replace(Regex("""\\(.)"""), "$1") ?: match.groupValues[3]
                match.groupValues[1].lowercase(Locale.ROOT) to value
            }
            val algorithm = values["algorithm"]
            if (algorithm != null && algorithm.uppercase(Locale.ROOT) !in algorithms) return null
            val qop = values["qop"]?.split(',')?.map { it.trim().lowercase(Locale.ROOT) }
            if (qop != null && "auth" !in qop) return null
            return Digest(values["realm"].orEmpty(), values["nonce"] ?: return null, values["opaque"], algorithm, qop != null)
        }

        private fun randomNonce(): String =
            ByteArray(8).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(Locale.ROOT, it) }
    }
}

/**
 * Logs in to the sites one request passes through. A login is only sent after its site asked for it. What it
 * asked for is remembered, so the other connections of a download don't have to be refused first.
 */
internal class RequestLogins(private val find: (String) -> SiteLogin? = SiteLogins::find) {
    private val retried = HashSet<String>()

    fun headerFor(url: String, method: String): String? {
        val site = SiteLogins.siteOf(url) ?: return null
        val challenge = challenges[site] ?: return null
        val login = find(url) ?: return null
        return challenge.answer(login, method, targetOf(url))
    }

    /** True when the request should be sent again, this time with a login. */
    fun shouldRetry(url: String, connection: HttpURLConnection, sent: String?): Boolean {
        val challenge = LoginChallenge.of(connection) ?: return false
        val site = SiteLogins.siteOf(url) ?: return false
        if (find(url) == null) return false
        // The same password again would only be a second wrong attempt. A Digest answer can be out of date.
        if (sent != null && challenge == LoginChallenge.Basic && sent.startsWith("Basic ")) return false
        if (!retried.add(site)) return false
        if (challenges.size >= MOST_SITES) challenges.clear()
        challenges[site] = challenge
        return true
    }

    private fun targetOf(url: String): String =
        java.net.URL(url).file.let { if (it.startsWith("/")) it else "/$it" }

    companion object {
        private const val MOST_SITES = 256
        private val challenges = java.util.concurrent.ConcurrentHashMap<String, LoginChallenge>()
    }
}

/** Said by a download that needs a login. The site is read back from it when the person taps "Sign in". */
internal object LoginNeeded {
    private const val START = "Login needed for "

    fun messageFor(site: String): String = START + site

    fun siteIn(message: String?): String? =
        message?.takeIf { it.startsWith(START) }?.let { SiteLogins.siteOf(it.removePrefix(START)) }

    /** The site that refused [connection] because a login is missing or wrong. */
    fun siteOf(connection: HttpURLConnection): String? {
        if (LoginChallenge.of(connection) == null) return null
        return NetworkConnectionFactory.finalUrlOf(connection)?.let(SiteLogins::siteOf)
    }
}

/** The site this download needs a login for, if that is why it stopped. */
val DownloadTask.loginSite: String?
    get() = if (status == DownloadStatus.NEEDS_REFRESH) LoginNeeded.siteIn(errorMessage) else null
