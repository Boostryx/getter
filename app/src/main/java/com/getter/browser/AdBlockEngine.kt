package com.getter.browser

import android.net.Uri
import androidx.collection.LruCache
import com.getter.core.MdmFileUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** What to do with a page that is about to open. OFFER: block it, but let the person open it anyway. */
enum class NavigationVerdict { ALLOW, OFFER, BLOCK }

class AdBlockEngine(
    initialEnabled: Boolean = true,
    private val lists: BlockedHosts = FilterLists,
    /** Sites on which the strong lists are off. */
    private val isGentleSite: (host: String) -> Boolean = { false }
) {

    private val enabledState = AtomicBoolean(initialEnabled)
    private val hostBlockCache = LruCache<String, HostVerdict>(4096)
    private val requestVerdictCache = LruCache<String, Boolean>(4096)
    private val registrableBaseCache = LruCache<String, String>(2048)

    @Volatile
    private var listsVersion = 0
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
    fun isAdNavigation(url: String, pageUrl: String): Boolean = judgeNavigation(url, pageUrl) != NavigationVerdict.ALLOW

    fun judgeNavigation(url: String, pageUrl: String): NavigationVerdict {
        if (!enabledState.get()) return NavigationVerdict.ALLOW
        val normalized = url.trim().lowercase(Locale.ROOT)
        if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) return NavigationVerdict.ALLOW
        val reqHost = extractHostFast(normalized)
        if (reqHost.isEmpty()) return NavigationVerdict.ALLOW
        val originHost = if (pageUrl.isNotBlank()) extractHostFast(pageUrl.trim().lowercase(Locale.ROOT)) else ""
        when (judgeHost(reqHost, originHost)) {
            HostVerdict.AD -> return NavigationVerdict.BLOCK
            HostVerdict.STRONG_LIST -> if (!isFile(normalized) && !isGentleSite(originHost)) return NavigationVerdict.OFFER
            HostVerdict.FINE -> Unit
        }
        if (originHost.isNotEmpty() && isSameSiteDomain(reqHost, originHost)) return NavigationVerdict.ALLOW
        val isPopunder = (reqHost.count { it == '.' } >= 2 && popunderHostPrefixes.any { reqHost.startsWith(it) }) ||
            popunderMarkerRegex.containsMatchIn(normalized)
        return if (isPopunder) NavigationVerdict.BLOCK else NavigationVerdict.ALLOW
    }

    /** Strong lists also have download servers, whose files and streams are let through. Ads come from listed ad domains. */
    private fun isFile(lowerUrl: String): Boolean {
        val path = lowerUrl.substringBefore('?').substringBefore('#')
        return mediaBypassSuffixes.any { path.endsWith(it) } || MdmFileUtils.isDirectDownloadableUrl(lowerUrl)
    }

    private fun judgeHost(host: String, pageHost: String): HostVerdict {
        val verdict = verdictFor(host)
        // Whoever opens a listed site wants to use it, so its own servers work.
        val isOwnSite = verdict != HostVerdict.FINE && pageHost.isNotEmpty() && isSameSiteDomain(host, pageHost) &&
            verdictFor(pageHost) != HostVerdict.FINE
        return if (isOwnSite) HostVerdict.FINE else verdict
    }

    private fun evaluateBlock(requestUrl: String, pageUrl: String): Boolean {
        dropOldAnswers()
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
        val hostVerdict = if (reqHost.isEmpty()) HostVerdict.FINE else judgeHost(reqHost, originHost)
        if (hostVerdict == HostVerdict.AD) return true
        if (hostVerdict == HostVerdict.STRONG_LIST && !isFile(normalized) && !isGentleSite(originHost)) return true
        val pathAndQueryKey = normalized.substringBefore('#')
        val cacheKey = if (pathAndQueryKey.length <= 220) {
            "$strict|$reqHost|$sameSite|$pathAndQueryKey"
        } else {
            "$strict|$reqHost|$sameSite|len=${pathAndQueryKey.length}:${pathAndQueryKey.hashCode()}"
        }
        requestVerdictCache.get(cacheKey)?.let { return it }

        var blocked = false

        if (!sameSite && reqHost.isNotEmpty()) {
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

    /** The filter lists decide some of the remembered answers. */
    private fun dropOldAnswers() {
        val current = lists.version
        if (current == listsVersion) return
        listsVersion = current
        hostBlockCache.evictAll()
        requestVerdictCache.evictAll()
    }

    private fun verdictFor(host: String): HostVerdict {
        dropOldAnswers()
        val clean = host.removePrefix("www.")
        hostBlockCache.get(clean)?.let { return it }

        var candidate = clean
        var matched = candidate in defaultBlockedHosts
        if (!matched) {
            var dot = candidate.indexOf('.')
            while (dot != -1 && dot < candidate.length - 1) {
                candidate = candidate.substring(dot + 1)
                if (candidate in defaultBlockedHosts) {
                    matched = true
                    break
                }
                dot = candidate.indexOf('.')
            }
        }
        val verdict = if (matched) HostVerdict.AD else lists.judge(clean)
        hostBlockCache.put(clean, verdict)
        return verdict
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
        private val KNOWN_CCTLD_SLDS = com.getter.core.PublicSuffixHints.KNOWN_CCTLD_SLDS

        private val MULTI_TENANT_ROOTS = com.getter.core.PublicSuffixHints.MULTI_TENANT_ROOTS
    }
}
