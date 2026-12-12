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
            btnGlobalEasy.text = I18n.tr("Легкий ✓", "Easy ✓", "Lekki ✓", "Leicht ✓", "Suave ✓", "Leve ✓")
            btnGlobalEasy.background = ThemeManager.pillEasyBg(context, c)
            btnGlobalEasy.setTextColor(c.easyAccent)
        } else {
            btnGlobalEasy.text = I18n.tr("Легкий день", "Easy day", "Lekki dzień", "Leichter Tag", "Día suave", "Dia leve")
            btnGlobalEasy.background = ThemeManager.pillOutlineBg(context, c)
            btnGlobalEasy.setTextColor(c.textSecondary)
        }

        if (summary.isSkippedToday) {
            btnSkipToday.text = I18n.tr("Пропущено ✓", "Skipped ✓", "Pominięto ✓", "Überspr. ✓", "Omitido ✓", "Pulado ✓")
            btnSkipToday.background = ThemeManager.pillEasyBg(context, c)
            btnSkipToday.setTextColor(c.easyAccent)
        } else {
            btnSkipToday.text = I18n.tr("Пропустити", "Skip day", "Pomiń dzień", "Überspringen", "Omitir", "Pular")
            btnSkipToday.background = ThemeManager.pillOutlineBg(context, c)
            btnSkipToday.setTextColor(c.textSecondary)
        }

        if (summary.isPausedToday) {
            btnTakePause.text = I18n.tr("Пауза ✓", "Paused ✓", "Pauza ✓", "Pause ✓", "Pausa ✓", "Pausa ✓")
            btnTakePause.background = ThemeManager.pillEasyBg(context, c)
            btnTakePause.setTextColor(c.easyAccent)
        } else {
            btnTakePause.text = I18n.tr("Взяти паузу", "Take pause", "Zrób pauzę", "Pause", "Pausa", "Pausa")
            btnTakePause.background = ThemeManager.pillOutlineBg(context, c)
            btnTakePause.setTextColor(c.textSecondary)
        }

        val total = summary.totalRequiredCount
        val done = summary.completedRequiredCount
        val hasAnyExercises = repository.getExercises().isNotEmpty()
        quickActionsRow.visibility = if (hasAnyExercises) View.VISIBLE else View.GONE

        when {
            !hasAnyExercises -> {
                tvProgressTitle.text = I18n.tr(
                    "Графік ще не створено",
                    "No schedule yet",
                    "Brak planu treningowego",
                    "Noch kein Trainingsplan",
                    "Aún no hay plan",
                    "Sem plano ainda"
                )
                tvProgressSubtitle.text = I18n.tr(
                    "Додайте вправи вручну, з бібліотеки шаблонів або через JSON",
                    "Add exercises manually, from templates, or via JSON",
                    "Dodaj ćwiczenia ręcznie, z szablonów lub przez JSON",
                    "Füge Übungen manuell, aus Vorlagen oder per JSON hinzu",
                    "Añade ejercicios manualmente, desde plantillas o por JSON",
                    "Adicione exercícios manualmente, dos modelos ou via JSON"
                )
                progressBar.progress = 0
            }
            summary.isPausedToday -> {
                val untilStr = summary.pauseUntilDate?.let {
                    try { DayNamesUa.formatDateFull(LocalDate.parse(it)) } catch (_: Exception) { it }
                } ?: ""
                tvProgressTitle.text = I18n.tr(
                    "Пауза до $untilStr",
                    "Paused until $untilStr",
                    "Pauza do $untilStr",
                    "Pause bis $untilStr",
                    "En pausa hasta $untilStr",
                    "Em pausa até $untilStr"
                )
                tvProgressSubtitle.text = if (summary.pauseReason.isNotBlank()) {
                    I18n.tr(
                        "Причина: ${summary.pauseReason} · сповіщення вимкнено",
                        "Reason: ${summary.pauseReason} · reminders muted",
                        "Powód: ${summary.pauseReason} · przypomnienia wyciszone",
                        "Grund: ${summary.pauseReason} · Erinnerungen stumm",
                        "Motivo: ${summary.pauseReason} · avisos silenciados",
                        "Motivo: ${summary.pauseReason} · avisos silenciados"
                    )
                } else {
                    I18n.tr(
                        "Нагадування вимкнено, прогресія збережена без штрафів",
                        "Reminders muted, progression preserved with no penalties",
                        "Przypomnienia wyciszone, progresja zachowana bez kar",
                        "Erinnerungen stumm, Fortschritt ohne Strafen erhalten",
                        "Avisos silenciados, progresión guardada sin penalizaciones",
                        "Avisos silenciados, progressão salva sem penalidades"
                    )
                }
                progressBar.progress = 100
            }
            summary.isSkippedToday -> {
                tvProgressTitle.text = I18n.tr(
                    "Сьогодні день пропущено",
                    "Today is skipped",
                    "Dzisiaj dzień pominięty",
                    "Heute übersprungen",
                    "Hoy omitido",
                    "Hoje pulado"
                )
                tvProgressSubtitle.text = if (summary.skipReason.isNotBlank()) {
                    I18n.tr(
                        "Причина: ${summary.skipReason} · без штрафів у календарі",
                        "Reason: ${summary.skipReason} · no penalty in calendar",
                        "Powód: ${summary.skipReason} · bez kary w kalendarzu",
                        "Grund: ${summary.skipReason} · keine Strafe im Kalender",
                        "Motivo: ${summary.skipReason} · sin penalización",
                        "Motivo: ${summary.skipReason} · sem penalidade"
                    )
                } else {
                    I18n.tr(
                        "Відпочивайте спокійно — без пропуску в календарі",
                        "Rest easy — no missed mark in calendar",
                        "Odpocznij spokojnie — bez zaległości w kalendarzu",
                        "Ruhe dich aus — kein Fehltag im Kalender",
                        "Descansa tranquilo — sin falta en el calendario",
                        "Descanse tranquilo — sem falta no calendário"
                    )
                }
                progressBar.progress = 100
            }
            total == 0 && summary.optionalItems.isEmpty() -> {
                tvProgressTitle.text = I18n.tr("День відпочинку", "Rest day", "Dzień odpoczynku", "Ruhetag", "Día de descanso", "Dia de descanso")
                tvProgressSubtitle.text = I18n.tr(
                    "Запланованих вправ немає — дайте тілу відновитися",
                    "No exercises scheduled — let your body recover",
                    "Brak zaplanowanych ćwiczeń — daj ciału odpocząć",
                    "Keine Übungen geplant — lass deinen Körper regenerieren",
                    "Sin ejercicios planeados — deja que tu cuerpo se recupere",
                    "Sem exercícios planejados — deixe seu corpo se recuperar"
                )
                progressBar.progress = 100
            }
            total == 0 -> {
                tvProgressTitle.text = I18n.tr(
                    "Основних вправ немає",
                    "No required exercises",
                    "Brak głównych ćwiczeń",
                    "Keine Pflichtübungen",
                    "Sin ejercicios principales",
                    "Sem exercícios principais"
                )
                tvProgressSubtitle.text = I18n.tr(
                    "Є опціональні вправи: виконано ${summary.completedOptionalCount} з ${summary.optionalItems.size}",
                    "Optional exercises: ${summary.completedOptionalCount} of ${summary.optionalItems.size} done",
                    "Ćwiczenia opcjonalne: wykonano ${summary.completedOptionalCount} z ${summary.optionalItems.size}",
                    "Optionale Übungen: ${summary.completedOptionalCount} von ${summary.optionalItems.size} erledigt",
                    "Ejercicios opcionales: ${summary.completedOptionalCount} de ${summary.optionalItems.size} hechos",
                    "Exercícios opcionais: ${summary.completedOptionalCount} de ${summary.optionalItems.size} feitos"
                )
                val pct = if (summary.optionalItems.isNotEmpty()) {
                    (summary.completedOptionalCount * 100) / summary.optionalItems.size
                } else 100
                progressBar.progress = pct
            }
            else -> {
                tvProgressTitle.text = I18n.tr(
                    "Виконано $done з $total",
                    "Completed $done of $total",
                    "Wykonano $done z $total",
                    "Erledigt: $done von $total",
                    "Completados $done de $total",
                    "Concluídos $done de $total"
                )
                tvProgressSubtitle.text = when {
                    summary.isDeloadActive -> I18n.tr(
                        "Тиждень відновлення (Deload −${summary.deloadPercent}%) — спокійний темп",
                        "Recovery week (Deload −${summary.deloadPercent}%) — easy pace",
                        "Tydzień regeneracji (Deload −${summary.deloadPercent}%) — spokojne tempo",
                        "Erholungswoche (Deload −${summary.deloadPercent}%) — ruhiges Tempo",
                        "Semana de descarga (Deload −${summary.deloadPercent}%) — ritmo suave",
                        "Semana de recuperação (Deload −${summary.deloadPercent}%) — ritmo leve"
                    )
                    summary.globalEasyDay -> I18n.tr(
                        "Легкий режим активний — норми пом’якшено без штрафів",
                        "Easy mode active — targets softened with no penalties",
                        "Tryb lekki aktywny — cele złagodzone bez kar",
                        "Leichter Modus aktiv — Ziele sanft reduziert",
                        "Modo suave activo — metas reducidas sin penalización",
                        "Modo leve ativo — metas reduzidas sem penalidades"
                    )
                    done == total -> I18n.tr(
                        "Усі заплановані вправи на сьогодні виконано",
                        "All scheduled exercises for today are done",
                        "Wszystkie zaplanowane ćwiczenia na dziś wykonane",
                        "Alle heutigen Übungen sind abgeschlossen",
                        "Todos los ejercicios de hoy completados",
                        "Todos os exercícios de hoje foram concluídos"
                    )
                    else -> I18n.tr(
                        "Спокійний темп, помірна прогресія без поспіху",
                        "Steady pace, gentle progression without rushing",
                        "Spokojne tempo, łagodna progresja bez pośpiechu",
                        "Ruhiges Tempo, sanfte Progression ohne Eile",
                        "Ritmo tranquilo, progresión suave sin prisas",
                        "Ritmo tranquilo, progressão suave sem pressa"
                    )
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
                text = I18n.tr(
                    "ОПЦІОНАЛЬНО СЬОГОДНІ",
                    "OPTIONAL TODAY",
                    "OPCJONALNIE DZIŚ",
                    "HEUTE OPTIONAL",
                    "OPCIONAL HOY",
                    "OPCIONAL HOJE"
                )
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
                text = I18n.tr(
                    "Складіть свій графік",
                    "Build your schedule",
                    "Stwórz swój plan",
                    "Erstelle deinen Plan",
                    "Crea tu plan",
                    "Monte sua agenda"
                )
                textSize = 18f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(c.textPrimary)
            })
            addView(TextView(context).apply {
                text = I18n.tr(
                    "Почніть з нуля, оберіть вправу з бібліотеки шаблонів або імпортуйте готовий JSON. При першому виконанні додаток запропонує заміряти комфортний максимум і сам розрахує м’яку норму.",
                    "Start from scratch, pick exercises from the template library, or import a JSON plan. On your first session, the app measures your comfortable max and calculates a gentle target automatically.",
                    "Zacznij od zera, wybierz ćwiczenia z biblioteki szablonów lub zaimportuj JSON. Przy pierwszym podejściu aplikacja zmierzy komfortowe maksimum i wyliczy łagodny cel.",
                    "Starte von Null, wähle Übungen aus den Vorlagen oder importiere einen JSON-Plan. Beim ersten Mal misst die App dein angenehmes Maximum und berechnet ein sanftes Ziel.",
                    "Empieza desde cero, elige de la biblioteca de plantillas o importa un JSON. En tu primera sesión mediremos tu máximo cómodo para calcular una meta suave.",
                    "Comece do zero, escolha na biblioteca de modelos ou importe um JSON. Na primeira sessão o app mede seu máximo confortável e calcula uma meta suave."
                )
                textSize = 13f
                setTextColor(c.textSecondary)
                setPadding(0, UiHelpers.dp(context, 6), 0, UiHelpers.dp(context, 14))
            })

            addView(TextView(context).apply {
                text = I18n.tr(
                    "+ Додати першу вправу",
                    "+ Add first exercise",
                    "+ Dodaj pierwsze ćwiczenie",
                    "+ Erste Übung hinzufügen",
                    "+ Añadir primer ejercicio",
                    "+ Adicionar primeiro exercício"
                )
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
                            showToast(I18n.tr("Додано «${ex.name}»", "Added «${ex.name}»", "Dodano «${ex.name}»", "Hinzugefügt: «${ex.name}»", "Añadido «${ex.name}»", "Adicionado «${ex.name}»"))
                        }
                    ).show()
                }
            })

            addView(TextView(context).apply {
                text = I18n.tr(
                    "Обрати із бібліотеки шаблонів (9)",
                    "Pick from templates (9)",
                    "Wybierz z szablonów (9)",
                    "Aus Vorlagen wählen (9)",
                    "Elegir de plantillas (9)",
                    "Escolher dos modelos (9)"
                )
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
                                showToast(I18n.tr("Додано «${ex.name}»", "Added «${ex.name}»", "Dodano «${ex.name}»", "Hinzugefügt: «${ex.name}»", "Añadido «${ex.name}»", "Adicionado «${ex.name}»"))
                            }
                        ).show()
                    }.show()
                }
            })

            addView(TextView(context).apply {
                text = I18n.tr(
                    "Імпортувати план із JSON",
                    "Import plan from JSON",
                    "Importuj plan z JSON",
                    "Plan aus JSON importieren",
                    "Importar plan desde JSON",
                    "Importar plano de JSON"
                )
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
                text = if (isMultiPause) {
                    I18n.tr("⏸ Тренування на паузі", "⏸ Workouts paused", "⏸ Treningi na pauzie", "⏸ Training pausiert", "⏸ Entrenamiento en pausa", "⏸ Treinos em pausa")
                } else {
                    I18n.tr("⏸ Сьогодні день пропущено", "⏸ Today is skipped", "⏸ Dzisiaj dzień pominięty", "⏸ Heute übersprungen", "⏸ Hoy omitido", "⏸ Hoje pulado")
                }
                textSize = 18f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(c.easyAccent)
            })

            val bodyLines = buildList {
                if (isMultiPause && untilFormatted.isNotBlank()) {
                    add(I18n.tr(
                        "Пауза діє до: $untilFormatted (включно).",
                        "Paused through: $untilFormatted.",
                        "Pauza trwa do: $untilFormatted (włącznie).",
                        "Pausiert bis einschließlich: $untilFormatted.",
                        "En pausa hasta: $untilFormatted (inclusive).",
                        "Em pausa até: $untilFormatted (inclusive)."
                    ))
                }
                if (reason.isNotBlank()) {
                    add(I18n.tr(
                        "Причина: $reason.",
                        "Reason: $reason.",
                        "Powód: $reason.",
                        "Grund: $reason.",
                        "Motivo: $reason.",
                        "Motivo: $reason."
                    ))
                }
                add(I18n.tr(
                    "Нагадування вимкнено, дні позначені в календарі як пауза без червоних пропусків, а твоя прогресія повністю збережена.",
                    "Reminders are muted, days are marked as paused without missed penalties, and your progression is fully preserved.",
                    "Przypomnienia są wyciszone, dni oznaczone jako pauza bez czerwonych zaległości, a progresja jest w pełni zachowana.",
                    "Erinnerungen sind stumm, Tage ohne rote Fehltage markiert und dein Fortschritt bleibt vollständig erhalten.",
                    "Avisos silenciados, días marcados en pausa sin penalizaciones y tu progresión queda intacta.",
                    "Avisos silenciados, dias marcados como pausa sem penalidades e sua progressão permanece intacta."
                ))
            }.joinToString("\n")

            addView(TextView(context).apply {
                text = bodyLines
                textSize = 13f
                setTextColor(c.textPrimary)
                setLineSpacing(UiHelpers.dp(context, 2).toFloat(), 1f)
                setPadding(0, UiHelpers.dp(context, 8), 0, UiHelpers.dp(context, 14))
            })

            addView(TextView(context).apply {
                text = if (isMultiPause) {
                    I18n.tr("Завершити паузу достроково", "End pause early", "Zakończ pauzę wcześniej", "Pause vorzeitig beenden", "Terminar pausa antes", "Encerrar pausa antes")
                } else {
                    I18n.tr("Повернутися до тренувань сьогодні", "Resume training today", "Wróć do treningu dziś", "Heute wieder trainieren", "Volver a entrenar hoy", "Voltar a treinar hoje")
                }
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
            text = I18n.tr(
                "День буде позначено як пауза без червоного пропуску і без втрати прогресії. Нагадування на сьогодні вимкнуться.",
                "Today will be marked as paused with no missed mark and no progression loss. Today's reminders will be muted.",
                "Dzień zostanie oznaczony jako pauza bez czerwonej zaległości i bez utraty progresji. Dzisiejsze przypomnienia zostaną wyciszone.",
                "Heute wird als Pause ohne Fehltag und ohne Fortschrittsverlust markiert. Heutige Erinnerungen werden stummgeschaltet.",
                "Hoy se marcará como pausa sin falta ni pérdida de progresión. Los recordatorios de hoy se silenciarán.",
                "Hoje será marcado como pausa sem falta e sem perder progressão. Os lembretes de hoje serão silenciados."
            )
            textSize = 12.5f
            setTextColor(c.textSecondary)
        })

        val etReason = EditText(context).apply {
            hint = I18n.tr("Причина (необов’язково)", "Reason (optional)", "Powód (opcjonalnie)", "Grund (optional)", "Motivo (opcional)", "Motivo (opcional)")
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

        val quickReasons = listOf(
            I18n.tr("Немає часу", "No time", "Brak czasu", "Keine Zeit", "Sin tiempo", "Sem tempo"),
            I18n.tr("Погане самопочуття", "Not feeling well", "Złe samopoczucie", "Unwohlsein", "Malestar", "Indisposição"),
            I18n.tr("У дорозі", "Traveling", "W podróży", "Unterwegs", "De viaje", "Viajando"),
            I18n.tr("Потрібен відпочинок", "Need rest", "Potrzebny odpoczynek", "Brauche Ruhe", "Necesito descanso", "Preciso descansar")
        )
        containerView.addView(buildQuickChipsGrid(quickReasons, c) { chosen ->
            etReason.setText(chosen)
            etReason.setSelection(chosen.length)
        })
        containerView.addView(etReason)

        val dlg = AlertDialog.Builder(context)
            .setTitle(I18n.tr("Пропустити сьогодні?", "Skip today?", "Pominąć dzisiaj?", "Heute überspringen?", "¿Omitir hoy?", "Pular hoje?"))
            .setView(containerView)
            .setPositiveButton(I18n.tr("Пропустити день", "Skip day", "Pomiń dzień", "Überspringen", "Omitir día", "Pular dia")) { _, _ ->
                val fb = repository.skipDay(etReason.text.toString(), today)
                fb.message?.let { showToast(it) }
                onDataChanged()
                render()
            }
            .setNegativeButton(I18n.tr("Скасувати", "Cancel", "Anuluj", "Abbrechen", "Cancelar", "Cancelar"), null)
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
            text = I18n.tr(
                "На скільки днів взяти паузу?",
                "How many days to pause?",
                "Na ile dni wziąć pauzę?",
                "Für wie viele Tage pausieren?",
                "¿Cuántos días de pausa?",
                "Quantos dias de pausa?"
            )
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(c.textPrimary)
        })

        val etDays = EditText(context).apply {
            hint = I18n.tr("Кількість днів (1–60)", "Number of days (1–60)", "Liczba dni (1–60)", "Anzahl Tage (1–60)", "Número de días (1–60)", "Número de dias (1–60)")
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

        val dayPresets = listOf(
            I18n.tr("2 дні", "2d", "2 dni", "2 T.", "2 d", "2 d") to 2,
            I18n.tr("3 дні", "3d", "3 dni", "3 T.", "3 d", "3 d") to 3,
            I18n.tr("5 днів", "5d", "5 dni", "5 T.", "5 d", "5 d") to 5,
            I18n.tr("7 днів", "7d", "7 dni", "7 T.", "7 d", "7 d") to 7,
            I18n.tr("14 днів", "14d", "14 dni", "14 T.", "14 d", "14 d") to 14
        )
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
            text = I18n.tr(
                "Чому береш паузу? (необов’язково)",
                "Why are you pausing? (optional)",
                "Dlaczego bierzesz pauzę? (opcjonalnie)",
                "Warum pausierst du? (optional)",
                "¿Por qué tomas una pausa? (opcional)",
                "Por que está fazendo pausa? (opcional)"
            )
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(c.textPrimary)
            setPadding(0, UiHelpers.dp(context, 12), 0, 0)
        })

        val etReason = EditText(context).apply {
            hint = I18n.tr(
                "Напр.: застуда, відпустка, відновлення…",
                "e.g. cold, vacation, recovery…",
                "np. przeziębienie, urlop, regeneracja…",
                "z. B. Erkältung, Urlaub, Erholung…",
                "ej. resfriado, vacaciones, recuperación…",
                "ex.: gripe, férias, recuperação…"
            )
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

        val pauseReasons = listOf(
            I18n.tr("Хвороба / застуда", "Illness / cold", "Choroba / przeziębienie", "Krankheit / Erkältung", "Enfermedad / resfriado", "Doença / gripe"),
            I18n.tr("Відпустка / дорога", "Vacation / travel", "Urlop / podróż", "Urlaub / Reise", "Vacaciones / viaje", "Férias / viagem"),
            I18n.tr("Відновлення", "Recovery", "Regeneracja", "Erholung", "Recuperación", "Recuperação"),
            I18n.tr("Багато справ", "Busy schedule", "Dużo spraw", "Viel zu tun", "Muy ocupado", "Rotina corrida")
        )
        containerView.addView(buildQuickChipsGrid(pauseReasons, c) { chosen ->
            etReason.setText(chosen)
            etReason.setSelection(chosen.length)
        })
        containerView.addView(etReason)

        val dlg = AlertDialog.Builder(context)
            .setTitle(I18n.tr("Взяти паузу", "Take a pause", "Zrób pauzę", "Pause einlegen", "Tomar una pausa", "Fazer uma pausa"))
            .setView(containerView)
            .setPositiveButton(I18n.tr("Увімкнути паузу", "Start pause", "Włącz pauzę", "Pause starten", "Iniciar pausa", "Iniciar pausa")) { _, _ ->
                val days = etDays.text.toString().trim().toIntOrNull()?.coerceIn(1, 60) ?: 3
                val fb = repository.startPause(days, etReason.text.toString(), today)
                fb.message?.let { showToast(it) }
                onDataChanged()
                render()
            }
            .setNegativeButton(I18n.tr("Скасувати", "Cancel", "Anuluj", "Abbrechen", "Cancelar", "Cancelar"), null)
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
                text = I18n.tr(
                    "Сьогодні день відпочинку",
                    "Today is a rest day",
                    "Dzisiaj dzień odpoczynku",
                    "Heute ist Ruhetag",
                    "Hoy es día de descanso",
                    "Hoje é dia de descanso"
                )
                textSize = 17f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(c.textPrimary)
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = I18n.tr(
                    "Відновлення — важлива частина м’якого й стабільного прогресу. За потреби ви можете додати вправу у вкладці «Вправи».",
                    "Recovery is a key part of steady progress. You can add exercises anytime in the «Exercises» tab.",
                    "Regeneracja to ważna część stabilnego progresu. W razie potrzeby dodaj ćwiczenie w zakładce «Ćwiczenia».",
                    "Erholung ist ein wichtiger Teil nachhaltigen Fortschritts. Du kannst jederzeit Übungen im Tab «Übungen» hinzufügen.",
                    "El descanso es clave para un progreso estable. Puedes añadir ejercicios en la pestaña «Ejercicios».",
                    "A recuperação é parte essencial do progresso. Você pode adicionar exercícios na aba «Exercícios»."
                )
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
            tvDeloadTitle.text = I18n.tr(
                "Тиждень відновлення (Deload −${summary.deloadPercent}%)",
                "Recovery week (Deload −${summary.deloadPercent}%)",
                "Tydzień regeneracji (Deload −${summary.deloadPercent}%)",
                "Erholungswoche (Deload −${summary.deloadPercent}%)",
                "Semana de descarga (Deload −${summary.deloadPercent}%)",
                "Semana de recuperação (Deload −${summary.deloadPercent}%)"
            )
            tvDeloadTitle.setTextColor(c.easyAccent)
            tvDeloadDesc.text = I18n.tr(
                "Активний до $untilFormatted. Норми м’яко знижено, серія прогресії збережена.",
                "Active through $untilFormatted. Targets gently reduced, progression streak preserved.",
                "Aktywny do $untilFormatted. Cele łagodnie obniżone, seria progresji zachowana.",
                "Aktiv bis $untilFormatted. Ziele sanft reduziert, Serie bleibt erhalten.",
                "Activa hasta $untilFormatted. Metas reducidas suavemente, racha guardada.",
                "Ativa até $untilFormatted. Metas reduzidas suavemente, sequência mantida."
            )
            tvDeloadDesc.setTextColor(c.textSecondary)

            btnDeloadPrimary.text = I18n.tr("Завершити достроково", "End early", "Zakończ wcześniej", "Vorzeitig beenden", "Terminar antes", "Encerrar antes")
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
            tvDeloadTitle.text = I18n.tr(
                "Час для м’якого відновлення?",
                "Time for a gentle recovery week?",
                "Czas na łagodną regenerację?",
                "Zeit für eine sanfte Erholungswoche?",
                "¿Hora de una semana de descarga?",
                "Hora de uma semana de recuperação?"
            )
            tvDeloadTitle.setTextColor(c.easyAccent)
            tvDeloadDesc.text = I18n.tr(
                "Останнім часом було багато навантаження або важких вправ. Тиждень Deload (−25% на 7 днів) допоможе суглобам і силам відновитися без втрати прогресії.",
                "Recent sessions had high load or hard effort. A Deload week (−25% for 7 days) helps joints and energy recover without losing progress.",
                "Ostatnio było dużo obciążeń lub trudnych sesji. Tydzień Deload (−25% na 7 dni) pomoże zregenerować stawy i siły bez utraty progresu.",
                "Zuletzt gab es viel Belastung oder harte Einheiten. Eine Deload-Woche (−25 % für 7 Tage) hilft Gelenken und Kraft ohne Fortschrittsverlust.",
                "Últimamente hubo mucha carga o sesiones duras. Una semana Deload (−25% por 7 días) ayuda a recuperarte sin perder progreso.",
                "Recentemente houve muita carga ou treinos duros. Uma semana Deload (−25% por 7 dias) ajuda na recuperação sem perder progresso."
            )
            tvDeloadDesc.setTextColor(c.textSecondary)

            btnDeloadPrimary.text = I18n.tr(
                "Увімкнути Deload (7 днів)",
                "Start Deload (7 days)",
                "Włącz Deload (7 dni)",
                "Deload starten (7 Tage)",
                "Activar Deload (7 días)",
                "Ativar Deload (7 dias)"
            )
            btnDeloadPrimary.background = ThemeManager.pillEasyBg(context, c)
            btnDeloadPrimary.setTextColor(c.easyAccent)
            btnDeloadPrimary.setOnClickListener {
                val fb = repository.startDeloadWeek(days = 7, reductionPercent = 25, fromDate = today)
                fb.message?.let { showToast(it) }
                onDataChanged()
                render()
            }
            btnDeloadSecondary.visibility = View.VISIBLE
            btnDeloadSecondary.text = I18n.tr("Пізніше", "Later", "Później", "Später", "Más tarde", "Depois")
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
            loadingAiSummary -> I18n.tr("Аналіз…", "Analyzing…", "Analiza…", "Analyse…", "Analizando…", "Analisando…")
            cached != null -> I18n.tr("↻ Оновити", "↻ Refresh", "↻ Odśwież", "↻ Aktualisieren", "↻ Actualizar", "↻ Atualizar")
            else -> I18n.tr("Розібрати день", "Analyze day", "Analizuj dzień", "Tag analysieren", "Analizar día", "Analisar dia")
        }

        if (!cached.isNullOrBlank()) {
            tvTodayAiBody.visibility = View.VISIBLE
            tvTodayAiBody.text = cached
            tvTodayAiBody.setTextColor(c.textPrimary)
        } else if (loadingAiSummary) {
            tvTodayAiBody.visibility = View.VISIBLE
            tvTodayAiBody.text = I18n.tr(
                "Gemini готує підсумок твого дня та поради на завтра…",
                "Gemini is preparing your daily summary and tips for tomorrow…",
                "Gemini przygotowuje podsumowanie dnia i wskazówki na jutro…",
                "Gemini erstellt deine Tageszusammenfassung und Tipps für morgen…",
                "Gemini está preparando tu resumen diario y consejos para mañana…",
                "O Gemini está preparando seu resumo diário e dicas para amanhã…"
            )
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
            needsCal -> I18n.tr(
                "Перший замір максимуму (${ex.startPercent}%)${ex.formatWeightSuffix(effWeight)}",
                "First max test (${ex.startPercent}%)${ex.formatWeightSuffix(effWeight)}",
                "Pierwszy test maks. (${ex.startPercent}%)${ex.formatWeightSuffix(effWeight)}",
                "Erster Max-Test (${ex.startPercent}%)${ex.formatWeightSuffix(effWeight)}",
                "Primer test máx. (${ex.startPercent}%)${ex.formatWeightSuffix(effWeight)}",
                "Primeiro teste máx. (${ex.startPercent}%)${ex.formatWeightSuffix(effWeight)}"
            )
            entry.isCalibration && isDone -> {
                val measured = entry.calibratedMax ?: entry.effectiveTarget
                I18n.tr(
                    "Замір макс.: ${ex.formatValue(measured)}${ex.formatWeightSuffix(effWeight)}",
                    "Max test: ${ex.formatValue(measured)}${ex.formatWeightSuffix(effWeight)}",
                    "Test maks.: ${ex.formatValue(measured)}${ex.formatWeightSuffix(effWeight)}",
                    "Max-Test: ${ex.formatValue(measured)}${ex.formatWeightSuffix(effWeight)}",
                    "Test máx.: ${ex.formatValue(measured)}${ex.formatWeightSuffix(effWeight)}",
                    "Teste máx.: ${ex.formatValue(measured)}${ex.formatWeightSuffix(effWeight)}"
                )
            }
            isDeload -> "$normFormatted · Deload"
            isEasy && entry.effectiveTarget < entry.normalTarget ->
                "$normFormatted · ${I18n.tr("м’яко", "easy", "lekko", "leicht", "suave", "leve")}"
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

        val reschedPrefix = if (item.isRescheduled) I18n.tr("Перенесено · ", "Moved · ", "Przeniesiono · ", "Verschoben · ", "Movido · ", "Movido · ") else ""
        val subLine = when {
            needsCal -> "${reschedPrefix}${I18n.tr("Натисніть, щоб записати максимум", "Tap to record your max", "Kliknij, aby zapisać maks.", "Tippen für Max-Test", "Toca para registrar tu máx.", "Toque para registrar seu máx.")}"
            entry.isCalibration && isDone -> I18n.tr(
                "Наступного разу: ${ex.formatNorm(entry.upgradedToTarget ?: ex.currentTarget, ex.sets)}",
                "Next time: ${ex.formatNorm(entry.upgradedToTarget ?: ex.currentTarget, ex.sets)}",
                "Następnym razem: ${ex.formatNorm(entry.upgradedToTarget ?: ex.currentTarget, ex.sets)}",
                "Nächstes Mal: ${ex.formatNorm(entry.upgradedToTarget ?: ex.currentTarget, ex.sets)}",
                "Próxima vez: ${ex.formatNorm(entry.upgradedToTarget ?: ex.currentTarget, ex.sets)}",
                "Próxima vez: ${ex.formatNorm(entry.upgradedToTarget ?: ex.currentTarget, ex.sets)}"
            )
            isDone -> when {
                isDeload -> I18n.tr("Виконано в тижні відновлення", "Done in recovery week", "Wykonano w tyg. regeneracji", "In Erholungswoche erledigt", "Hecho en semana de descarga", "Feito na semana de recuperação")
                isEasy -> I18n.tr("Виконано в м’якому режимі", "Done in easy mode", "Wykonano w trybie lekkim", "Im leichten Modus erledigt", "Hecho en modo suave", "Feito em modo leve")
                else -> I18n.tr(
                    "Виконано (${entry.completedSets}/${entry.plannedSets})",
                    "Done (${entry.completedSets}/${entry.plannedSets})",
                    "Wykonano (${entry.completedSets}/${entry.plannedSets})",
                    "Erledigt (${entry.completedSets}/${entry.plannedSets})",
                    "Hecho (${entry.completedSets}/${entry.plannedSets})",
                    "Feito (${entry.completedSets}/${entry.plannedSets})"
                )
            }
            entry.isPartial -> "${reschedPrefix}${I18n.tr(
                "Виконано ${entry.completedSets} з ${entry.plannedSets} підх.",
                "${entry.completedSets} of ${entry.plannedSets} sets done",
                "Wykonano ${entry.completedSets} z ${entry.plannedSets} serii",
                "${entry.completedSets} von ${entry.plannedSets} Sätzen erledigt",
                "${entry.completedSets} de ${entry.plannedSets} series hechas",
                "${entry.completedSets} de ${entry.plannedSets} séries feitas"
            )}"
            ex.reminderEnabled -> "${reschedPrefix}⏰ ${ex.reminderTime} · ${I18n.tr("Натисніть для виконання", "Tap to start", "Kliknij, aby ćwiczyć", "Zum Starten tippen", "Toca para empezar", "Toque para iniciar")}"
            else -> "${reschedPrefix}${I18n.tr("Натисніть для виконання", "Tap to start", "Kliknij, aby ćwiczyć", "Zum Starten tippen", "Toca para empezar", "Toque para iniciar")}"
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
