package com.getter.core

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import com.getter.media.MediaPreferences

/**
 * What Getter's browser would send with a link. Links that are pasted, shared or searched for get it too, so that
 * a site where the user is signed in gives them the file as well.
 */
internal class BrowserSession private constructor(val cookies: String, val userAgent: String?) {
    companion object {
        /** Null when the browser has nothing for the site of [url], or the user doesn't want its sign-ins used. */
        fun forLink(context: Context?, url: String): BrowserSession? {
            if (context == null) return null
            MediaPreferences.init(context)
            if (!MediaPreferences.useBrowserCookies.value) return null
            // Such a site refuses apps that call themselves a browser.
            if (NetworkConnectionFactory.defaultUserAgent(DebridClient.extractHost(url)) == NetworkConnectionFactory.APP_USER_AGENT) return null
            val cookies = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
            // Some sites accept their cookies only from the browser that they gave them to.
            val userAgent = runCatching {
                WebSettings.getDefaultUserAgent(context).replace("; wv)", ")").replace("; wv;", ";")
            }.getOrNull()
            return BrowserSession(cookies, userAgent)
        }
    }
}
