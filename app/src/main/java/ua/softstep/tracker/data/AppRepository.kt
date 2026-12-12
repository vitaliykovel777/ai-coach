package ua.softstep.tracker.data

import android.content.Context
import ua.softstep.tracker.health.HealthConnectSync
import ua.softstep.tracker.model.*
import java.io.File
import java.time.LocalDate

data class TodayExerciseItem(
    val exercise: Exercise,
    val entry: DailyExerciseEntry,
    val isOptional: Boolean
)

data class TodaySummary(
    val date: LocalDate,
    val globalEasyDay: Boolean,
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
    val isCalibration: Boolean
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
    }

    fun getExercises(): List<Exercise> = loadData().exercises

    fun getExerciseById(id: String): Exercise? = loadData().exercises.find { it.id == id }

    fun getTodaySummary(date: LocalDate = LocalDate.now()): TodaySummary = synchronized(lock) {
        val data = loadData()
        val dateKey = date.toString()
        val dow = date.dayOfWeek.value
        val record = data.history[dateKey]
        val globalEasy = record?.globalEasyDay ?: false

        val required = mutableListOf<TodayExerciseItem>()
        val optional = mutableListOf<TodayExerciseItem>()

        for (ex in data.exercises) {
            if (!ex.enabled) continue
            val isReq = ex.isRequiredOn(dow)
            val isOpt = ex.isOptionalOn(dow)
            if (!isReq && !isOpt) continue

            val existing = record?.entries?.get(ex.id)
            val entry = if (existing != null) {
                existing
            } else {
                val baseTarget = ex.currentTarget
                val effTarget = if (globalEasy) ex.easyTarget(baseTarget) else baseTarget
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
                    progressionApplied = false
                )
            }

            val item = TodayExerciseItem(exercise = ex, entry = entry, isOptional = isOpt)
            if (isReq) required.add(item) else optional.add(item)
        }

        val completedReq = required.count { it.entry.isCompleted }
        val completedOpt = optional.count { it.entry.isCompleted }

        TodaySummary(
            date = date,
            globalEasyDay = globalEasy,
            requiredItems = required,
            optionalItems = optional,
            completedRequiredCount = completedReq,
            totalRequiredCount = required.size,
            completedOptionalCount = completedOpt
        )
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
        val effTarget = existingEntry?.effectiveTarget
            ?: if (isEasy) ex.easyTarget(baseTarget) else baseTarget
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
            isOptional = isOpt,
            pyramidEnabled = ex.pyramidEnabled,
            pyramidDropPercent = ex.pyramidDropPercent
        )).copy(completedSets = clampedSets)

        var feedbackMessage: String? = null

        val nowComplete = entry.isCompleted
        if (nowComplete && !entry.progressionApplied) {
            if (!entry.isEasyDay) {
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
                    feedbackMessage = "Прогресія «${ex.name}»: наступна норма ${ex.formatValue(upgradedTarget)} (+${ex.progressionStep})"
                } else {
                    ex = ex.copy(consecutiveSuccesses = nextStreak)
                    entry = entry.copy(
                        progressionApplied = true,
                        preCompletionTarget = prevTarget,
                        preCompletionStreak = prevStreak,
                        upgradedToTarget = null
                    )
                    feedbackMessage = "«${ex.name}» виконано ($nextStreak/${ex.successStreakToProgress} до збільшення)"
                }
            } else {
                // Completed in Easy Day / Rollback mode: streak remains 0, no penalty
                ex = ex.copy(consecutiveSuccesses = 0)
                entry = entry.copy(progressionApplied = false)
                feedbackMessage = "«${ex.name}» виконано в м’якому режимі без штрафів"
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
        if (entry.completedSets == 0 && !entry.isEasyDay && !currentRecord.globalEasyDay) {
            updatedEntries.remove(exerciseId)
        } else {
            updatedEntries[exerciseId] = entry
        }

        val updatedHistory = data.history.toMutableMap()
        if (updatedEntries.isEmpty() && !currentRecord.globalEasyDay) {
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
            "Замір «${newEx.name}» (${newEx.formatValue(safeMax)}) зараховано! З наступного разу: ${newEx.formatNorm(nextTarget, newEx.sets)}"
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
        ActionFeedback("Замір скасовано — можна записати максимум заново")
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
            return ActionFeedback("Для заміру максимуму режим відкату не потрібен")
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
            "М’який режим для «${ex.name}»: норма сьогодні ${ex.formatValue(updatedEntry.effectiveTarget)}, серія скинута без штрафів"
        } else {
            "Повернуто звичайну норму для «${ex.name}»"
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
                return ActionFeedback("Звичайні норми на сьогодні відновлено")
            }
            return ActionFeedback("Усі вправи на сьогодні вже виконано — легкий режим діє лише для невиконаних")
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
            "Увімкнено «Легкий день»: норми невиконаних вправ пом’якшено"
        } else {
            "Режим «Легкий день» вимкнено — звичайні норми повернено"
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
                    pyramidDropPercent = exercise.pyramidDropPercent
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
            "EASY" -> "Позначено «Легко» — чудовий запас сил"
            "COMFORTABLE" -> "Позначено «Комфортно» — оптимальна м’яка зона"
            "HARD" -> "Позначено «Важко»"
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
                schemaVersion = 1,
                exercises = success.exercises,
                history = newHistory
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
                    isCalibration = entry.isCalibration
                )
            )
        }
        return points.sortedBy { it.date }
    }

    fun getCalendarStatus(date: LocalDate, today: LocalDate = LocalDate.now()): CalendarDayStatus {
        val data = loadData()
        val dateKey = date.toString()
        val dow = date.dayOfWeek.value
        val record = data.history[dateKey]

        val requiredExercises = data.exercises.filter { it.isRequiredOn(dow) }

        if (date.isAfter(today)) {
            return if (requiredExercises.isEmpty()) CalendarDayStatus.REST else CalendarDayStatus.FUTURE_PLANNED
        }

        // Check logged required entries + current plan required exercises
        val loggedEntries = record?.entries ?: emptyMap()
        val loggedRequired = loggedEntries.values.filter { !it.isOptional }
        val loggedAnyCompleted = loggedEntries.values.any { it.completedSets > 0 }

        if (requiredExercises.isEmpty() && loggedRequired.isEmpty()) {
            return if (loggedAnyCompleted) CalendarDayStatus.COMPLETED_ALL else CalendarDayStatus.REST
        }

        // Merge required exercise IDs from current plan and any historical logged required entries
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
                if (entry.isEasyDay) anyEasyUsed = true
            }
        }

        // Also check if optional exercises were done on this day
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
        val isFuture = date.isAfter(today)

        val result = mutableListOf<CalendarDayDetailItem>()
        val handledIds = mutableSetOf<String>()

        // 1. Required exercises from current plan
        for (ex in data.exercises) {
            if (!ex.isRequiredOn(dow)) continue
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
                    isFuture = isFuture
                )
            )
        }

        // 3. Optional exercises scheduled on this weekday (shown for context)
        for (ex in data.exercises) {
            if (!ex.isOptionalOn(dow) || handledIds.contains(ex.id)) continue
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
                    isFuture = isFuture
                )
            )
        }

        return result
    }

    companion object {
        private const val FILE_NAME = "softstep_data.json"

        @Volatile
        private var instance: AppRepository? = null

        fun getInstance(context: Context): AppRepository {
            return instance ?: synchronized(this) {
                instance ?: AppRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
