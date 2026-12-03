package com.getter.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.getter.MainActivity

/**
 * Single entry point for (re)starting [DownloadForegroundService] from code that may run while the
 * app is in the background (network reconnect, scheduler alarms, boot, torrent engine callbacks).
 *
 * Android 12+ refuses `startForegroundService()` from the background unless an exemption applies
 * (exact alarm, notification action, visible UI, ...), and Android 15 additionally forbids
 * `dataSync` foreground services from `BOOT_COMPLETED`. Previously those failures were swallowed
 * by `runCatching`, so auto-resume and scheduled downloads silently stalled.
 *
 * This launcher never hides the failure: it reports it to the caller (so unprotected work is not
 * started) and posts a visible "tap to continue" notification whose action is itself an exempt
 * way to start the service.
 */
object ForegroundServiceLauncher {

    private const val TAG = "GetterFgsLauncher"
    const val ACTION_NEEDED_NOTIFICATION_ID = 4002
    private const val ACTION_NEEDED_REQUEST_CODE = 310
    private const val ACTION_NEEDED_OPEN_REQUEST_CODE = 311
    private const val RECENT_START_WINDOW_MS = 1_500L

    @Volatile
    private var lastAcceptedStartMs = 0L

    /**
     * Starts (or pokes) the service with [action].
     *
     * @return `true` when Android accepted the request, or the service is already running in the
     * foreground and was simply notified. `false` when the platform blocked the start; in that case
     * a visible notification asking the user to tap to continue has already been posted.
     */
    fun start(
        context: Context,
        action: String = DownloadForegroundService.ACTION_SYNC_STATE,
        postNoticeOnFailure: Boolean = true
    ): Boolean {
        val appCtx = context.applicationContext
        val intent = Intent(appCtx, DownloadForegroundService::class.java).apply {
            this.action = action
        }

        // Already protected: a plain startService() to a foreground service is always allowed.
        if (DownloadForegroundService.isForeground) {
            val ok = runCatching { appCtx.startService(intent) }.isSuccess
            if (ok) {
                lastAcceptedStartMs = System.currentTimeMillis()
                return true
            }
        }

        // Coalesce bursts (queue pumps, 250 ms state ticks) while a start is still being delivered.
        val now = System.currentTimeMillis()
        if (action == DownloadForegroundService.ACTION_ENSURE_FOREGROUND &&
            now - lastAcceptedStartMs < RECENT_START_WINDOW_MS
        ) {
            return true
        }

        return try {
            ContextCompat.startForegroundService(appCtx, intent)
            lastAcceptedStartMs = now
            clearActionNeededNotification(appCtx)
            true
        } catch (t: Throwable) {
            // ForegroundServiceStartNotAllowedException (API 31+), SecurityException (FGS type rules on
            // API 34/35 such as dataSync from BOOT_COMPLETED) or IllegalStateException (background limits).
            Log.w(TAG, "Foreground service start blocked for action=$action", t)
            if (postNoticeOnFailure) {
                postActionNeededNotification(appCtx)
            }
            false
        }
    }

    /**
     * Visible fallback: a notification whose "Continue" action starts the service from a user
     * interaction, which Android always exempts from background-start restrictions.
     */
    fun postActionNeededNotification(
        context: Context,
        text: String = "Android paused background downloads. Tap to continue."
    ) {
        val appCtx = context.applicationContext
        runCatching {
            DownloadForegroundService.ensureNotificationChannels(appCtx)
            if (!NotificationManagerCompat.from(appCtx).areNotificationsEnabled()) return
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return

            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val continueIntent = Intent(appCtx, DownloadForegroundService::class.java).apply {
                action = DownloadForegroundService.ACTION_ENSURE_FOREGROUND
            }
            val continuePending = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(appCtx, ACTION_NEEDED_REQUEST_CODE, continueIntent, flags)
            } else {
                PendingIntent.getService(appCtx, ACTION_NEEDED_REQUEST_CODE, continueIntent, flags)
            }
            val openAppIntent = Intent(appCtx, MainActivity::class.java).apply {
                this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                appCtx,
                ACTION_NEEDED_OPEN_REQUEST_CODE,
                openAppIntent,
                flags
            )

            val notification = NotificationCompat.Builder(appCtx, DownloadForegroundService.CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle("Downloads are waiting")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .addAction(android.R.drawable.ic_media_play, "Continue", continuePending)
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
