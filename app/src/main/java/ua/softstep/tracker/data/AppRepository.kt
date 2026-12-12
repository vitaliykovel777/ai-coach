package ua.softstep.tracker.data

import android.content.Context
import ua.softstep.tracker.health.HealthConnectSync
import ua.softstep.tracker.model.*
import ua.softstep.tracker.ui.I18n
import ua.softstep.tracker.ui.LocaleManager
import java.io.File
import java.time.LocalDate

data class TodayExerciseItem(
    val exercise: Exercise,
    val entry: DailyExerciseEntry,
    val isOptional: Boolean,
    val isRescheduled: Boolean = false
)

data class TodaySummary(
    val date: LocalDate,
    val globalEasyDay: Boolean,
    val isDeloadActive: Boolean = false,
    val deloadUntilDate: String? = null,
    val deloadPercent: Int = 25,
    val suggestDeload: Boolean = false,
    val isSkippedToday: Boolean = false,
    val skipReason: String = "",
    val isPausedToday: Boolean = false,
    val pauseUntilDate: String? = null,
    val pauseReason: String = "",
    val requiredItems: List<TodayExerciseItem>,
    val optionalItems: List<TodayExerciseItem>,
    val completedRequiredCount: Int,
    val totalRequiredCount: Int,
    val completedOptionalCount: Int
)

data class ActionFeedback(
    val message: String? = null
)

data class ExerciseHistoryPoint(
    val date: LocalDate,
    val completedSets: Int,
    val plannedSets: Int,
    val targetPerSet: Int,
    val totalVolume: Int,
    val isEasyDay: Boolean,
    val isCalibration: Boolean,
    val weightKg: Double? = null,
    val userNote: String = "",
    val isDeload: Boolean = false,
    val effortRating: String? = null
)

data class ExerciseRecords(
    val bestTarget: Int,
    val bestTargetDate: LocalDate?,
    val bestVolume: Int,
    val bestVolumeDate: LocalDate?,
    val maxWeightKg: Double?,
    val maxWeightDate: LocalDate?
)

data class MonthlyStatsSummary(
    val monthLabel: String,
    val activeDays: Int,
    val completedExercises: Int,
    val totalSets: Int,
    val easyOrDeloadDays: Int
)

class AppRepository private constructor(private val appContext: Context) {

    private val storageFile: File
        get() = File(appContext.filesDir, FILE_NAME)

    private var cachedData: AppData? = null
    private val lock = Any()

    fun loadData(): AppData = synchronized(lock) {
        cachedData?.let { return it }
        val file = storageFile
        val loaded = if (file.exists()) {
            try {
                val text = file.readText(Charsets.UTF_8)
                val decoded = JsonCodec.decodeFullState(text) ?: createDefaultData()
                migrateNotesIfNeeded(decoded)
            } catch (_: Exception) {
                createDefaultData()
            }
        } else {
            val fresh = createDefaultData()
            saveLocked(fresh)
            fresh
        }
        cachedData = loaded
        loaded
    }

    fun reloadFromDisk(): AppData = synchronized(lock) {
        cachedData = null
        loadData()
    }

    private fun createDefaultData(): AppData = AppData(
        schemaVersion = 2,
        exercises = emptyList(),
        history = emptyMap()
    )

    private fun migrateNotesIfNeeded(data: AppData): AppData {
        val defaultNotesById = DefaultPlan.createExercises().associate { it.id to it.note }
        var changed = false
        val updated = data.exercises.map { ex ->
            val oldLegacy = DefaultPlan.legacyNotesV1[ex.id]
            val newNote = defaultNotesById[ex.id]
            if (oldLegacy != null && newNote != null && ex.note == oldLegacy) {
                changed = true
                ex.copy(note = newNote)
            } else {
                ex
            }
        }
        return if (changed || data.schemaVersion < 2) {
            val migrated = data.copy(schemaVersion = 2, exercises = updated)
            saveLocked(migrated)
            migrated
        } else {
            data
        }
    }

    private fun saveLocked(data: AppData) {
        val json = JsonCodec.encodeFullState(data)
        val tmp = File(appContext.filesDir, "$FILE_NAME.tmp")
        tmp.writeText(json, Charsets.UTF_8)
        if (!tmp.renameTo(storageFile)) {
            storageFile.writeText(json, Charsets.UTF_8)
            tmp.delete()
        }
        cachedData = data
        AutoBackupManager.triggerAutoBackupAsync(appContext, json)
    }

    fun getExercises(): List<Exercise> = loadData().exercises

    fun getExerciseById(id: String): Exercise? = loadData().exercises.find { it.id == id }

    fun getTodaySummary(date: LocalDate = LocalDate.now()): TodaySummary = synchronized(lock) {
        val data = loadData()
        val dateKey = date.toString()
        val dow = date.dayOfWeek.value
        val record = data.history[dateKey]
        val globalEasy = record?.globalEasyDay ?: false
        val postponed = record?.postponedIds ?: emptySet()
        val rescheduled = record?.rescheduledIds ?: emptySet()
        val deloadActive = data.isDeloadActiveOn(date)
        val deloadPct = data.deloadPercent.coerceIn(10, 50)

        val required = mutableListOf<TodayExerciseItem>()
        val optional = mutableListOf<TodayExerciseItem>()

        for (ex in data.exercises) {
            if (!ex.enabled) continue
            val isRescheduled = rescheduled.contains(ex.id)
            if (postponed.contains(ex.id) && !isRescheduled) continue

            val isReq = ex.isRequiredOn(dow) || isRescheduled
            val isOpt = !isReq && ex.isOptionalOn(dow)
            if (!isReq && !isOpt) continue

            val existing = record?.entries?.get(ex.id)
            val entry = if (existing != null) {
                existing
            } else {
                val baseTarget = ex.currentTarget
                val applyDeload = deloadActive && !ex.needsCalibration
                val effTarget = when {
                    globalEasy -> ex.easyTarget(baseTarget)
                    applyDeload -> computeReducedTarget(baseTarget, deloadPct)
                    else -> baseTarget
                }
                DailyExerciseEntry(
                    exerciseId = ex.id,
                    exerciseName = ex.name,
                    type = ex.type,
                    plannedSets = ex.sets,
                    completedSets = 0,
                    normalTarget = baseTarget,
                    effectiveTarget = effTarget,
                    isEasyDay = globalEasy,
                    isOptional = isOpt,
                    pyramidEnabled = ex.pyramidEnabled,
                    pyramidDropPercent = ex.pyramidDropPercent,
                    weightKg = ex.weightKg,
                    isDeload = applyDeload && !globalEasy,
                    progressionApplied = false
                )
            }

            val item = TodayExerciseItem(
                exercise = ex,
                entry = entry,
                isOptional = isOpt,
                isRescheduled = isRescheduled
            )
            if (isReq) required.add(item) else optional.add(item)
        }

        val completedReq = required.count { it.entry.isCompleted }
        val completedOpt = optional.count { it.entry.isCompleted }
        val isPaused = data.isPausedOn(date)
        val isSkipped = record?.isSkippedDay == true

        TodaySummary(
            date = date,
            globalEasyDay = globalEasy,
            isDeloadActive = deloadActive,
            deloadUntilDate = if (deloadActive) data.deloadUntilDate else null,
            deloadPercent = deloadPct,
            suggestDeload = !deloadActive && !isPaused && !isSkipped && shouldSuggestDeloadLocked(data, date),
            isSkippedToday = isSkipped,
            skipReason = record?.skipReason.orEmpty(),
            isPausedToday = isPaused,
            pauseUntilDate = if (isPaused) data.pauseUntilDate else null,
            pauseReason = if (isPaused) data.pauseReason else "",
            requiredItems = required,
            optionalItems = optional,
            completedRequiredCount = completedReq,
            totalRequiredCount = required.size,
            completedOptionalCount = completedOpt
        )
    }

    fun skipDay(reason: String = "", date: LocalDate = LocalDate.now()): ActionFeedback = synchronized(lock) {
        val data = loadData()
        val dateKey = date.toString()
        val currentRec = data.history[dateKey] ?: DayRecord(date = dateKey)
        val trimmed = reason.trim()
        val updatedHistory = data.history.toMutableMap()
        updatedHistory[dateKey] = currentRec.copy(
            isSkippedDay = true,
            skipReason = trimmed
        )
        saveLocked(data.copy(history = updatedHistory))
        val msg = if (trimmed.isNotEmpty()) {
            I18n.tr(
                "День пропущено ($trimmed) — без штрафів і без втрати прогресії",
                "Day skipped ($trimmed) — no penalty, progression kept",
                "Dzień pominięty ($trimmed) — bez kar, progresja zachowana",
                "Tag übersprungen ($trimmed) — ohne Verlust der Progression",
                "Día omitido ($trimmed) — sin penalización",
                "Dia pulado ($trimmed) — sem penalidade"
            )
        } else {
            I18n.tr(
                "День пропущено — відпочивайте без штрафів і втрати прогресії",
                "Day skipped — rest well without penalty",
                "Dzień pominięty — odpocznij bez kar",
                "Tag übersprungen — erhole dich ohne Abzüge",
                "Día omitido — descansa sin penalización",
                "Dia pulado — descanse sem penalidade"
            )
        }
        ActionFeedback(msg)
    }

    fun unskipDay(date: LocalDate = LocalDate.now()): ActionFeedback = synchronized(lock) {
        val data = loadData()
        val dateKey = date.toString()
        val currentRec = data.history[dateKey] ?: return ActionFeedback()
        val updatedRec = currentRec.copy(isSkippedDay = false, skipReason = "")
        val updatedHistory = data.history.toMutableMap()
        if (updatedRec.entries.isEmpty() && !updatedRec.globalEasyDay &&
            updatedRec.postponedIds.isEmpty() && updatedRec.rescheduledIds.isEmpty()
        ) {
            updatedHistory.remove(dateKey)
        } else {
            updatedHistory[dateKey] = updatedRec
        }
        saveLocked(data.copy(history = updatedHistory))
        ActionFeedback(
            I18n.tr(
                "День відновлено — можна тренуватися",
                "Day restored — ready to train",
                "Dzień przywrócony — gotowe do treningu",
                "Tag wiederhergestellt — bereit fürs Training",
                "Día restaurado — listo para entrenar",
                "Dia restaurado — pronto para treinar"
            )
        )
    }

    fun startPause(
        days: Int,
        reason: String = "",
        fromDate: LocalDate = LocalDate.now()
    ): ActionFeedback = synchronized(lock) {
        val safeDays = days.coerceIn(1, 60)
        val untilDate = fromDate.plusDays((safeDays - 1).toLong())
        val trimmed = reason.trim()
        val data = loadData()
        // Archive any previously elapsed active pause days into history before replacing
        val archivedHistory = archiveElapsedPauseDaysLocked(data, fromDate)
        saveLocked(
            data.copy(
                history = archivedHistory,
                pauseStartDate = fromDate.toString(),
                pauseUntilDate = untilDate.toString(),
                pauseReason = trimmed
            )
        )
        val reasonPart = if (trimmed.isNotEmpty()) " ($trimmed)" else ""
        val untilStr = DayNamesUa.formatDateFull(untilDate)
        ActionFeedback(
            I18n.tr(
                "Пауза на $safeDays дн.$reasonPart активна до $untilStr",
                "Pause for $safeDays d.$reasonPart active until $untilStr",
                "Przerwa na $safeDays dni$reasonPart aktywna do $untilStr",
                "Pause für $safeDays Tage$reasonPart aktiv bis $untilStr",
                "Pausa de $safeDays días$reasonPart activa hasta $untilStr",
                "Pausa de $safeDays dias$reasonPart ativa até $untilStr"
            )
        )
    }

    fun stopPause(today: LocalDate = LocalDate.now()): ActionFeedback = synchronized(lock) {
        val data = loadData()
        val archivedHistory = archiveElapsedPauseDaysLocked(data, today)
        saveLocked(
            data.copy(
                history = archivedHistory,
                pauseStartDate = null,
                pauseUntilDate = null,
                pauseReason = ""
            )
        )
        ActionFeedback(
            I18n.tr(
                "Паузу завершено — з поверненням до м’яких тренувань!",
                "Pause ended — welcome back to gentle training!",
                "Przerwa zakończona — witamy z powrotem!",
                "Pause beendet — willkommen zurück beim Training!",
                "Pausa terminada — ¡bienvenido de vuelta!",
                "Pausa encerrada — bem-vindo de volta!"
            )
        )
    }

    private fun archiveElapsedPauseDaysLocked(data: AppData, beforeDate: LocalDate): Map<String, DayRecord> {
        val startRaw = data.pauseStartDate ?: return data.history
        val untilRaw = data.pauseUntilDate ?: return data.history
        val start = try { LocalDate.parse(startRaw) } catch (_: Exception) { return data.history }
        val until = try { LocalDate.parse(untilRaw) } catch (_: Exception) { return data.history }
        val lastToArchive = minOf(until, beforeDate.minusDays(1))
        if (lastToArchive.isBefore(start)) return data.history

        val updated = data.history.toMutableMap()
        var d = start
        while (!d.isAfter(lastToArchive)) {
            val k = d.toString()
            val rec = updated[k] ?: DayRecord(date = k)
            if (!rec.isSkippedDay) {
                updated[k] = rec.copy(isSkippedDay = true, skipReason = data.pauseReason)
            }
            d = d.plusDays(1)
        }
        return updated
    }

    fun isNotificationsMutedOn(date: LocalDate = LocalDate.now()): Boolean {
        val data = loadData()
        if (data.isPausedOn(date)) return true
        return data.history[date.toString()]?.isSkippedDay == true
    }

    fun getDayPauseReason(date: LocalDate): String? {
        val data = loadData()
        val rec = data.history[date.toString()]
        if (rec?.isSkippedDay == true) {
            return rec.skipReason.ifBlank { "Пропущений день" }
        }
        if (data.isPausedOn(date)) {
            return data.pauseReason.ifBlank { "Запланована пауза" }
        }
        return null
    }

    private fun computeReducedTarget(baseTarget: Int, percent: Int): Int {
        val factor = (100 - percent.coerceIn(5, 70)) / 100.0
        return maxOf(1, minOf(baseTarget, kotlin.math.round(baseTarget * factor).toInt()))
    }

    private fun shouldSuggestDeloadLocked(data: AppData, today: LocalDate): Boolean {
        if (data.exercises.isEmpty()) return false
        val prefs = appContext.getSharedPreferences(PREFS_META, Context.MODE_PRIVATE)
        val dismissedStr = prefs.getString(KEY_DELOAD_DISMISSED_DATE, null)
        if (!dismissedStr.isNullOrBlank()) {
            try {
                if (LocalDate.parse(dismissedStr).plusDays(7).isAfter(today)) return false
            } catch (_: Exception) {
                // ignore
            }
        }
        // Check fatigue signals: >= 3 HARD/easy-rollback entries in last 7 days, OR >= 15 active days in last 35 without deload
        var hardCount7d = 0
        var activeDays35d = 0
        var hadDeload35d = false
        for ((dateKey, rec) in data.history) {
            val d = try { LocalDate.parse(dateKey) } catch (_: Exception) { continue }
            if (d.isAfter(today)) continue
            val daysAgo = java.time.temporal.ChronoUnit.DAYS.between(d, today)
            if (daysAgo in 0..35) {
                if (rec.entries.values.any { it.completedSets > 0 }) activeDays35d++
                if (rec.entries.values.any { it.isDeload }) hadDeload35d = true
            }
            if (daysAgo in 0..7) {
                hardCount7d += rec.entries.values.count { it.effortRating == "HARD" || (it.isEasyDay && !rec.globalEasyDay) }
            }
        }
        return hardCount7d >= 3 || (activeDays35d >= 15 && !hadDeload35d)
    }

    fun dismissDeloadSuggestion(today: LocalDate = LocalDate.now()) {
        appContext.getSharedPreferences(PREFS_META, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DELOAD_DISMISSED_DATE, today.toString())
            .apply()
    }

    fun startDeloadWeek(
        days: Int = 7,
        reductionPercent: Int = 25,
        fromDate: LocalDate = LocalDate.now()
    ): ActionFeedback = synchronized(lock) {
        val data = loadData()
        val untilDate = fromDate.plusDays((days - 1).coerceAtLeast(1).toLong())
        val pct = reductionPercent.coerceIn(10, 50)
        val dateKey = fromDate.toString()
        val updatedHistory = data.history.toMutableMap()
        val todayRec = updatedHistory[dateKey]
        if (todayRec != null) {
            val newEntries = todayRec.entries.toMutableMap()
            for ((exId, entry) in todayRec.entries) {
                if (entry.completedSets == 0 && !entry.isCalibration && !entry.isEasyDay) {
                    newEntries[exId] = entry.copy(
                        effectiveTarget = computeReducedTarget(entry.normalTarget, pct),
                        isDeload = true
                    )
                }
            }
            updatedHistory[dateKey] = todayRec.copy(entries = newEntries)
        }
        saveLocked(
            data.copy(
                history = updatedHistory,
                deloadUntilDate = untilDate.toString(),
                deloadPercent = pct
            )
        )
        val untilStr = DayNamesUa.formatDateFull(untilDate)
        ActionFeedback(
            I18n.tr(
                "Тиждень відновлення (Deload −$pct%) активний до $untilStr",
                "Deload recovery week (−$pct%) active until $untilStr",
                "Tydzień regeneracji (Deload −$pct%) aktywny do $untilStr",
                "Deload-Woche (−$pct%) aktiv bis $untilStr",
                "Semana de descarga (Deload −$pct%) activa hasta $untilStr",
                "Semana de recuperação (Deload −$pct%) ativa até $untilStr"
            )
        )
    }

    fun stopDeloadWeek(today: LocalDate = LocalDate.now()): ActionFeedback = synchronized(lock) {
        val data = loadData()
        val dateKey = today.toString()
        val updatedHistory = data.history.toMutableMap()
        val todayRec = updatedHistory[dateKey]
        if (todayRec != null) {
            val newEntries = todayRec.entries.toMutableMap()
            for ((exId, entry) in todayRec.entries) {
                if (entry.completedSets == 0 && entry.isDeload && !entry.isEasyDay) {
                    newEntries[exId] = entry.copy(
                        effectiveTarget = entry.normalTarget,
                        isDeload = false
                    )
                }
            }
            updatedHistory[dateKey] = todayRec.copy(entries = newEntries)
        }
        saveLocked(data.copy(history = updatedHistory, deloadUntilDate = null))
        ActionFeedback(
            I18n.tr(
                "Тиждень відновлення завершено — повернуто звичайні норми",
                "Deload week ended — normal targets restored",
                "Tydzień Deload zakończony — przywrócono normalne cele",
                "Deload-Woche beendet — normale Ziele wiederhergestellt",
                "Semana Deload terminada — metas normales restauradas",
                "Semana Deload encerrada — metas normais restauradas"
            )
        )
    }

    fun postponeExerciseToTomorrow(
        exerciseId: String,
        date: LocalDate = LocalDate.now()
    ): ActionFeedback = synchronized(lock) {
        val data = loadData()
        val ex = data.exercises.find { it.id == exerciseId } ?: return ActionFeedback()
        val dateKey = date.toString()
        val tomorrowKey = date.plusDays(1).toString()

        val todayRec = data.history[dateKey] ?: DayRecord(date = dateKey)
        val existingToday = todayRec.entries[exerciseId]
        if (existingToday?.isCompleted == true) {
            return ActionFeedback(
                I18n.tr(
                    "«${ex.name}» вже виконано сьогодні",
                    "“${ex.name}” is already completed today",
                    "„${ex.name}” zostało już dziś wykonane",
                    "„${ex.name}“ wurde heute bereits abgeschlossen",
                    "«${ex.name}» ya está completado hoy",
                    "«${ex.name}» já foi concluído hoje"
                )
            )
        }

        val updatedTodayEntries = todayRec.entries.toMutableMap().apply { remove(exerciseId) }
        val updatedToday = todayRec.copy(
            entries = updatedTodayEntries,
            postponedIds = todayRec.postponedIds + exerciseId,
            rescheduledIds = todayRec.rescheduledIds - exerciseId
        )

        val tomorrowRec = data.history[tomorrowKey] ?: DayRecord(date = tomorrowKey)
        val updatedTomorrow = tomorrowRec.copy(
            postponedIds = tomorrowRec.postponedIds - exerciseId,
            rescheduledIds = tomorrowRec.rescheduledIds + exerciseId
        )

        val updatedHistory = data.history.toMutableMap()
        updatedHistory[dateKey] = updatedToday
        updatedHistory[tomorrowKey] = updatedTomorrow

        saveLocked(data.copy(history = updatedHistory))
        ActionFeedback(
            I18n.tr(
                "«${ex.name}» перенесено на завтра без пропуску ✓",
                "“${ex.name}” moved to tomorrow without penalty ✓",
                "„${ex.name}” przeniesiono na jutro bez pominięcia ✓",
                "„${ex.name}“ auf morgen verschoben ✓",
                "«${ex.name}» movido a mañana sin penalización ✓",
                "«${ex.name}» movido para amanhã sem penalidade ✓"
            )
        )
    }

    fun setExerciseSessionNote(
        exerciseId: String,
        note: String,
        date: LocalDate = LocalDate.now()
    ): Unit = synchronized(lock) {
        val data = loadData()
        val ex = data.exercises.find { it.id == exerciseId } ?: return
        val dateKey = date.toString()
        val dow = date.dayOfWeek.value
        val record = data.history[dateKey] ?: DayRecord(date = dateKey)
        val existing = record.entries[exerciseId]
        val trimmed = note.trim()
        if (existing == null && trimmed.isEmpty()) return

        val deloadActive = data.isDeloadActiveOn(date) && !ex.needsCalibration
        val baseEntry = existing ?: DailyExerciseEntry(
            exerciseId = ex.id,
            exerciseName = ex.name,
            type = ex.type,
            plannedSets = ex.sets,
            completedSets = 0,
            normalTarget = ex.currentTarget,
            effectiveTarget = when {
                record.globalEasyDay -> ex.easyTarget(ex.currentTarget)
                deloadActive -> computeReducedTarget(ex.currentTarget, data.deloadPercent)
                else -> ex.currentTarget
            },
            isEasyDay = record.globalEasyDay,
            isOptional = ex.isOptionalOn(dow) && !record.rescheduledIds.contains(ex.id),
            pyramidEnabled = ex.pyramidEnabled,
            pyramidDropPercent = ex.pyramidDropPercent,
            weightKg = ex.weightKg,
            isDeload = deloadActive && !record.globalEasyDay
        )

        val updatedEntry = baseEntry.copy(userNote = trimmed)
        val updatedEntries = record.entries.toMutableMap()
        if (updatedEntry.completedSets == 0 && !updatedEntry.isEasyDay && !record.globalEasyDay && updatedEntry.userNote.isEmpty()) {
            updatedEntries.remove(exerciseId)
        } else {
            updatedEntries[exerciseId] = updatedEntry
        }

        val updatedHistory = data.history.toMutableMap()
        if (updatedEntries.isEmpty() && !record.globalEasyDay && record.postponedIds.isEmpty() && record.rescheduledIds.isEmpty()) {
            updatedHistory.remove(dateKey)
        } else {
            updatedHistory[dateKey] = record.copy(entries = updatedEntries)
        }
        saveLocked(data.copy(history = updatedHistory))
    }

    fun updateExerciseWeight(
        exerciseId: String,
        newWeightKg: Double?,
        date: LocalDate = LocalDate.now()
    ): Unit = synchronized(lock) {
        val data = loadData()
        val exIdx = data.exercises.indexOfFirst { it.id == exerciseId }
        if (exIdx < 0) return
        val cleanWeight = newWeightKg?.takeIf { it > 0.0 && it <= 500.0 }
        val updatedEx = data.exercises[exIdx].copy(weightKg = cleanWeight)
        val updatedExercises = data.exercises.toMutableList()
        updatedExercises[exIdx] = updatedEx

        val dateKey = date.toString()
        val updatedHistory = data.history.toMutableMap()
        val rec = updatedHistory[dateKey]
        if (rec != null) {
            val entry = rec.entries[exerciseId]
            if (entry != null) {
                val newEntries = rec.entries.toMutableMap()
                newEntries[exerciseId] = entry.copy(weightKg = cleanWeight)
                updatedHistory[dateKey] = rec.copy(entries = newEntries)
            }
        }
        saveLocked(data.copy(exercises = updatedExercises, history = updatedHistory))
    }

    /**
     * Updates the number of completed sets for an exercise on a given date (typically today).
     * Handles soft progression cleanly without double-counting and safely reverts if unchecked same day.
     */
    fun setCompletedSets(
        exerciseId: String,
        newCompletedSets: Int,
        date: LocalDate = LocalDate.now()
    ): ActionFeedback = synchronized(lock) {
        val data = loadData()
        val exIndex = data.exercises.indexOfFirst { it.id == exerciseId }
        if (exIndex < 0) return ActionFeedback()

        var ex = data.exercises[exIndex]
        val dateKey = date.toString()
        val dow = date.dayOfWeek.value
        val isOpt = ex.isOptionalOn(dow)

        val currentRecord = data.history[dateKey] ?: DayRecord(date = dateKey)
        val existingEntry = currentRecord.entries[exerciseId]

        val baseTarget = existingEntry?.normalTarget ?: ex.currentTarget
        val isEasy = existingEntry?.isEasyDay ?: currentRecord.globalEasyDay
        val deloadActive = data.isDeloadActiveOn(date) && !ex.needsCalibration
        val isDeload = existingEntry?.isDeload ?: (deloadActive && !isEasy)
        val effTarget = existingEntry?.effectiveTarget ?: when {
            isEasy -> ex.easyTarget(baseTarget)
            isDeload -> computeReducedTarget(baseTarget, data.deloadPercent)
            else -> baseTarget
        }
        val plannedSets = existingEntry?.plannedSets ?: ex.sets
        val clampedSets = newCompletedSets.coerceIn(0, plannedSets)

        var entry = (existingEntry ?: DailyExerciseEntry(
            exerciseId = ex.id,
            exerciseName = ex.name,
            type = ex.type,
            plannedSets = plannedSets,
            completedSets = 0,
            normalTarget = baseTarget,
            effectiveTarget = effTarget,
            isEasyDay = isEasy,
            isOptional = isOpt && !currentRecord.rescheduledIds.contains(ex.id),
            pyramidEnabled = ex.pyramidEnabled,
            pyramidDropPercent = ex.pyramidDropPercent,
            weightKg = ex.weightKg,
            isDeload = isDeload
        )).copy(completedSets = clampedSets)

        var feedbackMessage: String? = null

        val nowComplete = entry.isCompleted
        if (nowComplete && !entry.progressionApplied) {
            if (entry.isDeload) {
                entry = entry.copy(progressionApplied = false)
                feedbackMessage = I18n.tr(
                    "«${ex.name}» виконано в тижні відновлення (Deload)",
                    "“${ex.name}” completed in Deload week",
                    "„${ex.name}” wykonane w tygodniu Deload",
                    "„${ex.name}“ in der Deload-Woche abgeschlossen",
                    "«${ex.name}» completado en semana Deload",
                    "«${ex.name}» concluído na semana Deload"
                )
            } else if (!entry.isEasyDay) {
                val prevTarget = ex.currentTarget
                val prevStreak = ex.consecutiveSuccesses
                val nextStreak = prevStreak + 1
                if (nextStreak >= ex.successStreakToProgress) {
                    val upgradedTarget = ex.currentTarget + ex.progressionStep
                    ex = ex.copy(
                        currentTarget = upgradedTarget,
                        consecutiveSuccesses = 0
                    )
                    entry = entry.copy(
                        progressionApplied = true,
                        preCompletionTarget = prevTarget,
                        preCompletionStreak = prevStreak,
                        upgradedToTarget = upgradedTarget
                    )
                    feedbackMessage = I18n.tr(
                        "Прогресія «${ex.name}»: наступна норма ${ex.formatValue(upgradedTarget)} (+${ex.progressionStep})",
                        "Progression “${ex.name}”: next target ${ex.formatValue(upgradedTarget)} (+${ex.progressionStep})",
                        "Progresja „${ex.name}”: następny cel ${ex.formatValue(upgradedTarget)} (+${ex.progressionStep})",
                        "Steigerung „${ex.name}“: nächstes Ziel ${ex.formatValue(upgradedTarget)} (+${ex.progressionStep})",
                        "Progresión «${ex.name}»: próxima meta ${ex.formatValue(upgradedTarget)} (+${ex.progressionStep})",
                        "Progressão «${ex.name}»: próxima meta ${ex.formatValue(upgradedTarget)} (+${ex.progressionStep})"
                    )
                } else {
                    ex = ex.copy(consecutiveSuccesses = nextStreak)
                    entry = entry.copy(
                        progressionApplied = true,
                        preCompletionTarget = prevTarget,
                        preCompletionStreak = prevStreak,
                        upgradedToTarget = null
                    )
                    feedbackMessage = I18n.tr(
                        "«${ex.name}» виконано ($nextStreak/${ex.successStreakToProgress} до збільшення)",
                        "“${ex.name}” done ($nextStreak/${ex.successStreakToProgress} toward step up)",
                        "„${ex.name}” wykonane ($nextStreak/${ex.successStreakToProgress} do zwiększenia)",
                        "„${ex.name}“ erledigt ($nextStreak/${ex.successStreakToProgress} bis Steigerung)",
                        "«${ex.name}» completado ($nextStreak/${ex.successStreakToProgress} para subir)",
                        "«${ex.name}» concluído ($nextStreak/${ex.successStreakToProgress} para subir)"
                    )
                }
            } else {
                ex = ex.copy(consecutiveSuccesses = 0)
                entry = entry.copy(progressionApplied = false)
                feedbackMessage = I18n.tr(
                    "«${ex.name}» виконано в м’якому режимі без штрафів",
                    "“${ex.name}” completed in easy mode without penalty",
                    "„${ex.name}” wykonane w trybie lekkim bez kar",
                    "„${ex.name}“ im leichten Modus erledigt",
                    "«${ex.name}» completado en modo suave sin penalización",
                    "«${ex.name}» concluído em modo leve sem penalidade"
                )
            }
        } else if (!nowComplete && entry.progressionApplied) {
            // User unchecked sets on the same day -> cleanly revert progression state
            val restoredTarget = entry.preCompletionTarget ?: ex.currentTarget
            val restoredStreak = entry.preCompletionStreak ?: ex.consecutiveSuccesses
            ex = ex.copy(
                currentTarget = restoredTarget,
                consecutiveSuccesses = restoredStreak
            )
            entry = entry.copy(
                progressionApplied = false,
                preCompletionTarget = null,
                preCompletionStreak = null,
                upgradedToTarget = null
            )
        }

        val updatedExercises = data.exercises.toMutableList()
        updatedExercises[exIndex] = ex

        val updatedEntries = currentRecord.entries.toMutableMap()
        if (entry.completedSets == 0 && !entry.isEasyDay && !currentRecord.globalEasyDay && entry.userNote.isBlank()) {
            updatedEntries.remove(exerciseId)
        } else {
            updatedEntries[exerciseId] = entry
        }

        val updatedHistory = data.history.toMutableMap()
        if (updatedEntries.isEmpty() && !currentRecord.globalEasyDay && currentRecord.postponedIds.isEmpty() && currentRecord.rescheduledIds.isEmpty()) {
            updatedHistory.remove(dateKey)
        } else {
            updatedHistory[dateKey] = currentRecord.copy(entries = updatedEntries)
        }

        saveLocked(data.copy(exercises = updatedExercises, history = updatedHistory))
        if (entry.isCompleted) {
            HealthConnectSync.syncCompletedExercise(appContext, ex, entry, date)
        } else if (existingEntry?.isCompleted == true) {
            HealthConnectSync.deleteSyncedExercise(appContext, ex.id, date)
        }
        ActionFeedback(feedbackMessage)
    }

    /**
     * Records the first-execution comfortable maximum test for an exercise.
     * Counts as today's completed workout and calculates the working target for the next session.
     */
    fun recordCalibrationMax(
        exerciseId: String,
        measuredMax: Int,
        date: LocalDate = LocalDate.now()
    ): ActionFeedback = synchronized(lock) {
        val safeMax = measuredMax.coerceAtLeast(1)
        val data = loadData()
        val exIndex = data.exercises.indexOfFirst { it.id == exerciseId }
        if (exIndex < 0) return ActionFeedback()

        val oldEx = data.exercises[exIndex]
        val nextTarget = Exercise.calculateStartTarget(safeMax, oldEx.startPercent, null)
        val newEx = oldEx.copy(
            comfortableMax = safeMax,
            directStartValue = null,
            currentTarget = nextTarget,
            consecutiveSuccesses = 0,
            needsCalibration = false
        )

        val dateKey = date.toString()
        val dow = date.dayOfWeek.value
        val isOpt = oldEx.isOptionalOn(dow)
        val currentRecord = data.history[dateKey] ?: DayRecord(date = dateKey)

        val calEntry = DailyExerciseEntry(
            exerciseId = newEx.id,
            exerciseName = newEx.name,
            type = newEx.type,
            plannedSets = 1,
            completedSets = 1,
            normalTarget = safeMax,
            effectiveTarget = safeMax,
            isEasyDay = false,
            isOptional = isOpt,
            isCalibration = true,
            calibratedMax = safeMax,
            progressionApplied = false,
            preCompletionTarget = oldEx.currentTarget,
            preCompletionStreak = oldEx.consecutiveSuccesses,
            preCalibrationMax = oldEx.comfortableMax,
            upgradedToTarget = nextTarget
        )

        val updatedExercises = data.exercises.toMutableList()
        updatedExercises[exIndex] = newEx

        val updatedEntries = currentRecord.entries.toMutableMap()
        updatedEntries[exerciseId] = calEntry

        val updatedHistory = data.history.toMutableMap()
        updatedHistory[dateKey] = currentRecord.copy(entries = updatedEntries)

        saveLocked(data.copy(exercises = updatedExercises, history = updatedHistory))
        HealthConnectSync.syncCompletedExercise(appContext, newEx, calEntry, date)
        ActionFeedback(
            I18n.tr(
                "Замір «${newEx.name}» (${newEx.formatValue(safeMax)}) зараховано! З наступного разу: ${newEx.formatNorm(nextTarget, newEx.sets)}",
                "Max test «${newEx.name}» (${newEx.formatValue(safeMax)}) saved! Next target: ${newEx.formatNorm(nextTarget, newEx.sets)}",
                "Test maks. «${newEx.name}» (${newEx.formatValue(safeMax)}) zapisany! Następny cel: ${newEx.formatNorm(nextTarget, newEx.sets)}",
                "Max-Test «${newEx.name}» (${newEx.formatValue(safeMax)}) gespeichert! Nächstes Ziel: ${newEx.formatNorm(nextTarget, newEx.sets)}",
                "Test máx. «${newEx.name}» (${newEx.formatValue(safeMax)}) guardado. Próxima meta: ${newEx.formatNorm(nextTarget, newEx.sets)}",
                "Teste máx. «${newEx.name}» (${newEx.formatValue(safeMax)}) salvo! Próxima meta: ${newEx.formatNorm(nextTarget, newEx.sets)}"
            )
        )
    }

    /**
     * Reverts a same-day calibration entry back to awaiting calibration.
     */
    fun undoCalibration(
        exerciseId: String,
        date: LocalDate = LocalDate.now()
    ): ActionFeedback = synchronized(lock) {
        val data = loadData()
        val exIndex = data.exercises.indexOfFirst { it.id == exerciseId }
        val dateKey = date.toString()
        val currentRecord = data.history[dateKey] ?: return ActionFeedback()
        val existing = currentRecord.entries[exerciseId] ?: return ActionFeedback()
        if (!existing.isCalibration) return ActionFeedback()

        val updatedExercises = data.exercises.toMutableList()
        if (exIndex >= 0) {
            val ex = updatedExercises[exIndex]
            updatedExercises[exIndex] = ex.copy(
                comfortableMax = existing.preCalibrationMax ?: ex.comfortableMax,
                currentTarget = existing.preCompletionTarget ?: ex.currentTarget,
                consecutiveSuccesses = existing.preCompletionStreak ?: 0,
                needsCalibration = true
            )
        }

        val updatedEntries = currentRecord.entries.toMutableMap()
        updatedEntries.remove(exerciseId)
        val updatedHistory = data.history.toMutableMap()
        if (updatedEntries.isEmpty() && !currentRecord.globalEasyDay) {
            updatedHistory.remove(dateKey)
        } else {
            updatedHistory[dateKey] = currentRecord.copy(entries = updatedEntries)
        }

        saveLocked(data.copy(exercises = updatedExercises, history = updatedHistory))
        HealthConnectSync.deleteSyncedExercise(appContext, exerciseId, date)
        ActionFeedback(I18n.tr(
            "Замір скасовано — можна записати максимум заново",
            "Max test undone — you can measure again",
            "Test cofnięty — możesz zmierzyć ponownie",
            "Max-Test rückgängig — du kannst neu messen",
            "Test deshecho — puedes medir de nuevo",
            "Teste desfeito — você pode medir novamente"
        ))
    }

    /**
     * Triggers or toggles "Важко / Відкат" for a single exercise today.
     * Resets consecutive success streak to 0, softens today's norm, defers progression without penalty.
     */
    fun triggerHardRollback(
        exerciseId: String,
        date: LocalDate = LocalDate.now()
    ): ActionFeedback = synchronized(lock) {
        val data = loadData()
        val exIndex = data.exercises.indexOfFirst { it.id == exerciseId }
        if (exIndex < 0) return ActionFeedback()

        var ex = data.exercises[exIndex]
        val dateKey = date.toString()
        val dow = date.dayOfWeek.value
        val isOpt = ex.isOptionalOn(dow)

        val currentRecord = data.history[dateKey] ?: DayRecord(date = dateKey)
        val existingEntry = currentRecord.entries[exerciseId]
        if (existingEntry?.isCalibration == true || ex.needsCalibration) {
            return ActionFeedback(I18n.tr(
                "Для заміру максимуму режим відкату не потрібен",
                "Rollback is not needed for a max test",
                "Cofnięcie nie jest potrzebne dla testu maks.",
                "Rücksetzung ist beim Max-Test nicht nötig",
                "No hace falta reducir en el test máximo",
                "Não é preciso reduzir no teste máximo"
            ))
        }

        val baseTarget = existingEntry?.normalTarget ?: ex.currentTarget
        val alreadyEasy = existingEntry?.isEasyDay == true

        val updatedEntry: DailyExerciseEntry
        if (alreadyEasy) {
            // Turn OFF Hard / Rollback and restore normal target
            var restored = existingEntry.copy(
                isEasyDay = false,
                effectiveTarget = baseTarget
            )
            // If exercise was already completed today, apply normal progression cleanly
            if (restored.isCompleted && !restored.progressionApplied) {
                val prevTarget = ex.currentTarget
                val prevStreak = ex.consecutiveSuccesses
                val nextStreak = prevStreak + 1
                if (nextStreak >= ex.successStreakToProgress) {
                    val upgraded = ex.currentTarget + ex.progressionStep
                    ex = ex.copy(currentTarget = upgraded, consecutiveSuccesses = 0)
                    restored = restored.copy(
                        progressionApplied = true,
                        preCompletionTarget = prevTarget,
                        preCompletionStreak = prevStreak,
                        upgradedToTarget = upgraded
                    )
                } else {
                    ex = ex.copy(consecutiveSuccesses = nextStreak)
                    restored = restored.copy(
                        progressionApplied = true,
                        preCompletionTarget = prevTarget,
                        preCompletionStreak = prevStreak,
                        upgradedToTarget = null
                    )
                }
            }
            updatedEntry = restored
        } else {
            // Turn ON Hard / Rollback: revert same-day progression if applied, reset streak without penalty
            if (existingEntry != null && existingEntry.progressionApplied) {
                ex = ex.copy(
                    currentTarget = existingEntry.preCompletionTarget ?: ex.currentTarget,
                    consecutiveSuccesses = 0
                )
            } else {
                ex = ex.copy(consecutiveSuccesses = 0)
            }
            val softTarget = ex.easyTarget(baseTarget)
            updatedEntry = (existingEntry ?: DailyExerciseEntry(
                exerciseId = ex.id,
                exerciseName = ex.name,
                type = ex.type,
                plannedSets = ex.sets,
                completedSets = 0,
                normalTarget = baseTarget,
                effectiveTarget = softTarget,
                isEasyDay = true,
                isOptional = isOpt
            )).copy(
                isEasyDay = true,
                effectiveTarget = softTarget,
                progressionApplied = false,
                preCompletionTarget = null,
                preCompletionStreak = null,
                upgradedToTarget = null
            )
        }

        val updatedExercises = data.exercises.toMutableList()
        updatedExercises[exIndex] = ex

        val updatedEntries = currentRecord.entries.toMutableMap()
        if (!updatedEntry.isEasyDay && updatedEntry.completedSets == 0 && !currentRecord.globalEasyDay) {
            updatedEntries.remove(exerciseId)
        } else {
            updatedEntries[exerciseId] = updatedEntry
        }

        val updatedHistory = data.history.toMutableMap()
        if (updatedEntries.isEmpty() && !currentRecord.globalEasyDay) {
            updatedHistory.remove(dateKey)
        } else {
            updatedHistory[dateKey] = currentRecord.copy(entries = updatedEntries)
        }

        saveLocked(data.copy(exercises = updatedExercises, history = updatedHistory))

        val msg = if (updatedEntry.isEasyDay) {
            I18n.tr(
                "М’який режим для «${ex.name}»: норма сьогодні ${ex.formatValue(updatedEntry.effectiveTarget)}, серія скинута без штрафів",
                "Easy mode for «${ex.name}»: today's target ${ex.formatValue(updatedEntry.effectiveTarget)}, streak reset with no penalties",
                "Tryb lekki dla «${ex.name}»: cel na dziś ${ex.formatValue(updatedEntry.effectiveTarget)}, seria zresetowana bez kar",
                "Leichter Modus für «${ex.name}»: heutiges Ziel ${ex.formatValue(updatedEntry.effectiveTarget)}, Serie ohne Strafen zurückgesetzt",
                "Modo suave para «${ex.name}»: meta hoy ${ex.formatValue(updatedEntry.effectiveTarget)}, racha reiniciada sin penalización",
                "Modo leve para «${ex.name}»: meta hoje ${ex.formatValue(updatedEntry.effectiveTarget)}, sequência reiniciada sem penalidade"
            )
        } else {
            I18n.tr(
                "Повернуто звичайну норму для «${ex.name}»",
                "Restored regular target for «${ex.name}»",
                "Przywrócono zwykły cel dla «${ex.name}»",
                "Normales Ziel für «${ex.name}» wiederhergestellt",
                "Meta normal restaurada para «${ex.name}»",
                "Meta normal restaurada para «${ex.name}»"
            )
        }
        ActionFeedback(msg)
    }

    /**
     * Toggles global "Легкий день" for today.
     * Turning ON softens only incomplete, non-calibration exercises so already-completed workouts stay intact.
     * Turning OFF restores normal targets for all easy-day entries today (including completed ones).
     */
    fun toggleGlobalEasyDay(date: LocalDate = LocalDate.now()): ActionFeedback = synchronized(lock) {
        val data = loadData()
        val dateKey = date.toString()
        val dow = date.dayOfWeek.value
        val currentRecord = data.history[dateKey] ?: DayRecord(date = dateKey)
        val newGlobalEasy = !currentRecord.globalEasyDay

        val updatedExercises = data.exercises.toMutableList()
        val updatedEntries = currentRecord.entries.toMutableMap()
        var softenedCount = 0

        for (i in updatedExercises.indices) {
            var ex = updatedExercises[i]
            if (!ex.isScheduledOn(dow)) continue
            val isOpt = ex.isOptionalOn(dow)
            val existing = updatedEntries[ex.id]

            if (newGlobalEasy) {
                // Never modify already completed workouts or calibration tests
                if (existing?.isCompleted == true || existing?.isCalibration == true || ex.needsCalibration) {
                    continue
                }
                ex = ex.copy(consecutiveSuccesses = 0)
                val baseTarget = existing?.normalTarget ?: ex.currentTarget
                val softTarget = ex.easyTarget(baseTarget)
                updatedEntries[ex.id] = (existing ?: DailyExerciseEntry(
                    exerciseId = ex.id,
                    exerciseName = ex.name,
                    type = ex.type,
                    plannedSets = ex.sets,
                    completedSets = 0,
                    normalTarget = baseTarget,
                    effectiveTarget = softTarget,
                    isEasyDay = true,
                    isOptional = isOpt
                )).copy(
                    isEasyDay = true,
                    effectiveTarget = softTarget,
                    progressionApplied = false,
                    preCompletionTarget = null,
                    preCompletionStreak = null,
                    upgradedToTarget = null
                )
                updatedExercises[i] = ex
                softenedCount++
            } else {
                // Restore normal targets when turning off global easy day
                if (existing == null || existing.isCalibration) continue
                if (existing.completedSets == 0) {
                    updatedEntries.remove(ex.id)
                } else if (existing.isEasyDay) {
                    var restored = existing.copy(
                        isEasyDay = false,
                        effectiveTarget = existing.normalTarget
                    )
                    if (restored.isCompleted && !restored.progressionApplied) {
                        val prevTarget = ex.currentTarget
                        val prevStreak = ex.consecutiveSuccesses
                        val nextStreak = prevStreak + 1
                        if (nextStreak >= ex.successStreakToProgress) {
                            val upgraded = ex.currentTarget + ex.progressionStep
                            ex = ex.copy(currentTarget = upgraded, consecutiveSuccesses = 0)
                            restored = restored.copy(
                                progressionApplied = true,
                                preCompletionTarget = prevTarget,
                                preCompletionStreak = prevStreak,
                                upgradedToTarget = upgraded
                            )
                        } else {
                            ex = ex.copy(consecutiveSuccesses = nextStreak)
                            restored = restored.copy(
                                progressionApplied = true,
                                preCompletionTarget = prevTarget,
                                preCompletionStreak = prevStreak,
                                upgradedToTarget = null
                            )
                        }
                        updatedExercises[i] = ex
                    }
                    updatedEntries[ex.id] = restored
                }
            }
        }

        // If user tried to turn ON easy day when everything is already completed:
        // check if any completed entries were stuck in easy-day state from an earlier toggle and restore them.
        if (newGlobalEasy && softenedCount == 0) {
            var restoredStuck = 0
            for (i in updatedExercises.indices) {
                var ex = updatedExercises[i]
                val existing = updatedEntries[ex.id] ?: continue
                if (existing.isEasyDay && !existing.isCalibration) {
                    var restored = existing.copy(
                        isEasyDay = false,
                        effectiveTarget = existing.normalTarget
                    )
                    if (restored.isCompleted && !restored.progressionApplied) {
                        val prevTarget = ex.currentTarget
                        val prevStreak = ex.consecutiveSuccesses
                        val nextStreak = prevStreak + 1
                        if (nextStreak >= ex.successStreakToProgress) {
                            val upgraded = ex.currentTarget + ex.progressionStep
                            ex = ex.copy(currentTarget = upgraded, consecutiveSuccesses = 0)
                            restored = restored.copy(
                                progressionApplied = true,
                                preCompletionTarget = prevTarget,
                                preCompletionStreak = prevStreak,
                                upgradedToTarget = upgraded
                            )
                        } else {
                            ex = ex.copy(consecutiveSuccesses = nextStreak)
                            restored = restored.copy(
                                progressionApplied = true,
                                preCompletionTarget = prevTarget,
                                preCompletionStreak = prevStreak,
                                upgradedToTarget = null
                            )
                        }
                        updatedExercises[i] = ex
                    }
                    updatedEntries[ex.id] = restored
                    restoredStuck++
                }
            }
            if (restoredStuck > 0) {
                val updatedHistory = data.history.toMutableMap()
                updatedHistory[dateKey] = currentRecord.copy(globalEasyDay = false, entries = updatedEntries)
                saveLocked(data.copy(exercises = updatedExercises, history = updatedHistory))
                return ActionFeedback(I18n.tr(
                    "Звичайні норми на сьогодні відновлено",
                    "Regular targets restored for today",
                    "Zwykłe cele na dziś przywrócone",
                    "Normale Ziele für heute wiederhergestellt",
                    "Metas normales restauradas para hoy",
                    "Metas normais restauradas para hoje"
                ))
            }
            return ActionFeedback(I18n.tr(
                "Усі вправи на сьогодні вже виконано — легкий режим діє лише для невиконаних",
                "All exercises today are already done — easy mode applies only to remaining ones",
                "Wszystkie ćwiczenia na dziś są już wykonane — tryb lekki działa tylko dla pozostałych",
                "Alle heutigen Übungen sind schon erledigt — leichter Modus gilt nur für offene",
                "Todos los ejercicios de hoy ya están hechos — el modo suave solo aplica a pendientes",
                "Todos os exercícios de hoje já foram feitos — o modo leve vale só para pendentes"
            ))
        }

        val updatedHistory = data.history.toMutableMap()
        if (updatedEntries.isEmpty() && !newGlobalEasy) {
            updatedHistory.remove(dateKey)
        } else {
            updatedHistory[dateKey] = currentRecord.copy(
                globalEasyDay = newGlobalEasy,
                entries = updatedEntries
            )
        }

        saveLocked(data.copy(exercises = updatedExercises, history = updatedHistory))
        val msg = if (newGlobalEasy) {
            I18n.tr(
                "Увімкнено «Легкий день»: норми невиконаних вправ пом’якшено",
                "«Easy day» enabled: remaining targets softened",
                "Włączono «Lekki dzień»: cele pozostałych ćwiczeń złagodzone",
                "«Leichter Tag» aktiv: offene Ziele sanft reduziert",
                "«Día suave» activado: metas pendientes reducidas",
                "«Dia leve» ativado: metas pendentes reduzidas"
            )
        } else {
            I18n.tr(
                "Режим «Легкий день» вимкнено — звичайні норми повернено",
                "«Easy day» disabled — regular targets restored",
                "Tryb «Lekki dzień» wyłączony — przywrócono zwykłe cele",
                "«Leichter Tag» deaktiviert — normale Ziele wiederhergestellt",
                "«Día suave» desactivado — metas normales restauradas",
                "«Dia leve» desativado — metas normais restauradas"
            )
        }
        ActionFeedback(msg)
    }

    fun saveExercise(exercise: Exercise) = synchronized(lock) {
        val data = loadData()
        val list = data.exercises.toMutableList()
        val idx = list.indexOfFirst { it.id == exercise.id }
        if (idx >= 0) {
            list[idx] = exercise
        } else {
            list.add(exercise)
        }

        // Keep today's uncompleted entry synchronized with edited sets/target
        val todayKey = LocalDate.now().toString()
        val updatedHistory = data.history.toMutableMap()
        val todayRec = updatedHistory[todayKey]
        if (todayRec != null) {
            val existing = todayRec.entries[exercise.id]
            if (existing != null && existing.completedSets == 0) {
                val baseTarget = exercise.currentTarget
                val eff = if (existing.isEasyDay) exercise.easyTarget(baseTarget) else baseTarget
                val newEntries = todayRec.entries.toMutableMap()
                newEntries[exercise.id] = existing.copy(
                    exerciseName = exercise.name,
                    type = exercise.type,
                    plannedSets = exercise.sets,
                    normalTarget = baseTarget,
                    effectiveTarget = eff,
                    pyramidEnabled = exercise.pyramidEnabled,
                    pyramidDropPercent = exercise.pyramidDropPercent,
                    weightKg = exercise.weightKg
                )
                updatedHistory[todayKey] = todayRec.copy(entries = newEntries)
            }
        }

        saveLocked(data.copy(exercises = list, history = updatedHistory))
    }

    fun setEffortRating(
        exerciseId: String,
        rating: String,
        date: LocalDate = LocalDate.now()
    ): ActionFeedback = synchronized(lock) {
        val data = loadData()
        val dateKey = date.toString()
        val record = data.history[dateKey] ?: return ActionFeedback()
        val existing = record.entries[exerciseId] ?: return ActionFeedback()
        val updatedEntries = record.entries.toMutableMap()
        updatedEntries[exerciseId] = existing.copy(effortRating = rating)
        val updatedHistory = data.history.toMutableMap()
        updatedHistory[dateKey] = record.copy(entries = updatedEntries)
        saveLocked(data.copy(history = updatedHistory))
        val msg = when (rating) {
            "EASY" -> I18n.tr("Позначено «Легко» — чудовий запас сил", "Marked Easy — great reserve", "Oznaczono Łatwo — świetny zapas sił", "Als Leicht markiert — gute Reserve", "Marcado Fácil — buena reserva", "Marcado Fácil — ótima reserva")
            "COMFORTABLE" -> I18n.tr("Позначено «Комфортно» — оптимальна м’яка зона", "Marked Comfortable — optimal gentle zone", "Oznaczono Komfortowo — optymalna strefa", "Als Angenehm markiert — optimale Zone", "Marcado Cómodo — zona óptima", "Marcado Confortável — zona ideal")
            "HARD" -> I18n.tr("Позначено «Важко»", "Marked Hard", "Oznaczono Ciężko", "Als Schwer markiert", "Marcado Difícil", "Marcado Difícil")
            else -> null
        }
        ActionFeedback(msg)
    }

    fun deleteExercise(exerciseId: String) = synchronized(lock) {
        val data = loadData()
        val updated = data.exercises.filterNot { it.id == exerciseId }
        saveLocked(data.copy(exercises = updated))
    }

    fun setExerciseEnabled(exerciseId: String, enabled: Boolean) = synchronized(lock) {
        val data = loadData()
        val updated = data.exercises.map {
            if (it.id == exerciseId) it.copy(enabled = enabled) else it
        }
        saveLocked(data.copy(exercises = updated))
    }

    fun exportJson(includeHistory: Boolean): String = synchronized(lock) {
        JsonCodec.exportToJson(loadData(), includeHistory)
    }

    fun importJson(rawJson: String, mode: ImportMode): JsonImportResult = synchronized(lock) {
        val parsed = JsonCodec.parseImportJson(rawJson)
        if (parsed is JsonImportResult.Error) return parsed

        val success = parsed as JsonImportResult.Success
        val current = loadData()
        val newHistory = when (mode) {
            ImportMode.PLAN_ONLY -> current.history
            ImportMode.OVERWRITE_ALL -> success.history ?: emptyMap()
        }
        saveLocked(
            AppData(
                schemaVersion = 2,
                exercises = success.exercises,
                history = newHistory,
                deloadUntilDate = if (mode == ImportMode.OVERWRITE_ALL) success.deloadUntilDate else current.deloadUntilDate,
                deloadPercent = if (mode == ImportMode.OVERWRITE_ALL) success.deloadPercent else current.deloadPercent,
                pauseStartDate = if (mode == ImportMode.OVERWRITE_ALL) success.pauseStartDate else current.pauseStartDate,
                pauseUntilDate = if (mode == ImportMode.OVERWRITE_ALL) success.pauseUntilDate else current.pauseUntilDate,
                pauseReason = if (mode == ImportMode.OVERWRITE_ALL) success.pauseReason else current.pauseReason
            )
        )
        success
    }

    fun resetToDefaultPlan(clearHistory: Boolean, requireCalibration: Boolean = false) = synchronized(lock) {
        val current = loadData()
        val defaults = DefaultPlan.createExercises().map { ex ->
            if (requireCalibration) ex.copy(needsCalibration = true, consecutiveSuccesses = 0) else ex
        }
        saveLocked(
            AppData(
                schemaVersion = 2,
                exercises = defaults,
                history = if (clearHistory) emptyMap() else current.history
            )
        )
    }

    fun clearPlan(clearHistory: Boolean) = synchronized(lock) {
        val current = loadData()
        saveLocked(
            AppData(
                schemaVersion = 2,
                exercises = emptyList(),
                history = if (clearHistory) emptyMap() else current.history
            )
        )
    }

    fun isExerciseCompletedOn(exerciseId: String, date: LocalDate = LocalDate.now()): Boolean {
        val record = loadData().history[date.toString()] ?: return false
        return record.entries[exerciseId]?.isCompleted == true
    }

    fun getExerciseHistory(exerciseId: String): List<ExerciseHistoryPoint> {
        val data = loadData()
        val points = mutableListOf<ExerciseHistoryPoint>()
        for ((dateKey, record) in data.history) {
            val entry = record.entries[exerciseId] ?: continue
            if (entry.completedSets <= 0) continue
            val parsedDate = try {
                LocalDate.parse(dateKey)
            } catch (_: Exception) {
                continue
            }
            val exObj = data.exercises.find { it.id == exerciseId }
            val volume = if (entry.isCalibration) {
                entry.effectiveTarget
            } else if (exObj != null) {
                exObj.totalVolume(
                    baseTarget = entry.effectiveTarget,
                    completedSets = entry.completedSets,
                    usePyramid = entry.pyramidEnabled,
                    dropPercent = entry.pyramidDropPercent
                )
            } else {
                Exercise(id = entry.exerciseId, name = entry.exerciseName, type = entry.type)
                    .totalVolume(entry.effectiveTarget, entry.completedSets, entry.pyramidEnabled, entry.pyramidDropPercent)
            }
            points.add(
                ExerciseHistoryPoint(
                    date = parsedDate,
                    completedSets = entry.completedSets,
                    plannedSets = entry.plannedSets,
                    targetPerSet = entry.effectiveTarget,
                    totalVolume = volume,
                    isEasyDay = entry.isEasyDay,
                    isCalibration = entry.isCalibration,
                    weightKg = entry.weightKg,
                    userNote = entry.userNote,
                    isDeload = entry.isDeload,
                    effortRating = entry.effortRating
                )
            )
        }
        return points.sortedBy { it.date }
    }

    fun getExerciseRecords(exerciseId: String): ExerciseRecords {
        val points = getExerciseHistory(exerciseId)
        var bestTarget = 0
        var bestTargetDate: LocalDate? = null
        var bestVol = 0
        var bestVolDate: LocalDate? = null
        var maxWeight: Double? = null
        var maxWeightDate: LocalDate? = null

        for (pt in points) {
            if (pt.targetPerSet > bestTarget) {
                bestTarget = pt.targetPerSet
                bestTargetDate = pt.date
            }
            if (pt.totalVolume > bestVol) {
                bestVol = pt.totalVolume
                bestVolDate = pt.date
            }
            val w = pt.weightKg
            if (w != null && w > 0.0 && (maxWeight == null || w > maxWeight)) {
                maxWeight = w
                maxWeightDate = pt.date
            }
        }
        return ExerciseRecords(
            bestTarget = bestTarget,
            bestTargetDate = bestTargetDate,
            bestVolume = bestVol,
            bestVolumeDate = bestVolDate,
            maxWeightKg = maxWeight,
            maxWeightDate = maxWeightDate
        )
    }

    fun getMonthlyStatsSummary(date: LocalDate = LocalDate.now()): MonthlyStatsSummary {
        val data = loadData()
        val year = date.year
        val month = date.monthValue
        var activeDays = 0
        var completedExercises = 0
        var totalSets = 0
        var easyOrDeloadDays = 0

        for ((dateKey, rec) in data.history) {
            val d = try { LocalDate.parse(dateKey) } catch (_: Exception) { continue }
            if (d.year != year || d.monthValue != month) continue
            val doneEntries = rec.entries.values.filter { it.completedSets > 0 }
            if (doneEntries.isNotEmpty()) {
                activeDays++
                completedExercises += doneEntries.count { it.isCompleted }
                totalSets += doneEntries.sumOf { it.completedSets }
                if (rec.globalEasyDay || doneEntries.any { it.isEasyDay || it.isDeload }) {
                    easyOrDeloadDays++
                }
            }
        }
        val monthName = DayNamesUa.monthNamesNominative[month] ?: ""
        return MonthlyStatsSummary(
            monthLabel = "$monthName $year",
            activeDays = activeDays,
            completedExercises = completedExercises,
            totalSets = totalSets,
            easyOrDeloadDays = easyOrDeloadDays
        )
    }

    fun getCalendarStatus(date: LocalDate, today: LocalDate = LocalDate.now()): CalendarDayStatus {
        val data = loadData()
        val dateKey = date.toString()
        val dow = date.dayOfWeek.value
        val record = data.history[dateKey]
        val postponed = record?.postponedIds ?: emptySet()
        val rescheduled = record?.rescheduledIds ?: emptySet()
        val isPausedOrSkipped = data.isPausedOn(date) || record?.isSkippedDay == true

        if (isPausedOrSkipped) {
            val anyDone = record?.entries?.values?.any { it.completedSets > 0 } == true
            return if (anyDone) CalendarDayStatus.PARTIAL_OR_EASY else CalendarDayStatus.REST
        }

        val requiredExercises = data.exercises.filter {
            it.enabled && ((it.isRequiredOn(dow) && !postponed.contains(it.id)) || rescheduled.contains(it.id))
        }

        if (date.isAfter(today)) {
            return if (requiredExercises.isEmpty()) CalendarDayStatus.REST else CalendarDayStatus.FUTURE_PLANNED
        }

        val loggedEntries = record?.entries ?: emptyMap()
        val loggedRequired = loggedEntries.values.filter { !it.isOptional && !postponed.contains(it.exerciseId) }
        val loggedAnyCompleted = loggedEntries.values.any { it.completedSets > 0 }

        if (requiredExercises.isEmpty() && loggedRequired.isEmpty()) {
            return if (loggedAnyCompleted) CalendarDayStatus.COMPLETED_ALL else CalendarDayStatus.REST
        }

        val requiredIds = linkedSetOf<String>()
        requiredExercises.forEach { requiredIds.add(it.id) }
        loggedRequired.forEach { requiredIds.add(it.exerciseId) }

        if (requiredIds.isEmpty()) {
            return CalendarDayStatus.REST
        }

        var completedCount = 0
        var anyProgress = false
        var anyEasyUsed = record?.globalEasyDay == true

        for (id in requiredIds) {
            val entry = loggedEntries[id]
            if (entry != null) {
                if (entry.isCompleted) completedCount++
                if (entry.completedSets > 0) anyProgress = true
                if (entry.isEasyDay || entry.isDeload) anyEasyUsed = true
            }
        }

        val optionalProgress = loggedEntries.values.any { it.isOptional && it.completedSets > 0 }

        return when {
            completedCount == requiredIds.size && !anyEasyUsed -> CalendarDayStatus.COMPLETED_ALL
            completedCount == requiredIds.size && anyEasyUsed -> CalendarDayStatus.PARTIAL_OR_EASY
            anyProgress || optionalProgress || (anyEasyUsed && date == today) -> CalendarDayStatus.PARTIAL_OR_EASY
            date == today -> CalendarDayStatus.FUTURE_PLANNED
            else -> CalendarDayStatus.MISSED
        }
    }

    fun getCalendarDayDetails(date: LocalDate, today: LocalDate = LocalDate.now()): List<CalendarDayDetailItem> {
        val data = loadData()
        val dateKey = date.toString()
        val dow = date.dayOfWeek.value
        val record = data.history[dateKey]
        val loggedEntries = record?.entries ?: emptyMap()
        val postponed = record?.postponedIds ?: emptySet()
        val rescheduled = record?.rescheduledIds ?: emptySet()
        val isFuture = date.isAfter(today)

        val result = mutableListOf<CalendarDayDetailItem>()
        val handledIds = mutableSetOf<String>()

        // 1. Required exercises from current plan (respecting postponed & rescheduled)
        for (ex in data.exercises) {
            val isResched = rescheduled.contains(ex.id)
            val isReq = (ex.isRequiredOn(dow) && !postponed.contains(ex.id)) || isResched
            if (!isReq) continue
            handledIds.add(ex.id)
            val entry = loggedEntries[ex.id]
            result.add(
                CalendarDayDetailItem(
                    exerciseId = ex.id,
                    name = entry?.exerciseName ?: ex.name,
                    type = entry?.type ?: ex.type,
                    plannedSets = entry?.plannedSets ?: ex.sets,
                    completedSets = entry?.completedSets ?: 0,
                    targetValue = entry?.effectiveTarget ?: ex.currentTarget,
                    normalTarget = entry?.normalTarget ?: ex.currentTarget,
                    isEasyDay = entry?.isEasyDay ?: (record?.globalEasyDay == true),
                    isOptional = false,
                    isCalibration = entry?.isCalibration == true,
                    isDeload = entry?.isDeload == true,
                    weightKg = entry?.weightKg ?: ex.weightKg,
                    userNote = entry?.userNote.orEmpty(),
                    effortRating = entry?.effortRating,
                    isFuture = isFuture
                )
            )
        }

        // 2. Historical logged entries for exercises that might have been removed or rescheduled
        for (entry in loggedEntries.values) {
            if (handledIds.contains(entry.exerciseId)) continue
            if (entry.isOptional && entry.completedSets == 0 && !entry.isEasyDay) continue
            handledIds.add(entry.exerciseId)
            result.add(
                CalendarDayDetailItem(
                    exerciseId = entry.exerciseId,
                    name = entry.exerciseName,
                    type = entry.type,
                    plannedSets = entry.plannedSets,
                    completedSets = entry.completedSets,
                    targetValue = entry.effectiveTarget,
                    normalTarget = entry.normalTarget,
                    isEasyDay = entry.isEasyDay,
                    isOptional = entry.isOptional,
                    isCalibration = entry.isCalibration,
                    isDeload = entry.isDeload,
                    weightKg = entry.weightKg,
                    userNote = entry.userNote,
                    effortRating = entry.effortRating,
                    isFuture = isFuture
                )
            )
        }

        // 3. Optional exercises scheduled on this weekday (shown for context)
        for (ex in data.exercises) {
            if (!ex.isOptionalOn(dow) || postponed.contains(ex.id) || handledIds.contains(ex.id)) continue
            result.add(
                CalendarDayDetailItem(
                    exerciseId = ex.id,
                    name = ex.name,
                    type = ex.type,
                    plannedSets = ex.sets,
                    completedSets = 0,
                    targetValue = ex.currentTarget,
                    normalTarget = ex.currentTarget,
                    isEasyDay = false,
                    isOptional = true,
                    weightKg = ex.weightKg,
                    isFuture = isFuture
                )
            )
        }

        return result
    }

    companion object {
        private const val FILE_NAME = "softstep_data.json"
        private const val PREFS_META = "softstep_repo_meta"
        private const val KEY_DELOAD_DISMISSED_DATE = "deload_dismissed_date"

        @Volatile
        private var instance: AppRepository? = null

        fun getInstance(context: Context): AppRepository {
            return instance ?: synchronized(this) {
                instance ?: AppRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
