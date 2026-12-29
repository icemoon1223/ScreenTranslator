package com.screentranslator.app.data.model

import android.graphics.Rect

enum class TranslationEngineType(val displayName: String, val shortLabel: String) {
    ML_KIT("离线快译 (ML Kit)", "离线"),
    GEMINI("AI 精翻 (Gemini)", "AI")
}

enum class ExtractionMode(val displayName: String, val description: String) {
    AUTO("自动双轨", "优先无障碍读取，无文字时自动 OCR 截屏"),
    ACCESSIBILITY_ONLY("仅无障碍", "速度最快、省电，适合 X、浏览器、聊天软件"),
    OCR_ONLY("仅 OCR 截屏", "适合游戏、漫画、图片内嵌文字")
}

enum class SourceLanguage(val code: String, val displayName: String, val mlKitCode: String?) {
    AUTO("auto", "自动检测", null),
    ENGLISH("en", "英语", "en"),
    JAPANESE("ja", "日语", "ja"),
    KOREAN("ko", "韩语", "ko"),
    CHINESE("zh", "中文", "zh"),
    FRENCH("fr", "法语", "fr"),
    GERMAN("de", "德语", "de"),
    SPANISH("es", "西班牙语", "es"),
    RUSSIAN("ru", "俄语", "ru");

    companion object {
        fun fromCode(code: String): SourceLanguage =
            entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

enum class TargetLanguage(val code: String, val displayName: String, val mlKitCode: String) {
    CHINESE("zh", "简体中文", "zh"),
    ENGLISH("en", "英语", "en"),
    JAPANESE("ja", "日语", "ja"),
    KOREAN("ko", "韩语", "ko");

    companion object {
        fun fromCode(code: String): TargetLanguage =
            entries.firstOrNull { it.code == code } ?: CHINESE
    }
}

data class GeminiModelPreset(
    val id: String,
    val label: String,
    val note: String
)

object GeminiModels {
    const val CUSTOM_ID = "__custom__"

    val presets = listOf(
        GeminiModelPreset("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", "推荐 · 极速低成本，适合高频翻译"),
        GeminiModelPreset("gemini-helium", "Gemini Helium", "最新通用模型，俚语与长句理解更佳"),
        GeminiModelPreset("gemini-3.8-flash", "Gemini 3.8 Flash", "均衡速度与翻译质量"),
        GeminiModelPreset(CUSTOM_ID, "自定义模型 ID", "手动输入其他可用模型名称")
    )

    const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
}

data class AppSettings(
    val engineType: TranslationEngineType = TranslationEngineType.ML_KIT,
    val extractionMode: ExtractionMode = ExtractionMode.AUTO,
    val sourceLanguage: SourceLanguage = SourceLanguage.ENGLISH,
    val targetLanguage: TargetLanguage = TargetLanguage.CHINESE,
    val geminiApiKey: String = "",
    val geminiModel: String = GeminiModels.DEFAULT_MODEL,
    val overlayOpacity: Float = 0.88f,
    val autoFallbackOcr: Boolean = true
)

data class TextBlockItem(
    val id: Int,
    val text: String,
    val bounds: Rect
)

data class TranslatedBlock(
    val id: Int,
    val originalText: String,
    val translatedText: String,
    val bounds: Rect
)

enum class ExtractionSource(val label: String) {
    ACCESSIBILITY("无障碍"),
    OCR("OCR")
}

data class TranslationResult(
    val blocks: List<TranslatedBlock>,
    val source: ExtractionSource,
    val engineLabel: String,
    val cacheHits: Int = 0
)

sealed class LanguageModelStatus {
    data object NotDownloaded : LanguageModelStatus()
    data object Downloading : LanguageModelStatus()
    data object Downloaded : LanguageModelStatus()
    data class Error(val message: String) : LanguageModelStatus()
}
