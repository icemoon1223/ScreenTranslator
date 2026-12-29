package com.screentranslator.app.translation

import com.screentranslator.app.data.model.AppSettings
import com.screentranslator.app.data.model.GeminiModels
import com.screentranslator.app.data.model.SourceLanguage
import com.screentranslator.app.data.model.TextBlockItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class GeminiTranslationEngine : TranslationEngine {

    override val label: String = "AI 精翻"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    override suspend fun translateBatch(
        items: List<TextBlockItem>,
        settings: AppSettings
    ): Map<Int, String> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext emptyMap()

        val apiKey = settings.geminiApiKey.trim()
        if (apiKey.isEmpty()) {
            throw IllegalStateException("请先在首页填入 Gemini API Key，或切换为离线快译模式")
        }

        val model = settings.geminiModel.trim().ifEmpty { GeminiModels.DEFAULT_MODEL }
        val sourceDesc = if (settings.sourceLanguage == SourceLanguage.AUTO) {
            "自动识别源语言"
        } else {
            settings.sourceLanguage.displayName
        }
        val targetDesc = settings.targetLanguage.displayName

        val inputArray = JSONArray()
        items.forEach { item ->
            inputArray.put(
                JSONObject()
                    .put("id", item.id)
                    .put("text", item.text)
            )
        }

        val systemPrompt = """
            你是一位精通多语言、网络俚语、二次元与游戏语境的专业本地化翻译引擎。
            请将输入 JSON 数组中每一项的 "text" 从${sourceDesc}翻译为地道、自然、简洁的${targetDesc}。
            要求：
            1. 严格保持原数组每一项的 "id" 不变，返回 JSON 数组，格式为：[{"id": 数字, "translated": "译文"}]
            2. 结合整屏上下文理解缩写、梗、俚语和长句，译文尽量精炼以适配屏幕原位覆盖卡片。
            3. 专有名词、@用户名、网址或纯数字可直接保留；如果原文已经是${targetDesc}，保留原文即可。
            4. 只输出合法 JSON 数组，不要包含额外解释。
        """.trimIndent()

        // Intentionally omit deprecated temperature/topP/topK/thinkingBudget fields for forward compatibility
        val requestBodyJson = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemPrompt))
                )
            )
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", inputArray.toString()))
                        )
                )
            )
            .put(
                "generationConfig",
                JSONObject().put("responseMimeType", "application/json")
            )

        val responseText = executeGenerateContent(apiKey, model, requestBodyJson.toString())
        parseTranslatedJsonArray(responseText)
    }

    suspend fun testConnection(apiKey: String, model: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmedKey = apiKey.trim()
                if (trimmedKey.isEmpty()) error("API Key 不能为空")
                val targetModel = model.trim().ifEmpty { GeminiModels.DEFAULT_MODEL }

                val body = JSONObject()
                    .put(
                        "contents",
                        JSONArray().put(
                            JSONObject()
                                .put("role", "user")
                                .put(
                                    "parts",
                                    JSONArray().put(
                                        JSONObject().put("text", "请将 'Hello World' 翻译成简体中文，只输出译文。")
                                    )
                                )
                        )
                    )
                    .toString()

                val text = executeGenerateContent(trimmedKey, targetModel, body).trim()
                "连接成功（$targetModel）：$text"
            }
        }

    private fun executeGenerateContent(
        apiKey: String,
        model: String,
        bodyJson: String
    ): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val apiMessage = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                val friendly = when (response.code) {
                    400 -> "请求参数或模型名无效（400）"
                    401, 403 -> "API Key 无效或无权限（${response.code}）"
                    404 -> "找不到模型 $model（404）"
                    429 -> "请求过于频繁或额度不足（429）"
                    else -> "Gemini 接口错误（HTTP ${response.code}）"
                }
                val detail = if (apiMessage.isNotBlank()) "：$apiMessage" else ""
                throw IOException("$friendly$detail")
            }

            val root = JSONObject(raw)
            val candidates = root.optJSONArray("candidates")
                ?: throw IOException("Gemini 未返回翻译候选结果")
            if (candidates.length() == 0) {
                throw IOException("Gemini 返回结果为空")
            }
            val parts = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts")
                ?: throw IOException("Gemini 响应缺少内容节点")

            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                // Skip thought parts if returned by reasoning models
                if (part.optBoolean("thought", false)) continue
                sb.append(part.optString("text", ""))
            }
            val resultText = sb.toString().trim()
            if (resultText.isEmpty()) {
                throw IOException("Gemini 返回文本为空")
            }
            return resultText
        }
    }

    private fun parseTranslatedJsonArray(rawText: String): Map<Int, String> {
        val cleaned = rawText
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val startIdx = cleaned.indexOf('[')
        val endIdx = cleaned.lastIndexOf(']')
        val jsonSlice = if (startIdx >= 0 && endIdx > startIdx) {
            cleaned.substring(startIdx, endIdx + 1)
        } else {
            cleaned
        }

        val array = JSONArray(jsonSlice)
        val map = mutableMapOf<Int, String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optInt("id", -1)
            val translated = obj.optString("translated", "").trim()
            if (id >= 0 && translated.isNotEmpty()) {
                map[id] = translated
            }
        }
        return map
    }
}
