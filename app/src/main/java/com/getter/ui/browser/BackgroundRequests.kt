package com.getter.ui.browser

import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.getter.browser.TabManager
import com.getter.media.MediaPreferences
import com.getter.media.MediaSniffer

/**
 * Some sites load their videos with a service worker. Its requests don't belong to a page, so the client of a
 * [WebView] never sees them; this finds the videos in them. Call it after the profile of [webView] is set.
 */
internal fun watchBackgroundRequests(webView: WebView, tabManager: TabManager, isIncognito: Boolean) {
    runCatching {
        val hasProfiles = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        val controller = if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            WebViewCompat.getProfile(webView).serviceWorkerController
        } else {
            ServiceWorkerController.getInstance()
        }
        controller.setServiceWorkerClient(object : ServiceWorkerClient() {
            override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
                if (MediaPreferences.snifferEnabled.value) {
                    // Without profiles, all tabs share one.
                    val tabs = tabManager.tabs.value.filter { !hasProfiles || it.isIncognito == isIncognito }
                    val headers = request.requestHeaders.orEmpty()
                    // A request that doesn't say where it is from could then be from the other kind of tab.
                    val activeId = tabManager.activeTab.value.id.takeIf { tabs.distinctBy { it.isIncognito }.size == 1 }
                    val tabId = MediaSniffer.tabOfBackgroundRequest(headers, tabs.map { it.id to it.url }, activeId)
                    tabs.firstOrNull { it.id == tabId }?.let { tab ->
                        MediaSniffer.onNetworkRequest(tab.id, request.url.toString(), headers, tab.url, tab.title)
                    }
                }
                return null
            }
        })
    }
}
