package ua.softstep.tracker.ui

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import ua.softstep.tracker.R
import ua.softstep.tracker.ai.ChatMessage
import ua.softstep.tracker.ai.GeminiClient
import ua.softstep.tracker.ai.GeminiConfig
import ua.softstep.tracker.ai.GeminiResult
import ua.softstep.tracker.data.AiPromptBuilder
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.data.JsonImportResult
import ua.softstep.tracker.model.ImportMode

class AiChatTabController(
    private val context: Context,
    rootView: View,
    private val repository: AppRepository,
    private val onOpenSettings: () -> Unit,
    private val onPlanImported: () -> Unit
) {
    private val tvSectionLabel: TextView = rootView.findViewById(R.id.ai_section_label)
    private val tvTitle: TextView = rootView.findViewById(R.id.ai_title)
    private val btnClear: TextView = rootView.findViewById(R.id.btn_ai_clear)

    private val setupScroll: View = rootView.findViewById(R.id.ai_setup_scroll)
    private val setupCard: View = rootView.findViewById(R.id.ai_setup_card)
    private val tvSetupTitle: TextView = rootView.findViewById(R.id.ai_setup_title)
    private val tvSetupDesc: TextView = rootView.findViewById(R.id.ai_setup_desc)
    private val btnOpenSettings: TextView = rootView.findViewById(R.id.btn_ai_open_settings)
    private val btnCopyFallback: TextView = rootView.findViewById(R.id.btn_ai_copy_prompt_fallback)
    private val btnOpenWebGemini: TextView = rootView.findViewById(R.id.btn_ai_open_web_gemini)

    private val activeContainer: View = rootView.findViewById(R.id.ai_active_container)
    private val quickPromptsContainer: LinearLayout = rootView.findViewById(R.id.ll_ai_quick_prompts)
    private val messagesScroll: ScrollView = rootView.findViewById(R.id.ai_messages_scroll)
    private val messagesContainer: LinearLayout = rootView.findViewById(R.id.ll_ai_messages)
    private val inputBar: View = rootView.findViewById(R.id.ai_input_bar)
    private val etInput: EditText = rootView.findViewById(R.id.et_ai_input)
    private val btnSend: TextView = rootView.findViewById(R.id.btn_ai_send)

    private val messages = mutableListOf<ChatMessage>()
    private var isSending = false

    init {
        messages.addAll(GeminiConfig.loadChatHistory(context))

        btnOpenSettings.setOnClickListener { onOpenSettings() }

        btnCopyFallback.setOnClickListener {
            val prompt = AiPromptBuilder.buildPrompt()
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("AI Coach Prompt", prompt))
            Toast.makeText(context, I18n.tr("Промпт скопійовано в буфер обміну", "Prompt copied to clipboard", "Prompt skopiowany do schowka", "Prompt in Zwischenablage kopiert", "Prompt copiado al portapapeles", "Prompt copiado para a área de transferência"), Toast.LENGTH_SHORT).show()
        }

        btnOpenWebGemini.setOnClickListener {
            val prompt = AiPromptBuilder.buildPrompt()
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("AI Coach Prompt", prompt))
            Toast.makeText(context, I18n.tr("Промпт скопійовано — просто вставте в Gemini", "Prompt copied — paste it into Gemini", "Prompt skopiowany — wklej w Gemini", "Prompt kopiert — einfach in Gemini einfügen", "Prompt copiado — pégalo en Gemini", "Prompt copiado — cole no Gemini"), Toast.LENGTH_SHORT).show()
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://gemini.google.com/app")))
            } catch (_: Exception) {
                Toast.makeText(context, I18n.tr("Не вдалося відкрити браузер", "Could not open browser", "Nie udało się otworzyć przeglądarki", "Browser konnte nicht geöffnet werden", "No se pudo abrir el navegador", "Não foi possível abrir o navegador"), Toast.LENGTH_SHORT).show()
            }
        }

        btnClear.setOnClickListener {
            if (messages.isEmpty()) return@setOnClickListener
            messages.clear()
            GeminiConfig.clearChatHistory(context)
            render()
            Toast.makeText(context, I18n.tr("Історію чату очищено", "Chat history cleared", "Historia czatu wyczyszczona", "Chatverlauf geleert", "Historial del chat borrado", "Histórico do chat limpo"), Toast.LENGTH_SHORT).show()
        }

        btnSend.setOnClickListener {
            val text = etInput.text.toString().trim()
            if (text.isNotEmpty()) {
                etInput.setText("")
                sendUserMessage(text)
            }
        }
    }

    fun render() {
        val c = ThemeManager.resolve(context)
        val hasKey = GeminiConfig.hasApiKey(context)

        tvSectionLabel.setTextColor(c.accent)
        val activeModel = GeminiConfig.getResolvedAutoModelId(context)
        tvSectionLabel.text = if (hasKey && activeModel.isNotBlank()) {
            "GEMINI · $activeModel"
        } else {
            context.getString(R.string.ai_section_label)
        }
        tvTitle.setTextColor(c.textPrimary)
        btnClear.background = ThemeManager.pillOutlineBg(context, c)
        btnClear.setTextColor(c.textSecondary)
        btnClear.visibility = if (hasKey && messages.isNotEmpty()) View.VISIBLE else View.GONE

        if (!hasKey) {
            setupScroll.visibility = View.VISIBLE
            activeContainer.visibility = View.GONE
            setupCard.background = ThemeManager.cardBg(context, c)
            tvSetupTitle.setTextColor(c.textPrimary)
            tvSetupDesc.setTextColor(c.textSecondary)
            btnOpenSettings.background = ThemeManager.pillPrimaryBg(context, c)
            btnOpenSettings.setTextColor(c.onAccent)
            btnCopyFallback.background = ThemeManager.pillDoneBg(context, c)
            btnCopyFallback.setTextColor(c.accent)
            btnOpenWebGemini.background = ThemeManager.pillOutlineBg(context, c)
            btnOpenWebGemini.setTextColor(c.textPrimary)
            return
        }

        setupScroll.visibility = View.GONE
        activeContainer.visibility = View.VISIBLE

        inputBar.setBackgroundColor(c.canvas)
        etInput.background = ThemeManager.inputBg(context, c)
        etInput.setTextColor(c.textPrimary)
        etInput.setHintTextColor(c.textMuted)
        btnSend.background = ThemeManager.pillPrimaryBg(context, c)
        btnSend.setTextColor(c.onAccent)
        btnSend.alpha = if (isSending) 0.5f else 1f
        btnSend.isEnabled = !isSending

        renderQuickPrompts(c)
        renderMessages(c)
    }

    private fun renderQuickPrompts(c: ThemeColors) {
        quickPromptsContainer.removeAllViews()
        val quickList = listOf(
            I18n.tr("Скласти план", "Build plan", "Ułóż plan", "Plan erstellen", "Crear plan", "Criar plano") to
                I18n.tr(
                    "Допоможи скласти персональний м’який план тренувань. Постав мені кілька коротких запитань про ціль, рівень, інвентар та дні тижня.",
                    "Help me create a personalized gentle workout plan. Ask me a few short questions about my goal, level, equipment, and preferred days.",
                    "Pomóż mi ułożyć spersonalizowany, łagodny plan treningowy. Zadaj mi kilka krótkich pytań o cel, poziom, sprzęt i dni tygodnia.",
                    "Hilf mir, einen persönlichen, sanften Trainingsplan zu erstellen. Stelle mir kurz ein paar Fragen zu Ziel, Level, Ausrüstung und Tagen.",
                    "Ayúdame a crear un plan personal de entrenamiento suave. Hazme unas preguntas breves sobre objetivo, nivel, equipo y días.",
                    "Ajude-me a criar um plano pessoal de treino suave. Faça algumas perguntas breves sobre objetivo, nível, equipamento e dias."
                ),
            I18n.tr("Аналіз прогресу", "Analyze progress", "Analiza postępów", "Fortschritt prüfen", "Analizar progreso", "Analisar progresso") to
                I18n.tr(
                    "Проаналізуй мій поточний план і прогрес за останні 2 тижні. Що йде добре і чи варто щось м’яко скоригувати?",
                    "Analyze my current plan and progress over the last 2 weeks. What is going well and should anything be gently adjusted?",
                    "Przeanalizuj mój obecny plan i postępy z ostatnich 2 tygodni. Co idzie dobrze i czy warto coś łagodnie zmienić?",
                    "Analysiere meinen aktuellen Plan und Fortschritt der letzten 2 Wochen. Was läuft gut und was sollte ich sanft anpassen?",
                    "Analiza mi plan actual y mi progreso de las últimas 2 semanas. ¿Qué va bien y qué conviene ajustar suavemente?",
                    "Analise meu plano atual e meu progresso nas últimas 2 semanas. O que vai bem e o que vale ajustar suavemente?"
                ),
            I18n.tr("Спадні підходи", "Pyramid sets", "Serie piramidowe", "Pyramiden-Sätze", "Series pirámide", "Séries pirâmide") to
                I18n.tr(
                    "Подивись на мій план і підкажи, для яких вправ варто увімкнути спадні підходи (піраміду) та який час перерви краще поставити.",
                    "Look at my plan and suggest which exercises should use descending pyramid sets and what rest duration works best.",
                    "Spójrz na mój plan i podpowiedz, dla których ćwiczeń włączyć serie malejące (piramidę) i jaki czas przerwy ustawić.",
                    "Schau dir meinen Plan an und empfiehl, bei welchen Übungen absteigende Sätze (Pyramide) und welche Pausenzeit sinnvoll sind.",
                    "Mira mi plan y dime en qué ejercicios conviene activar series descendentes (pirámide) y qué descanso usar.",
                    "Veja meu plano e sugira em quais exercícios ativar séries decrescentes (pirâmide) e qual descanso usar."
                ),
            I18n.tr("Легший тиждень", "Easier week", "Lżejszy tydzień", "Leichtere Woche", "Semana suave", "Semana leve") to
                I18n.tr(
                    "Зроби м’якшу версію мого плану (розвантажувальний варіант) і видай готовий JSON.",
                    "Create a gentler recovery version of my plan and output ready-to-import JSON.",
                    "Stwórz łagodniejszą wersję mojego planu (regeneracyjną) i podaj gotowy JSON.",
                    "Erstelle eine leichtere Erholungsversion meines Plans und gib fertiges JSON aus.",
                    "Crea una versión más suave de mi plan (descarga) y dame el JSON listo.",
                    "Crie uma versão mais leve do meu plano (recuperação) e gere o JSON pronto."
                )
        )
        val gap = UiHelpers.dp(context, 8)
        val hPad = UiHelpers.dp(context, 12)
        val vPad = UiHelpers.dp(context, 7)
        val radius = UiHelpers.dp(context, 12).toFloat()

        quickList.forEachIndexed { idx, (label, promptText) ->
            val chip = TextView(context).apply {
                text = label
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
                setPadding(hPad, vPad, hPad, vPad)
                setTextColor(c.accent)
                background = UiHelpers.roundedBg(c.accentSoft, radius, c.accentBorder, UiHelpers.dp(context, 1))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) marginStart = gap
                }
                setOnClickListener {
                    if (!isSending) sendUserMessage(promptText)
                }
            }
            quickPromptsContainer.addView(chip)
        }
    }

    private fun renderMessages(c: ThemeColors) {
        messagesContainer.removeAllViews()

        if (messages.isEmpty()) {
            val welcome = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = ThemeManager.cardBg(context, c)
                val p = UiHelpers.dp(context, 18)
                setPadding(p, p, p, p)
                addView(TextView(context).apply {
                    text = I18n.tr(
                        "Привіт! Я твій персональний ШІ-тренер",
                        "Hi! I’m your personal AI Coach",
                        "Cześć! Jestem Twoim osobistym AI Trenerem",
                        "Hallo! Ich bin dein persönlicher AI Trainer",
                        "¡Hola! Soy tu Entrenador IA personal",
                        "Olá! Sou o seu AI Treinador pessoal"
                    )
                    textSize = 16f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(c.textPrimary)
                })
                addView(TextView(context).apply {
                    text = I18n.tr(
                        "Натисніть одну зі швидких кнопок вище або напишіть, що потрібно:\n• скласти новий план із нуля і застосувати його в 1 клік;\n• проаналізувати прогрес за останні дні;\n• адаптувати навантаження, піраміду чи час відпочинку.",
                        "Tap a quick prompt above or type what you need:\n• build a custom plan from scratch and apply it in 1 tap;\n• analyze your progress over recent sessions;\n• adjust load, pyramid sets, weights, or rest timer.",
                        "Kliknij jedną z szybkich podpowiedzi wyżej lub napisz, czego potrzebujesz:\n• ułóż nowy plan i zastosuj go 1 kliknięciem;\n• przeanalizuj ostatnie treningi;\n• dopasuj obciążenie, piramidę lub przerwy.",
                        "Tippe auf einen Schnell-Prompt oben oder schreibe, was du brauchst:\n• neuen Plan erstellen und mit 1 Tipp übernehmen;\n• deine letzten Trainings analysieren;\n• Belastung, Pyramide, Gewicht oder Pause anpassen.",
                        "Toca un botón rápido arriba o escribe lo que necesitas:\n• crear un plan nuevo y aplicarlo en 1 toque;\n• analizar tu progreso reciente;\n• ajustar carga, pirámide, peso o descanso.",
                        "Toque em um botão rápido acima ou escreva o que precisa:\n• criar um plano do zero e aplicar em 1 toque;\n• analisar seu progresso recente;\n• ajustar carga, pirâmide, peso ou descanso."
                    )
                    textSize = 13f
                    setTextColor(c.textSecondary)
                    setPadding(0, UiHelpers.dp(context, 6), 0, 0)
                })
            }
            messagesContainer.addView(welcome)
            return
        }

        val dp10 = UiHelpers.dp(context, 10)
        val dp14 = UiHelpers.dp(context, 14)
        val dp40 = UiHelpers.dp(context, 36)
        val radius = UiHelpers.dp(context, 16).toFloat()

        for (msg in messages) {
            val isUser = msg.role == "user"
            val wrapper = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = if (isUser) Gravity.END else Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp10
                }
            }

            val bubble = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp14, UiHelpers.dp(context, 10), dp14, UiHelpers.dp(context, 10))
                background = if (isUser) {
                    UiHelpers.roundedBg(c.accent, radius)
                } else {
                    UiHelpers.roundedBg(c.surface, radius, c.border, UiHelpers.dp(context, 1))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (isUser) marginStart = dp40 else marginEnd = UiHelpers.dp(context, 14)
                }
            }

            // Show clean readable text (shorten raw JSON block visually if valid plan detected)
            val validPlanJson = if (!isUser) GeminiClient.extractValidPlanJson(msg.text) else null
            val rawJsonCandidate = if (!isUser && validPlanJson == null) GeminiClient.extractRawJsonCandidate(msg.text) else null
            val displayText = if (validPlanJson != null) {
                stripJsonFenceForDisplay(msg.text, validPlanJson)
            } else {
                msg.text
            }

            bubble.addView(TextView(context).apply {
                text = displayText
                textSize = 13.5f
                setTextColor(if (isUser) c.onAccent else c.textPrimary)
                setLineSpacing(UiHelpers.dp(context, 2).toFloat(), 1f)
                setTextIsSelectable(true)
            })

            if (!isUser) {
                val jsonToCopy = validPlanJson ?: rawJsonCandidate
                if (validPlanJson != null) {
                    bubble.addView(TextView(context).apply {
                        text = I18n.tr(
                            "✓ Застосувати цей план у додаток",
                            "✓ Apply this plan to the app",
                            "✓ Zastosuj ten plan w aplikacji",
                            "✓ Diesen Plan in der App übernehmen",
                            "✓ Aplicar este plan en la app",
                            "✓ Aplicar este plano no app"
                        )
                        textSize = 13f
                        setTypeface(typeface, Typeface.BOLD)
                        gravity = Gravity.CENTER
                        background = ThemeManager.pillPrimaryBg(context, c)
                        setTextColor(c.onAccent)
                        setPadding(UiHelpers.dp(context, 14), UiHelpers.dp(context, 10), UiHelpers.dp(context, 14), UiHelpers.dp(context, 10))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            topMargin = UiHelpers.dp(context, 10)
                        }
                        setOnClickListener {
                            confirmAndApplyPlan(validPlanJson, c)
                        }
                    })
                }

                val actionsRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = UiHelpers.dp(context, 8)
                    }
                }

                if (jsonToCopy != null) {
                    actionsRow.addView(TextView(context).apply {
                        text = I18n.tr(
                            "📋 Копіювати JSON",
                            "📋 Copy JSON",
                            "📋 Kopiuj JSON",
                            "📋 JSON kopieren",
                            "📋 Copiar JSON",
                            "📋 Copiar JSON"
                        )
                        textSize = 12f
                        setTypeface(typeface, Typeface.BOLD)
                        gravity = Gravity.CENTER
                        background = ThemeManager.pillDoneBg(context, c)
                        setTextColor(c.accent)
                        setPadding(UiHelpers.dp(context, 10), UiHelpers.dp(context, 8), UiHelpers.dp(context, 10), UiHelpers.dp(context, 8))
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        setOnClickListener {
                            copyToClipboard("AI Coach Plan JSON", jsonToCopy, I18n.tr(
                                "JSON плану скопійовано ✓",
                                "Plan JSON copied ✓",
                                "JSON planu skopiowany ✓",
                                "Plan-JSON kopiert ✓",
                                "JSON del plan copiado ✓",
                                "JSON do plano copiado ✓"
                            ))
                        }
                    })

                    if (validPlanJson == null) {
                        actionsRow.addView(TextView(context).apply {
                            text = I18n.tr(
                                "Застосувати",
                                "Apply",
                                "Zastosuj",
                                "Übernehmen",
                                "Aplicar",
                                "Aplicar"
                            )
                            textSize = 12f
                            setTypeface(typeface, Typeface.BOLD)
                            gravity = Gravity.CENTER
                            background = ThemeManager.pillOutlineBg(context, c)
                            setTextColor(c.accent)
                            setPadding(UiHelpers.dp(context, 10), UiHelpers.dp(context, 8), UiHelpers.dp(context, 10), UiHelpers.dp(context, 8))
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                                marginStart = UiHelpers.dp(context, 8)
                            }
                            setOnClickListener {
                                confirmAndApplyPlan(jsonToCopy, c)
                            }
                        })
                    } else {
                        actionsRow.addView(TextView(context).apply {
                            text = I18n.tr(
                                "Копіювати текст",
                                "Copy text",
                                "Kopiuj tekst",
                                "Text kopieren",
                                "Copiar texto",
                                "Copiar texto"
                            )
                            textSize = 12f
                            gravity = Gravity.CENTER
                            background = ThemeManager.pillOutlineBg(context, c)
                            setTextColor(c.textSecondary)
                            setPadding(UiHelpers.dp(context, 10), UiHelpers.dp(context, 8), UiHelpers.dp(context, 10), UiHelpers.dp(context, 8))
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                                marginStart = UiHelpers.dp(context, 8)
                            }
                            setOnClickListener {
                                copyToClipboard("AI Coach Reply", msg.text, I18n.tr(
                                    "Відповідь скопійовано ✓",
                                    "Reply copied ✓",
                                    "Odpowiedź skopiowana ✓",
                                    "Antwort kopiert ✓",
                                    "Respuesta copiada ✓",
                                    "Resposta copiada ✓"
                                ))
                            }
                        })
                    }
                } else {
                    actionsRow.gravity = Gravity.END
                    actionsRow.addView(TextView(context).apply {
                        text = I18n.tr(
                            "📋 Копіювати",
                            "📋 Copy",
                            "📋 Kopiuj",
                            "📋 Kopieren",
                            "📋 Copiar",
                            "📋 Copiar"
                        )
                        textSize = 11.5f
                        gravity = Gravity.CENTER
                        background = ThemeManager.pillOutlineBg(context, c)
                        setTextColor(c.textSecondary)
                        setPadding(UiHelpers.dp(context, 10), UiHelpers.dp(context, 6), UiHelpers.dp(context, 10), UiHelpers.dp(context, 6))
                        setOnClickListener {
                            copyToClipboard("AI Coach Reply", msg.text, I18n.tr(
                                "Відповідь скопійовано ✓",
                                "Reply copied ✓",
                                "Odpowiedź skopiowana ✓",
                                "Antwort kopiert ✓",
                                "Respuesta copiada ✓",
                                "Resposta copiada ✓"
                            ))
                        }
                    })
                }
                bubble.addView(actionsRow)
            }

            wrapper.addView(bubble)
            messagesContainer.addView(wrapper)
        }

        if (isSending) {
            messagesContainer.addView(TextView(context).apply {
                text = I18n.tr("Gemini думає…", "Gemini is thinking…", "Gemini myśli…", "Gemini denkt nach…", "Gemini está pensando…", "Gemini está pensando…")
                textSize = 12f
                setTextColor(c.textMuted)
                setPadding(UiHelpers.dp(context, 4), UiHelpers.dp(context, 4), 0, UiHelpers.dp(context, 8))
            })
        }

        messagesScroll.post { messagesScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun copyToClipboard(label: String, content: String, toastMessage: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, content))
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    }

    private fun stripJsonFenceForDisplay(raw: String, extractedJson: String): String {
        val fenceRegex = Regex("```(?:json|js|javascript)?\\s*[\\s\\S]*?```", RegexOption.IGNORE_CASE)
        var withoutJson = fenceRegex.replace(raw, "").trim()
        if (withoutJson == raw.trim() && extractedJson.isNotBlank()) {
            withoutJson = raw.replace(extractedJson, "").replace(Regex("```(?:json)?", RegexOption.IGNORE_CASE), "").trim()
        }
        return if (withoutJson.isNotEmpty()) {
            "$withoutJson\n\n[" + I18n.tr("Готовий JSON-план сформовано — натисніть кнопку нижче", "JSON plan ready — tap the button below", "Plan JSON gotowy — kliknij przycisk poniżej", "JSON-Plan bereit — tippe auf den Button unten", "Plan JSON listo — toca el botón de abajo", "Plano JSON pronto — toque no botão abaixo") + "]"
        } else {
            I18n.tr(
                "Готовий JSON-план сформовано. Натисніть кнопку нижче, щоб застосувати його у додаток.",
                "Your JSON workout plan is ready. Tap the button below to apply it.",
                "Gotowy plan JSON został utworzony. Kliknij przycisk poniżej, aby go zastosować.",
                "Dein JSON-Trainingsplan ist fertig. Tippe unten, um ihn zu übernehmen.",
                "Tu plan JSON está listo. Toca el botón de abajo para aplicarlo.",
                "Seu plano JSON está pronto. Toque no botão abaixo para aplicá-lo."
            )
        }
    }

    private fun confirmAndApplyPlan(rawJson: String, c: ThemeColors) {
        val options = arrayOf(
            context.getString(R.string.imp_plan_only),
            context.getString(R.string.imp_overwrite_all)
        )
        var selected = 0
        val dialog = AlertDialog.Builder(context)
            .setTitle(I18n.tr("Застосувати план від Gemini?", "Apply plan from Gemini?", "Zastosować plan od Gemini?", "Plan von Gemini übernehmen?", "¿Aplicar plan de Gemini?", "Aplicar plano do Gemini?"))
            .setSingleChoiceItems(options, 0) { _, which -> selected = which }
            .setPositiveButton(I18n.tr("Застосувати", "Apply", "Zastosuj", "Übernehmen", "Aplicar", "Aplicar")) { _, _ ->
                val mode = if (selected == 0) ImportMode.PLAN_ONLY else ImportMode.OVERWRITE_ALL
                when (val res = repository.importJson(rawJson, mode)) {
                    is JsonImportResult.Error -> {
                        Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                    }
                    is JsonImportResult.Success -> {
                        onPlanImported()
                        Toast.makeText(
                            context,
                            I18n.tr(
                                "План застосовано! Вправ: ${res.exercises.size} ✓",
                                "Plan applied! Exercises: ${res.exercises.size} ✓",
                                "Plan zastosowany! Ćwiczeń: ${res.exercises.size} ✓",
                                "Plan übernommen! Übungen: ${res.exercises.size} ✓",
                                "¡Plan aplicado! Ejercicios: ${res.exercises.size} ✓",
                                "Plano aplicado! Exercícios: ${res.exercises.size} ✓"
                            ),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNegativeButton(I18n.tr("Скасувати", "Cancel", "Anuluj", "Abbrechen", "Cancelar", "Cancelar"), null)
            .create()
        dialog.setOnShowListener { ThemeManager.styleDialog(dialog, c) }
        dialog.show()
    }

    private fun sendUserMessage(text: String) {
        if (isSending) return
        messages.add(ChatMessage("user", text))
        GeminiConfig.saveChatHistory(context, messages)
        isSending = true
        render()

        GeminiClient.sendChat(context, repository, messages.toList()) { result ->
            isSending = false
            when (result) {
                is GeminiResult.Success -> {
                    messages.add(ChatMessage("model", result.replyText))
                    GeminiConfig.saveChatHistory(context, messages)
                }
                is GeminiResult.Error -> {
                    messages.add(ChatMessage("model", "⚠ ${result.message}"))
                }
            }
            render()
        }
    }
}
