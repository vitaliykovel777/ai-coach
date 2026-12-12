package ua.softstep.tracker.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ua.softstep.tracker.data.AppRepository
import java.time.LocalDate

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderScheduler.ACTION_EXERCISE_REMINDER) return
        val exerciseId = intent.getStringExtra(ReminderScheduler.EXTRA_EXERCISE_ID) ?: return
        val dow = intent.getIntExtra(ReminderScheduler.EXTRA_DAY_OF_WEEK, -1)

        val repo = AppRepository.getInstance(context)
        repo.reloadFromDisk()
        val exercise = repo.getExerciseById(exerciseId)
        if (exercise != null && exercise.enabled && exercise.reminderEnabled) {
            val today = LocalDate.now()
            val alreadyDone = repo.isExerciseCompletedOn(exercise.id, today)
            val muted = repo.isNotificationsMutedOn(today)
            if (!alreadyDone && !muted) {
                val isOpt = exercise.isOptionalOn(today.dayOfWeek.value)
                NotificationHelper.showExerciseReminder(context, exercise, isOpt)
            }
        }

        if (dow in 1..7) {
            ReminderScheduler.rescheduleSingleExerciseDay(context, exerciseId, dow)
        }
    }
}
