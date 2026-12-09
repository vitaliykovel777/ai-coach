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
        tvInputLabel.text = "Ваш комфортний максимум (${exercise.type.unitShortUa})"
        tvInputLabel.setTextColor(c.textSecondary)
        etMax.background = ThemeManager.inputBg(context, c)
        etMax.setTextColor(c.textPrimary)
        etMax.setHintTextColor(c.textMuted)
        etMax.hint = if (exercise.type.isTimed) "Наприклад, 45" else "Наприклад, 12"
        tvPreview.setTextColor(c.accent)
        tvError.setTextColor(c.missedAccent)

        fun updatePreview() {
            val v = etMax.text.toString().trim().toIntOrNull()
            if (v != null && v > 0) {
                val nextTarget = Exercise.calculateStartTarget(v, exercise.startPercent, null)
                tvPreview.text = "Сьогодні зарахується: ${exercise.formatValue(v)}\n" +
                    "Робоча норма далі (${exercise.startPercent}%): ${exercise.formatNorm(nextTarget, exercise.sets)}"
                tvError.visibility = View.GONE
            } else {
                tvPreview.text = "Введіть число, щоб побачити розрахунок робочої норми (${exercise.startPercent}% від максимуму)."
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
                    swRunning -> "Стоп"
                    swAccumulatedMs > 0L -> "Продовжити"
                    else -> "Старт"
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
            .setPositiveButton("Зарахувати", null)
            .setNegativeButton("Скасувати", null)
            .setOnDismissListener { stopStopwatch() }
            .create()

        dialog.setOnShowListener {
            ThemeManager.styleDialog(dialog, c)
            val okBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            okBtn.setOnClickListener {
                stopStopwatch()
                val raw = etMax.text.toString().trim().toIntOrNull()
                if (raw == null || raw !in 1..10000) {
                    tvError.text = "Введіть коректне число від 1 до 10000."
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
