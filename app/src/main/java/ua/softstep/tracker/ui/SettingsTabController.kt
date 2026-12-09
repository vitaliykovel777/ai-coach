package ua.softstep.tracker.ui

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AiPromptBuilder
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.data.JsonImportResult
import ua.softstep.tracker.model.ImportMode
import ua.softstep.tracker.notification.NotificationHelper
import ua.softstep.tracker.notification.ReminderScheduler
import ua.softstep.tracker.widget.TodayWidgetProvider

class SettingsTabController(
    private val context: Context,
    private val rootView: View,
    private val repository: AppRepository,
    private val onRequestExportFile: (jsonContent: String) -> Unit,
    private val onRequestImportFile: (onLoaded: (String) -> Unit) -> Unit,
    private val onRequestNotificationPermissions: () -> Unit,
    private val onConfigUpdated: () -> Unit,
    private val onThemeChanged: () -> Unit
) {
    private val tvSectionLabel: TextView = rootView.findViewById(R.id.settings_section_label)
    private val tvTitle: TextView = rootView.findViewById(R.id.settings_title)

    private val cardAppearance: View = rootView.findViewById(R.id.card_appearance)
    private val tvAppearanceTitle: TextView = rootView.findViewById(R.id.tv_appearance_title)
    private val tvAppearanceModeLabel: TextView = rootView.findViewById(R.id.tv_appearance_mode_label)
    private val tvAppearanceAccentLabel: TextView = rootView.findViewById(R.id.tv_appearance_accent_label)
    private val llThemeModes: LinearLayout = rootView.findViewById(R.id.ll_theme_modes)
    private val llAccentPalettes: LinearLayout = rootView.findViewById(R.id.ll_accent_palettes)

    private val cardJson: View = rootView.findViewById(R.id.card_json)
    private val tvJsonTitle: TextView = rootView.findViewById(R.id.tv_json_title)
    private val tvJsonDesc: TextView = rootView.findViewById(R.id.tv_json_desc)
    private val cbIncludeHistory: CheckBox = rootView.findViewById(R.id.cb_export_include_history)
    private val btnExportCopy: TextView = rootView.findViewById(R.id.btn_export_copy)
    private val btnExportFile: TextView = rootView.findViewById(R.id.btn_export_file)
    private val btnImportJson: TextView = rootView.findViewById(R.id.btn_import_json)

    private val cardNotifications: View = rootView.findViewById(R.id.card_notifications)
    private val tvNotifTitle: TextView = rootView.findViewById(R.id.tv_notif_title)
    private val tvNotifStatus: TextView = rootView.findViewById(R.id.tv_notif_status)
    private val tvExactAlarmStatus: TextView = rootView.findViewById(R.id.tv_exact_alarm_status)
    private val btnRequestNotifPerm: TextView = rootView.findViewById(R.id.btn_request_notif_perm)
    private val btnTestNotif: TextView = rootView.findViewById(R.id.btn_test_notif)

    private val cardWidget: View = rootView.findViewById(R.id.card_widget)
    private val tvWidgetTitle: TextView = rootView.findViewById(R.id.tv_widget_title)
    private val tvWidgetDesc: TextView = rootView.findViewById(R.id.tv_widget_desc)
    private val btnRefreshWidget: TextView = rootView.findViewById(R.id.btn_refresh_widget)

    private val cardReset: View = rootView.findViewById(R.id.card_reset)
    private val tvResetTitle: TextView = rootView.findViewById(R.id.tv_reset_title)
    private val tvResetDesc: TextView = rootView.findViewById(R.id.tv_reset_desc)
    private val btnResetDefault: TextView = rootView.findViewById(R.id.btn_reset_default)
    private val btnClearPlan: TextView = rootView.findViewById(R.id.btn_clear_plan)

    init {
        btnExportCopy.setOnClickListener {
            val json = repository.exportJson(cbIncludeHistory.isChecked)
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("SoftStep JSON", json))
            Toast.makeText(context, "JSON скопійовано в буфер обміну", Toast.LENGTH_SHORT).show()
        }

        btnExportFile.setOnClickListener {
            val json = repository.exportJson(cbIncludeHistory.isChecked)
            onRequestExportFile(json)
        }

        btnImportJson.setOnClickListener {
            showImportDialog()
        }

        btnRequestNotifPerm.setOnClickListener {
            onRequestNotificationPermissions()
        }

        btnTestNotif.setOnClickListener {
            if (!NotificationHelper.hasNotificationPermission(context)) {
                Toast.makeText(context, "Спочатку надайте дозвіл на сповіщення", Toast.LENGTH_SHORT).show()
                onRequestNotificationPermissions()
            } else {
                NotificationHelper.showTestNotification(context)
                Toast.makeText(context, "Тестове сповіщення надіслано", Toast.LENGTH_SHORT).show()
            }
        }

        btnRefreshWidget.setOnClickListener {
            TodayWidgetProvider.requestUpdate(context)
            Toast.makeText(context, "Віджет оновлено", Toast.LENGTH_SHORT).show()
        }

        btnResetDefault.setOnClickListener {
            showResetDialog()
        }

        btnClearPlan.setOnClickListener {
            showClearPlanDialog()
        }
    }

    fun render() {
        val c = ThemeManager.resolve(context)

        tvSectionLabel.setTextColor(c.accent)
        tvTitle.setTextColor(c.textPrimary)

        for (card in listOf(cardAppearance, cardJson, cardNotifications, cardWidget, cardReset)) {
            card.background = ThemeManager.cardBg(context, c)
        }
        for (title in listOf(tvAppearanceTitle, tvJsonTitle, tvNotifTitle, tvWidgetTitle, tvResetTitle)) {
            title.setTextColor(c.textPrimary)
        }
        for (desc in listOf(tvAppearanceModeLabel, tvAppearanceAccentLabel, tvJsonDesc, tvExactAlarmStatus, tvWidgetDesc, tvResetDesc)) {
            desc.setTextColor(c.textSecondary)
        }
        ThemeManager.tintCompoundButton(cbIncludeHistory, c)

        btnExportCopy.background = ThemeManager.pillPrimaryBg(context, c)
        btnExportCopy.setTextColor(c.onAccent)
        btnExportFile.background = ThemeManager.pillOutlineBg(context, c)
        btnExportFile.setTextColor(c.textPrimary)
        btnImportJson.background = ThemeManager.pillDoneBg(context, c)
        btnImportJson.setTextColor(c.accent)

        btnRequestNotifPerm.background = ThemeManager.pillOutlineBg(context, c)
        btnRequestNotifPerm.setTextColor(c.textPrimary)
        btnTestNotif.background = ThemeManager.pillOutlineBg(context, c)
        btnTestNotif.setTextColor(c.accent)

        btnRefreshWidget.background = ThemeManager.pillOutlineBg(context, c)
        btnRefreshWidget.setTextColor(c.textPrimary)

        btnResetDefault.background = ThemeManager.pillOutlineBg(context, c)
        btnResetDefault.setTextColor(c.accent)
        btnClearPlan.background = ThemeManager.pillOutlineBg(context, c)
        btnClearPlan.setTextColor(c.missedAccent)

        renderThemeModePicker(c)
        renderAccentPalettePicker(c)

        val hasNotif = NotificationHelper.hasNotificationPermission(context)
        tvNotifStatus.text = if (hasNotif) {
            "Сповіщення: дозволено ✓"
        } else {
            "Сповіщення: потрібен дозвіл Android 13+"
        }
        tvNotifStatus.setTextColor(if (hasNotif) c.accent else c.easyAccent)

        val canExact = ReminderScheduler.canScheduleExact(context)
        tvExactAlarmStatus.text = when {
            Build.VERSION.SDK_INT < 31 -> "Точні нагадування: активні"
            canExact -> "Точний розклад будильників: дозволено ✓"
            else -> "Точний розклад: стандартний режим (натисніть «Дозволи» для точності до хвилини)"
        }
    }

    private fun renderThemeModePicker(c: ThemeColors) {
        llThemeModes.removeAllViews()
        val activeMode = ThemeManager.getThemeMode(context)
        val radius = UiHelpers.dp(context, 10).toFloat()
        val height = UiHelpers.dp(context, 38)
        val gap = UiHelpers.dp(context, 6)

        ThemeMode.values().forEachIndexed { idx, mode ->
            val selected = mode == activeMode
            val pill = TextView(context).apply {
                text = mode.labelUa
                textSize = 12f
                setTypeface(typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)
                gravity = Gravity.CENTER
                setTextColor(if (selected) c.onAccent else c.textPrimary)
                background = if (selected) {
                    UiHelpers.roundedBg(c.accent, radius)
                } else {
                    UiHelpers.roundedBg(c.surfaceSubtle, radius, c.border, UiHelpers.dp(context, 1))
                }
                layoutParams = LinearLayout.LayoutParams(0, height, 1f).apply {
                    if (idx > 0) marginStart = gap
                }
                setOnClickListener {
                    if (mode != activeMode) {
                        ThemeManager.setThemeMode(context, mode)
                        onThemeChanged()
                    }
                }
            }
            llThemeModes.addView(pill)
        }
    }

    private fun renderAccentPalettePicker(c: ThemeColors) {
        llAccentPalettes.removeAllViews()
        val activePalette = ThemeManager.getAccent(context)
        val palettes = AccentPalette.values()
        val perRow = 3
        val gap = UiHelpers.dp(context, 8)
        val radius = UiHelpers.dp(context, 12).toFloat()
        val dotSize = UiHelpers.dp(context, 16)

        var row: LinearLayout? = null
        palettes.forEachIndexed { idx, palette ->
            if (idx % perRow == 0) {
                row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        if (idx > 0) topMargin = gap
                    }
                }
                llAccentPalettes.addView(row)
            }

            val selected = palette == activePalette
            val swatchColor = if (c.isDark) palette.darkAccent else palette.lightAccent
            val itemBg = if (selected) {
                UiHelpers.roundedBg(c.accentSoft, radius, swatchColor, UiHelpers.dp(context, 2))
            } else {
                UiHelpers.roundedBg(c.surfaceSubtle, radius, c.border, UiHelpers.dp(context, 1))
            }

            val chip = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = itemBg
                val vPad = UiHelpers.dp(context, 10)
                val hPad = UiHelpers.dp(context, 8)
                setPadding(hPad, vPad, hPad, vPad)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx % perRow != 0) marginStart = gap
                }

                addView(View(context).apply {
                    background = UiHelpers.roundedBg(swatchColor, (dotSize / 2).toFloat())
                    layoutParams = LinearLayout.LayoutParams(dotSize, dotSize)
                })

                addView(TextView(context).apply {
                    text = if (selected) "${palette.labelUa} ✓" else palette.labelUa
                    textSize = 12f
                    setTypeface(typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (selected) swatchColor else c.textPrimary)
                    setPadding(UiHelpers.dp(context, 6), 0, 0, 0)
                })

                setOnClickListener {
                    if (palette != activePalette) {
                        ThemeManager.setAccent(context, palette)
                        onThemeChanged()
                    }
                }
            }
            row?.addView(chip)
        }
    }

    fun openImportDialog() {
        showImportDialog()
    }

    private fun showImportDialog() {
        val c = ThemeManager.resolve(context)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_import_json, null)
        val aiCard = view.findViewById<View>(R.id.import_ai_card)
        val tvAiBadge = view.findViewById<TextView>(R.id.tv_ai_guide_badge)
        val tvAiTitle = view.findViewById<TextView>(R.id.tv_ai_guide_title)
        val tvAiSteps = view.findViewById<TextView>(R.id.tv_ai_guide_steps)
        val btnCopyPrompt = view.findViewById<TextView>(R.id.btn_copy_ai_prompt)
        val tvImportHint = view.findViewById<TextView>(R.id.tv_import_hint)

        val etJson = view.findViewById<EditText>(R.id.et_import_json)
        val btnPaste = view.findViewById<TextView>(R.id.btn_import_paste)
        val btnPickFile = view.findViewById<TextView>(R.id.btn_import_pick_file)
        val rbPlanOnly = view.findViewById<RadioButton>(R.id.rb_import_plan_only)
        val rbOverwrite = view.findViewById<RadioButton>(R.id.rb_import_overwrite_all)
        val tvError = view.findViewById<TextView>(R.id.tv_import_error)

        ThemeManager.styleStaticLabels(view, c)
        aiCard.background = ThemeManager.cardDoneBg(context, c)
        tvAiBadge.setTextColor(c.accent)
        tvAiTitle.setTextColor(c.textPrimary)
        tvAiSteps.setTextColor(c.textSecondary)
        btnCopyPrompt.background = ThemeManager.pillPrimaryBg(context, c)
        btnCopyPrompt.setTextColor(c.onAccent)
        tvImportHint.setTextColor(c.textSecondary)

        etJson.background = ThemeManager.inputBg(context, c)
        etJson.setTextColor(c.textPrimary)
        etJson.setHintTextColor(c.textMuted)
        btnPaste.background = ThemeManager.pillOutlineBg(context, c)
        btnPaste.setTextColor(c.textPrimary)
        btnPickFile.background = ThemeManager.pillOutlineBg(context, c)
        btnPickFile.setTextColor(c.textPrimary)
        ThemeManager.tintCompoundButton(rbPlanOnly, c)
        ThemeManager.tintCompoundButton(rbOverwrite, c)
        tvError.setTextColor(c.missedAccent)

        btnCopyPrompt.setOnClickListener {
            val prompt = AiPromptBuilder.buildPrompt()
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("SoftStep AI Prompt", prompt))
            btnCopyPrompt.text = "✓ Промпт скопійовано! Вставте в чат із ШІ"
            Toast.makeText(
                context,
                "Запит для ШІ скопійовано в буфер обміну",
                Toast.LENGTH_LONG
            ).show()
        }

        btnPaste.setOnClickListener {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
            if (!text.isNullOrBlank()) {
                etJson.setText(text)
                tvError.visibility = View.GONE
            } else {
                Toast.makeText(context, "Буфер обміну порожній", Toast.LENGTH_SHORT).show()
            }
        }

        btnPickFile.setOnClickListener {
            onRequestImportFile { content ->
                etJson.setText(content)
                tvError.visibility = View.GONE
            }
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle("Імпортувати JSON")
            .setView(view)
            .setPositiveButton("Застосувати", null)
            .setNegativeButton("Скасувати", null)
            .create()

        dialog.setOnShowListener {
            ThemeManager.styleDialog(dialog, c)
            val applyBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            applyBtn.setOnClickListener {
                val raw = etJson.text.toString()
                val mode = if (rbPlanOnly.isChecked) ImportMode.PLAN_ONLY else ImportMode.OVERWRITE_ALL
                when (val result = repository.importJson(raw, mode)) {
                    is JsonImportResult.Error -> {
                        tvError.text = result.message
                        tvError.visibility = View.VISIBLE
                    }
                    is JsonImportResult.Success -> {
                        onConfigUpdated()
                        val modeLabel = if (mode == ImportMode.PLAN_ONLY) "план оновлено" else "дані перезаписано"
                        Toast.makeText(
                            context,
                            "Імпортовано вправ: ${result.exercises.size} ($modeLabel)",
                            Toast.LENGTH_LONG
                        ).show()
                        dialog.dismiss()
                    }
                }
            }
        }

        dialog.show()
    }

    private fun showResetDialog() {
        val c = ThemeManager.resolve(context)
        val options = arrayOf(
            "Завантажити 9 вправ із заміром максимуму (зберегти історію)",
            "Завантажити 9 вправ із готовими стартовими нормами (зберегти історію)",
            "Завантажити 9 вправ із заміром та очистити історію"
        )
        var selected = 0
        val dialog = AlertDialog.Builder(context)
            .setTitle("Завантажити базовий план?")
            .setSingleChoiceItems(options, 0) { _, which -> selected = which }
            .setPositiveButton("Завантажити") { _, _ ->
                val clearHist = selected == 2
                val withCal = selected == 0 || selected == 2
                repository.resetToDefaultPlan(clearHistory = clearHist, requireCalibration = withCal)
                onConfigUpdated()
                Toast.makeText(context, "Базовий план завантажено (9 вправ)", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Скасувати", null)
            .create()
        dialog.setOnShowListener { ThemeManager.styleDialog(dialog, c) }
        dialog.show()
    }

    private fun showClearPlanDialog() {
        val c = ThemeManager.resolve(context)
        val options = arrayOf(
            "Очистити лише список вправ (зберегти історію)",
            "Очистити вправи та всю історію"
        )
        var selected = 0
        val dialog = AlertDialog.Builder(context)
            .setTitle("Очистити план?")
            .setSingleChoiceItems(options, 0) { _, which -> selected = which }
            .setPositiveButton("Очистити") { _, _ ->
                repository.clearPlan(clearHistory = (selected == 1))
                onConfigUpdated()
                Toast.makeText(context, "План очищено", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Скасувати", null)
            .create()
        dialog.setOnShowListener { ThemeManager.styleDialog(dialog, c) }
        dialog.show()
    }
}
