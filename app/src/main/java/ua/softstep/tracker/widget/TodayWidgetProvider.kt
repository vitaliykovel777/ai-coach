package ua.softstep.tracker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.widget.RemoteViews
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.model.DayNamesUa
import ua.softstep.tracker.notification.ReminderScheduler
import ua.softstep.tracker.ui.I18n
import ua.softstep.tracker.ui.LocaleManager
import ua.softstep.tracker.ui.MainActivity
import java.time.LocalDate

class TodayWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
        ReminderScheduler.scheduleMidnightWidgetRefresh(context)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        ReminderScheduler.scheduleMidnightWidgetRefresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_FORCE_UPDATE ||
            intent.action == Intent.ACTION_DATE_CHANGED ||
            intent.action == Intent.ACTION_TIME_CHANGED ||
            intent.action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            requestUpdate(context)
        }
    }

    companion object {
        const val ACTION_FORCE_UPDATE = "ua.softstep.tracker.widget.ACTION_FORCE_UPDATE"

        fun requestUpdate(context: Context) {
            val appCtx = context.applicationContext
            WeekWidgetProvider.requestUpdate(appCtx)
            val manager = AppWidgetManager.getInstance(appCtx)
            val component = ComponentName(appCtx, TodayWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            for (id in ids) {
                updateSingleWidget(appCtx, manager, id)
            }
            manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            LocaleManager.sync(context)
            val repo = AppRepository.getInstance(context)
            repo.reloadFromDisk()
            val today = LocalDate.now()
            val summary = repo.getTodaySummary(today)
            val colors = ua.softstep.tracker.ui.ThemeManager.resolve(context)

            val views = RemoteViews(context.packageName, R.layout.widget_today)
            val widgetBgRes = when {
                !colors.isDark -> R.drawable.bg_widget_light
                colors.isAmoled -> R.drawable.bg_widget_amoled
                else -> R.drawable.bg_widget
            }
            views.setInt(R.id.widget_root, "setBackgroundResource", widgetBgRes)
            views.setTextViewText(R.id.widget_date, DayNamesUa.formatDateFull(today))
            views.setTextColor(R.id.widget_date, colors.textPrimary)
            views.setTextColor(R.id.widget_empty, colors.textSecondary)

            val hasExercises = repo.getExercises().isNotEmpty()
            val pauseUntilLabel = summary.pauseUntilDate?.let {
                try {
                    DayNamesUa.formatDateFull(LocalDate.parse(it))
                } catch (_: Exception) {
                    it
                }
            }
            val progressText = when {
                !hasExercises -> I18n.tr(
                    "Додайте першу вправу у додатку",
                    "Add your first exercise in the app",
                    "Dodaj pierwsze ćwiczenie w aplikacji",
                    "Erste Übung in der App hinzufügen",
                    "Añade tu primer ejercicio en la app",
                    "Adicione seu primeiro exercício no app"
                )
                summary.isPausedToday -> I18n.tr(
                    "Пауза до ${pauseUntilLabel ?: summary.pauseUntilDate}",
                    "Paused until ${pauseUntilLabel ?: summary.pauseUntilDate}",
                    "Pauza do ${pauseUntilLabel ?: summary.pauseUntilDate}",
                    "Pause bis ${pauseUntilLabel ?: summary.pauseUntilDate}",
                    "Pausa hasta ${pauseUntilLabel ?: summary.pauseUntilDate}",
                    "Pausa até ${pauseUntilLabel ?: summary.pauseUntilDate}"
                )
                summary.isSkippedToday -> I18n.tr(
                    "День пропущено (пауза)", "Day skipped (paused)", "Dzień pominięty (pauza)", "Tag übersprungen (Pause)", "Día omitido (pausa)", "Dia pulado (pausa)"
                )
                summary.totalRequiredCount == 0 && summary.optionalItems.isEmpty() -> I18n.tr(
                    "День відпочинку", "Rest day", "Dzień odpoczynku", "Ruhetag", "Día de descanso", "Dia de descanso"
                )
                summary.totalRequiredCount == 0 -> I18n.tr(
                    "Лише опціональні вправи (${summary.completedOptionalCount}/${summary.optionalItems.size})",
                    "Optional only (${summary.completedOptionalCount}/${summary.optionalItems.size})",
                    "Tylko opcjonalne (${summary.completedOptionalCount}/${summary.optionalItems.size})",
                    "Nur optionale (${summary.completedOptionalCount}/${summary.optionalItems.size})",
                    "Solo opcionales (${summary.completedOptionalCount}/${summary.optionalItems.size})",
                    "Apenas opcionais (${summary.completedOptionalCount}/${summary.optionalItems.size})"
                )
                summary.isDeloadActive -> I18n.tr(
                    "Deload · ${summary.completedRequiredCount} з ${summary.totalRequiredCount}",
                    "Deload · ${summary.completedRequiredCount} of ${summary.totalRequiredCount}",
                    "Deload · ${summary.completedRequiredCount} z ${summary.totalRequiredCount}",
                    "Deload · ${summary.completedRequiredCount} von ${summary.totalRequiredCount}",
                    "Deload · ${summary.completedRequiredCount} de ${summary.totalRequiredCount}",
                    "Deload · ${summary.completedRequiredCount} de ${summary.totalRequiredCount}"
                )
                summary.globalEasyDay -> I18n.tr(
                    "Легкий день · ${summary.completedRequiredCount} з ${summary.totalRequiredCount}",
                    "Easy day · ${summary.completedRequiredCount} of ${summary.totalRequiredCount}",
                    "Lekki dzień · ${summary.completedRequiredCount} z ${summary.totalRequiredCount}",
                    "Leichter Tag · ${summary.completedRequiredCount} von ${summary.totalRequiredCount}",
                    "Día suave · ${summary.completedRequiredCount} de ${summary.totalRequiredCount}",
                    "Dia leve · ${summary.completedRequiredCount} de ${summary.totalRequiredCount}"
                )
                else -> I18n.tr(
                    "Виконано: ${summary.completedRequiredCount} з ${summary.totalRequiredCount}",
                    "Done: ${summary.completedRequiredCount} of ${summary.totalRequiredCount}",
                    "Wykonano: ${summary.completedRequiredCount} z ${summary.totalRequiredCount}",
                    "Erledigt: ${summary.completedRequiredCount} von ${summary.totalRequiredCount}",
                    "Hecho: ${summary.completedRequiredCount} de ${summary.totalRequiredCount}",
                    "Feito: ${summary.completedRequiredCount} de ${summary.totalRequiredCount}"
                )
            }
            val emptyText = when {
                !hasExercises -> I18n.tr(
                    "Графік порожній — натисніть, щоб додати вправи",
                    "Schedule is empty — tap to add exercises",
                    "Plan jest pusty — kliknij, aby dodać ćwiczenia",
                    "Plan ist leer — tippen zum Hinzufügen",
                    "Plan vacío — toca para añadir ejercicios",
                    "Agenda vazia — toque para adicionar exercícios"
                )
                summary.isPausedToday -> if (summary.pauseReason.isNotBlank()) {
                    "${I18n.tr("Пауза", "Pause", "Pauza", "Pause", "Pausa", "Pausa")}: ${summary.pauseReason}"
                } else {
                    I18n.tr(
                        "Зараз пауза — відпочивайте без штрафів",
                        "Paused — rest with no penalties",
                        "Trwa pauza — odpocznij bez kar",
                        "Pausiert — erhole dich ohne Strafen",
                        "En pausa — descansa sin penalizaciones",
                        "Em pausa — descanse sem penalidades"
                    )
                }
                summary.isSkippedToday -> if (summary.skipReason.isNotBlank()) {
                    "${I18n.tr("Пропущено", "Skipped", "Pominięto", "Übersprungen", "Omitido", "Pulado")}: ${summary.skipReason}"
                } else {
                    I18n.tr("Сьогодні день на паузі", "Today is paused", "Dzisiaj dzień na pauzie", "Heute pausiert", "Hoy en pausa", "Hoje em pausa")
                }
                else -> I18n.tr("Сьогодні день відпочинку", "Today is a rest day", "Dzisiaj dzień odpoczynku", "Heute ist Ruhetag", "Hoy es día de descanso", "Hoje é dia de descanso")
            }
            views.setTextViewText(R.id.widget_progress, progressText)
            views.setTextViewText(R.id.widget_empty, emptyText)
            val progressTint = if (summary.globalEasyDay || summary.isDeloadActive || summary.isPausedToday || summary.isSkippedToday) {
                colors.easyAccent
            } else {
                colors.accent
            }
            views.setTextColor(R.id.widget_progress, progressTint)

            val ratio = when {
                !hasExercises -> 0f
                summary.isPausedToday || summary.isSkippedToday -> 1f
                summary.totalRequiredCount > 0 ->
                    (summary.completedRequiredCount.toFloat() / summary.totalRequiredCount.toFloat()).coerceIn(0f, 1f)
                summary.optionalItems.isNotEmpty() ->
                    (summary.completedOptionalCount.toFloat() / summary.optionalItems.size.toFloat()).coerceIn(0f, 1f)
                else -> 1f
            }
            views.setImageViewBitmap(
                R.id.widget_progress_bar,
                renderProgressBarBitmap(ratio, colors.progressTrack, progressTint)
            )

            // Open app directly on "Сьогодні" tab when tapping anywhere on widget
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_TODAY)
            }
            val openPendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId + 10000,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_header, openPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_empty, openPendingIntent)

            // Attach ListView RemoteViewsService
            val serviceIntent = Intent(context, TodayWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }
            views.setRemoteAdapter(R.id.widget_list, serviceIntent)
            views.setEmptyView(R.id.widget_list, R.id.widget_empty)

            // Explicit intent template for list item clicks (FLAG_MUTABLE required for fillInIntent on API 31+)
            val itemTemplateIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_TODAY)
            }
            val templatePi = PendingIntent.getActivity(
                context,
                appWidgetId + 20000,
                itemTemplateIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            views.setPendingIntentTemplate(R.id.widget_list, templatePi)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun renderProgressBarBitmap(ratio: Float, trackColor: Int, fillColor: Int): Bitmap {
            val w = 360
            val h = 14
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val r = h / 2f
            paint.color = trackColor
            canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, paint)
            val clamped = ratio.coerceIn(0f, 1f)
            if (clamped > 0f) {
                val fillW = (w * clamped).coerceAtLeast(h.toFloat())
                paint.color = fillColor
                canvas.drawRoundRect(RectF(0f, 0f, fillW, h.toFloat()), r, r, paint)
            }
            return bmp
        }
    }
}
