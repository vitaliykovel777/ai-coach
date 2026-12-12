package ua.softstep.tracker.ui

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import ua.softstep.tracker.R
import ua.softstep.tracker.ai.GeminiClient
import ua.softstep.tracker.ai.GeminiConfig
import ua.softstep.tracker.ai.GeminiResult
import ua.softstep.tracker.data.AiPromptBuilder
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.data.AutoBackupManager
import ua.softstep.tracker.data.JsonImportResult
import ua.softstep.tracker.health.HealthConnectSync
import ua.softstep.tracker.model.ImportMode
import ua.softstep.tracker.notification.NotificationHelper
import ua.softstep.tracker.notification.ReminderScheduler
import ua.softstep.tracker.widget.TodayWidgetProvider
import kotlin.math.roundToInt

class SettingsTabController(
    private val context: Context,
    private val rootView: View,
    private val repository: AppRepository,
    private val onRequestExportFile: (jsonContent: String) -> Unit,
    private val onRequestImportFile: (onLoaded: (String) -> Unit) -> Unit,
    private val onRequestPickBackupFolder: () -> Unit,
    private val onRequestNotificationPermissions: () -> Unit,
    private val onRequestHealthConnect: () -> Unit,
    private val onOpenHealthConnectSettings: () -> Unit,
    private val onConfigUpdated: () -> Unit,
    private val onThemeChanged: () -> Unit,
    private val onBackClick: () -> Unit
) {
    private val btnSettingsBack: TextView = rootView.findViewById(R.id.btn_settings_back)
    private val tvSectionLabel: TextView = rootView.findViewById(R.id.settings_section_label)
    private val tvTitle: TextView = rootView.findViewById(R.id.settings_title)

    private val cardAppearance: View = rootView.findViewById(R.id.card_appearance)
    private val tvAppearanceTitle: TextView = rootView.findViewById(R.id.tv_appearance_title)
    private val tvAppearanceLangLabel: TextView = rootView.findViewById(R.id.tv_appearance_lang_label)
    private val llAppLanguages: LinearLayout = rootView.findViewById(R.id.ll_app_languages)
    private val tvAppearanceModeLabel: TextView = rootView.findViewById(R.id.tv_appearance_mode_label)
    private val tvAppearanceAccentLabel: TextView = rootView.findViewById(R.id.tv_appearance_accent_label)
    private val llThemeModes: LinearLayout = rootView.findViewById(R.id.ll_theme_modes)
    private val llAccentPalettes: LinearLayout = rootView.findViewById(R.id.ll_accent_palettes)

    private val cardGemini: View = rootView.findViewById(R.id.card_gemini_api)
    private val tvGeminiTitle: TextView = rootView.findViewById(R.id.tv_gemini_title)
    private val tvGeminiStatus: TextView = rootView.findViewById(R.id.tv_gemini_status)
    private val tvGeminiGuide: TextView = rootView.findViewById(R.id.tv_gemini_guide)
    private val btnOpenAiStudio: TextView = rootView.findViewById(R.id.btn_open_ai_studio)
    private val etGeminiKey: EditText = rootView.findViewById(R.id.et_gemini_api_key)
    private val btnGeminiSave: TextView = rootView.findViewById(R.id.btn_gemini_save)
    private val btnGeminiTest: TextView = rootView.findViewById(R.id.btn_gemini_test)
    private val btnGeminiClear: TextView = rootView.findViewById(R.id.btn_gemini_clear)
    private val tvGeminiModelHint: TextView = rootView.findViewById(R.id.tv_gemini_model_hint)
    private val swGeminiAutoDaily: Switch = rootView.findViewById(R.id.sw_gemini_auto_daily)

    private val cardJson: View = rootView.findViewById(R.id.card_json)
    private val tvJsonTitle: TextView = rootView.findViewById(R.id.tv_json_title)
    private val tvJsonDesc: TextView = rootView.findViewById(R.id.tv_json_desc)
    private val cbIncludeHistory: CheckBox = rootView.findViewById(R.id.cb_export_include_history)
    private val btnExportCopy: TextView = rootView.findViewById(R.id.btn_export_copy)
    private val btnExportFile: TextView = rootView.findViewById(R.id.btn_export_file)
    private val btnImportJson: TextView = rootView.findViewById(R.id.btn_import_json)

    private val cardAutoBackup: View = rootView.findViewById(R.id.card_autobackup)
    private val tvAutoBackupTitle: TextView = rootView.findViewById(R.id.tv_autobackup_title)
    private val tvAutoBackupDesc: TextView = rootView.findViewById(R.id.tv_autobackup_desc)
    private val tvAutoBackupStatus: TextView = rootView.findViewById(R.id.tv_autobackup_status)
    private val swAutoBackupEnabled: Switch = rootView.findViewById(R.id.sw_autobackup_enabled)
    private val btnAutoBackupPick: TextView = rootView.findViewById(R.id.btn_autobackup_pick_folder)
    private val btnAutoBackupNow: TextView = rootView.findViewById(R.id.btn_autobackup_now)

    private val cardHealthConnect: View = rootView.findViewById(R.id.card_health_connect)
    private val tvHcTitle: TextView = rootView.findViewById(R.id.tv_hc_title)
    private val tvHcDesc: TextView = rootView.findViewById(R.id.tv_hc_desc)
    private val tvHcStatus: TextView = rootView.findViewById(R.id.tv_hc_status)
    private val tvHcLastSync: TextView = rootView.findViewById(R.id.tv_hc_last_sync)
    private val swHcEnabled: Switch = rootView.findViewById(R.id.sw_hc_enabled)
    private val swHcCalories: Switch = rootView.findViewById(R.id.sw_hc_calories)
    private val llHcWeightRow: View = rootView.findViewById(R.id.ll_hc_weight_row)
    private val tvHcWeightLabel: TextView = rootView.findViewById(R.id.tv_hc_weight_label)
    private val etHcWeight: EditText = rootView.findViewById(R.id.et_hc_weight)
    private val btnHcSaveWeight: TextView = rootView.findViewById(R.id.btn_hc_save_weight)
    private val btnHcConnect: TextView = rootView.findViewById(R.id.btn_hc_connect)
    private val btnHcSyncHistory: TextView = rootView.findViewById(R.id.btn_hc_sync_history)
    private var bindingHealthSwitches = false
    private var syncingHistory = false

    private val cardNotifications: View = rootView.findViewById(R.id.card_notifications)
    private val tvNotifTitle: TextView = rootView.findViewById(R.id.tv_notif_title)
    private val tvNotifStatus: TextView = rootView.findViewById(R.id.tv_notif_status)
    private val tvExactAlarmStatus: TextView = rootView.findViewById(R.id.tv_exact_alarm_status)
    private val swBandTimerAlerts: Switch = rootView.findViewById(R.id.sw_band_timer_alerts)
    private val swTimerSounds: Switch = rootView.findViewById(R.id.sw_timer_sounds)
    private val btnRequestNotifPerm: TextView = rootView.findViewById(R.id.btn_request_notif_perm)
    private val btnTestNotif: TextView = rootView.findViewById(R.id.btn_test_notif)

    private val cardWidget: View = rootView.findViewById(R.id.card_widget)
    private val tvWidgetTitle: TextView = rootView.findViewById(R.id.tv_widget_title)
    private val tvWidgetDesc: TextView = rootView.findViewById(R.id.tv_widget_desc)
    private val btnRefreshWidget: TextView = rootView.findViewById(R.id.btn_refresh_widget)

    private val cardReset: View = rootView.findViewById(R.id.card_reset)
    private val tvResetTitle: TextView = rootView.findViewById(R.id.tv_reset_title)
    private val tvResetDesc: TextView = rootView.findViewById(R.id.tv_reset_desc)
    private val btnToggleDeload: TextView = rootView.findViewById(R.id.btn_toggle_deload)
    private val btnResetDefault: TextView = rootView.findViewById(R.id.btn_reset_default)
    private val btnClearPlan: TextView = rootView.findViewById(R.id.btn_clear_plan)

    init {
        btnSettingsBack.setOnClickListener { onBackClick() }

        btnOpenAiStudio.setOnClickListener {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
            } catch (_: Exception) {
                Toast.makeText(context, I18n.tr(
                    "Відкрийте aistudio.google.com/apikey у браузері",
                    "Open aistudio.google.com/apikey in your browser",
                    "Otwórz aistudio.google.com/apikey w przeglądarce",
                    "Öffne aistudio.google.com/apikey im Browser",
                    "Abre aistudio.google.com/apikey en tu navegador",
                    "Abra aistudio.google.com/apikey no seu navegador"
                ), Toast.LENGTH_LONG).show()
            }
        }

        btnGeminiSave.setOnClickListener {
            val key = etGeminiKey.text.toString().trim()
            if (key.isEmpty()) {
                Toast.makeText(context, I18n.tr(
                    "Вставте API-ключ перед збереженням",
                    "Paste an API key before saving",
                    "Wklej klucz API przed zapisaniem",
                    "Füge vor dem Speichern einen API-Schlüssel ein",
                    "Pega una clave API antes de guardar",
                    "Cole uma chave API antes de salvar"
                ), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            GeminiConfig.setApiKey(context, key)
            GeminiConfig.setResolvedAutoModelId(context, "")
            Toast.makeText(context, I18n.tr(
                "API-ключ Gemini збережено локально ✓",
                "Gemini API key saved locally ✓",
                "Klucz API Gemini zapisany lokalnie ✓",
                "Gemini API-Schlüssel lokal gespeichert ✓",
                "Clave API de Gemini guardada localmente ✓",
                "Chave API do Gemini salva localmente ✓"
            ), Toast.LENGTH_SHORT).show()
            render()
        }

        btnGeminiTest.setOnClickListener {
            val typed = etGeminiKey.text.toString().trim()
            val keyToTest = if (typed.isNotEmpty()) typed else GeminiConfig.getApiKey(context)
            if (keyToTest.isEmpty()) {
                Toast.makeText(context, I18n.tr(
                    "Спочатку вставте API-ключ",
                    "Paste an API key first",
                    "Najpierw wklej klucz API",
                    "Füge zuerst einen API-Schlüssel ein",
                    "Pega primero una clave API",
                    "Cole primeiro uma chave API"
                ), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            btnGeminiTest.text = I18n.tr("Перевірка…", "Testing…", "Sprawdzanie…", "Prüfe…", "Probando…", "Testando…")
            btnGeminiTest.isEnabled = false
            GeminiClient.testConnection(context, keyToTest) { res ->
                btnGeminiTest.text = context.getString(R.string.settings_btn_test)
                btnGeminiTest.isEnabled = true
                when (res) {
                    is GeminiResult.Success -> {
                        if (typed.isNotEmpty()) GeminiConfig.setApiKey(context, typed)
                        val modelSuffix = if (res.usedModelId.isNotBlank()) " (${res.usedModelId})" else ""
                        Toast.makeText(context, I18n.tr(
                            "З’єднання працює ✓$modelSuffix",
                            "Connection works ✓$modelSuffix",
                            "Połączenie działa ✓$modelSuffix",
                            "Verbindung funktioniert ✓$modelSuffix",
                            "Conexión exitosa ✓$modelSuffix",
                            "Conexão funcionando ✓$modelSuffix"
                        ), Toast.LENGTH_LONG).show()
                        render()
                    }
                    is GeminiResult.Error -> {
                        Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                        render()
                    }
                }
            }
        }

        btnGeminiClear.setOnClickListener {
            GeminiConfig.setApiKey(context, "")
            GeminiConfig.saveCachedModels(context, emptyList())
            GeminiConfig.setResolvedAutoModelId(context, "")
            etGeminiKey.setText("")
            Toast.makeText(context, I18n.tr(
                "API-ключ видалено", "API key removed", "Klucz API usunięty", "API-Schlüssel entfernt", "Clave API eliminada", "Chave API removida"
            ), Toast.LENGTH_SHORT).show()
            render()
        }

        swGeminiAutoDaily.setOnCheckedChangeListener { _, isChecked ->
            if (bindingHealthSwitches) return@setOnCheckedChangeListener
            GeminiConfig.setAutoDailySummaryEnabled(context, isChecked)
        }

        swAutoBackupEnabled.setOnCheckedChangeListener { _, isChecked ->
            if (bindingHealthSwitches) return@setOnCheckedChangeListener
            if (isChecked && !AutoBackupManager.hasFolder(context)) {
                onRequestPickBackupFolder()
            } else {
                AutoBackupManager.setEnabled(context, isChecked)
                render()
            }
        }

        btnAutoBackupPick.setOnClickListener {
            onRequestPickBackupFolder()
        }

        btnAutoBackupNow.setOnClickListener {
            if (!AutoBackupManager.hasFolder(context)) {
                onRequestPickBackupFolder()
                return@setOnClickListener
            }
            val json = repository.exportJson(includeHistory = true)
            btnAutoBackupNow.isEnabled = false
            btnAutoBackupNow.text = I18n.tr("Збереження…", "Saving…", "Zapisywanie…", "Speichern…", "Guardando…", "Salvando…")
            AutoBackupManager.backupNow(context, json) { _, msg ->
                btnAutoBackupNow.isEnabled = true
                btnAutoBackupNow.text = context.getString(R.string.settings_autobackup_now)
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                render()
            }
        }

        btnExportCopy.setOnClickListener {
            val json = repository.exportJson(cbIncludeHistory.isChecked)
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("AI Coach JSON", json))
            Toast.makeText(context, I18n.tr(
                "JSON скопійовано в буфер обміну",
                "JSON copied to clipboard",
                "JSON skopiowany do schowka",
                "JSON in Zwischenablage kopiert",
                "JSON copiado al portapapeles",
                "JSON copiado para a área de transferência"
            ), Toast.LENGTH_SHORT).show()
        }

        btnExportFile.setOnClickListener {
            val json = repository.exportJson(cbIncludeHistory.isChecked)
            onRequestExportFile(json)
        }

        btnImportJson.setOnClickListener {
            showImportDialog()
        }

        swHcEnabled.setOnCheckedChangeListener { _, isChecked ->
            if (bindingHealthSwitches) return@setOnCheckedChangeListener
            if (!HealthConnectSync.isSupported()) {
                HealthConnectSync.setEnabled(context, false)
                render()
                Toast.makeText(context, I18n.tr(
                    "Health Connect доступний на Android 14+",
                    "Health Connect requires Android 14+",
                    "Health Connect wymaga Androida 14+",
                    "Health Connect benötigt Android 14+",
                    "Health Connect requiere Android 14+",
                    "Health Connect requer Android 14+"
                ), Toast.LENGTH_SHORT).show()
                return@setOnCheckedChangeListener
            }
            if (isChecked) {
                HealthConnectSync.setEnabled(context, true)
                if (!HealthConnectSync.hasExerciseWritePermission(context)) {
                    onRequestHealthConnect()
                } else {
                    Toast.makeText(context, I18n.tr(
                        "Автопередачу в Health Connect увімкнено",
                        "Health Connect auto-sync enabled",
                        "Autosynchronizacja Health Connect włączona",
                        "Health Connect Auto-Sync aktiviert",
                        "Sincronización automática de Health Connect activada",
                        "Sincronização automática do Health Connect ativada"
                    ), Toast.LENGTH_SHORT).show()
                }
            } else {
                HealthConnectSync.setEnabled(context, false)
                Toast.makeText(context, I18n.tr(
                    "Автопередачу в Health Connect вимкнено",
                    "Health Connect auto-sync disabled",
                    "Autosynchronizacja Health Connect wyłączona",
                    "Health Connect Auto-Sync deaktiviert",
                    "Sincronización automática de Health Connect desactivada",
                    "Sincronização automática do Health Connect desativada"
                ), Toast.LENGTH_SHORT).show()
            }
            render()
        }

        swHcCalories.setOnCheckedChangeListener { _, isChecked ->
            if (bindingHealthSwitches) return@setOnCheckedChangeListener
            HealthConnectSync.setIncludeCalories(context, isChecked)
            if (isChecked && HealthConnectSync.isSupported()) {
                if (!HealthConnectSync.hasCaloriesWritePermission(context)) {
                    onRequestHealthConnect()
                } else {
                    HealthConnectSync.refreshWeightFromHealthConnect(context) { render() }
                }
            }
            render()
        }

        btnHcSaveWeight.setOnClickListener {
            val kg = etHcWeight.text.toString().trim().replace(',', '.').toFloatOrNull()
            if (kg == null || kg !in 30f..250f) {
                Toast.makeText(context, I18n.tr(
                    "Введіть коректну вагу від 30 до 250 кг",
                    "Enter a valid weight from 30 to 250 kg",
                    "Wpisz poprawną wagę od 30 do 250 kg",
                    "Gib ein gültiges Gewicht (30–250 kg) ein",
                    "Introduce un peso válido entre 30 y 250 kg",
                    "Digite um peso válido entre 30 e 250 kg"
                ), Toast.LENGTH_SHORT).show()
            } else {
                HealthConnectSync.setWeightKg(context, kg, fromHealthConnect = false)
                Toast.makeText(context, I18n.tr(
                    "Вагу збережено: ${kg.roundToInt()} кг",
                    "Weight saved: ${kg.roundToInt()} kg",
                    "Waga zapisana: ${kg.roundToInt()} kg",
                    "Gewicht gespeichert: ${kg.roundToInt()} kg",
                    "Peso guardado: ${kg.roundToInt()} kg",
                    "Peso salvo: ${kg.roundToInt()} kg"
                ), Toast.LENGTH_SHORT).show()
                render()
            }
        }

        btnHcConnect.setOnClickListener {
            if (!HealthConnectSync.isSupported()) {
                Toast.makeText(context, I18n.tr(
                    "Health Connect вбудовано в Android 14+",
                    "Health Connect is built into Android 14+",
                    "Health Connect jest dostępny od Androida 14+",
                    "Health Connect ist ab Android 14+ integriert",
                    "Health Connect está integrado en Android 14+",
                    "Health Connect está integrado ao Android 14+"
                ), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!HealthConnectSync.hasExerciseWritePermission(context)) {
                HealthConnectSync.setEnabled(context, true)
                onRequestHealthConnect()
            } else {
                onOpenHealthConnectSettings()
            }
        }

        btnHcSyncHistory.setOnClickListener {
            if (syncingHistory) return@setOnClickListener
            val data = repository.loadData()
            val count = HealthConnectSync.countCompletedHistoryEntries(data)
            if (count == 0) {
                Toast.makeText(context, I18n.tr(
                    "В історії ще немає завершених вправ",
                    "No completed exercises in history yet",
                    "Brak ukończonych ćwiczeń w historii",
                    "Noch keine abgeschlossenen Übungen im Verlauf",
                    "Aún no hay ejercicios completados en el historial",
                    "Ainda não há exercícios concluídos no histórico"
                ), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            syncingHistory = true
            btnHcSyncHistory.text = I18n.tr("Синхронізація ($count)…", "Syncing ($count)…", "Synchronizacja ($count)…", "Synchronisiere ($count)…", "Sincronizando ($count)…", "Sincronizando ($count)…")
            HealthConnectSync.syncAllHistory(context, data) { synced, err ->
                syncingHistory = false
                if (err != null) {
                    Toast.makeText(context, "${I18n.tr("Помилка", "Error", "Błąd", "Fehler", "Error", "Erro")}: $err", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(context, I18n.tr(
                        "Передано в Health Connect: $synced вправ ✓",
                        "Synced to Health Connect: $synced workouts ✓",
                        "Wysłano do Health Connect: $synced treningów ✓",
                        "An Health Connect gesendet: $synced Einheiten ✓",
                        "Enviado a Health Connect: $synced sesiones ✓",
                        "Enviado ao Health Connect: $synced treinos ✓"
                    ), Toast.LENGTH_LONG).show()
                }
                render()
            }
        }

        swBandTimerAlerts.setOnCheckedChangeListener { _, isChecked ->
            if (bindingHealthSwitches) return@setOnCheckedChangeListener
            NotificationHelper.setBandTimerAlertsEnabled(context, isChecked)
        }

        swTimerSounds.setOnCheckedChangeListener { _, isChecked ->
            if (bindingHealthSwitches) return@setOnCheckedChangeListener
            NotificationHelper.setTimerSoundsEnabled(context, isChecked)
        }

        btnRequestNotifPerm.setOnClickListener {
            onRequestNotificationPermissions()
        }

        btnTestNotif.setOnClickListener {
            if (!NotificationHelper.hasNotificationPermission(context)) {
                Toast.makeText(context, I18n.tr(
                    "Спочатку надайте дозвіл на сповіщення",
                    "Grant notification permission first",
                    "Najpierw przyznaj uprawnienia powiadomień",
                    "Bitte zuerst Benachrichtigungen erlauben",
                    "Concede permiso de notificaciones primero",
                    "Conceda permissão de notificações primeiro"
                ), Toast.LENGTH_SHORT).show()
                onRequestNotificationPermissions()
            } else {
                NotificationHelper.showTestNotification(context)
                Toast.makeText(context, I18n.tr(
                    "Тестове сповіщення надіслано",
                    "Test notification sent",
                    "Wysłano testowe powiadomienie",
                    "Test-Benachrichtigung gesendet",
                    "Notificación de prueba enviada",
                    "Notificação de teste enviada"
                ), Toast.LENGTH_SHORT).show()
            }
        }

        btnRefreshWidget.setOnClickListener {
            TodayWidgetProvider.requestUpdate(context)
            Toast.makeText(context, I18n.tr(
                "Віджети оновлено", "Widgets refreshed", "Widżety odświeżone", "Widgets aktualisiert", "Widgets actualizados", "Widgets atualizados"
            ), Toast.LENGTH_SHORT).show()
        }

        btnToggleDeload.setOnClickListener {
            val active = repository.loadData().isDeloadActiveOn()
            val fb = if (active) {
                repository.stopDeloadWeek()
            } else {
                repository.startDeloadWeek(days = 7, reductionPercent = 25)
            }
            fb.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            onConfigUpdated()
            render()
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

        btnSettingsBack.background = ThemeManager.pillOutlineBg(context, c)
        btnSettingsBack.setTextColor(c.textPrimary)
        tvSectionLabel.setTextColor(c.accent)
        tvTitle.setTextColor(c.textPrimary)

        for (card in listOf(cardAppearance, cardGemini, cardJson, cardAutoBackup, cardHealthConnect, cardNotifications, cardWidget, cardReset)) {
            card.background = ThemeManager.cardBg(context, c)
        }
        for (title in listOf(tvAppearanceTitle, tvGeminiTitle, tvJsonTitle, tvAutoBackupTitle, tvHcTitle, tvNotifTitle, tvWidgetTitle, tvResetTitle)) {
            title.setTextColor(c.textPrimary)
        }
        for (desc in listOf(tvAppearanceLangLabel, tvAppearanceModeLabel, tvAppearanceAccentLabel, tvGeminiGuide, tvJsonDesc, tvAutoBackupDesc, tvHcDesc, tvHcWeightLabel, tvExactAlarmStatus, tvWidgetDesc, tvResetDesc)) {
            desc.setTextColor(c.textSecondary)
        }
        ThemeManager.tintCompoundButton(cbIncludeHistory, c)
        renderGeminiSection(c)
        renderAutoBackupSection(c)
        renderHealthConnectSection(c)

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

        val deloadActive = repository.loadData().isDeloadActiveOn()
        btnToggleDeload.text = if (deloadActive) {
            I18n.tr(
                "Завершити тиждень відновлення (Deload ✓)",
                "End recovery week (Deload ✓)",
                "Zakończ tydzień regeneracji (Deload ✓)",
                "Erholungswoche beenden (Deload ✓)",
                "Terminar semana de descarga (Deload ✓)",
                "Encerrar semana de recuperação (Deload ✓)"
            )
        } else {
            I18n.tr(
                "Увімкнути тиждень відновлення Deload (−25% · 7 днів)",
                "Start recovery week Deload (−25% · 7 days)",
                "Włącz tydzień regeneracji Deload (−25% · 7 dni)",
                "Erholungswoche Deload starten (−25 % · 7 Tage)",
                "Activar semana de descarga Deload (−25% · 7 días)",
                "Ativar semana de recuperação Deload (−25% · 7 dias)"
            )
        }
        btnToggleDeload.background = if (deloadActive) ThemeManager.pillEasyBg(context, c) else ThemeManager.pillOutlineBg(context, c)
        btnToggleDeload.setTextColor(c.easyAccent)

        btnResetDefault.background = ThemeManager.pillOutlineBg(context, c)
        btnResetDefault.setTextColor(c.accent)
        btnClearPlan.background = ThemeManager.pillOutlineBg(context, c)
        btnClearPlan.setTextColor(c.missedAccent)

        renderLanguagePicker(c)
        renderThemeModePicker(c)
        renderAccentPalettePicker(c)

        val hasNotif = NotificationHelper.hasNotificationPermission(context)
        bindingHealthSwitches = true
        swBandTimerAlerts.isChecked = NotificationHelper.isBandTimerAlertsEnabled(context)
        swTimerSounds.isChecked = NotificationHelper.isTimerSoundsEnabled(context)
        bindingHealthSwitches = false
        ThemeManager.tintSwitch(swBandTimerAlerts, c)
        ThemeManager.tintSwitch(swTimerSounds, c)
        tvNotifStatus.text = if (hasNotif) {
            I18n.tr(
                "Сповіщення: дозволено ✓", "Notifications: allowed ✓", "Powiadomienia: dozwolone ✓", "Benachrichtigungen: erlaubt ✓", "Notificaciones: permitidas ✓", "Notificações: permitidas ✓"
            )
        } else {
            I18n.tr(
                "Сповіщення: потрібен дозвіл Android 13+", "Notifications: Android 13+ permission required", "Powiadomienia: wymagane uprawnienie Android 13+", "Benachrichtigungen: Android 13+ Berechtigung nötig", "Notificaciones: requiere permiso Android 13+", "Notificações: requer permissão Android 13+"
            )
        }
        tvNotifStatus.setTextColor(if (hasNotif) c.accent else c.easyAccent)

        val canExact = ReminderScheduler.canScheduleExact(context)
        tvExactAlarmStatus.text = when {
            Build.VERSION.SDK_INT < 31 -> I18n.tr(
                "Точні нагадування: активні", "Exact reminders: active", "Dokładne przypomnienia: aktywne", "Exakte Erinnerungen: aktiv", "Recordatorios exactos: activos", "Lembretes exatos: ativos"
            )
            canExact -> I18n.tr(
                "Точний розклад будильників: дозволено ✓", "Exact alarms: allowed ✓", "Dokładne alarmy: dozwolone ✓", "Exakte Wecker: erlaubt ✓", "Alarmas exactas: permitidas ✓", "Alarmes exatos: permitidos ✓"
            )
            else -> I18n.tr(
                "Точний розклад: стандартний режим (натисніть «Дозволи» для точності до хвилини)",
                "Exact schedule: standard mode (tap «Permissions» for minute accuracy)",
                "Dokładny harmonogram: tryb standardowy (kliknij «Uprawnienia»)",
                "Exakter Zeitplan: Standardmodus (tippe auf «Rechte»)",
                "Horario exacto: modo estándar (toca «Permisos» para precisión)",
                "Horário exato: modo padrão (toque em «Permissões» para precisão)"
            )
        }
    }

    private fun renderGeminiSection(c: ThemeColors) {
        val hasKey = GeminiConfig.hasApiKey(context)
        val savedKey = GeminiConfig.getApiKey(context)
        tvGeminiStatus.text = if (hasKey) {
            I18n.tr(
                "API-ключ підключено ✓ (доступний вбудований ШІ-чат)",
                "API key connected ✓ (built-in AI chat ready)",
                "Klucz API podłączony ✓ (wbudowany czat AI gotowy)",
                "API-Schlüssel verbunden ✓ (KI-Chat bereit)",
                "Clave API conectada ✓ (chat IA listo)",
                "Chave API conectada ✓ (chat IA pronto)"
            )
        } else {
            I18n.tr(
                "Не підключено (додайте ключ для вбудованого ШІ-чату)",
                "Not connected (add key to enable built-in AI chat)",
                "Niepodłączono (dodaj klucz, aby włączyć czat AI)",
                "Nicht verbunden (Schlüssel für KI-Chat hinzufügen)",
                "No conectado (añade clave para activar el chat IA)",
                "Não conectado (adicione a chave para ativar o chat IA)"
            )
        }
        tvGeminiStatus.setTextColor(if (hasKey) c.accent else c.textSecondary)

        btnOpenAiStudio.background = ThemeManager.pillDoneBg(context, c)
        btnOpenAiStudio.setTextColor(c.accent)

        etGeminiKey.background = ThemeManager.inputBg(context, c)
        etGeminiKey.setTextColor(c.textPrimary)
        etGeminiKey.setHintTextColor(c.textMuted)
        if (!etGeminiKey.hasFocus()) {
            etGeminiKey.setText(savedKey)
        }

        btnGeminiSave.background = ThemeManager.pillPrimaryBg(context, c)
        btnGeminiSave.setTextColor(c.onAccent)
        btnGeminiTest.background = ThemeManager.pillOutlineBg(context, c)
        btnGeminiTest.setTextColor(c.accent)
        btnGeminiClear.background = ThemeManager.pillOutlineBg(context, c)
        btnGeminiClear.setTextColor(c.missedAccent)

        val resolvedModel = GeminiConfig.getResolvedAutoModelId(context)
        tvGeminiModelHint.setTextColor(c.textMuted)
        tvGeminiModelHint.text = if (hasKey && resolvedModel.isNotBlank()) {
            I18n.tr(
                "Активна модель: $resolvedModel (підбирається автоматично під безкоштовний тариф Gemini).",
                "Active model: $resolvedModel (auto-selected for Gemini free tier).",
                "Aktywny model: $resolvedModel (dobierany automatycznie dla darmowego planu Gemini).",
                "Aktives Modell: $resolvedModel (automatisch für Gemini Free gewählt).",
                "Modelo activo: $resolvedModel (elegido automáticamente para el plan gratuito).",
                "Modelo ativo: $resolvedModel (selecionado automaticamente para o plano gratuito)."
            )
        } else {
            I18n.tr(
                "Модель Gemini підбирається автоматично (актуальна безкоштовна Flash-версія).",
                "Gemini model is chosen automatically (latest free Flash model).",
                "Model Gemini jest dobierany automatycznie (aktualna darmowa wersja Flash).",
                "Gemini-Modell wird automatisch gewählt (aktuelle kostenlose Flash-Version).",
                "El modelo Gemini se selecciona automáticamente (versión Flash gratuita).",
                "O modelo Gemini é escolhido automaticamente (versão Flash gratuita)."
            )
        }

        bindingHealthSwitches = true
        swGeminiAutoDaily.isChecked = GeminiConfig.isAutoDailySummaryEnabled(context)
        bindingHealthSwitches = false
        ThemeManager.tintSwitch(swGeminiAutoDaily, c)
    }

    private fun renderAutoBackupSection(c: ThemeColors) {
        val hasFolder = AutoBackupManager.hasFolder(context)
        val enabled = AutoBackupManager.isEnabled(context)
        val folderLabel = AutoBackupManager.getFolderLabel(context)
        val lastTime = AutoBackupManager.getLastBackupTime(context)
        val lastErr = AutoBackupManager.getLastError(context)

        bindingHealthSwitches = true
        swAutoBackupEnabled.isChecked = hasFolder && enabled
        bindingHealthSwitches = false
        ThemeManager.tintSwitch(swAutoBackupEnabled, c)

        tvAutoBackupStatus.text = when {
            lastErr.isNotBlank() -> "⚠ $lastErr"
            hasFolder && enabled && lastTime.isNotBlank() -> I18n.tr(
                "Папка: $folderLabel · останній бекап: $lastTime ✓",
                "Folder: $folderLabel · last backup: $lastTime ✓",
                "Folder: $folderLabel · ostatnia kopia: $lastTime ✓",
                "Ordner: $folderLabel · letztes Backup: $lastTime ✓",
                "Carpeta: $folderLabel · última copia: $lastTime ✓",
                "Pasta: $folderLabel · último backup: $lastTime ✓"
            )
            hasFolder && enabled -> I18n.tr(
                "Папка: $folderLabel · автобекап активний ✓",
                "Folder: $folderLabel · auto-backup active ✓",
                "Folder: $folderLabel · autokopia aktywna ✓",
                "Ordner: $folderLabel · Auto-Backup aktiv ✓",
                "Carpeta: $folderLabel · copia automática activa ✓",
                "Pasta: $folderLabel · backup automático ativo ✓"
            )
            hasFolder -> I18n.tr(
                "Папка: $folderLabel · автобекап вимкнено",
                "Folder: $folderLabel · auto-backup paused",
                "Folder: $folderLabel · autokopia wyłączona",
                "Ordner: $folderLabel · Auto-Backup pausiert",
                "Carpeta: $folderLabel · copia automática desactivada",
                "Pasta: $folderLabel · backup automático pausado"
            )
            else -> I18n.tr("Папку не обрано", "No folder selected", "Nie wybrano folderu", "Kein Ordner gewählt", "Sin carpeta elegida", "Nenhuma pasta escolhida")
        }
        tvAutoBackupStatus.setTextColor(
            when {
                lastErr.isNotBlank() -> c.missedAccent
                hasFolder && enabled -> c.accent
                else -> c.textSecondary
            }
        )

        btnAutoBackupPick.text = if (hasFolder) {
            I18n.tr("Змінити папку", "Change folder", "Zmień folder", "Ordner ändern", "Cambiar carpeta", "Alterar pasta")
        } else {
            I18n.tr("Обрати папку", "Choose folder", "Wybierz folder", "Ordner wählen", "Elegir carpeta", "Escolher pasta")
        }
        btnAutoBackupPick.background = ThemeManager.pillDoneBg(context, c)
        btnAutoBackupPick.setTextColor(c.accent)
        btnAutoBackupNow.background = ThemeManager.pillOutlineBg(context, c)
        btnAutoBackupNow.setTextColor(if (hasFolder) c.textPrimary else c.textMuted)
    }

    private fun renderHealthConnectSection(c: ThemeColors) {
        val supported = HealthConnectSync.isSupported()
        val hasPerm = HealthConnectSync.hasExerciseWritePermission(context)
        val enabled = HealthConnectSync.isEnabled(context)
        val includeCal = HealthConnectSync.isIncludeCalories(context)

        bindingHealthSwitches = true
        swHcEnabled.isEnabled = supported
        swHcEnabled.isChecked = supported && enabled
        swHcCalories.isEnabled = supported
        swHcCalories.isChecked = supported && includeCal
        bindingHealthSwitches = false

        ThemeManager.tintSwitch(swHcEnabled, c)
        ThemeManager.tintSwitch(swHcCalories, c)

        tvHcStatus.text = when {
            !supported -> I18n.tr(
                "Недоступно на цій версії Android (потрібен Android 14+)",
                "Unavailable on this Android version (Android 14+ required)",
                "Niedostępne na tej wersji Androida (wymagany Android 14+)",
                "Auf dieser Android-Version nicht verfügbar (Android 14+ nötig)",
                "No disponible en esta versión de Android (requiere Android 14+)",
                "Indisponível nesta versão do Android (requer Android 14+)"
            )
            hasPerm && enabled -> I18n.tr(
                "Підключено · завершені вправи передаються автоматично ✓",
                "Connected · completed workouts sync automatically ✓",
                "Połączono · ukończone ćwiczenia synchronizują się automatycznie ✓",
                "Verbunden · abgeschlossene Übungen werden automatisch synchronisiert ✓",
                "Conectado · ejercicios completados se sincronizan automáticamente ✓",
                "Conectado · treinos concluídos sincronizam automaticamente ✓"
            )
            hasPerm -> I18n.tr(
                "Дозволи надано · автопередачу вимкнено",
                "Permissions granted · auto-sync is off",
                "Uprawnienia przyznane · autosynchronizacja wyłączona",
                "Rechte erteilt · Auto-Sync ist aus",
                "Permisos concedidos · autosincronización apagada",
                "Permissões concedidas · sincronização automática desligada"
            )
            enabled -> I18n.tr(
                "Потрібно надати дозвіл у Health Connect",
                "Permission required in Health Connect",
                "Wymagane uprawnienie w Health Connect",
                "Berechtigung in Health Connect erforderlich",
                "Se requiere permiso en Health Connect",
                "Permissão necessária no Health Connect"
            )
            else -> I18n.tr("Не підключено", "Not connected", "Niepołączono", "Nicht verbunden", "No conectado", "Não conectado")
        }
        tvHcStatus.setTextColor(
            when {
                !supported -> c.textMuted
                hasPerm && enabled -> c.accent
                enabled && !hasPerm -> c.easyAccent
                else -> c.textSecondary
            }
        )

        val lastSync = HealthConnectSync.getLastSyncInfo(context)
        if (lastSync.isNotBlank()) {
            tvHcLastSync.visibility = View.VISIBLE
            tvHcLastSync.text = "${I18n.tr("Остання передача", "Last sync", "Ostatnia synchr.", "Letzter Sync", "Última sincr.", "Última sincr.")}: $lastSync"
            tvHcLastSync.setTextColor(c.textMuted)
        } else {
            tvHcLastSync.visibility = View.GONE
        }

        llHcWeightRow.visibility = if (supported && includeCal) View.VISIBLE else View.GONE
        val weightKg = HealthConnectSync.getWeightKg(context).roundToInt()
        val fromHc = HealthConnectSync.isWeightFromHealthConnect(context)
        tvHcWeightLabel.text = if (fromHc) {
            I18n.tr("Вага з Health Connect (кг)", "Weight from Health Connect (kg)", "Waga z Health Connect (kg)", "Gewicht aus Health Connect (kg)", "Peso de Health Connect (kg)", "Peso do Health Connect (kg)")
        } else {
            I18n.tr("Вага для розрахунку (кг)", "Weight for calculation (kg)", "Waga do obliczeń (kg)", "Gewicht für Berechnung (kg)", "Peso para cálculo (kg)", "Peso para cálculo (kg)")
        }
        if (!etHcWeight.hasFocus()) {
            etHcWeight.setText(weightKg.toString())
        }
        etHcWeight.background = ThemeManager.inputBg(context, c)
        etHcWeight.setTextColor(c.textPrimary)
        btnHcSaveWeight.background = ThemeManager.pillOutlineBg(context, c)
        btnHcSaveWeight.setTextColor(c.accent)

        btnHcConnect.visibility = if (supported) View.VISIBLE else View.GONE
        if (hasPerm) {
            btnHcConnect.text = I18n.tr(
                "Керувати дозволами Health Connect",
                "Manage Health Connect permissions",
                "Zarządzaj uprawnieniami Health Connect",
                "Health Connect-Rechte verwalten",
                "Gestionar permisos de Health Connect",
                "Gerenciar permissões do Health Connect"
            )
            btnHcConnect.background = ThemeManager.pillOutlineBg(context, c)
            btnHcConnect.setTextColor(c.textPrimary)
        } else {
            btnHcConnect.text = I18n.tr(
                "Підключити Health Connect",
                "Connect Health Connect",
                "Połącz z Health Connect",
                "Health Connect verbinden",
                "Conectar Health Connect",
                "Conectar Health Connect"
            )
            btnHcConnect.background = ThemeManager.pillDoneBg(context, c)
            btnHcConnect.setTextColor(c.accent)
        }

        val histCount = HealthConnectSync.countCompletedHistoryEntries(repository.loadData())
        btnHcSyncHistory.visibility = if (supported && hasPerm) View.VISIBLE else View.GONE
        btnHcSyncHistory.background = ThemeManager.pillDoneBg(context, c)
        btnHcSyncHistory.setTextColor(c.accent)
        if (!syncingHistory) {
            val baseLabel = I18n.tr(
                "Синхронізувати всю історію",
                "Sync full history",
                "Synchronizuj całą historię",
                "Gesamten Verlauf synchronisieren",
                "Sincronizar todo el historial",
                "Sincronizar todo o histórico"
            )
            btnHcSyncHistory.text = if (histCount > 0) "$baseLabel ($histCount)" else baseLabel
        }
    }

    private fun renderLanguagePicker(c: ThemeColors) {
        llAppLanguages.removeAllViews()
        val activeLang = LocaleManager.getSavedLanguage(context)
        val gap = UiHelpers.dp(context, 6)
        val radius = UiHelpers.dp(context, 10).toFloat()
        val height = UiHelpers.dp(context, 38)

        fun buildLangChip(lang: AppLanguage, label: String, lp: LinearLayout.LayoutParams): TextView {
            val selected = lang == activeLang
            return TextView(context).apply {
                text = if (selected) "$label ✓" else label
                textSize = 11.5f
                setTypeface(typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)
                gravity = Gravity.CENTER
                setTextColor(if (selected) c.onAccent else c.textPrimary)
                background = if (selected) {
                    UiHelpers.roundedBg(c.accent, radius)
                } else {
                    UiHelpers.roundedBg(c.surfaceSubtle, radius, c.border, UiHelpers.dp(context, 1))
                }
                layoutParams = lp
                setOnClickListener {
                    if (lang != activeLang) {
                        LocaleManager.setLanguage(context, lang)
                        TodayWidgetProvider.requestUpdate(context)
                        onThemeChanged()
                    }
                }
            }
        }

        // Top full-width Auto (System) pill
        val autoLabel = I18n.tr(
            "Авто (мова системи)",
            "Auto (system language)",
            "Auto (język systemu)",
            "Auto (Systemsprache)",
            "Auto (idioma del sistema)",
            "Auto (idioma do sistema)"
        )
        llAppLanguages.addView(
            buildLangChip(
                AppLanguage.SYSTEM,
                autoLabel,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height)
            )
        )

        // 2 symmetrical rows of 3 explicit languages (6 total)
        val explicitLangs = AppLanguage.values().filter { it != AppLanguage.SYSTEM }
        val perRow = 3
        var row: LinearLayout? = null
        explicitLangs.forEachIndexed { idx, lang ->
            if (idx % perRow == 0) {
                row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = gap }
                }
                llAppLanguages.addView(row)
            }
            val lp = LinearLayout.LayoutParams(0, height, 1f).apply {
                if (idx % perRow != 0) marginStart = gap
            }
            row?.addView(buildLangChip(lang, lang.nativeLabel, lp))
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
                    val paletteLabel = palette.localizedLabel()
                    text = if (selected) "$paletteLabel ✓" else paletteLabel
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
            cm.setPrimaryClip(ClipData.newPlainText("AI Coach Prompt", prompt))
            btnCopyPrompt.text = I18n.tr(
                "✓ Промпт скопійовано! Вставте в чат із ШІ",
                "✓ Prompt copied! Paste into AI chat",
                "✓ Prompt skopiowany! Wklej do czatu AI",
                "✓ Prompt kopiert! In den KI-Chat einfügen",
                "✓ ¡Prompt copiado! Pégalo en tu chat IA",
                "✓ Prompt copiado! Cole no seu chat IA"
            )
            Toast.makeText(
                context,
                I18n.tr(
                    "Запит для ШІ скопійовано в буфер обміну",
                    "AI prompt copied to clipboard",
                    "Zapytanie dla AI skopiowane do schowka",
                    "KI-Prompt in Zwischenablage kopiert",
                    "Prompt IA copiado al portapapeles",
                    "Prompt de IA copiado para a área de transferência"
                ),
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
                Toast.makeText(context, I18n.tr(
                    "Буфер обміну порожній", "Clipboard is empty", "Schowek jest pusty", "Zwischenablage ist leer", "Portapapeles vacío", "Área de transferência vazia"
                ), Toast.LENGTH_SHORT).show()
            }
        }

        btnPickFile.setOnClickListener {
            onRequestImportFile { content ->
                etJson.setText(content)
                tvError.visibility = View.GONE
            }
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle(I18n.tr("Імпортувати JSON", "Import JSON", "Importuj JSON", "JSON importieren", "Importar JSON", "Importar JSON"))
            .setView(view)
            .setPositiveButton(I18n.tr("Застосувати", "Apply", "Zastosuj", "Anwenden", "Aplicar", "Aplicar"), null)
            .setNegativeButton(I18n.tr("Скасувати", "Cancel", "Anuluj", "Abbrechen", "Cancelar", "Cancelar"), null)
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
                        val modeLabel = if (mode == ImportMode.PLAN_ONLY) {
                            I18n.tr("план оновлено", "plan updated", "plan zaktualizowany", "Plan aktualisiert", "plan actualizado", "plano atualizado")
                        } else {
                            I18n.tr("дані перезаписано", "data overwritten", "dane nadpisane", "Daten überschrieben", "datos sobrescritos", "dados sobrescritos")
                        }
                        Toast.makeText(
                            context,
                            I18n.tr(
                                "Імпортовано вправ: ${result.exercises.size} ($modeLabel)",
                                "Imported exercises: ${result.exercises.size} ($modeLabel)",
                                "Zaimportowano ćwiczeń: ${result.exercises.size} ($modeLabel)",
                                "Übungen importiert: ${result.exercises.size} ($modeLabel)",
                                "Ejercicios importados: ${result.exercises.size} ($modeLabel)",
                                "Exercícios importados: ${result.exercises.size} ($modeLabel)"
                            ),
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
            I18n.tr(
                "Завантажити 9 вправ із заміром максимуму (зберегти історію)",
                "Load 9 exercises with max test (keep history)",
                "Wczytaj 9 ćwiczeń z testem maks. (zachowaj historię)",
                "9 Übungen mit Max-Test laden (Verlauf behalten)",
                "Cargar 9 ejercicios con test máx. (mantener historial)",
                "Carregar 9 exercícios com teste máx. (manter histórico)"
            ),
            I18n.tr(
                "Завантажити 9 вправ із готовими стартовими нормами (зберегти історію)",
                "Load 9 exercises with preset starting targets (keep history)",
                "Wczytaj 9 ćwiczeń z gotowymi celami (zachowaj historię)",
                "9 Übungen mit festen Startzielen laden (Verlauf behalten)",
                "Cargar 9 ejercicios con metas iniciales (mantener historial)",
                "Carregar 9 exercícios com metas iniciais (manter histórico)"
            ),
            I18n.tr(
                "Завантажити 9 вправ із заміром та очистити історію",
                "Load 9 exercises with max test and clear history",
                "Wczytaj 9 ćwiczeń z testem i wyczyść historię",
                "9 Übungen mit Max-Test laden und Verlauf löschen",
                "Cargar 9 ejercicios con test y borrar historial",
                "Carregar 9 exercícios com teste e limpar histórico"
            )
        )
        var selected = 0
        val dialog = AlertDialog.Builder(context)
            .setTitle(I18n.tr("Завантажити базовий план?", "Load starter plan?", "Wczytać plan startowy?", "Basisplan laden?", "¿Cargar plan base?", "Carregar plano base?"))
            .setSingleChoiceItems(options, 0) { _, which -> selected = which }
            .setPositiveButton(I18n.tr("Завантажити", "Load", "Wczytaj", "Laden", "Cargar", "Carregar")) { _, _ ->
                val clearHist = selected == 2
                val withCal = selected == 0 || selected == 2
                repository.resetToDefaultPlan(clearHistory = clearHist, requireCalibration = withCal)
                onConfigUpdated()
                Toast.makeText(context, I18n.tr(
                    "Базовий план завантажено (9 вправ)",
                    "Starter plan loaded (9 exercises)",
                    "Plan startowy wczytany (9 ćwiczeń)",
                    "Basisplan geladen (9 Übungen)",
                    "Plan base cargado (9 ejercicios)",
                    "Plano base carregado (9 exercícios)"
                ), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(I18n.tr("Скасувати", "Cancel", "Anuluj", "Abbrechen", "Cancelar", "Cancelar"), null)
            .create()
        dialog.setOnShowListener { ThemeManager.styleDialog(dialog, c) }
        dialog.show()
    }

    private fun showClearPlanDialog() {
        val c = ThemeManager.resolve(context)
        val options = arrayOf(
            I18n.tr(
                "Очистити лише список вправ (зберегти історію)",
                "Clear exercise list only (keep history)",
                "Wyczyść tylko listę ćwiczeń (zachowaj historię)",
                "Nur Übungsliste leeren (Verlauf behalten)",
                "Limpiar solo la lista de ejercicios (mantener historial)",
                "Limpar apenas a lista de exercícios (manter histórico)"
            ),
            I18n.tr(
                "Очистити вправи та всю історію",
                "Clear exercises and all history",
                "Wyczyść ćwiczenia i całą historię",
                "Übungen und gesamten Verlauf löschen",
                "Limpiar ejercicios y todo el historial",
                "Limpar exercícios e todo o histórico"
            )
        )
        var selected = 0
        val dialog = AlertDialog.Builder(context)
            .setTitle(I18n.tr("Очистити план?", "Clear plan?", "Wyczyścić plan?", "Plan leeren?", "¿Limpiar plan?", "Limpar plano?"))
            .setSingleChoiceItems(options, 0) { _, which -> selected = which }
            .setPositiveButton(I18n.tr("Очистити", "Clear", "Wyczyść", "Leeren", "Limpiar", "Limpar")) { _, _ ->
                repository.clearPlan(clearHistory = (selected == 1))
                onConfigUpdated()
                Toast.makeText(context, I18n.tr("План очищено", "Plan cleared", "Plan wyczyszczony", "Plan geleert", "Plan limpiado", "Plano limpo"), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(I18n.tr("Скасувати", "Cancel", "Anuluj", "Abbrechen", "Cancelar", "Cancelar"), null)
            .create()
        dialog.setOnShowListener { ThemeManager.styleDialog(dialog, c) }
        dialog.show()
    }
}
