package com.getter.browser

import android.content.Context
import android.net.Uri
import android.util.LruCache
import com.getter.core.NetworkConnectionFactory
import com.getter.core.UserPreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class AdBlockEngine(initialEnabled: Boolean = true) {

    private val enabledState = AtomicBoolean(initialEnabled)
    private val hostBlockCache = LruCache<String, Boolean>(4096)
    private val requestVerdictCache = LruCache<String, Boolean>(4096)
    private val registrableBaseCache = LruCache<String, String>(2048)
    private val _blockedCount = MutableStateFlow(0)
    val blockedCount: StateFlow<Int> = _blockedCount.asStateFlow()

    private val _blockedPopups = MutableStateFlow(0)
    val blockedPopups: StateFlow<Int> = _blockedPopups.asStateFlow()

    var isEnabled: Boolean
        get() = enabledState.get()
        set(value) = enabledState.set(value)

    fun incrementBlockedCount(): Int {
        _blockedCount.update { it + 1 }
        return _blockedCount.value
    }

    fun incrementBlockedPopups(): Int {
        _blockedPopups.update { it + 1 }
        _blockedCount.update { it + 1 }
        return _blockedPopups.value
    }

    fun resetStats() {
        _blockedCount.value = 0
        _blockedPopups.value = 0
    }

    private val defaultBlockedHosts: Set<String> = hashSetOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "adnxs.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "criteo.net",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "mgid.com",
        "revcontent.com",
        "scorecardresearch.com",
        "quantserve.com",
        "moatads.com",
        "doubleverify.com",
        "adsrvr.org",
        "amazon-adsystem.com",
        "google-analytics.com",
        "googletagmanager.com",
        "hotjar.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "clickadu.com",
        "adsterra.com",
        "adsterratools.com",
        "exoclick.com",
        "hilltopads.net",
        "adcash.com",
        "monetag.com",
        "yuhuads.com",
        "trafficjunky.com",
        "trafficjunky.net",
        "juicyads.com",
        "bet365.com",
        "affiliates.bet365.com",
        "1xbet.com",
        "mostbet.com",
        "melbet.com",
        "onclickads.net",
        "onclkds.com",
        "galaksion.com",
        "evadav.com",
        "richads.com",
        "pushground.com",
        "rollerads.com",
        "admaven.com",
        "adtng.com",
        "trafficstars.com",
        "plugrush.com",
        "ero-advertising.com",
        "adxpansion.com",
        "bidvertiser.com",
        "zeropark.com",
        "trafficfactory.biz",
        "adspyglass.com",
        "tsyndicate.com",
        "realsrv.com",
        "syndication.realsrv.com",
        "acint.net",
        "24smi.info",
        "adskeeper.com",
        "lentainform.com",
        "popunder.net",
        "popmyads.com",
        "clickaine.com",
        "ad-maven.com",
        "ufpcdn.com",
        "histats.com",
        "rtmark.net",
        "twinrdsyn.com",
        "itzel.run",
        "alwingulla.com",
        "bidgear.com",
        "adtelligent.com",
        "casalemedia.com",
        "media.net",
        "3lift.com",
        "indexww.com",
        "lijit.com",
        "sovrn.com",
        "sharethrough.com",
        "teads.tv",
        "adtrafficquality.google",
        "fundingchoicesmessages.google.com",
        "adform.net",
        "smartadserver.com",
        "bidswitch.net",
        "gumgum.com",
        "yieldmo.com",
        "kargo.com",
        "spotxchange.com",
        "inmobi.com",
        "applovin.com",
        "vungle.com",
        "chartboost.com",
        "ironsrc.com",
        "mc.yandex.ru",
        "an.yandex.ru",
        "connect.facebook.net",
        "ads-twitter.com",
        "static.ads-twitter.com",
        "bat.bing.com",
        "imasdk.googleapis.com",
        "s0.2mdn.net",
        "analytics.tiktok.com",
        "tr.snapchat.com",
        "ads.linkedin.com",
        "px.ads.linkedin.com",
        "ads.pinterest.com",
        "adcolony.com",
        "unityads.unity3d.com",
        "chartbeat.com",
        "nr-data.net",
        "mixpanel.com",
        "amplitude.com",
        "clarity.ms",
        "fullstory.com",
        "crazyegg.com",
        "adjust.com",
        "appsflyer.com",
        "kochava.com",
        "singular.net",
        "adsafeprotected.com",
        "flashtalking.com",
        "serving-sys.com",
        "zedo.com",
        "bidr.io",
        "krxd.net",
        "bluekai.com",
        "exelator.com",
        "rlcdn.com",
        "agkn.com",
        "crwdcntrl.net",
        "demdex.net",
        "omtrdc.net",
        "2o7.net"
    )

    private val blockedSubdomainPrefixes: List<String> = listOf(
        "ads.",
        "ad.",
        "adserver.",
        "adservice.",
        "banner.",
        "banners.",
        "popads.",
        "popunder.",
        "popup.",
        "telemetry.",
        "tracker.",
        "tracking.",
        "pixel.",
        "click.",
        "syndication."
    )

    // "redirect_url=" is left out on purpose: sign-in and checkout requests carry it.
    private val suspiciousUrlRegex = Regex(
        pattern = """(/ads/|/adserver/|/pagead/|/popunder|/popads|/adsbygoogle|vast\.xml|[?&](clicktag|ad_id|zoneid|popunder|ad_slot|adunit|banner_id|camp_id|creative_id|aff_id|clickid)=)""",
        option = RegexOption.IGNORE_CASE
    )

    // Strict popup mode keeps the older, broader pattern, "redirect_url=" included.
    private val strictSuspiciousUrlRegex = Regex(
        pattern = """(/ads/|/adserver/|/pagead/|/popunder|/popads|/adsbygoogle|vast\.xml|[?&](clicktag|ad_id|zoneid|popunder|redirect_url|ad_slot|adunit|banner_id|camp_id|creative_id|aff_id|clickid)=)""",
        option = RegexOption.IGNORE_CASE
    )

    /** Set from the browser's popup mode: STRICT also blocks requests carrying "redirect_url=". */
    @Volatile
    var strictMode: Boolean = false

    private val popunderHostPrefixes: List<String> = listOf("popads.", "popunder.")

    private val popunderMarkerRegex = Regex(
        pattern = """(/popunder|/popads|[?&](popunder|zoneid|clicktag|adunit|banner_id)=)""",
        option = RegexOption.IGNORE_CASE
    )

    private val sketchyCrossOriginKeywords = listOf(
        "bet365",
        "1xbet",
        "mostbet",
        "melbet",
        "popads",
        "propeller",
        "adsterra",
        "clickadu",
        "exoclick",
        "hilltopads",
        "adcash",
        "monetag",
        "yuhuads",
        "trafficjunky",
        "juicyads",
        "onclickads",
        "onclkds",
        "galaksion",
        "evadav",
        "richads",
        "admaven",
        "realsrv",
        "tsyndicate",
        "adspyglass"
    )

    private val mediaBypassSuffixes = listOf(
        ".mp4", ".m3u8", ".webm", ".mkv", ".mpd", ".ts", ".m4s", ".mp3", ".m4a"
    )

    fun isAdOrTracker(url: String): Boolean {
        return evaluateBlock(requestUrl = url, pageUrl = "")
    }

    fun shouldBlockRequest(requestUrl: String, pageUrl: String): Boolean {
        if (!enabledState.get()) return false
        return evaluateBlock(requestUrl = requestUrl, pageUrl = pageUrl)
    }

    /**
     * Verdict for loading a whole page: a tab, a popup, or a redirect hop of either. Only curated
     * ad/tracker/popunder domains and unmistakable popunder markers count. The broader sub-resource
     * heuristics ("ads." hosts, ad-ish paths, tracking parameters) are left out because ordinary
     * sites, sign-in redirects and download mirrors trip them.
     */
    fun isAdNavigation(url: String, pageUrl: String): Boolean {
        if (!enabledState.get()) return false
        val normalized = url.trim().lowercase(Locale.ROOT)
        if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) return false
        val reqHost = extractHostFast(normalized)
        if (reqHost.isEmpty()) return false
        if (matchesBlockedDomain(reqHost)) return true
        val originHost = if (pageUrl.isNotBlank()) extractHostFast(pageUrl.trim().lowercase(Locale.ROOT)) else ""
        if (originHost.isNotEmpty() && isSameSiteDomain(reqHost, originHost)) return false
        if (reqHost.count { it == '.' } >= 2 && popunderHostPrefixes.any { reqHost.startsWith(it) }) return true
        return popunderMarkerRegex.containsMatchIn(normalized)
    }

    private fun evaluateBlock(requestUrl: String, pageUrl: String): Boolean {
        val raw = requestUrl.trim()
        if (raw.isEmpty()) return false

        val normalized = raw.lowercase(Locale.ROOT)
        if (normalized.startsWith("blob:") ||
            normalized.startsWith("data:") ||
            normalized.startsWith("about:") ||
            normalized.startsWith("javascript:")
        ) {
            return false
        }

        val reqHost = extractHostFast(normalized)
        val originHost = if (pageUrl.isNotBlank()) extractHostFast(pageUrl.lowercase(Locale.ROOT)) else ""
        val sameSite = reqHost.isNotEmpty() && originHost.isNotEmpty() && isSameSiteDomain(reqHost, originHost)

        val strict = strictMode
        val pathAndQueryKey = normalized.substringBefore('#')
        val cacheKey = if (pathAndQueryKey.length <= 220) {
            "$strict|$reqHost|$sameSite|$pathAndQueryKey"
        } else {
            "$strict|$reqHost|$sameSite|len=${pathAndQueryKey.length}:${pathAndQueryKey.hashCode()}"
        }
        requestVerdictCache.get(cacheKey)?.let { return it }

        var blocked = false

        if (reqHost.isNotEmpty() && matchesBlockedDomain(reqHost)) {
            blocked = true
        }

        if (!blocked && !sameSite && reqHost.isNotEmpty()) {
            if (reqHost.count { it == '.' } >= 2 && blockedSubdomainPrefixes.any { reqHost.startsWith(it) }) {
                blocked = true
            } else if (sketchyCrossOriginKeywords.any { reqHost.contains(it) }) {
                blocked = true
            }
        }

        if (!blocked && !sameSite) {
            val pathPart = normalized.substringBefore('?').substringBefore('#')
            val isDirectMediaStream = mediaBypassSuffixes.any { pathPart.endsWith(it) }
            val urlPattern = if (strict) strictSuspiciousUrlRegex else suspiciousUrlRegex
            if (!isDirectMediaStream && urlPattern.containsMatchIn(normalized)) {
                blocked = true
            }
        }

        requestVerdictCache.put(cacheKey, blocked)
        return blocked
    }

    fun invalidateCaches() {
        hostBlockCache.evictAll()
        requestVerdictCache.evictAll()
        registrableBaseCache.evictAll()
    }

    private fun isDomainInBlocklists(domain: String): Boolean {
        return defaultBlockedHosts.contains(domain) || dynamicBlockedHosts.contains(domain)
    }

    private fun matchesBlockedDomain(host: String): Boolean {
        val clean = host.removePrefix("www.")
        hostBlockCache.get(clean)?.let { return it }

        var candidate = clean
        var matched = isDomainInBlocklists(candidate)
        if (!matched) {
            var dot = candidate.indexOf('.')
            while (dot != -1 && dot < candidate.length - 1) {
                candidate = candidate.substring(dot + 1)
                if (isDomainInBlocklists(candidate)) {
                    matched = true
                    break
                }
                dot = candidate.indexOf('.')
            }
        }
        hostBlockCache.put(clean, matched)
        return matched
    }

    fun isSameSiteDomain(hostA: String, hostB: String): Boolean {
        val baseA = registrableBase(hostA)
        val baseB = registrableBase(hostB)
        return baseA.isNotEmpty() && baseA == baseB
    }

    private fun registrableBase(host: String): String {
        val clean = host.trim().lowercase(Locale.ROOT).removePrefix("www.")
        if (clean.isEmpty()) return ""
        registrableBaseCache.get(clean)?.let { return it }

        val parts = clean.split('.').filter { it.isNotBlank() }
        val result = when {
            parts.size <= 2 -> clean
            else -> {
                val lastTwo = "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
                val sld = parts[parts.size - 2]
                val tld = parts[parts.size - 1]
                val isMultiTenant = lastTwo in MULTI_TENANT_ROOTS
                val isKnownCcSld = tld.length == 2 && sld in KNOWN_CCTLD_SLDS
                if ((isMultiTenant || isKnownCcSld) && parts.size >= 3) {
                    parts.takeLast(3).joinToString(".")
                } else {
                    lastTwo
                }
            }
        }
        registrableBaseCache.put(clean, result)
        return result
    }

    private fun extractHostFast(lowerUrl: String): String {
        val schemeIdx = lowerUrl.indexOf("://")
        val start = if (schemeIdx >= 0) schemeIdx + 3 else return parseHostFallback(lowerUrl)
        var end = lowerUrl.length
        for (i in start until lowerUrl.length) {
            val ch = lowerUrl[i]
            if (ch == '/' || ch == '?' || ch == '#') {
                end = i
                break
            }
        }
        if (end <= start) return ""
        var hostSlice = lowerUrl.substring(start, end)
        val atIdx = hostSlice.lastIndexOf('@')
        if (atIdx >= 0) {
            hostSlice = hostSlice.substring(atIdx + 1)
        }
        if (hostSlice.startsWith("[")) {
            val closeBracket = hostSlice.indexOf(']')
            return if (closeBracket > 0) hostSlice.substring(0, closeBracket + 1) else parseHostFallback(lowerUrl)
        }
        val colonIdx = hostSlice.indexOf(':')
        if (colonIdx >= 0) {
            hostSlice = hostSlice.substring(0, colonIdx)
        }
        return hostSlice.trim().removePrefix("www.")
    }

    private fun parseHostFallback(url: String): String {
        return try {
            Uri.parse(url).host?.lowercase(Locale.ROOT)?.removePrefix("www.").orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    companion object {
        private val WHITESPACE_SPLIT_RE = Regex("""\s+""")

        private val KNOWN_CCTLD_SLDS = com.getter.core.PublicSuffixHints.KNOWN_CCTLD_SLDS

        private val MULTI_TENANT_ROOTS = com.getter.core.PublicSuffixHints.MULTI_TENANT_ROOTS

        private const val DYNAMIC_HOSTS_FILE = "adblock_dynamic_hosts.txt"
        private const val MAX_DYNAMIC_HOSTS = 60_000

        private val FILTER_FEED_URLS = listOf(
            "https://small.oisd.nl/domainswild2",
            "https://cdn.jsdelivr.net/gh/StevenBlack/hosts@master/hosts",
            "https://cdn.jsdelivr.net/gh/AdAway/adaway.github.io@master/hosts.txt",
            "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=nohtml&showintro=0&mimetype=plaintext",
            "https://adaway.org/hosts.txt"
        )

        @Volatile
        private var dynamicBlockedHosts: Set<String> = emptySet()

        fun loadDynamicBlocklist(context: Context) {
            runCatching {
                val file = File(context.applicationContext.filesDir, DYNAMIC_HOSTS_FILE)
                if (!file.exists() || !file.isFile) {
                    dynamicBlockedHosts = emptySet()
                    if (UserPreferencesManager.adblockDynamicDomainCount.value != 0) {
                        UserPreferencesManager.setAdblockFilterMetadata(0, 0L)
                    }
                    return
                }
                val loaded = HashSet<String>(16_384)
                file.bufferedReader(Charsets.UTF_8).use { reader ->
                    reader.lineSequence()
                        .takeWhile { loaded.size < MAX_DYNAMIC_HOSTS }
                        .forEach { raw ->
                            val d = raw.trim().lowercase(Locale.ROOT)
                            if (d.isNotEmpty()) {
                                loaded.add(d)
                            }
                        }
                }
                dynamicBlockedHosts = loaded
                if (UserPreferencesManager.adblockDynamicDomainCount.value != loaded.size) {
                    UserPreferencesManager.setAdblockFilterMetadata(
                        domainCount = loaded.size,
                        updatedAtMs = UserPreferencesManager.adblockFiltersUpdatedAtMs.value
                    )
                }
            }
        }

        private fun parseFilterDomainToken(rawLine: String): String? {
            val cleanLine = rawLine.substringBefore('#').trim().lowercase(Locale.ROOT)
            if (cleanLine.isEmpty() ||
                cleanLine.startsWith("!") ||
                cleanLine.startsWith("@@") ||
                cleanLine.startsWith("::") ||
                cleanLine.startsWith("[")
            ) {
                return null
            }

            var token = when {
                cleanLine.startsWith("127.0.0.1") ||
                    cleanLine.startsWith("0.0.0.0") ||
                    cleanLine.startsWith("::1") -> {
                    WHITESPACE_SPLIT_RE.split(cleanLine, limit = 3).getOrNull(1).orEmpty()
                }
                else -> cleanLine
            }

            if (token.startsWith("||")) {
                token = token.removePrefix("||")
            }
            val caretIdx = token.indexOf('^')
            if (caretIdx >= 0) {
                token = token.substring(0, caretIdx)
            }
            val dollarIdx = token.indexOf('$')
            if (dollarIdx >= 0) {
                token = token.substring(0, dollarIdx)
            }
            token = token
                .removePrefix("*.")
                .removePrefix(".")
                .removePrefix("www.")
                .trim()

            if (token.length !in 4..120 ||
                token == "localhost" ||
                token == "localhost.localdomain" ||
                token == "0.0.0.0" ||
                token == "127.0.0.1" ||
                token == "broadcasthost" ||
                token == "local" ||
                '.' !in token ||
                token.contains(' ') ||
                token.contains('/') ||
                token.contains(':') ||
                token.contains('*')
            ) {
                return null
            }
            return token
        }

        suspend fun refreshFiltersFromNetwork(context: Context): Result<Int> = withContext(Dispatchers.IO) {
            runCatching {
                val appCtx = context.applicationContext
                val mergedDomains = HashSet<String>(16_384)
                var successfulFeeds = 0
                var lastErr: Throwable? = null

                for (feedUrl in FILTER_FEED_URLS) {
                    if (mergedDomains.size >= MAX_DYNAMIC_HOSTS) break
                    val attempt = runCatching {
                        val conn = NetworkConnectionFactory.openConnection(feedUrl).apply {
                            connectTimeout = 10_000
                            readTimeout = 12_000
                            instanceFollowRedirects = true
                            setRequestProperty("User-Agent", "Getter/1.0")
                        }
                        try {
                            if (conn.responseCode !in 200..299) {
                                throw IllegalStateException("HTTP ${conn.responseCode}")
                            }
                            var feedAccepted = 0
                            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                                reader.lineSequence()
                                    .takeWhile { mergedDomains.size < MAX_DYNAMIC_HOSTS }
                                    .forEach { rawLine ->
                                        val token = parseFilterDomainToken(rawLine) ?: return@forEach
                                        mergedDomains.add(token)
                                        feedAccepted++
                                    }
                            }
                            feedAccepted
                        } finally {
                            conn.disconnect()
                        }
                    }
                    val count = attempt.getOrDefault(0)
                    if (attempt.isSuccess && count >= 100) {
                        successfulFeeds++
                        if (successfulFeeds >= 2 || mergedDomains.size >= MAX_DYNAMIC_HOSTS) {
                            break
                        }
                    } else {
                        lastErr = attempt.exceptionOrNull()
                    }
                }

                if (mergedDomains.size < 100) {
                    throw IllegalStateException(lastErr?.message ?: "Unable to fetch AdBlock filter lists")
                }

                val targetFile = File(appCtx.filesDir, DYNAMIC_HOSTS_FILE)
                val tmpFile = File(appCtx.filesDir, "$DYNAMIC_HOSTS_FILE.tmp")
                tmpFile.bufferedWriter(Charsets.UTF_8).use { writer ->
                    for (domain in mergedDomains) {
                        writer.write(domain)
                        writer.newLine()
                    }
                }
                if (!tmpFile.renameTo(targetFile)) {
                    tmpFile.copyTo(targetFile, overwrite = true)
                    tmpFile.delete()
                }

                dynamicBlockedHosts = mergedDomains
                UserPreferencesManager.setAdblockFilterMetadata(mergedDomains.size)
                mergedDomains.size
            }
        }
    }
}
