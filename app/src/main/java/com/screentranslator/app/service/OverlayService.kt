package com.screentranslator.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.screentranslator.app.MainActivity
import com.screentranslator.app.R
import com.screentranslator.app.ScreenTranslatorApp
import com.screentranslator.app.data.model.AppSettings
import com.screentranslator.app.data.model.ExtractionMode
import com.screentranslator.app.data.model.ExtractionSource
import com.screentranslator.app.data.model.TranslationEngineType
import com.screentranslator.app.util.PermissionUtils
import com.screentranslator.app.util.ServiceStateBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * Foreground overlay service (type = specialUse on Android 14+) orchestrating:
 * - Floating ball window
 * - Dual-track text extraction (AccessibilityService priority -> MediaProjection OCR fallback)
 * - Dual-mode translation (ML Kit offline / Gemini AI) with memory cache
 * - Full-screen in-place translation overlay
 */
class OverlayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var translateJob: Job? = null
    private var currentSettings = AppSettings()

    private lateinit var windowManager: WindowManager
    private lateinit var floatingBallController: FloatingBallController
    private lateinit var translationOverlayController: TranslationOverlayController

    override fun onCreate() {
        super.onCreate()
        serviceRef = WeakReference(this)
        startForegroundWithType()

        if (!PermissionUtils.hasOverlayPermission(this)) {
            Toast.makeText(this, "请先授予悬浮窗权限", Toast.LENGTH_SHORT).show()
            stopSelf()
            return
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        translationOverlayController = TranslationOverlayController(
            context = this,
            windowManager = windowManager,
            onDismissed = { floatingBallController.setVisible(true) }
        )

        floatingBallController = FloatingBallController(
            context = this,
            windowManager = windowManager,
            onTapTranslate = { triggerTranslation(forceOcr = false) },
            onToggleEngine = { toggleEngine() },
            onCycleExtractionMode = { cycleExtractionMode() },
            onOpenMainApp = { openMainApp() },
            onCloseService = { stopSelf() }
        )

        floatingBallController.show()
        ServiceStateBus.setOverlayRunning(true)

        val repo = ScreenTranslatorApp.instance.settingsRepository
        serviceScope.launch {
            repo.settingsFlow.collectLatest { settings ->
                currentSettings = settings
                floatingBallController.updateSettings(settings)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_TRIGGER_TRANSLATE -> {
                triggerTranslation(forceOcr = false)
            }
        }
        return START_STICKY
    }

    fun triggerTranslation(forceOcr: Boolean = false) {
        if (translateJob?.isActive == true) return
        translateJob = serviceScope.launch {
            floatingBallController.setLoading(true)
            translationOverlayController.dismiss(notify = false)
            val settings = currentSettings

            try {
                // 1) Priority track: AccessibilityService (dispatched off main thread)
                var extractedSource = ExtractionSource.ACCESSIBILITY
                var blocks = if (!forceOcr && settings.extractionMode != ExtractionMode.OCR_ONLY) {
                    val a11y = ScreenTextAccessibilityService.instance
                    if (a11y != null) {
                        kotlinx.coroutines.withContext(Dispatchers.Default) {
                            a11y.extractVisibleTextBlocks()
                        }
                    } else {
                        emptyList()
                    }
                } else {
                    emptyList()
                }

                // 2) Fallback track: MediaProjection + ML Kit OCR
                val shouldTryOcr = forceOcr ||
                    settings.extractionMode == ExtractionMode.OCR_ONLY ||
                    (settings.extractionMode == ExtractionMode.AUTO && blocks.isEmpty())

                if (shouldTryOcr) {
                    val captureService = ScreenCaptureService.instance
                    if (captureService == null) {
                        floatingBallController.setLoading(false)
                        Toast.makeText(
                            this@OverlayService,
                            if (settings.extractionMode == ExtractionMode.OCR_ONLY) {
                                "请先授权屏幕录制以使用 OCR"
                            } else {
                                "未读取到原生文本，请授权屏幕录制以启用 OCR 兜底"
                            },
                            Toast.LENGTH_SHORT
                        ).show()
                        ScreenCapturePermissionActivity.launch(
                            context = this@OverlayService,
                            triggerTranslateAfter = true
                        )
                        return@launch
                    }

                    // Temporarily hide the floating ball so it doesn't appear in the screenshot
                    floatingBallController.setVisible(false)
                    delay(100L)
                    val bitmap = captureService.captureScreenBitmap()
                    floatingBallController.setVisible(true)

                    if (bitmap == null) {
                        Toast.makeText(this@OverlayService, "截屏失败，请重试", Toast.LENGTH_SHORT).show()
                        return@launch
                    }

                    try {
                        blocks = ScreenTranslatorApp.instance.ocrProcessor.recognize(
                            bitmap = bitmap,
                            sourceLanguage = settings.sourceLanguage
                        )
                        extractedSource = ExtractionSource.OCR
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                }

                if (blocks.isEmpty()) {
                    val hint = when {
                        settings.extractionMode == ExtractionMode.ACCESSIBILITY_ONLY &&
                            ScreenTextAccessibilityService.instance == null ->
                            "无障碍服务未开启，请在首页开启"
                        else -> "当前屏幕未识别到可翻译文字"
                    }
                    Toast.makeText(this@OverlayService, hint, Toast.LENGTH_SHORT).show()
                    return@launch
                }

                val result = ScreenTranslatorApp.instance.translatorCoordinator.translateScreenBlocks(
                    items = blocks,
                    source = extractedSource,
                    settings = settings
                )

                if (result.blocks.isEmpty()) {
                    Toast.makeText(this@OverlayService, "翻译结果为空，请检查网络或语言包", Toast.LENGTH_SHORT).show()
                    return@launch
                }

                floatingBallController.setVisible(false)
                translationOverlayController.show(result, opacity = settings.overlayOpacity)
            } catch (e: Throwable) {
                floatingBallController.setVisible(true)
                val msg = e.message?.take(80) ?: "翻译失败"
                Toast.makeText(this@OverlayService, msg, Toast.LENGTH_LONG).show()
                ServiceStateBus.postError(msg)
            } finally {
                floatingBallController.setLoading(false)
            }
        }
    }

    private fun toggleEngine() {
        val next = if (currentSettings.engineType == TranslationEngineType.ML_KIT) {
            TranslationEngineType.GEMINI
        } else {
            TranslationEngineType.ML_KIT
        }
        serviceScope.launch {
            ScreenTranslatorApp.instance.settingsRepository.updateEngineType(next)
            Toast.makeText(this@OverlayService, "已切换为：${next.displayName}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cycleExtractionMode() {
        val all = ExtractionMode.entries
        val nextIndex = (all.indexOf(currentSettings.extractionMode) + 1) % all.size
        val next = all[nextIndex]
        serviceScope.launch {
            ScreenTranslatorApp.instance.settingsRepository.updateExtractionMode(next)
            Toast.makeText(this@OverlayService, "提取模式：${next.displayName}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    private fun startForegroundWithType() {
        val notification = buildNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        val openPending = PendingIntent.getActivity(
            this,
            201,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val translateIntent = Intent(this, OverlayService::class.java).apply {
            action = ACTION_TRIGGER_TRANSLATE
        }
        val translatePending = PendingIntent.getService(
            this,
            202,
            translateIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, OverlayService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            203,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, ScreenTranslatorApp.CHANNEL_OVERLAY)
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle(getString(R.string.notification_overlay_title))
            .setContentText(getString(R.string.notification_overlay_text))
            .setContentIntent(openPending)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_search, "立即翻译", translatePending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "关闭", stopPending)
            .build()
    }

    override fun onDestroy() {
        translateJob?.cancel()
        if (::translationOverlayController.isInitialized) {
            translationOverlayController.dismiss(notify = false)
        }
        if (::floatingBallController.isInitialized) {
            floatingBallController.hide()
        }
        serviceScope.cancel()
        ServiceStateBus.setOverlayRunning(false)
        if (serviceRef?.get() === this) {
            serviceRef = null
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.screentranslator.app.action.START_OVERLAY"
        const val ACTION_STOP = "com.screentranslator.app.action.STOP_OVERLAY"
        const val ACTION_TRIGGER_TRANSLATE = "com.screentranslator.app.action.TRIGGER_TRANSLATE"
        private const val NOTIFICATION_ID = 2001

        @Volatile
        private var serviceRef: WeakReference<OverlayService>? = null

        val instance: OverlayService?
            get() = serviceRef?.get()

        fun start(context: Context) {
            val intent = Intent(context, OverlayService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, OverlayService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
