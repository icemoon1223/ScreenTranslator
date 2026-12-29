package com.screentranslator.app.service

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Transparent trampoline Activity used to request MediaProjection screen capture consent
 * either from the floating overlay service or from the Home screen.
 */
class ScreenCapturePermissionActivity : ComponentActivity() {

    private var triggerTranslateAfter = false

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ScreenCaptureService.startWithResult(
                context = applicationContext,
                resultCode = result.resultCode,
                data = data,
                triggerTranslateAfter = triggerTranslateAfter
            )
            if (!triggerTranslateAfter) {
                Toast.makeText(this, "屏幕捕获（OCR）已就绪", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "已取消屏幕录制授权", Toast.LENGTH_SHORT).show()
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        triggerTranslateAfter = intent.getBooleanExtra(EXTRA_TRIGGER_TRANSLATE_AFTER, false)
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        captureLauncher.launch(manager.createScreenCaptureIntent())
    }

    companion object {
        private const val EXTRA_TRIGGER_TRANSLATE_AFTER = "extra_trigger_translate_after"

        fun launch(context: Context, triggerTranslateAfter: Boolean = false) {
            val intent = Intent(context, ScreenCapturePermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(EXTRA_TRIGGER_TRANSLATE_AFTER, triggerTranslateAfter)
            }
            context.startActivity(intent)
        }
    }
}
