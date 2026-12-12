package ua.softstep.tracker.ui

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.model.CalendarDayDetailItem
import ua.softstep.tracker.model.CalendarDayStatus
import ua.softstep.tracker.model.DayNamesUa
import java.time.LocalDate
import java.time.YearMonth

class CalendarTabController(
    private val context: Context,
    rootView: View,
    private val repository: AppRepository
) {
    private val tvSectionLabel: TextView = rootView.findViewById(R.id.calendar_section_label)
    private val btnPrevMonth: TextView = rootView.findViewById(R.id.btn_prev_month)
    private val btnNextMonth: TextView = rootView.findViewById(R.id.btn_next_month)
    private val tvMonthTitle: TextView = rootView.findViewById(R.id.calendar_month_title)
    private val calendarCard: View = rootView.findViewById(R.id.calendar_card)
    private val weekdaysRow: LinearLayout = rootView.findViewById(R.id.calendar_weekdays_row)
    private val gridContainer: LinearLayout = rootView.findViewById(R.id.calendar_grid_container)
    private val legendDone: TextView = rootView.findViewById(R.id.legend_done)
    private val legendEasy: TextView = rootView.findViewById(R.id.legend_easy)
    private val legendMissed: TextView = rootView.findViewById(R.id.legend_missed)
    private val legendRest: TextView = rootView.findViewById(R.id.legend_rest)
    private val detailCard: View = rootView.findViewById(R.id.calendar_detail_card)
    private val tvDetailDate: TextView = rootView.findViewById(R.id.calendar_detail_date)
    private val tvDetailBadge: TextView = rootView.findViewById(R.id.calendar_detail_badge)
    private val detailList: LinearLayout = rootView.findViewById(R.id.calendar_detail_list)

    private var displayedMonth: YearMonth = YearMonth.now()
    private var selectedDate: LocalDate = LocalDate.now()

    init {
        btnPrevMonth.setOnClickListener {
            displayedMonth = displayedMonth.minusMonths(1)
            render()
        }
        btnNextMonth.setOnClickListener {
            displayedMonth = displayedMonth.plusMonths(1)
            render()
        }
    }

    private fun buildWeekdaysHeader(c: ThemeColors) {
        weekdaysRow.removeAllViews()
        for (d in 1..7) {
            weekdaysRow.addView(TextView(context).apply {
                text = DayNamesUa.shortNames[d] ?: ""
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(c.textMuted)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
    }

    fun render() {
        val c = ThemeManager.resolve(context)

        tvSectionLabel.setTextColor(c.accent)
        tvMonthTitle.setTextColor(c.textPrimary)
        btnPrevMonth.background = ThemeManager.pillOutlineBg(context, c)
        btnPrevMonth.setTextColor(c.textPrimary)
        btnNextMonth.background = ThemeManager.pillOutlineBg(context, c)
        btnNextMonth.setTextColor(c.textPrimary)
        calendarCard.background = ThemeManager.cardBg(context, c)
        detailCard.background = ThemeManager.cardBg(context, c)
        tvDetailDate.setTextColor(c.textPrimary)

        legendDone.setTextColor(c.accent)
        legendEasy.setTextColor(c.easyAccent)
        legendMissed.setTextColor(c.missedAccent)
        legendRest.setTextColor(c.restText)

        buildWeekdaysHeader(c)

        val monthName = DayNamesUa.monthNamesNominative[displayedMonth.monthValue] ?: ""
        tvMonthTitle.text = "$monthName ${displayedMonth.year}"

        renderMonthGrid(c)
        renderSelectedDateDetails(c)
    }

    private fun renderMonthGrid(c: ThemeColors) {
        gridContainer.removeAllViews()
        val today = LocalDate.now()
        val firstOfMonth = displayedMonth.atDay(1)
        val leadingBlanks = firstOfMonth.dayOfWeek.value - 1
        val daysInMonth = displayedMonth.lengthOfMonth()
        val totalCells = ((leadingBlanks + daysInMonth + 6) / 7) * 7

        val cellHeight = UiHelpers.dp(context, 42)
        val margin = UiHelpers.dp(context, 3)
        val radius = UiHelpers.dp(context, 10).toFloat()

        var row: LinearLayout? = null
        for (cellIdx in 0 until totalCells) {
            if (cellIdx % 7 == 0) {
                row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                gridContainer.addView(row)
            }

            val dayNum = cellIdx - leadingBlanks + 1
            if (dayNum !in 1..daysInMonth) {
                row?.addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, cellHeight, 1f).apply {
                        setMargins(margin, margin, margin, margin)
                    }
                })
                continue
            }

            val date = displayedMonth.atDay(dayNum)
            val status = repository.getCalendarStatus(date, today)
            val isSelected = date == selectedDate
            val isToday = date == today

            val (fill, textColor, strokeColor) = when (status) {
                CalendarDayStatus.COMPLETED_ALL -> Triple(c.accent, c.onAccent, c.accent)
                CalendarDayStatus.PARTIAL_OR_EASY -> Triple(c.easySoft, c.easyAccent, c.easyBorder)
                CalendarDayStatus.MISSED -> Triple(c.missedSoft, c.missedAccent, c.missedSoft)
                CalendarDayStatus.REST -> Triple(c.restBg, c.restText, c.restBg)
                CalendarDayStatus.FUTURE_PLANNED -> Triple(c.surfaceSubtle, c.textPrimary, c.border)
            }

            val finalStrokeColor = if (isSelected) c.textPrimary else if (isToday) c.accent else strokeColor
            val strokeWidth = if (isSelected) UiHelpers.dp(context, 2) else UiHelpers.dp(context, 1)

            val cellView = TextView(context).apply {
                text = dayNum.toString()
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(textColor)
                if (isToday || isSelected || status == CalendarDayStatus.COMPLETED_ALL) {
                    setTypeface(typeface, Typeface.BOLD)
                }
                background = UiHelpers.roundedBg(fill, radius, finalStrokeColor, strokeWidth)
                layoutParams = LinearLayout.LayoutParams(0, cellHeight, 1f).apply {
                    setMargins(margin, margin, margin, margin)
                }
                setOnClickListener {
                    selectedDate = date
                    render()
                }
            }
            row?.addView(cellView)
        }
    }

    private fun renderSelectedDateDetails(c: ThemeColors) {
        val today = LocalDate.now()
        val status = repository.getCalendarStatus(selectedDate, today)
        val items = repository.getCalendarDayDetails(selectedDate, today)

        tvDetailDate.text = DayNamesUa.formatDateFull(selectedDate)

        val pauseReason = repository.getDayPauseReason(selectedDate)
        val radius = UiHelpers.dp(context, 10).toFloat()
        val (badgeText, badgeBg, badgeTextColor) = when {
            pauseReason != null && status == CalendarDayStatus.REST -> Triple("Пауза", c.easySoft, c.easyAccent)
            status == CalendarDayStatus.COMPLETED_ALL -> Triple("Усе виконано", c.accentSoft, c.accent)
            status == CalendarDayStatus.PARTIAL_OR_EASY -> Triple("Частково / Легкий", c.easySoft, c.easyAccent)
            status == CalendarDayStatus.MISSED -> Triple("Пропущено", c.missedSoft, c.missedAccent)
            status == CalendarDayStatus.REST -> Triple("Відпочинок", c.restBg, c.restText)
            else ->
                Triple(
                    if (selectedDate == today) "У процесі" else "Заплановано",
                    c.surfaceSubtle,
                    c.textSecondary
                )
        }
        tvDetailBadge.text = badgeText
        tvDetailBadge.setTextColor(badgeTextColor)
        tvDetailBadge.background = UiHelpers.roundedBg(badgeBg, radius)

        detailList.removeAllViews()

        if (pauseReason != null) {
            detailList.addView(TextView(context).apply {
                text = "⏸ Пауза: $pauseReason (без штрафів і без пропуску)"
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(c.easyAccent)
                setPadding(0, UiHelpers.dp(context, 4), 0, UiHelpers.dp(context, 8))
            })
        }

        if (items.isEmpty()) {
            if (pauseReason == null) {
                detailList.addView(TextView(context).apply {
                    text = "На цей день вправи не заплановані (день відпочинку)."
                    textSize = 13f
                    setTextColor(c.textSecondary)
                    setPadding(0, UiHelpers.dp(context, 4), 0, UiHelpers.dp(context, 4))
                })
            }
            return
        }

        for (item in items) {
            detailList.addView(buildDetailRow(item, c))
        }
    }

    private fun buildDetailRow(item: CalendarDayDetailItem, c: ThemeColors): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, UiHelpers.dp(context, 8), 0, UiHelpers.dp(context, 8))
        }

        val left = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val title = if (item.isOptional) "${item.name} (опц.)" else item.name
        left.addView(TextView(context).apply {
            text = title
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(c.textPrimary)
        })

        val wtSuffix = item.weightKg?.takeIf { it > 0.0 }?.let {
            " · ${ua.softstep.tracker.model.Exercise.formatWeightKg(it)} кг"
        } ?: ""
        val effortSuffix = when (item.effortRating) {
            "EASY" -> " · Легко"
            "COMFORTABLE" -> " · Комфортно"
            "HARD" -> " · Важко"
            else -> ""
        }
        val normSub = if (item.isCalibration) {
            "Замір максимуму · ${item.targetValue} ${item.type.unitShortUa}$wtSuffix"
        } else {
            "${item.completedSets}/${item.plannedSets} підх. · ${item.targetValue} ${item.type.unitShortUa}$wtSuffix$effortSuffix"
        }
        left.addView(TextView(context).apply {
            text = normSub
            textSize = 12f
            setTextColor(c.textSecondary)
        })
        if (item.userNote.isNotBlank()) {
            left.addView(TextView(context).apply {
                text = "📝 ${item.userNote}"
                textSize = 11.5f
                setTextColor(c.textMuted)
                setPadding(0, UiHelpers.dp(context, 2), 0, 0)
            })
        }
        row.addView(left)

        val isCompleted = item.completedSets >= item.plannedSets && item.plannedSets > 0
        val isPartial = item.completedSets in 1 until item.plannedSets

        val (statusLabel, statusColor) = when {
            item.isCalibration && isCompleted -> "Замір макс." to c.accent
            isCompleted && item.isDeload -> "Deload" to c.easyAccent
            isCompleted && item.isEasyDay -> "Легкий день" to c.easyAccent
            isCompleted -> "Виконано" to c.accent
            isPartial -> "Частково" to c.easyAccent
            item.isDeload -> "Deload" to c.easyAccent
            item.isEasyDay -> "Легкий день" to c.easyAccent
            item.isFuture -> "Заплановано" to c.textMuted
            item.isOptional -> "Опціонально" to c.optionalText
            else -> "Не виконано" to c.missedAccent
        }

        row.addView(TextView(context).apply {
            text = statusLabel
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(statusColor)
            setPadding(UiHelpers.dp(context, 8), 0, 0, 0)
        })

        return row
    }
}
