package ua.softstep.tracker.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import ua.softstep.tracker.R
import ua.softstep.tracker.ai.GeminiClient
import ua.softstep.tracker.ai.GeminiConfig
import ua.softstep.tracker.ai.GeminiResult
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.data.TodayExerciseItem
import ua.softstep.tracker.data.TodaySummary
import ua.softstep.tracker.model.DayNamesUa
import java.time.LocalDate

class TodayTabController(
    private val context: Context,
    private val rootView: View,
    private val repository: AppRepository,
    private val onDataChanged: () -> Unit,
    private val onPlanChanged: () -> Unit,
    private val onOpenImportJson: () -> Unit,
    private val onOpenSettings: () -> Unit
) {
    private val tvAppSubtitle: TextView = rootView.findViewById(R.id.today_app_subtitle)
    private val tvDateTitle: TextView = rootView.findViewById(R.id.today_date_title)
    private val btnOpenSettings: View = rootView.findViewById(R.id.btn_open_settings)
    private val ivOpenSettingsIcon: ImageView = rootView.findViewById(R.id.iv_open_settings_icon)
    private val summaryCard: View = rootView.findViewById(R.id.today_summary_card)
    private val tvProgressTitle: TextView = rootView.findViewById(R.id.today_progress_title)
    private val tvProgressSubtitle: TextView = rootView.findViewById(R.id.today_progress_subtitle)
    private val progressBar: ProgressBar = rootView.findViewById(R.id.today_progress_bar)
    private val quickActionsRow: View = rootView.findViewById(R.id.today_quick_actions_row)
    private val btnGlobalEasy: TextView = rootView.findViewById(R.id.btn_global_easy_day)
    private val btnSkipToday: TextView = rootView.findViewById(R.id.btn_skip_today)
    private val btnTakePause: TextView = rootView.findViewById(R.id.btn_take_pause)
    private val deloadCard: View = rootView.findViewById(R.id.today_deload_card)
    private val tvDeloadTitle: TextView = rootView.findViewById(R.id.tv_deload_title)
    private val tvDeloadDesc: TextView = rootView.findViewById(R.id.tv_deload_desc)
    private val btnDeloadPrimary: TextView = rootView.findViewById(R.id.btn_deload_primary)
    private val btnDeloadSecondary: TextView = rootView.findViewById(R.id.btn_deload_secondary)
    private val aiCard: View = rootView.findViewById(R.id.today_ai_card)
    private val tvTodayAiTitle: TextView = rootView.findViewById(R.id.tv_today_ai_title)
    private val btnTodayAiAction: TextView = rootView.findViewById(R.id.btn_today_ai_action)
    private val tvTodayAiBody: TextView = rootView.findViewById(R.id.tv_today_ai_body)
    private val container: LinearLayout = rootView.findViewById(R.id.today_exercises_container)
    private var loadingAiSummary = false
    private var autoTriggeredDateKey: String? = null

    init {
        btnOpenSettings.setOnClickListener { onOpenSettings() }

        btnGlobalEasy.setOnClickListener {
            val feedback = repository.toggleGlobalEasyDay(LocalDate.now())
            feedback.message?.let { showToast(it) }
            onDataChanged()
            render()
        }

        btnSkipToday.setOnClickListener {
            val today = LocalDate.now()
            val summary = repository.getTodaySummary(today)
            if (summary.isSkippedToday) {
                val fb = repository.unskipDay(today)
                fb.message?.let { showToast(it) }
                onDataChanged()
                render()
            } else {
                showSkipTodayDialog(today)
            }
        }

        btnTakePause.setOnClickListener {
            val today = LocalDate.now()
            val summary = repository.getTodaySummary(today)
            if (summary.isPausedToday) {
                val fb = repository.stopPause(today)
                fb.message?.let { showToast(it) }
                onDataChanged()
                render()
            } else {
                showTakePauseDialog(today)
            }
        }

        btnTodayAiAction.setOnClickListener {
            requestDailyAiSummary(LocalDate.now())
        }
    }

    fun render() {
        val c = ThemeManager.resolve(context)
        val today = LocalDate.now()
        val summary = repository.getTodaySummary(today)

        tvAppSubtitle.setTextColor(c.accent)
        tvDateTitle.text = DayNamesUa.formatDateFull(today)
        tvDateTitle.setTextColor(c.textPrimary)
        btnOpenSettings.background = ThemeManager.pillOutlineBg(context, c)
        ivOpenSettingsIcon.setColorFilter(c.textPrimary)

        summaryCard.background = ThemeManager.cardBg(context, c)
        tvProgressTitle.setTextColor(c.textPrimary)
        tvProgressSubtitle.setTextColor(c.textSecondary)
        ThemeManager.applyProgressBar(progressBar, c)

        if (summary.globalEasyDay) {
            btnGlobalEasy.text = "Легкий ✓"
            btnGlobalEasy.background = ThemeManager.pillEasyBg(context, c)
            btnGlobalEasy.setTextColor(c.easyAccent)
        } else {
            btnGlobalEasy.text = "Легкий день"
            btnGlobalEasy.background = ThemeManager.pillOutlineBg(context, c)
            btnGlobalEasy.setTextColor(c.textSecondary)
        }

        if (summary.isSkippedToday) {
            btnSkipToday.text = "Пропущено ✓"
            btnSkipToday.background = ThemeManager.pillEasyBg(context, c)
            btnSkipToday.setTextColor(c.easyAccent)
        } else {
            btnSkipToday.text = "Пропустити"
            btnSkipToday.background = ThemeManager.pillOutlineBg(context, c)
            btnSkipToday.setTextColor(c.textSecondary)
        }

        if (summary.isPausedToday) {
            btnTakePause.text = "Пауза ✓"
            btnTakePause.background = ThemeManager.pillEasyBg(context, c)
            btnTakePause.setTextColor(c.easyAccent)
        } else {
            btnTakePause.text = "Взяти паузу"
            btnTakePause.background = ThemeManager.pillOutlineBg(context, c)
            btnTakePause.setTextColor(c.textSecondary)
        }

        val total = summary.totalRequiredCount
        val done = summary.completedRequiredCount
        val hasAnyExercises = repository.getExercises().isNotEmpty()
        quickActionsRow.visibility = if (hasAnyExercises) View.VISIBLE else View.GONE

        when {
            !hasAnyExercises -> {
                tvProgressTitle.text = "Графік ще не створено"
                tvProgressSubtitle.text = "Додайте вправи вручну, з бібліотеки шаблонів або через JSON"
                progressBar.progress = 0
            }
            summary.isPausedToday -> {
                val untilStr = summary.pauseUntilDate?.let {
                    try { DayNamesUa.formatDateFull(LocalDate.parse(it)) } catch (_: Exception) { it }
                } ?: ""
                tvProgressTitle.text = "Пауза до $untilStr"
                tvProgressSubtitle.text = if (summary.pauseReason.isNotBlank()) {
                    "Причина: ${summary.pauseReason} · сповіщення вимкнено"
                } else {
                    "Нагадування вимкнено, прогресія збережена без штрафів"
                }
                progressBar.progress = 100
            }
            summary.isSkippedToday -> {
                tvProgressTitle.text = "Сьогодні день пропущено"
                tvProgressSubtitle.text = if (summary.skipReason.isNotBlank()) {
                    "Причина: ${summary.skipReason} · без штрафів у календарі"
                } else {
                    "Відпочивайте спокійно — без пропуску в календарі"
                }
                progressBar.progress = 100
            }
            total == 0 && summary.optionalItems.isEmpty() -> {
                tvProgressTitle.text = "День відпочинку"
                tvProgressSubtitle.text = "Запланованих вправ немає — дайте тілу відновитися"
                progressBar.progress = 100
            }
            total == 0 -> {
                tvProgressTitle.text = "Основних вправ немає"
                tvProgressSubtitle.text = "Є опціональні вправи: виконано ${summary.completedOptionalCount} з ${summary.optionalItems.size}"
                val pct = if (summary.optionalItems.isNotEmpty()) {
                    (summary.completedOptionalCount * 100) / summary.optionalItems.size
                } else 100
                progressBar.progress = pct
            }
            else -> {
                tvProgressTitle.text = "Виконано $done з $total"
                tvProgressSubtitle.text = when {
                    summary.isDeloadActive -> "Тиждень відновлення (Deload −${summary.deloadPercent}%) — спокійний темп"
                    summary.globalEasyDay -> "Легкий режим активний — норми пом’якшено без штрафів"
                    done == total -> "Усі заплановані вправи на сьогодні виконано"
                    else -> "Спокійний темп, помірна прогресія без поспіху"
                }
                progressBar.progress = (done * 100) / total
            }
        }

        renderDeloadCard(summary, today, c)
        renderDailyAiCard(summary, today, c)

        container.removeAllViews()

        if (!hasAnyExercises) {
            container.addView(buildOnboardingCard(c))
            return
        }

        if (summary.isPausedToday || summary.isSkippedToday) {
            container.addView(buildPauseOrSkipCard(summary, today, c))
            return
        }

        if (summary.requiredItems.isEmpty() && summary.optionalItems.isEmpty()) {
            container.addView(buildRestCard(c))
            return
        }

        for (item in summary.requiredItems) {
            container.addView(buildExerciseCard(item, c))
        }

        if (summary.optionalItems.isNotEmpty()) {
            val optHeader = TextView(context).apply {
                text = "ОПЦІОНАЛЬНО СЬОГОДНІ"
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                letterSpacing = 0.06f
                setTextColor(c.optionalText)
                setPadding(UiHelpers.dp(context, 4), UiHelpers.dp(context, 12), 0, UiHelpers.dp(context, 8))
            }
            container.addView(optHeader)

            for (item in summary.optionalItems) {
                container.addView(buildExerciseCard(item, c))
            }
        }
    }

    private fun buildOnboardingCard(c: ThemeColors): View {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeManager.cardBg(context, c)
            val p = UiHelpers.dp(context, 20)
            setPadding(p, p, p, p)

            addView(TextView(context).apply {
                text = "Складіть свій графік"
                textSize = 18f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(c.textPrimary)
            })
            addView(TextView(context).apply {
                text = "Почніть з нуля, оберіть вправу з бібліотеки шаблонів або імпортуйте готовий JSON. При першому виконанні додаток запропонує заміряти комфортний максимум і сам розрахує м’яку норму."
                textSize = 13f
                setTextColor(c.textSecondary)
                setPadding(0, UiHelpers.dp(context, 6), 0, UiHelpers.dp(context, 14))
            })

            addView(TextView(context).apply {
                text = "+ Додати першу вправу"
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = ThemeManager.pillPrimaryBg(context, c)
                setTextColor(c.onAccent)
                setPadding(0, UiHelpers.dp(context, 12), 0, UiHelpers.dp(context, 12))
                setOnClickListener {
                    ExerciseEditorDialog(
                        context = context,
                        existing = null,
                        onSave = { ex ->
                            repository.saveExercise(ex)
                            onPlanChanged()
                            render()
                            showToast("Додано «${ex.name}»")
                        }
                    ).show()
                }
            })

            addView(TextView(context).apply {
                text = "Обрати із бібліотеки шаблонів (9)"
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = ThemeManager.pillDoneBg(context, c)
                setTextColor(c.accent)
                setPadding(0, UiHelpers.dp(context, 11), 0, UiHelpers.dp(context, 11))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = UiHelpers.dp(context, 10) }
                setOnClickListener {
                    TemplatePickerDialog(context) { tpl ->
                        ExerciseEditorDialog(
                            context = context,
                            existing = null,
                            template = tpl,
                            onSave = { ex ->
                                repository.saveExercise(ex)
                                onPlanChanged()
                                render()
                                showToast("Додано «${ex.name}»")
                            }
                        ).show()
                    }.show()
                }
            })

            addView(TextView(context).apply {
                text = "Імпортувати план із JSON"
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = ThemeManager.pillOutlineBg(context, c)
                setTextColor(c.textPrimary)
                setPadding(0, UiHelpers.dp(context, 11), 0, UiHelpers.dp(context, 11))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = UiHelpers.dp(context, 10) }
                setOnClickListener { onOpenImportJson() }
            })
        }
    }

    private fun buildPauseOrSkipCard(summary: TodaySummary, today: LocalDate, c: ThemeColors): View {
        val isMultiPause = summary.isPausedToday
        val reason = if (isMultiPause) summary.pauseReason else summary.skipReason
        val untilFormatted = summary.pauseUntilDate?.let {
            try { DayNamesUa.formatDateFull(LocalDate.parse(it)) } catch (_: Exception) { it }
        } ?: ""

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeManager.cardEasyBg(context, c)
            val p = UiHelpers.dp(context, 20)
            setPadding(p, p, p, p)

            addView(TextView(context).apply {
                text = if (isMultiPause) "⏸ Тренування на паузі" else "⏸ Сьогодні день пропущено"
                textSize = 18f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(c.easyAccent)
            })

            val bodyLines = buildList {
                if (isMultiPause && untilFormatted.isNotBlank()) {
                    add("Пауза діє до: $untilFormatted (включно).")
                }
                if (reason.isNotBlank()) {
                    add("Причина: $reason.")
                }
                add("Нагадування вимкнено, дні позначені в календарі як пауза без червоних пропусків, а твоя прогресія повністю збережена.")
            }.joinToString("\n")

            addView(TextView(context).apply {
                text = bodyLines
                textSize = 13f
                setTextColor(c.textPrimary)
                setLineSpacing(UiHelpers.dp(context, 2).toFloat(), 1f)
                setPadding(0, UiHelpers.dp(context, 8), 0, UiHelpers.dp(context, 14))
            })

            addView(TextView(context).apply {
                text = if (isMultiPause) "Завершити паузу достроково" else "Повернутися до тренувань сьогодні"
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = ThemeManager.pillPrimaryBg(context, c)
                setTextColor(c.onAccent)
                setPadding(0, UiHelpers.dp(context, 12), 0, UiHelpers.dp(context, 12))
                setOnClickListener {
                    val fb = if (isMultiPause) repository.stopPause(today) else repository.unskipDay(today)
                    fb.message?.let { showToast(it) }
                    onDataChanged()
                    render()
                }
            })
        }
    }

    private fun showSkipTodayDialog(today: LocalDate) {
        val c = ThemeManager.resolve(context)
        val pad = UiHelpers.dp(context, 18)
        val containerView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, UiHelpers.dp(context, 12), pad, UiHelpers.dp(context, 6))
        }

        containerView.addView(TextView(context).apply {
            text = "День буде позначено як пауза без червоного пропуску і без втрати прогресії. Нагадування на сьогодні вимкнуться."
            textSize = 12.5f
            setTextColor(c.textSecondary)
        })

        val etReason = EditText(context).apply {
            hint = "Причина (необов’язково)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = ThemeManager.inputBg(context, c)
            setTextColor(c.textPrimary)
            setHintTextColor(c.textMuted)
            val p = UiHelpers.dp(context, 11)
            setPadding(p, p, p, p)
            textSize = 13.5f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = UiHelpers.dp(context, 10) }
        }

        val quickReasons = listOf("Немає часу", "Погане самопочуття", "У дорозі", "Потрібен відпочинок")
        containerView.addView(buildQuickChipsGrid(quickReasons, c) { chosen ->
            etReason.setText(chosen)
            etReason.setSelection(chosen.length)
        })
        containerView.addView(etReason)

        val dlg = AlertDialog.Builder(context)
            .setTitle("Пропустити сьогодні?")
            .setView(containerView)
            .setPositiveButton("Пропустити день") { _, _ ->
                val fb = repository.skipDay(etReason.text.toString(), today)
                fb.message?.let { showToast(it) }
                onDataChanged()
                render()
            }
            .setNegativeButton("Скасувати", null)
            .create()
        dlg.setOnShowListener { ThemeManager.styleDialog(dlg, c) }
        dlg.show()
    }

    private fun showTakePauseDialog(today: LocalDate) {
        val c = ThemeManager.resolve(context)
        val pad = UiHelpers.dp(context, 18)
        val containerView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, UiHelpers.dp(context, 12), pad, UiHelpers.dp(context, 6))
        }

        containerView.addView(TextView(context).apply {
            text = "На скільки днів взяти паузу?"
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(c.textPrimary)
        })

        val etDays = EditText(context).apply {
            hint = "Кількість днів (1–60)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("3")
            background = ThemeManager.inputBg(context, c)
            setTextColor(c.textPrimary)
            setHintTextColor(c.textMuted)
            val p = UiHelpers.dp(context, 10)
            setPadding(p, p, p, p)
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = UiHelpers.dp(context, 8) }
        }

        val dayPresets = listOf("2 дні" to 2, "3 дні" to 3, "5 днів" to 5, "7 днів" to 7, "14 днів" to 14)
        val dayRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = UiHelpers.dp(context, 8) }
        }
        val radius = UiHelpers.dp(context, 8).toFloat()
        val gap = UiHelpers.dp(context, 5)
        dayPresets.forEachIndexed { idx, (label, num) ->
            dayRow.addView(TextView(context).apply {
                text = label
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(c.accent)
                background = UiHelpers.roundedBg(c.accentSoft, radius, c.accentBorder, UiHelpers.dp(context, 1))
                setPadding(0, UiHelpers.dp(context, 8), 0, UiHelpers.dp(context, 8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = gap
                }
                setOnClickListener {
                    etDays.setText(num.toString())
                    etDays.setSelection(etDays.text.length)
                }
            })
        }
        containerView.addView(dayRow)
        containerView.addView(etDays)

        containerView.addView(TextView(context).apply {
            text = "Чому береш паузу? (необов’язково)"
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(c.textPrimary)
            setPadding(0, UiHelpers.dp(context, 12), 0, 0)
        })

        val etReason = EditText(context).apply {
            hint = "Напр.: застуда, відпустка, відновлення…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = ThemeManager.inputBg(context, c)
            setTextColor(c.textPrimary)
            setHintTextColor(c.textMuted)
            val p = UiHelpers.dp(context, 10)
            setPadding(p, p, p, p)
            textSize = 13.5f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = UiHelpers.dp(context, 8) }
        }

        val pauseReasons = listOf("Хвороба / застуда", "Відпустка / дорога", "Відновлення", "Багато справ")
        containerView.addView(buildQuickChipsGrid(pauseReasons, c) { chosen ->
            etReason.setText(chosen)
            etReason.setSelection(chosen.length)
        })
        containerView.addView(etReason)

        val dlg = AlertDialog.Builder(context)
            .setTitle("Взяти паузу")
            .setView(containerView)
            .setPositiveButton("Увімкнути паузу") { _, _ ->
                val days = etDays.text.toString().trim().toIntOrNull()?.coerceIn(1, 60) ?: 3
                val fb = repository.startPause(days, etReason.text.toString(), today)
                fb.message?.let { showToast(it) }
                onDataChanged()
                render()
            }
            .setNegativeButton("Скасувати", null)
            .create()
        dlg.setOnShowListener { ThemeManager.styleDialog(dlg, c) }
        dlg.show()
    }

    private fun buildQuickChipsGrid(
        options: List<String>,
        c: ThemeColors,
        onPick: (String) -> Unit
    ): View {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = UiHelpers.dp(context, 8) }
        }
        val radius = UiHelpers.dp(context, 8).toFloat()
        val gap = UiHelpers.dp(context, 6)
        var row: LinearLayout? = null
        options.forEachIndexed { idx, label ->
            if (idx % 2 == 0) {
                row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { if (idx > 0) topMargin = gap }
                }
                wrapper.addView(row)
            }
            row?.addView(TextView(context).apply {
                text = label
                textSize = 11.5f
                gravity = Gravity.CENTER
                setTextColor(c.textPrimary)
                background = UiHelpers.roundedBg(c.surfaceSubtle, radius, c.border, UiHelpers.dp(context, 1))
                setPadding(UiHelpers.dp(context, 8), UiHelpers.dp(context, 8), UiHelpers.dp(context, 8), UiHelpers.dp(context, 8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx % 2 != 0) marginStart = gap
                }
                setOnClickListener { onPick(label) }
            })
        }
        return wrapper
    }

    private fun buildRestCard(c: ThemeColors): View {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeManager.cardBg(context, c)
            val p = UiHelpers.dp(context, 22)
            setPadding(p, p, p, p)
            gravity = Gravity.CENTER

            addView(TextView(context).apply {
                text = "Сьогодні день відпочинку"
                textSize = 17f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(c.textPrimary)
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = "Відновлення — важлива частина м’якого й стабільного прогресу. За потреби ви можете додати вправу у вкладці «Вправи»."
                textSize = 13f
                setTextColor(c.textSecondary)
                gravity = Gravity.CENTER
                setPadding(0, UiHelpers.dp(context, 8), 0, 0)
            })
        }
    }

    private fun renderDeloadCard(summary: TodaySummary, today: LocalDate, c: ThemeColors) {
        if (summary.isDeloadActive) {
            deloadCard.visibility = View.VISIBLE
            deloadCard.background = ThemeManager.cardEasyBg(context, c)
            val untilFormatted = summary.deloadUntilDate?.let {
                try {
                    DayNamesUa.formatDateFull(LocalDate.parse(it))
                } catch (_: Exception) {
                    it
                }
            } ?: ""
            tvDeloadTitle.text = "Тиждень відновлення (Deload −${summary.deloadPercent}%)"
            tvDeloadTitle.setTextColor(c.easyAccent)
            tvDeloadDesc.text = "Активний до $untilFormatted. Норми м’яко знижено, серія прогресії збережена."
            tvDeloadDesc.setTextColor(c.textSecondary)

            btnDeloadPrimary.text = "Завершити достроково"
            btnDeloadPrimary.background = ThemeManager.pillOutlineBg(context, c)
            btnDeloadPrimary.setTextColor(c.textPrimary)
            btnDeloadPrimary.setOnClickListener {
                val fb = repository.stopDeloadWeek(today)
                fb.message?.let { showToast(it) }
                onDataChanged()
                render()
            }
            btnDeloadSecondary.visibility = View.GONE
        } else if (summary.suggestDeload) {
            deloadCard.visibility = View.VISIBLE
            deloadCard.background = ThemeManager.cardBg(context, c)
            tvDeloadTitle.text = "Час для м’якого відновлення?"
            tvDeloadTitle.setTextColor(c.easyAccent)
            tvDeloadDesc.text = "Останнім часом було багато навантаження або важких вправ. Тиждень Deload (−25% на 7 днів) допоможе суглобам і силам відновитися без втрати прогресії."
            tvDeloadDesc.setTextColor(c.textSecondary)

            btnDeloadPrimary.text = "Увімкнути Deload (7 днів)"
            btnDeloadPrimary.background = ThemeManager.pillEasyBg(context, c)
            btnDeloadPrimary.setTextColor(c.easyAccent)
            btnDeloadPrimary.setOnClickListener {
                val fb = repository.startDeloadWeek(days = 7, reductionPercent = 25, fromDate = today)
                fb.message?.let { showToast(it) }
                onDataChanged()
                render()
            }
            btnDeloadSecondary.visibility = View.VISIBLE
            btnDeloadSecondary.text = "Пізніше"
            btnDeloadSecondary.background = ThemeManager.pillOutlineBg(context, c)
            btnDeloadSecondary.setTextColor(c.textSecondary)
            btnDeloadSecondary.setOnClickListener {
                repository.dismissDeloadSuggestion(today)
                render()
            }
        } else {
            deloadCard.visibility = View.GONE
        }
    }

    private fun renderDailyAiCard(summary: TodaySummary, today: LocalDate, c: ThemeColors) {
        if (!GeminiConfig.hasApiKey(context)) {
            aiCard.visibility = View.GONE
            return
        }
        val anyCompleted = (summary.requiredItems + summary.optionalItems).any { it.entry.completedSets > 0 }
        val allRequiredDone = summary.totalRequiredCount > 0 && summary.completedRequiredCount >= summary.totalRequiredCount
        val dateKey = today.toString()
        val cached = GeminiConfig.getDailySummaryCache(context, dateKey)

        if (!anyCompleted && cached == null && !loadingAiSummary) {
            aiCard.visibility = View.GONE
            return
        }

        aiCard.visibility = View.VISIBLE
        aiCard.background = ThemeManager.cardDoneBg(context, c)
        tvTodayAiTitle.setTextColor(c.accent)
        btnTodayAiAction.isEnabled = !loadingAiSummary
        btnTodayAiAction.background = ThemeManager.pillOutlineBg(context, c)
        btnTodayAiAction.setTextColor(c.accent)
        btnTodayAiAction.text = when {
            loadingAiSummary -> "Аналіз…"
            cached != null -> "↻ Оновити"
            else -> "Розібрати день"
        }

        if (!cached.isNullOrBlank()) {
            tvTodayAiBody.visibility = View.VISIBLE
            tvTodayAiBody.text = cached
            tvTodayAiBody.setTextColor(c.textPrimary)
        } else if (loadingAiSummary) {
            tvTodayAiBody.visibility = View.VISIBLE
            tvTodayAiBody.text = "Gemini готує підсумок твого дня та поради на завтра…"
            tvTodayAiBody.setTextColor(c.textSecondary)
        } else {
            tvTodayAiBody.visibility = View.GONE
        }

        // Auto-analyze once per day right after completing all planned required exercises
        if (allRequiredDone &&
            cached == null &&
            !loadingAiSummary &&
            autoTriggeredDateKey != dateKey &&
            GeminiConfig.isAutoDailySummaryEnabled(context)
        ) {
            autoTriggeredDateKey = dateKey
            requestDailyAiSummary(today)
        }
    }

    private fun requestDailyAiSummary(today: LocalDate) {
        if (loadingAiSummary) return
        loadingAiSummary = true
        render()
        GeminiClient.analyzeToday(context, repository, today) { res ->
            loadingAiSummary = false
            if (res is GeminiResult.Error) {
                showToast(res.message)
            }
            render()
        }
    }

    private fun buildExerciseCard(item: TodayExerciseItem, c: ThemeColors): View {
        val ex = item.exercise
        val entry = item.entry
        val isDone = entry.isCompleted
        val isEasy = entry.isEasyDay
        val isDeload = entry.isDeload
        val needsCal = ex.needsCalibration && !isDone
        val effWeight = entry.weightKg ?: ex.weightKg

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = when {
                isEasy || isDeload -> ThemeManager.cardEasyBg(context, c)
                isDone -> ThemeManager.cardDoneBg(context, c)
                else -> ThemeManager.cardBg(context, c)
            }
            val hPad = UiHelpers.dp(context, 16)
            val vPad = UiHelpers.dp(context, 14)
            setPadding(hPad, vPad, hPad, vPad)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = UiHelpers.dp(context, 10)
            }
            setOnClickListener {
                if (needsCal) {
                    CalibrationDialog(context, ex) { measuredMax ->
                        val fb = repository.recordCalibrationMax(ex.id, measuredMax, LocalDate.now())
                        fb.message?.let { showToast(it) }
                        onDataChanged()
                        render()
                    }.show()
                } else {
                    context.startActivity(ExerciseWorkoutActivity.createIntent(context, ex.id))
                }
            }
        }

        // Left status indicator circle
        val statusSize = UiHelpers.dp(context, 34)
        val statusBadge = TextView(context).apply {
            text = when {
                isDone -> "✓"
                needsCal -> "★"
                entry.isPartial -> "${entry.completedSets}"
                else -> "○"
            }
            textSize = if (isDone || needsCal) 15f else 13f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            val fill = when {
                isDone && isEasy -> c.easyAccent
                isDone -> c.accent
                needsCal -> c.accentSoft
                entry.isPartial -> c.easySoft
                else -> c.surfaceSubtle
            }
            val txt = when {
                isDone -> c.onAccent
                needsCal -> c.accent
                entry.isPartial -> c.easyAccent
                else -> c.textMuted
            }
            val stroke = when {
                isDone -> fill
                needsCal -> c.accentBorder
                entry.isPartial -> c.easyBorder
                else -> c.border
            }
            setTextColor(txt)
            background = UiHelpers.roundedBg(fill, (statusSize / 2).toFloat(), stroke, UiHelpers.dp(context, 1))
            layoutParams = LinearLayout.LayoutParams(statusSize, statusSize).apply {
                marginEnd = UiHelpers.dp(context, 12)
            }
        }
        card.addView(statusBadge)

        // Middle content column: name, norm, compact status/note
        val mid = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        mid.addView(TextView(context).apply {
            text = ex.name
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (isDone && !isEasy) c.accent else c.textPrimary)
        })

        val normFormatted = ex.formatNormWithWeight(entry.effectiveTarget, entry.plannedSets, entry.pyramidEnabled, entry.pyramidDropPercent, effWeight)
        val normLine = when {
            needsCal -> "Перший замір максимуму (${ex.startPercent}%)${ex.formatWeightSuffix(effWeight)}"
            entry.isCalibration && isDone -> {
                val measured = entry.calibratedMax ?: entry.effectiveTarget
                "Замір макс.: ${ex.formatValue(measured)}${ex.formatWeightSuffix(effWeight)}"
            }
            isDeload -> "$normFormatted · Deload"
            isEasy && entry.effectiveTarget < entry.normalTarget ->
                "$normFormatted · м’яко"
            else ->
                normFormatted
        }

        mid.addView(TextView(context).apply {
            text = normLine
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (isEasy || isDeload) c.easyAccent else c.accent)
            setPadding(0, UiHelpers.dp(context, 2), 0, 0)
        })

        val reschedPrefix = if (item.isRescheduled) "Перенесено · " else ""
        val subLine = when {
            needsCal -> "${reschedPrefix}Натисніть, щоб записати максимум"
            entry.isCalibration && isDone -> "Наступного разу: ${ex.formatNorm(entry.upgradedToTarget ?: ex.currentTarget, ex.sets)}"
            isDone -> when {
                isDeload -> "Виконано в тижні відновлення"
                isEasy -> "Виконано в м’якому режимі"
                else -> "Виконано (${entry.completedSets}/${entry.plannedSets})"
            }
            entry.isPartial -> "${reschedPrefix}Виконано ${entry.completedSets} з ${entry.plannedSets} підх."
            ex.reminderEnabled -> "${reschedPrefix}⏰ ${ex.reminderTime} · Натисніть для виконання"
            else -> "${reschedPrefix}Натисніть для виконання"
        }

        mid.addView(TextView(context).apply {
            text = subLine
            textSize = 11f
            setTextColor(c.textSecondary)
            setPadding(0, UiHelpers.dp(context, 2), 0, 0)
        })

        if (entry.userNote.isNotBlank()) {
            mid.addView(TextView(context).apply {
                text = "📝 ${entry.userNote}"
                textSize = 11f
                setTextColor(c.textMuted)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, UiHelpers.dp(context, 2), 0, 0)
            })
        }
        card.addView(mid)

        // Right chevron
        card.addView(TextView(context).apply {
            text = "›"
            textSize = 22f
            setTextColor(c.textMuted)
            setPadding(UiHelpers.dp(context, 8), 0, 0, 0)
        })

        return card
    }

    private fun showToast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
