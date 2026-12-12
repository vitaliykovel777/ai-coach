package ua.softstep.tracker.ui

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.data.TodayExerciseItem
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
    private val btnGlobalEasy: TextView = rootView.findViewById(R.id.btn_global_easy_day)
    private val container: LinearLayout = rootView.findViewById(R.id.today_exercises_container)

    init {
        btnOpenSettings.setOnClickListener { onOpenSettings() }

        btnGlobalEasy.setOnClickListener {
            val feedback = repository.toggleGlobalEasyDay(LocalDate.now())
            feedback.message?.let { showToast(it) }
            onDataChanged()
            render()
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
            btnGlobalEasy.text = "Легкий день ✓"
            btnGlobalEasy.background = ThemeManager.pillEasyBg(context, c)
            btnGlobalEasy.setTextColor(c.easyAccent)
        } else {
            btnGlobalEasy.text = "Легкий день"
            btnGlobalEasy.background = ThemeManager.pillOutlineBg(context, c)
            btnGlobalEasy.setTextColor(c.textSecondary)
        }

        val total = summary.totalRequiredCount
        val done = summary.completedRequiredCount
        val hasAnyExercises = repository.getExercises().isNotEmpty()
        when {
            !hasAnyExercises -> {
                tvProgressTitle.text = "Графік ще не створено"
                tvProgressSubtitle.text = "Додайте вправи вручну, з бібліотеки шаблонів або через JSON"
                progressBar.progress = 0
                btnGlobalEasy.visibility = View.GONE
            }
            total == 0 && summary.optionalItems.isEmpty() -> {
                tvProgressTitle.text = "День відпочинку"
                tvProgressSubtitle.text = "Запланованих вправ немає — дайте тілу відновитися"
                progressBar.progress = 100
                btnGlobalEasy.visibility = View.GONE
            }
            total == 0 -> {
                tvProgressTitle.text = "Основних вправ немає"
                tvProgressSubtitle.text = "Є опціональні вправи: виконано ${summary.completedOptionalCount} з ${summary.optionalItems.size}"
                val pct = if (summary.optionalItems.isNotEmpty()) {
                    (summary.completedOptionalCount * 100) / summary.optionalItems.size
                } else 100
                progressBar.progress = pct
                btnGlobalEasy.visibility = View.VISIBLE
            }
            else -> {
                tvProgressTitle.text = "Виконано $done з $total"
                tvProgressSubtitle.text = when {
                    summary.globalEasyDay -> "Легкий режим активний — норми пом’якшено без штрафів"
                    done == total -> "Усі заплановані вправи на сьогодні виконано"
                    else -> "Спокійний темп, помірна прогресія без поспіху"
                }
                progressBar.progress = (done * 100) / total
                btnGlobalEasy.visibility = View.VISIBLE
            }
        }

        container.removeAllViews()

        if (!hasAnyExercises) {
            container.addView(buildOnboardingCard(c))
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

    private fun buildExerciseCard(item: TodayExerciseItem, c: ThemeColors): View {
        val ex = item.exercise
        val entry = item.entry
        val isDone = entry.isCompleted
        val isEasy = entry.isEasyDay
        val needsCal = ex.needsCalibration && !isDone

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = when {
                isEasy -> ThemeManager.cardEasyBg(context, c)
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

        val normFormatted = ex.formatNorm(entry.effectiveTarget, entry.plannedSets, entry.pyramidEnabled, entry.pyramidDropPercent)
        val normLine = when {
            needsCal -> "Перший замір максимуму (${ex.startPercent}%)"
            entry.isCalibration && isDone -> {
                val measured = entry.calibratedMax ?: entry.effectiveTarget
                "Замір макс.: ${ex.formatValue(measured)}"
            }
            isEasy && entry.effectiveTarget < entry.normalTarget ->
                "$normFormatted · м’яко"
            else ->
                normFormatted
        }

        mid.addView(TextView(context).apply {
            text = normLine
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (isEasy) c.easyAccent else c.accent)
            setPadding(0, UiHelpers.dp(context, 2), 0, 0)
        })

        val subLine = when {
            needsCal -> "Натисніть, щоб записати максимум"
            entry.isCalibration && isDone -> "Наступного разу: ${ex.formatNorm(entry.upgradedToTarget ?: ex.currentTarget, ex.sets)}"
            isDone -> if (isEasy) "Виконано в м’якому режимі" else "Виконано (${entry.completedSets}/${entry.plannedSets})"
            entry.isPartial -> "Виконано ${entry.completedSets} з ${entry.plannedSets} підх."
            ex.reminderEnabled -> "⏰ ${ex.reminderTime} · Натисніть для виконання"
            else -> "Натисніть для виконання"
        }

        mid.addView(TextView(context).apply {
            text = subLine
            textSize = 11f
            setTextColor(c.textSecondary)
            setPadding(0, UiHelpers.dp(context, 2), 0, 0)
        })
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
