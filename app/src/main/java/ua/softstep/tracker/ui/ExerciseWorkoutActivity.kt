package ua.softstep.tracker.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.notification.NotificationHelper
import ua.softstep.tracker.notification.ReminderScheduler
import ua.softstep.tracker.widget.TodayWidgetProvider
import java.time.LocalDate
import java.util.Locale

class ExerciseWorkoutActivity : Activity() {

    private lateinit var repository: AppRepository
    private lateinit var exerciseId: String

    // Exercise countdown timer state (for SECONDS exercises)
    private var exTimer: CountDownTimer? = null
    private var exTimerRunning = false
    private var exTimerTotalMs = 0L
    private var exTimerRemainingMs = 0L
    private var lastExTimerTargetSec = -1

    // Rest timer state (between sets)
    private var restTimer: CountDownTimer? = null
    private var restRunning = false
    private var restTotalMs = 0L
    private var restRemainingMs = 0L
    private var restNextSetNumber = 2

    // Views
    private lateinit var rootView: View
    private lateinit var btnBack: TextView
    private lateinit var tvTopMeta: TextView
    private lateinit var btnEdit: TextView

    private lateinit var headerCard: View
    private lateinit var tvBadge: TextView
    private lateinit var tvTitle: TextView
    private lateinit var tvNote: TextView
    private lateinit var tvNorm: TextView
    private lateinit var tvSetsCounter: TextView
    private lateinit var setsProgressBar: ProgressBar
    private lateinit var tvProgression: TextView

    private lateinit var restCard: View
    private lateinit var tvRestBadge: TextView
    private lateinit var tvRestDisplay: TextView
    private lateinit var restProgressBar: ProgressBar
    private lateinit var btnRestSub15: TextView
    private lateinit var btnRestAdd30: TextView
    private lateinit var btnRestSkip: TextView

    private lateinit var focusCard: View
    private lateinit var tvFocusLabel: TextView
    private lateinit var tvFocusTarget: TextView
    private lateinit var timerArea: View
    private lateinit var tvExTimerDisplay: TextView
    private lateinit var exTimerProgressBar: ProgressBar
    private lateinit var btnExTimerReset: TextView
    private lateinit var btnExTimerToggle: TextView
    private lateinit var tvExTimerHint: TextView
    private lateinit var btnCompleteCurrentSet: TextView

    private lateinit var setsCard: View
    private lateinit var tvSetsSectionTitle: TextView
    private lateinit var setsList: LinearLayout
    private lateinit var tvRestSettingLabel: TextView
    private lateinit var btnRestPresetMinus: TextView
    private lateinit var tvRestSettingVal: TextView
    private lateinit var btnRestPresetPlus: TextView
    private lateinit var llRestPresets: LinearLayout

    private lateinit var effortCard: View
    private lateinit var tvEffortTitle: TextView
    private lateinit var btnEffortEasy: TextView
    private lateinit var btnEffortOk: TextView
    private lateinit var btnEffortHard: TextView

    private lateinit var btnCompleteAll: TextView
    private lateinit var btnHardRollback: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyActivityTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_exercise_workout)

        exerciseId = intent.getStringExtra(EXTRA_EXERCISE_ID) ?: run {
            finish()
            return
        }
        repository = AppRepository.getInstance(this)

        bindViews()
        applySystemBarInsets()

        btnBack.setOnClickListener { finish() }
        btnEdit.setOnClickListener { openEditor() }
        btnRestSub15.setOnClickListener { adjustActiveRestSeconds(-15) }
        btnRestAdd30.setOnClickListener { adjustActiveRestSeconds(30) }
        btnRestSkip.setOnClickListener { stopRestTimer() }
        btnRestPresetMinus.setOnClickListener { adjustSavedRestSeconds(-15) }
        btnRestPresetPlus.setOnClickListener { adjustSavedRestSeconds(15) }

        render()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopExTimer()
        stopRestTimer(updateUi = false)
    }

    private fun bindViews() {
        rootView = findViewById(R.id.workout_screen_root)
        btnBack = findViewById(R.id.btn_workout_back)
        tvTopMeta = findViewById(R.id.tv_workout_top_meta)
        btnEdit = findViewById(R.id.btn_workout_edit)

        headerCard = findViewById(R.id.workout_header_card)
        tvBadge = findViewById(R.id.tv_workout_badge)
        tvTitle = findViewById(R.id.tv_workout_title)
        tvNote = findViewById(R.id.tv_workout_note)
        tvNorm = findViewById(R.id.tv_workout_norm)
        tvSetsCounter = findViewById(R.id.tv_workout_sets_counter)
        setsProgressBar = findViewById(R.id.workout_sets_progress)
        tvProgression = findViewById(R.id.tv_workout_progression)

        restCard = findViewById(R.id.workout_rest_card)
        tvRestBadge = findViewById(R.id.tv_rest_badge)
        tvRestDisplay = findViewById(R.id.tv_rest_display)
        restProgressBar = findViewById(R.id.rest_progress)
        btnRestSub15 = findViewById(R.id.btn_rest_sub_15)
        btnRestAdd30 = findViewById(R.id.btn_rest_add_30)
        btnRestSkip = findViewById(R.id.btn_rest_skip)

        focusCard = findViewById(R.id.workout_focus_card)
        tvFocusLabel = findViewById(R.id.tv_focus_label)
        tvFocusTarget = findViewById(R.id.tv_focus_target)
        timerArea = findViewById(R.id.workout_timer_area)
        tvExTimerDisplay = findViewById(R.id.tv_ex_timer_display)
        exTimerProgressBar = findViewById(R.id.ex_timer_progress)
        btnExTimerReset = findViewById(R.id.btn_ex_timer_reset)
        btnExTimerToggle = findViewById(R.id.btn_ex_timer_toggle)
        tvExTimerHint = findViewById(R.id.tv_ex_timer_hint)
        btnCompleteCurrentSet = findViewById(R.id.btn_complete_current_set)

        setsCard = findViewById(R.id.workout_sets_card)
        tvSetsSectionTitle = findViewById(R.id.tv_sets_section_title)
        setsList = findViewById(R.id.workout_sets_list)
        tvRestSettingLabel = findViewById(R.id.tv_rest_setting_label)
        btnRestPresetMinus = findViewById(R.id.btn_rest_preset_minus)
        tvRestSettingVal = findViewById(R.id.tv_rest_setting_val)
        btnRestPresetPlus = findViewById(R.id.btn_rest_preset_plus)
        llRestPresets = findViewById(R.id.ll_rest_presets)

        effortCard = findViewById(R.id.workout_effort_card)
        tvEffortTitle = findViewById(R.id.tv_effort_title)
        btnEffortEasy = findViewById(R.id.btn_effort_easy)
        btnEffortOk = findViewById(R.id.btn_effort_ok)
        btnEffortHard = findViewById(R.id.btn_effort_hard)

        btnCompleteAll = findViewById(R.id.btn_workout_complete_all)
        btnHardRollback = findViewById(R.id.btn_workout_hard_rollback)
    }

    private fun applySystemBarInsets() {
        rootView.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom
                )
            }
            insets
        }
    }

    private fun updateKeepScreenOn() {
        if (exTimerRunning || restRunning) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun openEditor() {
        val ex = repository.getExerciseById(exerciseId) ?: return
        ExerciseEditorDialog(
            context = this,
            existing = ex,
            onSave = { updated ->
                repository.saveExercise(updated)
                ReminderScheduler.rescheduleAll(this)
                TodayWidgetProvider.requestUpdate(this)
                lastExTimerTargetSec = -1
                render()
                Toast.makeText(this, "Оновлено «${updated.name}»", Toast.LENGTH_SHORT).show()
            },
            onDelete = { toDelete ->
                repository.deleteExercise(toDelete.id)
                ReminderScheduler.rescheduleAll(this)
                TodayWidgetProvider.requestUpdate(this)
                Toast.makeText(this, "Видалено «${toDelete.name}»", Toast.LENGTH_SHORT).show()
                finish()
            }
        ).show()
    }

    private fun render() {
        val c = ThemeManager.resolve(this)
        val today = LocalDate.now()
        val summary = repository.getTodaySummary(today)
        val item = (summary.requiredItems + summary.optionalItems)
            .firstOrNull { it.exercise.id == exerciseId }
            ?: run {
                finish()
                return
            }

        val ex = item.exercise
        val entry = item.entry
        val isDone = entry.isCompleted
        val isEasy = entry.isEasyDay
        val usePyramid = entry.pyramidEnabled
        val dropPct = entry.pyramidDropPercent

        rootView.setBackgroundColor(c.canvas)
        btnBack.background = ThemeManager.pillOutlineBg(this, c)
        btnBack.setTextColor(c.textPrimary)
        btnEdit.background = ThemeManager.pillOutlineBg(this, c)
        btnEdit.setTextColor(c.accent)
        tvTopMeta.text = if (ex.reminderEnabled) "⏰ ${ex.reminderTime}" else ""
        tvTopMeta.setTextColor(c.textMuted)

        // Header card
        headerCard.background = when {
            isEasy -> ThemeManager.cardEasyBg(this, c)
            isDone -> ThemeManager.cardDoneBg(this, c)
            else -> ThemeManager.cardBg(this, c)
        }
        tvBadge.text = when {
            entry.isCalibration && isDone -> "ЗАМІР МАКСИМУМУ ВИКОНАНО ✓"
            isDone && isEasy -> "ВИКОНАНО В М’ЯКОМУ РЕЖИМІ ✓"
            isDone -> "ВИКОНАНО СЬОГОДНІ ✓"
            isEasy -> "М’ЯКИЙ РЕЖИМ / ВІДКАТ"
            item.isOptional -> "ОПЦІОНАЛЬНА ВПРАВА"
            else -> "ВИКОНАННЯ ВПРАВИ"
        }
        tvBadge.setTextColor(if (isEasy) c.easyAccent else c.accent)

        tvTitle.text = ex.name
        tvTitle.setTextColor(c.textPrimary)

        if (ex.note.isNotBlank()) {
            tvNote.visibility = View.VISIBLE
            tvNote.text = ex.note
            tvNote.setTextColor(c.textSecondary)
        } else {
            tvNote.visibility = View.GONE
        }

        // Special view for completed calibration
        if (entry.isCalibration && isDone) {
            val measured = entry.calibratedMax ?: entry.effectiveTarget
            val nextTarget = entry.upgradedToTarget ?: ex.currentTarget
            tvNorm.text = "Замір максимуму: ${ex.formatValue(measured)}"
            tvNorm.setTextColor(c.accent)
            tvSetsCounter.text = "1 / 1"
            tvSetsCounter.setTextColor(c.accent)
            setsProgressBar.progress = 100
            ThemeManager.applyProgressBar(setsProgressBar, c)
            tvProgression.text = "Зараховано за сьогодні · Наступного разу: ${ex.formatNorm(nextTarget, ex.sets)}"
            tvProgression.setTextColor(c.textSecondary)

            restCard.visibility = View.GONE
            focusCard.visibility = View.GONE
            setsCard.visibility = View.GONE
            effortCard.visibility = View.GONE
            btnHardRollback.visibility = View.GONE

            btnCompleteAll.text = "Скасувати замір"
            btnCompleteAll.background = ThemeManager.pillOutlineBg(this, c)
            btnCompleteAll.setTextColor(c.textSecondary)
            btnCompleteAll.setOnClickListener {
                val fb = repository.undoCalibration(ex.id, today)
                fb.message?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
                TodayWidgetProvider.requestUpdate(this)
                finish()
            }
            return
        }

        val normFormatted = ex.formatNorm(entry.effectiveTarget, entry.plannedSets, usePyramid, dropPct)
        tvNorm.text = if (isEasy && entry.effectiveTarget < entry.normalTarget) {
            "$normFormatted  (звичайно: ${entry.normalTarget})"
        } else if (usePyramid && entry.plannedSets > 1) {
            "$normFormatted  (піраміда)"
        } else {
            normFormatted
        }
        tvNorm.setTextColor(if (isEasy) c.easyAccent else c.accent)

        tvSetsCounter.text = "${entry.completedSets} / ${entry.plannedSets}"
        tvSetsCounter.setTextColor(if (isDone) c.accent else c.textSecondary)
        setsProgressBar.progress = if (entry.plannedSets > 0) (entry.completedSets * 100) / entry.plannedSets else 0
        ThemeManager.applyProgressBar(setsProgressBar, c)

        tvProgression.text = when {
            entry.upgradedToTarget != null ->
                "Чудово! Наступна норма: ${ex.formatNorm(entry.upgradedToTarget, ex.sets)} (+${ex.progressionStep})"
            isEasy ->
                "М’який день / відкат — серія скинута без штрафів"
            else ->
                "Прогресія: ${ex.consecutiveSuccesses}/${ex.successStreakToProgress} поспіль до +${ex.progressionStep} ${ex.type.unitShortUa}"
        }
        tvProgression.setTextColor(c.textMuted)

        // Rest timer card styling
        styleRestCard(c)

        // Focus current set card
        if (!isDone) {
            focusCard.visibility = View.VISIBLE
            focusCard.background = ThemeManager.cardBg(this, c)
            val currentSetNum = (entry.completedSets + 1).coerceAtMost(entry.plannedSets)
            val currentSetTarget = ex.targetForSet(entry.effectiveTarget, currentSetNum, usePyramid, dropPct)

            tvFocusLabel.text = "ПОТОЧНИЙ ПІДХІД $currentSetNum З ${entry.plannedSets}"
            tvFocusLabel.setTextColor(c.textSecondary)

            if (ex.type.isTimed) {
                tvFocusTarget.visibility = View.GONE
                timerArea.visibility = View.VISIBLE
                tvExTimerDisplay.setTextColor(if (isEasy) c.easyAccent else c.accent)
                ThemeManager.applyProgressBar(exTimerProgressBar, c)
                btnExTimerReset.background = ThemeManager.pillOutlineBg(this, c)
                btnExTimerReset.setTextColor(c.textPrimary)
                btnExTimerToggle.background = ThemeManager.pillPrimaryBg(this, c)
                btnExTimerToggle.setTextColor(c.onAccent)
                tvExTimerHint.setTextColor(c.textMuted)

                if (lastExTimerTargetSec != currentSetTarget) {
                    stopExTimer()
                    lastExTimerTargetSec = currentSetTarget
                    exTimerTotalMs = currentSetTarget.coerceAtLeast(1) * 1000L
                    exTimerRemainingMs = exTimerTotalMs
                }
                updateExTimerUi()

                btnExTimerToggle.setOnClickListener {
                    if (exTimerRunning) {
                        stopExTimer()
                        updateExTimerUi()
                    } else {
                        stopRestTimer()
                        startExTimer(ex.name, currentSetNum, entry.plannedSets) {
                            completeCurrentSetAndMaybeRest(ex.id, ex.name, currentSetNum, entry.plannedSets, ex.restSeconds, autoFromTimer = true)
                        }
                    }
                }
                btnExTimerReset.setOnClickListener {
                    stopExTimer()
                    exTimerRemainingMs = exTimerTotalMs
                    updateExTimerUi()
                }

                btnCompleteCurrentSet.text = "Зарахувати Підхід $currentSetNum вручну"
                btnCompleteCurrentSet.background = ThemeManager.pillDoneBg(this, c)
                btnCompleteCurrentSet.setTextColor(c.accent)
            } else {
                timerArea.visibility = View.GONE
                tvFocusTarget.visibility = View.VISIBLE
                tvFocusTarget.text = ex.formatValue(currentSetTarget)
                tvFocusTarget.setTextColor(if (isEasy) c.easyAccent else c.accent)

                btnCompleteCurrentSet.text = "✓  Зарахувати Підхід $currentSetNum"
                btnCompleteCurrentSet.background = ThemeManager.pillPrimaryBg(this, c)
                btnCompleteCurrentSet.setTextColor(c.onAccent)
            }

            btnCompleteCurrentSet.setOnClickListener {
                stopExTimer()
                stopRestTimer()
                completeCurrentSetAndMaybeRest(ex.id, ex.name, currentSetNum, entry.plannedSets, ex.restSeconds, autoFromTimer = false)
            }
        } else {
            focusCard.visibility = View.GONE
            stopExTimer()
            stopRestTimer()
        }

        // All sets list card
        setsCard.visibility = View.VISIBLE
        setsCard.background = ThemeManager.cardBg(this, c)
        tvSetsSectionTitle.text = "Підходи"
        tvSetsSectionTitle.setTextColor(c.textPrimary)
        renderRestPresetControls(ex.restSeconds, c)

        setsList.removeAllViews()
        val dp8 = UiHelpers.dp(this, 8)
        val dp46 = UiHelpers.dp(this, 46)
        val radius = UiHelpers.dp(this, 12).toFloat()
        val doneFill = if (isEasy) c.easyAccent else c.accent

        for (setIdx in 1..entry.plannedSets) {
            val completed = setIdx <= entry.completedSets
            val setTargetVal = ex.targetForSet(entry.effectiveTarget, setIdx, usePyramid, dropPct)
            val setBtn = TextView(this).apply {
                val detail = ex.formatValue(setTargetVal)
                text = if (completed) "✓  Підхід $setIdx — $detail" else "○  Підхід $setIdx — $detail"
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(UiHelpers.dp(this@ExerciseWorkoutActivity, 16), 0, UiHelpers.dp(this@ExerciseWorkoutActivity, 16), 0)
                setTextColor(if (completed) c.onAccent else c.textPrimary)
                background = if (completed) {
                    UiHelpers.roundedBg(doneFill, radius)
                } else {
                    UiHelpers.roundedBg(c.surfaceSubtle, radius, c.border, UiHelpers.dp(this@ExerciseWorkoutActivity, 1))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp46
                ).apply {
                    if (setIdx > 1) topMargin = dp8
                }
                setOnClickListener {
                    stopExTimer()
                    val newCount = if (setIdx == entry.completedSets) setIdx - 1 else setIdx
                    val fb = repository.setCompletedSets(ex.id, newCount, today)
                    fb.message?.let { Toast.makeText(this@ExerciseWorkoutActivity, it, Toast.LENGTH_SHORT).show() }
                    TodayWidgetProvider.requestUpdate(this@ExerciseWorkoutActivity)
                    if (newCount > entry.completedSets && newCount < entry.plannedSets && ex.restSeconds > 0) {
                        startRestTimer(ex.name, newCount + 1, ex.restSeconds)
                    } else if (newCount >= entry.plannedSets) {
                        stopRestTimer()
                    }
                    lastExTimerTargetSec = -1
                    render()
                }
            }
            setsList.addView(setBtn)
        }

        // Effort rating card (shown when exercise is completed)
        if (isDone) {
            effortCard.visibility = View.VISIBLE
            effortCard.background = ThemeManager.cardBg(this, c)
            tvEffortTitle.setTextColor(c.textPrimary)
            styleEffortChip(btnEffortEasy, entry.effortRating == "EASY", c.accent, c)
            styleEffortChip(btnEffortOk, entry.effortRating == "COMFORTABLE", c.accent, c)
            styleEffortChip(btnEffortHard, entry.effortRating == "HARD", c.easyAccent, c)

            btnEffortEasy.setOnClickListener {
                val fb = repository.setEffortRating(ex.id, "EASY", today)
                fb.message?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
                render()
            }
            btnEffortOk.setOnClickListener {
                val fb = repository.setEffortRating(ex.id, "COMFORTABLE", today)
                fb.message?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
                render()
            }
            btnEffortHard.setOnClickListener {
                repository.setEffortRating(ex.id, "HARD", today)
                Toast.makeText(this, "Якщо було занадто важко — можна натиснути «Важко / Відкат» нижче", Toast.LENGTH_SHORT).show()
                render()
            }
        } else {
            effortCard.visibility = View.GONE
        }

        // Complete all / undo button
        btnCompleteAll.visibility = View.VISIBLE
        btnCompleteAll.text = if (isDone) "Скасувати виконання" else "Виконати всі підходи"
        if (isDone) {
            btnCompleteAll.background = ThemeManager.pillOutlineBg(this, c)
            btnCompleteAll.setTextColor(c.textSecondary)
        } else {
            btnCompleteAll.background = ThemeManager.pillDoneBg(this, c)
            btnCompleteAll.setTextColor(c.accent)
        }
        btnCompleteAll.setOnClickListener {
            stopExTimer()
            stopRestTimer()
            val targetSets = if (isDone) 0 else entry.plannedSets
            val fb = repository.setCompletedSets(ex.id, targetSets, today)
            fb.message?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
            TodayWidgetProvider.requestUpdate(this)
            lastExTimerTargetSec = -1
            render()
        }

        // Hard / Rollback button
        btnHardRollback.visibility = View.VISIBLE
        btnHardRollback.text = if (isEasy) {
            "Відкат активний ✓ (натисніть щоб вимкнути)"
        } else {
            "Важко / Відкат (пом’якшити норму −${ex.easyDayReductionPercent}%)"
        }
        btnHardRollback.background = if (isEasy) ThemeManager.pillEasyBg(this, c) else ThemeManager.pillOutlineBg(this, c)
        btnHardRollback.setTextColor(c.easyAccent)
        btnHardRollback.setOnClickListener {
            stopExTimer()
            stopRestTimer()
            val fb = repository.triggerHardRollback(ex.id, today)
            fb.message?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
            TodayWidgetProvider.requestUpdate(this)
            lastExTimerTargetSec = -1
            render()
        }
    }

    private fun completeCurrentSetAndMaybeRest(
        exId: String,
        exName: String,
        setNum: Int,
        plannedSets: Int,
        restSec: Int,
        autoFromTimer: Boolean
    ) {
        val fb = repository.setCompletedSets(exId, setNum, LocalDate.now())
        val msg = fb.message ?: if (autoFromTimer) {
            "Час вийшов — підхід $setNum з $plannedSets зараховано!"
        } else {
            "Підхід $setNum з $plannedSets зараховано"
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        TodayWidgetProvider.requestUpdate(this)
        lastExTimerTargetSec = -1

        if (setNum < plannedSets && restSec > 0) {
            startRestTimer(exName, setNum + 1, restSec)
        } else {
            stopRestTimer()
        }
        render()
    }

    private fun styleEffortChip(tv: TextView, selected: Boolean, activeColor: Int, c: ThemeColors) {
        val radius = UiHelpers.dp(this, 10).toFloat()
        if (selected) {
            tv.background = UiHelpers.roundedBg(activeColor, radius)
            tv.setTextColor(c.onAccent)
        } else {
            tv.background = UiHelpers.roundedBg(c.surfaceSubtle, radius, c.border, UiHelpers.dp(this, 1))
            tv.setTextColor(c.textSecondary)
        }
    }

    private fun styleRestCard(c: ThemeColors) {
        restCard.visibility = if (restRunning) View.VISIBLE else View.GONE
        if (!restRunning) return
        restCard.background = ThemeManager.cardDoneBg(this, c)
        tvRestBadge.text = "ВІДПОЧИНОК ДО ПІДХОДУ $restNextSetNumber"
        tvRestBadge.setTextColor(c.accent)
        tvRestDisplay.setTextColor(c.textPrimary)
        restProgressBar.progress = 1000
        ThemeManager.applyProgressBar(restProgressBar, c)
        btnRestSub15.background = ThemeManager.pillOutlineBg(this, c)
        btnRestSub15.setTextColor(c.textPrimary)
        btnRestAdd30.background = ThemeManager.pillOutlineBg(this, c)
        btnRestAdd30.setTextColor(c.textPrimary)
        btnRestSkip.background = ThemeManager.pillPrimaryBg(this, c)
        btnRestSkip.setTextColor(c.onAccent)
        updateRestUi()
    }

    private fun renderRestPresetControls(currentRestSec: Int, c: ThemeColors) {
        tvRestSettingLabel.setTextColor(c.textSecondary)
        tvRestSettingVal.text = if (currentRestSec <= 0) "Вимк." else formatMmSs(currentRestSec.toLong())
        tvRestSettingVal.setTextColor(c.accent)
        btnRestPresetMinus.background = ThemeManager.pillOutlineBg(this, c)
        btnRestPresetMinus.setTextColor(c.textPrimary)
        btnRestPresetPlus.background = ThemeManager.pillOutlineBg(this, c)
        btnRestPresetPlus.setTextColor(c.textPrimary)

        llRestPresets.removeAllViews()
        val presets = listOf(0 to "Вимк", 60 to "60с", 90 to "90с", 120 to "2хв", 150 to "2.5хв", 180 to "3хв")
        val radius = UiHelpers.dp(this, 8).toFloat()
        val gap = UiHelpers.dp(this, 5)
        val height = UiHelpers.dp(this, 32)

        presets.forEachIndexed { idx, (sec, label) ->
            val selected = currentRestSec == sec
            val chip = TextView(this).apply {
                text = label
                textSize = 11f
                setTypeface(typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)
                gravity = Gravity.CENTER
                setTextColor(if (selected) c.onAccent else c.textSecondary)
                background = if (selected) {
                    UiHelpers.roundedBg(c.accent, radius)
                } else {
                    UiHelpers.roundedBg(c.surfaceSubtle, radius, c.border, UiHelpers.dp(this@ExerciseWorkoutActivity, 1))
                }
                layoutParams = LinearLayout.LayoutParams(0, height, 1f).apply {
                    if (idx > 0) marginStart = gap
                }
                setOnClickListener {
                    saveRestSecondsForExercise(sec)
                }
            }
            llRestPresets.addView(chip)
        }
    }

    private fun adjustSavedRestSeconds(deltaSec: Int) {
        val ex = repository.getExerciseById(exerciseId) ?: return
        val next = (ex.restSeconds + deltaSec).coerceIn(0, 600)
        saveRestSecondsForExercise(next)
    }

    private fun saveRestSecondsForExercise(newSec: Int) {
        val ex = repository.getExerciseById(exerciseId) ?: return
        val clamped = newSec.coerceIn(0, 600)
        if (ex.restSeconds == clamped) return
        repository.saveExercise(ex.copy(restSeconds = clamped))
        if (restRunning && clamped > 0) {
            startRestTimer(ex.name, restNextSetNumber, clamped)
        } else if (clamped == 0 && restRunning) {
            stopRestTimer()
        }
        val msg = if (clamped == 0) {
            "Перерву для «${ex.name}» вимкнено та збережено"
        } else {
            "Перерву ${formatMmSs(clamped.toLong())} збережено для «${ex.name}»"
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        render()
    }

    private fun startExTimer(exName: String, setNum: Int, plannedSets: Int, onCompleted: () -> Unit) {
        if (exTimerRemainingMs <= 0L) {
            exTimerRemainingMs = exTimerTotalMs
        }
        stopExTimer()
        exTimerRunning = true
        updateKeepScreenOn()
        updateExTimerUi()
        exTimer = object : CountDownTimer(exTimerRemainingMs, 100L) {
            override fun onTick(millisUntilFinished: Long) {
                exTimerRemainingMs = millisUntilFinished
                updateExTimerUi()
            }

            override fun onFinish() {
                exTimerRemainingMs = 0L
                exTimerRunning = false
                updateKeepScreenOn()
                updateExTimerUi()
                UiHelpers.vibrateGentle(this@ExerciseWorkoutActivity, 320L)
                playFinishTone()
                NotificationHelper.showTimerAlertNotification(
                    this@ExerciseWorkoutActivity,
                    "$exName — час вийшов!",
                    "Підхід $setNum з $plannedSets зараховано"
                )
                onCompleted()
            }
        }.start()
    }

    private fun stopExTimer() {
        exTimer?.cancel()
        exTimer = null
        exTimerRunning = false
        updateKeepScreenOn()
    }

    private fun updateExTimerUi() {
        val sec = ((exTimerRemainingMs + 999L) / 1000L).coerceAtLeast(0L)
        tvExTimerDisplay.text = formatMmSs(sec)
        val ratio = if (exTimerTotalMs > 0L) ((exTimerRemainingMs * 1000L) / exTimerTotalMs).toInt() else 0
        exTimerProgressBar.progress = ratio.coerceIn(0, 1000)
        btnExTimerToggle.text = when {
            exTimerRunning -> "Пауза"
            exTimerRemainingMs <= 0L -> "Заново"
            exTimerRemainingMs < exTimerTotalMs -> "Продовжити"
            else -> "Старт"
        }
    }

    private fun startRestTimer(exName: String, nextSetNum: Int, durationSec: Int) {
        stopRestTimer(updateUi = false)
        restNextSetNumber = nextSetNum
        restTotalMs = durationSec.coerceAtLeast(5) * 1000L
        restRemainingMs = restTotalMs
        restRunning = true
        updateKeepScreenOn()
        styleRestCard(ThemeManager.resolve(this))

        restTimer = object : CountDownTimer(restRemainingMs, 200L) {
            override fun onTick(millisUntilFinished: Long) {
                restRemainingMs = millisUntilFinished
                updateRestUi()
            }

            override fun onFinish() {
                restRemainingMs = 0L
                restRunning = false
                restTimer = null
                updateKeepScreenOn()
                restCard.visibility = View.GONE
                UiHelpers.vibrateGentle(this@ExerciseWorkoutActivity, 280L)
                playFinishTone()
                NotificationHelper.showTimerAlertNotification(
                    this@ExerciseWorkoutActivity,
                    "Відпочинок завершено",
                    "$exName · Час для підходу $nextSetNum"
                )
                Toast.makeText(this@ExerciseWorkoutActivity, "Відпочинок завершено — час для підходу $nextSetNum", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private fun adjustActiveRestSeconds(deltaSec: Int) {
        if (!restRunning) return
        val ex = repository.getExerciseById(exerciseId)
        val exName = ex?.name ?: "Вправа"
        val newRemainingSec = (((restRemainingMs + 999L) / 1000L) + deltaSec).toInt()
        if (newRemainingSec <= 0) {
            stopRestTimer()
            return
        }
        val clamped = newRemainingSec.coerceAtMost(900)
        // Also remember the adjusted duration if user increases/decreases rest during workout
        if (ex != null) {
            val newDefault = (ex.restSeconds + deltaSec).coerceIn(15, 600)
            repository.saveExercise(ex.copy(restSeconds = newDefault))
            renderRestPresetControls(newDefault, ThemeManager.resolve(this))
        }
        startRestTimer(exName, restNextSetNumber, clamped)
    }

    private fun stopRestTimer(updateUi: Boolean = true) {
        restTimer?.cancel()
        restTimer = null
        restRunning = false
        updateKeepScreenOn()
        if (updateUi) {
            restCard.visibility = View.GONE
        }
    }

    private fun updateRestUi() {
        val sec = ((restRemainingMs + 999L) / 1000L).coerceAtLeast(0L)
        tvRestDisplay.text = formatMmSs(sec)
        val ratio = if (restTotalMs > 0L) ((restRemainingMs * 1000L) / restTotalMs).toInt() else 0
        restProgressBar.progress = ratio.coerceIn(0, 1000)
    }

    private fun formatMmSs(totalSec: Long): String {
        val m = totalSec / 60
        val s = totalSec % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    private fun playFinishTone() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 65)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 220)
        } catch (_: Exception) {
            // Ignore
        }
    }

    companion object {
        private const val EXTRA_EXERCISE_ID = "extra_exercise_id"

        fun createIntent(context: Context, exerciseId: String): Intent {
            return Intent(context, ExerciseWorkoutActivity::class.java).apply {
                putExtra(EXTRA_EXERCISE_ID, exerciseId)
            }
        }
    }
}
