package ua.softstep.tracker.ui

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.data.ExerciseHistoryPoint
import ua.softstep.tracker.model.DayNamesUa
import ua.softstep.tracker.model.Exercise

class ChartsTabController(
    private val context: Context,
    rootView: View,
    private val repository: AppRepository
) {
    private val tvSectionLabel: TextView = rootView.findViewById(R.id.charts_section_label)
    private val tvTitle: TextView = rootView.findViewById(R.id.charts_title)
    private val monthlyCard: View = rootView.findViewById(R.id.charts_monthly_card)
    private val tvMonthlyTitle: TextView = rootView.findViewById(R.id.charts_monthly_title)
    private val tvMonthlyMetrics: TextView = rootView.findViewById(R.id.charts_monthly_metrics)
    private val chipsContainer: LinearLayout = rootView.findViewById(R.id.charts_exercise_chips)

    private val emptyState: View = rootView.findViewById(R.id.charts_empty_state)
    private val tvEmptyTitle: TextView = rootView.findViewById(R.id.charts_empty_title)
    private val tvEmptyDesc: TextView = rootView.findViewById(R.id.charts_empty_desc)
    private val contentGroup: View = rootView.findViewById(R.id.charts_content_group)

    private val statBoxNorm: View = rootView.findViewById(R.id.stat_box_norm)
    private val statBoxMax: View = rootView.findViewById(R.id.stat_box_max)
    private val statBoxSessions: View = rootView.findViewById(R.id.stat_box_sessions)
    private val tvStatNormLabel: TextView = rootView.findViewById(R.id.stat_norm_label)
    private val tvStatNormVal: TextView = rootView.findViewById(R.id.stat_norm_value)
    private val tvStatMaxLabel: TextView = rootView.findViewById(R.id.stat_max_label)
    private val tvStatMaxVal: TextView = rootView.findViewById(R.id.stat_max_value)
    private val tvStatSessLabel: TextView = rootView.findViewById(R.id.stat_sessions_label)
    private val tvStatSessVal: TextView = rootView.findViewById(R.id.stat_sessions_value)

    private val graphCard: View = rootView.findViewById(R.id.charts_graph_card)
    private val tvSelectedName: TextView = rootView.findViewById(R.id.charts_selected_name)
    private val tvDeltaBadge: TextView = rootView.findViewById(R.id.charts_delta_badge)
    private val btnMetricPerSet: TextView = rootView.findViewById(R.id.btn_metric_per_set)
    private val btnMetricVolume: TextView = rootView.findViewById(R.id.btn_metric_volume)
    private val chartView: ProgressChartView = rootView.findViewById(R.id.progress_chart_view)
    private val legendNormal: TextView = rootView.findViewById(R.id.chart_legend_normal)
    private val legendEasy: TextView = rootView.findViewById(R.id.chart_legend_easy)
    private val legendCal: TextView = rootView.findViewById(R.id.chart_legend_cal)

    private val prCard: View = rootView.findViewById(R.id.charts_pr_card)
    private val tvPrTitle: TextView = rootView.findViewById(R.id.charts_pr_title)
    private val tvPrBody: TextView = rootView.findViewById(R.id.charts_pr_body)

    private val historyCard: View = rootView.findViewById(R.id.charts_history_card)
    private val tvHistoryTitle: TextView = rootView.findViewById(R.id.charts_history_title)
    private val historyList: LinearLayout = rootView.findViewById(R.id.charts_history_list)

    private var selectedExerciseId: String? = null
    private var showTotalVolume: Boolean = false

    init {
        btnMetricPerSet.setOnClickListener {
            if (showTotalVolume) {
                showTotalVolume = false
                render()
            }
        }
        btnMetricVolume.setOnClickListener {
            if (!showTotalVolume) {
                showTotalVolume = true
                render()
            }
        }
    }

    fun render() {
        val c = ThemeManager.resolve(context)
        val exercises = repository.getExercises()

        tvSectionLabel.setTextColor(c.accent)
        tvTitle.setTextColor(c.textPrimary)

        val monthStats = repository.getMonthlyStatsSummary()
        monthlyCard.background = ThemeManager.cardBg(context, c)
        val sumPrefix = I18n.tr("ПІДСУМОК", "SUMMARY", "PODSUMOWANIE", "ÜBERSICHT", "RESUMEN", "RESUMO")
        tvMonthlyTitle.text = "$sumPrefix: ${monthStats.monthLabel.uppercase()}"
        tvMonthlyTitle.setTextColor(c.accent)
        tvMonthlyMetrics.text = if (monthStats.activeDays == 0) {
            I18n.tr(
                "У цьому місяці ще немає завершених тренувань.",
                "No completed workouts this month yet.",
                "Brak ukończonych treningów w tym miesiącu.",
                "Diesen Monat noch keine abgeschlossenen Trainings.",
                "Aún no hay sesiones completadas este mes.",
                "Ainda não há treinos concluídos este mês."
            )
        } else {
            val softSuffix = if (monthStats.easyOrDeloadDays > 0) {
                " · " + I18n.tr("м’яких/Deload", "easy/Deload", "lekkich/Deload", "leicht/Deload", "suaves/Deload", "leves/Deload") + ": ${monthStats.easyOrDeloadDays}"
            } else ""
            I18n.tr(
                "Активних днів: ${monthStats.activeDays} · Виконано вправ: ${monthStats.completedExercises} · Підходів: ${monthStats.totalSets}$softSuffix",
                "Active days: ${monthStats.activeDays} · Exercises done: ${monthStats.completedExercises} · Sets: ${monthStats.totalSets}$softSuffix",
                "Aktywne dni: ${monthStats.activeDays} · Ćwiczenia: ${monthStats.completedExercises} · Serie: ${monthStats.totalSets}$softSuffix",
                "Aktive Tage: ${monthStats.activeDays} · Übungen: ${monthStats.completedExercises} · Sätze: ${monthStats.totalSets}$softSuffix",
                "Días activos: ${monthStats.activeDays} · Ejercicios: ${monthStats.completedExercises} · Series: ${monthStats.totalSets}$softSuffix",
                "Dias ativos: ${monthStats.activeDays} · Exercícios: ${monthStats.completedExercises} · Séries: ${monthStats.totalSets}$softSuffix"
            )
        }
        tvMonthlyMetrics.setTextColor(if (monthStats.activeDays == 0) c.textSecondary else c.textPrimary)

        if (exercises.isEmpty()) {
            chipsContainer.removeAllViews()
            emptyState.visibility = View.VISIBLE
            contentGroup.visibility = View.GONE
            emptyState.background = ThemeManager.cardBg(context, c)
            tvEmptyTitle.setTextColor(c.textPrimary)
            tvEmptyDesc.setTextColor(c.textSecondary)
            return
        }

        emptyState.visibility = View.GONE
        contentGroup.visibility = View.VISIBLE

        val selected = exercises.firstOrNull { it.id == selectedExerciseId } ?: exercises.first()
        selectedExerciseId = selected.id

        renderExerciseChips(exercises, selected, c)
        renderSelectedExercise(selected, c)
    }

    private fun renderExerciseChips(exercises: List<Exercise>, selected: Exercise, c: ThemeColors) {
        chipsContainer.removeAllViews()
        val gap = UiHelpers.dp(context, 8)
        val hPad = UiHelpers.dp(context, 14)
        val vPad = UiHelpers.dp(context, 9)
        val radius = UiHelpers.dp(context, 12).toFloat()

        exercises.forEachIndexed { idx, ex ->
            val active = ex.id == selected.id
            val chip = TextView(context).apply {
                text = ex.name
                textSize = 13f
                setTypeface(typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
                setPadding(hPad, vPad, hPad, vPad)
                setTextColor(if (active) c.onAccent else c.textPrimary)
                background = if (active) {
                    UiHelpers.roundedBg(c.accent, radius)
                } else {
                    UiHelpers.roundedBg(c.surface, radius, c.border, UiHelpers.dp(context, 1))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) marginStart = gap
                }
                setOnClickListener {
                    selectedExerciseId = ex.id
                    render()
                }
            }
            chipsContainer.addView(chip)
        }
    }

    private fun renderSelectedExercise(ex: Exercise, c: ThemeColors) {
        val history = repository.getExerciseHistory(ex.id)

        // Stat boxes
        for (box in listOf(statBoxNorm, statBoxMax, statBoxSessions, graphCard, historyCard)) {
            box.background = ThemeManager.cardBg(context, c)
        }
        tvStatNormLabel.setTextColor(c.textSecondary)
        tvStatMaxLabel.setTextColor(c.textSecondary)
        tvStatSessLabel.setTextColor(c.textSecondary)

        tvStatNormVal.text = if (ex.needsCalibration) I18n.tr("Замір", "Test", "Test", "Test", "Test", "Teste") else ex.formatNormWithWeight()
        tvStatNormVal.setTextColor(c.accent)

        tvStatMaxVal.text = if (ex.needsCalibration) "—" else "${ex.comfortableMax} ${ex.type.unitShortUa}"
        tvStatMaxVal.setTextColor(c.textPrimary)

        tvStatSessVal.text = history.size.toString()
        tvStatSessVal.setTextColor(c.textPrimary)

        tvSelectedName.text = ex.name
        tvSelectedName.setTextColor(c.textPrimary)

        // Delta badge from first non-calibration workout to latest
        val workingPoints = history.filterNot { it.isCalibration }
        val deltaPoints = if (workingPoints.size >= 2) workingPoints else history
        if (deltaPoints.size >= 2) {
            val firstVal = if (showTotalVolume) deltaPoints.first().totalVolume else deltaPoints.first().targetPerSet
            val lastVal = if (showTotalVolume) deltaPoints.last().totalVolume else deltaPoints.last().targetPerSet
            val diff = lastVal - firstVal
            val sign = if (diff > 0) "+" else ""
            tvDeltaBadge.visibility = View.VISIBLE
            tvDeltaBadge.text = "$sign$diff ${ex.type.unitShortUa}"
            tvDeltaBadge.setTextColor(if (diff >= 0) c.accent else c.easyAccent)
            tvDeltaBadge.background = UiHelpers.roundedBg(
                if (diff >= 0) c.accentSoft else c.easySoft,
                UiHelpers.dp(context, 8).toFloat()
            )
        } else {
            tvDeltaBadge.visibility = View.GONE
        }

        // Metric mode toggle buttons
        val radius = UiHelpers.dp(context, 10).toFloat()
        if (!showTotalVolume) {
            btnMetricPerSet.background = UiHelpers.roundedBg(c.accent, radius)
            btnMetricPerSet.setTextColor(c.onAccent)
            btnMetricVolume.background = UiHelpers.roundedBg(c.surfaceSubtle, radius, c.border, UiHelpers.dp(context, 1))
            btnMetricVolume.setTextColor(c.textSecondary)
        } else {
            btnMetricPerSet.background = UiHelpers.roundedBg(c.surfaceSubtle, radius, c.border, UiHelpers.dp(context, 1))
            btnMetricPerSet.setTextColor(c.textSecondary)
            btnMetricVolume.background = UiHelpers.roundedBg(c.accent, radius)
            btnMetricVolume.setTextColor(c.onAccent)
        }

        chartView.setData(history, showTotalVolume, ex.type.unitShortUa, c)

        legendNormal.setTextColor(c.accent)
        legendEasy.setTextColor(c.easyAccent)
        legendCal.setTextColor(c.optionalText)

        // Personal Records (PR) card
        val pr = repository.getExerciseRecords(ex.id)
        if (pr.bestTarget > 0) {
            prCard.visibility = View.VISIBLE
            prCard.background = ThemeManager.cardDoneBg(context, c)
            tvPrTitle.setTextColor(c.accent)
            val lines = mutableListOf<String>()
            val bestTargetDateStr = pr.bestTargetDate?.let { " (${it.dayOfMonth} ${DayNamesUa.monthNamesGenitive[it.monthValue] ?: ""})" } ?: ""
            val bestVolDateStr = pr.bestVolumeDate?.let { " (${it.dayOfMonth} ${DayNamesUa.monthNamesGenitive[it.monthValue] ?: ""})" } ?: ""
            lines.add("• " + I18n.tr("Найкращий підхід", "Best single set", "Najlepsza seria", "Bester Satz", "Mejor serie", "Melhor série") + ": ${pr.bestTarget} ${ex.type.unitShortUa}$bestTargetDateStr")
            lines.add("• " + I18n.tr("Найбільший об’єм", "Best volume", "Największa objętość", "Bestes Volumen", "Mayor volumen", "Maior volume") + ": ${pr.bestVolume} ${ex.type.unitShortUa}$bestVolDateStr")
            if (pr.maxWeightKg != null && pr.maxWeightKg > 0.0) {
                val wtDateStr = pr.maxWeightDate?.let { " (${it.dayOfMonth} ${DayNamesUa.monthNamesGenitive[it.monthValue] ?: ""})" } ?: ""
                val kgUnit = I18n.tr("кг", "kg", "kg", "kg", "kg", "kg")
                lines.add("• " + I18n.tr("Макс. додаткова вага", "Max added weight", "Maks. ciężar", "Max. Zusatzgewicht", "Peso máx.", "Carga máx.") + ": ${Exercise.formatWeightKg(pr.maxWeightKg)} $kgUnit$wtDateStr")
            }
            tvPrBody.text = lines.joinToString("\n")
            tvPrBody.setTextColor(c.textPrimary)
        } else {
            prCard.visibility = View.GONE
        }

        // Recent history rows (newest first)
        tvHistoryTitle.setTextColor(c.textPrimary)
        historyList.removeAllViews()

        if (history.isEmpty()) {
            historyList.addView(TextView(context).apply {
                text = I18n.tr(
                    "Ще немає виконаних тренувань по цій вправі.",
                    "No completed sessions for this exercise yet.",
                    "Brak ukończonych treningów dla tego ćwiczenia.",
                    "Noch keine abgeschlossenen Einheiten für diese Übung.",
                    "Aún no hay sesiones completadas para este ejercicio.",
                    "Ainda não há sessões concluídas para este exercício."
                )
                textSize = 13f
                setTextColor(c.textSecondary)
                setPadding(0, UiHelpers.dp(context, 4), 0, UiHelpers.dp(context, 4))
            })
            return
        }

        for (pt in history.reversed().take(15)) {
            historyList.addView(buildHistoryRow(ex, pt, c))
        }
    }

    private fun buildHistoryRow(ex: Exercise, pt: ExerciseHistoryPoint, c: ThemeColors): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiHelpers.dp(context, 8), 0, UiHelpers.dp(context, 8))
        }

        val left = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        left.addView(TextView(context).apply {
            text = DayNamesUa.formatDateFull(pt.date)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(c.textPrimary)
        })

        val kgUnit = I18n.tr("кг", "kg", "kg", "kg", "kg", "kg")
        val wtSuffix = pt.weightKg?.takeIf { it > 0.0 }?.let { " · ${Exercise.formatWeightKg(it)} $kgUnit" } ?: ""
        val setsWord = I18n.tr("підх.", "sets", "ser.", "Sätze", "ser.", "sér.")
        val totalWord = I18n.tr("разом", "total", "razem", "gesamt", "total", "total")
        val calPrefix = I18n.tr("Замір максимуму", "Max test", "Test maks.", "Max-Test", "Test máx.", "Teste máx.")
        val sub = if (pt.isCalibration) {
            "$calPrefix: ${pt.targetPerSet} ${ex.type.unitShortUa}$wtSuffix"
        } else {
            "${pt.completedSets}/${pt.plannedSets} $setsWord × ${pt.targetPerSet} ${ex.type.unitShortUa}$wtSuffix  ($totalWord ${pt.totalVolume})"
        }
        left.addView(TextView(context).apply {
            text = sub
            textSize = 12f
            setTextColor(c.textSecondary)
        })
        if (pt.userNote.isNotBlank()) {
            left.addView(TextView(context).apply {
                text = "📝 ${pt.userNote}"
                textSize = 11.5f
                setTextColor(c.textMuted)
                setPadding(0, UiHelpers.dp(context, 2), 0, 0)
            })
        }
        row.addView(left)

        val (badge, badgeColor) = when {
            pt.isCalibration -> I18n.tr("Замір", "Test", "Test", "Test", "Test", "Teste") to c.optionalText
            pt.isDeload -> "Deload" to c.easyAccent
            pt.isEasyDay -> I18n.tr("Легкий", "Easy", "Lekki", "Leicht", "Suave", "Leve") to c.easyAccent
            pt.completedSets >= pt.plannedSets -> I18n.tr("Виконано", "Done", "Gotowe", "Erledigt", "Hecho", "Feito") to c.accent
            else -> I18n.tr("Частково", "Partial", "Częściowo", "Teilweise", "Parcial", "Parcial") to c.easyAccent
        }
        row.addView(TextView(context).apply {
            text = badge
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(badgeColor)
        })

        return row
    }
}
