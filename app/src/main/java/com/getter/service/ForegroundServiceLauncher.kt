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
import com.getter.core.tr

object ForegroundServiceLauncher {

    private const val TAG = "GetterFgsLauncher"
    const val ACTION_NEEDED_NOTIFICATION_ID = 4002
    private const val ACTION_NEEDED_REQUEST_CODE = 310
    private const val ACTION_NEEDED_OPEN_REQUEST_CODE = 311
    private const val RECENT_START_WINDOW_MS = 1_500L

    @Volatile
    private var lastAcceptedStartMs = 0L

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
            Log.w(TAG, "Foreground service start blocked for action=$action", t)
            if (postNoticeOnFailure) {
                postActionNeededNotification(appCtx)
            }
            false
        }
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
