package ua.softstep.tracker.widget

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.data.TodayExerciseItem
import java.time.LocalDate

class TodayWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return TodayWidgetFactory(applicationContext)
    }
}

private class TodayWidgetFactory(private val context: Context) : RemoteViewsService.RemoteViewsFactory {
    private var items: List<TodayExerciseItem> = emptyList()

    override fun onCreate() {
        loadItems()
    }

    override fun onDataSetChanged() {
        loadItems()
    }

    private fun loadItems() {
        val repo = AppRepository.getInstance(context)
        repo.reloadFromDisk()
        val summary = repo.getTodaySummary(LocalDate.now())
        items = summary.requiredItems + summary.optionalItems
    }

    override fun onDestroy() {
        items = emptyList()
    }

    override fun getCount(): Int = items.size

    override fun getViewAt(position: Int): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_today_item)
        if (position < 0 || position >= items.size) return rv

        val item = items[position]
        val entry = item.entry
        val isDone = entry.isCompleted

        val statusSymbol = when {
            isDone -> "✓"
            entry.isEasyDay -> "◐"
            entry.isPartial -> "◔"
            item.isOptional -> "◇"
            else -> "○"
        }

        val nameDisplay = if (item.isOptional) "${item.exercise.name} (опц.)" else item.exercise.name
        val normDisplay = when {
            item.exercise.needsCalibration && !isDone -> "Замір макс."
            entry.isCalibration && isDone -> "Макс: ${entry.effectiveTarget} ${item.exercise.type.unitShortUa}"
            else -> item.exercise.formatNorm(entry.effectiveTarget, entry.plannedSets, entry.pyramidEnabled, entry.pyramidDropPercent)
        }

        rv.setTextViewText(R.id.widget_item_status, statusSymbol)
        rv.setTextViewText(R.id.widget_item_name, nameDisplay)
        rv.setTextViewText(R.id.widget_item_norm, normDisplay)

        val colors = ua.softstep.tracker.ui.ThemeManager.resolve(context)
        val statusColor = when {
            isDone && entry.isEasyDay -> colors.easyAccent
            isDone -> colors.accent
            entry.isEasyDay -> colors.easyAccent
            else -> colors.textMuted
        }
        val nameColor = if (isDone) colors.textMuted else colors.textPrimary

        rv.setTextColor(R.id.widget_item_status, statusColor)
        rv.setTextColor(R.id.widget_item_name, nameColor)
        rv.setTextColor(R.id.widget_item_norm, colors.textSecondary)

        rv.setOnClickFillInIntent(R.id.widget_item_root, Intent())
        return rv
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = position.toLong()
    override fun hasStableIds(): Boolean = false
}
