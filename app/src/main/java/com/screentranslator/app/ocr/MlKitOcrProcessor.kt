package com.screentranslator.app.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.screentranslator.app.data.model.SourceLanguage
import com.screentranslator.app.data.model.TextBlockItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Local OCR processor powered by bundled Google ML Kit Text Recognition v2.
 * Supports Latin, Chinese, Japanese, and Korean scripts offline.
 */
class MlKitOcrProcessor {

    private val latinRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private val chineseRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }
    private val japaneseRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
    }
    private val koreanRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
    }

    suspend fun recognize(
        bitmap: Bitmap,
        sourceLanguage: SourceLanguage
    ): List<TextBlockItem> = withContext(Dispatchers.Default) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val recognizer = selectRecognizer(sourceLanguage)
        val visionText = recognizer.process(image).await()

        val items = mutableListOf<TextBlockItem>()
        var nextId = 0

        for (block in visionText.textBlocks) {
            val rect = block.boundingBox ?: continue
            val text = block.text
                .replace(Regex("\\s*\n\\s*"), " ")
                .trim()
            if (!isUsefulText(text)) continue
            if (rect.width() < 24 || rect.height() < 16) continue

            items.add(
                TextBlockItem(
                    id = nextId++,
                    text = text,
                    bounds = rect
                )
            )
        }

        // If AUTO mode picked Japanese recognizer (which also reads Latin/Kanji) and found nothing,
        // try Korean recognizer as a secondary check.
        if (items.isEmpty() && sourceLanguage == SourceLanguage.AUTO) {
            val fallbackText = koreanRecognizer.process(image).await()
            for (block in fallbackText.textBlocks) {
                val rect = block.boundingBox ?: continue
                val text = block.text.replace(Regex("\\s*\n\\s*"), " ").trim()
                if (!isUsefulText(text)) continue
                if (rect.width() < 24 || rect.height() < 16) continue
                items.add(TextBlockItem(id = nextId++, text = text, bounds = rect))
            }
        }

        items
    }

    fun close() {
        runCatching { latinRecognizer.close() }
        runCatching { chineseRecognizer.close() }
        runCatching { japaneseRecognizer.close() }
        runCatching { koreanRecognizer.close() }
    }

    private fun selectRecognizer(sourceLanguage: SourceLanguage): TextRecognizer =
        when (sourceLanguage) {
            SourceLanguage.CHINESE -> chineseRecognizer
            SourceLanguage.JAPANESE -> japaneseRecognizer
            SourceLanguage.KOREAN -> koreanRecognizer
            // Japanese v2 recognizer handles Japanese, Kanji/Han, and Latin mixed screens well
            SourceLanguage.AUTO -> japaneseRecognizer
            else -> latinRecognizer
        }

    private fun isUsefulText(text: String): Boolean {
        if (text.length < 2) return false
        return text.any { it.isLetter() }
    }
}
