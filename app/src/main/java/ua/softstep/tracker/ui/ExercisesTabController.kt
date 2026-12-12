package ua.softstep.tracker.ui

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.model.DayNamesUa
import ua.softstep.tracker.model.Exercise

class ExercisesTabController(
    private val context: Context,
    rootView: View,
    private val repository: AppRepository,
    private val onPlanChanged: () -> Unit
) {
    private val tvSectionLabel: TextView = rootView.findViewById(R.id.exercises_section_label)
    private val tvTitle: TextView = rootView.findViewById(R.id.exercises_title)
    private val tvHint: TextView = rootView.findViewById(R.id.exercises_hint)
    private val btnTemplates: TextView = rootView.findViewById(R.id.btn_pick_template)
    private val btnAdd: TextView = rootView.findViewById(R.id.btn_add_exercise)
    private val listContainer: LinearLayout = rootView.findViewById(R.id.exercises_list_container)

    init {
        btnTemplates.setOnClickListener {
            TemplatePickerDialog(context) { tpl ->
                ExerciseEditorDialog(
                    context = context,
                    existing = null,
                    template = tpl,
                    onSave = { newExercise ->
                        repository.saveExercise(newExercise)
                        onPlanChanged()
                        render()
                        Toast.makeText(context, "Додано «${newExercise.name}»", Toast.LENGTH_SHORT).show()
                    }
                ).show()
            }.show()
        }

        btnAdd.setOnClickListener {
            ExerciseEditorDialog(
                context = context,
                existing = null,
                onSave = { newExercise ->
                    repository.saveExercise(newExercise)
                    onPlanChanged()
                    render()
                    Toast.makeText(context, "Додано «${newExercise.name}»", Toast.LENGTH_SHORT).show()
                }
            ).show()
        }
    }

    fun render() {
        val c = ThemeManager.resolve(context)

        tvSectionLabel.setTextColor(c.accent)
        tvTitle.setTextColor(c.textPrimary)
        tvHint.setTextColor(c.textSecondary)
        btnTemplates.background = ThemeManager.pillDoneBg(context, c)
        btnTemplates.setTextColor(c.accent)
        btnAdd.background = ThemeManager.pillPrimaryBg(context, c)
        btnAdd.setTextColor(c.onAccent)

        listContainer.removeAllViews()
        val exercises = repository.getExercises()

        if (exercises.isEmpty()) {
            listContainer.addView(TextView(context).apply {
                text = "Список вправ порожній. Натисніть «+ Додати», оберіть із «Шаблони» або імпортуйте план у Налаштуваннях."
                textSize = 13f
                setTextColor(c.textSecondary)
                setPadding(UiHelpers.dp(context, 4), UiHelpers.dp(context, 12), 0, 0)
            })
            return
        }

        for (ex in exercises) {
            listContainer.addView(buildExerciseRowCard(ex, c))
        }
    }

    private fun buildExerciseRowCard(ex: Exercise, c: ThemeColors): View {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ThemeManager.cardBg(context, c)
            val pad = UiHelpers.dp(context, 15)
            setPadding(pad, pad, pad, pad)
            alpha = if (ex.enabled) 1.0f else 0.55f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = UiHelpers.dp(context, 10)
            }
            setOnClickListener {
                ExerciseEditorDialog(
                    context = context,
                    existing = ex,
                    onSave = { updated ->
                        repository.saveExercise(updated)
                        onPlanChanged()
                        render()
                        Toast.makeText(context, "Оновлено «${updated.name}»", Toast.LENGTH_SHORT).show()
                    },
                    onDelete = { toDelete ->
                        repository.deleteExercise(toDelete.id)
                        onPlanChanged()
                        render()
                        Toast.makeText(context, "Видалено «${toDelete.name}»", Toast.LENGTH_SHORT).show()
                    }
                ).show()
            }
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        titleCol.addView(TextView(context).apply {
            text = ex.name
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(c.textPrimary)
        })

        val scheduleStr = DayNamesUa.formatDaysCompact(ex.days, ex.optionalDays)
        val timeStr = if (ex.reminderEnabled) " · ⏰ ${ex.reminderTime}" else " · без нагадувань"
        titleCol.addView(TextView(context).apply {
            text = "$scheduleStr$timeStr"
            textSize = 12f
            setTextColor(c.textSecondary)
            setPadding(0, UiHelpers.dp(context, 2), 0, 0)
        })
        topRow.addView(titleCol)

        val sw = Switch(context).apply {
            isChecked = ex.enabled
            ThemeManager.tintSwitch(this, c)
            setOnCheckedChangeListener { _, isChecked ->
                repository.setExerciseEnabled(ex.id, isChecked)
                onPlanChanged()
                card.alpha = if (isChecked) 1.0f else 0.55f
            }
        }
        topRow.addView(sw)
        card.addView(topRow)

        if (ex.note.isNotBlank()) {
            card.addView(TextView(context).apply {
                text = ex.note
                textSize = 12f
                setTextColor(c.textSecondary)
                setPadding(0, UiHelpers.dp(context, 6), 0, 0)
            })
        }

        val extraMeta = buildList {
            if (ex.pyramidEnabled) add("піраміда −${ex.pyramidDropPercent}%")
            if (ex.restSeconds > 0) add("відп. ${ex.restSeconds}с")
        }.joinToString(" · ")
        val suffix = if (extraMeta.isNotEmpty()) "  ·  $extraMeta" else ""
        val statsLine = if (ex.needsCalibration) {
            "Очікує замір макс. · старт ${ex.startPercent}% · ${ex.sets} підх.$suffix"
        } else {
            "Норма: ${ex.formatNorm()}  ·  Макс: ${ex.comfortableMax}  ·  +${ex.progressionStep} після ${ex.successStreakToProgress}$suffix"
        }
        card.addView(TextView(context).apply {
            text = statsLine
            textSize = 11f
            setTextColor(c.accent)
            setPadding(0, UiHelpers.dp(context, 8), 0, 0)
        })

        return card
    }
}
