package com.getter.browser

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Keeps a page that crashed Getter from being opened again by itself.
 *
 * Android draws web pages inside the app's own process. A page with very heavy graphics can crash the phone's
 * graphics driver, and Getter with it. As the last tab comes back at the start, Getter then crashed again and again.
 * So the tab on screen is written down for as long as it is there: found at the next start, it ended Getter.
 * Only the ids of tabs are kept, never an address.
 */
internal object PageCrashGuard {
    private const val PREFS_NAME = "getter_page_crash_guard"
    private const val KEY_TAB_ON_SCREEN = "tab_on_screen"
    private const val KEY_HELD_TABS = "held_tabs"
    private const val SECOND_CRASH_WITHIN_MS = 60_000L

    private var prefs: SharedPreferences? = null
    private var tabOnScreen: String? = null
    private val lastPageCrashMs = HashMap<String, Long>()

    private val _heldTabs = MutableStateFlow<Set<String>>(emptySet())

    /** Tabs whose page waits until the user opens it. */
    val heldTabs: StateFlow<Set<String>> = _heldTabs.asStateFlow()

    /** Gives [heldTabs]. Has to run before the first tab loads; later calls don't look for a crash again. */
    @Synchronized
    fun start(context: Context): StateFlow<Set<String>> {
        if (prefs != null) return heldTabs
        val app = context.applicationContext
        val store = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = store
        _heldTabs.value = store.getStringSet(KEY_HELD_TABS, null)?.toSet().orEmpty()
        val tabId = store.getString(KEY_TAB_ON_SCREEN, null) ?: return heldTabs
        store.edit().remove(KEY_TAB_ON_SCREEN).apply()
        if (canBeThePagesFault(lastExitReason(app))) hold(tabId)
        return heldTabs
    }

    /** The normal tab whose page is on screen now, or null for none. */
    @Synchronized
    fun pageOnScreen(tabId: String?) {
        if (tabId == tabOnScreen) return
        tabOnScreen = tabId
        prefs?.edit()?.putString(KEY_TAB_ON_SCREEN, tabId)?.apply()
    }

    /** A page crashed without taking Getter along. It may load again by itself once, but not in circles. */
    @Synchronized
    fun pageCrashed(tabId: String, nowMs: Long) {
        val last = lastPageCrashMs.put(tabId, nowMs)
        if (last != null && nowMs - last < SECOND_CRASH_WITHIN_MS) hold(tabId)
    }

    fun hold(tabId: String) = changeHeld { it + tabId }

    fun release(tabId: String) = changeHeld { it - tabId }

    /** Forgets tabs that were closed. */
    fun keepOnly(openTabs: Set<String>) = changeHeld { it intersect openTabs }

    @Synchronized
    private fun changeHeld(change: (Set<String>) -> Set<String>) {
        val before = _heldTabs.value
        val after = change(before)
        if (after == before) return
        _heldTabs.value = after
        prefs?.edit()?.putStringSet(KEY_HELD_TABS, after)?.apply()
    }

    fun isHeld(tabId: String): Boolean = tabId in _heldTabs.value

    /** False when Getter was ended by the user or by an update. Before Android 11 the reason isn't known (null). */
    internal fun canBeThePagesFault(exitReason: Int?): Boolean = when (exitReason) {
        ApplicationExitInfo.REASON_USER_REQUESTED,
        ApplicationExitInfo.REASON_USER_STOPPED,
        ApplicationExitInfo.REASON_PERMISSION_CHANGE,
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> false
        else -> true
    }

    private fun lastExitReason(context: Context): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            context.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(context.packageName, 0, 5)
                .firstOrNull { it.processName == context.packageName }
                ?.reason
        }.getOrNull()
    }
}
