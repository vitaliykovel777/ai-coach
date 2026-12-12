package ua.softstep.tracker.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class GeminiModelOption(
    val id: String,
    val displayName: String
)

data class ChatMessage(
    val role: String, // "user" or "model"
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

object GeminiConfig {
    private const val PREFS_NAME = "softstep_gemini_prefs"
    private const val KEY_API_KEY = "gemini_api_key"
    private const val KEY_AUTO_RESOLVED_MODEL = "gemini_auto_resolved_model"
    private const val KEY_CACHED_MODELS = "gemini_cached_models_json"
    private const val CHAT_FILE_NAME = "softstep_ai_chat.json"

    val FALLBACK_MODELS: List<GeminiModelOption> = listOf(
        GeminiModelOption("gemini-2.5-flash", "Gemini 2.5 Flash"),
        GeminiModelOption("gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite"),
        GeminiModelOption("gemini-flash-latest", "Gemini Flash"),
        GeminiModelOption("gemini-flash-lite-latest", "Gemini Flash-Lite")
    )

    fun getApiKey(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_API_KEY, "")?.trim() ?: ""

    fun setApiKey(context: Context, key: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_API_KEY, key.trim())
            .apply()
    }

    fun hasApiKey(context: Context): Boolean = getApiKey(context).isNotBlank()

    fun getResolvedAutoModelId(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_AUTO_RESOLVED_MODEL, "")?.trim().orEmpty()

    fun setResolvedAutoModelId(context: Context, modelId: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_AUTO_RESOLVED_MODEL, modelId.trim().removePrefix("models/"))
            .apply()
    }

    fun getCachedModels(context: Context): List<GeminiModelOption> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CACHED_MODELS, null)
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<GeminiModelOption>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val name = obj.optString("name", id).trim()
                if (id.isNotEmpty()) {
                    result.add(GeminiModelOption(id, name.ifEmpty { id }))
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveCachedModels(context: Context, models: List<GeminiModelOption>) {
        try {
            val arr = JSONArray()
            for (m in models) {
                arr.put(JSONObject().apply {
                    put("id", m.id)
                    put("name", m.displayName)
                })
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CACHED_MODELS, arr.toString())
                .apply()
        } catch (_: Exception) {
            // Ignore cache save errors
        }
    }

    fun loadChatHistory(context: Context): List<ChatMessage> {
        val file = File(context.filesDir, CHAT_FILE_NAME)
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val list = mutableListOf<ChatMessage>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val role = obj.optString("role", "")
                val text = obj.optString("text", "")
                if (role.isNotEmpty() && text.isNotEmpty()) {
                    list.add(ChatMessage(role, text, obj.optLong("ts", 0L)))
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveChatHistory(context: Context, messages: List<ChatMessage>) {
        try {
            val trimmed = messages.takeLast(40)
            val arr = JSONArray()
            for (m in trimmed) {
                arr.put(JSONObject().apply {
                    put("role", m.role)
                    put("text", m.text)
                    put("ts", m.timestampMs)
                })
            }
            File(context.filesDir, CHAT_FILE_NAME).writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
            // Ignore write errors
        }
    }

    fun clearChatHistory(context: Context) {
        try {
            File(context.filesDir, CHAT_FILE_NAME).delete()
        } catch (_: Exception) {
            // Ignore
        }
    }
}
