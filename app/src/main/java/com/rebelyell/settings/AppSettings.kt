package com.rebelyell.settings

import android.content.Context
import android.content.SharedPreferences
import com.rebelyell.BuildConfig

data class AppSettings(
    val apiKey: String = "",
    val geminiApiKey: String = "",
    val languages: List<String> = listOf("hu"),
    val terms: List<String> = emptyList(),
    val smartDictation: Boolean = false,
    val enabled: Boolean = true,
) {
    val isConfigured: Boolean
        get() = apiKey.isNotBlank() && (!smartDictation || geminiApiKey.isNotBlank())
}

object SettingsStore {
    private const val PREFS = "rebel_yell_settings"
    private const val KEY_API = "soniox_api_key"
    private const val KEY_GEMINI_API = "gemini_api_key"
    private const val KEY_LANGUAGE = "language"
    private const val KEY_TERMS = "terms"
    private const val KEY_SMART = "smart_dictation"
    private const val KEY_ENABLED = "bubble_enabled"

    fun load(context: Context): AppSettings {
        val prefs = prefs(context)
        return AppSettings(
            apiKey = prefs.getString(KEY_API, "").orEmpty()
                .ifBlank { BuildConfig.SONIOX_TOKEN },
            geminiApiKey = prefs.getString(KEY_GEMINI_API, "").orEmpty()
                .ifBlank { BuildConfig.GEMINI_TOKEN },
            languages = parseLanguages(prefs.getString(KEY_LANGUAGE, "").orEmpty()),
            terms = parseTerms(prefs.getString(KEY_TERMS, "").orEmpty()),
            smartDictation = prefs.getBoolean(KEY_SMART, false),
            enabled = prefs.getBoolean(KEY_ENABLED, true),
        )
    }

    fun save(context: Context, settings: AppSettings) {
        prefs(context).edit()
            .putString(KEY_API, settings.apiKey.trim())
            .putString(KEY_GEMINI_API, settings.geminiApiKey.trim())
            .putString(KEY_LANGUAGE, settings.languages.joinToString(","))
            .putString(KEY_TERMS, settings.terms.joinToString("\n"))
            .putBoolean(KEY_SMART, settings.smartDictation)
            .putBoolean(KEY_ENABLED, settings.enabled)
            .apply()
    }

    /** Stored as a comma-separated list; older installs hold a single code. */
    fun parseLanguages(raw: String): List<String> =
        raw.split(',', ';', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .ifEmpty { listOf("hu") }

    fun parseTerms(raw: String): List<String> =
        raw.split(',', '\n', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(200)

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

data class SonioxLanguage(val code: String, val label: String)

val supportedLanguages = listOf(
    SonioxLanguage("hu", "Hungarian"),
    SonioxLanguage("en", "English"),
    SonioxLanguage("de", "German"),
    SonioxLanguage("fr", "French"),
    SonioxLanguage("es", "Spanish"),
    SonioxLanguage("it", "Italian"),
    SonioxLanguage("pt", "Portuguese"),
    SonioxLanguage("nl", "Dutch"),
    SonioxLanguage("pl", "Polish"),
    SonioxLanguage("ro", "Romanian"),
    SonioxLanguage("sk", "Slovak"),
    SonioxLanguage("cs", "Czech"),
    SonioxLanguage("uk", "Ukrainian"),
    SonioxLanguage("tr", "Turkish"),
)

fun languageLabel(code: String): String =
    supportedLanguages.firstOrNull { it.code == code }?.label ?: code

fun languageSummary(codes: List<String>): String = when {
    codes.isEmpty() -> "auto-detect"
    codes.size <= 2 -> codes.joinToString(", ") { languageLabel(it) }
    else -> "${languageLabel(codes.first())} +${codes.size - 1} more"
}
