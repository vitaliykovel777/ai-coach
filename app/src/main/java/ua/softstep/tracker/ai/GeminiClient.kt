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
import ua.softstep.tracker.ui.I18n
import ua.softstep.tracker.ui.LocaleManager
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

sealed class GeminiResult {
    data class Success(val replyText: String, val usedModelId: String = "") : GeminiResult()
    data class Error(val message: String) : GeminiResult()
}

sealed class GeminiModelsResult {
    data class Success(val models: List<GeminiModelOption>) : GeminiModelsResult()
    data class Error(val message: String, val code: Int = -1) : GeminiModelsResult()
}

object GeminiClient {
    private val executor = Executors.newCachedThreadPool()
    private val mainHandler = Handler(Looper.getMainLooper())

    private data class HttpCallResult(
        val code: Int,
        val replyText: String?,
        val errorMessage: String?,
        val thinkingConfigUnsupported: Boolean = false
    )

    fun sendChat(
        context: Context,
        repository: AppRepository,
        history: List<ChatMessage>,
        callback: (GeminiResult) -> Unit
    ) {
        val appCtx = context.applicationContext
        LocaleManager.sync(appCtx)
        val apiKey = GeminiConfig.getApiKey(appCtx)
        if (apiKey.isBlank()) {
            mainHandler.post {
                callback(
                    GeminiResult.Error(
                        I18n.tr(
                            "API-ключ Gemini не налаштовано. Додайте його в Налаштуваннях.",
                            "Gemini API key is not configured. Add it in Settings.",
                            "Klucz Gemini API nie jest ustawiony. Dodaj go w Ustawieniach.",
                            "Gemini API-Schlüssel fehlt. Bitte in den Einstellungen eintragen.",
                            "Falta la clave API de Gemini. Agrégala en Ajustes.",
                            "Chave API do Gemini não configurada. Adicione em Ajustes."
                        )
                    )
                )
            }
            return
        }
        val systemPrompt = buildSystemInstruction(repository)

        executor.execute {
            val result = executeAutoModel(
                context = appCtx,
                apiKey = apiKey,
                systemInstruction = systemPrompt,
                messages = history.takeLast(10),
                forceRefreshModels = false,
                maxOutputTokens = 4096
            )
            mainHandler.post { callback(result) }
        }
    }

    fun testConnection(context: Context, apiKeyOverride: String? = null, callback: (GeminiResult) -> Unit) {
        val appCtx = context.applicationContext
        LocaleManager.sync(appCtx)
        val key = (apiKeyOverride ?: GeminiConfig.getApiKey(appCtx)).trim()
        if (key.isBlank()) {
            mainHandler.post {
                callback(
                    GeminiResult.Error(
                        I18n.tr(
                            "Введіть API-ключ для перевірки.",
                            "Enter an API key to test.",
                            "Wpisz klucz API do sprawdzenia.",
                            "Bitte API-Schlüssel zum Prüfen eingeben.",
                            "Introduce una clave API para probar.",
                            "Digite uma chave API para testar."
                        )
                    )
                )
            }
            return
        }
        val testMessages = listOf(ChatMessage("user", "Reply with one word: OK"))
        executor.execute {
            val result = raceConnectionTest(
                context = appCtx,
                apiKey = key,
                testMessages = testMessages
            )
            mainHandler.post { callback(result) }
        }
    }

    /**
     * Fast, timeout-resistant connection test:
     * 1. Validates API key via GET /models (~0.4s) and caches live available models.
     * 2. Races up to 4 diverse fast Flash / Flash-Lite models in parallel — first HTTP 200 wins
     *    immediately and is saved as the active auto model.
     */
    private fun raceConnectionTest(
        context: Context,
        apiKey: String,
        testMessages: List<ChatMessage>
    ): GeminiResult {
        val totalStart = System.currentTimeMillis()
        GeminiConfig.appendAiLog(context, "START testConnection (parallel race)")

        val live = fetchAvailableModelsSync(apiKey)
        val liveList = when (live) {
            is GeminiModelsResult.Success -> {
                GeminiConfig.saveCachedModels(context, live.models)
                GeminiConfig.appendAiLog(
                    context,
                    "GET /models OK (${System.currentTimeMillis() - totalStart}ms): count=${live.models.size}, top=${live.models.take(6).joinToString { it.id }}"
                )
                live.models.map { it.id }
            }
            is GeminiModelsResult.Error -> {
                GeminiConfig.appendAiLog(context, "GET /models ERR: ${live.message}")
                if (live.code == 400 || live.code == 401 || live.code == 403 || live.code == CODE_NO_INTERNET) {
                    return GeminiResult.Error(live.message)
                }
                emptyList()
            }
        }

        val raceCandidates = selectDiverseCandidates(
            preferredModel = GeminiConfig.getResolvedAutoModelId(context),
            availableModels = liveList,
            limit = 4
        )
        GeminiConfig.appendAiLog(context, "Racing models: ${raceCandidates.joinToString()}")

        val winner = AtomicReference<GeminiResult.Success?>(null)
        val fatalErr = AtomicReference<String?>(null)
        val lastErr = AtomicReference<String?>(null)
        val doneLatch = CountDownLatch(1)
        val remainingLatch = CountDownLatch(raceCandidates.size)

        for (modelId in raceCandidates) {
            executor.execute {
                try {
                    if (winner.get() != null) return@execute
                    val res = executeGenerateContentFast(
                        context = context,
                        apiKey = apiKey,
                        modelId = modelId,
                        systemInstruction = "",
                        messages = testMessages,
                        maxOutputTokens = 16
                    )
                    if (res.replyText != null) {
                        val win = GeminiResult.Success(res.replyText, modelId)
                        if (winner.compareAndSet(null, win)) {
                            GeminiConfig.setResolvedAutoModelId(context, modelId)
                            GeminiConfig.appendAiLog(
                                context,
                                "RACE WINNER model=$modelId total=${System.currentTimeMillis() - totalStart}ms"
                            )
                            doneLatch.countDown()
                        }
                    } else {
                        if (res.code == 401 || res.code == 403 || res.code == CODE_NO_INTERNET) {
                            fatalErr.compareAndSet(null, res.errorMessage)
                            doneLatch.countDown()
                        } else {
                            lastErr.compareAndSet(null, res.errorMessage)
                        }
                    }
                } finally {
                    remainingLatch.countDown()
                    if (remainingLatch.count == 0L) {
                        doneLatch.countDown()
                    }
                }
            }
        }

        try {
            doneLatch.await(22, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            // ignore
        }

        winner.get()?.let { return it }
        fatalErr.get()?.let { return GeminiResult.Error(it) }

        val triedList = raceCandidates.joinToString(", ")
        val baseErr = lastErr.get() ?: I18n.tr(
            "Перевищено час очікування відповіді від Gemini. Спробуйте ще раз за хвилину.",
            "Gemini response timed out. Please try again in a moment.",
            "Przekroczono czas oczekiwania na Gemini. Spróbuj ponownie za chwilę.",
            "Zeitüberschreitung bei Gemini. Bitte gleich erneut versuchen.",
            "Tiempo de espera agotado en Gemini. Inténtalo de nuevo en un momento.",
            "Tempo esgotado no Gemini. Tente novamente em instantes."
        )
        val errMsg = "$baseErr [$triedList]"
        GeminiConfig.appendAiLog(context, "RACE FAILED total=${System.currentTimeMillis() - totalStart}ms err=$errMsg")
        return GeminiResult.Error(errMsg)
    }

    /**
     * Picks up to [limit] diverse LIVE models strictly from Google's /models response
     * (never injects retired hardcoded versions when live models are available).
     */
    private fun selectDiverseCandidates(
        preferredModel: String,
        availableModels: List<String>,
        limit: Int = 5
    ): List<String> {
        val pool = LinkedHashSet<String>()
        if (availableModels.isNotEmpty()) {
            pool.addAll(availableModels)
        } else {
            for (m in GeminiConfig.FALLBACK_MODELS) pool.add(m.id)
        }

        val picked = LinkedHashSet<String>()
        if (preferredModel.isNotBlank() && pool.contains(preferredModel)) {
            picked.add(preferredModel)
        }

        fun pickFirst(predicate: (String) -> Boolean) {
            val found = pool.firstOrNull { !picked.contains(it) && predicate(it.lowercase()) }
            if (found != null) picked.add(found)
        }

        // 1. Live flash-lite alias + top versioned flash-lite (fastest, highest free quota)
        pickFirst { it == "gemini-flash-lite-latest" }
        pickFirst { it.contains("flash-lite") && !it.endsWith("-latest") && !it.contains("-preview") }
        pickFirst { it.contains("flash-lite") }
        // 2. Top versioned flash models + flash-latest (diverse versions, not just one alias)
        pickFirst { it.contains("flash") && !it.contains("flash-lite") && !it.endsWith("-latest") && !it.contains("-preview") }
        pickFirst { it == "gemini-flash-latest" }
        // 3. Fill remaining slots with next top live ranked models
        for (m in pool) {
            if (picked.size >= limit) break
            picked.add(m)
        }
        return picked.take(limit)
    }

    fun analyzeToday(
        context: Context,
        repository: AppRepository,
        date: LocalDate = LocalDate.now(),
        callback: (GeminiResult) -> Unit
    ) {
        val appCtx = context.applicationContext
        val apiKey = GeminiConfig.getApiKey(appCtx)
        if (apiKey.isBlank()) {
            mainHandler.post { callback(GeminiResult.Error("API-ключ Gemini не налаштовано.")) }
            return
        }
        val dateKey = date.toString()
        val systemPrompt = buildSystemInstruction(repository)
        val summary = repository.getTodaySummary(date)
        val todayLines = (summary.requiredItems + summary.optionalItems).joinToString("\n") { item ->
            val e = item.entry
            val wt = e.weightKg?.takeIf { it > 0.0 }?.let { " · ${ua.softstep.tracker.model.Exercise.formatWeightKg(it)} кг" } ?: ""
            val tags = buildList {
                if (e.isCalibration) add("замір макс.")
                if (e.isDeload) add("deload")
                if (e.isEasyDay) add("легкий")
                if (e.effortRating != null) add("відчуття=${e.effortRating}")
                if (e.userNote.isNotBlank()) add("нотатка: «${e.userNote}»")
            }.joinToString(", ")
            "- ${item.exercise.name}: ${e.completedSets}/${e.plannedSets} × ${e.effectiveTarget} ${item.exercise.type.unitShortUa}$wt" +
                if (tags.isNotEmpty()) " [$tags]" else ""
        }
        val langReq = I18n.langNameForAi()
        val userPrompt = """
Give a short, calm summary of today's workout ($dateKey). Always respond $langReq!
Today's exercises:
${if (todayLines.isBlank()) "Rest day." else todayLines}

Format (NO JSON, max 4 short bullet points starting with "•"):
1. Short praise / assessment of today's session.
2. What to pay attention to (especially HARD ratings, easy day, deload, or user notes).
3. One practical gentle tip for the next workout (recovery, rest time, technique, or load).
Be concise and supportive. Respond $langReq.
""".trimIndent()

        executor.execute {
            val result = executeAutoModel(
                context = appCtx,
                apiKey = apiKey,
                systemInstruction = systemPrompt,
                messages = listOf(ChatMessage("user", userPrompt)),
                forceRefreshModels = false,
                maxOutputTokens = 650
            )
            if (result is GeminiResult.Success) {
                GeminiConfig.saveDailySummaryCache(appCtx, dateKey, result.replyText)
            }
            mainHandler.post { callback(result) }
        }
    }

    fun analyzeSingleExercise(
        context: Context,
        repository: AppRepository,
        exerciseId: String,
        date: LocalDate = LocalDate.now(),
        callback: (GeminiResult) -> Unit
    ) {
        val appCtx = context.applicationContext
        val apiKey = GeminiConfig.getApiKey(appCtx)
        if (apiKey.isBlank()) {
            mainHandler.post { callback(GeminiResult.Error("API-ключ Gemini не налаштовано.")) }
            return
        }
        val ex = repository.getExerciseById(exerciseId)
        if (ex == null) {
            mainHandler.post { callback(GeminiResult.Error("Вправу не знайдено.")) }
            return
        }
        val dateKey = date.toString()
        val systemPrompt = buildSystemInstruction(repository)
        val history = repository.getExerciseHistory(exerciseId).takeLast(10)
        val histText = if (history.isEmpty()) {
            "Ще немає попередніх виконань."
        } else {
            history.joinToString("\n") { pt ->
                val wt = pt.weightKg?.takeIf { it > 0.0 }?.let { " · ${ua.softstep.tracker.model.Exercise.formatWeightKg(it)} кг" } ?: ""
                val extra = buildList {
                    if (pt.isCalibration) add("замір")
                    if (pt.isDeload) add("deload")
                    if (pt.isEasyDay) add("легкий")
                    if (pt.effortRating != null) add(pt.effortRating)
                    if (pt.userNote.isNotBlank()) add("нотатка: «${pt.userNote}»")
                }.joinToString(", ")
                "- ${pt.date}: ${pt.completedSets}/${pt.plannedSets}×${pt.targetPerSet} (об’єм ${pt.totalVolume})$wt" +
                    if (extra.isNotEmpty()) " [$extra]" else ""
            }
        }
        val wtInfo = ex.formatWeightSuffix()
        val pyrInfo = if (ex.pyramidEnabled) "піраміда -${ex.pyramidDropPercent}%" else "рівні підходи"
        val langReq = I18n.langNameForAi()
        val userPrompt = """
Give focused, concise coaching advice specifically for the exercise "${ex.name}". Always respond $langReq!
Settings: ${ex.formatNorm()}$wtInfo, $pyrInfo, rest=${ex.restSeconds}s, step=+${ex.progressionStep} after ${ex.successStreakToProgress} streak.
Recent sessions:
$histText

Format (NO JSON, 3 short bullet points starting with "•"):
• What stands out from progression & effort feedback.
• Whether to adjust rest duration, pyramid sets, weight, or take an easy day.
• One concrete tip for the next session of this exercise.
Keep it brief and practical. Respond $langReq.
""".trimIndent()

        executor.execute {
            val result = executeAutoModel(
                context = appCtx,
                apiKey = apiKey,
                systemInstruction = systemPrompt,
                messages = listOf(ChatMessage("user", userPrompt)),
                forceRefreshModels = false,
                maxOutputTokens = 650
            )
            if (result is GeminiResult.Success) {
                GeminiConfig.saveExerciseAdviceCache(appCtx, dateKey, exerciseId, result.replyText)
            }
            mainHandler.post { callback(result) }
        }
    }

    /**
     * Checks if a Gemini response contains a valid SoftStep JSON plan that can be imported in 1 tap.
     */
    fun extractValidPlanJson(replyText: String): String? {
        if (!replyText.contains("\"exercises\"") && !replyText.contains("\"name\"")) return null
        val extracted = JsonCodec.extractJsonPayload(replyText)
        if (extracted.isBlank()) return null
        val parsed = JsonCodec.parseImportJson(extracted, allowEmptyExercises = false)
        return if (parsed is JsonImportResult.Success) extracted else null
    }

    /**
     * Extracts any JSON-looking block from an AI reply (even if incomplete) so the user can still copy or inspect it.
     */
    fun extractRawJsonCandidate(replyText: String): String? {
        if (!replyText.contains("{") || (!replyText.contains("\"exercises\"") && !replyText.contains("```"))) return null
        val extracted = JsonCodec.extractJsonPayload(replyText)
        return if (extracted.startsWith("{") || extracted.startsWith("[")) extracted else null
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
        forceRefreshModels: Boolean,
        maxOutputTokens: Int = 2400
    ): GeminiResult {
        val totalStart = System.currentTimeMillis()
        GeminiConfig.appendAiLog(
            context,
            "START req: msgs=${messages.size}, sysLen=${systemInstruction.length}, maxTok=$maxOutputTokens, forceRefresh=$forceRefreshModels"
        )
        val resolved = GeminiConfig.getResolvedAutoModelId(context)
        var availableIds: List<String> = emptyList()

        var refreshedLive = false
        if (forceRefreshModels || (resolved.isBlank() && GeminiConfig.getCachedModels(context).isEmpty())) {
            val mStart = System.currentTimeMillis()
            val live = fetchAvailableModelsSync(apiKey)
            val mElapsed = System.currentTimeMillis() - mStart
            refreshedLive = true
            when (live) {
                is GeminiModelsResult.Success -> {
                    GeminiConfig.saveCachedModels(context, live.models)
                    availableIds = live.models.map { it.id }
                    GeminiConfig.appendAiLog(
                        context,
                        "GET /models OK (${mElapsed}ms): count=${live.models.size}, top=${live.models.take(6).joinToString { it.id }}"
                    )
                }
                is GeminiModelsResult.Error -> {
                    GeminiConfig.appendAiLog(context, "GET /models ERR (${mElapsed}ms): ${live.message}")
                    if (live.code == 400 || live.code == 401 || live.code == 403 || live.code == CODE_NO_INTERNET) {
                        return GeminiResult.Error(live.message)
                    }
                }
            }
        } else {
            availableIds = GeminiConfig.getCachedModels(context).map { it.id }
        }

        val candidates = selectDiverseCandidates(
            preferredModel = if (forceRefreshModels) "" else resolved,
            availableModels = availableIds,
            limit = 5
        )
        GeminiConfig.appendAiLog(context, "Candidates: ${candidates.joinToString()}")

        val tried = HashSet<String>()
        var lastError: String? = null

        for (modelId in candidates) {
            if (!tried.add(modelId)) continue
            val res = executeGenerateContentFast(context, apiKey, modelId, systemInstruction, messages, maxOutputTokens)
            if (res.replyText != null) {
                GeminiConfig.setResolvedAutoModelId(context, modelId)
                GeminiConfig.appendAiLog(
                    context,
                    "DONE OK model=$modelId total=${System.currentTimeMillis() - totalStart}ms replyLen=${res.replyText.length}"
                )
                return GeminiResult.Success(res.replyText, modelId)
            }
            lastError = res.errorMessage
            // Stop immediately only on auth or no-internet errors (on timeout/429/404, try next model!)
            if (res.code == 401 || res.code == 403 || res.code == CODE_NO_INTERNET) {
                GeminiConfig.appendAiLog(
                    context,
                    "ABORT code=${res.code} total=${System.currentTimeMillis() - totalStart}ms err=$lastError"
                )
                return GeminiResult.Error(lastError ?: "Помилка підключення.")
            }
        }

        // If cached models all failed (e.g., Google rotated or retired models), refresh live list and retry
        if (!refreshedLive) {
            val mStart = System.currentTimeMillis()
            val live = fetchAvailableModelsSync(apiKey)
            val mElapsed = System.currentTimeMillis() - mStart
            if (live is GeminiModelsResult.Success && live.models.isNotEmpty()) {
                GeminiConfig.saveCachedModels(context, live.models)
                GeminiConfig.appendAiLog(
                    context,
                    "REFRESH /models OK (${mElapsed}ms): top=${live.models.take(6).joinToString { it.id }}"
                )
                val freshCandidates = live.models.map { it.id }.filter { !tried.contains(it) }.take(3)
                for (modelId in freshCandidates) {
                    val res = executeGenerateContentFast(context, apiKey, modelId, systemInstruction, messages, maxOutputTokens)
                    if (res.replyText != null) {
                        GeminiConfig.setResolvedAutoModelId(context, modelId)
                        GeminiConfig.appendAiLog(
                            context,
                            "DONE OK (refreshed) model=$modelId total=${System.currentTimeMillis() - totalStart}ms"
                        )
                        return GeminiResult.Success(res.replyText, modelId)
                    }
                    lastError = res.errorMessage
                    if (res.code == 401 || res.code == 403 || res.code == CODE_NO_INTERNET) break
                }
            } else if (live is GeminiModelsResult.Error) {
                GeminiConfig.appendAiLog(context, "REFRESH /models ERR (${mElapsed}ms): ${live.message}")
            }
        }

        GeminiConfig.appendAiLog(
            context,
            "FAILED all candidates total=${System.currentTimeMillis() - totalStart}ms lastErr=$lastError"
        )
        return GeminiResult.Error(lastError ?: "Не вдалося отримати відповідь від Gemini. Спробуйте за хвилину.")
    }

    private fun executeGenerateContentFast(
        context: Context,
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        messages: List<ChatMessage>,
        maxOutputTokens: Int
    ): HttpCallResult {
        val tryDisableThinking = shouldDisableThinking(modelId)
        val first = executeGenerateContent(
            context = context,
            apiKey = apiKey,
            modelId = modelId,
            systemInstruction = systemInstruction,
            messages = messages,
            maxOutputTokens = maxOutputTokens,
            disableThinking = tryDisableThinking
        )
        if (tryDisableThinking && first.thinkingConfigUnsupported) {
            GeminiConfig.appendAiLog(context, "Retrying $modelId without thinkingConfig")
            return executeGenerateContent(
                context = context,
                apiKey = apiKey,
                modelId = modelId,
                systemInstruction = systemInstruction,
                messages = messages,
                maxOutputTokens = maxOutputTokens,
                disableThinking = false
            )
        }
        return first
    }

    private fun shouldDisableThinking(modelId: String): Boolean {
        val lower = modelId.lowercase()
        // Disable hidden thinking tokens on all Flash / Flash-Lite models (2.5+, 3.x, latest aliases)
        // for fast mobile latency. If a specific model rejects thinkingConfig (HTTP 400), we auto-retry without it.
        return lower.contains("flash") && !lower.startsWith("gemini-1.") && !lower.startsWith("gemini-2.0")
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
                return GeminiModelsResult.Error(parseGoogleError(body, code), code)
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
            GeminiModelsResult.Error(
                I18n.tr("Немає підключення до інтернету.", "No internet connection.", "Brak połączenia z internetem.", "Keine Internetverbindung.", "Sin conexión a internet.", "Sem conexão com a internet."),
                CODE_NO_INTERNET
            )
        } catch (_: java.net.SocketTimeoutException) {
            GeminiModelsResult.Error(
                I18n.tr("Перевищено час очікування відповіді від Google.", "Timed out waiting for Google.", "Przekroczono czas oczekiwania na Google.", "Zeitüberschreitung bei Google.", "Tiempo de espera agotado con Google.", "Tempo esgotado ao aguardar o Google."),
                CODE_TIMEOUT
            )
        } catch (e: Exception) {
            GeminiModelsResult.Error("Помилка отримання моделей: ${e.message ?: "невідома помилка"}", CODE_OTHER_ERR)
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
     * Ranks models for speed + free-tier Gemini API reliability:
     * Flash-Lite first (lowest latency & highest free quota), then Flash, Pro & preview/exp last.
     */
    private fun rankFreeTierModel(id: String): Int {
        val lower = id.lowercase()
        var score = 0

        // Stable latest aliases: prefer flash-lite-latest first for instant response
        if (lower == "gemini-flash-lite-latest") score += 1080
        if (lower == "gemini-flash-latest") score += 960

        // Version score (e.g. 2.5, 3.0, 3.5...)
        val verMatch = Regex("gemini-(\\d+)(?:\\.(\\d+))?").find(lower)
        if (verMatch != null) {
            val major = verMatch.groupValues[1].toIntOrNull() ?: 1
            val minor = verMatch.groupValues[2].toIntOrNull() ?: 0
            score += major * 200 + minor * 20
        }

        // Strongly prefer flash-lite > flash > pro for fast mobile responses & free-tier limits
        when {
            lower.contains("flash-lite") -> score += 320
            lower.contains("flash") -> score += 240
            lower.contains("pro") -> score -= 220
        }

        // Penalize unstable / dated / experimental snapshots
        if (lower.contains("-exp") || lower.contains("experimental")) score -= 180
        if (lower.contains("-preview")) score -= 120
        if (Regex("-\\d{3,4}$").containsMatchIn(lower)) score -= 60
        if (lower.contains("thinking")) score -= 80

        return score
    }

    private fun executeGenerateContent(
        context: Context,
        apiKey: String,
        modelId: String,
        systemInstruction: String,
        messages: List<ChatMessage>,
        maxOutputTokens: Int,
        disableThinking: Boolean
    ): HttpCallResult {
        val t0 = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        return try {
            val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
            val encodedModel = URLEncoder.encode(modelId.removePrefix("models/"), "UTF-8")
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent?key=$encodedKey"
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = when {
                    maxOutputTokens <= 100 -> 20_000
                    maxOutputTokens <= 1000 -> 25_000
                    else -> 35_000
                }
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            val body = JSONObject().apply {
                if (systemInstruction.isNotBlank()) {
                    put("system_instruction", JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                    })
                }
                val contents = JSONArray()
                for (msg in messages) {
                    contents.put(JSONObject().apply {
                        put("role", if (msg.role == "model") "model" else "user")
                        put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
                    })
                }
                put("contents", contents)
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.5)
                    put("maxOutputTokens", maxOutputTokens)
                    if (disableThinking) {
                        val lowerModel = modelId.lowercase()
                        if (lowerModel.contains("gemini-3")) {
                            put("thinkingConfig", JSONObject().put("thinkingLevel", "MINIMAL"))
                        } else {
                            put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                        }
                    }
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
            val elapsed = System.currentTimeMillis() - t0

            if (code !in 200..299) {
                val thinkingErr = code == 400 && (
                    responseText.contains("thinking", ignoreCase = true) ||
                        responseText.contains("budget", ignoreCase = true) ||
                        responseText.contains("level", ignoreCase = true)
                    )
                val shortErr = responseText.replace("\n", " ").take(180)
                GeminiConfig.appendAiLog(
                    context,
                    "POST $modelId (noThink=$disableThinking) -> HTTP $code (${elapsed}ms) err=$shortErr"
                )
                return HttpCallResult(
                    code = code,
                    replyText = null,
                    errorMessage = parseGoogleError(responseText, code),
                    thinkingConfigUnsupported = thinkingErr
                )
            }

            val json = JSONObject(responseText)
            val usage = json.optJSONObject("usageMetadata")
            val pTok = usage?.optInt("promptTokenCount", -1) ?: -1
            val cTok = usage?.optInt("candidatesTokenCount", -1) ?: -1
            val tTok = usage?.optInt("thoughtsTokenCount", 0) ?: 0
            GeminiConfig.appendAiLog(
                context,
                "POST $modelId (noThink=$disableThinking) -> HTTP $code (${elapsed}ms) tok[in=$pTok, out=$cTok, think=$tTok]"
            )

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
            GeminiConfig.appendAiLog(context, "POST $modelId -> UnknownHost (${System.currentTimeMillis() - t0}ms)")
            HttpCallResult(CODE_NO_INTERNET, null, "Немає підключення до інтернету.")
        } catch (_: java.net.SocketTimeoutException) {
            GeminiConfig.appendAiLog(context, "POST $modelId -> TIMEOUT (${System.currentTimeMillis() - t0}ms) — trying next")
            HttpCallResult(CODE_TIMEOUT, null, "Перевищено час очікування відповіді. Спробуйте ще раз.")
        } catch (e: Exception) {
            GeminiConfig.appendAiLog(context, "POST $modelId -> EX ${e.javaClass.simpleName}: ${e.message} (${System.currentTimeMillis() - t0}ms)")
            HttpCallResult(CODE_OTHER_ERR, null, "Помилка запиту: ${e.message ?: "невідома помилка"}")
        } finally {
            conn?.disconnect()
        }
    }

    private const val CODE_NO_INTERNET = -2
    private const val CODE_TIMEOUT = -3
    private const val CODE_OTHER_ERR = -4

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
                val wt = ex.formatWeightSuffix()
                "- ${ex.name} (${ex.type.code}): ${ex.formatNorm()}$wt, макс=${ex.comfortableMax}, відп=${ex.restSeconds}с, дні=$daysStr, час=${ex.reminderTime}$pyr$cal"
            }
        }
        val deloadInfo = buildList {
            if (data.isDeloadActiveOn(today)) {
                add("АКТИВНИЙ ТИЖДЕНЬ ВІДНОВЛЕННЯ (Deload -${data.deloadPercent}% до ${data.deloadUntilDate}).")
            }
            if (data.isPausedOn(today)) {
                val r = if (data.pauseReason.isNotBlank()) ", причина: ${data.pauseReason}" else ""
                add("АКТИВНА ПАУЗА до ${data.pauseUntilDate}$r.")
            }
        }.joinToString(" ")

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
                    .filter { it.completedSets > 0 || it.userNote.isNotBlank() }
                    .joinToString(", ") { e ->
                        val wt = e.weightKg?.takeIf { it > 0.0 }?.let { " ${ua.softstep.tracker.model.Exercise.formatWeightKg(it)}кг" } ?: ""
                        val tag = buildList {
                            if (e.isCalibration) add("замір")
                            if (e.isDeload) add("deload")
                            if (e.isEasyDay) add("легкий")
                            if (e.effortRating != null) add(e.effortRating)
                            if (e.userNote.isNotBlank()) add("нотатка:«${e.userNote}»")
                        }.joinToString("/")
                        val extra = if (tag.isNotEmpty()) " [$tag]" else ""
                        "${e.exerciseName} ${e.completedSets}/${e.plannedSets}×${e.effectiveTarget}$wt$extra"
                    }
                val skipPart = if (rec.isSkippedDay) {
                    val r = rec.skipReason.ifBlank { "без причини" }
                    "ПАУЗА ($r)"
                } else ""
                val combined = listOf(skipPart, items).filter { it.isNotBlank() }.joinToString("; ")
                if (combined.isNotEmpty()) "$dateKey: $combined" else ""
            }
            .lines()
            .filter { it.isNotBlank() }
            .joinToString("\n")

        val langReq = I18n.langNameForAi()
        return """
You are the built-in personal coach in the Android app "AI Coach" (AI Тренер).
ALWAYS respond $langReq — calm, concise, and practical. Philosophy: gentle, controlled progression without overload or injury.

Today: ${DayNamesUa.formatDateFull(today)} ($today). $deloadInfo

USER'S CURRENT PLAN:
$planSummary

LAST 14 DAYS HISTORY:
${if (recentHistory.isBlank()) "No workout logs in the last 14 days." else recentHistory}

WHEN THE USER ASKS TO CREATE, UPDATE, OR CHANGE THEIR PLAN:
1. Give a brief explanation (3–5 sentences) $langReq.
2. Include ONE clean valid JSON block in ```json ... ``` format (no // comments).
3. JSON schema:
   - "schemaVersion": 2
   - "exercises": array of objects with fields:
     * "id" (latin slug), "name" (in user's language), "note" (short form cue in user's language), "type" ("REPS"|"SECONDS"|"CYCLES"), "enabled": true
     * "days": int array 1..7 (1=Mon..7=Sun), "optionalDays": int array 1..7 or []
     * "reminderTime": "HH:mm", "reminderEnabled": true|false
     * "comfortableMax": 1..10000, "startPercent": 10..100 (rec. 60..70), "directStartValue": null or >0
     * "sets": 1..20 (rec. 2..3), "progressionStep": 1..1000, "successStreakToProgress": 1..30 (rec. 2..3)
     * "easyDayReductionPercent": 5..70 (rec. 20..30), "currentTarget": >=1, "consecutiveSuccesses": 0
     * "needsCalibration": true (for new exercises to test max on 1st session) or false
     * "pyramidEnabled": true|false (descending sets), "pyramidDropPercent": 5..40 (rec. 15)
     * "restSeconds": 0..600 (rest between sets, rec. 90..120)
     * "weightKg": null or number > 0 (optional added weight in kg)
4. When the user just asks for advice or progress analysis, reply with text ONLY (NO JSON) unless they ask to update the plan.
""".trimIndent()
    }
}
