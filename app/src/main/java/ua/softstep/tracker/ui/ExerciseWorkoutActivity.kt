package ua.softstep.tracker.ui

import android.app.Activity
import android.app.AlertDialog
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
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import ua.softstep.tracker.R
import ua.softstep.tracker.ai.GeminiClient
import ua.softstep.tracker.ai.GeminiConfig
import ua.softstep.tracker.ai.GeminiResult
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.model.Exercise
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
    private var lastExCueSec = -1
    private var lastRestCueSec = -1
    private var toneGenerator: ToneGenerator? = null
    private var loadingAiAdvice = false
    private var lastLoadedNoteForId: String? = null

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
    private lateinit var tvWeightSettingLabel: TextView
    private lateinit var btnWeightMinus: TextView
    private lateinit var tvWeightSettingVal: TextView
    private lateinit var btnWeightPlus: TextView

    private lateinit var noteCard: View
    private lateinit var tvSessionNoteTitle: TextView
    private lateinit var etSessionNote: EditText
    private lateinit var btnSaveSessionNote: TextView

    private lateinit var effortCard: View
    private lateinit var tvEffortTitle: TextView
    private lateinit var btnEffortEasy: TextView
    private lateinit var btnEffortOk: TextView
    private lateinit var btnEffortHard: TextView

    private lateinit var aiCard: View
    private lateinit var tvWorkoutAiTitle: TextView
    private lateinit var btnWorkoutAiAsk: TextView
    private lateinit var tvWorkoutAiBody: TextView

    private lateinit var btnCompleteAll: TextView
    private lateinit var btnHardRollback: TextView
    private lateinit var btnPostpone: TextView

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        LocaleManager.sync(this)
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
        btnWeightMinus.setOnClickListener { adjustExerciseWeight(-1.0) }
        btnWeightPlus.setOnClickListener { adjustExerciseWeight(1.0) }
        tvWeightSettingVal.setOnClickListener { showWeightInputDialog() }
        btnSaveSessionNote.setOnClickListener {
            saveSessionNote(showToast = true)
            render()
        }
        btnWorkoutAiAsk.setOnClickListener { requestExerciseAiAdvice() }

        render()
    }

    override fun onPause() {
        super.onPause()
        saveSessionNote(showToast = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        stopExTimer()
        stopRestTimer(updateUi = false)
        try {
            toneGenerator?.release()
        } catch (_: Exception) {
            // ignore
        }
        toneGenerator = null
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
        tvWeightSettingLabel = findViewById(R.id.tv_weight_setting_label)
        btnWeightMinus = findViewById(R.id.btn_weight_minus)
        tvWeightSettingVal = findViewById(R.id.tv_weight_setting_val)
        btnWeightPlus = findViewById(R.id.btn_weight_plus)

        noteCard = findViewById(R.id.workout_note_card)
        tvSessionNoteTitle = findViewById(R.id.tv_session_note_title)
        etSessionNote = findViewById(R.id.et_session_note)
        btnSaveSessionNote = findViewById(R.id.btn_save_session_note)

        effortCard = findViewById(R.id.workout_effort_card)
        tvEffortTitle = findViewById(R.id.tv_effort_title)
        btnEffortEasy = findViewById(R.id.btn_effort_easy)
        btnEffortOk = findViewById(R.id.btn_effort_ok)
        btnEffortHard = findViewById(R.id.btn_effort_hard)

        aiCard = findViewById(R.id.workout_ai_card)
        tvWorkoutAiTitle = findViewById(R.id.tv_workout_ai_title)
        btnWorkoutAiAsk = findViewById(R.id.btn_workout_ai_ask)
        tvWorkoutAiBody = findViewById(R.id.tv_workout_ai_body)

        btnCompleteAll = findViewById(R.id.btn_workout_complete_all)
        btnHardRollback = findViewById(R.id.btn_workout_hard_rollback)
        btnPostpone = findViewById(R.id.btn_workout_postpone)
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
                Toast.makeText(this, I18n.tr(
                    "Оновлено «${updated.name}»", "Updated «${updated.name}»", "Zaktualizowano «${updated.name}»", "Aktualisiert: «${updated.name}»", "Actualizado «${updated.name}»", "Atualizado «${updated.name}»"
                ), Toast.LENGTH_SHORT).show()
            },
            onDelete = { toDelete ->
                repository.deleteExercise(toDelete.id)
                ReminderScheduler.rescheduleAll(this)
                TodayWidgetProvider.requestUpdate(this)
                Toast.makeText(this, I18n.tr(
                    "Видалено «${toDelete.name}»", "Deleted «${toDelete.name}»", "Usunięto «${toDelete.name}»", "Gelöscht: «${toDelete.name}»", "Eliminado «${toDelete.name}»", "Excluído «${toDelete.name}»"
                ), Toast.LENGTH_SHORT).show()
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
        val isDeload = entry.isDeload
        val usePyramid = entry.pyramidEnabled
        val dropPct = entry.pyramidDropPercent
        val effectiveWeight = entry.weightKg ?: ex.weightKg

        rootView.setBackgroundColor(c.canvas)
        btnBack.background = ThemeManager.pillOutlineBg(this, c)
        btnBack.setTextColor(c.textPrimary)
        btnEdit.background = ThemeManager.pillOutlineBg(this, c)
        btnEdit.setTextColor(c.accent)
        tvTopMeta.text = if (ex.reminderEnabled) "⏰ ${ex.reminderTime}" else ""
        tvTopMeta.setTextColor(c.textMuted)

        // Header card
        headerCard.background = when {
            isEasy || isDeload -> ThemeManager.cardEasyBg(this, c)
            isDone -> ThemeManager.cardDoneBg(this, c)
            else -> ThemeManager.cardBg(this, c)
        }
        tvBadge.text = when {
            entry.isCalibration && isDone -> I18n.tr(
                "ЗАМІР МАКСИМУМУ ВИКОНАНО ✓", "MAX TEST COMPLETED ✓", "TEST MAKS. WYKONANY ✓", "MAX-TEST ERLEDIGT ✓", "TEST MÁX. COMPLETADO ✓", "TESTE MÁX. CONCLUÍDO ✓"
            )
            isDone && isDeload -> I18n.tr(
                "ВИКОНАНО (ТИЖДЕНЬ ВІДНОВЛЕННЯ) ✓", "COMPLETED (RECOVERY WEEK) ✓", "WYKONANO (TYDZIEŃ REGENERACJI) ✓", "ERLEDIGT (ERHOLUNGSWOCHE) ✓", "HECHO (SEMANA DE DESCARGA) ✓", "CONCLUÍDO (SEMANA DE RECUPERAÇÃO) ✓"
            )
            isDone && isEasy -> I18n.tr(
                "ВИКОНАНО В М’ЯКОМУ РЕЖИМІ ✓", "COMPLETED IN EASY MODE ✓", "WYKONANO W TRYBIE LEKKIM ✓", "IM LEICHTEN MODUS ERLEDIGT ✓", "HECHO EN MODO SUAVE ✓", "CONCLUÍDO NO MODO LEVE ✓"
            )
            isDone -> I18n.tr(
                "ВИКОНАНО СЬОГОДНІ ✓", "COMPLETED TODAY ✓", "WYKONANO DZIŚ ✓", "HEUTE ERLEDIGT ✓", "COMPLETADO HOY ✓", "CONCLUÍDO HOJE ✓"
            )
            isDeload -> I18n.tr(
                "ТИЖДЕНЬ ВІДНОВЛЕННЯ (DELOAD)", "RECOVERY WEEK (DELOAD)", "TYDZIEŃ REGENERACJI (DELOAD)", "ERHOLUNGSWOCHE (DELOAD)", "SEMANA DE DESCARGA (DELOAD)", "SEMANA DE RECUPERAÇÃO (DELOAD)"
            )
            isEasy -> I18n.tr(
                "М’ЯКИЙ РЕЖИМ / ВІДКАТ", "EASY MODE / ROLLBACK", "TRYB LEKKI / COFNIĘCIE", "LEICHTER MODUS / RÜCKSETZUNG", "MODO SUAVE / REDUCCIÓN", "MODO LEVE / REDUÇÃO"
            )
            item.isRescheduled -> I18n.tr(
                "ПЕРЕНЕСЕНО НА СЬОГОДНІ", "MOVED TO TODAY", "PRZENIESIONO NA DZIŚ", "AUF HEUTE VERSCHOBEN", "MOVIDO A HOY", "MOVIDO PARA HOJE"
            )
            item.isOptional -> I18n.tr(
                "ОПЦІОНАЛЬНА ВПРАВА", "OPTIONAL EXERCISE", "ĆWICZENIE OPCJONALNE", "OPTIONALE ÜBUNG", "EJERCICIO OPCIONAL", "EXERCÍCIO OPCIONAL"
            )
            else -> I18n.tr(
                "ВИКОНАННЯ ВПРАВИ", "WORKOUT SESSION", "SESJA ĆWICZENIA", "ÜBUNGSAUSFÜHRUNG", "SESIÓN DE EJERCICIO", "SESSÃO DE TREINO"
            )
        }
        tvBadge.setTextColor(if (isEasy || isDeload) c.easyAccent else c.accent)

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
            tvNorm.text = I18n.tr(
                "Замір максимуму: ${ex.formatValue(measured)}",
                "Max test: ${ex.formatValue(measured)}",
                "Test maks.: ${ex.formatValue(measured)}",
                "Max-Test: ${ex.formatValue(measured)}",
                "Test máx.: ${ex.formatValue(measured)}",
                "Teste máx.: ${ex.formatValue(measured)}"
            )
            tvNorm.setTextColor(c.accent)
            tvSetsCounter.text = "1 / 1"
            tvSetsCounter.setTextColor(c.accent)
            setsProgressBar.progress = 100
            ThemeManager.applyProgressBar(setsProgressBar, c)
            tvProgression.text = I18n.tr(
                "Зараховано за сьогодні · Наступного разу: ${ex.formatNorm(nextTarget, ex.sets)}",
                "Counted for today · Next time: ${ex.formatNorm(nextTarget, ex.sets)}",
                "Zaliczono na dziś · Następnym razem: ${ex.formatNorm(nextTarget, ex.sets)}",
                "Für heute gezählt · Nächstes Mal: ${ex.formatNorm(nextTarget, ex.sets)}",
                "Contado para hoy · Próxima vez: ${ex.formatNorm(nextTarget, ex.sets)}",
                "Contado hoje · Próxima vez: ${ex.formatNorm(nextTarget, ex.sets)}"
            )
            tvProgression.setTextColor(c.textSecondary)

            restCard.visibility = View.GONE
            focusCard.visibility = View.GONE
            setsCard.visibility = View.GONE
            noteCard.visibility = View.GONE
            effortCard.visibility = View.GONE
            aiCard.visibility = View.GONE
            btnHardRollback.visibility = View.GONE
            btnPostpone.visibility = View.GONE

            btnCompleteAll.text = I18n.tr("Скасувати замір", "Undo max test", "Cofnij test", "Test rückgängig", "Deshacer test", "Desfazer teste")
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

        val normFormatted = ex.formatNormWithWeight(entry.effectiveTarget, entry.plannedSets, usePyramid, dropPct, effectiveWeight)
        tvNorm.text = if ((isEasy || isDeload) && entry.effectiveTarget < entry.normalTarget) {
            I18n.tr(
                "$normFormatted  (звичайно: ${entry.normalTarget})",
                "$normFormatted  (usual: ${entry.normalTarget})",
                "$normFormatted  (zwykle: ${entry.normalTarget})",
                "$normFormatted  (normal: ${entry.normalTarget})",
                "$normFormatted  (habitual: ${entry.normalTarget})",
                "$normFormatted  (normal: ${entry.normalTarget})"
            )
        } else if (usePyramid && entry.plannedSets > 1) {
            I18n.tr(
                "$normFormatted  (піраміда)",
                "$normFormatted  (pyramid)",
                "$normFormatted  (piramida)",
                "$normFormatted  (Pyramide)",
                "$normFormatted  (pirámide)",
                "$normFormatted  (pirâmide)"
            )
        } else {
            normFormatted
        }
        tvNorm.setTextColor(if (isEasy || isDeload) c.easyAccent else c.accent)

        tvSetsCounter.text = "${entry.completedSets} / ${entry.plannedSets}"
        tvSetsCounter.setTextColor(if (isDone) c.accent else c.textSecondary)
        setsProgressBar.progress = if (entry.plannedSets > 0) (entry.completedSets * 100) / entry.plannedSets else 0
        ThemeManager.applyProgressBar(setsProgressBar, c)

        tvProgression.text = when {
            entry.upgradedToTarget != null -> I18n.tr(
                "Чудово! Наступна норма: ${ex.formatNorm(entry.upgradedToTarget, ex.sets)} (+${ex.progressionStep})",
                "Great! Next target: ${ex.formatNorm(entry.upgradedToTarget, ex.sets)} (+${ex.progressionStep})",
                "Świetnie! Kolejny cel: ${ex.formatNorm(entry.upgradedToTarget, ex.sets)} (+${ex.progressionStep})",
                "Stark! Nächstes Ziel: ${ex.formatNorm(entry.upgradedToTarget, ex.sets)} (+${ex.progressionStep})",
                "¡Genial! Próxima meta: ${ex.formatNorm(entry.upgradedToTarget, ex.sets)} (+${ex.progressionStep})",
                "Ótimo! Próxima meta: ${ex.formatNorm(entry.upgradedToTarget, ex.sets)} (+${ex.progressionStep})"
            )
            isDeload -> I18n.tr(
                "Тиждень відновлення — навантаження знижено, прогресія збережена",
                "Recovery week — load reduced, progression preserved",
                "Tydzień regeneracji — obciążenie obniżone, progresja zachowana",
                "Erholungswoche — Belastung gesenkt, Fortschritt erhalten",
                "Semana de descarga — carga reducida, progresión guardada",
                "Semana de recuperação — carga reduzida, progressão salva"
            )
            isEasy -> I18n.tr(
                "М’який день / відкат — серія скинута без штрафів",
                "Easy day / rollback — streak reset with no penalties",
                "Lekki dzień / cofnięcie — seria zresetowana bez kar",
                "Leichter Tag / Rücksetzung — Serie ohne Strafen zurückgesetzt",
                "Día suave / reducción — racha reiniciada sin penalización",
                "Dia leve / redução — sequência reiniciada sem penalidade"
            )
            else -> I18n.tr(
                "Прогресія: ${ex.consecutiveSuccesses}/${ex.successStreakToProgress} поспіль до +${ex.progressionStep} ${ex.type.unitShortUa}",
                "Progression: ${ex.consecutiveSuccesses}/${ex.successStreakToProgress} in a row to +${ex.progressionStep} ${ex.type.unitShortUa}",
                "Progresja: ${ex.consecutiveSuccesses}/${ex.successStreakToProgress} z rzędu do +${ex.progressionStep} ${ex.type.unitShortUa}",
                "Progression: ${ex.consecutiveSuccesses}/${ex.successStreakToProgress} in Folge bis +${ex.progressionStep} ${ex.type.unitShortUa}",
                "Progresión: ${ex.consecutiveSuccesses}/${ex.successStreakToProgress} seguidos para +${ex.progressionStep} ${ex.type.unitShortUa}",
                "Progressão: ${ex.consecutiveSuccesses}/${ex.successStreakToProgress} seguidos para +${ex.progressionStep} ${ex.type.unitShortUa}"
            )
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

            tvFocusLabel.text = I18n.tr(
                "ПОТОЧНИЙ ПІДХІД $currentSetNum З ${entry.plannedSets}",
                "CURRENT SET $currentSetNum OF ${entry.plannedSets}",
                "BIEŻĄCA SERIA $currentSetNum Z ${entry.plannedSets}",
                "AKTUELLER SATZ $currentSetNum VON ${entry.plannedSets}",
                "SERIE ACTUAL $currentSetNum DE ${entry.plannedSets}",
                "SÉRIE ATUAL $currentSetNum DE ${entry.plannedSets}"
            )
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

                btnCompleteCurrentSet.text = I18n.tr(
                    "Зарахувати Підхід $currentSetNum вручну",
                    "Complete Set $currentSetNum manually",
                    "Zalicz Serię $currentSetNum ręcznie",
                    "Satz $currentSetNum manuell abschließen",
                    "Completar Serie $currentSetNum manual",
                    "Concluir Série $currentSetNum manualmente"
                )
                btnCompleteCurrentSet.background = ThemeManager.pillDoneBg(this, c)
                btnCompleteCurrentSet.setTextColor(c.accent)
            } else {
                timerArea.visibility = View.GONE
                tvFocusTarget.visibility = View.VISIBLE
                tvFocusTarget.text = ex.formatValue(currentSetTarget)
                tvFocusTarget.setTextColor(if (isEasy) c.easyAccent else c.accent)

                btnCompleteCurrentSet.text = I18n.tr(
                    "✓  Зарахувати Підхід $currentSetNum",
                    "✓  Complete Set $currentSetNum",
                    "✓  Zalicz Serię $currentSetNum",
                    "✓  Satz $currentSetNum abschließen",
                    "✓  Completar Serie $currentSetNum",
                    "✓  Concluir Série $currentSetNum"
                )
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
        tvSetsSectionTitle.text = I18n.tr("Підходи", "Sets", "Serie", "Sätze", "Series", "Séries")
        tvSetsSectionTitle.setTextColor(c.textPrimary)
        renderRestPresetControls(ex.restSeconds, c)
        renderWeightControls(effectiveWeight, c)

        // Session note card
        noteCard.visibility = View.VISIBLE
        noteCard.background = ThemeManager.cardBg(this, c)
        tvSessionNoteTitle.setTextColor(c.textPrimary)
        etSessionNote.background = ThemeManager.inputBg(this, c)
        etSessionNote.setTextColor(c.textPrimary)
        etSessionNote.setHintTextColor(c.textMuted)
        btnSaveSessionNote.background = ThemeManager.pillOutlineBg(this, c)
        btnSaveSessionNote.setTextColor(c.accent)
        if (!etSessionNote.hasFocus() && lastLoadedNoteForId != "${ex.id}:${entry.userNote}") {
            etSessionNote.setText(entry.userNote)
            lastLoadedNoteForId = "${ex.id}:${entry.userNote}"
        }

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
                val setWord = I18n.tr("Підхід", "Set", "Seria", "Satz", "Serie", "Série")
                text = if (completed) "✓  $setWord $setIdx — $detail" else "○  $setWord $setIdx — $detail"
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
                Toast.makeText(this, I18n.tr(
                    "Якщо було занадто важко — можна натиснути «Важко / Відкат» нижче",
                    "If it was too tough — tap «Hard / Rollback» below",
                    "Jeśli było za ciężko — kliknij «Ciężko / Cofnij» poniżej",
                    "War es zu hart? Tippe unten auf «Schwer / Rücksetzen»",
                    "Si fue muy duro, toca «Difícil / Reducir» abajo",
                    "Se foi muito difícil, toque em «Difícil / Reduzir» abaixo"
                ), Toast.LENGTH_SHORT).show()
                render()
            }
        } else {
            effortCard.visibility = View.GONE
        }

        // AI Single-Exercise Advice Card (shown if Gemini API key is configured)
        renderAiAdviceCard(ex.id, entry.effortRating == "HARD" || isEasy, today, c)

        // Complete all / undo button
        btnCompleteAll.visibility = View.VISIBLE
        btnCompleteAll.text = if (isDone) {
            I18n.tr("Скасувати виконання", "Undo completion", "Cofnij wykonanie", "Rückgängig machen", "Deshacer completado", "Desfazer conclusão")
        } else {
            I18n.tr("Виконати всі підходи", "Complete all sets", "Wykonaj wszystkie serie", "Alle Sätze abschließen", "Completar todas las series", "Concluir todas as séries")
        }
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
            I18n.tr(
                "Відкат активний ✓ (натисніть щоб вимкнути)",
                "Rollback active ✓ (tap to turn off)",
                "Cofnięcie aktywne ✓ (kliknij, aby wyłączyć)",
                "Rücksetzung aktiv ✓ (zum Ausstellen tippen)",
                "Reducción activa ✓ (toca para desactivar)",
                "Redução ativa ✓ (toque para desativar)"
            )
        } else {
            I18n.tr(
                "Важко / Відкат (пом’якшити норму −${ex.easyDayReductionPercent}%)",
                "Hard / Rollback (soften target −${ex.easyDayReductionPercent}%)",
                "Ciężko / Cofnij (zmniejsz cel −${ex.easyDayReductionPercent}%)",
                "Schwer / Rücksetzen (Ziel −${ex.easyDayReductionPercent}%)",
                "Difícil / Reducir (suavizar meta −${ex.easyDayReductionPercent}%)",
                "Difícil / Reduzir (suavizar meta −${ex.easyDayReductionPercent}%)"
            )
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

        // Postpone to tomorrow button (only when not completed yet)
        if (!isDone) {
            btnPostpone.visibility = View.VISIBLE
            btnPostpone.background = ThemeManager.pillOutlineBg(this, c)
            btnPostpone.setTextColor(c.textSecondary)
            btnPostpone.setOnClickListener {
                stopExTimer()
                stopRestTimer()
                saveSessionNote(showToast = false)
                val fb = repository.postponeExerciseToTomorrow(ex.id, today)
                fb.message?.let { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() }
                TodayWidgetProvider.requestUpdate(this)
                finish()
            }
        } else {
            btnPostpone.visibility = View.GONE
        }
    }

    private fun renderWeightControls(weightKg: Double?, c: ThemeColors) {
        tvWeightSettingLabel.setTextColor(c.textSecondary)
        tvWeightSettingVal.text = if (weightKg != null && weightKg > 0.0) {
            "${Exercise.formatWeightKg(weightKg)} ${I18n.tr("кг", "kg", "kg", "kg", "kg", "kg")}"
        } else {
            I18n.tr("Власна вага", "Bodyweight", "Masa ciała", "Eigengewicht", "Peso corporal", "Peso corporal")
        }
        tvWeightSettingVal.setTextColor(if (weightKg != null && weightKg > 0.0) c.accent else c.textMuted)
        btnWeightMinus.background = ThemeManager.pillOutlineBg(this, c)
        btnWeightMinus.setTextColor(c.textPrimary)
        btnWeightPlus.background = ThemeManager.pillOutlineBg(this, c)
        btnWeightPlus.setTextColor(c.textPrimary)
    }

    private fun adjustExerciseWeight(deltaKg: Double) {
        val ex = repository.getExerciseById(exerciseId) ?: return
        val current = ex.weightKg ?: 0.0
        val next = (current + deltaKg).coerceIn(0.0, 500.0)
        val finalWeight = if (next <= 0.0) null else kotlin.math.round(next * 10.0) / 10.0
        repository.updateExerciseWeight(ex.id, finalWeight, LocalDate.now())
        TodayWidgetProvider.requestUpdate(this)
        render()
    }

    private fun showWeightInputDialog() {
        val ex = repository.getExerciseById(exerciseId) ?: return
        val c = ThemeManager.resolve(this)
        val pad = UiHelpers.dp(this, 18)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, UiHelpers.dp(this@ExerciseWorkoutActivity, 12), pad, UiHelpers.dp(this@ExerciseWorkoutActivity, 6))
        }
        val et = EditText(this).apply {
            hint = I18n.tr(
                "Напр.: 8 або 12.5 (0 = власна вага)",
                "e.g. 8 or 12.5 (0 = bodyweight)",
                "np. 8 lub 12.5 (0 = masa ciała)",
                "z. B. 8 oder 12.5 (0 = Eigengewicht)",
                "ej. 8 o 12.5 (0 = peso corporal)",
                "ex.: 8 ou 12.5 (0 = peso corporal)"
            )
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            ex.weightKg?.takeIf { it > 0.0 }?.let { setText(Exercise.formatWeightKg(it)) }
            background = ThemeManager.inputBg(this@ExerciseWorkoutActivity, c)
            setTextColor(c.textPrimary)
            setHintTextColor(c.textMuted)
            val p = UiHelpers.dp(this@ExerciseWorkoutActivity, 12)
            setPadding(p, p, p, p)
        }
        box.addView(et)

        val dlg = AlertDialog.Builder(this)
            .setTitle(I18n.tr("Додаткова вага (кг)", "Added weight (kg)", "Dodatkowy ciężar (kg)", "Zusatzgewicht (kg)", "Peso adicional (kg)", "Carga adicional (kg)"))
            .setView(box)
            .setPositiveButton(I18n.tr("Зберегти", "Save", "Zapisz", "Speichern", "Guardar", "Salvar")) { _, _ ->
                val raw = et.text.toString().trim().replace(',', '.')
                val kg = raw.toDoubleOrNull()
                val finalKg = if (raw.isEmpty() || kg == null || kg <= 0.0) null else kg.coerceAtMost(500.0)
                repository.updateExerciseWeight(ex.id, finalKg, LocalDate.now())
                TodayWidgetProvider.requestUpdate(this)
                render()
            }
            .setNeutralButton(I18n.tr("Власна вага", "Bodyweight", "Masa ciała", "Eigengewicht", "Peso corporal", "Peso corporal")) { _, _ ->
                repository.updateExerciseWeight(ex.id, null, LocalDate.now())
                TodayWidgetProvider.requestUpdate(this)
                render()
            }
            .setNegativeButton(I18n.tr("Скасувати", "Cancel", "Anuluj", "Abbrechen", "Cancelar", "Cancelar"), null)
            .create()
        dlg.setOnShowListener { ThemeManager.styleDialog(dlg, c) }
        dlg.show()
    }

    private fun saveSessionNote(showToast: Boolean) {
        if (!::etSessionNote.isInitialized) return
        val text = etSessionNote.text.toString().trim()
        repository.setExerciseSessionNote(exerciseId, text, LocalDate.now())
        lastLoadedNoteForId = "$exerciseId:$text"
        if (showToast) {
            Toast.makeText(
                this,
                if (text.isNotEmpty()) {
                    I18n.tr("Нотатку збережено ✓", "Note saved ✓", "Notatka zapisana ✓", "Notiz gespeichert ✓", "Nota guardada ✓", "Nota salva ✓")
                } else {
                    I18n.tr("Нотатку очищено", "Note cleared", "Notatka wyczyszczona", "Notiz gelöscht", "Nota borrada", "Nota limpa")
                },
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun renderAiAdviceCard(exId: String, highlightHard: Boolean, today: LocalDate, c: ThemeColors) {
        if (!GeminiConfig.hasApiKey(this)) {
            aiCard.visibility = View.GONE
            return
        }
        aiCard.visibility = View.VISIBLE
        aiCard.background = if (highlightHard) ThemeManager.cardEasyBg(this, c) else ThemeManager.cardBg(this, c)
        tvWorkoutAiTitle.text = if (highlightHard) {
            I18n.tr(
                "✨ Було важко? Порада ШІ по вправі",
                "✨ Felt tough? AI advice for this exercise",
                "✨ Było ciężko? Porada AI dla ćwiczenia",
                "✨ War es schwer? KI-Tipp zur Übung",
                "✨ ¿Fue duro? Consejo IA para este ejercicio",
                "✨ Foi pesado? Dica de IA para este exercício"
            )
        } else {
            I18n.tr(
                "✨ Порада ШІ по цій вправі",
                "✨ AI tip for this exercise",
                "✨ Porada AI dla tego ćwiczenia",
                "✨ KI-Tipp für diese Übung",
                "✨ Consejo IA para este ejercicio",
                "✨ Dica de IA para este exercício"
            )
        }
        tvWorkoutAiTitle.setTextColor(if (highlightHard) c.easyAccent else c.accent)

        val cached = GeminiConfig.getExerciseAdviceCache(this, today.toString(), exId)
        btnWorkoutAiAsk.isEnabled = !loadingAiAdvice
        btnWorkoutAiAsk.text = when {
            loadingAiAdvice -> I18n.tr("Аналіз…", "Analyzing…", "Analiza…", "Analyse…", "Analizando…", "Analisando…")
            cached != null -> I18n.tr("↻ Оновити", "↻ Refresh", "↻ Odśwież", "↻ Aktualisieren", "↻ Actualizar", "↻ Atualizar")
            else -> I18n.tr("Порада ШІ", "AI advice", "Porada AI", "KI-Tipp", "Consejo IA", "Dica IA")
        }
        btnWorkoutAiAsk.background = if (highlightHard && cached == null) {
            ThemeManager.pillEasyBg(this, c)
        } else {
            ThemeManager.pillDoneBg(this, c)
        }
        btnWorkoutAiAsk.setTextColor(if (highlightHard && cached == null) c.easyAccent else c.accent)

        if (!cached.isNullOrBlank()) {
            tvWorkoutAiBody.visibility = View.VISIBLE
            tvWorkoutAiBody.text = cached
            tvWorkoutAiBody.setTextColor(c.textPrimary)
        } else if (loadingAiAdvice) {
            tvWorkoutAiBody.visibility = View.VISIBLE
            tvWorkoutAiBody.text = I18n.tr(
                "Gemini аналізує твою історію по цій вправі…",
                "Gemini is analyzing your history for this exercise…",
                "Gemini analizuje Twoją historię tego ćwiczenia…",
                "Gemini analysiert deinen Verlauf für diese Übung…",
                "Gemini está analizando tu historial de este ejercicio…",
                "O Gemini está analisando seu histórico neste exercício…"
            )
            tvWorkoutAiBody.setTextColor(c.textMuted)
        } else {
            tvWorkoutAiBody.visibility = View.GONE
        }
    }

    private fun requestExerciseAiAdvice() {
        if (loadingAiAdvice) return
        saveSessionNote(showToast = false)
        loadingAiAdvice = true
        render()
        GeminiClient.analyzeSingleExercise(this, repository, exerciseId, LocalDate.now()) { res ->
            loadingAiAdvice = false
            if (res is GeminiResult.Error) {
                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
            }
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
            I18n.tr(
                "Час вийшов — підхід $setNum з $plannedSets зараховано!",
                "Time's up — set $setNum of $plannedSets completed!",
                "Czas minął — seria $setNum z $plannedSets zaliczona!",
                "Zeit um — Satz $setNum von $plannedSets erledigt!",
                "¡Tiempo! Serie $setNum de $plannedSets completada",
                "Tempo esgotado — série $setNum de $plannedSets concluída!"
            )
        } else {
            I18n.tr(
                "Підхід $setNum з $plannedSets зараховано",
                "Set $setNum of $plannedSets completed",
                "Seria $setNum z $plannedSets zaliczona",
                "Satz $setNum von $plannedSets erledigt",
                "Serie $setNum de $plannedSets completada",
                "Série $setNum de $plannedSets concluída"
            )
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
        tvRestBadge.text = I18n.tr(
            "ВІДПОЧИНОК ДО ПІДХОДУ $restNextSetNumber",
            "REST BEFORE SET $restNextSetNumber",
            "PRZERWA PRZED SERIĄ $restNextSetNumber",
            "PAUSE VOR SATZ $restNextSetNumber",
            "DESCANSO ANTES DE SERIE $restNextSetNumber",
            "DESCANSO ANTES DA SÉRIE $restNextSetNumber"
        )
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
        tvRestSettingVal.text = if (currentRestSec <= 0) {
            I18n.tr("Вимк.", "Off", "Wył.", "Aus", "Off", "Off")
        } else formatMmSs(currentRestSec.toLong())
        tvRestSettingVal.setTextColor(c.accent)
        btnRestPresetMinus.background = ThemeManager.pillOutlineBg(this, c)
        btnRestPresetMinus.setTextColor(c.textPrimary)
        btnRestPresetPlus.background = ThemeManager.pillOutlineBg(this, c)
        btnRestPresetPlus.setTextColor(c.textPrimary)

        llRestPresets.removeAllViews()
        val offLabel = I18n.tr("Вимк", "Off", "Wył", "Aus", "Off", "Off")
        val sUnit = I18n.tr("с", "s", "s", "s", "s", "s")
        val mUnit = I18n.tr("хв", "m", "m", "m", "m", "m")
        val presets = listOf(0 to offLabel, 60 to "60$sUnit", 90 to "90$sUnit", 120 to "2$mUnit", 150 to "2.5$mUnit", 180 to "3$mUnit")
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
            I18n.tr(
                "Перерву для «${ex.name}» вимкнено та збережено",
                "Rest timer for «${ex.name}» turned off & saved",
                "Przerwa dla «${ex.name}» wyłączona i zapisana",
                "Pause für «${ex.name}» deaktiviert & gespeichert",
                "Descanso para «${ex.name}» desactivado y guardado",
                "Descanso para «${ex.name}» desativado e salvo"
            )
        } else {
            I18n.tr(
                "Перерву ${formatMmSs(clamped.toLong())} збережено для «${ex.name}»",
                "Rest ${formatMmSs(clamped.toLong())} saved for «${ex.name}»",
                "Przerwa ${formatMmSs(clamped.toLong())} zapisana dla «${ex.name}»",
                "Pause ${formatMmSs(clamped.toLong())} für «${ex.name}» gespeichert",
                "Descanso ${formatMmSs(clamped.toLong())} guardado para «${ex.name}»",
                "Descanso ${formatMmSs(clamped.toLong())} salvo para «${ex.name}»"
            )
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
        lastExCueSec = -1
        updateKeepScreenOn()
        updateExTimerUi()
        exTimer = object : CountDownTimer(exTimerRemainingMs, 100L) {
            override fun onTick(millisUntilFinished: Long) {
                exTimerRemainingMs = millisUntilFinished
                val secLeft = ((millisUntilFinished + 999L) / 1000L).toInt()
                if (secLeft != lastExCueSec) {
                    lastExCueSec = secLeft
                    maybePlayCountdownTick(secLeft, (exTimerTotalMs / 1000L).toInt())
                }
                updateExTimerUi()
            }

            override fun onFinish() {
                exTimerRemainingMs = 0L
                exTimerRunning = false
                lastExCueSec = -1
                updateKeepScreenOn()
                updateExTimerUi()
                UiHelpers.vibrateGentle(this@ExerciseWorkoutActivity, 320L)
                playFinishTone()
                NotificationHelper.showTimerAlertNotification(
                    this@ExerciseWorkoutActivity,
                    I18n.tr(
                        "$exName — час вийшов!",
                        "$exName — time's up!",
                        "$exName — czas minął!",
                        "$exName — Zeit um!",
                        "$exName — ¡tiempo terminado!",
                        "$exName — tempo esgotado!"
                    ),
                    I18n.tr(
                        "Підхід $setNum з $plannedSets зараховано",
                        "Set $setNum of $plannedSets completed",
                        "Seria $setNum z $plannedSets zaliczona",
                        "Satz $setNum von $plannedSets erledigt",
                        "Serie $setNum de $plannedSets completada",
                        "Série $setNum de $plannedSets concluída"
                    )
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
            exTimerRunning -> I18n.tr("Пауза", "Pause", "Pauza", "Pause", "Pausa", "Pausa")
            exTimerRemainingMs <= 0L -> I18n.tr("Заново", "Again", "Od nowa", "Neu", "Otra vez", "De novo")
            exTimerRemainingMs < exTimerTotalMs -> I18n.tr("Продовжити", "Resume", "Wznów", "Weiter", "Seguir", "Continuar")
            else -> I18n.tr("Старт", "Start", "Start", "Start", "Iniciar", "Iniciar")
        }
    }

    private fun startRestTimer(exName: String, nextSetNum: Int, durationSec: Int) {
        stopRestTimer(updateUi = false)
        restNextSetNumber = nextSetNum
        restTotalMs = durationSec.coerceAtLeast(5) * 1000L
        restRemainingMs = restTotalMs
        restRunning = true
        lastRestCueSec = -1
        updateKeepScreenOn()
        styleRestCard(ThemeManager.resolve(this))

        restTimer = object : CountDownTimer(restRemainingMs, 200L) {
            override fun onTick(millisUntilFinished: Long) {
                restRemainingMs = millisUntilFinished
                val secLeft = ((millisUntilFinished + 999L) / 1000L).toInt()
                if (secLeft != lastRestCueSec) {
                    lastRestCueSec = secLeft
                    maybePlayCountdownTick(secLeft, (restTotalMs / 1000L).toInt())
                }
                updateRestUi()
            }

            override fun onFinish() {
                restRemainingMs = 0L
                restRunning = false
                restTimer = null
                lastRestCueSec = -1
                updateKeepScreenOn()
                restCard.visibility = View.GONE
                UiHelpers.vibrateGentle(this@ExerciseWorkoutActivity, 280L)
                playFinishTone()
                NotificationHelper.showTimerAlertNotification(
                    this@ExerciseWorkoutActivity,
                    I18n.tr("Відпочинок завершено", "Rest finished", "Przerwa zakończona", "Pause beendet", "Descanso terminado", "Descanso finalizado"),
                    I18n.tr(
                        "$exName · Час для підходу $nextSetNum",
                        "$exName · Time for set $nextSetNum",
                        "$exName · Czas na serię $nextSetNum",
                        "$exName · Zeit für Satz $nextSetNum",
                        "$exName · Hora de la serie $nextSetNum",
                        "$exName · Hora da série $nextSetNum"
                    )
                )
                Toast.makeText(
                    this@ExerciseWorkoutActivity,
                    I18n.tr(
                        "Відпочинок завершено — час для підходу $nextSetNum",
                        "Rest finished — time for set $nextSetNum",
                        "Przerwa zakończona — czas na serię $nextSetNum",
                        "Pause beendet — Zeit für Satz $nextSetNum",
                        "Descanso terminado — hora de la serie $nextSetNum",
                        "Descanso finalizado — hora da série $nextSetNum"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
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

    private fun ensureToneGenerator(): ToneGenerator? {
        if (toneGenerator == null) {
            toneGenerator = try {
                ToneGenerator(AudioManager.STREAM_MUSIC, 65)
            } catch (_: Exception) {
                null
            }
        }
        return toneGenerator
    }

    private fun maybePlayCountdownTick(secLeft: Int, totalSec: Int) {
        if (!NotificationHelper.isTimerSoundsEnabled(this)) return
        try {
            when {
                secLeft in 1..3 -> ensureToneGenerator()?.startTone(ToneGenerator.TONE_PROP_BEEP, 75)
                secLeft == 10 && totalSec >= 25 -> ensureToneGenerator()?.startTone(ToneGenerator.TONE_PROP_ACK, 110)
            }
        } catch (_: Exception) {
            // Ignore audio errors
        }
    }

    private fun playFinishTone() {
        if (!NotificationHelper.isTimerSoundsEnabled(this)) return
        try {
            ensureToneGenerator()?.startTone(ToneGenerator.TONE_PROP_BEEP2, 260)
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
