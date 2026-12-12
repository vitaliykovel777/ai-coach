package ua.softstep.tracker.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import ua.softstep.tracker.R
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.data.AutoBackupManager
import ua.softstep.tracker.health.HealthConnectSync
import ua.softstep.tracker.notification.NotificationHelper
import ua.softstep.tracker.notification.ReminderScheduler
import ua.softstep.tracker.widget.TodayWidgetProvider
import java.time.LocalDate

class MainActivity : Activity() {

    private lateinit var repository: AppRepository
    private lateinit var tabContainer: FrameLayout
    private lateinit var bottomNav: View

    private lateinit var todayView: View
    private lateinit var calendarView: View
    private lateinit var aiChatView: View
    private lateinit var chartsView: View
    private lateinit var exercisesView: View
    private lateinit var settingsView: View

    private lateinit var todayController: TodayTabController
    private lateinit var calendarController: CalendarTabController
    private lateinit var aiChatController: AiChatTabController
    private lateinit var chartsController: ChartsTabController
    private lateinit var exercisesController: ExercisesTabController
    private lateinit var settingsController: SettingsTabController

    private var currentTab: Int = TAB_TODAY
    private var isSettingsOpen: Boolean = false
    private var pendingExportJson: String? = null
    private var pendingImportCallback: ((String) -> Unit)? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        LocaleManager.sync(this)
        ThemeManager.applyActivityTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        applySystemBarInsets()
        applyChromeColors()

        repository = AppRepository.getInstance(this)
        tabContainer = findViewById(R.id.tab_content_container)
        bottomNav = findViewById(R.id.bottom_nav)

        val inflater = LayoutInflater.from(this)
        todayView = inflater.inflate(R.layout.view_tab_today, tabContainer, false)
        calendarView = inflater.inflate(R.layout.view_tab_calendar, tabContainer, false)
        aiChatView = inflater.inflate(R.layout.view_tab_ai_chat, tabContainer, false)
        chartsView = inflater.inflate(R.layout.view_tab_charts, tabContainer, false)
        exercisesView = inflater.inflate(R.layout.view_tab_exercises, tabContainer, false)
        settingsView = inflater.inflate(R.layout.view_tab_settings, tabContainer, false)

        todayController = TodayTabController(
            context = this,
            rootView = todayView,
            repository = repository,
            onDataChanged = { onAppStateChanged(rescheduleAlarms = false) },
            onPlanChanged = { onAppStateChanged(rescheduleAlarms = true) },
            onOpenImportJson = {
                openSettings()
                settingsController.openImportDialog()
            },
            onOpenSettings = { openSettings() }
        )

        calendarController = CalendarTabController(
            context = this,
            rootView = calendarView,
            repository = repository
        )

        aiChatController = AiChatTabController(
            context = this,
            rootView = aiChatView,
            repository = repository,
            onOpenSettings = { openSettings() },
            onPlanImported = {
                onAppStateChanged(rescheduleAlarms = true)
                selectTab(TAB_TODAY)
            }
        )

        chartsController = ChartsTabController(
            context = this,
            rootView = chartsView,
            repository = repository
        )

        exercisesController = ExercisesTabController(
            context = this,
            rootView = exercisesView,
            repository = repository,
            onPlanChanged = { onAppStateChanged(rescheduleAlarms = true) }
        )

        settingsController = SettingsTabController(
            context = this,
            rootView = settingsView,
            repository = repository,
            onRequestExportFile = { json -> launchCreateJsonDocument(json) },
            onRequestImportFile = { cb -> launchOpenJsonDocument(cb) },
            onRequestPickBackupFolder = { launchPickBackupFolder() },
            onRequestNotificationPermissions = { requestNotificationAndAlarmPermissions() },
            onRequestHealthConnect = { HealthConnectSync.requestPermissions(this, REQ_HEALTH_CONNECT) },
            onOpenHealthConnectSettings = { HealthConnectSync.openHealthConnectSettings(this) },
            onConfigUpdated = { onAppStateChanged(rescheduleAlarms = true) },
            onThemeChanged = {
                TodayWidgetProvider.requestUpdate(this)
                recreate()
            },
            onBackClick = { closeSettings() }
        )

        setupBottomNavigation()

        currentTab = savedInstanceState?.getInt(STATE_CURRENT_TAB, TAB_TODAY)
            ?: intent?.getIntExtra(EXTRA_OPEN_TAB, TAB_TODAY)
            ?: TAB_TODAY
        isSettingsOpen = savedInstanceState?.getBoolean(STATE_SETTINGS_OPEN, false) ?: false

        if (isSettingsOpen) {
            openSettings()
        } else {
            selectTab(currentTab)
        }

        NotificationHelper.ensureChannel(this)
        if (Build.VERSION.SDK_INT >= 33 && !NotificationHelper.hasNotificationPermission(this)) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_POST_NOTIFICATIONS)
        }
        ReminderScheduler.rescheduleAll(this)
        TodayWidgetProvider.requestUpdate(this)
        maybeLaunchExerciseFromIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val tab = intent.getIntExtra(EXTRA_OPEN_TAB, TAB_TODAY)
        isSettingsOpen = false
        selectTab(tab)
        maybeLaunchExerciseFromIntent(intent)
    }

    private fun maybeLaunchExerciseFromIntent(intent: Intent?) {
        val exId = intent?.getStringExtra(EXTRA_OPEN_EXERCISE_ID)?.trim()
        if (exId.isNullOrEmpty()) return
        intent.removeExtra(EXTRA_OPEN_EXERCISE_ID)
        val ex = repository.getExerciseById(exId) ?: return
        if (!ex.needsCalibration) {
            startActivity(ExerciseWorkoutActivity.createIntent(this, ex.id))
        }
    }

    override fun onResume() {
        super.onResume()
        repository.reloadFromDisk()
        renderCurrentScreen()
        TodayWidgetProvider.requestUpdate(this)
        maybeOfferInitialHealthHistorySync()
    }

    @Deprecated("Using native Activity back handler without AndroidX")
    override fun onBackPressed() {
        if (isSettingsOpen) {
            closeSettings()
            return
        }
        if (currentTab != TAB_TODAY) {
            selectTab(TAB_TODAY)
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_CURRENT_TAB, currentTab)
        outState.putBoolean(STATE_SETTINGS_OPEN, isSettingsOpen)
    }

    private fun applyChromeColors() {
        val c = ThemeManager.resolve(this)
        findViewById<View>(R.id.main_root).setBackgroundColor(c.canvas)
        findViewById<View>(R.id.bottom_nav).background = ThemeManager.navBarBg(this, c)
    }

    private fun applySystemBarInsets() {
        val root = findViewById<View>(R.id.main_root)
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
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

    private fun setupBottomNavigation() {
        findViewById<LinearLayout>(R.id.nav_today).setOnClickListener { selectTab(TAB_TODAY) }
        findViewById<LinearLayout>(R.id.nav_calendar).setOnClickListener { selectTab(TAB_CALENDAR) }
        findViewById<LinearLayout>(R.id.nav_ai).setOnClickListener { selectTab(TAB_AI) }
        findViewById<LinearLayout>(R.id.nav_charts).setOnClickListener { selectTab(TAB_CHARTS) }
        findViewById<LinearLayout>(R.id.nav_exercises).setOnClickListener { selectTab(TAB_EXERCISES) }
    }

    private fun openSettings() {
        isSettingsOpen = true
        bottomNav.visibility = View.GONE
        tabContainer.removeAllViews()
        tabContainer.addView(settingsView)
        settingsController.render()
    }

    private fun closeSettings() {
        isSettingsOpen = false
        bottomNav.visibility = View.VISIBLE
        selectTab(currentTab)
    }

    private fun selectTab(tab: Int) {
        isSettingsOpen = false
        bottomNav.visibility = View.VISIBLE
        currentTab = tab.coerceIn(TAB_TODAY, TAB_EXERCISES)
        tabContainer.removeAllViews()
        val view = when (currentTab) {
            TAB_TODAY -> todayView
            TAB_CALENDAR -> calendarView
            TAB_AI -> aiChatView
            TAB_CHARTS -> chartsView
            TAB_EXERCISES -> exercisesView
            else -> todayView
        }
        tabContainer.addView(view)
        updateBottomNavStyles()
        renderCurrentScreen()
    }

    private fun renderCurrentScreen() {
        if (isSettingsOpen) {
            settingsController.render()
            return
        }
        when (currentTab) {
            TAB_TODAY -> todayController.render()
            TAB_CALENDAR -> calendarController.render()
            TAB_AI -> aiChatController.render()
            TAB_CHARTS -> chartsController.render()
            TAB_EXERCISES -> exercisesController.render()
        }
    }

    private fun updateBottomNavStyles() {
        val c = ThemeManager.resolve(this)
        val activeColor = c.accent
        val inactiveColor = c.textMuted

        val regularTabs = listOf(
            Triple(TAB_TODAY, R.id.nav_today_icon, R.id.nav_today_label),
            Triple(TAB_CALENDAR, R.id.nav_calendar_icon, R.id.nav_calendar_label),
            Triple(TAB_CHARTS, R.id.nav_charts_icon, R.id.nav_charts_label),
            Triple(TAB_EXERCISES, R.id.nav_exercises_icon, R.id.nav_exercises_label)
        )

        for ((tabId, iconId, labelId) in regularTabs) {
            val active = tabId == currentTab
            val color = if (active) activeColor else inactiveColor
            findViewById<ImageView>(iconId).setColorFilter(color)
            val label = findViewById<TextView>(labelId)
            label.setTextColor(color)
            label.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
        }

        // Highlighted center AI pill
        val aiActive = currentTab == TAB_AI
        val aiPill = findViewById<View>(R.id.nav_ai_pill)
        val aiIcon = findViewById<ImageView>(R.id.nav_ai_icon)
        val aiLabel = findViewById<TextView>(R.id.nav_ai_label)
        val pillRadius = UiHelpers.dp(this, 17).toFloat()

        if (aiActive) {
            aiPill.background = UiHelpers.roundedBg(c.accent, pillRadius)
            aiIcon.setColorFilter(c.onAccent)
            aiLabel.setTextColor(c.accent)
            aiLabel.setTypeface(null, Typeface.BOLD)
        } else {
            aiPill.background = UiHelpers.roundedBg(c.accentSoft, pillRadius, c.accentBorder, UiHelpers.dp(this, 1))
            aiIcon.setColorFilter(c.accent)
            aiLabel.setTextColor(c.textSecondary)
            aiLabel.setTypeface(null, Typeface.NORMAL)
        }
    }

    private fun onAppStateChanged(rescheduleAlarms: Boolean) {
        if (rescheduleAlarms) {
            ReminderScheduler.rescheduleAll(this)
        }
        TodayWidgetProvider.requestUpdate(this)
        renderCurrentScreen()
    }

    private fun requestNotificationAndAlarmPermissions() {
        if (Build.VERSION.SDK_INT >= 33 && !NotificationHelper.hasNotificationPermission(this)) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_POST_NOTIFICATIONS)
            return
        }
        if (Build.VERSION.SDK_INT >= 31 && !ReminderScheduler.canScheduleExact(this)) {
            try {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
                return
            } catch (_: Exception) {
                // Fall through
            }
        }
        try {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, I18n.tr(
                "Усі необхідні дозволи вже надано",
                "All required permissions are already granted",
                "Wszystkie wymagane uprawnienia są już przyznane",
                "Alle erforderlichen Berechtigungen sind bereits erteilt",
                "Todos los permisos necesarios ya están concedidos",
                "Todas as permissões necessárias já foram concedidas"
            ), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_POST_NOTIFICATIONS) {
            ReminderScheduler.rescheduleAll(this)
            if (isSettingsOpen) settingsController.render()
        } else if (requestCode == REQ_HEALTH_CONNECT) {
            if (HealthConnectSync.hasExerciseWritePermission(this)) {
                HealthConnectSync.setEnabled(this, true)
                HealthConnectSync.refreshWeightFromHealthConnect(this) {
                    if (isSettingsOpen) settingsController.render()
                }
                Toast.makeText(this, I18n.tr(
                    "Health Connect підключено ✓",
                    "Health Connect connected ✓",
                    "Health Connect połączony ✓",
                    "Health Connect verbunden ✓",
                    "Health Connect conectado ✓",
                    "Health Connect conectado ✓"
                ), Toast.LENGTH_SHORT).show()
                maybeOfferInitialHealthHistorySync()
            } else {
                Toast.makeText(
                    this,
                    I18n.tr(
                        "Дозвіл Health Connect не надано — можна надати в системних налаштуваннях",
                        "Health Connect permission not granted — you can allow it in system settings",
                        "Brak uprawnień Health Connect — możesz je przyznać w ustawieniach systemu",
                        "Health Connect-Berechtigung nicht erteilt — in den Systemeinstellungen aktivierbar",
                        "Permiso de Health Connect no concedido — puedes activarlo en ajustes",
                        "Permissão do Health Connect negada — você pode ativar nos ajustes"
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
            if (isSettingsOpen) settingsController.render()
        }
    }

    private fun maybeOfferInitialHealthHistorySync() {
        if (!HealthConnectSync.isSupported() || !HealthConnectSync.isEnabled(this)) return
        if (!HealthConnectSync.hasExerciseWritePermission(this)) return
        if (HealthConnectSync.hasPromptedHistorySync(this)) return

        val data = repository.loadData()
        val count = HealthConnectSync.countCompletedHistoryEntries(data)
        HealthConnectSync.setPromptedHistorySync(this, true)
        if (count <= 0) return

        val c = ThemeManager.resolve(this)
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle(I18n.tr(
                "Синхронізувати попередні вправи?",
                "Sync past workouts?",
                "Zsynchronizować poprzednie treningi?",
                "Frühere Trainings synchronisieren?",
                "¿Sincronizar entrenamientos anteriores?",
                "Sincronizar treinos anteriores?"
            ))
            .setMessage(I18n.tr(
                "Знайдено виконаних вправ в історії: $count. Передати їх у Health Connect зараз? Повторні записи не створюють дублікатів.",
                "Found $count completed workouts in history. Send them to Health Connect now? Duplicates will not be created.",
                "Znaleziono $count ukończonych treningów w historii. Wysłać je teraz do Health Connect? Duplikaty nie powstaną.",
                "$count abgeschlossene Einheiten im Verlauf gefunden. Jetzt an Health Connect senden? Duplikate werden vermieden.",
                "Se encontraron $count sesiones en el historial. ¿Enviarlas a Health Connect ahora? No se crearán duplicados.",
                "Encontradas $count sessões no histórico. Enviar para o Health Connect agora? Duplicados não serão criados."
            ))
            .setPositiveButton(I18n.tr("Передати ($count)", "Sync ($count)", "Wyślij ($count)", "Senden ($count)", "Enviar ($count)", "Enviar ($count)")) { _, _ ->
                Toast.makeText(this, I18n.tr(
                    "Передаю історію в Health Connect…",
                    "Syncing history to Health Connect…",
                    "Wysyłanie historii do Health Connect…",
                    "Sende Verlauf an Health Connect…",
                    "Enviando historial a Health Connect…",
                    "Enviando histórico ao Health Connect…"
                ), Toast.LENGTH_SHORT).show()
                HealthConnectSync.syncAllHistory(this, data) { synced, err ->
                    if (err != null) {
                        Toast.makeText(this, "${I18n.tr("Помилка синхронізації", "Sync error", "Błąd synchronizacji", "Sync-Fehler", "Error de sincronización", "Erro de sincronização")}: $err", Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(this, I18n.tr(
                            "Передано в Health Connect: $synced вправ ✓",
                            "Synced to Health Connect: $synced workouts ✓",
                            "Wysłano do Health Connect: $synced treningów ✓",
                            "An Health Connect gesendet: $synced Einheiten ✓",
                            "Enviado a Health Connect: $synced sesiones ✓",
                            "Enviado ao Health Connect: $synced treinos ✓"
                        ), Toast.LENGTH_LONG).show()
                    }
                    if (isSettingsOpen) settingsController.render()
                }
            }
            .setNegativeButton(I18n.tr("Тільки нові", "Only new", "Tylko nowe", "Nur neue", "Solo nuevos", "Apenas novos"), null)
            .create()
        dialog.setOnShowListener { ThemeManager.styleDialog(dialog, c) }
        dialog.show()
    }

    private fun launchCreateJsonDocument(jsonContent: String) {
        pendingExportJson = jsonContent
        val fileName = "ai-coach-plan-${LocalDate.now()}.json"
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, fileName)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_CREATE_JSON_FILE)
        } catch (_: Exception) {
            Toast.makeText(this, I18n.tr(
                "Не вдалося відкрити вибір файлу", "Could not open file picker", "Nie udało się otworzyć wyboru pliku", "Dateiauswahl konnte nicht geöffnet werden", "No se pudo abrir el selector de archivos", "Não foi possível abrir o seletor de arquivos"
            ), Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchOpenJsonDocument(callback: (String) -> Unit) {
        pendingImportCallback = callback
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain"))
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_OPEN_JSON_FILE)
        } catch (_: Exception) {
            Toast.makeText(this, I18n.tr(
                "Не вдалося відкрити вибір файлу", "Could not open file picker", "Nie udało się otworzyć wyboru pliku", "Dateiauswahl konnte nicht geöffnet werden", "No se pudo abrir el selector de archivos", "Não foi possível abrir o seletor de arquivos"
            ), Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchPickBackupFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_PICK_BACKUP_FOLDER)
        } catch (_: Exception) {
            Toast.makeText(this, I18n.tr(
                "Не вдалося відкрити вибір папки", "Could not open folder picker", "Nie udało się otworzyć wyboru folderu", "Ordnerauswahl konnte nicht geöffnet werden", "No se pudo abrir el selector de carpetas", "Não foi possível abrir o seletor de pastas"
            ), Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Using native Activity API without AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        val uri = data.data!!

        when (requestCode) {
            REQ_CREATE_JSON_FILE -> {
                val json = pendingExportJson ?: return
                pendingExportJson = null
                try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                    Toast.makeText(this, I18n.tr(
                        "JSON збережено у файл", "JSON saved to file", "JSON zapisany do pliku", "JSON in Datei gespeichert", "JSON guardado en archivo", "JSON salvo em arquivo"
                    ), Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "${I18n.tr("Помилка збереження", "Save error", "Błąd zapisu", "Speicherfehler", "Error al guardar", "Erro ao salvar")}: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            REQ_OPEN_JSON_FILE -> {
                val cb = pendingImportCallback
                pendingImportCallback = null
                try {
                    val content = contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(Charsets.UTF_8).readText()
                    } ?: ""
                    cb?.invoke(content)
                } catch (e: Exception) {
                    Toast.makeText(this, "${I18n.tr("Помилка читання файлу", "File read error", "Błąd odczytu pliku", "Lesefehler", "Error al leer el archivo", "Erro ao ler arquivo")}: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            REQ_PICK_BACKUP_FOLDER -> {
                try {
                    val takeFlags = (data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
                    val finalFlags = if (takeFlags != 0) takeFlags else (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    contentResolver.takePersistableUriPermission(uri, finalFlags)
                    AutoBackupManager.setBackupFolder(this, uri)
                    val json = repository.exportJson(includeHistory = true)
                    AutoBackupManager.backupNow(this, json) { _, msg ->
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        if (isSettingsOpen) settingsController.render()
                    }
                    if (isSettingsOpen) settingsController.render()
                } catch (e: Exception) {
                    Toast.makeText(this, "${I18n.tr("Не вдалося надати доступ до папки", "Could not grant folder access", "Brak dostępu do folderu", "Ordnerzugriff fehlgeschlagen", "No se pudo dar acceso a la carpeta", "Sem acesso à pasta")}: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_OPEN_EXERCISE_ID = "extra_open_exercise_id"
        const val TAB_TODAY = 0
        const val TAB_CALENDAR = 1
        const val TAB_AI = 2
        const val TAB_CHARTS = 3
        const val TAB_EXERCISES = 4

        private const val STATE_CURRENT_TAB = "state_current_tab"
        private const val STATE_SETTINGS_OPEN = "state_settings_open"
        private const val REQ_POST_NOTIFICATIONS = 2001
        private const val REQ_CREATE_JSON_FILE = 2002
        private const val REQ_OPEN_JSON_FILE = 2003
        private const val REQ_HEALTH_CONNECT = 2004
        private const val REQ_PICK_BACKUP_FOLDER = 2005
    }
}
