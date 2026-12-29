package com.screentranslator.app.service

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.screentranslator.app.MainActivity
import com.screentranslator.app.R
import com.screentranslator.app.ScreenTranslatorApp
import com.screentranslator.app.util.ServiceStateBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

/**
 * Dedicated foreground service (type = mediaProjection) that manages the MediaProjection
 * session for OCR fallback. Strictly complies with Android 14+ rules:
 * - Started ONLY after the user grants consent via createScreenCaptureIntent().
 * - Registers MediaProjection.Callback BEFORE calling createVirtualDisplay().
 * - Creates a single VirtualDisplay + ImageReader per projection token.
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    @Volatile
    private var screenWidth = 1080
    @Volatile
    private var screenHeight = 2400
    @Volatile
    private var screenDensity = 420

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            releaseProjection()
            ServiceStateBus.setScreenCaptureReady(false)
            stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        serviceRef = WeakReference(this)
        captureThread = HandlerThread("ScreenCaptureThread").apply { start() }
        captureHandler = Handler(captureThread!!.looper)
        updateScreenMetrics()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                releaseProjection()
                ServiceStateBus.setScreenCaptureReady(false)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    ServiceStateBus.setScreenCaptureReady(false)
                    stopSelf()
                    return START_NOT_STICKY
                }

                startForegroundWithType()
                setupMediaProjection(resultCode, resultData)

                if (intent.getBooleanExtra(EXTRA_TRIGGER_TRANSLATE_AFTER, false)) {
                    Handler(mainLooper).postDelayed({
                        OverlayService.instance?.triggerTranslation(forceOcr = true)
                    }, 350L)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundWithType() {
        val notification = buildNotification()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun setupMediaProjection(resultCode: Int, data: Intent) {
        releaseProjection()
        updateScreenMetrics()

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = manager.getMediaProjection(resultCode, data) ?: run {
            ServiceStateBus.setScreenCaptureReady(false)
            ServiceStateBus.postError("无法获取屏幕捕获授权")
            stopSelf()
            return
        }

        // Android 14+ requires registering the callback BEFORE createVirtualDisplay()
        projection.registerCallback(projectionCallback, captureHandler)

        val reader = ImageReader.newInstance(
            screenWidth,
            screenHeight,
            PixelFormat.RGBA_8888,
            2
        )

        val display = projection.createVirtualDisplay(
            "ScreenTranslatorCapture",
            screenWidth,
            screenHeight,
            screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            captureHandler
        )

        mediaProjection = projection
        imageReader = reader
        virtualDisplay = display
        ServiceStateBus.setScreenCaptureReady(true)
    }

    /**
     * Captures the latest visible screen frame as an ARGB_8888 Bitmap.
     * Flushes stale buffered frames first so the captured image reflects the current screen.
     */
    suspend fun captureScreenBitmap(): Bitmap? = withContext(Dispatchers.IO) {
        val reader = imageReader ?: return@withContext null

        // Drain stale frame and wait briefly for a fresh frame after hiding overlay
        runCatching { reader.acquireLatestImage()?.close() }
        delay(120L)

        var image: Image? = null
        repeat(6) {
            image = runCatching { reader.acquireLatestImage() }.getOrNull()
            if (image != null) return@repeat
            delay(60L)
        }

        val frame = image ?: return@withContext null
        try {
            val plane = frame.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * frame.width

            val paddedBitmap = Bitmap.createBitmap(
                frame.width + rowPadding / pixelStride,
                frame.height,
                Bitmap.Config.ARGB_8888
            )
            buffer.rewind()
            paddedBitmap.copyPixelsFromBuffer(buffer)

            if (rowPadding == 0) {
                paddedBitmap
            } else {
                Bitmap.createBitmap(paddedBitmap, 0, 0, frame.width, frame.height).also {
                    paddedBitmap.recycle()
                }
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { frame.close() }
        }
    }

    private fun updateScreenMetrics() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            screenWidth = bounds.width().coerceAtLeast(1)
            screenHeight = bounds.height().coerceAtLeast(1)
            screenDensity = resources.displayMetrics.densityDpi
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            screenWidth = metrics.widthPixels.coerceAtLeast(1)
            screenHeight = metrics.heightPixels.coerceAtLeast(1)
            screenDensity = metrics.densityDpi
        }
    }

    private fun releaseProjection() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null

        runCatching { imageReader?.close() }
        imageReader = null

        runCatching {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        }
        mediaProjection = null
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        val pendingIntent = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, ScreenTranslatorApp.CHANNEL_CAPTURE)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(getString(R.string.notification_capture_title))
            .setContentText(getString(R.string.notification_capture_text))
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止捕获", stopPending)
            .build()
    }

    override fun onDestroy() {
        releaseProjection()
        ServiceStateBus.setScreenCaptureReady(false)
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
        if (serviceRef?.get() === this) {
            serviceRef = null
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.screentranslator.app.action.START_CAPTURE"
        const val ACTION_STOP = "com.screentranslator.app.action.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_TRIGGER_TRANSLATE_AFTER = "extra_trigger_translate_after"
        private const val NOTIFICATION_ID = 2002

        @Volatile
        private var serviceRef: WeakReference<ScreenCaptureService>? = null

        val instance: ScreenCaptureService?
            get() = serviceRef?.get()

        fun startWithResult(
            context: Context,
            resultCode: Int,
            data: Intent,
            triggerTranslateAfter: Boolean = false
        ) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_TRIGGER_TRANSLATE_AFTER, triggerTranslateAfter)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
