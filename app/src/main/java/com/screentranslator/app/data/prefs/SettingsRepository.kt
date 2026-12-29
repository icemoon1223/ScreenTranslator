package com.screentranslator.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.screentranslator.app.data.model.AppSettings
import com.screentranslator.app.data.model.ExtractionMode
import com.screentranslator.app.data.model.GeminiModels
import com.screentranslator.app.data.model.SourceLanguage
import com.screentranslator.app.data.model.TargetLanguage
import com.screentranslator.app.data.model.TranslationEngineType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "screen_translator_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val ENGINE_TYPE = stringPreferencesKey("engine_type")
        val EXTRACTION_MODE = stringPreferencesKey("extraction_mode")
        val SOURCE_LANG = stringPreferencesKey("source_lang")
        val TARGET_LANG = stringPreferencesKey("target_lang")
        val GEMINI_API_KEY_ENC = stringPreferencesKey("gemini_api_key_enc")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val OVERLAY_OPACITY = floatPreferencesKey("overlay_opacity")
        val AUTO_FALLBACK_OCR = booleanPreferencesKey("auto_fallback_ocr")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val engine = prefs[Keys.ENGINE_TYPE]
            ?.let { runCatching { TranslationEngineType.valueOf(it) }.getOrNull() }
            ?: TranslationEngineType.ML_KIT

        val extraction = prefs[Keys.EXTRACTION_MODE]
            ?.let { runCatching { ExtractionMode.valueOf(it) }.getOrNull() }
            ?: ExtractionMode.AUTO

        val source = SourceLanguage.fromCode(prefs[Keys.SOURCE_LANG] ?: SourceLanguage.ENGLISH.code)
        val target = TargetLanguage.fromCode(prefs[Keys.TARGET_LANG] ?: TargetLanguage.CHINESE.code)
        val apiKey = CryptoHelper.decrypt(prefs[Keys.GEMINI_API_KEY_ENC] ?: "")
        val model = prefs[Keys.GEMINI_MODEL]?.takeIf { it.isNotBlank() } ?: GeminiModels.DEFAULT_MODEL
        val opacity = (prefs[Keys.OVERLAY_OPACITY] ?: 0.88f).coerceIn(0.55f, 0.98f)
        val autoFallback = prefs[Keys.AUTO_FALLBACK_OCR] ?: true

        AppSettings(
            engineType = engine,
            extractionMode = extraction,
            sourceLanguage = source,
            targetLanguage = target,
            geminiApiKey = apiKey,
            geminiModel = model,
            overlayOpacity = opacity,
            autoFallbackOcr = autoFallback
        )
    }

    suspend fun getSettings(): AppSettings = settingsFlow.first()

    suspend fun updateEngineType(type: TranslationEngineType) {
        context.settingsDataStore.edit { it[Keys.ENGINE_TYPE] = type.name }
    }

    suspend fun updateExtractionMode(mode: ExtractionMode) {
        context.settingsDataStore.edit { it[Keys.EXTRACTION_MODE] = mode.name }
    }

    suspend fun updateSourceLanguage(language: SourceLanguage) {
        context.settingsDataStore.edit { it[Keys.SOURCE_LANG] = language.code }
    }

    suspend fun updateTargetLanguage(language: TargetLanguage) {
        context.settingsDataStore.edit { it[Keys.TARGET_LANG] = language.code }
    }

    suspend fun updateGeminiApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        val encrypted = if (trimmed.isEmpty()) "" else CryptoHelper.encrypt(trimmed)
        context.settingsDataStore.edit { it[Keys.GEMINI_API_KEY_ENC] = encrypted }
    }

    suspend fun updateGeminiModel(model: String) {
        val clean = model.trim().ifEmpty { GeminiModels.DEFAULT_MODEL }
        context.settingsDataStore.edit { it[Keys.GEMINI_MODEL] = clean }
    }

    suspend fun updateOverlayOpacity(opacity: Float) {
        context.settingsDataStore.edit { it[Keys.OVERLAY_OPACITY] = opacity.coerceIn(0.55f, 0.98f) }
    }
}
