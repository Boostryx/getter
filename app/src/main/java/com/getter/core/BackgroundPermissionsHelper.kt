package com.getter.core

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

object BackgroundPermissionsHelper {

    /** Android's own answer. Nothing the user taps in Getter can override it. */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return runCatching {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ?: return true
            pm.isIgnoringBatteryOptimizations(context.packageName)
        }.getOrDefault(false)
    }

    /**
     * Opens Android's own "ignore battery optimizations" request, which is what [isIgnoringBatteryOptimizations]
     * reads. Phone-maker screens (vivo background power, Xiaomi Autostart, ...) live in [OemBackgroundSettings].
     */
    @SuppressLint("BatteryLife")
    fun openBatteryOptimizationPrompt(context: Context): Boolean {
        val directRequest = runCatching {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)

        if (directRequest) return true

        val listFallback = runCatching {
            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)

        if (listFallback) return true

        return openAppDetailsSettings(context)
    }

    fun requiresExactAlarmPermission(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return runCatching {
            val am = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                ?: return true
            am.canScheduleExactAlarms()
        }.getOrDefault(true)
    }

    fun openExactAlarmSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val opened = runCatching {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (opened) return true
        }
        return openAppDetailsSettings(context)
    }

    fun areNotificationsEnabled(context: Context): Boolean {
        return runCatching {
            NotificationManagerCompat.from(context.applicationContext).areNotificationsEnabled()
        }.getOrDefault(true)
    }

    /** False only while Data Saver is on and Getter is not on its unrestricted list. */
    fun hasUnrestrictedDataAccess(context: Context): Boolean {
        return runCatching {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            cm.restrictBackgroundStatus != ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
        }.getOrDefault(true)
    }

    fun openUnrestrictedDataPrompt(context: Context): Boolean {
        val direct = runCatching {
            val intent = Intent(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (direct) return true
        return openAppDetailsSettings(context)
    }

    fun openNotificationSettings(context: Context): Boolean {
        val opened = runCatching {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        return if (opened) true else openAppDetailsSettings(context)
    }

    /** Android 10 and older need the storage permission to save into the shared Download folder. */
    fun needsLegacyStoragePermission(): Boolean {
        return Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q
    }

    fun hasLegacyStoragePermission(context: Context): Boolean {
        if (!needsLegacyStoragePermission()) return true
        return context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun openAppDetailsSettings(context: Context): Boolean {
        return runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
