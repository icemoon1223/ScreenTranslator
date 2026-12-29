package com.screentranslator.app.service

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.widget.TextViewCompat
import com.screentranslator.app.data.model.TranslationResult
import kotlin.math.roundToInt

/**
 * Full-screen in-place translation overlay rendering semi-transparent rounded cards
 * directly over the recognized source text bounding boxes.
 * - Tap any blank area or press the Back button to dismiss immediately.
 * - Long-press any translation card to copy its text to the clipboard.
 */
class TranslationOverlayController(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onDismissed: () -> Unit = {}
) {
    private var rootView: FrameLayout? = null

    val isShowing: Boolean
        get() = rootView != null

    fun show(result: TranslationResult, opacity: Float = 0.88f) {
        dismiss(notify = false)

        val dm = context.resources.displayMetrics
        val alphaByte = (opacity.coerceIn(0.55f, 0.98f) * 255).roundToInt()
        val cardBgColor = Color.argb(alphaByte, 24, 32, 48)

        val container = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    dismiss()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(Color.parseColor("#33000000"))
            isFocusable = true
            isFocusableInTouchMode = true
            setOnClickListener { dismiss() }
        }

        // Top floating status bar with close action
        val statusBarHeight = getStatusBarHeight()
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#E60F172A"))
                setStroke(dp(1), Color.parseColor("#44FFFFFF"))
            }
            setPadding(dp(14), dp(6), dp(8), dp(6))
            elevation = dp(8).toFloat()
            isClickable = true
        }

        val cacheNote = if (result.cacheHits > 0) " · 缓存${result.cacheHits}" else ""
        val statusLabel = TextView(context).apply {
            text = "已译 ${result.blocks.size} 处 · ${result.source.label} · ${result.engineLabel}$cacheNote · 长按复制"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            maxLines = 1
        }
        val closeButton = TextView(context).apply {
            text = "✕"
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(2), dp(6), dp(2))
            setOnClickListener { dismiss() }
        }
        header.addView(statusLabel)
        header.addView(closeButton)

        val headerParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply {
            topMargin = statusBarHeight + dp(10)
            leftMargin = dp(12)
            rightMargin = dp(12)
        }
        container.addView(header, headerParams)

        val cardsLayer = FrameLayout(context)
        container.addView(
            cardsLayer,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val windowParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )

        runCatching {
            windowManager.addView(container, windowParams)
            container.requestFocus()
            rootView = container

            // Align card positions relative to the actual overlay window origin on screen
            container.post {
                val origin = IntArray(2)
                container.getLocationOnScreen(origin)
                val offsetX = origin[0]
                val offsetY = origin[1]

                result.blocks.forEach { block ->
                    val rect = block.bounds
                    val rawW = rect.width().coerceAtLeast(dp(48))
                    val rawH = rect.height().coerceAtLeast(dp(24))
                    val maxAllowedW = (dm.widthPixels - dp(8)).coerceAtLeast(rawW)
                    val cardW = rawW.coerceAtMost(maxAllowedW)

                    // Give slightly extra vertical breathing room for translated CJK glyphs
                    val cardH = rawH.coerceAtLeast(dp(26))

                    val left = (rect.left - offsetX).coerceIn(dp(2), (dm.widthPixels - cardW - dp(2)).coerceAtLeast(dp(2)))
                    val top = (rect.top - offsetY).coerceIn(dp(2), (dm.heightPixels - cardH - dp(2)).coerceAtLeast(dp(2)))

                    val cardView = TextView(context).apply {
                        text = block.translatedText
                        setTextColor(Color.WHITE)
                        gravity = Gravity.CENTER_VERTICAL or Gravity.START
                        setPadding(dp(6), dp(2), dp(6), dp(2))
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dp(8).toFloat()
                            setColor(cardBgColor)
                            setStroke(dp(0.8f), Color.parseColor("#4DFFFFFF"))
                        }
                        elevation = dp(2).toFloat()

                        // Auto-size text to fit nicely inside the original bounding box
                        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                            this,
                            9,
                            16,
                            1,
                            TypedValue.COMPLEX_UNIT_SP
                        )

                        // Single tap closes overlay; long press copies translated text
                        setOnClickListener { dismiss() }
                        setOnLongClickListener { view ->
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            copyToClipboard(block.translatedText)
                            true
                        }
                    }

                    val lp = FrameLayout.LayoutParams(cardW, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                        leftMargin = left
                        topMargin = top
                    }
                    cardView.minHeight = cardH
                    cardsLayer.addView(cardView, lp)
                }
            }
        }
    }

    fun dismiss(notify: Boolean = true) {
        val view = rootView ?: return
        rootView = null
        runCatching { windowManager.removeView(view) }
        if (notify) onDismissed()
    }

    private fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("译文", text))
        val preview = if (text.length > 24) "${text.take(24)}…" else text
        Toast.makeText(context, "已复制译文：$preview", Toast.LENGTH_SHORT).show()
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun getStatusBarHeight(): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics
        ).toInt()
}
