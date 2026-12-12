package ua.softstep.tracker.ai

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import ua.softstep.tracker.data.AppRepository
import ua.softstep.tracker.data.JsonCodec
import ua.softstep.tracker.data.JsonImportResult
import ua.softstep.tracker.model.DayNamesUa
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.util.concurrent.Executors

sealed class GeminiResult {
    data class Success(val replyText: String, val usedModelId: String = "") : GeminiResult()
    data class Error(val message: String) : GeminiResult()
}

sealed class GeminiModelsResult {
    data class Success(val models: List<GeminiModelOption>) : GeminiModelsResult()
    data class Error(val message: String) : GeminiModelsResult()
}

object GeminiClient {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private data class HttpCallResult(
        val code: Int,
        val replyText: String?,
        val errorMessage: String?
    )

    fun sendChat(
        context: Context,
        repository: AppRepository,
        history: List<ChatMessage>,
        callback: (GeminiResult) -> Unit
    ) {
        val appCtx = context.applicationContext
        val apiKey = GeminiConfig.getApiKey(appCtx)
        if (apiKey.isBlank()) {
            mainHandler.post { callback(GeminiResult.Error("API-ключ Gemini не налаштовано. Додайте його в Налаштуваннях.")) }
            return
        }
        val systemPrompt = buildSystemInstruction(repository)

        executor.execute {
            val result = executeAutoModel(
                context = appCtx,
                apiKey = apiKey,
                systemInstruction = systemPrompt,
                messages = history.takeLast(16),
                forceRefreshModels = false
            )
            mainHandler.post { callback(result) }
        }
    }

    fun testConnection(context: Context, apiKeyOverride: String? = null, callback: (GeminiResult) -> Unit) {
        val appCtx = context.applicationContext
        val key = (apiKeyOverride ?: GeminiConfig.getApiKey(appCtx)).trim()
        if (key.isBlank()) {
            mainHandler.post { callback(GeminiResult.Error("Введіть API-ключ для перевірки.")) }
            return
        }
        val testMessages = listOf(ChatMessage("user", "Відповідай одним словом українською: Працює"))
        executor.execute {
            val result = executeAutoModel(
                context = appCtx,
                apiKey = key,
                systemInstruction = "Ти помічник фітнес-додатку.",
                messages = testMessages,
                forceRefreshModels = true
            )
            mainHandler.post { callback(result) }
        }
    }

    /**
     * Checks if a Gemini response contains a valid SoftStep JSON plan that can be imported in 1 tap.
     */
    fun extractValidPlanJson(replyText: String): String? {
        if (!replyText.contains("\"exercises\"")) return null
        val parsed = JsonCodec.parseImportJson(replyText, allowEmptyExercises = false)
        return if (parsed is JsonImportResult.Success) replyText else null
    }

    /**
     * Automatically selects the best working free-tier-friendly Gemini model.
     * Transparently falls back to other available Flash / Flash-Lite models on 404 or 429 quota limits.
     */
    private fun executeAutoModel(
        context: Context,
        apiKey: String,
        systemInstruction: String,
        messages: List<ChatMessage>,
        forceRefreshModels: Boolean
    ): GeminiResult {
        val candidates = LinkedHashSet<String>()
        val resolved = GeminiConfig.getResolvedAutoModelId(context)
        if (resolved.isNotBlank() && !forceRefreshModels) {
            candidates.add(resolved)
        }

        var refreshedLive = false
        if (forceRefreshModels || candidates.isEmpty()) {
            val live = fetchAvailableModelsSync(apiKey)
            refreshedLive = true
            when (live) {
                is GeminiModelsResult.Success -> {
                    GeminiConfig.saveCachedModels(context, live.models)
                    for (m in live.models.take(6)) candidates.add(m.id)
                }
                is GeminiModelsResult.Error -> {
                    if (live.message.contains("Невірний API-ключ") || live.message.contains("403") || live.message.contains("інтернету")) {
                        return GeminiResult.Error(live.message)
                    }
                    for (m in GeminiConfig.FALLBACK_MODELS) candidates.add(m.id)
                }
            }
        } else {
            for (m in GeminiConfig.getCachedModels(context).take(5)) {
                candidates.add(m.id)
            }
            for (m in GeminiConfig.FALLBACK_MODELS) {
                candidates.add(m.id)
            }
        }

        val tried = HashSet<String>()
        var lastError: String? = null

        for (modelId in candidates.toList().take(5)) {
            if (!tried.add(modelId)) continue
            val res = executeGenerateContent(apiKey, modelId, systemInstruction, messages)
            if (res.replyText != null) {
                GeminiConfig.setResolvedAutoModelId(context, modelId)
                return GeminiResult.Success(res.replyText, modelId)
            }
            lastError = res.errorMessage
            // Stop immediately on auth / network errors
            if (res.code == 401 || res.code == 403 || res.code == -1) {
                return GeminiResult.Error(lastError ?: "Помилка підключення.")
            }
        }

        // If cached models all failed (e.g., Google rotated or retired models), refresh live list and retry
        if (!refreshedLive) {
            val live = fetchAvailableModelsSync(apiKey)
            if (live is GeminiModelsResult.Success && live.models.isNotEmpty()) {
                GeminiConfig.saveCachedModels(context, live.models)
                val freshCandidates = live.models.map { it.id }.filter { !tried.contains(it) }.take(4)
                for (modelId in freshCandidates) {
                    val res = executeGenerateContent(apiKey, modelId, systemInstruction, messages)
                    if (res.replyText != null) {
                        GeminiConfig.setResolvedAutoModelId(context, modelId)
                        return GeminiResult.Success(res.replyText, modelId)
                    }
                    lastError = res.errorMessage
                    if (res.code == 401 || res.code == 403 || res.code == -1) break
                }
            }
        }

        return GeminiResult.Error(lastError ?: "Не вдалося отримати відповідь від Gemini. Спробуйте за хвилину.")
    }

    private fun fetchAvailableModelsSync(apiKey: String): GeminiModelsResult {
        var conn: HttpURLConnection? = null
        return try {
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=100&key=$encodedKey"
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }

            if (code !in 200..299) {
                return GeminiModelsResult.Error(parseGoogleError(body, code))
            }

            val root = JSONObject(body)
            val arr = root.optJSONArray("models") ?: JSONArray()
            val list = mutableListOf<GeminiModelOption>()

            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val fullName = obj.optString("name", "")
                val id = fullName.removePrefix("models/").trim()
                if (id.isEmpty()) continue
                if (!isSupportedFreeFriendlyChatModel(id, obj.optJSONArray("supportedGenerationMethods"))) continue

                val display = obj.optString("displayName", "").trim().ifEmpty { id }
                list.add(GeminiModelOption(id = id, displayName = display))
            }

            val sorted = list
                .distinctBy { it.id }
                .sortedWith(compareByDescending<GeminiModelOption> { rankFreeTierModel(it.id) }.thenBy { it.id })

            if (sorted.isEmpty()) {
                GeminiModelsResult.Error("Не знайдено доступних текстових моделей Gemini для цього ключа.")
            } else {
                GeminiModelsResult.Success(sorted)
            }
        } catch (_: java.net.UnknownHostException) {
            GeminiModelsResult.Error("Немає підключення до інтернету.")
        } catch (_: java.net.SocketTimeoutException) {
            GeminiModelsResult.Error("Перевищено час очікування відповіді від Google.")
        } catch (e: Exception) {
            GeminiModelsResult.Error("Помилка отримання моделей: ${e.message ?: "невідома помилка"}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun isSupportedFreeFriendlyChatModel(id: String, methods: JSONArray?): Boolean {
        val lower = id.lowercase()
        if (!lower.startsWith("gemini")) return false
        val excluded = listOf(
            "embedding", "imagen", "veo", "tts", "audio", "aqa",
            "bisection", "robotics", "computer-use", "deep-research",
            "lyria", "image-generation", "image-preview", "-image", "vision",
            "live"
        )
        if (excluded.any { lower.contains(it) }) return false

        if (methods == null) return false
        for (i in 0 until methods.length()) {
            if (methods.optString(i) == "generateContent") return true
        }
        return false
    }

    /**
     * Ranks models for free-tier Gemini API users:
     * stable Flash & Flash-Lite first (highest free-tier RPM/RPD), Pro & preview/experimental last.
     */
    private fun rankFreeTierModel(id: String): Int {
        val lower = id.lowercase()
        var score = 0

        // Stable latest aliases are always safe and auto-updated by Google
        if (lower == "gemini-flash-latest") score += 980
        if (lower == "gemini-flash-lite-latest") score += 940

        // Version score (e.g. 2.5, 3.0, 3.5...)
        val verMatch = Regex("gemini-(\\d+)(?:\\.(\\d+))?").find(lower)
        if (verMatch != null) {
            val major = verMatch.groupValues[1].toIntOrNull() ?: 1
            val minor = verMatch.groupValues[2].toIntOrNull() ?: 0
            score += major * 200 + minor * 25
        }

        // Strongly prefer flash & flash-lite over pro for free-tier reliability
        when {
            lower.contains("flash-lite") -> score += 240
            lower.contains("flash") -> score += 260
            lower.contains("pro") -> score -= 200
        }

        // Penalize unstable / dated / experimental snapshots
        if (lower.contains("-exp") || lower.contains("experimental")) score -= 180
        if (lower.contains("-preview")) score -= 120
        if (Regex("-\\d{3,4}$").containsMatchIn(lower)) score -= 60
        if (lower.contains("thinking")) score -= 40

        return score
    }

    private fun executeGenerateContent(
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        messages: List<ChatMessage>
    ): HttpCallResult {
        var conn: HttpURLConnection? = null
        return try {
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            val encodedModel = URLEncoder.encode(modelId.removePrefix("models/"), "UTF-8")
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent?key=$encodedKey"
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 45_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            val body = JSONObject().apply {
                put("system_instruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                })
                val contents = JSONArray()
                for (msg in messages) {
                    contents.put(JSONObject().apply {
                        put("role", if (msg.role == "model") "model" else "user")
                        put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
                    })
                }
                put("contents", contents)
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.6)
                    put("maxOutputTokens", 4096)
                })
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body.toString())
                writer.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val responseText = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }

            if (code !in 200..299) {
                return HttpCallResult(
                    code = code,
                    replyText = null,
                    errorMessage = parseGoogleError(responseText, code)
                )
            }

            val json = JSONObject(responseText)
            val candidates = json.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                return HttpCallResult(code, null, "Gemini не повернув відповіді. Спробуйте переформулювати запит.")
            }
            val content = candidates.optJSONObject(0)?.optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            val sb = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    val t = part.optString("text", "")
                    if (t.isNotEmpty()) sb.append(t)
                }
            }
            val reply = sb.toString().trim()
            if (reply.isEmpty()) {
                HttpCallResult(code, null, "Порожня відповідь від Gemini.")
            } else {
                HttpCallResult(code, reply, null)
            }
        } catch (_: java.net.UnknownHostException) {
            HttpCallResult(-1, null, "Немає підключення до інтернету.")
        } catch (_: java.net.SocketTimeoutException) {
            HttpCallResult(-1, null, "Перевищено час очікування відповіді. Спробуйте ще раз.")
        } catch (e: Exception) {
            HttpCallResult(-1, null, "Помилка запиту: ${e.message ?: "невідома помилка"}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseGoogleError(responseText: String, httpCode: Int): String {
        return try {
            val errObj = JSONObject(responseText).optJSONObject("error")
            val msg = errObj?.optString("message", "") ?: ""
            when {
                httpCode == 400 && msg.contains("API key", ignoreCase = true) ->
                    "Невірний API-ключ Gemini. Перевірте ключ у Налаштуваннях."
                httpCode == 403 ->
                    "Доступ заборонено (403). Перевірте, чи активний API-ключ у Google AI Studio."
                httpCode == 429 ->
                    "Перевищено безкоштовний ліміт запитів Gemini (429). Зачекайте хвилину і спробуйте ще раз."
                msg.isNotBlank() -> "Помилка API ($httpCode): $msg"
                else -> "Помилка сервера ($httpCode)."
            }
        } catch (_: Exception) {
            "Помилка сервера ($httpCode)."
        }
    }

    private fun buildSystemInstruction(repository: AppRepository): String {
        val data = repository.loadData()
        val today = LocalDate.now()

        val planSummary = if (data.exercises.isEmpty()) {
            "Поточний план користувача порожній (ще немає вправ)."
        } else {
            data.exercises.joinToString("\n") { ex ->
                val daysStr = DayNamesUa.formatDaysCompact(ex.days, ex.optionalDays)
                val cal = if (ex.needsCalibration) " [очікує замір макс.]" else ""
                val pyr = if (ex.pyramidEnabled) " [піраміда -${ex.pyramidDropPercent}%]" else ""
                "- ${ex.name} (${ex.type.code}): ${ex.formatNorm()}, макс=${ex.comfortableMax}, відп=${ex.restSeconds}с, дні=$daysStr, час=${ex.reminderTime}$pyr$cal"
            }
        }

        val recentHistory = data.history.entries
            .filter {
                try {
                    !LocalDate.parse(it.key).isBefore(today.minusDays(14))
                } catch (_: Exception) {
                    false
                }
            }
            .sortedBy { it.key }
            .joinToString("\n") { (dateKey, rec) ->
                val items = rec.entries.values
                    .filter { it.completedSets > 0 }
                    .joinToString(", ") { e ->
                        val tag = buildList {
                            if (e.isCalibration) add("замір")
                            if (e.isEasyDay) add("легкий")
                            if (e.effortRating != null) add(e.effortRating)
                        }.joinToString("/")
                        val extra = if (tag.isNotEmpty()) " [$tag]" else ""
                        "${e.exerciseName} ${e.completedSets}/${e.plannedSets}×${e.effectiveTarget}$extra"
                    }
                if (items.isNotEmpty()) "$dateKey: $items" else ""
            }
            .lines()
            .filter { it.isNotBlank() }
            .joinToString("\n")

        return """
Ти — вбудований персональний тренер у Android-додатку «М’який Крок» (SoftStep Tracker).
Відповідай українською, спокійно, лаконічно і по суті. Філософія: м’яка контрольована прогресія без перенавантаження й травм.

Сьогодні: ${DayNamesUa.formatDateFull(today)} ($today).

ПОТОЧНИЙ ПЛАН КОРИСТУВАЧА:
$planSummary

ОСТАННІ 14 ДНІВ ІСТОРІЇ:
${if (recentHistory.isBlank()) "Ще немає записів за останні 14 днів." else recentHistory}

КОЛИ КОРИСТУВАЧ ПРОСИТЬ СТВОРИТИ, ОНОВИТИ АБО ЗМІНИТИ ПЛАН:
1. Дай коротке пояснення плану (3–5 речень).
2. Обов’язково додай ОДИН чистий валідний JSON-блок у форматі ```json ... ``` (без коментарів //).
3. Схема JSON:
   - "schemaVersion": 2
   - "exercises": масив об’єктів із полями:
     * "id" (латиницею), "name" (укр.), "note" (коротко техніка), "type" ("REPS"|"SECONDS"|"CYCLES"), "enabled": true
     * "days": масив чисел 1..7 (1=Пн..7=Нд), "optionalDays": масив чисел 1..7 або []
     * "reminderTime": "HH:mm", "reminderEnabled": true|false
     * "comfortableMax": 1..10000, "startPercent": 10..100 (рек. 60..70), "directStartValue": null або >0
     * "sets": 1..20 (рек. 2..3), "progressionStep": 1..1000, "successStreakToProgress": 1..30 (рек. 2..3)
     * "easyDayReductionPercent": 5..70 (рек. 20..30), "currentTarget": >=1, "consecutiveSuccesses": 0
     * "needsCalibration": true (для нових вправ, де варто заміряти максимум при першому виконанні) або false
     * "pyramidEnabled": true|false (спадні підходи), "pyramidDropPercent": 5..40 (рек. 15)
     * "restSeconds": 0..600 (відпочинок між підходами, рек. 90..120)
4. Коли користувач просто питає пораду або аналіз прогресу — відповідай текстом БЕЗ JSON, поки він не попросить змінити план.
""".trimIndent()
    }
}
