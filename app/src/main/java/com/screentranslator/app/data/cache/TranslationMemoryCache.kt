package com.screentranslator.app.data.cache

import android.util.LruCache
import com.screentranslator.app.data.model.SourceLanguage
import com.screentranslator.app.data.model.TargetLanguage
import com.screentranslator.app.data.model.TranslationEngineType

/**
 * Thread-safe in-memory LRU cache to avoid re-translating identical visible text
 * on the same or repeated screens.
 */
class TranslationMemoryCache(maxEntries: Int = 500) {

    data class CacheKey(
        val engine: TranslationEngineType,
        val model: String,
        val sourceLang: SourceLanguage,
        val targetLang: TargetLanguage,
        val normalizedText: String
    )

    private val cache = object : LruCache<CacheKey, String>(maxEntries) {}

    fun get(
        engine: TranslationEngineType,
        model: String,
        sourceLang: SourceLanguage,
        targetLang: TargetLanguage,
        text: String
    ): String? {
        val key = buildKey(engine, model, sourceLang, targetLang, text)
        return cache.get(key)
    }

    fun put(
        engine: TranslationEngineType,
        model: String,
        sourceLang: SourceLanguage,
        targetLang: TargetLanguage,
        text: String,
        translated: String
    ) {
        if (translated.isBlank()) return
        val key = buildKey(engine, model, sourceLang, targetLang, text)
        cache.put(key, translated)
    }

    fun size(): Int = cache.size()

    fun clear() {
        cache.evictAll()
    }

    private fun buildKey(
        engine: TranslationEngineType,
        model: String,
        sourceLang: SourceLanguage,
        targetLang: TargetLanguage,
        text: String
    ): CacheKey {
        val normalized = text.trim().replace(Regex("\\s+"), " ")
        val modelScope = if (engine == TranslationEngineType.GEMINI) model else "mlkit"
        return CacheKey(
            engine = engine,
            model = modelScope,
            sourceLang = sourceLang,
            targetLang = targetLang,
            normalizedText = normalized
        )
    }
}
