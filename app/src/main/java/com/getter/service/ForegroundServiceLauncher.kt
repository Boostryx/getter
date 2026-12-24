package com.getter.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.getter.MainActivity
import com.getter.core.tr

object ForegroundServiceLauncher {

    private const val TAG = "GetterFgsLauncher"
    const val ACTION_NEEDED_NOTIFICATION_ID = 4002
    private const val ACTION_NEEDED_REQUEST_CODE = 310
    private const val ACTION_NEEDED_OPEN_REQUEST_CODE = 311
    private const val RECENT_START_WINDOW_MS = 1_500L

    /**
     * Set on every intent sent through startForegroundService / getForegroundService. The service must call
     * startForeground for those starts whatever the action is, or Android kills the app.
     */
    const val EXTRA_FGS_REQUIRED = "com.getter.service.EXTRA_FGS_REQUIRED"

    private const val STATE_PREFS = "getter_fgs_state"
    private const val KEY_TIME_LIMIT_HIT_AT = "data_sync_time_limit_hit_at"

    // Android 15+ gives dataSync services 6 h per 24 h; the budget resets once the user opens the app.
    private const val TIME_LIMIT_WINDOW_MS = 24L * 60L * 60L * 1000L

    @Volatile
    private var lastAcceptedStartMs = 0L

    @Volatile
    private var timeLimitHitAtMs: Long = -1L

    fun start(
        context: Context,
        action: String = DownloadForegroundService.ACTION_SYNC_STATE,
        postNoticeOnFailure: Boolean = true
    ): Boolean {
        val appCtx = context.applicationContext
        val intent = Intent(appCtx, DownloadForegroundService::class.java).apply {
            this.action = action
        }

        if (DownloadForegroundService.isForeground) {
            val ok = runCatching { appCtx.startService(intent) }.isSuccess
            if (ok) {
                lastAcceptedStartMs = System.currentTimeMillis()
                return true
            }
        }

        // After the time limit Android refuses every new dataSync service until the app is opened. Trying
        // anyway only produces a failed start and another notice per attempt.
        if (isTimeLimitReached(appCtx)) {
            if (postNoticeOnFailure) {
                postActionNeededNotification(appCtx)
            }
            return false
        }

        val now = System.currentTimeMillis()
        if (action == DownloadForegroundService.ACTION_ENSURE_FOREGROUND &&
            now - lastAcceptedStartMs < RECENT_START_WINDOW_MS
        ) {
            return true
        }

        intent.putExtra(EXTRA_FGS_REQUIRED, true)
        return try {
            ContextCompat.startForegroundService(appCtx, intent)
            lastAcceptedStartMs = now
            clearActionNeededNotification(appCtx)
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Foreground service start blocked for action=$action", t)
            if (isTimeLimitError(t)) {
                markTimeLimitReached(appCtx)
            }
            if (postNoticeOnFailure) {
                postActionNeededNotification(appCtx)
            }
            false
        }
    }

    fun isTimeLimitError(t: Throwable): Boolean {
        val message = t.message.orEmpty()
        return message.contains("time limit", ignoreCase = true)
    }

    fun markTimeLimitReached(context: Context) {
        val now = System.currentTimeMillis()
        timeLimitHitAtMs = now
        runCatching {
            context.applicationContext.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
                .edit().putLong(KEY_TIME_LIMIT_HIT_AT, now).apply()
        }
    }

    fun isTimeLimitReached(context: Context): Boolean {
        var hitAt = timeLimitHitAtMs
        if (hitAt < 0L) {
            hitAt = runCatching {
                context.applicationContext.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
                    .getLong(KEY_TIME_LIMIT_HIT_AT, 0L)
            }.getOrDefault(0L)
            timeLimitHitAtMs = hitAt
        }
        if (hitAt <= 0L) return false
        val age = System.currentTimeMillis() - hitAt
        return age in 0 until TIME_LIMIT_WINDOW_MS
    }

    /** The user opened Getter: Android has reset the background time budget. */
    fun onAppForegrounded(context: Context) {
        val appCtx = context.applicationContext
        if (timeLimitHitAtMs != 0L) {
            timeLimitHitAtMs = 0L
            runCatching {
                appCtx.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
                    .edit().remove(KEY_TIME_LIMIT_HIT_AT).apply()
            }
        }
        clearActionNeededNotification(appCtx)
    }

    fun postActionNeededNotification(
        context: Context,
        text: String = tr("Android paused background downloads. Tap to continue.")
    ) {
        val appCtx = context.applicationContext
        runCatching {
            DownloadForegroundService.ensureNotificationChannels(appCtx)
            if (!NotificationManagerCompat.from(appCtx).areNotificationsEnabled()) return
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return

            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val openAppIntent = Intent(appCtx, MainActivity::class.java).apply {
                this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                appCtx,
                ACTION_NEEDED_OPEN_REQUEST_CODE,
                openAppIntent,
                flags
            )
            // Once the time limit is used up only opening the app lets transfers run again, so Continue
            // opens it instead of asking for a service start Android would refuse.
            val continuePending = if (isTimeLimitReached(appCtx)) {
                openPending
            } else {
                val continueIntent = Intent(appCtx, DownloadForegroundService::class.java).apply {
                    action = DownloadForegroundService.ACTION_ENSURE_FOREGROUND
                    putExtra(EXTRA_FGS_REQUIRED, true)
                }
                PendingIntent.getForegroundService(appCtx, ACTION_NEEDED_REQUEST_CODE, continueIntent, flags)
            }

            val notification = NotificationCompat.Builder(appCtx, DownloadForegroundService.CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle(tr("Downloads are waiting"))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .addAction(android.R.drawable.ic_media_play, tr("Continue"), continuePending)
                .build()
            nm.notify(ACTION_NEEDED_NOTIFICATION_ID, notification)
        }
    }

    fun clearActionNeededNotification(context: Context) {
        runCatching {
            val nm = context.applicationContext
                .getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(ACTION_NEEDED_NOTIFICATION_ID)
        }
    }
}
