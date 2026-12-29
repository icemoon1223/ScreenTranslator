package com.screentranslator.app.translation

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.screentranslator.app.data.model.AppSettings
import com.screentranslator.app.data.model.SourceLanguage
import com.screentranslator.app.data.model.TextBlockItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class MlKitTranslationEngine : TranslationEngine {

    override val label: String = "离线快译"

    private val modelManager = RemoteModelManager.getInstance()
    private val translators = ConcurrentHashMap<String, Translator>()
    private val mutex = Mutex()

    override suspend fun translateBatch(
        items: List<TextBlockItem>,
        settings: AppSettings
    ): Map<Int, String> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext emptyMap()

        val targetCode = settings.targetLanguage.mlKitCode
        val result = mutableMapOf<Int, String>()

        // Group items by resolved source language so auto-detection works offline too
        val grouped = items.groupBy { item ->
            settings.sourceLanguage.mlKitCode ?: detectSimpleScriptLanguage(item.text, targetCode)
        }

        for ((sourceCode, groupItems) in grouped) {
            if (sourceCode == targetCode) {
                groupItems.forEach { result[it.id] = it.text }
                continue
            }

            val translator = getOrCreateTranslator(sourceCode, targetCode)
            val conditions = DownloadConditions.Builder().build()
            translator.downloadModelIfNeeded(conditions).await()

            for (item in groupItems) {
                val translated = runCatching {
                    translator.translate(item.text).await()
                }.getOrElse { "" }
                if (translated.isNotBlank()) {
                    result[item.id] = translated
                }
            }
        }
        result
    }

    suspend fun getDownloadedLanguageCodes(): Set<String> = withContext(Dispatchers.IO) {
        runCatching {
            val models = modelManager.getDownloadedModels(TranslateRemoteModel::class.java).await()
            models.map { it.language }.toSet()
        }.getOrDefault(emptySet())
    }

    suspend fun downloadLanguageModel(mlKitLangCode: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val model = TranslateRemoteModel.Builder(mlKitLangCode).build()
                val conditions = DownloadConditions.Builder().build()
                modelManager.download(model, conditions).await()
                Unit
            }
        }

    suspend fun deleteLanguageModel(mlKitLangCode: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val model = TranslateRemoteModel.Builder(mlKitLangCode).build()
                modelManager.deleteDownloadedModel(model).await()
                // Close any cached translators using this language
                mutex.withLock {
                    val keysToRemove = translators.keys.filter {
                        it.startsWith("${mlKitLangCode}_") || it.endsWith("_$mlKitLangCode")
                    }
                    keysToRemove.forEach { key ->
                        translators.remove(key)?.close()
                    }
                }
                Unit
            }
        }

    fun closeAll() {
        translators.values.forEach { runCatching { it.close() } }
        translators.clear()
    }

    private suspend fun getOrCreateTranslator(sourceCode: String, targetCode: String): Translator {
        val key = "${sourceCode}_$targetCode"
        translators[key]?.let { return it }
        return mutex.withLock {
            translators.getOrPut(key) {
                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(sourceCode)
                    .setTargetLanguage(targetCode)
                    .build()
                Translation.getClient(options)
            }
        }
    }

    /**
     * Lightweight offline script detector used when source language is set to AUTO.
     */
    private fun detectSimpleScriptLanguage(text: String, targetCode: String): String {
        var hasKana = false
        var hasHangul = false
        var hasHan = false
        var hasLatin = false
        var hasCyrillic = false

        for (ch in text) {
            when (ch.code) {
                in 0x3040..0x30FF, in 0x31F0..0x31FF -> hasKana = true
                in 0xAC00..0xD7AF, in 0x1100..0x11FF, in 0x3130..0x318F -> hasHangul = true
                in 0x4E00..0x9FFF, in 0x3400..0x4DBF -> hasHan = true
                in 0x0400..0x04FF -> hasCyrillic = true
                in 'A'.code..'Z'.code, in 'a'.code..'z'.code -> hasLatin = true
            }
        }

        return when {
            hasKana -> TranslateLanguage.JAPANESE
            hasHangul -> TranslateLanguage.KOREAN
            hasCyrillic -> TranslateLanguage.RUSSIAN
            hasHan && targetCode != TranslateLanguage.CHINESE -> TranslateLanguage.CHINESE
            hasLatin -> TranslateLanguage.ENGLISH
            else -> SourceLanguage.ENGLISH.mlKitCode ?: TranslateLanguage.ENGLISH
        }
    }
}
