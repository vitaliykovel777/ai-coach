package ua.softstep.tracker.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import ua.softstep.tracker.R
import ua.softstep.tracker.model.Exercise
import ua.softstep.tracker.ui.I18n
import ua.softstep.tracker.ui.LocaleManager
import ua.softstep.tracker.ui.MainActivity

object NotificationHelper {
    const val CHANNEL_ID = "softstep_exercise_reminders"
    const val TIMER_CHANNEL_ID = "softstep_timer_alerts"
    private const val CHANNEL_NAME = "Нагадування про вправи"
    private const val CHANNEL_DESC = "Персональні нагадування за розкладом тренувань"
    private const val TIMER_CHANNEL_NAME = "Сигнали таймера та відпочинку"
    private const val TIMER_CHANNEL_DESC = "Короткі сповіщення по завершенню таймера підходу чи відпочинку (зручно для фітнес-браслета)"
    private const val PREFS_NAME = "softstep_notif_prefs"
    private const val KEY_BAND_TIMER_ALERTS = "band_timer_alerts"
    private const val KEY_TIMER_SOUNDS = "timer_sounds_enabled"
    private const val TIMER_ALERT_NOTIF_ID = 9992

    fun isBandTimerAlertsEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_BAND_TIMER_ALERTS, true)

    fun setBandTimerAlertsEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BAND_TIMER_ALERTS, enabled)
            .apply()
    }

    fun isTimerSoundsEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_TIMER_SOUNDS, true)

    fun setTimerSoundsEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_TIMER_SOUNDS, enabled)
            .apply()
    }

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = CHANNEL_DESC
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
        if (manager.getNotificationChannel(TIMER_CHANNEL_ID) == null) {
            val timerChannel = NotificationChannel(
                TIMER_CHANNEL_ID,
                TIMER_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = TIMER_CHANNEL_DESC
                enableVibration(true)
            }
            manager.createNotificationChannel(timerChannel)
        }
    }

    fun showTimerAlertNotification(context: Context, title: String, body: String) {
        if (!isBandTimerAlertsEnabled(context) || !hasNotificationPermission(context)) return
        ensureChannel(context)

        val notification = Notification.Builder(context, TIMER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setTimeoutAfter(15_000L)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(TIMER_ALERT_NOTIF_ID, notification)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showExerciseReminder(context: Context, exercise: Exercise, isOptionalToday: Boolean) {
        if (!hasNotificationPermission(context)) return
        LocaleManager.sync(context)
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_TODAY)
        }
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(
            context,
            exercise.id.hashCode(),
            openIntent,
            piFlags
        )

        val optWord = I18n.tr("опціонально", "optional", "opcjonalnie", "optional", "opcional", "opcional")
        val title = if (isOptionalToday) "${exercise.name} ($optWord)" else exercise.name
        val normText = exercise.formatNormWithWeight()
        val todayPrefix = I18n.tr("Сьогодні", "Today", "Dziś", "Heute", "Hoy", "Hoje")
        val calmTail = I18n.tr(
            "Спокійний темп без поспіху.",
            "Steady pace, no rush.",
            "Spokojne tempo bez pośpiechu.",
            "Ruhiges Tempo ohne Eile.",
            "Ritmo tranquilo sin prisa.",
            "Ritmo tranquilo, sem pressa."
        )
        val body = if (exercise.note.isNotBlank()) {
            "$todayPrefix: $normText · ${exercise.note}"
        } else {
            "$todayPrefix: $normText. $calmTail"
        }

        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(exercise.id.hashCode() and 0x7FFFFFFF, notification)
    }

    fun showTestNotification(context: Context) {
        if (!hasNotificationPermission(context)) return
        LocaleManager.sync(context)
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_TODAY)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            9991,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                I18n.tr(
                    "AI Тренер — перевірка сповіщень",
                    "AI Coach — notification test",
                    "AI Trener — test powiadomień",
                    "AI Trainer — Benachrichtigungstest",
                    "AI Entrenador — prueba de avisos",
                    "AI Treinador — teste de notificações"
                )
            )
            .setContentText(
                I18n.tr(
                    "Нагадування працюють коректно. Гарного й спокійного тренування!",
                    "Reminders are working properly. Have a calm and great workout!",
                    "Przypomnienia działają poprawnie. Udanego i spokojnego treningu!",
                    "Erinnerungen funktionieren einwandfrei. Viel Spaß beim ruhigen Training!",
                    "Los recordatorios funcionan bien. ¡Buen y tranquilo entrenamiento!",
                    "Os lembretes funcionam corretamente. Bom e tranquilo treino!"
                )
            )
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(9991, notification)
    }
}
