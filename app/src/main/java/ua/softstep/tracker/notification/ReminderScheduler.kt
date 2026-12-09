package ua.softstep.tracker.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.model.Exercise
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

object ReminderScheduler {
    private const val PREFS_NAME = "softstep_scheduler_prefs"
    private const val KEY_ACTIVE_KEYS = "active_alarm_keys"
    const val EXTRA_EXERCISE_ID = "extra_exercise_id"
    const val EXTRA_DAY_OF_WEEK = "extra_day_of_week"
    const val ACTION_EXERCISE_REMINDER = "ua.softstep.tracker.ACTION_EXERCISE_REMINDER"
    const val ACTION_MIDNIGHT_WIDGET_REFRESH = "ua.softstep.tracker.ACTION_MIDNIGHT_WIDGET_REFRESH"
    private const val MIDNIGHT_REQUEST_CODE = 777001

    fun canScheduleExact(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= 31) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun rescheduleAll(context: Context) {
        val appCtx = context.applicationContext
        NotificationHelper.ensureChannel(appCtx)
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // 1. Cancel all previously registered exercise alarms
        val oldKeys = prefs.getStringSet(KEY_ACTIVE_KEYS, emptySet()) ?: emptySet()
        for (key in oldKeys) {
            val parts = key.split("|")
            if (parts.size == 2) {
                val exId = parts[0]
                val dow = parts[1].toIntOrNull() ?: continue
                val pi = buildReminderPendingIntent(appCtx, exId, dow)
                alarmManager.cancel(pi)
            }
        }

        // 2. Schedule alarms for all enabled exercises with reminders enabled
        val newKeys = mutableSetOf<String>()
        val exercises = AppRepository.getInstance(appCtx).getExercises()
        val now = LocalDateTime.now()

        for (ex in exercises) {
            if (!ex.enabled || !ex.reminderEnabled) continue
            val time = parseTime(ex.reminderTime) ?: continue
            // Schedule reminders on main required days
            for (dow in ex.days) {
                if (dow !in 1..7) continue
                scheduleForExerciseDay(appCtx, alarmManager, ex, dow, time, now)
                newKeys.add("${ex.id}|$dow")
            }
        }

        prefs.edit().putStringSet(KEY_ACTIVE_KEYS, newKeys).apply()

        // 3. Schedule midnight widget update
        scheduleMidnightWidgetRefresh(appCtx, alarmManager)
    }

    fun rescheduleSingleExerciseDay(context: Context, exerciseId: String, dow: Int) {
        val appCtx = context.applicationContext
        val ex = AppRepository.getInstance(appCtx).getExerciseById(exerciseId) ?: return
        if (!ex.enabled || !ex.reminderEnabled || !ex.days.contains(dow)) return
        val time = parseTime(ex.reminderTime) ?: return
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // Always schedule for at least 1 minute in the future (next week)
        scheduleForExerciseDay(appCtx, alarmManager, ex, dow, time, LocalDateTime.now().plusMinutes(1))
    }

    fun scheduleMidnightWidgetRefresh(context: Context, alarmManagerOverride: AlarmManager? = null) {
        val appCtx = context.applicationContext
        val alarmManager = alarmManagerOverride
            ?: (appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager)

        val nextMidnight = LocalDate.now().plusDays(1).atTime(0, 1)
        val triggerMillis = nextMidnight.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        val intent = Intent(appCtx, BootAndDateReceiver::class.java).apply {
            action = ACTION_MIDNIGHT_WIDGET_REFRESH
        }
        val pi = PendingIntent.getBroadcast(
            appCtx,
            MIDNIGHT_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        scheduleAlarmSafely(alarmManager, appCtx, triggerMillis, pi)
    }

    private fun scheduleForExerciseDay(
        context: Context,
        alarmManager: AlarmManager,
        exercise: Exercise,
        dayOfWeekIso: Int,
        time: LocalTime,
        referenceNow: LocalDateTime
    ) {
        val targetDow = DayOfWeek.of(dayOfWeekIso)
        var candidateDate = referenceNow.toLocalDate().with(TemporalAdjusters.nextOrSame(targetDow))
        var candidateDateTime = LocalDateTime.of(candidateDate, time)
        if (!candidateDateTime.isAfter(referenceNow)) {
            candidateDate = candidateDate.plusWeeks(1)
            candidateDateTime = LocalDateTime.of(candidateDate, time)
        }
        val triggerMillis = candidateDateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = buildReminderPendingIntent(context, exercise.id, dayOfWeekIso)
        scheduleAlarmSafely(alarmManager, context, triggerMillis, pi)
    }

    private fun scheduleAlarmSafely(
        alarmManager: AlarmManager,
        context: Context,
        triggerAtMillis: Long,
        pendingIntent: PendingIntent
    ) {
        try {
            if (canScheduleExact(context)) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    private fun buildReminderPendingIntent(context: Context, exerciseId: String, dow: Int): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_EXERCISE_REMINDER
            putExtra(EXTRA_EXERCISE_ID, exerciseId)
            putExtra(EXTRA_DAY_OF_WEEK, dow)
        }
        val requestCode = ("$exerciseId|$dow").hashCode() and 0x7FFFFFFF
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun parseTime(hhmm: String): LocalTime? {
        val parts = hhmm.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return LocalTime.of(h, m)
    }
}
