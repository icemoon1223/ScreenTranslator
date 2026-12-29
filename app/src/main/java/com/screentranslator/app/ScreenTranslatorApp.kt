package com.screentranslator.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.screentranslator.app.data.prefs.SettingsRepository
import com.screentranslator.app.ocr.MlKitOcrProcessor
import com.screentranslator.app.translation.TranslatorCoordinator

class ScreenTranslatorApp : Application() {

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var translatorCoordinator: TranslatorCoordinator
        private set

    lateinit var ocrProcessor: MlKitOcrProcessor
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settingsRepository = SettingsRepository(this)
        translatorCoordinator = TranslatorCoordinator()
        ocrProcessor = MlKitOcrProcessor()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return

            val overlayChannel = NotificationChannel(
                CHANNEL_OVERLAY,
                getString(R.string.notification_channel_overlay),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "保持全局悬浮翻译球在后台运行"
                setShowBadge(false)
            }

            val captureChannel = NotificationChannel(
                CHANNEL_CAPTURE,
                getString(R.string.notification_channel_capture),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "OCR 截屏兜底模式所需的屏幕捕获服务"
                setShowBadge(false)
            }

            nm.createNotificationChannel(overlayChannel)
            nm.createNotificationChannel(captureChannel)
        }
    }

    override fun onTerminate() {
        translatorCoordinator.close()
        ocrProcessor.close()
        super.onTerminate()
    }

    companion object {
        const val CHANNEL_OVERLAY = "channel_overlay_service"
        const val CHANNEL_CAPTURE = "channel_screen_capture_service"

        lateinit var instance: ScreenTranslatorApp
            private set
    }
}
