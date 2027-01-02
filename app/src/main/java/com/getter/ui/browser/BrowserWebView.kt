package com.getter.ui.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.getter.core.tr
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.roundToInt

private const val THUMBNAIL_WIDTH_PX = 320

// A WebView that reports when the page itself is pulled past its top edge (used by pull-to-refresh).
internal class GetterWebView(context: Context) : WebView(context) {
    var onTopOverscroll: (() -> Unit)? = null

    /** Set while the browser's bars slide with the finger on this page. */
    var slidingBars: () -> SlidingBars? = { null }

    /** How far the page can still scroll down, in pixels. */
    val roomBelow: Int get() = computeVerticalScrollRange() - computeVerticalScrollExtent() - scrollY

    // Only passes the finger on, so the WebView still handles clicks itself.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean =
        slidingBars()?.onTouch(this, event) { super.onTouchEvent(it) } ?: super.onTouchEvent(event)

    override fun onOverScrolled(scrollX: Int, scrollY: Int, clampedX: Boolean, clampedY: Boolean) {
        super.onOverScrolled(scrollX, scrollY, clampedX, clampedY)
        if (clampedY && scrollY <= 0) onTopOverscroll?.invoke()
        if (clampedY && scrollY > 0) slidingBars()?.onEndPulled()
    }
}

internal fun cookieManagerForTab(isIncognito: Boolean, webView: WebView?): CookieManager {
    if (isIncognito && webView != null && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
        runCatching { WebViewCompat.getProfile(webView).cookieManager }.getOrNull()?.let { return it }
    }
    return CookieManager.getInstance()
}

internal object IncognitoCookieFallback {
    private val freshHosts = LinkedHashSet<String>()

    fun noteVisit(url: String) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        val host = runCatching { Uri.parse(url).host?.lowercase(Locale.ROOT) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return
        synchronized(freshHosts) {
            if (host in freshHosts) return
            val existing = runCatching { CookieManager.getInstance().getCookie("https://$host/") }.getOrNull()
            if (existing.isNullOrBlank()) freshHosts.add(host)
        }
    }

    fun purge() {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        val hosts = synchronized(freshHosts) { freshHosts.toList().also { freshHosts.clear() } }
        if (hosts.isEmpty()) return
        val cm = CookieManager.getInstance()
        hosts.forEach { host ->
            val url = "https://$host/"
            val names = runCatching { cm.getCookie(url) }.getOrNull().orEmpty()
                .split(';')
                .map { it.substringBefore('=').trim() }
                .filter { it.isNotEmpty() }
            val labels = host.split('.')
            val domains = if (labels.size >= 2) {
                (0 until labels.size - 1).map { labels.drop(it).joinToString(".") }
            } else {
                emptyList()
            }
            names.forEach { name ->
                runCatching { cm.setCookie(url, "$name=; Max-Age=0; Path=/") }
                domains.forEach { domain ->
                    runCatching { cm.setCookie(url, "$name=; Max-Age=0; Path=/; Domain=$domain") }
                }
            }
        }
        runCatching { cm.flush() }
    }
}

// Small RGB_565 preview of what a page view shows right now, at most THUMBNAIL_WIDTH_PX wide.
internal fun captureViewThumbnail(view: View): ImageBitmap? {
    val w = view.width
    val h = view.height
    if (w <= 0 || h <= 0) return null
    return runCatching {
        val scale = THUMBNAIL_WIDTH_PX.toFloat() / w
        val visibleHeight = minOf(h, (w * 1.4f).toInt())
        val outW = THUMBNAIL_WIDTH_PX
        val outH = (visibleHeight * scale).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.scale(scale, scale)
        canvas.translate(-view.scrollX.toFloat(), -view.scrollY.toFloat())
        view.draw(canvas)
        bitmap.asImageBitmap()
    }.getOrNull()
}

internal fun destroyWebViewSafely(webView: WebView?) {
    if (webView == null) return
    runCatching {
        webView.stopLoading()
        webView.onPause()
        webView.removeJavascriptInterface("OPDHost")
        webView.webChromeClient = null
        webView.setDownloadListener(null)
        webView.setOnLongClickListener(null)
        webView.setFindListener(null)
        webView.loadUrl("about:blank")
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.removeAllViews()
        webView.destroy()
    }
}

// Web SQL is deprecated, but some older sites still use it, so normal tabs keep it on.
@Suppress("DEPRECATION")
internal fun WebSettings.setWebSqlEnabled(enabled: Boolean) {
    databaseEnabled = enabled
}

// Going back shows a page as it was left, instead of loading it again. Google still calls this experimental, and its
// list of features for code checks doesn't have it yet.
@SuppressLint("WrongConstant")
@androidx.annotation.OptIn(WebSettingsCompat.ExperimentalBackForwardCache::class)
internal fun WebSettings.keepLeftPages() {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.BACK_FORWARD_CACHE)) {
        runCatching { WebSettingsCompat.setBackForwardCacheEnabled(this, true) }
    }
}

// evaluateJavascript hands back JSON: a quoted string, or null.
internal fun decodeJsStringResult(raw: String?): String {
    val t = raw?.trim().orEmpty()
    if (t.isEmpty() || t == "null" || t == "undefined") return ""
    if (!t.startsWith("\"")) return t
    return runCatching { org.json.JSONTokener(t).nextValue() as? String }.getOrNull().orEmpty()
}

internal fun emptyOkResponse(): WebResourceResponse {
    return WebResourceResponse(
        "text/plain",
        StandardCharsets.UTF_8.name(),
        200,
        "OK",
        mapOf("Access-Control-Allow-Origin" to "*"),
        ByteArrayInputStream(ByteArray(0))
    )
}

internal fun mapFriendlyWebError(rawDesc: String, nerdMode: Boolean): String {
    val clean = rawDesc.trim()
    val plain = when {
        clean.contains("ERR_NAME_NOT_RESOLVED", ignoreCase = true) ->
            tr("Website address could not be found. Check the spelling or your internet connection.")
        clean.contains("ERR_INTERNET_DISCONNECTED", ignoreCase = true) ->
            tr("You're offline. Reconnect to Wi-Fi or mobile data and try again.")
        clean.contains("ERR_TIMED_OUT", ignoreCase = true) ||
            clean.contains("ERR_CONNECTION_TIMED_OUT", ignoreCase = true) ->
            tr("Connection timed out. The website took too long to respond.")
        clean.contains("ERR_CONNECTION_REFUSED", ignoreCase = true) ->
            tr("The website refused the connection.")
        clean.contains("ERR_CONNECTION_RESET", ignoreCase = true) ||
            clean.contains("ERR_NETWORK_CHANGED", ignoreCase = true) ||
            clean.contains("ERR_ADDRESS_UNREACHABLE", ignoreCase = true) ->
            tr("Network connection was interrupted or the server is unreachable.")
        clean.contains("ERR_SSL", ignoreCase = true) ||
            clean.contains("CERT_", ignoreCase = true) ->
            tr("Could not establish a secure connection to this website.")
        clean.contains("ERR_TOO_MANY_REDIRECTS", ignoreCase = true) ->
            tr("This page redirected too many times.")
        else -> tr("Could not load this web page. Check your connection and try again.")
    }
    return if (nerdMode && clean.isNotBlank() && !clean.equals(plain, ignoreCase = true)) {
        "$plain ($clean)"
    } else {
        plain
    }
}

internal fun sslErrorReason(error: SslError?): String = when (error?.primaryError) {
    SslError.SSL_EXPIRED -> tr("The site's security certificate has expired.")
    SslError.SSL_NOTYETVALID -> tr("The site's security certificate isn't valid yet.")
    SslError.SSL_IDMISMATCH -> tr("The security certificate belongs to a different site.")
    SslError.SSL_UNTRUSTED -> tr("The security certificate isn't from a trusted authority.")
    SslError.SSL_DATE_INVALID -> tr("The security certificate's date is invalid.")
    else -> tr("The site's security certificate has a problem.")
}

internal fun isPermissionDeclared(context: Context, permission: String): Boolean = runCatching {
    val pm = context.packageManager
    val info = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
    } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    }
    info.requestedPermissions?.contains(permission) == true
}.getOrDefault(false)

internal tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
