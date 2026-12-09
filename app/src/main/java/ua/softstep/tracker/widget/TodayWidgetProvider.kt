package ua.softstep.tracker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.model.DayNamesUa
import ua.softstep.tracker.notification.ReminderScheduler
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
            val progressText = when {
                !hasExercises ->
                    "Додайте першу вправу у додатку"
                summary.totalRequiredCount == 0 && summary.optionalItems.isEmpty() ->
                    "День відпочинку"
                summary.totalRequiredCount == 0 ->
                    "Лише опціональні вправи (${summary.completedOptionalCount}/${summary.optionalItems.size})"
                summary.globalEasyDay ->
                    "Легкий день · ${summary.completedRequiredCount} з ${summary.totalRequiredCount}"
                else ->
                    "Виконано: ${summary.completedRequiredCount} з ${summary.totalRequiredCount}"
            }
            views.setTextViewText(R.id.widget_progress, progressText)
            views.setTextViewText(
                R.id.widget_empty,
                if (!hasExercises) "Графік порожній — натисніть, щоб додати вправи" else "Сьогодні день відпочинку"
            )
            views.setTextColor(R.id.widget_progress, if (summary.globalEasyDay) colors.easyAccent else colors.accent)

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
    }
}
