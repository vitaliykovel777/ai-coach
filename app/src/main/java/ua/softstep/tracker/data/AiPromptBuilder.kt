package ua.softstep.tracker.data

import ua.softstep.tracker.ui.I18n
import ua.softstep.tracker.ui.LocaleManager

object AiPromptBuilder {

    fun buildPrompt(): String {
        return when (LocaleManager.currentLang) {
            "uk" -> buildUkPrompt()
            else -> buildIntlPrompt(I18n.langNameForAi())
        }
    }

    private fun buildUkPrompt(): String = """
Ти — персональний тренер і помічник для Android-додатку «AI Тренер» (AI Coach).
Склади для мене персональний, реалістичний план тренувань і видай його у форматі валідного JSON, який я одразу імпортую в додаток.

=== ЩО ВМІЄ ДОДАТОК «AI ТРЕНЕР» ===
1. Філософія: м’яка, контрольована прогресія без різких стрибків навантаження (зазвичай 2–3 підходи).
2. Типи вправ ("type"): "REPS" (повторення), "SECONDS" (час у сек — автотаймер і секундомір), "CYCLES" (дихальні/спеціальні цикли).
3. "needsCalibration": true — перше виконання заміряє комфортний максимум і саме розраховує робочу норму (startPercent%).
4. "pyramidEnabled": true — спадні підходи (1-й найбільший, спад на "pyramidDropPercent"%), "restSeconds": 0..600 (відпочинок між підходами), "weightKg": null або число > 0 (додаткова вага в кг).
5. Розклад: "days" (1=Пн..7=Нд), "optionalDays" (бонусні дні або []), "reminderTime" ("HH:mm").

=== СУВОРІ ВИМОГИ ДО JSON ===
Поверни ОДИН чистий валідний JSON у блоці ```json ... ``` (без коментарів //):
- "schemaVersion": 2
- "exercises": масив об’єктів із полями: "id", "name", "note", "type", "enabled", "days", "optionalDays", "reminderTime", "reminderEnabled", "comfortableMax" (1..10000), "startPercent" (10..100), "directStartValue" (null або >0), "sets" (1..20), "progressionStep" (1..1000), "successStreakToProgress" (1..30), "easyDayReductionPercent" (5..70), "currentTarget" (>=1), "consecutiveSuccesses" (0), "needsCalibration", "pyramidEnabled", "pyramidDropPercent" (5..40), "restSeconds" (0..600), "weightKg" (null або >0).

=== ІНСТРУКЦІЯ ===
Якщо я нижче не заповнив дані — постав 4–5 коротких запитань (ціль, рівень, інвентар, зручні дні/час, обмеження), а після відповідей згенеруй готовий JSON.

=== МОЇ ДАНІ ===
- Ціль: 
- Рівень: 
- Інвентар: 
- Дні та час: 
- Обмеження / побажання: 
""".trimIndent()

    private fun buildIntlPrompt(langReq: String): String = """
You are a personal fitness coach and assistant for the Android app "AI Coach".
Create a personalized, realistic workout plan for me and output it as valid JSON that I can import directly into the app.
Please communicate with me $langReq (and write exercise names and short form cues $langReq).

=== WHAT THE "AI COACH" APP SUPPORTS ===
1. Philosophy: gentle, controlled progression without sudden spikes (usually 2–3 sets).
2. Exercise types ("type"): "REPS", "SECONDS" (auto countdown timer & stopwatch), "CYCLES".
3. "needsCalibration": true — on the first session the app asks for a comfortable max, counts it for that day, and calculates the working target as startPercent%.
4. "pyramidEnabled": true — descending sets (1st set largest, dropping by "pyramidDropPercent"%), "restSeconds": 0..600 (rest timer between sets), "weightKg": null or number > 0 (optional added load in kg).
5. Schedule: "days" (1=Mon..7=Sun), "optionalDays" (bonus days or []), "reminderTime" ("HH:mm").

=== STRICT JSON SCHEMA ===
Return ONE clean valid JSON block inside ```json ... ``` (no // comments):
- "schemaVersion": 2
- "exercises": array of objects with fields:
  "id" (latin slug), "name", "note" (1–2 sentence form cue), "type" ("REPS"|"SECONDS"|"CYCLES"), "enabled": true,
  "days": [1..7], "optionalDays": [], "reminderTime": "HH:mm", "reminderEnabled": true,
  "comfortableMax": 1..10000, "startPercent": 65, "directStartValue": null, "sets": 3,
  "progressionStep": 1, "successStreakToProgress": 2, "easyDayReductionPercent": 25,
  "currentTarget": 10, "consecutiveSuccesses": 0, "needsCalibration": true,
  "pyramidEnabled": false, "pyramidDropPercent": 15, "restSeconds": 90, "weightKg": null

=== INSTRUCTIONS ===
If I haven't filled out my details below yet, first ask me 4–5 short questions (goal, level, equipment, preferred days/time, injuries/limits), then generate the JSON.

=== MY DETAILS ===
- Goal: 
- Level: 
- Equipment: 
- Days & time: 
- Limits / notes: 
""".trimIndent()
}
