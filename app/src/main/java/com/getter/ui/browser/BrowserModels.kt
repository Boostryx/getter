package com.getter.ui.browser

import android.content.Intent
import android.webkit.HttpAuthHandler
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.SslErrorHandler

internal enum class BrowserJsDialogKind { ALERT, CONFIRM, PROMPT }

internal data class BrowserJsDialogState(
    val kind: BrowserJsDialogKind,
    val title: String,
    val message: String,
    val defaultValue: String = "",
    val jsResult: JsResult? = null,
    val jsPromptResult: JsPromptResult? = null
)

internal data class SslErrorPrompt(
    val tabId: String,
    val url: String,
    val host: String,
    val reason: String,
    val handler: SslErrorHandler
)

internal data class HttpAuthPrompt(
    val tabId: String,
    val host: String,
    /** The start of the address that asks, when it is certain. */
    val site: String?,
    val realm: String,
    val isIncognito: Boolean,
    val isRetry: Boolean,
    val handler: HttpAuthHandler
)

// A site asking for the camera, microphone or location. Shown only when Getter could grant it.
internal data class SitePermissionPrompt(
    val host: String,
    val what: String,
    val onAllow: () -> Unit,
    val onDeny: () -> Unit
)

internal data class ExternalAppPrompt(
    val appLabel: String?,
    val intent: Intent,
    val sourceHost: String
)

// "Save file?" for a data: or blob: download, which skips the usual download sheet.
internal data class WebSavePrompt(
    val fileName: String,
    val sizeBytes: Long,
    val sourceHost: String,
    val onSave: () -> Unit,
    val onCancel: () -> Unit
)

// What a long press on a page pointed at: a link, an image, or an image inside a link (both).
internal data class LongPressTarget(val linkUrl: String?, val imageUrl: String?)

internal enum class GuardVerdict { ALLOW, BLOCK_SILENT, BLOCK_OFFER }

// A popup tab that has not finished its first page yet.
internal data class PopupGuard(
    val parentTabId: String,
    val parentUrl: String,
    val parentHost: String,
    // Site of the link the user tapped, or of the address the page script approved. Blank when unknown.
    val expectedHost: String,
    // The page script saw a real tap on a real control before this popup opened.
    val jsApproved: Boolean,
    val parentTrusted: Boolean,
    val firstUrl: String? = null
)

internal data class PopupApproval(val url: String, val atMs: Long)

internal enum class BlockedOpenKind { POPUP, NAVIGATION }

internal data class BlockedOpenNotice(
    val id: Long,
    val tabId: String,
    val url: String,
    val kind: BlockedOpenKind,
    val shownAtMs: Long
)
