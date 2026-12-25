package com.getter.ui.browser

import android.content.Context
import org.json.JSONObject

// Tells the page scripts to re-read the Shield state (popup guards and cosmetic CSS).
internal const val PROTECTION_SYNC_JS =
    "window.__opdSyncProtectionState && window.__opdSyncProtectionState();" +
        "window.__opdSyncCosmeticFilter && window.__opdSyncCosmeticFilter();"

internal fun loadAssetText(context: Context, path: String): String {
    return try {
        context.assets.open(path).bufferedReader().use { it.readText() }
    } catch (_: Exception) {
        ""
    }
}

// The cosmetic (ad and cookie-banner) stylesheet as a page script. It adds the style only while
// OPDHost says the Shield is on for the tab's site, and removes it again on a sync.
internal fun buildCosmeticFilterScript(css: String): String {
    if (css.isBlank()) return ""
    return buildString {
        appendLine("(function() {")
        appendLine("'use strict';")
        appendLine("var STYLE_ID = '__opd_cosmetic_filters';")
        append("var CSS = ").append(JSONObject.quote(css)).appendLine(";")
        appendLine("function isActive() {")
        appendLine("  try {")
        appendLine("    var host = window.OPDHost;")
        appendLine("    if (!host || typeof host.isCosmeticFilterActive !== 'function') return false;")
        appendLine("    return !!host.isCosmeticFilterActive(window.top === window ? location.href : '');")
        appendLine("  } catch (_) { return false; }")
        appendLine("}")
        appendLine("function sync() {")
        appendLine("  var existing = document.getElementById(STYLE_ID);")
        appendLine("  if (!isActive()) { if (existing) existing.remove(); return; }")
        appendLine("  if (existing) return;")
        appendLine("  var root = document.head || document.documentElement;")
        appendLine("  if (!root) return;")
        appendLine("  var el = document.createElement('style');")
        appendLine("  el.id = STYLE_ID;")
        appendLine("  el.textContent = CSS;")
        appendLine("  root.appendChild(el);")
        appendLine("}")
        appendLine("window.__opdSyncCosmeticFilter = sync;")
        appendLine("sync();")
        appendLine("if (!window.__opdCosmeticFilterHooked) {")
        appendLine("  window.__opdCosmeticFilterHooked = true;")
        appendLine("  document.addEventListener('DOMContentLoaded', sync, true);")
        appendLine("  window.addEventListener('load', sync, true);")
        appendLine("}")
        appendLine("})();")
    }
}

internal fun loadAssetScript(context: Context, name: String): String {
    return try {
        context.assets.open("scripts/$name").bufferedReader().use { it.readText() }
    } catch (_: Exception) {
        ""
    }
}

// Wraps the Normal and Strict popup scripts so each page picks one when it starts, from the
// mode the app reports. Both are self-contained IIFEs and share the same "already active" flag.
internal fun buildPopupDefuserScript(normalJs: String, strictJs: String): String {
    if (normalJs.isBlank() || strictJs.isBlank()) return normalJs.ifBlank { strictJs }
    return buildString {
        appendLine("(function() {")
        appendLine("var opdStrict = false;")
        append("try { opdStrict = !!(window.OPDHost && typeof window.OPDHost.isStrictPopupMode === 'function' && ")
        appendLine("window.OPDHost.isStrictPopupMode(location.href)); } catch (_) {}")
        appendLine("if (opdStrict) {")
        appendLine(strictJs)
        appendLine("} else {")
        appendLine(normalJs)
        appendLine("}")
        appendLine("})();")
    }
}
