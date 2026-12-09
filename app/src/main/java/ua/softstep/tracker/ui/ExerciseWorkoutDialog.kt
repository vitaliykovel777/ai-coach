package ua.softstep.tracker.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.CountDownTimer
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AppRepository
import java.time.LocalDate
import java.util.Locale

class ExerciseWorkoutDialog(
    private val context: Context,
    private val repository: AppRepository,
    private val exerciseId: String,
    private val onStateChanged: () -> Unit
) {
    private var timer: CountDownTimer? = null
    private var timerRunning = false
    private var timerTotalMs = 0L
    private var timerRemainingMs = 0L
    private var lastTimerTargetSec = -1
    private var dialog: AlertDialog? = null

    fun show() {
        val c = ThemeManager.resolve(context)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_exercise_workout, null)

        val tvBadge = view.findViewById<TextView>(R.id.wd_badge)
        val tvTime = view.findViewById<TextView>(R.id.wd_time)
        val tvTitle = view.findViewById<TextView>(R.id.wd_title)
        val tvNote = view.findViewById<TextView>(R.id.wd_note)
        val normBox = view.findViewById<View>(R.id.wd_norm_box)
        val tvNormValue = view.findViewById<TextView>(R.id.wd_norm_value)
        val tvProgressHint = view.findViewById<TextView>(R.id.wd_progress_hint)
        val tvSetsLabel = view.findViewById<TextView>(R.id.wd_sets_label)
        val setsContainer = view.findViewById<LinearLayout>(R.id.wd_sets_container)

        val timerBox = view.findViewById<View>(R.id.wd_timer_box)
        val tvTimerLabel = view.findViewById<TextView>(R.id.wd_timer_label)
        val tvTimerDisplay = view.findViewById<TextView>(R.id.wd_timer_display)
        val timerProgress = view.findViewById<ProgressBar>(R.id.wd_timer_progress)
        val btnTimerReset = view.findViewById<TextView>(R.id.btn_wd_timer_reset)
        val btnTimerToggle = view.findViewById<TextView>(R.id.btn_wd_timer_toggle)
        val btnTimerCountSet = view.findViewById<TextView>(R.id.btn_wd_timer_count_set)

        val btnCompleteAll = view.findViewById<TextView>(R.id.btn_wd_complete_all)
        val btnHardRollback = view.findViewById<TextView>(R.id.btn_wd_hard_rollback)

        fun stopTimer() {
            timer?.cancel()
            timer = null
            timerRunning = false
        }

        fun updateTimerDisplay() {
            val sec = ((timerRemainingMs + 999L) / 1000L).coerceAtLeast(0L)
            val m = sec / 60
            val s = sec % 60
            tvTimerDisplay.text = String.format(Locale.US, "%02d:%02d", m, s)
            val ratio = if (timerTotalMs > 0L) ((timerRemainingMs * 1000L) / timerTotalMs).toInt() else 0
            timerProgress.progress = ratio.coerceIn(0, 1000)
            btnTimerToggle.text = when {
                timerRunning -> "Пауза"
                timerRemainingMs <= 0L -> "Заново"
                timerRemainingMs < timerTotalMs -> "Продовжити"
                else -> "Старт"
            }
        }

        fun startTimer(onCompleted: () -> Unit) {
            if (timerRemainingMs <= 0L) {
                timerRemainingMs = timerTotalMs
            }
            stopTimer()
            timerRunning = true
            updateTimerDisplay()
            timer = object : CountDownTimer(timerRemainingMs, 100L) {
                override fun onTick(millisUntilFinished: Long) {
                    timerRemainingMs = millisUntilFinished
                    updateTimerDisplay()
                }

                override fun onFinish() {
                    timerRemainingMs = 0L
                    timerRunning = false
                    updateTimerDisplay()
                    UiHelpers.vibrateGentle(context, 300L)
                    playFinishTone()
                    onCompleted()
                }
            }.start()
        }

        fun bind() {
            val today = LocalDate.now()
            val summary = repository.getTodaySummary(today)
            val item = (summary.requiredItems + summary.optionalItems)
                .firstOrNull { it.exercise.id == exerciseId }
                ?: run {
                    dialog?.dismiss()
                    return
                }

            val ex = item.exercise
            val entry = item.entry
            val isDone = entry.isCompleted
            val isEasy = entry.isEasyDay

            tvBadge.text = when {
                entry.isCalibration && isDone -> "ЗАМІР МАКСИМУМУ ВИКОНАНО"
                item.isOptional -> "ОПЦІОНАЛЬНА ВПРАВА"
                isEasy -> "М’ЯКИЙ РЕЖИМ / ВІДКАТ"
                isDone -> "ВИКОНАНО СЬОГОДНІ ✓"
                else -> "ВИКОНАННЯ ВПРАВИ"
            }
            tvBadge.setTextColor(if (isEasy) c.easyAccent else c.accent)

            tvTime.text = if (ex.reminderEnabled) "⏰ ${ex.reminderTime}" else ""
            tvTime.setTextColor(c.textMuted)

            tvTitle.text = ex.name
            tvTitle.setTextColor(c.textPrimary)

            if (ex.note.isNotBlank()) {
                tvNote.visibility = View.VISIBLE
                tvNote.text = ex.note
                tvNote.setTextColor(c.textSecondary)
            } else {
                tvNote.visibility = View.GONE
            }

            normBox.background = when {
                isEasy -> ThemeManager.cardEasyBg(context, c)
                isDone -> ThemeManager.cardDoneBg(context, c)
                else -> ThemeManager.cardBg(context, c)
            }

            // Special case: Calibration already done today
            if (entry.isCalibration && isDone) {
                val measured = entry.calibratedMax ?: entry.effectiveTarget
                val nextTarget = entry.upgradedToTarget ?: ex.currentTarget
                tvNormValue.text = "Замір максимуму: ${ex.formatValue(measured)}"
                tvNormValue.setTextColor(c.accent)
                tvProgressHint.text = "Зараховано за сьогодні · Наступного разу робоча норма: ${ex.formatNorm(nextTarget, ex.sets)}"
                tvProgressHint.setTextColor(c.textSecondary)

                tvSetsLabel.visibility = View.GONE
                setsContainer.visibility = View.GONE
                timerBox.visibility = View.GONE
                btnHardRollback.visibility = View.GONE

                btnCompleteAll.text = "Скасувати замір"
                btnCompleteAll.background = ThemeManager.pillOutlineBg(context, c)
                btnCompleteAll.setTextColor(c.textSecondary)
                btnCompleteAll.setOnClickListener {
                    val fb = repository.undoCalibration(ex.id, today)
                    fb.message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                    onStateChanged()
                    dialog?.dismiss()
                }
                return
            }

            tvSetsLabel.visibility = View.VISIBLE
            tvSetsLabel.setTextColor(c.textSecondary)
            setsContainer.visibility = View.VISIBLE
            btnHardRollback.visibility = View.VISIBLE

            tvNormValue.text = if (isEasy && entry.effectiveTarget < entry.normalTarget) {
                "${ex.formatNorm(entry.effectiveTarget, entry.plannedSets)}  (звичайна: ${entry.normalTarget})"
            } else {
                ex.formatNorm(entry.effectiveTarget, entry.plannedSets)
            }
            tvNormValue.setTextColor(if (isEasy) c.easyAccent else c.accent)

            tvProgressHint.text = when {
                entry.upgradedToTarget != null ->
                    "Чудово! Наступна норма: ${ex.formatValue(entry.upgradedToTarget)} (+${ex.progressionStep})"
                isEasy ->
                    "М’який день / відкат — серія скинута без штрафів"
                else ->
                    "Прогресія: ${ex.consecutiveSuccesses}/${ex.successStreakToProgress} поспіль до +${ex.progressionStep} ${ex.type.unitShortUa}"
            }
            tvProgressHint.setTextColor(c.textSecondary)

            // Build large interactive set buttons
            setsContainer.removeAllViews()
            val totalSets = entry.plannedSets
            val dp8 = UiHelpers.dp(context, 8)
            val dp46 = UiHelpers.dp(context, 46)
            val radius = UiHelpers.dp(context, 12).toFloat()
            val doneFill = if (isEasy) c.easyAccent else c.accent

            for (setIdx in 1..totalSets) {
                val completed = setIdx <= entry.completedSets
                val setBtn = TextView(context).apply {
                    val detail = ex.formatValue(entry.effectiveTarget)
                    text = if (completed) "✓  Підхід $setIdx — $detail" else "○  Підхід $setIdx — $detail"
                    textSize = 14f
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(UiHelpers.dp(context, 16), 0, UiHelpers.dp(context, 16), 0)
                    setTextColor(if (completed) c.onAccent else c.textPrimary)
                    background = if (completed) {
                        UiHelpers.roundedBg(doneFill, radius)
                    } else {
                        UiHelpers.roundedBg(c.surfaceSubtle, radius, c.border, UiHelpers.dp(context, 1))
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp46
                    ).apply {
                        if (setIdx > 1) topMargin = dp8
                    }
                    setOnClickListener {
                        val newCount = if (setIdx == entry.completedSets) setIdx - 1 else setIdx
                        val fb = repository.setCompletedSets(ex.id, newCount, today)
                        fb.message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                        onStateChanged()
                        bind()
                    }
                }
                setsContainer.addView(setBtn)
            }

            // Built-in timer for timed exercises
            if (ex.type.isTimed) {
                timerBox.visibility = View.VISIBLE
                timerBox.background = ThemeManager.cardBg(context, c)
                tvTimerLabel.text = "Таймер · підхід ${minOf(entry.completedSets + 1, entry.plannedSets)} з ${entry.plannedSets} (${entry.effectiveTarget} сек · автозалік)"
                tvTimerLabel.setTextColor(c.textSecondary)
                tvTimerDisplay.setTextColor(c.accent)
                ThemeManager.applyProgressBar(timerProgress, c)
                btnTimerReset.background = ThemeManager.pillOutlineBg(context, c)
                btnTimerReset.setTextColor(c.textPrimary)
                btnTimerToggle.background = ThemeManager.pillPrimaryBg(context, c)
                btnTimerToggle.setTextColor(c.onAccent)
                btnTimerCountSet.background = ThemeManager.pillDoneBg(context, c)
                btnTimerCountSet.setTextColor(c.accent)

                if (lastTimerTargetSec != entry.effectiveTarget) {
                    stopTimer()
                    lastTimerTargetSec = entry.effectiveTarget
                    timerTotalMs = entry.effectiveTarget.coerceAtLeast(1) * 1000L
                    timerRemainingMs = timerTotalMs
                }
                updateTimerDisplay()

                fun countOneSet(autoFromTimer: Boolean) {
                    stopTimer()
                    timerRemainingMs = timerTotalMs
                    if (entry.completedSets < entry.plannedSets) {
                        val nextSets = minOf(entry.plannedSets, entry.completedSets + 1)
                        val fb = repository.setCompletedSets(ex.id, nextSets, today)
                        val msg = fb.message ?: if (autoFromTimer) {
                            "Час вийшов — підхід $nextSets з ${entry.plannedSets} зараховано!"
                        } else {
                            "Підхід $nextSets з ${entry.plannedSets} зараховано"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        onStateChanged()
                        bind()
                    } else {
                        updateTimerDisplay()
                        if (autoFromTimer) {
                            Toast.makeText(context, "Таймер завершено (всі підходи вже виконано)", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                btnTimerToggle.setOnClickListener {
                    if (timerRunning) {
                        stopTimer()
                        updateTimerDisplay()
                    } else {
                        startTimer { countOneSet(autoFromTimer = true) }
                    }
                }
                btnTimerReset.setOnClickListener {
                    stopTimer()
                    timerRemainingMs = timerTotalMs
                    updateTimerDisplay()
                }
                btnTimerCountSet.setOnClickListener {
                    countOneSet(autoFromTimer = false)
                }
            } else {
                timerBox.visibility = View.GONE
            }

            // Complete all / undo button
            btnCompleteAll.text = if (isDone) "Скасувати виконання" else "Виконати всі підходи"
            if (isDone) {
                btnCompleteAll.background = ThemeManager.pillOutlineBg(context, c)
                btnCompleteAll.setTextColor(c.textSecondary)
            } else {
                btnCompleteAll.background = ThemeManager.pillPrimaryBg(context, c)
                btnCompleteAll.setTextColor(c.onAccent)
            }
            btnCompleteAll.setOnClickListener {
                stopTimer()
                val targetSets = if (isDone) 0 else entry.plannedSets
                val fb = repository.setCompletedSets(ex.id, targetSets, today)
                fb.message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                onStateChanged()
                bind()
            }

            // Hard / Rollback button
            btnHardRollback.text = if (isEasy) "Відкат активний ✓ (натисніть щоб вимкнути)" else "Важко / Відкат (пом’якшити норму −${ex.easyDayReductionPercent}%)"
            btnHardRollback.background = if (isEasy) ThemeManager.pillEasyBg(context, c) else ThemeManager.pillOutlineBg(context, c)
            btnHardRollback.setTextColor(c.easyAccent)
            btnHardRollback.setOnClickListener {
                stopTimer()
                val fb = repository.triggerHardRollback(ex.id, today)
                fb.message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                onStateChanged()
                bind()
            }
        }

        bind()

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

    private fun playFinishTone() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 220)
        } catch (_: Exception) {
            // Ignore
        }
    }
}
