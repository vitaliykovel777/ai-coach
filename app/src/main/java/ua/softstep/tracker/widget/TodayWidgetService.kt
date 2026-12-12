package ua.softstep.tracker.widget

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.data.TodayExerciseItem
import ua.softstep.tracker.ui.I18n
import ua.softstep.tracker.ui.LocaleManager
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
        LocaleManager.sync(context)
        val repo = AppRepository.getInstance(context)
        repo.reloadFromDisk()
        val summary = repo.getTodaySummary(LocalDate.now())
        items = if (summary.isPausedToday || summary.isSkippedToday) {
            emptyList()
        } else {
            summary.requiredItems + summary.optionalItems
        }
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
            entry.isEasyDay || entry.isDeload -> "◐"
            entry.isPartial -> "◔"
            item.isOptional -> "◇"
            else -> "○"
        }

        val optTag = I18n.tr("опц.", "opt.", "opc.", "opt.", "opc.", "opc.")
        val nameDisplay = if (item.isOptional) "${item.exercise.name} ($optTag)" else item.exercise.name
        val effWeight = entry.weightKg ?: item.exercise.weightKg
        val normDisplay = when {
            item.exercise.needsCalibration && !isDone -> I18n.tr("Замір макс.", "Max test", "Test maks.", "Max-Test", "Test máx.", "Teste máx.")
            entry.isCalibration && isDone -> "${I18n.tr("Макс", "Max", "Maks", "Max", "Máx", "Máx")}: ${entry.effectiveTarget} ${item.exercise.type.unitShortUa}"
            else -> item.exercise.formatNormWithWeight(
                entry.effectiveTarget,
                entry.plannedSets,
                entry.pyramidEnabled,
                entry.pyramidDropPercent,
                effWeight
            )
        }

        rv.setTextViewText(R.id.widget_item_status, statusSymbol)
        rv.setTextViewText(R.id.widget_item_name, nameDisplay)
        rv.setTextViewText(R.id.widget_item_norm, normDisplay)

        val colors = ua.softstep.tracker.ui.ThemeManager.resolve(context)
        val statusColor = when {
            isDone && (entry.isEasyDay || entry.isDeload) -> colors.easyAccent
            isDone -> colors.accent
            entry.isEasyDay || entry.isDeload -> colors.easyAccent
            else -> colors.textMuted
        }
        val nameColor = if (isDone) colors.textMuted else colors.textPrimary

        rv.setTextColor(R.id.widget_item_status, statusColor)
        rv.setTextColor(R.id.widget_item_name, nameColor)
        rv.setTextColor(R.id.widget_item_norm, colors.textSecondary)

        val fillIn = Intent().apply {
            putExtra(ua.softstep.tracker.ui.MainActivity.EXTRA_OPEN_EXERCISE_ID, item.exercise.id)
        }
        rv.setOnClickFillInIntent(R.id.widget_item_root, fillIn)
        return rv
    }

    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = position.toLong()
    override fun hasStableIds(): Boolean = false
}
