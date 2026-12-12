package ua.softstep.tracker.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

enum class AppLanguage(val code: String, val nativeLabel: String) {
    SYSTEM("system", "Auto"),
    UK("uk", "Українська"),
    EN("en", "English"),
    PL("pl", "Polski"),
    DE("de", "Deutsch"),
    ES("es", "Español"),
    PT("pt", "Português");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            values().find { it.code == code } ?: SYSTEM
    }
}

object LocaleManager {
    private const val PREFS_NAME = "softstep_locale_prefs"
    private const val KEY_LANG = "app_lang"

    @Volatile
    var currentLang: String = "uk"
        private set

    fun getSavedLanguage(context: Context): AppLanguage {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANG, AppLanguage.SYSTEM.code)
        return AppLanguage.fromCode(raw)
    }

    fun setLanguage(context: Context, lang: AppLanguage) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANG, lang.code)
            .apply()
        sync(context)
    }

    fun resolveLangCode(context: Context): String {
        val saved = getSavedLanguage(context)
        if (saved != AppLanguage.SYSTEM) return saved.code
        val sysLang = try {
            Resources.getSystem().configuration.locales.get(0)?.language?.lowercase() ?: "en"
        } catch (_: Exception) {
            Locale.getDefault().language.lowercase()
        }
        return when (sysLang) {
            "uk", "ua" -> "uk"
            "pl" -> "pl"
            "de" -> "de"
            "es" -> "es"
            "pt" -> "pt"
            else -> "en"
        }
    }

    fun sync(context: Context): String {
        val code = resolveLangCode(context)
        currentLang = code
        return code
    }

    fun wrapContext(base: Context): Context {
        val code = sync(base)
        val locale = Locale(code)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}

object I18n {
    fun tr(
        uk: String,
        en: String,
        pl: String,
        de: String,
        es: String,
        pt: String
    ): String = when (LocaleManager.currentLang) {
        "uk" -> uk
        "pl" -> pl
        "de" -> de
        "es" -> es
        "pt" -> pt
        else -> en
    }

    fun langNameForAi(): String = when (LocaleManager.currentLang) {
        "uk" -> "українською"
        "pl" -> "po polsku"
        "de" -> "auf Deutsch"
        "es" -> "en español"
        "pt" -> "em português"
        else -> "in English"
    }
}
