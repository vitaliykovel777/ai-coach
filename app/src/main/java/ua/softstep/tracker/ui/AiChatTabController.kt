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
            cm.setPrimaryClip(ClipData.newPlainText("SoftStep AI Prompt", prompt))
            Toast.makeText(context, "Промпт скопійовано в буфер обміну", Toast.LENGTH_SHORT).show()
        }

        btnOpenWebGemini.setOnClickListener {
            val prompt = AiPromptBuilder.buildPrompt()
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("SoftStep AI Prompt", prompt))
            Toast.makeText(context, "Промпт скопійовано — просто вставте в Gemini", Toast.LENGTH_SHORT).show()
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://gemini.google.com/app")))
            } catch (_: Exception) {
                Toast.makeText(context, "Не вдалося відкрити браузер", Toast.LENGTH_SHORT).show()
            }
        }

        btnClear.setOnClickListener {
            if (messages.isEmpty()) return@setOnClickListener
            messages.clear()
            GeminiConfig.clearChatHistory(context)
            render()
            Toast.makeText(context, "Історію чату очищено", Toast.LENGTH_SHORT).show()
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
            "ШІ-ПОМІЧНИК"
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
            "Скласти план" to "Допоможи скласти персональний м’який план тренувань. Постав мені кілька коротких запитань про ціль, рівень, інвентар та дні тижня.",
            "Аналіз прогресу" to "Проаналізуй мій поточний план і прогрес за останні 2 тижні. Що йде добре і чи варто щось м’яко скоригувати?",
            "Спадні підходи" to "Подивись на мій план і підкажи, для яких вправ варто увімкнути спадні підходи (піраміду) та який час перерви краще поставити.",
            "Легший тиждень" to "Зроби м’якшу версію мого плану (розвантажувальний варіант) і видай готовий JSON."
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
                    text = "Привіт! Я твій персональний ШІ-тренер"
                    textSize = 16f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(c.textPrimary)
                })
                addView(TextView(context).apply {
                    text = "Натисніть одну зі швидких кнопок вище або напишіть, що потрібно:\n• скласти новий план із нуля і застосувати його в 1 клік;\n• проаналізувати прогрес за останні дні;\n• адаптувати навантаження, піраміду чи час відпочинку."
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
            val displayText = if (validPlanJson != null) {
                stripJsonFenceForDisplay(msg.text)
            } else {
                msg.text
            }

            bubble.addView(TextView(context).apply {
                text = displayText
                textSize = 13.5f
                setTextColor(if (isUser) c.onAccent else c.textPrimary)
                setLineSpacing(UiHelpers.dp(context, 2).toFloat(), 1f)
            })

            if (validPlanJson != null) {
                bubble.addView(TextView(context).apply {
                    text = "✓ Застосувати цей план у додаток"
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

            wrapper.addView(bubble)
            messagesContainer.addView(wrapper)
        }

        if (isSending) {
            messagesContainer.addView(TextView(context).apply {
                text = "Gemini думає…"
                textSize = 12f
                setTextColor(c.textMuted)
                setPadding(UiHelpers.dp(context, 4), UiHelpers.dp(context, 4), 0, UiHelpers.dp(context, 8))
            })
        }

        messagesScroll.post { messagesScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun stripJsonFenceForDisplay(raw: String): String {
        val fenceRegex = Regex("```(?:json)?\\s*[\\s\\S]*?```", RegexOption.IGNORE_CASE)
        val withoutJson = fenceRegex.replace(raw, "").trim()
        return if (withoutJson.isNotEmpty()) {
            "$withoutJson\n\n[Готовий JSON-план сформовано — натисніть кнопку нижче]"
        } else {
            "Готовий JSON-план сформовано. Натисніть кнопку нижче, щоб застосувати його у додаток."
        }
    }

    private fun confirmAndApplyPlan(rawJson: String, c: ThemeColors) {
        val options = arrayOf(
            "Оновити лише план / вправи (зберегти історію)",
            "Перезаписати повністю (вправи + очистити історію)"
        )
        var selected = 0
        val dialog = AlertDialog.Builder(context)
            .setTitle("Застосувати план від Gemini?")
            .setSingleChoiceItems(options, 0) { _, which -> selected = which }
            .setPositiveButton("Застосувати") { _, _ ->
                val mode = if (selected == 0) ImportMode.PLAN_ONLY else ImportMode.OVERWRITE_ALL
                when (val res = repository.importJson(rawJson, mode)) {
                    is JsonImportResult.Error -> {
                        Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                    }
                    is JsonImportResult.Success -> {
                        onPlanImported()
                        Toast.makeText(
                            context,
                            "План застосовано! Вправ: ${res.exercises.size} ✓",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNegativeButton("Скасувати", null)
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
