package ua.softstep.tracker.ui

import android.app.AlertDialog
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.CountDownTimer
import android.view.LayoutInflater
import android.widget.ProgressBar
import android.widget.TextView
import ua.softstep.tracker.R
import java.util.Locale

class TimerDialog(
    private val context: Context,
    private val exerciseName: String,
    private val targetSeconds: Int,
    private val currentCompletedSets: Int,
    private val plannedSets: Int,
    private val onCountSet: () -> Unit
) {
    private var timer: CountDownTimer? = null
    private var totalMillis: Long = (targetSeconds.coerceAtLeast(1) * 1000L)
    private var remainingMillis: Long = totalMillis
    private var isRunning: Boolean = false
    private var dialog: AlertDialog? = null

    fun show() {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_timer, null)
        val c = ThemeManager.resolve(context)
        view.findViewById<android.view.View>(R.id.timer_root).setBackgroundColor(c.surface)

        val tvName = view.findViewById<TextView>(R.id.timer_exercise_name)
        val tvSubtitle = view.findViewById<TextView>(R.id.timer_subtitle)
        val tvDisplay = view.findViewById<TextView>(R.id.timer_display)
        val progress = view.findViewById<ProgressBar>(R.id.timer_progress)
        val btnReset = view.findViewById<TextView>(R.id.btn_timer_reset)
        val btnToggle = view.findViewById<TextView>(R.id.btn_timer_toggle)
        val btnCountSet = view.findViewById<TextView>(R.id.btn_timer_count_set)

        tvName.setTextColor(c.textPrimary)
        tvSubtitle.setTextColor(c.textSecondary)
        tvDisplay.setTextColor(c.accent)
        ThemeManager.applyProgressBar(progress, c)
        btnReset.background = ThemeManager.pillOutlineBg(context, c)
        btnReset.setTextColor(c.textPrimary)
        btnToggle.background = ThemeManager.pillPrimaryBg(context, c)
        btnToggle.setTextColor(c.onAccent)
        btnCountSet.background = ThemeManager.pillDoneBg(context, c)
        btnCountSet.setTextColor(c.accent)

        tvName.text = exerciseName
        tvSubtitle.text = "Ціль підходу: $targetSeconds сек · Підхід ${minOf(currentCompletedSets + 1, plannedSets)} з $plannedSets"

        fun updateUi() {
            val sec = ((remainingMillis + 999L) / 1000L).coerceAtLeast(0L)
            val m = sec / 60
            val s = sec % 60
            tvDisplay.text = String.format(Locale.US, "%02d:%02d", m, s)
            val ratio = if (totalMillis > 0) ((remainingMillis * 1000L) / totalMillis).toInt() else 0
            progress.progress = ratio.coerceIn(0, 1000)
            btnToggle.text = when {
                isRunning -> "Пауза"
                remainingMillis <= 0L -> "Заново"
                remainingMillis < totalMillis -> "Продовжити"
                else -> "Старт"
            }
        }

        fun stopTimer() {
            timer?.cancel()
            timer = null
            isRunning = false
        }

        fun startTimer() {
            if (remainingMillis <= 0L) {
                remainingMillis = totalMillis
            }
            stopTimer()
            isRunning = true
            updateUi()
            timer = object : CountDownTimer(remainingMillis, 100L) {
                override fun onTick(millisUntilFinished: Long) {
                    remainingMillis = millisUntilFinished
                    updateUi()
                }

                override fun onFinish() {
                    remainingMillis = 0L
                    isRunning = false
                    updateUi()
                    UiHelpers.vibrateGentle(context, 300L)
                    playGentleFinishTone()
                    onCountSet()
                    dialog?.dismiss()
                }
            }.start()
        }

        btnToggle.setOnClickListener {
            if (isRunning) {
                stopTimer()
                updateUi()
            } else {
                startTimer()
            }
        }

        btnReset.setOnClickListener {
            stopTimer()
            remainingMillis = totalMillis
            updateUi()
        }

        btnCountSet.setOnClickListener {
            stopTimer()
            onCountSet()
            dialog?.dismiss()
        }

        updateUi()

        dialog = AlertDialog.Builder(context)
            .setView(view)
            .setNegativeButton("Закрити") { d, _ ->
                stopTimer()
                d.dismiss()
            }
            .setOnDismissListener { stopTimer() }
            .create()

        dialog?.setOnShowListener { dialog?.let { d -> ThemeManager.styleDialog(d, c) } }
        dialog?.show()
    }

    private fun playGentleFinishTone() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 220)
        } catch (_: Exception) {
            // Ignore if audio unavailable
        }
    }
}
