package com.screentranslator.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.OfflineBolt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.screentranslator.app.data.model.AppSettings
import com.screentranslator.app.data.model.ExtractionMode
import com.screentranslator.app.data.model.GeminiModels
import com.screentranslator.app.data.model.LanguageModelStatus
import com.screentranslator.app.data.model.SourceLanguage
import com.screentranslator.app.data.model.TargetLanguage
import com.screentranslator.app.data.model.TranslationEngineType
import com.screentranslator.app.ui.theme.SuccessGreen
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EngineSettingsCard(
    settings: AppSettings,
    modelStatuses: Map<String, LanguageModelStatus>,
    cacheSize: Int,
    testingGemini: Boolean,
    onEngineChange: (TranslationEngineType) -> Unit,
    onExtractionModeChange: (ExtractionMode) -> Unit,
    onSourceLanguageChange: (SourceLanguage) -> Unit,
    onTargetLanguageChange: (TargetLanguage) -> Unit,
    onSaveApiKey: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onDownloadModel: (String, String) -> Unit,
    onDeleteModel: (String, String) -> Unit,
    onTestGemini: (String, String) -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    var apiKeyDraft by remember { mutableStateOf(settings.geminiApiKey) }
    var showApiKey by remember { mutableStateOf(false) }

    val presetMatch = GeminiModels.presets.firstOrNull {
        it.id != GeminiModels.CUSTOM_ID && it.id == settings.geminiModel
    }
    var useCustomModel by remember { mutableStateOf(presetMatch == null) }
    var customModelDraft by remember {
        mutableStateOf(if (presetMatch == null) settings.geminiModel else "")
    }

    LaunchedEffect(settings.geminiApiKey) {
        if (apiKeyDraft.isEmpty() && settings.geminiApiKey.isNotEmpty()) {
            apiKeyDraft = settings.geminiApiKey
        }
    }

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "翻译引擎与语言",
                    style = MaterialTheme.typography.titleMedium
                )
                TextButton(onClick = onClearCache) {
                    Text(
                        text = "清空缓存 ($cacheSize)",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Radio engine selector
            EngineRadioRow(
                selected = settings.engineType == TranslationEngineType.ML_KIT,
                icon = Icons.Rounded.OfflineBolt,
                title = "离线快译（ML Kit）",
                subtitle = "断网可用、零 API 成本、响应快",
                onClick = { onEngineChange(TranslationEngineType.ML_KIT) }
            )
            Spacer(modifier = Modifier.height(6.dp))
            EngineRadioRow(
                selected = settings.engineType == TranslationEngineType.GEMINI,
                icon = Icons.Rounded.AutoAwesome,
                title = "AI 精翻（Gemini API）",
                subtitle = "结合整屏语境，擅长俚语、梗与复杂长句",
                onClick = { onEngineChange(TranslationEngineType.GEMINI) }
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Source / target language dropdowns
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LanguageDropdown(
                    label = "源语言",
                    selectedLabel = settings.sourceLanguage.displayName,
                    items = SourceLanguage.entries.map { it.displayName },
                    onSelect = { index -> onSourceLanguageChange(SourceLanguage.entries[index]) },
                    modifier = Modifier.weight(1f)
                )
                LanguageDropdown(
                    label = "目标语言",
                    selectedLabel = settings.targetLanguage.displayName,
                    items = TargetLanguage.entries.map { it.displayName },
                    onSelect = { index -> onTargetLanguageChange(TargetLanguage.entries[index]) },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Text extraction mode chips
            Text(
                text = "文字提取策略",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ExtractionMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.extractionMode == mode,
                        onClick = { onExtractionModeChange(mode) },
                        label = { Text(mode.displayName, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }
            Text(
                text = settings.extractionMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // ML Kit offline language pack manager
            AnimatedVisibility(visible = settings.engineType == TranslationEngineType.ML_KIT) {
                Column {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 14.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                    )
                    Text(
                        text = "离线语言包管理",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "建议提前下载常用语言（如中文、英语、日语），离线即可秒译。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    val packItems = listOf(
                        "zh" to "中文",
                        "en" to "英语",
                        "ja" to "日语",
                        "ko" to "韩语",
                        "fr" to "法语",
                        "de" to "德语",
                        "es" to "西班牙语",
                        "ru" to "俄语"
                    )
                    packItems.forEach { (code, name) ->
                        val status = modelStatuses[code] ?: LanguageModelStatus.NotDownloaded
                        ModelDownloadRow(
                            languageName = name,
                            status = status,
                            onDownload = { onDownloadModel(code, name) },
                            onDelete = { onDeleteModel(code, name) }
                        )
                    }
                }
            }

            // Gemini API Key & Model configuration
            AnimatedVisibility(visible = settings.engineType == TranslationEngineType.GEMINI) {
                Column {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 14.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                    )
                    Text(
                        text = "Gemini API 配置",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Key 将通过 Android Keystore AES-256-GCM 加密后存储于本机 DataStore。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text("Gemini API Key") },
                        placeholder = { Text("AIza...（来自 Google AI Studio）") },
                        singleLine = true,
                        visualTransformation = if (showApiKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showApiKey = !showApiKey }) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showApiKey) "隐藏 Key" else "显示 Key"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    var modelMenuExpanded by remember { mutableStateOf(false) }
                    val currentPresetLabel = if (useCustomModel) {
                        "自定义模型 ID"
                    } else {
                        presetMatch?.label ?: settings.geminiModel
                    }

                    ExposedDropdownMenuBox(
                        expanded = modelMenuExpanded,
                        onExpandedChange = { modelMenuExpanded = !modelMenuExpanded }
                    ) {
                        OutlinedTextField(
                            value = currentPresetLabel,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("选择模型") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = modelMenuExpanded)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = modelMenuExpanded,
                            onDismissRequest = { modelMenuExpanded = false }
                        ) {
                            GeminiModels.presets.forEach { preset ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(preset.label, fontWeight = FontWeight.Medium)
                                            Text(
                                                preset.note,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        modelMenuExpanded = false
                                        if (preset.id == GeminiModels.CUSTOM_ID) {
                                            useCustomModel = true
                                        } else {
                                            useCustomModel = false
                                            onModelChange(preset.id)
                                        }
                                    }
                                )
                            }
                        }
                    }

                    if (useCustomModel) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = customModelDraft,
                            onValueChange = {
                                customModelDraft = it
                                if (it.isNotBlank()) onModelChange(it.trim())
                            },
                            label = { Text("自定义模型 ID") },
                            placeholder = { Text("例如：gemini-3.5-flash-lite") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    val activeModel = if (useCustomModel && customModelDraft.isNotBlank()) {
                        customModelDraft.trim()
                    } else {
                        settings.geminiModel
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onSaveApiKey(apiKeyDraft) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("保存配置")
                        }
                        OutlinedButton(
                            onClick = {
                                onSaveApiKey(apiKeyDraft)
                                onTestGemini(apiKeyDraft, activeModel)
                            },
                            enabled = !testingGemini && apiKeyDraft.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (testingGemini) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("测试中")
                            } else {
                                Text("测试连接")
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 14.dp),
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            )

            // Overlay opacity slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "译文卡片不透明度",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "${(settings.overlayOpacity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = settings.overlayOpacity,
                onValueChange = onOpacityChange,
                valueRange = 0.55f..0.98f
            )
        }
    }
}

@Composable
private fun EngineRadioRow(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguageDropdown(
    label: String,
    selectedLabel: String,
    items: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            items.forEachIndexed { index, item ->
                DropdownMenuItem(
                    text = { Text(item) },
                    onClick = {
                        expanded = false
                        onSelect(index)
                    }
                )
            }
        }
    }
}

@Composable
private fun ModelDownloadRow(
    languageName: String,
    status: LanguageModelStatus,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = languageName, style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.width(8.dp))
            when (status) {
                LanguageModelStatus.Downloaded -> Text(
                    text = "已下载",
                    style = MaterialTheme.typography.labelMedium,
                    color = SuccessGreen
                )
                LanguageModelStatus.Downloading -> Text(
                    text = "下载中…",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                is LanguageModelStatus.Error -> Text(
                    text = "下载失败",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
                LanguageModelStatus.NotDownloaded -> Text(
                    text = "未下载",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        when (status) {
            LanguageModelStatus.Downloading -> CircularProgressIndicator(
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(18.dp),
                strokeWidth = 2.dp
            )
            LanguageModelStatus.Downloaded -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CloudDone,
                    contentDescription = "已下载",
                    tint = SuccessGreen,
                    modifier = Modifier.size(18.dp)
                )
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除语言包",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            else -> TextButton(onClick = onDownload) {
                Icon(
                    imageVector = Icons.Rounded.CloudDownload,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("下载", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
