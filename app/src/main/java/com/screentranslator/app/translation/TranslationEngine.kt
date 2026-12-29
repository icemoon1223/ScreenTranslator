package com.screentranslator.app.translation

import com.screentranslator.app.data.model.AppSettings
import com.screentranslator.app.data.model.TextBlockItem

interface TranslationEngine {
    val label: String

    /**
     * Translates a batch of extracted text blocks and returns a map from block ID to translated text.
     */
    suspend fun translateBatch(
        items: List<TextBlockItem>,
        settings: AppSettings
    ): Map<Int, String>
}
