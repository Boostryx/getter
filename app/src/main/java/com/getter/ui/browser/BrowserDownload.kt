package com.getter.ui.browser

/** A link in the browser that is to be downloaded, with what its site needs to know the user. */
data class BrowserDownload(
    val url: String,
    val title: String,
    val cookies: String,
    val userAgent: String,
    val refererUrl: String,
    val isIncognito: Boolean,
    // The server answered the browser with a file: more than a link that looks like one.
    val gotFile: Boolean = false
)
