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
import android.graphics.Typeface
import android.widget.RemoteViews
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.model.CalendarDayStatus
import ua.softstep.tracker.model.DayNamesUa
import ua.softstep.tracker.notification.ReminderScheduler
import ua.softstep.tracker.ui.I18n
import ua.softstep.tracker.ui.LocaleManager
import ua.softstep.tracker.ui.MainActivity
import ua.softstep.tracker.ui.ThemeColors
import ua.softstep.tracker.ui.ThemeManager
import java.time.LocalDate

class WeekWidgetProvider : AppWidgetProvider() {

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
        if (intent.action == TodayWidgetProvider.ACTION_FORCE_UPDATE ||
            intent.action == Intent.ACTION_DATE_CHANGED ||
            intent.action == Intent.ACTION_TIME_CHANGED ||
            intent.action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            requestUpdate(context)
        }
    }

    companion object {
        fun requestUpdate(context: Context) {
            val appCtx = context.applicationContext
            val manager = AppWidgetManager.getInstance(appCtx)
            val component = ComponentName(appCtx, WeekWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return

            for (id in ids) {
                updateSingleWidget(appCtx, manager, id)
            }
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
            val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
            val sunday = monday.plusDays(6)
            val colors = ThemeManager.resolve(context)

            val days = (0..6).map { monday.plusDays(it.toLong()) }
            val statuses = days.map { d -> repo.getCalendarStatus(d, today) }
            val pauseReasons = days.map { d -> repo.getDayPauseReason(d) }

            val plannedWeekDays = statuses.count {
                it == CalendarDayStatus.COMPLETED_ALL ||
                    it == CalendarDayStatus.PARTIAL_OR_EASY ||
                    it == CalendarDayStatus.MISSED ||
                    it == CalendarDayStatus.FUTURE_PLANNED
            }
            val doneWeekDays = statuses.count {
                it == CalendarDayStatus.COMPLETED_ALL || it == CalendarDayStatus.PARTIAL_OR_EASY
            }

            val views = RemoteViews(context.packageName, R.layout.widget_week)
            val widgetBgRes = when {
                !colors.isDark -> R.drawable.bg_widget_light
                colors.isAmoled -> R.drawable.bg_widget_amoled
                else -> R.drawable.bg_widget
            }
            views.setInt(R.id.widget_week_root, "setBackgroundResource", widgetBgRes)

            val startMonth = DayNamesUa.monthNamesGenitive[monday.monthValue]?.take(4) ?: ""
            val endMonth = DayNamesUa.monthNamesGenitive[sunday.monthValue]?.take(4) ?: ""
            val weekWord = I18n.tr("Тиждень", "Week", "Tydzień", "Woche", "Semana", "Semana")
            val rangeLabel = if (monday.monthValue == sunday.monthValue) {
                "$weekWord · ${monday.dayOfMonth}–${sunday.dayOfMonth} $endMonth."
            } else {
                "$weekWord · ${monday.dayOfMonth} $startMonth.–${sunday.dayOfMonth} $endMonth."
            }
            views.setTextViewText(R.id.widget_week_title, rangeLabel)
            views.setTextColor(R.id.widget_week_title, colors.textPrimary)

            val todaySummary = repo.getTodaySummary(today)
            val summaryText = when {
                todaySummary.isPausedToday -> I18n.tr("⏸ Пауза", "⏸ Paused", "⏸ Pauza", "⏸ Pause", "⏸ Pausa", "⏸ Pausa")
                todaySummary.isDeloadActive -> I18n.tr(
                    "Deload · $doneWeekDays з $plannedWeekDays",
                    "Deload · $doneWeekDays of $plannedWeekDays",
                    "Deload · $doneWeekDays z $plannedWeekDays",
                    "Deload · $doneWeekDays von $plannedWeekDays",
                    "Deload · $doneWeekDays de $plannedWeekDays",
                    "Deload · $doneWeekDays de $plannedWeekDays"
                )
                plannedWeekDays == 0 -> I18n.tr(
                    "Тиждень відпочинку", "Rest week", "Tydzień odpoczynku", "Ruhewoche", "Semana de descanso", "Semana de descanso"
                )
                else -> I18n.tr(
                    "Виконано: $doneWeekDays з $plannedWeekDays",
                    "Done: $doneWeekDays of $plannedWeekDays",
                    "Wykonano: $doneWeekDays z $plannedWeekDays",
                    "Erledigt: $doneWeekDays von $plannedWeekDays",
                    "Hecho: $doneWeekDays de $plannedWeekDays",
                    "Feito: $doneWeekDays de $plannedWeekDays"
                )
            }
            views.setTextViewText(R.id.widget_week_summary, summaryText)
            views.setTextColor(
                R.id.widget_week_summary,
                if (todaySummary.isPausedToday || todaySummary.isDeloadActive) colors.easyAccent else colors.accent
            )

            val bmp = renderWeekStripBitmap(context, days, statuses, pauseReasons, today, colors)
            views.setImageViewBitmap(R.id.widget_week_strip, bmp)

            val openCalendarIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_TAB, MainActivity.TAB_CALENDAR)
            }
            val pi = PendingIntent.getActivity(
                context,
                appWidgetId + 30000,
                openCalendarIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_week_root, pi)
            views.setOnClickPendingIntent(R.id.widget_week_strip, pi)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun renderWeekStripBitmap(
            context: Context,
            days: List<LocalDate>,
            statuses: List<CalendarDayStatus>,
            pauseReasons: List<String?>,
            today: LocalDate,
            c: ThemeColors
        ): Bitmap {
            val scale = context.resources.displayMetrics.density.coerceIn(2f, 3f)
            val w = (336 * scale).toInt()
            val h = (64 * scale).toInt()
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            val colW = w / 7f
            val boxW = colW - 6f * scale
            val boxTop = 18f * scale
            val boxBottom = h - 3f * scale
            val corner = 10f * scale

            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
            val dayLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = 10.5f * scale
            }
            val dateNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = 9.5f * scale
            }
            val symbolPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = 14f * scale
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            for (i in 0 until 7) {
                val date = days[i]
                val status = statuses[i]
                val isPaused = pauseReasons[i] != null && status == CalendarDayStatus.REST
                val isToday = date == today
                val cx = colW * i + colW / 2f

                // Top weekday label (Пн..Нд)
                dayLabelPaint.color = if (isToday) c.accent else c.textSecondary
                dayLabelPaint.typeface = if (isToday) {
                    Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                } else {
                    Typeface.DEFAULT
                }
                val dowLabel = DayNamesUa.shortNames[date.dayOfWeek.value] ?: ""
                canvas.drawText(dowLabel, cx, 12f * scale, dayLabelPaint)

                // Colored day status pill
                val rect = RectF(cx - boxW / 2f, boxTop, cx + boxW / 2f, boxBottom)
                val (fill, symbolColor, borderColor, symbol) = when {
                    isPaused -> Quad(c.easySoft, c.easyAccent, c.easyBorder, "⏸")
                    status == CalendarDayStatus.COMPLETED_ALL -> Quad(c.accent, c.onAccent, c.accent, "✓")
                    status == CalendarDayStatus.PARTIAL_OR_EASY -> Quad(c.easySoft, c.easyAccent, c.easyBorder, "◐")
                    status == CalendarDayStatus.MISSED -> Quad(c.missedSoft, c.missedAccent, c.missedSoft, "×")
                    status == CalendarDayStatus.FUTURE_PLANNED -> Quad(c.surfaceSubtle, c.textPrimary, c.border, "○")
                    else -> Quad(c.restBg, c.restText, c.restBg, "·")
                }

                fillPaint.color = fill
                canvas.drawRoundRect(rect, corner, corner, fillPaint)

                strokePaint.color = if (isToday) c.accent else borderColor
                strokePaint.strokeWidth = if (isToday) 2f * scale else 1f * scale
                canvas.drawRoundRect(rect, corner, corner, strokePaint)

                // Status symbol in upper-middle of box
                symbolPaint.color = symbolColor
                canvas.drawText(symbol, cx, boxTop + 21f * scale, symbolPaint)

                // Day number at bottom of box
                dateNumPaint.color = if (status == CalendarDayStatus.COMPLETED_ALL) c.onAccent else c.textMuted
                dateNumPaint.typeface = if (isToday) {
                    Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                } else {
                    Typeface.DEFAULT
                }
                canvas.drawText(date.dayOfMonth.toString(), cx, boxBottom - 6f * scale, dateNumPaint)
            }

            return bmp
        }

        private data class Quad(
            val fill: Int,
            val symbolColor: Int,
            val borderColor: Int,
            val symbol: String
        )
    }
}
