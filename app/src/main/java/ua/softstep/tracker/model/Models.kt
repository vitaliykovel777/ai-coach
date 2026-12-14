package ua.softstep.tracker.model

import ua.softstep.tracker.ui.I18n
import ua.softstep.tracker.ui.LocaleManager
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt

enum class ExerciseType(
    val code: String,
    val isTimed: Boolean
) {
    REPS("REPS", false),
    SECONDS("SECONDS", true),
    CYCLES("CYCLES", false);

    val labelUa: String
        get() = when (this) {
            REPS -> I18n.tr("Повторення", "Reps", "Powtórzenia", "Wiederholungen", "Repeticiones", "Repetições")
            SECONDS -> I18n.tr("Секунди", "Seconds", "Sekundy", "Sekunden", "Segundos", "Segundos")
            CYCLES -> I18n.tr("Цикли", "Cycles", "Cykle", "Zyklen", "Ciclos", "Ciclos")
        }

    val unitShortUa: String
        get() = when (this) {
            REPS -> I18n.tr("повт.", "reps", "powt.", "Wdh.", "reps", "reps")
            SECONDS -> I18n.tr("сек", "sec", "sek", "Sek", "seg", "seg")
            CYCLES -> I18n.tr("циклів", "cycles", "cykli", "Zyklen", "ciclos", "ciclos")
        }

    companion object {
        fun fromCode(raw: String?): ExerciseType? {
            if (raw == null) return null
            return when (raw.trim().uppercase()) {
                "REPS", "REP", "REPETITIONS", "COUNT", "ПОВТОРЕННЯ", "ПОВТ", "POWT", "WDH", "REPETICIONES", "REPETIÇÕES" -> REPS
                "SECONDS", "SECOND", "SEC", "SECS", "TIME", "TIMED", "DURATION", "HOLD", "СЕКУНДИ", "СЕК", "SEK", "SEG", "SEGUNDOS" -> SECONDS
                "CYCLES", "CYCLE", "ЦИКЛИ", "CYKLE", "ZYKLEN", "CICLOS" -> CYCLES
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
            val secUnit = type.unitShortUa
            val minUnit = I18n.tr("хв", "min", "min", "Min", "min", "min")
            if (value >= 60 && value % 60 == 0) {
                val mins = value / 60
                "$value $secUnit ($mins $minUnit)"
            } else {
                "$value $secUnit"
            }
        }
        ExerciseType.REPS -> "$value ${type.unitShortUa}"
        ExerciseType.CYCLES -> "$value ${type.unitShortUa}"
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
        val kgUnit = I18n.tr("кг", "kg", "kg", "kg", "kg", "kg")
        return " · ${formatWeightKg(w)} $kgUnit"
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
            name = I18n.tr("Підтягування", "Pull-ups", "Podciąganie", "Klimmzüge", "Dominadas", "Barra fixa"),
            note = I18n.tr(
                "Прямий хват. Тягнися грудьми до перекладини, опускайся плавно без ривків",
                "Overhand grip. Pull your chest toward the bar and lower slowly with control",
                "Nachwyt. Przyciągaj klatkę do drążka, opuszczaj się płynnie bez szarpania",
                "Obergriff. Ziehe die Brust zur Stange und senke dich langsam kontrolliert ab",
                "Agarre prono. Lleva el pecho hacia la barra y baja suavemente con control",
                "Pegada pronada. Puxe o peito em direção à barra e desça devagar com controle"
            ),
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
            name = I18n.tr("Відтискання", "Push-ups", "Pompki", "Liegestütze", "Flexiones", "Flexões"),
            note = I18n.tr(
                "Тіло в одній лінії, лікті під ~45° до корпусу. Опускайся під контролем",
                "Keep body in a straight line, elbows ~45° from torso. Lower under control",
                "Ciało w jednej linii, łokcie pod ~45° do tułowia. Opuszczaj się pod kontrolą",
                "Körper in einer Linie, Ellbogen ~45° zum Oberkörper. Kontrolliert absenken",
                "Cuerpo en línea recta, codos a ~45° del torso. Baja de forma controlada",
                "Corpo em linha reta, cotovelos a ~45° do tronco. Desça com controle"
            ),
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
            name = I18n.tr("Планка", "Plank", "Deska (Plank)", "Plank (Unterarmstütz)", "Plancha", "Prancha"),
            note = I18n.tr(
                "Упор на передпліччя. Підтягни живіт і сідниці, не прогинай поперек, дихай рівно",
                "On forearms. Brace core and glutes, keep lower back neutral, breathe steadily",
                "Podpór na przedramionach. Napnij brzuch i pośladki, nie zapadaj lędźwi, oddychaj równo",
                "Auf den Unterarmen. Bauch und Gesäß anspannen, kein Hohlkreuz, ruhig atmen",
                "Sobre los antebrazos. Activa abdomen y glúteos, espalda recta, respira tranquilo",
                "Apoio nos antebraços. Contraia abdômen e glúteos, mantenha a lombar firme e respire"
            ),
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
            name = I18n.tr("Присідання", "Squats", "Przysiady", "Kniebeugen", "Sentadillas", "Agachamentos"),
            note = I18n.tr(
                "Стопи на ширині плечей, коліна в напрямку носків, спина рівна, спускайся плавно",
                "Feet shoulder-width apart, knees track toes, straight back, descend smoothly",
                "Stopy na szerokość barków, kolana w kierunku palców, proste plecy, płynny ruch",
                "Füße schulterbreit, Knie Richtung Zehen, gerader Rücken, langsam absenken",
                "Pies al ancho de hombros, rodillas hacia las puntas, espalda recta, baja suave",
                "Pés na largura dos ombros, joelhos alinhados aos pés, costas retas, desça suavemente"
            ),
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
            name = I18n.tr("Місток", "Glute Bridge", "Mostek biodrowy", "Beckenheben", "Puente de glúteos", "Ponte de glúteos"),
            note = I18n.tr(
                "Лежачи на спині, зігни коліна. Підніми таз вгору, затримайся на 1–2 сек і плавно опусти",
                "Lie on your back, knees bent. Lift hips, pause 1–2 sec at the top, lower smoothly",
                "Leżąc na plecach zegnij kolana. Unieś biodra, zatrzymaj na 1–2 sek i płynnie opuść",
                "Rückenlage, Knie gebeugt. Hüfte anheben, oben 1–2 Sek halten und langsam senken",
                "Boca arriba con rodillas flexionadas. Eleva la cadera, pausa 1–2 seg y baja suave",
                "Deitado de costas com joelhos flexionados. Eleve o quadril, segure 1–2 seg e desça"
            ),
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
            name = I18n.tr("Підіймання ніг лежачи", "Lying Leg Raises", "Unoszenie nóg leżąc", "Beinheben liegend", "Elevación de piernas", "Elevação de pernas"),
            note = I18n.tr(
                "Лежачи на спині, притисни поперек до підлоги. Плавно піднімай і опускай ноги",
                "Lie on your back, press lower back into the floor. Raise and lower legs slowly",
                "Leżąc na plecach dociśnij lędźwia do podłogi. Płynnie unoś i opuszczaj nogi",
                "In Rückenlage unteren Rücken auf den Boden drücken. Beine langsam heben und senken",
                "Boca arriba, pega la zona lumbar al suelo. Sube y baja las piernas con control",
                "Deitado de costas, pressione a lombar no chão. Eleve e abaixe as pernas devagar"
            ),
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
            name = I18n.tr("Зворотні підтягування", "Chin-ups", "Podciąganie podchwytem", "Klimmzüge Untergriff", "Dominadas supinas", "Barra supinada"),
            note = I18n.tr(
                "Хват долонями до себе на ширині плечей. Плавний підйом і повільне опускання",
                "Underhand shoulder-width grip. Smooth pull up and slow controlled descent",
                "Podchwyt na szerokość barków. Płynne podciągnięcie i powolne opuszczanie",
                "Schulterbreiter Untergriff. Ruhig hochziehen und langsam kontrolliert ablassen",
                "Agarre supino al ancho de hombros. Sube fluido y baja lentamente con control",
                "Pegada supinada na largura dos ombros. Suba com fluidez e desça lentamente"
            ),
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
            name = I18n.tr("Широкі відтискання", "Wide Push-ups", "Szerokie pompki", "Breite Liegestütze", "Flexiones abiertas", "Flexões abertas"),
            note = I18n.tr(
                "Долоні ширше плечей, рух плавний. Не провалюй поперек, відчувай грудні м’язи",
                "Hands wider than shoulders, smooth tempo. Keep core tight and feel chest engagement",
                "Dłonie szerzej niż barki, płynny ruch. Trzymaj napięty brzuch i czuj pracę klatki",
                "Hände breiter als schulterbreit, ruhige Bewegung. Rumpf stabil halten",
                "Manos más anchas que los hombros, ritmo suave. Mantén firme el abdomen",
                "Mãos mais largas que os ombros, ritmo suave. Mantenha o abdômen firme"
            ),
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
            name = I18n.tr("Скручування", "Crunches", "Brzuszki", "Crunches", "Abdominales", "Abdominais"),
            note = I18n.tr(
                "Скручуй верх спини на видиху, поперек на підлозі. Не тягни себе руками за шию",
                "Curl upper back on exhale, lower back stays on floor. Don’t pull on your neck",
                "Unoś górną część pleców na wydechu, lędźwia na podłodze. Nie ciągnij za szyję",
                "Oberen Rücken beim Ausatmen einrollen, unterer Rücken bleibt am Boden. Nicht am Nacken ziehen",
                "Eleva la parte alta de la espalda al exhalar, lumbar apoyada. No tires del cuello",
                "Eleve a parte superior das costas ao expirar, lombar no chão. Não puxe o pescoço"
            ),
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
    val shortNames: Map<Int, String>
        get() = when (LocaleManager.currentLang) {
            "uk" -> mapOf(1 to "Пн", 2 to "Вт", 3 to "Ср", 4 to "Чт", 5 to "Пт", 6 to "Сб", 7 to "Нд")
            "pl" -> mapOf(1 to "Pn", 2 to "Wt", 3 to "Śr", 4 to "Cz", 5 to "Pt", 6 to "Sb", 7 to "Nd")
            "de" -> mapOf(1 to "Mo", 2 to "Di", 3 to "Mi", 4 to "Do", 5 to "Fr", 6 to "Sa", 7 to "So")
            "es" -> mapOf(1 to "Lun", 2 to "Mar", 3 to "Mié", 4 to "Jue", 5 to "Vie", 6 to "Sáb", 7 to "Dom")
            "pt" -> mapOf(1 to "Seg", 2 to "Ter", 3 to "Qua", 4 to "Qui", 5 to "Sex", 6 to "Sáb", 7 to "Dom")
            else -> mapOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun")
        }

    val fullNames: Map<Int, String>
        get() = when (LocaleManager.currentLang) {
            "uk" -> mapOf(1 to "Понеділок", 2 to "Вівторок", 3 to "Середа", 4 to "Четвер", 5 to "П’ятниця", 6 to "Субота", 7 to "Неділя")
            "pl" -> mapOf(1 to "Poniedziałek", 2 to "Wtorek", 3 to "Środa", 4 to "Czwartek", 5 to "Piątek", 6 to "Sobota", 7 to "Niedziela")
            "de" -> mapOf(1 to "Montag", 2 to "Dienstag", 3 to "Mittwoch", 4 to "Donnerstag", 5 to "Freitag", 6 to "Samstag", 7 to "Sonntag")
            "es" -> mapOf(1 to "Lunes", 2 to "Martes", 3 to "Miércoles", 4 to "Jueves", 5 to "Viernes", 6 to "Sábado", 7 to "Domingo")
            "pt" -> mapOf(1 to "Segunda-feira", 2 to "Terça-feira", 3 to "Quarta-feira", 4 to "Quinta-feira", 5 to "Sexta-feira", 6 to "Sábado", 7 to "Domingo")
            else -> mapOf(1 to "Monday", 2 to "Tuesday", 3 to "Wednesday", 4 to "Thursday", 5 to "Friday", 6 to "Saturday", 7 to "Sunday")
        }

    val monthNamesGenitive: Map<Int, String>
        get() = when (LocaleManager.currentLang) {
            "uk" -> mapOf(
                1 to "січня", 2 to "лютого", 3 to "березня", 4 to "квітня", 5 to "травня", 6 to "червня",
                7 to "липня", 8 to "серпня", 9 to "вересня", 10 to "жовтня", 11 to "листопада", 12 to "грудня"
            )
            "pl" -> mapOf(
                1 to "stycznia", 2 to "lutego", 3 to "marca", 4 to "kwietnia", 5 to "maja", 6 to "czerwca",
                7 to "lipca", 8 to "sierpnia", 9 to "września", 10 to "października", 11 to "listopada", 12 to "grudnia"
            )
            "de" -> mapOf(
                1 to "Januar", 2 to "Februar", 3 to "März", 4 to "April", 5 to "Mai", 6 to "Juni",
                7 to "Juli", 8 to "August", 9 to "September", 10 to "Oktober", 11 to "November", 12 to "Dezember"
            )
            "es" -> mapOf(
                1 to "enero", 2 to "febrero", 3 to "marzo", 4 to "abril", 5 to "mayo", 6 to "junio",
                7 to "julio", 8 to "agosto", 9 to "septiembre", 10 to "octubre", 11 to "noviembre", 12 to "diciembre"
            )
            "pt" -> mapOf(
                1 to "janeiro", 2 to "fevereiro", 3 to "março", 4 to "abril", 5 to "maio", 6 to "junho",
                7 to "julho", 8 to "agosto", 9 to "setembro", 10 to "outubro", 11 to "novembro", 12 to "dezembro"
            )
            else -> mapOf(
                1 to "January", 2 to "February", 3 to "March", 4 to "April", 5 to "May", 6 to "June",
                7 to "July", 8 to "August", 9 to "September", 10 to "October", 11 to "November", 12 to "December"
            )
        }

    val monthNamesNominative: Map<Int, String>
        get() = when (LocaleManager.currentLang) {
            "uk" -> mapOf(
                1 to "Січень", 2 to "Лютий", 3 to "Березень", 4 to "Квітень", 5 to "Травень", 6 to "Червень",
                7 to "Липень", 8 to "Серпень", 9 to "Вересень", 10 to "Жовтень", 11 to "Листопад", 12 to "Грудень"
            )
            "pl" -> mapOf(
                1 to "Styczeń", 2 to "Luty", 3 to "Marzec", 4 to "Kwiecień", 5 to "Maj", 6 to "Czerwiec",
                7 to "Lipiec", 8 to "Sierpień", 9 to "Wrzesień", 10 to "Październik", 11 to "Listopad", 12 to "Grudzień"
            )
            "de" -> mapOf(
                1 to "Januar", 2 to "Februar", 3 to "März", 4 to "April", 5 to "Mai", 6 to "Juni",
                7 to "Juli", 8 to "August", 9 to "September", 10 to "Oktober", 11 to "November", 12 to "Dezember"
            )
            "es" -> mapOf(
                1 to "Enero", 2 to "Febrero", 3 to "Marzo", 4 to "Abril", 5 to "Mayo", 6 to "Junio",
                7 to "Julio", 8 to "Agosto", 9 to "Septiembre", 10 to "Octubre", 11 to "Noviembre", 12 to "Diciembre"
            )
            "pt" -> mapOf(
                1 to "Janeiro", 2 to "Fevereiro", 3 to "Março", 4 to "Abril", 5 to "Maio", 6 to "Junho",
                7 to "Julho", 8 to "Agosto", 9 to "Setembro", 10 to "Outubro", 11 to "Novembro", 12 to "Dezembro"
            )
            else -> mapOf(
                1 to "January", 2 to "February", 3 to "March", 4 to "April", 5 to "May", 6 to "June",
                7 to "July", 8 to "August", 9 to "September", 10 to "October", 11 to "November", 12 to "December"
            )
        }

    fun formatDateFull(date: LocalDate): String {
        val dow = fullNames[date.dayOfWeek.value] ?: ""
        val month = monthNamesGenitive[date.monthValue] ?: ""
        return when (LocaleManager.currentLang) {
            "de" -> "$dow, ${date.dayOfMonth}. $month"
            "es", "pt" -> "$dow, ${date.dayOfMonth} de $month"
            "en" -> "$dow, $month ${date.dayOfMonth}"
            else -> "$dow, ${date.dayOfMonth} $month"
        }
    }

    fun formatDaysCompact(days: Set<Int>, optionalDays: Set<Int>): String {
        val everyday = I18n.tr("Щодня", "Every day", "Codziennie", "Täglich", "Cada día", "Todos os dias")
        val optPrefix = I18n.tr("опц. ", "opt. ", "opc. ", "opt. ", "opc. ", "opc. ")
        val noDays = I18n.tr("Дні не обрано", "No days selected", "Nie wybrano dni", "Keine Tage gewählt", "Sin días", "Sem dias")
        val names = shortNames
        val mainStr = if (days.size == 7) {
            everyday
        } else {
            days.sorted().mapNotNull { names[it] }.joinToString(", ")
        }
        val optOnly = optionalDays.filter { !days.contains(it) }.sorted()
        val optStr = if (optOnly.isNotEmpty()) {
            optPrefix + optOnly.mapNotNull { names[it] }.joinToString(", ")
        } else {
            ""
        }
        return when {
            mainStr.isNotEmpty() && optStr.isNotEmpty() -> "$mainStr · $optStr"
            mainStr.isNotEmpty() -> mainStr
            optStr.isNotEmpty() -> optStr
            else -> noDays
        }
    }
}
