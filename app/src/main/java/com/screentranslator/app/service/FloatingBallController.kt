package com.screentranslator.app.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.screentranslator.app.data.model.AppSettings
import com.screentranslator.app.data.model.ExtractionMode
import com.screentranslator.app.data.model.TranslationEngineType
import kotlin.math.abs

/**
 * Manages the draggable, auto-edge-snapping semi-transparent floating ball
 * and its long-press quick action menu.
 */
class FloatingBallController(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onTapTranslate: () -> Unit,
    private val onToggleEngine: () -> Unit,
    private val onCycleExtractionMode: () -> Unit,
    private val onOpenMainApp: () -> Unit,
    private val onCloseService: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

    private var ballContainer: FrameLayout? = null
    private var ballParams: WindowManager.LayoutParams? = null
    private var labelView: TextView? = null
    private var progressView: ProgressBar? = null
    private var menuBackdrop: FrameLayout? = null
    private var snapAnimator: ValueAnimator? = null

    private var currentSettings = AppSettings()
    private var isShowing = false
    private var isLoading = false

    private val ballSizePx = dp(52)
    private val edgeMarginPx = dp(8)

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (isShowing) return
        val metrics = context.resources.displayMetrics

        val container = FrameLayout(context).apply {
            val bg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#CC1E293B"))
                setStroke(dp(1.5f), Color.parseColor("#99FFFFFF"))
            }
            background = bg
            elevation = dp(6).toFloat()
        }

        val label = TextView(context).apply {
            text = "译"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val progress = ProgressBar(context).apply {
            isIndeterminate = true
            visibility = View.GONE
            indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#60A5FA"))
        }

        container.addView(
            label,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        container.addView(
            progress,
            FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER)
        )

        val params = WindowManager.LayoutParams(
            ballSizePx,
            ballSizePx,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = metrics.widthPixels - ballSizePx - edgeMarginPx
            y = (metrics.heightPixels * 0.42f).toInt()
        }

        var downRawX = 0f
        var downRawY = 0f
        var initialX = 0
        var initialY = 0
        var isDragging = false
        var longPressTriggered = false

        val longPressRunnable = Runnable {
            if (!isDragging) {
                longPressTriggered = true
                showQuickMenu()
            }
        }

        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    initialX = params.x
                    initialY = params.y
                    isDragging = false
                    longPressTriggered = false
                    container.alpha = 0.96f
                    handler.postDelayed(longPressRunnable, longPressTimeout)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isDragging = true
                        handler.removeCallbacks(longPressRunnable)
                    }
                    if (isDragging) {
                        val dm = context.resources.displayMetrics
                        val minY = getStatusBarHeight() + dp(12)
                        val maxY = (dm.heightPixels - ballSizePx - dp(36)).coerceAtLeast(minY)
                        params.x = (initialX + dx.toInt()).coerceIn(0, dm.widthPixels - ballSizePx)
                        params.y = (initialY + dy.toInt()).coerceIn(minY, maxY)
                        runCatching { windowManager.updateViewLayout(container, params) }
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    container.alpha = 0.85f
                    if (isDragging) {
                        snapToNearestEdge(container, params)
                    } else if (!longPressTriggered && event.actionMasked == MotionEvent.ACTION_UP) {
                        if (menuBackdrop != null) {
                            dismissQuickMenu()
                        } else if (!isLoading) {
                            onTapTranslate()
                        }
                    }
                    true
                }

                else -> false
            }
        }

        container.alpha = 0.85f
        runCatching {
            windowManager.addView(container, params)
            ballContainer = container
            ballParams = params
            labelView = label
            progressView = progress
            isShowing = true
            updateSettings(currentSettings)
        }
    }

    fun updateSettings(settings: AppSettings) {
        currentSettings = settings
        val container = ballContainer ?: return
        val strokeColor = when (settings.engineType) {
            TranslationEngineType.ML_KIT -> Color.parseColor("#B360A5FA")
            TranslationEngineType.GEMINI -> Color.parseColor("#B32DD4BF")
        }
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#CC1E293B"))
            setStroke(dp(2f), strokeColor)
        }
        container.background = bg
        labelView?.text = if (settings.engineType == TranslationEngineType.GEMINI) "AI" else "译"
    }

    fun setLoading(loading: Boolean) {
        isLoading = loading
        progressView?.visibility = if (loading) View.VISIBLE else View.GONE
        labelView?.alpha = if (loading) 0.45f else 1.0f
    }

    fun setVisible(visible: Boolean) {
        ballContainer?.visibility = if (visible) View.VISIBLE else View.INVISIBLE
    }

    fun dismissQuickMenu() {
        val backdrop = menuBackdrop ?: return
        runCatching { windowManager.removeView(backdrop) }
        menuBackdrop = null
    }

    fun hide() {
        dismissQuickMenu()
        snapAnimator?.cancel()
        handler.removeCallbacksAndMessages(null)
        ballContainer?.let { runCatching { windowManager.removeView(it) } }
        ballContainer = null
        ballParams = null
        labelView = null
        progressView = null
        isShowing = false
    }

    private fun snapToNearestEdge(view: View, params: WindowManager.LayoutParams) {
        val dm = context.resources.displayMetrics
        val centerX = params.x + ballSizePx / 2
        val targetX = if (centerX < dm.widthPixels / 2) {
            edgeMarginPx
        } else {
            dm.widthPixels - ballSizePx - edgeMarginPx
        }

        val startX = params.x
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(startX, targetX).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                if (isShowing) {
                    runCatching { windowManager.updateViewLayout(view, params) }
                }
            }
            start()
        }
    }

    private fun showQuickMenu() {
        dismissQuickMenu()
        val params = ballParams ?: return
        val dm = context.resources.displayMetrics

        val backdrop = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#22000000"))
            setOnClickListener { dismissQuickMenu() }
        }

        val menuCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val bg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#F01E293B"))
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
            background = bg
            elevation = dp(10).toFloat()
            val padH = dp(14)
            val padV = dp(10)
            setPadding(padH, padV, padH, padV)
            isClickable = true
        }

        val engineNext = if (currentSettings.engineType == TranslationEngineType.ML_KIT) {
            "切换为 AI 精翻 (Gemini)"
        } else {
            "切换为 离线快译 (ML Kit)"
        }
        val modeLabel = "模式：${currentSettings.extractionMode.displayName}（点击切换）"

        menuCard.addView(createMenuTitle("屏译 · 快捷菜单"))
        menuCard.addView(createDivider())
        menuCard.addView(createMenuItem("翻译当前屏幕") {
            dismissQuickMenu()
            onTapTranslate()
        })
        menuCard.addView(createMenuItem(engineNext) {
            dismissQuickMenu()
            onToggleEngine()
        })
        menuCard.addView(createMenuItem(modeLabel) {
            dismissQuickMenu()
            onCycleExtractionMode()
        })
        menuCard.addView(createDivider())
        menuCard.addView(createMenuItem("回到主界面") {
            dismissQuickMenu()
            onOpenMainApp()
        })
        menuCard.addView(createMenuItem("关闭悬浮球", textColor = Color.parseColor("#FCA5A5")) {
            dismissQuickMenu()
            onCloseService()
        })

        val onRightHalf = params.x + ballSizePx / 2 >= dm.widthPixels / 2
        val menuParams = FrameLayout.LayoutParams(
            dp(220),
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.TOP or if (onRightHalf) Gravity.END else Gravity.START
            topMargin = (params.y - dp(48)).coerceIn(getStatusBarHeight() + dp(16), (dm.heightPixels - dp(290)).coerceAtLeast(dp(100)))
            if (onRightHalf) rightMargin = dp(16) else leftMargin = dp(16)
        }
        backdrop.addView(menuCard, menuParams)

        val windowParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        runCatching {
            windowManager.addView(backdrop, windowParams)
            menuBackdrop = backdrop
        }
    }

    private fun createMenuTitle(title: String): TextView = TextView(context).apply {
        text = title
        setTextColor(Color.parseColor("#94A3B8"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(6), dp(2), dp(6), dp(6))
    }

    private fun createMenuItem(
        label: String,
        textColor: Int = Color.WHITE,
        onClick: () -> Unit
    ): TextView = TextView(context).apply {
        text = label
        setTextColor(textColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setPadding(dp(6), dp(10), dp(6), dp(10))
        val ripple = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
        if (ripple.resourceId != 0) setBackgroundResource(ripple.resourceId)
        setOnClickListener { onClick() }
    }

    private fun createDivider(): View = View(context).apply {
        setBackgroundColor(Color.parseColor("#26FFFFFF"))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            1
        ).apply {
            topMargin = dp(2)
            bottomMargin = dp(2)
        }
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
