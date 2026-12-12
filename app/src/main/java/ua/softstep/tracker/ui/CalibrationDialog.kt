package ua.softstep.tracker.ui

import android.app.AlertDialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.TextView
import ua.softstep.tracker.R
import ua.softstep.tracker.model.Exercise
import java.util.Locale

class CalibrationDialog(
    private val context: Context,
    private val exercise: Exercise,
    private val onConfirmMax: (measuredMax: Int) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var swRunning = false
    private var swStartRealtime = 0L
    private var swAccumulatedMs = 0L
    private var swRunnable: Runnable? = null

    fun show() {
        val c = ThemeManager.resolve(context)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_calibration, null)

        val tvBadge = view.findViewById<TextView>(R.id.cal_badge)
        val tvName = view.findViewById<TextView>(R.id.cal_exercise_name)
        val tvHint = view.findViewById<TextView>(R.id.cal_hint)
        val swBox = view.findViewById<View>(R.id.cal_stopwatch_box)
        val tvSwLabel = view.findViewById<TextView>(R.id.cal_stopwatch_label)
        val tvSwDisplay = view.findViewById<TextView>(R.id.cal_stopwatch_display)
        val btnSwReset = view.findViewById<TextView>(R.id.btn_cal_sw_reset)
        val btnSwToggle = view.findViewById<TextView>(R.id.btn_cal_sw_toggle)
        val tvInputLabel = view.findViewById<TextView>(R.id.cal_input_label)
        val etMax = view.findViewById<EditText>(R.id.et_cal_max)
        val tvPreview = view.findViewById<TextView>(R.id.tv_cal_preview)
        val tvError = view.findViewById<TextView>(R.id.tv_cal_error)

        tvBadge.setTextColor(c.accent)
        tvName.text = exercise.name
        tvName.setTextColor(c.textPrimary)
        tvHint.setTextColor(c.textSecondary)
        tvInputLabel.text = I18n.tr(
            "Ваш комфортний максимум (${exercise.type.unitShortUa})",
            "Your comfortable max (${exercise.type.unitShortUa})",
            "Twoje komfortowe maksimum (${exercise.type.unitShortUa})",
            "Dein angenehmes Maximum (${exercise.type.unitShortUa})",
            "Tu máximo cómodo (${exercise.type.unitShortUa})",
            "Seu máximo confortável (${exercise.type.unitShortUa})"
        )
        tvInputLabel.setTextColor(c.textSecondary)
        etMax.background = ThemeManager.inputBg(context, c)
        etMax.setTextColor(c.textPrimary)
        etMax.setHintTextColor(c.textMuted)
        etMax.hint = if (exercise.type.isTimed) {
            I18n.tr("Наприклад, 45", "e.g. 45", "np. 45", "z. B. 45", "ej. 45", "ex. 45")
        } else {
            I18n.tr("Наприклад, 12", "e.g. 12", "np. 12", "z. B. 12", "ej. 12", "ex. 12")
        }
        tvPreview.setTextColor(c.accent)
        tvError.setTextColor(c.missedAccent)

        fun updatePreview() {
            val v = etMax.text.toString().trim().toIntOrNull()
            if (v != null && v > 0) {
                val nextTarget = Exercise.calculateStartTarget(v, exercise.startPercent, null)
                tvPreview.text = I18n.tr(
                    "Сьогодні зарахується: ${exercise.formatValue(v)}\nРобоча норма далі (${exercise.startPercent}%): ${exercise.formatNorm(nextTarget, exercise.sets)}",
                    "Counted today: ${exercise.formatValue(v)}\nWorking target next (${exercise.startPercent}%): ${exercise.formatNorm(nextTarget, exercise.sets)}",
                    "Zaliczono dziś: ${exercise.formatValue(v)}\nCel roboczy dalej (${exercise.startPercent}%): ${exercise.formatNorm(nextTarget, exercise.sets)}",
                    "Heute gezählt: ${exercise.formatValue(v)}\nArbeitsziel danach (${exercise.startPercent}%): ${exercise.formatNorm(nextTarget, exercise.sets)}",
                    "Contado hoy: ${exercise.formatValue(v)}\nMeta de trabajo (${exercise.startPercent}%): ${exercise.formatNorm(nextTarget, exercise.sets)}",
                    "Contado hoje: ${exercise.formatValue(v)}\nPróxima meta (${exercise.startPercent}%): ${exercise.formatNorm(nextTarget, exercise.sets)}"
                )
                tvError.visibility = View.GONE
            } else {
                tvPreview.text = I18n.tr(
                    "Введіть число, щоб побачити розрахунок робочої норми (${exercise.startPercent}% від максимуму).",
                    "Enter a number to preview your working target (${exercise.startPercent}% of max).",
                    "Wpisz liczbę, aby zobaczyć wyliczony cel roboczy (${exercise.startPercent}% maksimum).",
                    "Gib eine Zahl ein, um dein Arbeitsziel (${exercise.startPercent}% vom Max) zu sehen.",
                    "Introduce un número para ver tu meta de trabajo (${exercise.startPercent}% del máx.).",
                    "Digite um número para ver sua meta de trabalho (${exercise.startPercent}% do máx.)."
                )
            }
        }

        etMax.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updatePreview()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        fun stopStopwatch() {
            if (swRunning) {
                swAccumulatedMs += SystemClock.elapsedRealtime() - swStartRealtime
                swRunning = false
            }
            swRunnable?.let { handler.removeCallbacks(it) }
            swRunnable = null
        }

        if (exercise.type.isTimed) {
            swBox.visibility = View.VISIBLE
            swBox.background = ThemeManager.cardBg(context, c)
            tvSwLabel.setTextColor(c.textSecondary)
            tvSwDisplay.setTextColor(c.accent)
            btnSwReset.background = ThemeManager.pillOutlineBg(context, c)
            btnSwReset.setTextColor(c.textPrimary)
            btnSwToggle.background = ThemeManager.pillPrimaryBg(context, c)
            btnSwToggle.setTextColor(c.onAccent)

            fun currentElapsedMs(): Long {
                return if (swRunning) {
                    swAccumulatedMs + (SystemClock.elapsedRealtime() - swStartRealtime)
                } else {
                    swAccumulatedMs
                }
            }

            fun updateStopwatchUi() {
                val totalSec = (currentElapsedMs() / 1000L).coerceAtLeast(0L)
                val m = totalSec / 60
                val s = totalSec % 60
                tvSwDisplay.text = String.format(Locale.US, "%02d:%02d", m, s)
                btnSwToggle.text = when {
                    swRunning -> I18n.tr("Стоп", "Stop", "Stop", "Stopp", "Parar", "Parar")
                    swAccumulatedMs > 0L -> I18n.tr("Продовжити", "Resume", "Wznów", "Weiter", "Seguir", "Continuar")
                    else -> I18n.tr("Старт", "Start", "Start", "Start", "Iniciar", "Iniciar")
                }
            }

            val tick = object : Runnable {
                override fun run() {
                    updateStopwatchUi()
                    if (swRunning) {
                        handler.postDelayed(this, 200L)
                    }
                }
            }

            btnSwToggle.setOnClickListener {
                if (swRunning) {
                    stopStopwatch()
                    updateStopwatchUi()
                    val sec = (swAccumulatedMs / 1000L).toInt().coerceAtLeast(1)
                    etMax.setText(sec.toString())
                    etMax.setSelection(etMax.text.length)
                    UiHelpers.vibrateGentle(context, 120L)
                } else {
                    swRunning = true
                    swStartRealtime = SystemClock.elapsedRealtime()
                    swRunnable = tick
                    handler.post(tick)
                    updateStopwatchUi()
                }
            }

            btnSwReset.setOnClickListener {
                stopStopwatch()
                swAccumulatedMs = 0L
                updateStopwatchUi()
            }

            updateStopwatchUi()
        }

        updatePreview()

        val dialog = AlertDialog.Builder(context)
            .setView(view)
            .setPositiveButton(I18n.tr("Зарахувати", "Save max", "Zapisz", "Zählen", "Guardar", "Salvar"), null)
            .setNegativeButton(I18n.tr("Скасувати", "Cancel", "Anuluj", "Abbrechen", "Cancelar", "Cancelar"), null)
            .setOnDismissListener { stopStopwatch() }
            .create()

        dialog.setOnShowListener {
            ThemeManager.styleDialog(dialog, c)
            val okBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            okBtn.setOnClickListener {
                stopStopwatch()
                val raw = etMax.text.toString().trim().toIntOrNull()
                if (raw == null || raw !in 1..10000) {
                    tvError.text = I18n.tr(
                        "Введіть коректне число від 1 до 10000.",
                        "Enter a valid number from 1 to 10000.",
                        "Wpisz poprawną liczbę od 1 do 10000.",
                        "Gib eine gültige Zahl zwischen 1 und 10000 ein.",
                        "Introduce un número válido entre 1 y 10000.",
                        "Digite um número válido entre 1 e 10000."
                    )
                    tvError.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                onConfirmMax(raw)
                dialog.dismiss()
            }
        }
        dialog.show()
    }
}
