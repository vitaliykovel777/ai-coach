package ua.softstep.tracker.ui

import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import ua.softstep.tracker.R
import ua.softstep.tracker.model.DayNamesUa
import ua.softstep.tracker.model.Exercise
import ua.softstep.tracker.model.ExerciseType
import java.util.Locale
import java.util.UUID

class ExerciseEditorDialog(
    private val context: Context,
    private val existing: Exercise?,
    private val template: Exercise? = null,
    private val onSave: (Exercise) -> Unit,
    private val onDelete: ((Exercise) -> Unit)? = null
) {
    fun show() {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_exercise_editor, null)
        val c = ThemeManager.resolve(context)

        val etName = view.findViewById<EditText>(R.id.et_ex_name)
        val etNote = view.findViewById<EditText>(R.id.et_ex_note)
        val spinnerType = view.findViewById<Spinner>(R.id.spinner_ex_type)
        val swEnabled = view.findViewById<Switch>(R.id.sw_ex_enabled)
        val llMainDays = view.findViewById<LinearLayout>(R.id.ll_main_days)
        val llOptionalDays = view.findViewById<LinearLayout>(R.id.ll_optional_days)
        val swReminder = view.findViewById<Switch>(R.id.sw_ex_reminder)
        val btnPickTime = view.findViewById<TextView>(R.id.btn_pick_time)
        val swCalibration = view.findViewById<Switch>(R.id.sw_ex_calibration)
        val tvCalibrationHint = view.findViewById<TextView>(R.id.tv_ex_calibration_hint)
        val btnScheduleRecalibration = view.findViewById<TextView>(R.id.btn_schedule_recalibration)
        val etMax = view.findViewById<EditText>(R.id.et_ex_max)
        val etStartPct = view.findViewById<EditText>(R.id.et_ex_start_pct)
        val etDirectStart = view.findViewById<EditText>(R.id.et_ex_direct_start)
        val etSets = view.findViewById<EditText>(R.id.et_ex_sets)
        val etStep = view.findViewById<EditText>(R.id.et_ex_step)
        val etStreakReq = view.findViewById<EditText>(R.id.et_ex_streak_req)
        val etEasyPct = view.findViewById<EditText>(R.id.et_ex_easy_pct)
        val etCurrentTarget = view.findViewById<EditText>(R.id.et_ex_current_target)
        val btnRecalc = view.findViewById<TextView>(R.id.btn_recalc_start_target)
        val swPyramid = view.findViewById<Switch>(R.id.sw_ex_pyramid)
        val etPyramidDrop = view.findViewById<EditText>(R.id.et_ex_pyramid_drop)
        val etRestSec = view.findViewById<EditText>(R.id.et_ex_rest_sec)
        val etWeightKg = view.findViewById<EditText>(R.id.et_ex_weight_kg)
        val tvError = view.findViewById<TextView>(R.id.tv_ex_editor_error)

        // Apply active theme colors to editor labels, inputs, switches & buttons
        ThemeManager.styleStaticLabels(view, c)
        view.findViewById<TextView>(R.id.tv_ex_progression_header)?.setTextColor(c.accent)
        for (et in listOf(etName, etNote, etMax, etStartPct, etDirectStart, etSets, etStep, etStreakReq, etEasyPct, etCurrentTarget, etPyramidDrop, etRestSec, etWeightKg)) {
            et.background = ThemeManager.inputBg(context, c)
            et.setTextColor(c.textPrimary)
            et.setHintTextColor(c.textMuted)
        }
        spinnerType.background = ThemeManager.inputBg(context, c)
        ThemeManager.tintSwitch(swEnabled, c)
        ThemeManager.tintSwitch(swReminder, c)
        ThemeManager.tintSwitch(swCalibration, c)
        ThemeManager.tintSwitch(swPyramid, c)
        tvCalibrationHint.setTextColor(c.textSecondary)
        btnScheduleRecalibration.background = ThemeManager.pillOutlineBg(context, c)
        btnScheduleRecalibration.setTextColor(c.accent)
        btnPickTime.background = ThemeManager.pillOutlineBg(context, c)
        btnPickTime.setTextColor(c.accent)
        btnRecalc.background = ThemeManager.pillOutlineBg(context, c)
        btnRecalc.setTextColor(c.accent)
        tvError.setTextColor(c.missedAccent)

        val types = ExerciseType.values()
        val adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            types.map { it.labelUa }
        )
        spinnerType.adapter = adapter

        val base = existing ?: template?.copy(
            id = "${template.id}_${UUID.randomUUID().toString().take(4)}",
            needsCalibration = true
        ) ?: Exercise(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = "",
            note = "",
            type = ExerciseType.REPS,
            enabled = true,
            days = setOf(1, 4),
            optionalDays = emptySet(),
            reminderTime = "18:00",
            reminderEnabled = true,
            comfortableMax = 15,
            startPercent = 65,
            directStartValue = null,
            sets = 2,
            progressionStep = 1,
            successStreakToProgress = 2,
            easyDayReductionPercent = 25,
            currentTarget = 10,
            consecutiveSuccesses = 0,
            needsCalibration = true
        )

        etName.setText(base.name)
        etNote.setText(base.note)
        spinnerType.setSelection(types.indexOf(base.type).coerceAtLeast(0))
        swEnabled.isChecked = base.enabled
        swReminder.isChecked = base.reminderEnabled
        swCalibration.isChecked = base.needsCalibration
        var selectedTime = base.reminderTime
        btnPickTime.text = selectedTime

        fun updateCalibrationButtons() {
            val isEditingCalibrated = existing != null && !swCalibration.isChecked
            btnScheduleRecalibration.visibility = if (isEditingCalibrated) View.VISIBLE else View.GONE
            tvCalibrationHint.visibility = if (swCalibration.isChecked) View.VISIBLE else View.GONE
        }
        swCalibration.setOnCheckedChangeListener { _, _ -> updateCalibrationButtons() }
        btnScheduleRecalibration.setOnClickListener {
            swCalibration.isChecked = true
            updateCalibrationButtons()
            Toast.makeText(context, I18n.tr(
                "Новий замір максимуму заплановано на наступне виконання",
                "New max test scheduled for next session",
                "Nowy test maks. zaplanowany na kolejną sesję",
                "Neuer Max-Test für die nächste Einheit geplant",
                "Nuevo test máx. programado para la próxima sesión",
                "Novo teste de máximo agendado para a próxima sessão"
            ), Toast.LENGTH_SHORT).show()
        }
        updateCalibrationButtons()

        etMax.setText(base.comfortableMax.toString())
        etStartPct.setText(base.startPercent.toString())
        etDirectStart.setText(base.directStartValue?.toString() ?: "")
        etSets.setText(base.sets.toString())
        etStep.setText(base.progressionStep.toString())
        etStreakReq.setText(base.successStreakToProgress.toString())
        etEasyPct.setText(base.easyDayReductionPercent.toString())
        etCurrentTarget.setText(base.currentTarget.toString())
        swPyramid.isChecked = base.pyramidEnabled
        etPyramidDrop.setText(base.pyramidDropPercent.toString())
        etRestSec.setText(base.restSeconds.toString())
        etWeightKg.setText(base.weightKg?.takeIf { it > 0.0 }?.let { Exercise.formatWeightKg(it) } ?: "")

        val selectedMainDays = base.days.toMutableSet()
        val selectedOptDays = (base.optionalDays - base.days).toMutableSet()

        fun renderDayChips() {
            llMainDays.removeAllViews()
            llOptionalDays.removeAllViews()
            val dp4 = UiHelpers.dp(context, 4)
            val dp36 = UiHelpers.dp(context, 36)
            val radius = UiHelpers.dp(context, 10).toFloat()

            val accent = c.accent
            val onAccent = c.onAccent
            val optText = c.optionalText
            val optSoft = c.optionalSoft
            val border = c.border
            val surface = c.surfaceSubtle
            val secondary = c.textSecondary

            for (d in 1..7) {
                val label = DayNamesUa.shortNames[d] ?: ""

                // Main day chip
                val mainChip = TextView(context).apply {
                    text = label
                    textSize = 12f
                    gravity = Gravity.CENTER
                    val active = selectedMainDays.contains(d)
                    setTextColor(if (active) onAccent else secondary)
                    background = if (active) {
                        UiHelpers.roundedBg(accent, radius)
                    } else {
                        UiHelpers.roundedBg(surface, radius, border, UiHelpers.dp(context, 1))
                    }
                    layoutParams = LinearLayout.LayoutParams(0, dp36, 1f).apply {
                        setMargins(dp4 / 2, 0, dp4 / 2, 0)
                    }
                    setOnClickListener {
                        if (selectedMainDays.contains(d)) {
                            selectedMainDays.remove(d)
                        } else {
                            selectedMainDays.add(d)
                            selectedOptDays.remove(d)
                        }
                        renderDayChips()
                    }
                }
                llMainDays.addView(mainChip)

                // Optional day chip
                val optChip = TextView(context).apply {
                    text = label
                    textSize = 12f
                    gravity = Gravity.CENTER
                    val active = selectedOptDays.contains(d)
                    setTextColor(if (active) optText else secondary)
                    background = if (active) {
                        UiHelpers.roundedBg(optSoft, radius, optText, UiHelpers.dp(context, 1))
                    } else {
                        UiHelpers.roundedBg(surface, radius, border, UiHelpers.dp(context, 1))
                    }
                    layoutParams = LinearLayout.LayoutParams(0, dp36, 1f).apply {
                        setMargins(dp4 / 2, 0, dp4 / 2, 0)
                    }
                    setOnClickListener {
                        if (selectedOptDays.contains(d)) {
                            selectedOptDays.remove(d)
                        } else {
                            selectedOptDays.add(d)
                            selectedMainDays.remove(d)
                        }
                        renderDayChips()
                    }
                }
                llOptionalDays.addView(optChip)
            }
        }
        renderDayChips()

        btnPickTime.setOnClickListener {
            val parts = selectedTime.split(":")
            val initH = parts.getOrNull(0)?.toIntOrNull() ?: 18
            val initM = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val tp = TimePickerDialog(context, { _, h, m ->
                selectedTime = String.format(Locale.US, "%02d:%02d", h, m)
                btnPickTime.text = selectedTime
            }, initH, initM, true)
            tp.setOnShowListener { ThemeManager.styleDialog(tp, c) }
            tp.show()
        }

        btnRecalc.setOnClickListener {
            val maxVal = etMax.text.toString().trim().toIntOrNull() ?: 10
            val pctVal = etStartPct.text.toString().trim().toIntOrNull() ?: 65
            val directVal = etDirectStart.text.toString().trim().toIntOrNull()
            val computed = Exercise.calculateStartTarget(maxVal, pctVal, directVal)
            etCurrentTarget.setText(computed.toString())
            Toast.makeText(context, I18n.tr(
                "Розрахована стартова норма: $computed",
                "Calculated starting target: $computed",
                "Obliczony cel startowy: $computed",
                "Berechnetes Startziel: $computed",
                "Meta inicial calculada: $computed",
                "Meta inicial calculada: $computed"
            ), Toast.LENGTH_SHORT).show()
        }

        val builder = AlertDialog.Builder(context)
            .setTitle(
                if (existing == null) I18n.tr("Нова вправа", "New exercise", "Nowe ćwiczenie", "Neue Übung", "Nuevo ejercicio", "Novo exercício")
                else I18n.tr("Редагувати вправу", "Edit exercise", "Edytuj ćwiczenie", "Übung bearbeiten", "Editar ejercicio", "Editar exercício")
            )
            .setView(view)
            .setPositiveButton(I18n.tr("Зберегти", "Save", "Zapisz", "Speichern", "Guardar", "Salvar"), null)
            .setNegativeButton(I18n.tr("Скасувати", "Cancel", "Anuluj", "Abbrechen", "Cancelar", "Cancelar"), null)

        if (existing != null && onDelete != null) {
            builder.setNeutralButton(I18n.tr("Видалити", "Delete", "Usuń", "Löschen", "Eliminar", "Excluir")) { _, _ ->
                val confirm = AlertDialog.Builder(context)
                    .setTitle(I18n.tr("Видалити вправу?", "Delete exercise?", "Usunąć ćwiczenie?", "Übung löschen?", "¿Eliminar ejercicio?", "Excluir exercício?"))
                    .setMessage(I18n.tr(
                        "«${existing.name}» буде прибрано з плану. Історія минулих днів збережеться.",
                        "«${existing.name}» will be removed from your plan. Past history will be kept.",
                        "«${existing.name}» zostanie usunięte z planu. Historia z przeszłości pozostanie.",
                        "«${existing.name}» wird aus dem Plan entfernt. Bisherige Einträge bleiben erhalten.",
                        "«${existing.name}» se quitará de tu plan. El historial se conservará.",
                        "«${existing.name}» será removido do plano. O histórico será mantido."
                    ))
                    .setPositiveButton(I18n.tr("Видалити", "Delete", "Usuń", "Löschen", "Eliminar", "Excluir")) { _, _ -> onDelete.invoke(existing) }
                    .setNegativeButton(I18n.tr("Скасувати", "Cancel", "Anuluj", "Abbrechen", "Cancelar", "Cancelar"), null)
                    .create()
                confirm.setOnShowListener { ThemeManager.styleDialog(confirm, c) }
                confirm.show()
            }
        }

        val dialog = builder.create()
        dialog.setOnShowListener {
            ThemeManager.styleDialog(dialog, c)
            val saveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveBtn.setOnClickListener {
                val name = etName.text.toString().trim()
                if (name.isEmpty()) {
                    tvError.text = I18n.tr(
                        "Введіть назву вправи.", "Enter an exercise name.", "Wpisz nazwę ćwiczenia.", "Gib einen Übungsnamen ein.", "Introduce el nombre del ejercicio.", "Digite o nome do exercício."
                    )
                    tvError.visibility = View.VISIBLE
                    return@setOnClickListener
                }

                val maxVal = etMax.text.toString().trim().toIntOrNull()
                if (maxVal == null || maxVal !in 1..10000) {
                    tvError.text = I18n.tr(
                        "Комфортний максимум має бути числом від 1 до 10000.",
                        "Comfortable max must be between 1 and 10000.",
                        "Komfortowe maksimum musi być od 1 do 10000.",
                        "Angenehmes Maximum muss zwischen 1 und 10000 liegen.",
                        "El máximo cómodo debe estar entre 1 y 10000.",
                        "O máximo confortável deve estar entre 1 e 10000."
                    )
                    tvError.visibility = View.VISIBLE
                    return@setOnClickListener
                }

                val startPct = etStartPct.text.toString().trim().toIntOrNull()
                if (startPct == null || startPct !in 10..100) {
                    tvError.text = I18n.tr(
                        "Стартовий відсоток має бути від 10 до 100.",
                        "Start percentage must be between 10 and 100.",
                        "Procent startowy musi wynosić od 10 do 100.",
                        "Startprozentsatz muss zwischen 10 und 100 liegen.",
                        "El porcentaje inicial debe estar entre 10 y 100.",
                        "A porcentagem inicial deve estar entre 10 e 100."
                    )
                    tvError.visibility = View.VISIBLE
                    return@setOnClickListener
                }

                val directRaw = etDirectStart.text.toString().trim()
                val directStart = if (directRaw.isEmpty()) {
                    null
                } else {
                    val v = directRaw.toIntOrNull()
                    if (v == null || v <= 0) {
                        tvError.text = I18n.tr(
                            "Пряме стартове значення має бути > 0 або порожнім.",
                            "Direct start value must be > 0 or empty.",
                            "Bezpośrednia wartość startowa musi być > 0 lub pusta.",
                            "Direkter Startwert muss > 0 oder leer sein.",
                            "El valor inicial directo debe ser > 0 o vacío.",
                            "O valor inicial direto deve ser > 0 ou vazio."
                        )
                        tvError.visibility = View.VISIBLE
                        return@setOnClickListener
                    }
                    v
                }

                val sets = etSets.text.toString().trim().toIntOrNull()
                if (sets == null || sets !in 1..20) {
                    tvError.text = I18n.tr(
                        "Кількість підходів має бути від 1 до 20.",
                        "Number of sets must be between 1 and 20.",
                        "Liczba serii musi wynosić od 1 do 20.",
                        "Anzahl Sätze muss zwischen 1 und 20 liegen.",
                        "El número de series debe estar entre 1 y 20.",
                        "O número de séries deve estar entre 1 e 20."
                    )
                    tvError.visibility = View.VISIBLE
                    return@setOnClickListener
                }

                val step = etStep.text.toString().trim().toIntOrNull()
                if (step == null || step !in 1..1000) {
                    tvError.text = I18n.tr(
                        "Крок збільшення має бути від 1 до 1000.",
                        "Progression step must be between 1 and 1000.",
                        "Krok progresji musi wynosić od 1 do 1000.",
                        "Steigerungsschritt muss zwischen 1 und 1000 liegen.",
                        "El paso de progresión debe estar entre 1 y 1000.",
                        "O passo de progressão deve estar entre 1 e 1000."
                    )
                    tvError.visibility = View.VISIBLE
                    return@setOnClickListener
                }

                val streakReq = etStreakReq.text.toString().trim().toIntOrNull()
                if (streakReq == null || streakReq !in 1..30) {
                    tvError.text = I18n.tr(
                        "Умова збільшення (поспіль) має бути від 1 до 30.",
                        "Streak to progress must be between 1 and 30.",
                        "Seria do progresji musi wynosić od 1 do 30.",
                        "Serie für Steigerung muss zwischen 1 und 30 liegen.",
                        "La racha para subir debe estar entre 1 y 30.",
                        "A sequência para subir deve estar entre 1 e 30."
                    )
                    tvError.visibility = View.VISIBLE
                    return@setOnClickListener
                }

                val easyPct = etEasyPct.text.toString().trim().toIntOrNull()
                if (easyPct == null || easyPct !in 5..70) {
                    tvError.text = I18n.tr(
                        "Зменшення в легкий день має бути від 5% до 70%.",
                        "Easy day reduction must be between 5% and 70%.",
                        "Redukcja w lekki dzień musi wynosić od 5% do 70%.",
                        "Reduzierung am leichten Tag muss zwischen 5% und 70% liegen.",
                        "La reducción en día suave debe estar entre 5% y 70%.",
                        "A redução no dia leve deve estar entre 5% e 70%."
                    )
                    tvError.visibility = View.VISIBLE
                    return@setOnClickListener
                }

                val pyramidDrop = etPyramidDrop.text.toString().trim().toIntOrNull()
                if (pyramidDrop == null || pyramidDrop !in 5..40) {
                    tvError.text = I18n.tr(
                        "Спад піраміди має бути від 5% до 40%.",
                        "Pyramid drop must be between 5% and 40%.",
                        "Spadek piramidy musi wynosić od 5% do 40%.",
                        "Pyramidenabfall muss zwischen 5% und 40% liegen.",
                        "La caída de pirámide debe estar entre 5% y 40%.",
                        "A queda da pirâmide deve estar entre 5% e 40%."
                    )
                    tvError.visibility = View.VISIBLE
                    return@setOnClickListener
                }

                val restSec = etRestSec.text.toString().trim().toIntOrNull()
                if (restSec == null || restSec !in 0..600) {
                    tvError.text = I18n.tr(
                        "Відпочинок між підходами має бути від 0 до 600 сек.",
                        "Rest between sets must be between 0 and 600 sec.",
                        "Przerwa między seriami musi wynosić od 0 do 600 s.",
                        "Pause zwischen Sätzen muss zwischen 0 und 600 Sek. liegen.",
                        "El descanso entre series debe estar entre 0 y 600 seg.",
                        "O descanso entre séries deve estar entre 0 e 600 seg."
                    )
                    tvError.visibility = View.VISIBLE
                    return@setOnClickListener
                }

                val weightRaw = etWeightKg.text.toString().trim().replace(',', '.')
                val weightKg = if (weightRaw.isEmpty()) {
                    null
                } else {
                    val w = weightRaw.toDoubleOrNull()
                    if (w == null || w < 0.0 || w > 500.0) {
                        tvError.text = I18n.tr(
                            "Додаткова вага має бути від 0 до 500 кг (або порожньо).",
                            "Added weight must be between 0 and 500 kg (or empty).",
                            "Dodatkowy ciężar musi być od 0 do 500 kg (lub pusty).",
                            "Zusatzgewicht muss zwischen 0 und 500 kg liegen (oder leer).",
                            "El peso adicional debe estar entre 0 y 500 kg (o vacío).",
                            "A carga adicional deve estar entre 0 e 500 kg (ou vazia)."
                        )
                        tvError.visibility = View.VISIBLE
                        return@setOnClickListener
                    }
                    if (w == 0.0) null else w
                }

                val currentTargetInput = etCurrentTarget.text.toString().trim().toIntOrNull()
                val finalCurrentTarget = if (currentTargetInput != null && currentTargetInput >= 1) {
                    // If creating a new exercise and user didn't manually change currentTarget from default 10, recompute
                    if (existing == null && currentTargetInput == 10 &&
                        (maxVal != 15 || startPct != 65 || directStart != null)
                    ) {
                        Exercise.calculateStartTarget(maxVal, startPct, directStart)
                    } else {
                        currentTargetInput
                    }
                } else {
                    Exercise.calculateStartTarget(maxVal, startPct, directStart)
                }

                val selectedType = types[spinnerType.selectedItemPosition.coerceIn(0, types.lastIndex)]

                val saved = base.copy(
                    name = name,
                    note = etNote.text.toString().trim(),
                    type = selectedType,
                    enabled = swEnabled.isChecked,
                    days = selectedMainDays.toSet(),
                    optionalDays = (selectedOptDays - selectedMainDays).toSet(),
                    reminderTime = selectedTime,
                    reminderEnabled = swReminder.isChecked,
                    comfortableMax = maxVal,
                    startPercent = startPct,
                    directStartValue = directStart,
                    sets = sets,
                    progressionStep = step,
                    successStreakToProgress = streakReq,
                    easyDayReductionPercent = easyPct,
                    currentTarget = finalCurrentTarget,
                    consecutiveSuccesses = if (swCalibration.isChecked && existing?.needsCalibration == false) 0 else base.consecutiveSuccesses,
                    needsCalibration = swCalibration.isChecked,
                    pyramidEnabled = swPyramid.isChecked,
                    pyramidDropPercent = pyramidDrop,
                    restSeconds = restSec,
                    weightKg = weightKg
                )

                onSave(saved)
                dialog.dismiss()
            }
        }
        dialog.show()
    }
}
