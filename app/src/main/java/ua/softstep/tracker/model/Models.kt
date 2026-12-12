package ua.softstep.tracker.model

import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt

enum class ExerciseType(
    val code: String,
    val labelUa: String,
    val unitShortUa: String,
    val isTimed: Boolean
) {
    REPS("REPS", "Повторення", "повт.", false),
    SECONDS("SECONDS", "Секунди", "сек", true),
    CYCLES("CYCLES", "Цикли", "циклів", false);

    companion object {
        fun fromCode(raw: String?): ExerciseType? {
            if (raw == null) return null
            return when (raw.trim().uppercase()) {
                "REPS", "REP", "ПОВТОРЕННЯ" -> REPS
                "SECONDS", "SEC", "TIME", "СЕКУНДИ" -> SECONDS
                "CYCLES", "CYCLE", "ЦИКЛИ" -> CYCLES
                else -> null
            }
        }
    }
}

data class Exercise(
    val id: String,
    val name: String,
    val note: String = "",
    val type: ExerciseType = ExerciseType.REPS,
    val enabled: Boolean = true,
    /** ISO day-of-week values: 1 (Mon) .. 7 (Sun) */
    val days: Set<Int> = setOf(1),
    /** Optional ISO day-of-week values (e.g., Saturday = 6) */
    val optionalDays: Set<Int> = emptySet(),
    /** Format HH:mm */
    val reminderTime: String = "18:00",
    val reminderEnabled: Boolean = true,
    val comfortableMax: Int = 10,
    val startPercent: Int = 65,
    /** If set (> 0), overrides percentage calculation for starting norm */
    val directStartValue: Int? = null,
    val sets: Int = 2,
    val progressionStep: Int = 1,
    val successStreakToProgress: Int = 2,
    val easyDayReductionPercent: Int = 25,
    val currentTarget: Int = calculateStartTarget(10, 65, null),
    val consecutiveSuccesses: Int = 0,
    val needsCalibration: Boolean = false,
    val pyramidEnabled: Boolean = false,
    val pyramidDropPercent: Int = 15,
    val restSeconds: Int = 90,
    /** Optional additional load in kilograms (e.g. dumbbells, kettlebell, backpack). Null or <=0 means bodyweight. */
    val weightKg: Double? = null
) {
    fun computedStartTarget(): Int = calculateStartTarget(comfortableMax, startPercent, directStartValue)

    fun easyTarget(baseTarget: Int = currentTarget): Int {
        val factor = (100 - easyDayReductionPercent.coerceIn(5, 70)) / 100.0
        val reduced = (baseTarget * factor).roundToInt()
        return max(1, minOf(baseTarget, reduced))
    }

    /**
     * Target value for a specific 1-based set number (supports straight sets or descending pyramid).
     */
    fun targetForSet(
        baseTarget: Int = currentTarget,
        setNumber: Int = 1,
        usePyramid: Boolean = pyramidEnabled,
        dropPercent: Int = pyramidDropPercent
    ): Int {
        val safeBase = max(1, baseTarget)
        if (!usePyramid || setNumber <= 1) return safeBase
        val drop = dropPercent.coerceIn(5, 40)
        var value = safeBase
        for (idx in 2..setNumber) {
            val factor = (1.0 - (idx - 1) * (drop / 100.0)).coerceAtLeast(0.35)
            val candidate = max(1, (safeBase * factor).roundToInt())
            // Keep descending monotonic and drop by at least 1 when value > 1
            value = if (value > 1) minOf(value - 1, candidate) else 1
        }
        return max(1, value)
    }

    fun setTargets(
        baseTarget: Int = currentTarget,
        setCount: Int = sets,
        usePyramid: Boolean = pyramidEnabled,
        dropPercent: Int = pyramidDropPercent
    ): List<Int> {
        val count = max(1, setCount)
        return (1..count).map { s -> targetForSet(baseTarget, s, usePyramid, dropPercent) }
    }

    fun totalVolume(
        baseTarget: Int = currentTarget,
        completedSets: Int,
        usePyramid: Boolean = pyramidEnabled,
        dropPercent: Int = pyramidDropPercent
    ): Int {
        if (completedSets <= 0) return 0
        return (1..completedSets).sumOf { s -> targetForSet(baseTarget, s, usePyramid, dropPercent) }
    }

    fun isRequiredOn(dayOfWeekIso: Int): Boolean = enabled && days.contains(dayOfWeekIso)

    fun isOptionalOn(dayOfWeekIso: Int): Boolean =
        enabled && optionalDays.contains(dayOfWeekIso) && !days.contains(dayOfWeekIso)

    fun isScheduledOn(dayOfWeekIso: Int): Boolean =
        isRequiredOn(dayOfWeekIso) || isOptionalOn(dayOfWeekIso)

    fun formatValue(value: Int): String = when (type) {
        ExerciseType.SECONDS -> {
            if (value >= 60 && value % 60 == 0) {
                val mins = value / 60
                "$value сек ($mins хв)"
            } else {
                "$value сек"
            }
        }
        ExerciseType.REPS -> "$value повт."
        ExerciseType.CYCLES -> "$value циклів"
    }

    fun formatNorm(
        targetValue: Int = currentTarget,
        setCount: Int = sets,
        usePyramid: Boolean = pyramidEnabled,
        dropPercent: Int = pyramidDropPercent
    ): String {
        val unitShort = type.unitShortUa
        if (usePyramid && setCount > 1) {
            val list = setTargets(targetValue, setCount, true, dropPercent)
            return "${list.joinToString("–")} $unitShort"
        }
        return "$setCount × $targetValue $unitShort"
    }

    fun formatWeightSuffix(overrideWeightKg: Double? = weightKg): String {
        val w = overrideWeightKg ?: return ""
        if (w <= 0.0) return ""
        return " · ${formatWeightKg(w)} кг"
    }

    fun formatNormWithWeight(
        targetValue: Int = currentTarget,
        setCount: Int = sets,
        usePyramid: Boolean = pyramidEnabled,
        dropPercent: Int = pyramidDropPercent,
        overrideWeightKg: Double? = weightKg
    ): String = formatNorm(targetValue, setCount, usePyramid, dropPercent) + formatWeightSuffix(overrideWeightKg)

    companion object {
        fun formatWeightKg(kg: Double): String {
            val rounded = (kg * 10.0).roundToInt() / 10.0
            return if (rounded == rounded.toLong().toDouble()) {
                rounded.toLong().toString()
            } else {
                rounded.toString()
            }
        }

        fun calculateStartTarget(comfortableMax: Int, startPercent: Int, directStartValue: Int?): Int {
            if (directStartValue != null && directStartValue > 0) {
                return directStartValue
            }
            val safeMax = max(1, comfortableMax)
            val safePct = startPercent.coerceIn(10, 100)
            return max(1, (safeMax * (safePct / 100.0)).roundToInt())
        }
    }
}

data class DailyExerciseEntry(
    val exerciseId: String,
    val exerciseName: String,
    val type: ExerciseType,
    val plannedSets: Int,
    val completedSets: Int,
    val normalTarget: Int,
    val effectiveTarget: Int,
    val isEasyDay: Boolean = false,
    val isOptional: Boolean = false,
    val isCalibration: Boolean = false,
    val calibratedMax: Int? = null,
    val pyramidEnabled: Boolean = false,
    val pyramidDropPercent: Int = 15,
    val effortRating: String? = null, // "EASY", "COMFORTABLE", "HARD"
    val weightKg: Double? = null,
    val userNote: String = "",
    val isDeload: Boolean = false,
    val progressionApplied: Boolean = false,
    val preCompletionTarget: Int? = null,
    val preCompletionStreak: Int? = null,
    val preCalibrationMax: Int? = null,
    val upgradedToTarget: Int? = null
) {
    val isCompleted: Boolean
        get() = completedSets >= plannedSets && plannedSets > 0

    val isPartial: Boolean
        get() = completedSets in 1 until plannedSets
}

data class DayRecord(
    val date: String, // ISO-8601 yyyy-MM-dd
    val globalEasyDay: Boolean = false,
    val entries: Map<String, DailyExerciseEntry> = emptyMap(),
    /** Exercise IDs postponed from this date to another day (not counted as missed). */
    val postponedIds: Set<String> = emptySet(),
    /** Exercise IDs moved onto this date from a previous day. */
    val rescheduledIds: Set<String> = emptySet(),
    /** True when user explicitly chose to skip this day (no missed penalty). */
    val isSkippedDay: Boolean = false,
    val skipReason: String = ""
)

enum class CalendarDayStatus {
    COMPLETED_ALL,      // All planned required exercises done normally
    PARTIAL_OR_EASY,    // Partially completed or completed in Easy Day / Rollback mode
    MISSED,             // Past day with planned required exercises and 0 done
    REST,               // No required exercises scheduled
    FUTURE_PLANNED      // Future day with planned exercises
}

data class CalendarDayDetailItem(
    val exerciseId: String,
    val name: String,
    val type: ExerciseType,
    val plannedSets: Int,
    val completedSets: Int,
    val targetValue: Int,
    val normalTarget: Int,
    val isEasyDay: Boolean,
    val isOptional: Boolean,
    val isCalibration: Boolean = false,
    val isDeload: Boolean = false,
    val weightKg: Double? = null,
    val userNote: String = "",
    val effortRating: String? = null,
    val isFuture: Boolean
)

data class AppData(
    val schemaVersion: Int = 2,
    val exercises: List<Exercise> = emptyList(),
    val history: Map<String, DayRecord> = emptyMap(),
    /** Inclusive end date (yyyy-MM-dd) of an active Deload recovery week, or null if inactive. */
    val deloadUntilDate: String? = null,
    val deloadPercent: Int = 25,
    /** Inclusive multi-day training pause range + reason. */
    val pauseStartDate: String? = null,
    val pauseUntilDate: String? = null,
    val pauseReason: String = ""
) {
    fun isDeloadActiveOn(date: LocalDate = LocalDate.now()): Boolean {
        val raw = deloadUntilDate ?: return false
        return try {
            !date.isAfter(LocalDate.parse(raw))
        } catch (_: Exception) {
            false
        }
    }

    fun isPausedOn(date: LocalDate = LocalDate.now()): Boolean {
        val untilRaw = pauseUntilDate ?: return false
        return try {
            val until = LocalDate.parse(untilRaw)
            if (date.isAfter(until)) return false
            val startRaw = pauseStartDate
            if (!startRaw.isNullOrBlank()) {
                val start = LocalDate.parse(startRaw)
                if (date.isBefore(start)) return false
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}

enum class ImportMode {
    PLAN_ONLY,
    OVERWRITE_ALL
}

object DefaultPlan {
    val legacyNotesV1: Map<String, String> = mapOf(
        "pull_ups" to "Спокійний темп, повна амплітуда",
        "push_ups" to "Контрольований рух без ривків",
        "plank" to "Рівна спина, спокійне дихання",
        "squats" to "Помірна глибина, без поспіху",
        "glute_bridge" to "Повторення з паузою у верхній точці (1–2 сек)",
        "lying_leg_raises" to "Поперек притиснутий до підлоги",
        "chin_ups" to "Зворотний хват, плавне опускання",
        "wide_push_ups" to "Широка постановка рук, м’яка амплітуда",
        "crunches" to "Без ривків шиєю, видих на підйомі"
    )

    fun createExercises(): List<Exercise> = listOf(
        Exercise(
            id = "pull_ups",
            name = "Підтягування",
            note = "Прямий хват. Тягнися грудьми до перекладини, опускайся плавно без ривків",
            type = ExerciseType.REPS,
            enabled = true,
            days = setOf(1),
            optionalDays = setOf(6),
            reminderTime = "18:00",
            reminderEnabled = true,
            comfortableMax = 6,
            startPercent = 65,
            directStartValue = null,
            sets = 2,
            progressionStep = 1,
            successStreakToProgress = 2,
            easyDayReductionPercent = 25,
            currentTarget = Exercise.calculateStartTarget(6, 65, null),
            consecutiveSuccesses = 0,
            restSeconds = 120
        ),
        Exercise(
            id = "push_ups",
            name = "Відтискання",
            note = "Тіло в одній лінії, лікті під ~45° до корпусу. Опускайся під контролем",
            type = ExerciseType.REPS,
            enabled = true,
            days = setOf(1),
            optionalDays = setOf(6),
            reminderTime = "18:10",
            reminderEnabled = true,
            comfortableMax = 20,
            startPercent = 65,
            directStartValue = null,
            sets = 3,
            progressionStep = 1,
            successStreakToProgress = 2,
            easyDayReductionPercent = 25,
            currentTarget = Exercise.calculateStartTarget(20, 65, null),
            consecutiveSuccesses = 0,
            restSeconds = 120
        ),
        Exercise(
            id = "plank",
            name = "Планка",
            note = "Упор на передпліччя. Підтягни живіт і сідниці, не прогинай поперек, дихай рівно",
            type = ExerciseType.SECONDS,
            enabled = true,
            days = setOf(1, 5),
            optionalDays = emptySet(),
            reminderTime = "18:20",
            reminderEnabled = true,
            comfortableMax = 60,
            startPercent = 65,
            directStartValue = null,
            sets = 2,
            progressionStep = 5,
            successStreakToProgress = 2,
            easyDayReductionPercent = 25,
            currentTarget = Exercise.calculateStartTarget(60, 65, null),
            consecutiveSuccesses = 0,
            restSeconds = 90
        ),
        Exercise(
            id = "squats",
            name = "Присідання",
            note = "Стопи на ширині плечей, коліна в напрямку носків, спина рівна, спускайся плавно",
            type = ExerciseType.REPS,
            enabled = true,
            days = setOf(2, 5),
            optionalDays = emptySet(),
            reminderTime = "18:00",
            reminderEnabled = true,
            comfortableMax = 30,
            startPercent = 65,
            directStartValue = null,
            sets = 3,
            progressionStep = 2,
            successStreakToProgress = 2,
            easyDayReductionPercent = 25,
            currentTarget = Exercise.calculateStartTarget(30, 65, null),
            consecutiveSuccesses = 0,
            restSeconds = 120
        ),
        Exercise(
            id = "glute_bridge",
            name = "Місток",
            note = "Лежачи на спині, зігни коліна. Підніми таз вгору, затримайся на 1–2 сек і плавно опусти",
            type = ExerciseType.REPS,
            enabled = true,
            days = setOf(2, 5),
            optionalDays = setOf(6),
            reminderTime = "18:10",
            reminderEnabled = true,
            comfortableMax = 15,
            startPercent = 65,
            directStartValue = null,
            sets = 3,
            progressionStep = 1,
            successStreakToProgress = 2,
            easyDayReductionPercent = 25,
            currentTarget = Exercise.calculateStartTarget(15, 65, null),
            consecutiveSuccesses = 0,
            restSeconds = 90
        ),
        Exercise(
            id = "lying_leg_raises",
            name = "Підіймання ніг лежачи",
            note = "Лежачи на спині, притисни поперек до підлоги. Плавно піднімай і опускай ноги",
            type = ExerciseType.REPS,
            enabled = true,
            days = setOf(2),
            optionalDays = setOf(6),
            reminderTime = "18:20",
            reminderEnabled = true,
            comfortableMax = 15,
            startPercent = 65,
            directStartValue = null,
            sets = 2,
            progressionStep = 1,
            successStreakToProgress = 2,
            easyDayReductionPercent = 25,
            currentTarget = Exercise.calculateStartTarget(15, 65, null),
            consecutiveSuccesses = 0,
            restSeconds = 90
        ),
        Exercise(
            id = "chin_ups",
            name = "Зворотні підтягування",
            note = "Хват долонями до себе на ширині плечей. Плавний підйом і повільне опускання",
            type = ExerciseType.REPS,
            enabled = true,
            days = setOf(4),
            optionalDays = setOf(6),
            reminderTime = "18:00",
            reminderEnabled = true,
            comfortableMax = 6,
            startPercent = 65,
            directStartValue = null,
            sets = 2,
            progressionStep = 1,
            successStreakToProgress = 2,
            easyDayReductionPercent = 25,
            currentTarget = Exercise.calculateStartTarget(6, 65, null),
            consecutiveSuccesses = 0,
            restSeconds = 120
        ),
        Exercise(
            id = "wide_push_ups",
            name = "Широкі відтискання",
            note = "Долоні ширше плечей, рух плавний. Не провалюй поперек, відчувай грудні м’язи",
            type = ExerciseType.REPS,
            enabled = true,
            days = setOf(4),
            optionalDays = setOf(6),
            reminderTime = "18:10",
            reminderEnabled = true,
            comfortableMax = 18,
            startPercent = 65,
            directStartValue = null,
            sets = 3,
            progressionStep = 1,
            successStreakToProgress = 2,
            easyDayReductionPercent = 25,
            currentTarget = Exercise.calculateStartTarget(18, 65, null),
            consecutiveSuccesses = 0,
            restSeconds = 120
        ),
        Exercise(
            id = "crunches",
            name = "Скручування",
            note = "Скручуй верх спини на видиху, поперек на підлозі. Не тягни себе руками за шию",
            type = ExerciseType.REPS,
            enabled = true,
            days = setOf(4),
            optionalDays = setOf(6),
            reminderTime = "18:20",
            reminderEnabled = true,
            comfortableMax = 20,
            startPercent = 65,
            directStartValue = null,
            sets = 3,
            progressionStep = 1,
            successStreakToProgress = 2,
            easyDayReductionPercent = 25,
            currentTarget = Exercise.calculateStartTarget(20, 65, null),
            consecutiveSuccesses = 0,
            restSeconds = 90
        )
    )
}

object DayNamesUa {
    val shortNames = mapOf(
        1 to "Пн",
        2 to "Вт",
        3 to "Ср",
        4 to "Чт",
        5 to "Пт",
        6 to "Сб",
        7 to "Нд"
    )

    val fullNames = mapOf(
        1 to "Понеділок",
        2 to "Вівторок",
        3 to "Середа",
        4 to "Четвер",
        5 to "П’ятниця",
        6 to "Субота",
        7 to "Неділя"
    )

    val monthNamesGenitive = mapOf(
        1 to "січня",
        2 to "лютого",
        3 to "березня",
        4 to "квітня",
        5 to "травня",
        6 to "червня",
        7 to "липня",
        8 to "серпня",
        9 to "вересня",
        10 to "жовтня",
        11 to "листопада",
        12 to "грудня"
    )

    val monthNamesNominative = mapOf(
        1 to "Січень",
        2 to "Лютий",
        3 to "Березень",
        4 to "Квітень",
        5 to "Травень",
        6 to "Червень",
        7 to "Липень",
        8 to "Серпень",
        9 to "Вересень",
        10 to "Жовтень",
        11 to "Листопад",
        12 to "Грудень"
    )

    fun formatDateFull(date: LocalDate): String {
        val dow = fullNames[date.dayOfWeek.value] ?: ""
        val month = monthNamesGenitive[date.monthValue] ?: ""
        return "$dow, ${date.dayOfMonth} $month"
    }

    fun formatDaysCompact(days: Set<Int>, optionalDays: Set<Int>): String {
        val mainStr = if (days.size == 7) {
            "Щодня"
        } else {
            days.sorted().mapNotNull { shortNames[it] }.joinToString(", ")
        }
        val optOnly = optionalDays.filter { !days.contains(it) }.sorted()
        val optStr = if (optOnly.isNotEmpty()) {
            "опц. " + optOnly.mapNotNull { shortNames[it] }.joinToString(", ")
        } else {
            ""
        }
        return when {
            mainStr.isNotEmpty() && optStr.isNotEmpty() -> "$mainStr · $optStr"
            mainStr.isNotEmpty() -> mainStr
            optStr.isNotEmpty() -> optStr
            else -> "Дні не обрано"
        }
    }
}
