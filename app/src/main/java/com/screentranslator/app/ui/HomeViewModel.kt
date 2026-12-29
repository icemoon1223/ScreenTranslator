package com.screentranslator.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.screentranslator.app.ScreenTranslatorApp
import com.screentranslator.app.data.model.AppSettings
import com.screentranslator.app.data.model.ExtractionMode
import com.screentranslator.app.data.model.LanguageModelStatus
import com.screentranslator.app.data.model.SourceLanguage
import com.screentranslator.app.data.model.TargetLanguage
import com.screentranslator.app.data.model.TranslationEngineType
import com.screentranslator.app.service.OverlayService
import com.screentranslator.app.service.ScreenCapturePermissionActivity
import com.screentranslator.app.service.ScreenCaptureService
import com.screentranslator.app.util.PermissionUtils
import com.screentranslator.app.util.ServiceStateBus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PermissionSnapshot(
    val overlayGranted: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val screenCaptureReady: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val notificationsGranted: Boolean = true
)

data class HomeUiState(
    val settings: AppSettings = AppSettings(),
    val permissions: PermissionSnapshot = PermissionSnapshot(),
    val overlayRunning: Boolean = false,
    val modelStatuses: Map<String, LanguageModelStatus> = emptyMap(),
    val cacheSize: Int = 0,
    val testingGemini: Boolean = false,
    val statusMessage: String? = null
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ScreenTranslatorApp
    private val settingsRepo = app.settingsRepository
    private val coordinator = app.translatorCoordinator

    private val _permissions = MutableStateFlow(PermissionSnapshot())
    private val _modelStatuses = MutableStateFlow<Map<String, LanguageModelStatus>>(emptyMap())
    private val _testingGemini = MutableStateFlow(false)
    private val _statusMessage = MutableStateFlow<String?>(null)
    private val _cacheSize = MutableStateFlow(0)

    val uiState: StateFlow<HomeUiState> = combine(
        settingsRepo.settingsFlow,
        _permissions,
        ServiceStateBus.overlayRunning,
        _modelStatuses,
        combine(_cacheSize, _testingGemini, _statusMessage) { cache, testing, msg ->
            Triple(cache, testing, msg)
        }
    ) { settings, permissions, overlayRunning, models, extra ->
        HomeUiState(
            settings = settings,
            permissions = permissions,
            overlayRunning = overlayRunning,
            modelStatuses = models,
            cacheSize = extra.first,
            testingGemini = extra.second,
            statusMessage = extra.third
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState()
    )

    // Also observe screenCaptureReady & accessibilityConnected live
    init {
        refreshPermissions()
        refreshDownloadedModels()

        viewModelScope.launch {
            ServiceStateBus.screenCaptureReady.collect { ready ->
                _permissions.update { it.copy(screenCaptureReady = ready) }
            }
        }
        viewModelScope.launch {
            ServiceStateBus.accessibilityConnected.collect { connected ->
                _permissions.update {
                    it.copy(
                        accessibilityEnabled = connected || PermissionUtils.isAccessibilityServiceEnabled(app)
                    )
                }
            }
        }
    }

    fun refreshPermissions() {
        _permissions.value = PermissionSnapshot(
            overlayGranted = PermissionUtils.hasOverlayPermission(app),
            accessibilityEnabled = PermissionUtils.isAccessibilityServiceEnabled(app),
            screenCaptureReady = ScreenCaptureService.instance != null || ServiceStateBus.screenCaptureReady.value,
            batteryUnrestricted = PermissionUtils.isIgnoringBatteryOptimizations(app),
            notificationsGranted = PermissionUtils.hasNotificationPermission(app)
        )
        _cacheSize.value = coordinator.cacheSize()
    }

    fun refreshDownloadedModels() {
        viewModelScope.launch {
            val downloaded = coordinator.mlKitEngine.getDownloadedLanguageCodes()
            val supportedCodes = listOf("zh", "en", "ja", "ko", "fr", "de", "es", "ru")
            _modelStatuses.update { current ->
                supportedCodes.associateWith { code ->
                    when {
                        current[code] is LanguageModelStatus.Downloading -> LanguageModelStatus.Downloading
                        code in downloaded -> LanguageModelStatus.Downloaded
                        else -> LanguageModelStatus.NotDownloaded
                    }
                }
            }
        }
    }

    fun downloadLanguageModel(mlKitCode: String, displayName: String) {
        viewModelScope.launch {
            _modelStatuses.update { it + (mlKitCode to LanguageModelStatus.Downloading) }
            val result = coordinator.mlKitEngine.downloadLanguageModel(mlKitCode)
            result.onSuccess {
                _modelStatuses.update { it + (mlKitCode to LanguageModelStatus.Downloaded) }
                _statusMessage.value = "已下载离线语言包：$displayName"
            }.onFailure { err ->
                _modelStatuses.update {
                    it + (mlKitCode to LanguageModelStatus.Error(err.message ?: "下载失败"))
                }
                _statusMessage.value = "$displayName 语言包下载失败：${err.message ?: "请检查网络"}"
            }
        }
    }

    fun deleteLanguageModel(mlKitCode: String, displayName: String) {
        viewModelScope.launch {
            val result = coordinator.mlKitEngine.deleteLanguageModel(mlKitCode)
            result.onSuccess {
                _modelStatuses.update { it + (mlKitCode to LanguageModelStatus.NotDownloaded) }
                _statusMessage.value = "已删除离线语言包：$displayName"
            }.onFailure { err ->
                _statusMessage.value = "删除失败：${err.message ?: "未知错误"}"
            }
        }
    }

    fun updateEngineType(type: TranslationEngineType) {
        viewModelScope.launch { settingsRepo.updateEngineType(type) }
    }

    fun updateExtractionMode(mode: ExtractionMode) {
        viewModelScope.launch { settingsRepo.updateExtractionMode(mode) }
    }

    fun updateSourceLanguage(language: SourceLanguage) {
        viewModelScope.launch { settingsRepo.updateSourceLanguage(language) }
    }

    fun updateTargetLanguage(language: TargetLanguage) {
        viewModelScope.launch { settingsRepo.updateTargetLanguage(language) }
    }

    fun saveGeminiApiKey(apiKey: String) {
        viewModelScope.launch {
            settingsRepo.updateGeminiApiKey(apiKey)
            _statusMessage.value = if (apiKey.isBlank()) "已清除 Gemini API Key" else "API Key 已加密保存"
        }
    }

    fun updateGeminiModel(model: String) {
        viewModelScope.launch { settingsRepo.updateGeminiModel(model) }
    }

    fun updateOverlayOpacity(opacity: Float) {
        viewModelScope.launch { settingsRepo.updateOverlayOpacity(opacity) }
    }

    fun testGeminiConnection(apiKey: String, model: String) {
        viewModelScope.launch {
            _testingGemini.value = true
            val result = coordinator.geminiEngine.testConnection(apiKey, model)
            _testingGemini.value = false
            _statusMessage.value = result.getOrElse { "测试失败：${it.message ?: "请检查 Key 或网络"}" }
        }
    }

    fun clearTranslationCache() {
        coordinator.clearCache()
        _cacheSize.value = 0
        _statusMessage.value = "已清空翻译内存缓存"
    }

    fun toggleFloatingBall() {
        if (ServiceStateBus.overlayRunning.value) {
            OverlayService.stop(app)
            _statusMessage.value = "悬浮球服务已停止"
        } else {
            if (!PermissionUtils.hasOverlayPermission(app)) {
                _statusMessage.value = "请先开启“悬浮窗权限”"
                PermissionUtils.openOverlaySettings(app)
                return
            }
            OverlayService.start(app)
            _statusMessage.value = "悬浮球已启动，切换到任意 App 点击即可翻译"
        }
    }

    fun requestScreenCaptureOrStop() {
        if (ScreenCaptureService.instance != null) {
            ScreenCaptureService.stop(app)
            _statusMessage.value = "已停止屏幕捕获服务"
        } else {
            ScreenCapturePermissionActivity.launch(app, triggerTranslateAfter = false)
        }
    }

    fun consumeStatusMessage() {
        _statusMessage.value = null
    }
}
