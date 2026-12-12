package ua.softstep.tracker.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import ua.softstep.tracker.model.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

sealed class JsonImportResult {
    data class Success(
        val exercises: List<Exercise>,
        val history: Map<String, DayRecord>?,
        val warning: String? = null,
        val deloadUntilDate: String? = null,
        val deloadPercent: Int = 25,
        val pauseStartDate: String? = null,
        val pauseUntilDate: String? = null,
        val pauseReason: String = ""
    ) : JsonImportResult()

    data class Error(val message: String) : JsonImportResult()
}

object JsonCodec {
    private val TIME_REGEX = Regex("^([01]\\d|2[0-3]):([0-5]\\d)$")
    private val DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    fun exportToJson(data: AppData, includeHistory: Boolean): String {
        val root = JSONObject()
        root.put("schemaVersion", data.schemaVersion)
        root.put("exportedAt", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
        if (!data.deloadUntilDate.isNullOrBlank()) {
            root.put("deloadUntilDate", data.deloadUntilDate)
            root.put("deloadPercent", data.deloadPercent)
        }
        if (!data.pauseUntilDate.isNullOrBlank()) {
            if (!data.pauseStartDate.isNullOrBlank()) root.put("pauseStartDate", data.pauseStartDate)
            root.put("pauseUntilDate", data.pauseUntilDate)
            if (data.pauseReason.isNotBlank()) root.put("pauseReason", data.pauseReason)
        }

        val exArray = JSONArray()
        for (ex in data.exercises) {
            exArray.put(exerciseToJson(ex))
        }
        root.put("exercises", exArray)

        if (includeHistory) {
            val historyObj = JSONObject()
            for ((dateKey, record) in data.history.toSortedMap()) {
                historyObj.put(dateKey, dayRecordToJson(record))
            }
            root.put("history", historyObj)
        }

        return root.toString(2)
    }

    fun encodeFullState(data: AppData): String = exportToJson(data, includeHistory = true)

    fun decodeFullState(jsonStr: String): AppData? {
        val version = try {
            JSONObject(jsonStr.trim()).optInt("schemaVersion", 1)
        } catch (_: Exception) {
            1
        }
        return when (val result = parseImportJson(jsonStr, allowEmptyExercises = true)) {
            is JsonImportResult.Success -> AppData(
                schemaVersion = version,
                exercises = result.exercises,
                history = result.history ?: emptyMap(),
                deloadUntilDate = result.deloadUntilDate,
                deloadPercent = result.deloadPercent,
                pauseStartDate = result.pauseStartDate,
                pauseUntilDate = result.pauseUntilDate,
                pauseReason = result.pauseReason
            )
            is JsonImportResult.Error -> null
        }
    }

    fun parseImportJson(rawJson: String, allowEmptyExercises: Boolean = false): JsonImportResult {
        val cleaned = extractJsonPayload(rawJson)
        if (cleaned.isEmpty()) {
            return JsonImportResult.Error("Поле JSON порожнє. Вставте коректну конфігурацію.")
        }

        val root = try {
            JSONObject(cleaned)
        } catch (e: JSONException) {
            return JsonImportResult.Error("Помилка синтаксису JSON: ${e.message}")
        }

        val exArray = root.optJSONArray("exercises")
            ?: return JsonImportResult.Error("Відсутній обов’язковий масив \"exercises\".")

        if (exArray.length() == 0 && !allowEmptyExercises) {
            return JsonImportResult.Error("Масив \"exercises\" порожній. Додайте хоча б одну вправу.")
        }

        val parsedExercises = mutableListOf<Exercise>()
        val usedIds = mutableSetOf<String>()

        for (i in 0 until exArray.length()) {
            val item = exArray.optJSONObject(i)
                ?: return JsonImportResult.Error("Вправа #${i + 1}: очікується JSON-об’єкт.")

            val name = item.optString("name", "").trim()
            if (name.isEmpty()) {
                return JsonImportResult.Error("Вправа #${i + 1}: поле \"name\" не може бути порожнім.")
            }

            val rawType = item.optString("type", "REPS")
            val type = ExerciseType.fromCode(rawType)
                ?: return JsonImportResult.Error(
                    "Вправа #${i + 1} («$name»): невідомий тип \"$rawType\". Доступні: REPS, SECONDS, CYCLES."
                )

            val rawId = item.optString("id", "").trim()
            var id = if (rawId.isNotEmpty()) rawId else generateSlugId(name, i)
            if (!usedIds.add(id)) {
                id = "${id}_${i + 1}"
                usedIds.add(id)
            }

            val note = item.optString("note", "").trim()
            val enabled = item.optBoolean("enabled", true)

            val daysResult = parseDaySet(item.optJSONArray("days"), allowEmpty = true)
            if (daysResult.second != null) {
                return JsonImportResult.Error("Вправа #${i + 1} («$name»): ${daysResult.second}")
            }
            val optDaysResult = parseDaySet(item.optJSONArray("optionalDays"), allowEmpty = true)
            if (optDaysResult.second != null) {
                return JsonImportResult.Error("Вправа #${i + 1} («$name»): optionalDays — ${optDaysResult.second}")
            }

            val days = daysResult.first
            val optionalDays = optDaysResult.first - days

            val reminderTime = item.optString("reminderTime", "18:00").trim()
            if (!TIME_REGEX.matches(reminderTime)) {
                return JsonImportResult.Error(
                    "Вправа #${i + 1} («$name»): некоректний формат часу \"$reminderTime\" (очікується HH:mm)."
                )
            }
            val reminderEnabled = item.optBoolean("reminderEnabled", true)

            val comfortableMax = item.optInt("comfortableMax", 10)
            if (comfortableMax !in 1..10000) {
                return JsonImportResult.Error(
                    "Вправа #${i + 1} («$name»): comfortableMax має бути від 1 до 10000."
                )
            }

            val startPercent = item.optInt("startPercent", 65)
            if (startPercent !in 10..100) {
                return JsonImportResult.Error(
                    "Вправа #${i + 1} («$name»): startPercent має бути від 10 до 100."
                )
            }

            val directStartValue = if (item.has("directStartValue") && !item.isNull("directStartValue")) {
                val v = item.optInt("directStartValue", -1)
                if (v <= 0) {
                    return JsonImportResult.Error(
                        "Вправа #${i + 1} («$name»): directStartValue має бути більше 0 або null."
                    )
                }
                v
            } else {
                null
            }

            val sets = item.optInt("sets", 2)
            if (sets !in 1..20) {
                return JsonImportResult.Error(
                    "Вправа #${i + 1} («$name»): кількість підходів (sets) має бути від 1 до 20."
                )
            }

            val progressionStep = item.optInt("progressionStep", if (type == ExerciseType.SECONDS) 5 else 1)
            if (progressionStep !in 1..1000) {
                return JsonImportResult.Error(
                    "Вправа #${i + 1} («$name»): progressionStep має бути від 1 до 1000."
                )
            }

            val streakRequired = item.optInt("successStreakToProgress", 2)
            if (streakRequired !in 1..30) {
                return JsonImportResult.Error(
                    "Вправа #${i + 1} («$name»): successStreakToProgress має бути від 1 до 30."
                )
            }

            val easyReduction = item.optInt("easyDayReductionPercent", 25)
            if (easyReduction !in 5..70) {
                return JsonImportResult.Error(
                    "Вправа #${i + 1} («$name»): easyDayReductionPercent має бути від 5 до 70."
                )
            }

            val defaultTarget = Exercise.calculateStartTarget(comfortableMax, startPercent, directStartValue)
            val currentTarget = if (item.has("currentTarget") && !item.isNull("currentTarget")) {
                val ct = item.optInt("currentTarget", defaultTarget)
                if (ct < 1) {
                    return JsonImportResult.Error(
                        "Вправа #${i + 1} («$name»): currentTarget має бути ≥ 1."
                    )
                }
                ct
            } else {
                defaultTarget
            }

            val consecutiveSuccesses = item.optInt("consecutiveSuccesses", 0).coerceAtLeast(0)
            val needsCalibration = item.optBoolean("needsCalibration", false)
            val pyramidEnabled = item.optBoolean("pyramidEnabled", false)
            val pyramidDropPercent = item.optInt("pyramidDropPercent", 15).coerceIn(5, 40)
            val restSeconds = item.optInt("restSeconds", 90).coerceIn(0, 600)
            val weightKg = if (item.has("weightKg") && !item.isNull("weightKg")) {
                val w = item.optDouble("weightKg", -1.0)
                if (w > 0.0 && w <= 500.0) w else null
            } else {
                null
            }

            parsedExercises.add(
                Exercise(
                    id = id,
                    name = name,
                    note = note,
                    type = type,
                    enabled = enabled,
                    days = days,
                    optionalDays = optionalDays,
                    reminderTime = reminderTime,
                    reminderEnabled = reminderEnabled,
                    comfortableMax = comfortableMax,
                    startPercent = startPercent,
                    directStartValue = directStartValue,
                    sets = sets,
                    progressionStep = progressionStep,
                    successStreakToProgress = streakRequired,
                    easyDayReductionPercent = easyReduction,
                    currentTarget = currentTarget,
                    consecutiveSuccesses = consecutiveSuccesses,
                    needsCalibration = needsCalibration,
                    pyramidEnabled = pyramidEnabled,
                    pyramidDropPercent = pyramidDropPercent,
                    restSeconds = restSeconds,
                    weightKg = weightKg
                )
            )
        }

        val parsedHistory: Map<String, DayRecord>? = if (root.has("history") && !root.isNull("history")) {
            val histObj = root.optJSONObject("history")
                ?: return JsonImportResult.Error("Поле \"history\" має бути JSON-об’єктом.")
            val map = mutableMapOf<String, DayRecord>()
            val keys = histObj.keys()
            while (keys.hasNext()) {
                val dateKey = keys.next()
                if (!DATE_REGEX.matches(dateKey)) {
                    return JsonImportResult.Error("Некоректна дата в history: \"$dateKey\" (очікується yyyy-MM-dd).")
                }
                val recObj = histObj.optJSONObject(dateKey) ?: continue
                map[dateKey] = parseDayRecord(dateKey, recObj)
            }
            map
        } else {
            null
        }

        val deloadUntil = if (root.has("deloadUntilDate") && !root.isNull("deloadUntilDate")) {
            val d = root.optString("deloadUntilDate", "").trim()
            if (DATE_REGEX.matches(d)) d else null
        } else null
        val deloadPercent = root.optInt("deloadPercent", 25).coerceIn(10, 50)

        val pauseStart = if (root.has("pauseStartDate") && !root.isNull("pauseStartDate")) {
            val d = root.optString("pauseStartDate", "").trim()
            if (DATE_REGEX.matches(d)) d else null
        } else null
        val pauseUntil = if (root.has("pauseUntilDate") && !root.isNull("pauseUntilDate")) {
            val d = root.optString("pauseUntilDate", "").trim()
            if (DATE_REGEX.matches(d)) d else null
        } else null
        val pauseReason = root.optString("pauseReason", "").trim()

        return JsonImportResult.Success(
            exercises = parsedExercises,
            history = parsedHistory,
            deloadUntilDate = deloadUntil,
            deloadPercent = deloadPercent,
            pauseStartDate = pauseStart,
            pauseUntilDate = pauseUntil,
            pauseReason = pauseReason
        )
    }

    private fun exerciseToJson(ex: Exercise): JSONObject {
        val obj = JSONObject()
        obj.put("id", ex.id)
        obj.put("name", ex.name)
        obj.put("note", ex.note)
        obj.put("type", ex.type.code)
        obj.put("enabled", ex.enabled)
        obj.put("days", JSONArray(ex.days.sorted()))
        obj.put("optionalDays", JSONArray(ex.optionalDays.sorted()))
        obj.put("reminderTime", ex.reminderTime)
        obj.put("reminderEnabled", ex.reminderEnabled)
        obj.put("comfortableMax", ex.comfortableMax)
        obj.put("startPercent", ex.startPercent)
        if (ex.directStartValue != null) {
            obj.put("directStartValue", ex.directStartValue)
        } else {
            obj.put("directStartValue", JSONObject.NULL)
        }
        obj.put("sets", ex.sets)
        obj.put("progressionStep", ex.progressionStep)
        obj.put("successStreakToProgress", ex.successStreakToProgress)
        obj.put("easyDayReductionPercent", ex.easyDayReductionPercent)
        obj.put("currentTarget", ex.currentTarget)
        obj.put("consecutiveSuccesses", ex.consecutiveSuccesses)
        obj.put("needsCalibration", ex.needsCalibration)
        obj.put("pyramidEnabled", ex.pyramidEnabled)
        obj.put("pyramidDropPercent", ex.pyramidDropPercent)
        obj.put("restSeconds", ex.restSeconds)
        if (ex.weightKg != null && ex.weightKg > 0.0) {
            obj.put("weightKg", ex.weightKg)
        }
        return obj
    }

    private fun dayRecordToJson(record: DayRecord): JSONObject {
        val obj = JSONObject()
        obj.put("globalEasyDay", record.globalEasyDay)
        if (record.isSkippedDay) obj.put("isSkippedDay", true)
        if (record.skipReason.isNotBlank()) obj.put("skipReason", record.skipReason)
        if (record.postponedIds.isNotEmpty()) {
            obj.put("postponedIds", JSONArray(record.postponedIds.sorted()))
        }
        if (record.rescheduledIds.isNotEmpty()) {
            obj.put("rescheduledIds", JSONArray(record.rescheduledIds.sorted()))
        }
        val arr = JSONArray()
        for (entry in record.entries.values) {
            val eObj = JSONObject()
            eObj.put("exerciseId", entry.exerciseId)
            eObj.put("exerciseName", entry.exerciseName)
            eObj.put("type", entry.type.code)
            eObj.put("plannedSets", entry.plannedSets)
            eObj.put("completedSets", entry.completedSets)
            eObj.put("normalTarget", entry.normalTarget)
            eObj.put("effectiveTarget", entry.effectiveTarget)
            eObj.put("isEasyDay", entry.isEasyDay)
            eObj.put("isOptional", entry.isOptional)
            eObj.put("isCalibration", entry.isCalibration)
            if (entry.calibratedMax != null) eObj.put("calibratedMax", entry.calibratedMax)
            eObj.put("pyramidEnabled", entry.pyramidEnabled)
            eObj.put("pyramidDropPercent", entry.pyramidDropPercent)
            if (entry.effortRating != null) eObj.put("effortRating", entry.effortRating)
            if (entry.weightKg != null && entry.weightKg > 0.0) eObj.put("weightKg", entry.weightKg)
            if (entry.userNote.isNotBlank()) eObj.put("userNote", entry.userNote)
            if (entry.isDeload) eObj.put("isDeload", true)
            eObj.put("progressionApplied", entry.progressionApplied)
            if (entry.preCompletionTarget != null) eObj.put("preCompletionTarget", entry.preCompletionTarget)
            if (entry.preCompletionStreak != null) eObj.put("preCompletionStreak", entry.preCompletionStreak)
            if (entry.preCalibrationMax != null) eObj.put("preCalibrationMax", entry.preCalibrationMax)
            if (entry.upgradedToTarget != null) eObj.put("upgradedToTarget", entry.upgradedToTarget)
            arr.put(eObj)
        }
        obj.put("entries", arr)
        return obj
    }

    private fun parseDayRecord(dateKey: String, obj: JSONObject): DayRecord {
        val globalEasy = obj.optBoolean("globalEasyDay", false)
        val isSkippedDay = obj.optBoolean("isSkippedDay", false)
        val skipReason = obj.optString("skipReason", "").trim()
        val postponedIds = parseStringSet(obj.optJSONArray("postponedIds"))
        val rescheduledIds = parseStringSet(obj.optJSONArray("rescheduledIds"))
        val entriesMap = linkedMapOf<String, DailyExerciseEntry>()
        val arr = obj.optJSONArray("entries")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val exId = e.optString("exerciseId", "").trim()
                if (exId.isEmpty()) continue
                val type = ExerciseType.fromCode(e.optString("type", "REPS")) ?: ExerciseType.REPS
                val plannedSets = e.optInt("plannedSets", 1).coerceAtLeast(1)
                val completedSets = e.optInt("completedSets", 0).coerceIn(0, plannedSets)
                val normalTarget = e.optInt("normalTarget", 1).coerceAtLeast(1)
                val effectiveTarget = e.optInt("effectiveTarget", normalTarget).coerceAtLeast(1)
                val entryWeight = if (e.has("weightKg") && !e.isNull("weightKg")) {
                    val w = e.optDouble("weightKg", -1.0)
                    if (w > 0.0 && w <= 500.0) w else null
                } else null
                entriesMap[exId] = DailyExerciseEntry(
                    exerciseId = exId,
                    exerciseName = e.optString("exerciseName", exId),
                    type = type,
                    plannedSets = plannedSets,
                    completedSets = completedSets,
                    normalTarget = normalTarget,
                    effectiveTarget = effectiveTarget,
                    isEasyDay = e.optBoolean("isEasyDay", false),
                    isOptional = e.optBoolean("isOptional", false),
                    isCalibration = e.optBoolean("isCalibration", false),
                    calibratedMax = if (e.has("calibratedMax") && !e.isNull("calibratedMax")) e.optInt("calibratedMax") else null,
                    pyramidEnabled = e.optBoolean("pyramidEnabled", false),
                    pyramidDropPercent = e.optInt("pyramidDropPercent", 15).coerceIn(5, 40),
                    effortRating = if (e.has("effortRating") && !e.isNull("effortRating")) e.optString("effortRating") else null,
                    weightKg = entryWeight,
                    userNote = e.optString("userNote", "").trim(),
                    isDeload = e.optBoolean("isDeload", false),
                    progressionApplied = e.optBoolean("progressionApplied", false),
                    preCompletionTarget = if (e.has("preCompletionTarget") && !e.isNull("preCompletionTarget")) e.optInt("preCompletionTarget") else null,
                    preCompletionStreak = if (e.has("preCompletionStreak") && !e.isNull("preCompletionStreak")) e.optInt("preCompletionStreak") else null,
                    preCalibrationMax = if (e.has("preCalibrationMax") && !e.isNull("preCalibrationMax")) e.optInt("preCalibrationMax") else null,
                    upgradedToTarget = if (e.has("upgradedToTarget") && !e.isNull("upgradedToTarget")) e.optInt("upgradedToTarget") else null
                )
            }
        }
        return DayRecord(
            date = dateKey,
            globalEasyDay = globalEasy,
            entries = entriesMap,
            postponedIds = postponedIds,
            rescheduledIds = rescheduledIds,
            isSkippedDay = isSkippedDay,
            skipReason = skipReason
        )
    }

    private fun parseStringSet(arr: JSONArray?): Set<String> {
        if (arr == null) return emptySet()
        val set = linkedSetOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) set.add(s)
        }
        return set
    }

    private fun parseDaySet(arr: JSONArray?, allowEmpty: Boolean): Pair<Set<Int>, String?> {
        if (arr == null) {
            return if (allowEmpty) emptySet<Int>() to null
            else emptySet<Int>() to "відсутній список днів тижня."
        }
        val result = linkedSetOf<Int>()
        for (i in 0 until arr.length()) {
            val raw = arr.opt(i)
            val day = when (raw) {
                is Int -> raw
                is Number -> raw.toInt()
                is String -> parseDayString(raw)
                else -> null
            }
            if (day == null || day !in 1..7) {
                return emptySet<Int>() to "некоректний день тижня \"$raw\" (очікується 1..7 або Пн..Нд)."
            }
            result.add(day)
        }
        return result to null
    }

    private fun parseDayString(raw: String): Int? {
        val s = raw.trim().lowercase()
        s.toIntOrNull()?.let { if (it in 1..7) return it }
        return when (s) {
            "mon", "monday", "пн", "понеділок" -> 1
            "tue", "tuesday", "вт", "вівторок" -> 2
            "wed", "wednesday", "ср", "середа" -> 3
            "thu", "thursday", "чт", "четвер" -> 4
            "fri", "friday", "пт", "п'ятниця", "п’ятниця" -> 5
            "sat", "saturday", "сб", "субота" -> 6
            "sun", "sunday", "нд", "неділя" -> 7
            else -> null
        }
    }

    private fun extractJsonPayload(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        // Strip markdown ```json ... ``` fenced block if user copied directly from an AI chat
        val fenceRegex = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        val match = fenceRegex.find(trimmed)
        if (match != null) {
            return match.groupValues[1].trim()
        }
        // Fallback: if surrounded by conversational text, extract from first '{' to last '}'
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return trimmed.substring(firstBrace, lastBrace + 1).trim()
        }
        return trimmed
    }

    private fun generateSlugId(name: String, index: Int): String {
        val cleaned = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        return if (cleaned.isNotEmpty()) "${cleaned}_${index + 1}" else "ex_${UUID.randomUUID().toString().take(8)}"
    }
}
