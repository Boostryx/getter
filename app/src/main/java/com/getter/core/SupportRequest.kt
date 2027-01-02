package com.getter.core

import android.content.Context

/**
 * Asks once, and never again, whether someone who uses Getter wants to support it: only after several downloads
 * went well over a few days, and not when they hid the support card or have already opened one of its links.
 */
object SupportRequest {
    private const val PREFS = "getter_support"
    private const val KEY_FINISHED = "finished_downloads"
    private const val KEY_FIRST_AT = "first_finished_at"
    private const val KEY_ANSWERED = "answered"

    private const val ENOUGH_DOWNLOADS = 10
    private const val ENOUGH_TIME_MS = 3 * 24 * 60 * 60 * 1000L

    internal fun isTime(finished: Int, firstAt: Long, now: Long): Boolean =
        finished >= ENOUGH_DOWNLOADS && firstAt > 0 && now - firstAt >= ENOUGH_TIME_MS

    /** Counts a download that went well. */
    @Synchronized
    fun countFinished(context: Context) {
        val prefs = prefs(context)
        val finished = prefs.getInt(KEY_FINISHED, 0)
        if (finished >= ENOUGH_DOWNLOADS || prefs.getBoolean(KEY_ANSWERED, false)) return
        val edit = prefs.edit().putInt(KEY_FINISHED, finished + 1)
        if (finished == 0) edit.putLong(KEY_FIRST_AT, System.currentTimeMillis())
        edit.apply()
    }

    fun isDue(context: Context): Boolean {
        if (!UserPreferencesManager.showSupportCard.value || UserPreferencesManager.supportAsked.value) return false
        val prefs = prefs(context)
        return !prefs.getBoolean(KEY_ANSWERED, false) &&
            isTime(prefs.getInt(KEY_FINISHED, 0), prefs.getLong(KEY_FIRST_AT, 0), System.currentTimeMillis())
    }

    /** Kept twice: with the settings, so a new phone doesn't ask again, and here, so an older backup doesn't undo it. */
    fun neverAskAgain(context: Context) {
        UserPreferencesManager.setSupportAsked()
        prefs(context).edit().putBoolean(KEY_ANSWERED, true).apply()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
