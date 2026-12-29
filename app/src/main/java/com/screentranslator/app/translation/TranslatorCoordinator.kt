package com.screentranslator.app.translation

import com.screentranslator.app.data.cache.TranslationMemoryCache
import com.screentranslator.app.data.model.AppSettings
import com.screentranslator.app.data.model.ExtractionSource
import com.screentranslator.app.data.model.TextBlockItem
import com.screentranslator.app.data.model.TranslatedBlock
import com.screentranslator.app.data.model.TranslationEngineType
import com.screentranslator.app.data.model.TranslationResult

class TranslatorCoordinator(
    private val cache: TranslationMemoryCache = TranslationMemoryCache(),
    val mlKitEngine: MlKitTranslationEngine = MlKitTranslationEngine(),
    val geminiEngine: GeminiTranslationEngine = GeminiTranslationEngine()
) {

    suspend fun translateScreenBlocks(
        items: List<TextBlockItem>,
        source: ExtractionSource,
        settings: AppSettings
    ): TranslationResult {
        if (items.isEmpty()) {
            return TranslationResult(
                blocks = emptyList(),
                source = source,
                engineLabel = activeEngine(settings).label
            )
        }

        val engine = activeEngine(settings)
        val cachedMap = mutableMapOf<Int, String>()
        val misses = mutableListOf<TextBlockItem>()

        for (item in items) {
            val hit = cache.get(
                engine = settings.engineType,
                model = settings.geminiModel,
                sourceLang = settings.sourceLanguage,
                targetLang = settings.targetLanguage,
                text = item.text
            )
            if (hit != null) {
                cachedMap[item.id] = hit
            } else {
                misses.add(item)
            }
        }

        val fetchedMap = if (misses.isNotEmpty()) {
            engine.translateBatch(misses, settings).also { translated ->
                misses.forEach { miss ->
                    val value = translated[miss.id]
                    if (!value.isNullOrBlank()) {
                        cache.put(
                            engine = settings.engineType,
                            model = settings.geminiModel,
                            sourceLang = settings.sourceLanguage,
                            targetLang = settings.targetLanguage,
                            text = miss.text,
                            translated = value
                        )
                    }
                }
            }
        } else {
            emptyMap()
        }

        val blocks = items.mapNotNull { item ->
            val translated = cachedMap[item.id] ?: fetchedMap[item.id] ?: return@mapNotNull null
            TranslatedBlock(
                id = item.id,
                originalText = item.text,
                translatedText = translated,
                bounds = item.bounds
            )
        }

        return TranslationResult(
            blocks = blocks,
            source = source,
            engineLabel = engine.label,
            cacheHits = cachedMap.size
        )
    }

    fun clearCache() = cache.clear()

    fun cacheSize(): Int = cache.size()

    fun close() {
        mlKitEngine.closeAll()
    }

    private fun activeEngine(settings: AppSettings): TranslationEngine = when (settings.engineType) {
        TranslationEngineType.ML_KIT -> mlKitEngine
        TranslationEngineType.GEMINI -> geminiEngine
    }
}
