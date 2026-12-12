package ua.softstep.tracker.health

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.HealthPermissions
import android.health.connect.InsertRecordsResponse
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.RecordIdFilter
import android.health.connect.datatypes.ActiveCaloriesBurnedRecord
import android.health.connect.datatypes.ExerciseSessionRecord
import android.health.connect.datatypes.ExerciseSessionType
import android.health.connect.datatypes.Metadata
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.WeightRecord
import android.health.connect.datatypes.units.Energy
import android.os.Handler
import android.os.Looper
import android.os.OutcomeReceiver
import ua.softstep.tracker.model.AppData
import ua.softstep.tracker.model.DailyExerciseEntry
import ua.softstep.tracker.model.Exercise
import ua.softstep.tracker.model.ExerciseType
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import kotlin.math.roundToInt

internal object HealthConnectApi34Helper {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    private val ALL_PERMISSIONS = arrayOf(
        HealthPermissions.WRITE_EXERCISE,
        HealthPermissions.WRITE_ACTIVE_CALORIES_BURNED,
        HealthPermissions.READ_WEIGHT
    )

    private fun manager(context: Context): HealthConnectManager? {
        return try {
            context.getSystemService(Context.HEALTHCONNECT_SERVICE) as? HealthConnectManager
        } catch (_: Throwable) {
            null
        }
    }

    fun hasExerciseWritePermission(context: Context): Boolean {
        return context.checkSelfPermission(HealthPermissions.WRITE_EXERCISE) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun hasCaloriesWritePermission(context: Context): Boolean {
        return context.checkSelfPermission(HealthPermissions.WRITE_ACTIVE_CALORIES_BURNED) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun hasWeightReadPermission(context: Context): Boolean {
        return context.checkSelfPermission(HealthPermissions.READ_WEIGHT) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun requestPermissions(activity: Activity, requestCode: Int) {
        try {
            activity.requestPermissions(ALL_PERMISSIONS, requestCode)
        } catch (_: Throwable) {
            openHealthConnectSettings(activity)
        }
    }

    fun openHealthConnectSettings(activity: Activity) {
        try {
            val intent = Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS).apply {
                putExtra(Intent.EXTRA_PACKAGE_NAME, activity.packageName)
            }
            activity.startActivity(intent)
        } catch (_: Throwable) {
            // Ignore if Health Connect UI is unavailable on device
        }
    }

    fun refreshWeightFromHealthConnect(context: Context, onUpdated: ((Float?) -> Unit)?) {
        val hc = manager(context)
        if (hc == null || !hasWeightReadPermission(context)) {
            onUpdated?.invoke(null)
            return
        }
        try {
            val request = ReadRecordsRequestUsingFilters.Builder(WeightRecord::class.java)
                .setAscending(false)
                .setPageSize(1)
                .build()

            hc.readRecords(
                request,
                executor,
                object : OutcomeReceiver<ReadRecordsResponse<WeightRecord>, HealthConnectException> {
                    override fun onResult(result: ReadRecordsResponse<WeightRecord>) {
                        val latest = result.records.firstOrNull()
                        val kg = latest?.weight?.inGrams?.div(1000.0)?.toFloat()
                        if (kg != null && kg in 30f..250f) {
                            HealthConnectSync.setWeightKg(context, kg, fromHealthConnect = true)
                        }
                        if (onUpdated != null) {
                            mainHandler.post { onUpdated(kg) }
                        }
                    }

                    override fun onError(error: HealthConnectException) {
                        if (onUpdated != null) {
                            mainHandler.post { onUpdated(null) }
                        }
                    }
                }
            )
        } catch (_: Throwable) {
            onUpdated?.invoke(null)
        }
    }

    fun syncCompletedExercise(
        context: Context,
        exercise: Exercise,
        entry: DailyExerciseEntry,
        date: LocalDate
    ) {
        val hc = manager(context) ?: return
        if (!hasExerciseWritePermission(context)) return

        val wantCalories = HealthConnectSync.isIncludeCalories(context) && hasCaloriesWritePermission(context)

        // If calories are requested and weight permission is granted, refresh weight first
        if (wantCalories && hasWeightReadPermission(context)) {
            refreshWeightFromHealthConnect(context) {
                insertNow(context, hc, exercise, entry, date, wantCalories)
            }
        } else {
            insertNow(context, hc, exercise, entry, date, wantCalories)
        }
    }

    private fun insertNow(
        context: Context,
        hc: HealthConnectManager,
        exercise: Exercise,
        entry: DailyExerciseEntry,
        date: LocalDate,
        includeCalories: Boolean
    ) {
        try {
            val durationSec = estimateDurationSeconds(exercise, entry)
            val endTime = Instant.now()
            val startTime = endTime.minusSeconds(durationSec)
            val zoneOffset = ZoneId.systemDefault().rules.getOffset(endTime)
            val version = System.currentTimeMillis()

            val exClientId = "softstep_ex_${date}_${exercise.id}"
            val exMeta = Metadata.Builder()
                .setClientRecordId(exClientId)
                .setClientRecordVersion(version)
                .setRecordingMethod(Metadata.RECORDING_METHOD_ACTIVELY_RECORDED)
                .build()

            val notes = buildNotes(exercise, entry)
            val sessionRecord = ExerciseSessionRecord.Builder(
                exMeta,
                startTime,
                endTime,
                ExerciseSessionType.EXERCISE_SESSION_TYPE_CALISTHENICS
            )
                .setStartZoneOffset(zoneOffset)
                .setEndZoneOffset(zoneOffset)
                .setTitle(exercise.name)
                .setNotes(notes)
                .build()

            val records = mutableListOf<Record>(sessionRecord)

            var kcalRounded: Int? = null
            if (includeCalories) {
                val weightKg = HealthConnectSync.getWeightKg(context).toDouble()
                val met = when {
                    entry.isEasyDay -> 3.2
                    exercise.type == ExerciseType.CYCLES -> 2.5
                    else -> 4.2
                }
                val kcal = (met * weightKg * (durationSec / 3600.0)).coerceAtLeast(1.0)
                kcalRounded = kcal.roundToInt()

                val calMeta = Metadata.Builder()
                    .setClientRecordId("softstep_cal_${date}_${exercise.id}")
                    .setClientRecordVersion(version)
                    .setRecordingMethod(Metadata.RECORDING_METHOD_ACTIVELY_RECORDED)
                    .build()

                // Android platform Energy.fromCalories expects small calories (1 kcal = 1000 cal)
                val calRecord = ActiveCaloriesBurnedRecord.Builder(
                    calMeta,
                    startTime,
                    endTime,
                    Energy.fromCalories(kcal * 1000.0)
                )
                    .setStartZoneOffset(zoneOffset)
                    .setEndZoneOffset(zoneOffset)
                    .build()
                records.add(calRecord)
            }

            hc.insertRecords(
                records,
                executor,
                object : OutcomeReceiver<InsertRecordsResponse, HealthConnectException> {
                    override fun onResult(result: InsertRecordsResponse) {
                        val timeStr = LocalTime.now().format(timeFmt)
                        val calPart = if (kcalRounded != null) " (~$kcalRounded ккал)" else ""
                        HealthConnectSync.setLastSyncInfo(context, "${exercise.name}$calPart · $timeStr")
                    }

                    override fun onError(error: HealthConnectException) {
                        HealthConnectSync.setLastSyncInfo(context, "Помилка синхронізації: ${error.message ?: "код ${error.errorCode}"}")
                    }
                }
            )
        } catch (t: Throwable) {
            HealthConnectSync.setLastSyncInfo(context, "Помилка: ${t.message ?: "невідома"}")
        }
    }

    fun syncAllHistory(
        context: Context,
        data: AppData,
        onFinished: (syncedExercises: Int, errorMessage: String?) -> Unit
    ) {
        val hc = manager(context)
        if (hc == null || !hasExerciseWritePermission(context)) {
            mainHandler.post { onFinished(0, "Спочатку надайте дозвіл на запис тренувань у Health Connect") }
            return
        }

        val wantCalories = HealthConnectSync.isIncludeCalories(context) && hasCaloriesWritePermission(context)
        if (wantCalories && hasWeightReadPermission(context)) {
            refreshWeightFromHealthConnect(context) {
                executeBatchHistorySync(context, hc, data, wantCalories, onFinished)
            }
        } else {
            executeBatchHistorySync(context, hc, data, wantCalories, onFinished)
        }
    }

    private fun executeBatchHistorySync(
        context: Context,
        hc: HealthConnectManager,
        data: AppData,
        includeCalories: Boolean,
        onFinished: (syncedExercises: Int, errorMessage: String?) -> Unit
    ) {
        executor.execute {
            try {
                val exercisesById = data.exercises.associateBy { it.id }
                val zone = ZoneId.systemDefault()
                val now = Instant.now().minusSeconds(5)
                val version = System.currentTimeMillis()
                val weightKg = HealthConnectSync.getWeightKg(context).toDouble()

                val allRecords = mutableListOf<Record>()
                var totalExercisesCount = 0

                for ((dateKey, dayRecord) in data.history.toSortedMap()) {
                    val date = try {
                        LocalDate.parse(dateKey)
                    } catch (_: Exception) {
                        continue
                    }
                    val completedEntries = dayRecord.entries.values.filter { it.isCompleted }
                    if (completedEntries.isEmpty()) continue

                    // Sort entries by reminderTime so intervals follow a clean daily timeline
                    val sortedEntries = completedEntries.sortedBy { entry ->
                        exercisesById[entry.exerciseId]?.reminderTime ?: "18:00"
                    }

                    // Build non-overlapping intervals that never exceed `now`
                    val intervals = mutableListOf<Triple<DailyExerciseEntry, Instant, Instant>>()
                    var lastEnd: Instant? = null

                    for (entry in sortedEntries) {
                        val ex = exercisesById[entry.exerciseId] ?: Exercise(
                            id = entry.exerciseId,
                            name = entry.exerciseName,
                            type = entry.type,
                            sets = entry.plannedSets
                        )
                        val durationSec = estimateDurationSeconds(ex, entry)
                        val baseTime = parseReminderTime(ex.reminderTime)
                        var startInstant = LocalDateTime.of(date, baseTime).atZone(zone).toInstant()
                        if (lastEnd != null && !startInstant.isAfter(lastEnd.plusSeconds(30))) {
                            startInstant = lastEnd.plusSeconds(60)
                        }
                        val endInstant = startInstant.plusSeconds(durationSec)
                        lastEnd = endInstant
                        intervals.add(Triple(entry, startInstant, endInstant))
                    }

                    // If any interval lands in the future (e.g. today's workout done before reminderTime), shift day's block backward
                    val latestEnd = intervals.lastOrNull()?.third
                    val shiftSec = if (latestEnd != null && latestEnd.isAfter(now)) {
                        java.time.Duration.between(now, latestEnd).seconds + 60L
                    } else {
                        0L
                    }

                    for ((entry, rawStart, rawEnd) in intervals) {
                        val startTime = if (shiftSec > 0L) rawStart.minusSeconds(shiftSec) else rawStart
                        val endTime = if (shiftSec > 0L) rawEnd.minusSeconds(shiftSec) else rawEnd
                        if (!endTime.isAfter(startTime)) continue

                        val ex = exercisesById[entry.exerciseId] ?: Exercise(
                            id = entry.exerciseId,
                            name = entry.exerciseName,
                            type = entry.type,
                            sets = entry.plannedSets
                        )
                        val zoneOffset = zone.rules.getOffset(endTime)
                        val durationSec = java.time.Duration.between(startTime, endTime).seconds.coerceAtLeast(60L)

                        val exMeta = Metadata.Builder()
                            .setClientRecordId("softstep_ex_${date}_${ex.id}")
                            .setClientRecordVersion(version)
                            .setRecordingMethod(Metadata.RECORDING_METHOD_ACTIVELY_RECORDED)
                            .build()

                        allRecords.add(
                            ExerciseSessionRecord.Builder(
                                exMeta,
                                startTime,
                                endTime,
                                ExerciseSessionType.EXERCISE_SESSION_TYPE_CALISTHENICS
                            )
                                .setStartZoneOffset(zoneOffset)
                                .setEndZoneOffset(zoneOffset)
                                .setTitle(ex.name)
                                .setNotes(buildNotes(ex, entry))
                                .build()
                        )

                        if (includeCalories) {
                            val met = when {
                                entry.isEasyDay -> 3.2
                                ex.type == ExerciseType.CYCLES -> 2.5
                                else -> 4.2
                            }
                            val kcal = (met * weightKg * (durationSec / 3600.0)).coerceAtLeast(1.0)
                            val calMeta = Metadata.Builder()
                                .setClientRecordId("softstep_cal_${date}_${ex.id}")
                                .setClientRecordVersion(version)
                                .setRecordingMethod(Metadata.RECORDING_METHOD_ACTIVELY_RECORDED)
                                .build()
                            allRecords.add(
                                ActiveCaloriesBurnedRecord.Builder(
                                    calMeta,
                                    startTime,
                                    endTime,
                                    Energy.fromCalories(kcal * 1000.0)
                                )
                                    .setStartZoneOffset(zoneOffset)
                                    .setEndZoneOffset(zoneOffset)
                                    .build()
                            )
                        }

                        totalExercisesCount++
                    }
                }

                if (allRecords.isEmpty()) {
                    mainHandler.post { onFinished(0, null) }
                    return@execute
                }

                val batches = allRecords.chunked(40)
                insertBatchesSequentially(context, hc, batches, 0, totalExercisesCount, onFinished)
            } catch (t: Throwable) {
                mainHandler.post { onFinished(0, t.message ?: "Помилка підготовки історії") }
            }
        }
    }

    private fun insertBatchesSequentially(
        context: Context,
        hc: HealthConnectManager,
        batches: List<List<Record>>,
        index: Int,
        totalExercises: Int,
        onFinished: (syncedExercises: Int, errorMessage: String?) -> Unit
    ) {
        if (index >= batches.size) {
            val timeStr = LocalTime.now().format(timeFmt)
            HealthConnectSync.setLastSyncInfo(context, "Історія ($totalExercises вправ) · $timeStr")
            mainHandler.post { onFinished(totalExercises, null) }
            return
        }

        hc.insertRecords(
            batches[index],
            executor,
            object : OutcomeReceiver<InsertRecordsResponse, HealthConnectException> {
                override fun onResult(result: InsertRecordsResponse) {
                    insertBatchesSequentially(context, hc, batches, index + 1, totalExercises, onFinished)
                }

                override fun onError(error: HealthConnectException) {
                    val msg = error.message ?: "код ${error.errorCode}"
                    HealthConnectSync.setLastSyncInfo(context, "Помилка історії: $msg")
                    mainHandler.post { onFinished(0, msg) }
                }
            }
        )
    }

    private fun parseReminderTime(hhmm: String): LocalTime {
        val parts = hhmm.trim().split(":")
        if (parts.size == 2) {
            val h = parts[0].toIntOrNull()
            val m = parts[1].toIntOrNull()
            if (h != null && m != null && h in 0..23 && m in 0..59) {
                return LocalTime.of(h, m)
            }
        }
        return LocalTime.of(18, 0)
    }

    fun deleteSyncedExercise(context: Context, exerciseId: String, date: LocalDate) {
        val hc = manager(context) ?: return
        if (!hasExerciseWritePermission(context)) return
        try {
            val filters = mutableListOf<RecordIdFilter>(
                RecordIdFilter.fromClientRecordId(
                    ExerciseSessionRecord::class.java,
                    "softstep_ex_${date}_$exerciseId"
                )
            )
            if (hasCaloriesWritePermission(context)) {
                filters.add(
                    RecordIdFilter.fromClientRecordId(
                        ActiveCaloriesBurnedRecord::class.java,
                        "softstep_cal_${date}_$exerciseId"
                    )
                )
            }
            hc.deleteRecords(
                filters,
                executor,
                object : OutcomeReceiver<Void, HealthConnectException> {
                    override fun onResult(result: Void?) {}
                    override fun onError(error: HealthConnectException) {}
                }
            )
        } catch (_: Throwable) {
            // Ignore cleanup errors
        }
    }

    private fun estimateDurationSeconds(exercise: Exercise, entry: DailyExerciseEntry): Long {
        val sets = entry.completedSets.coerceAtLeast(1)
        val totalUnits = if (entry.isCalibration) {
            entry.effectiveTarget.coerceAtLeast(1)
        } else {
            exercise.totalVolume(entry.effectiveTarget, sets, entry.pyramidEnabled, entry.pyramidDropPercent)
                .coerceAtLeast(1)
        }
        val restBetweenSets = (sets - 1).coerceAtLeast(0) * exercise.restSeconds.coerceIn(30, 180).toLong()
        val activeSec = when (exercise.type) {
            ExerciseType.SECONDS -> totalUnits.toLong()
            ExerciseType.REPS -> (totalUnits * 3.5).roundToInt().toLong()
            ExerciseType.CYCLES -> (totalUnits * 6.0).roundToInt().toLong()
        }
        return (activeSec + restBetweenSets).coerceIn(60L, 2700L)
    }

    private fun buildNotes(exercise: Exercise, entry: DailyExerciseEntry): String {
        val norm = exercise.formatNorm(entry.effectiveTarget, entry.completedSets, entry.pyramidEnabled, entry.pyramidDropPercent)
        return when {
            entry.isCalibration ->
                "Замір максимуму: ${exercise.formatValue(entry.calibratedMax ?: entry.effectiveTarget)} · М’який Крок"
            entry.isEasyDay ->
                "$norm (Легкий день) · М’який Крок"
            else ->
                "$norm · М’який Крок"
        }
    }
}
