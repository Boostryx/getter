package com.getter.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.getter.service.SchedulerReceiver
import com.getter.torrent.rescheduleTorrentAlarms
import java.util.Calendar
import java.util.Locale

object DownloadScheduler {

    private const val REQUEST_CODE_START = 4401
    private const val REQUEST_CODE_STOP = 4402
    private const val REQUEST_CODE_FREE_NIGHT_START = 4403
    private const val REQUEST_CODE_FREE_NIGHT_STOP = 4404
    private const val REQUEST_CODE_RECOVERY_CHECK = 4405

    fun formatMinuteOfDay(minuteOfDay: Int): String {
        val clamped = minuteOfDay.coerceIn(0, 1439)
        val hour24 = clamped / 60
        val minute = clamped % 60
        val isPm = hour24 >= 12
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        val amPm = if (isPm) "PM" else "AM"
        return String.format(Locale.US, "%02d:%02d %s", hour12, minute, amPm)
    }

    fun currentMinuteOfDay(nowCal: Calendar = Calendar.getInstance()): Int {
        return nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)
    }

    fun isWithinScheduleWindow(
        startMinute: Int,
        endMinute: Int,
        nowCal: Calendar = Calendar.getInstance()
    ): Boolean {
        if (startMinute == endMinute) return true
        val nowMin = currentMinuteOfDay(nowCal)
        return if (startMinute < endMinute) {
            nowMin in startMinute until endMinute
        } else {
            nowMin >= startMinute || nowMin < endMinute
        }
    }

    fun computeNextTriggerEpochMillis(
        minuteOfDay: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val clamped = minuteOfDay.coerceIn(0, 1439)
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, clamped / 60)
            set(Calendar.MINUTE, clamped % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }

    fun describeScheduleStatus(): String? {
        if (UserPreferencesManager.schedulerEnabled.value) {
            val startMin = UserPreferencesManager.schedulerStartMinute.value
            val endMin = UserPreferencesManager.schedulerEndMinute.value
            val startStr = formatMinuteOfDay(startMin)
            val endStr = formatMinuteOfDay(endMin)
            return if (isWithinScheduleWindow(startMin, endMin)) {
                tr("Night schedule active · pauses at {0}", endStr)
            } else {
                tr("Night schedule: starts at {0} · pauses at {1}", startStr, endStr)
            }
        }
        if (UserPreferencesManager.freeNightDataEnabled.value) {
            val startMin = UserPreferencesManager.freeNightStartMinute.value
            val endMin = UserPreferencesManager.freeNightEndMinute.value
            val endStr = formatMinuteOfDay(endMin)
            if (isWithinScheduleWindow(startMin, endMin)) {
                return tr("Free Night Data active · until {0}", endStr)
            }
        }
        return null
    }

    fun formatScheduledEpoch(epochMs: Long): String {
        if (epochMs <= 0L) return tr("Unscheduled")
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { timeInMillis = epochMs }
        val hour24 = target.get(Calendar.HOUR_OF_DAY)
        val minute = target.get(Calendar.MINUTE)
        val isPm = hour24 >= 12
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        val amPm = if (isPm) "PM" else "AM"
        val timeStr = String.format(Locale.US, "%02d:%02d %s", hour12, minute, amPm)

        val tomorrow = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        val isToday = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
        val isTomorrow = tomorrow.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            tomorrow.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)

        return when {
            isToday -> tr("Today at {0}", timeStr)
            isTomorrow -> tr("Tomorrow at {0}", timeStr)
            else -> {
                val locale = Locale.forLanguageTag(I18n.activeLanguage.tag)
                val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "MMMd")
                "${java.text.SimpleDateFormat(pattern, locale).format(target.time)}, $timeStr"
            }
        }
    }

    fun scheduleTaskAlarm(context: Context, taskId: String, triggerEpochMs: Long) {
        if (triggerEpochMs <= System.currentTimeMillis()) return
        val appCtx = context.applicationContext
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildTaskAlarmPendingIntent(appCtx, taskId)
        scheduleAlarmSafe(alarmManager, triggerEpochMs, pi)
    }

    fun cancelTaskAlarm(context: Context, taskId: String) {
        val appCtx = context.applicationContext
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildTaskAlarmPendingIntent(appCtx, taskId)
        alarmManager.cancel(pi)
    }

    private fun buildTaskAlarmPendingIntent(context: Context, taskId: String): PendingIntent {
        val intent = Intent(context, SchedulerReceiver::class.java).apply {
            action = SchedulerReceiver.ACTION_TASK_SCHEDULED_START
            data = Uri.parse("getter://scheduled_task/${Uri.encode(taskId)}")
            putExtra(SchedulerReceiver.EXTRA_TASK_ID, taskId)
        }
        val requestCode = 50000 + (taskId.hashCode() and 0x7FFF)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    suspend fun rescheduleAllTaskAlarmsAsync(context: Context) {
        // Reads the task list, so wait for it; right after boot it is still empty when init finishes.
        DownloadManagerCore.awaitTaskListLoaded()
        rescheduleAllTaskAlarms(context)
    }

    fun rescheduleAllTaskAlarms(context: Context) {
        val now = System.currentTimeMillis()
        val scheduledTasks = DownloadManagerCore.activeDownloads.value.filter {
            val start = it.scheduledStartTime
            start != null && start > now && it.status != DownloadStatus.COMPLETED
        }
        scheduledTasks.forEach { task ->
            task.scheduledStartTime?.let { epoch ->
                scheduleTaskAlarm(context, task.id, epoch)
            }
        }
        runCatching { com.getter.torrent.TorrentEngineManager.rescheduleTorrentAlarms(context) }
    }

    fun syncScheduleAlarms(context: Context) {
        val appCtx = context.applicationContext
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        val startPi = buildAlarmPendingIntent(
            context = appCtx,
            action = SchedulerReceiver.ACTION_SCHEDULE_START,
            requestCode = REQUEST_CODE_START
        )
        val stopPi = buildAlarmPendingIntent(
            context = appCtx,
            action = SchedulerReceiver.ACTION_SCHEDULE_STOP,
            requestCode = REQUEST_CODE_STOP
        )
        val freeNightStartPi = buildAlarmPendingIntent(
            context = appCtx,
            action = SchedulerReceiver.ACTION_FREE_NIGHT_START,
            requestCode = REQUEST_CODE_FREE_NIGHT_START
        )
        val freeNightStopPi = buildAlarmPendingIntent(
            context = appCtx,
            action = SchedulerReceiver.ACTION_FREE_NIGHT_STOP,
            requestCode = REQUEST_CODE_FREE_NIGHT_STOP
        )

        alarmManager.cancel(startPi)
        alarmManager.cancel(stopPi)
        alarmManager.cancel(freeNightStartPi)
        alarmManager.cancel(freeNightStopPi)

        val now = System.currentTimeMillis()
        if (UserPreferencesManager.schedulerEnabled.value) {
            val startTrigger = computeNextTriggerEpochMillis(
                UserPreferencesManager.schedulerStartMinute.value,
                now
            )
            val stopTrigger = computeNextTriggerEpochMillis(
                UserPreferencesManager.schedulerEndMinute.value,
                now
            )
            scheduleAlarmSafe(alarmManager, startTrigger, startPi)
            scheduleAlarmSafe(alarmManager, stopTrigger, stopPi)
        }

        if (UserPreferencesManager.freeNightDataEnabled.value) {
            val freeStartTrigger = computeNextTriggerEpochMillis(
                UserPreferencesManager.freeNightStartMinute.value,
                now
            )
            val freeStopTrigger = computeNextTriggerEpochMillis(
                UserPreferencesManager.freeNightEndMinute.value,
                now
            )
            scheduleAlarmSafe(alarmManager, freeStartTrigger, freeNightStartPi)
            scheduleAlarmSafe(alarmManager, freeStopTrigger, freeNightStopPi)
        }
    }

    /**
     * One-shot check that brings transfers back if the process dies while they run (OEM task killers, low
     * memory, reboot, app update). It only exists while something is transferring, so it costs nothing when
     * Getter is idle. An exact alarm also lets the receiver start the download service from the background.
     */
    fun scheduleRecoveryCheck(context: Context, delayMs: Long) {
        val appCtx = context.applicationContext
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildAlarmPendingIntent(
            context = appCtx,
            action = SchedulerReceiver.ACTION_RECOVERY_CHECK,
            requestCode = REQUEST_CODE_RECOVERY_CHECK
        )
        scheduleAlarmSafe(alarmManager, System.currentTimeMillis() + delayMs.coerceAtLeast(5_000L), pi)
    }

    fun cancelRecoveryCheck(context: Context) {
        val appCtx = context.applicationContext
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildAlarmPendingIntent(
            context = appCtx,
            action = SchedulerReceiver.ACTION_RECOVERY_CHECK,
            requestCode = REQUEST_CODE_RECOVERY_CHECK
        )
        runCatching { alarmManager.cancel(pi) }
    }

    private fun scheduleAlarmSafe(
        alarmManager: AlarmManager,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent
    ) {
        val canUseExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)

        if (canUseExact) {
            val exactResult = runCatching {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
            if (exactResult.isSuccess) return
        }

        runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }

    private fun buildAlarmPendingIntent(
        context: Context,
        action: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, SchedulerReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
