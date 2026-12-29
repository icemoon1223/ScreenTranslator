package com.screentranslator.app.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.screentranslator.app.data.model.TextBlockItem
import com.screentranslator.app.util.ServiceStateBus
import java.lang.ref.WeakReference

/**
 * Priority text extraction track using Android AccessibilityService.
 * Fast, low-power, and accurate for native UI apps (X, browsers, chat apps, etc.).
 */
class ScreenTextAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceRef = WeakReference(this)
        ServiceStateBus.setAccessibilityConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Extraction is triggered on demand when the user taps the floating ball.
    }

    override fun onInterrupt() {
        // Nothing to interrupt.
    }

    override fun onDestroy() {
        if (serviceRef?.get() === this) {
            serviceRef = null
        }
        ServiceStateBus.setAccessibilityConnected(false)
        super.onDestroy()
    }

    fun extractVisibleTextBlocks(): List<TextBlockItem> {
        val dm = resources.displayMetrics
        val screenRect = Rect(0, 0, dm.widthPixels, dm.heightPixels)
        val collected = mutableListOf<RawNodeText>()

        // Prefer active application window first
        val activeRoot = rootInActiveWindow
        if (activeRoot != null && activeRoot.packageName?.toString() != packageName) {
            traverseNode(activeRoot, screenRect, collected, depth = 0)
            recycleSafely(activeRoot)
        } else {
            activeRoot?.let { recycleSafely(it) }
        }

        // If active root yielded nothing (e.g., overlay briefly held focus), scan interactive windows
        if (collected.isEmpty()) {
            val windowList = windows ?: emptyList()
            for (window in windowList) {
                val root = window.root ?: continue
                val pkg = root.packageName?.toString().orEmpty()
                if (pkg == packageName || pkg == "com.android.systemui") {
                    recycleSafely(root)
                    continue
                }
                traverseNode(root, screenRect, collected, depth = 0)
                recycleSafely(root)
                if (collected.isNotEmpty()) break
            }
        }

        val deduplicated = deduplicateNodes(collected)
        return deduplicated
            .sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))
            .mapIndexed { index, raw ->
                TextBlockItem(id = index, text = raw.text, bounds = raw.bounds)
            }
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo,
        screenRect: Rect,
        out: MutableList<RawNodeText>,
        depth: Int
    ) {
        if (depth > MAX_DEPTH || out.size >= MAX_NODES) return
        if (!node.isVisibleToUser) return

        val pkg = node.packageName?.toString()
        if (pkg == packageName || pkg == "com.android.systemui") return

        val childCount = node.childCount
        val rawText = node.text?.toString()?.trim().orEmpty()
        val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()

        // Leaf or text-bearing node extraction
        val candidate = when {
            rawText.isNotEmpty() -> rawText
            childCount == 0 && rawDesc.isNotEmpty() -> rawDesc
            else -> ""
        }

        if (isMeaningfulText(candidate)) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (isValidBounds(rect, screenRect)) {
                out.add(RawNodeText(candidate.replace(Regex("\\s+"), " "), rect))
            }
        }

        for (i in 0 until childCount) {
            val child = node.getChild(i) ?: continue
            try {
                traverseNode(child, screenRect, out, depth + 1)
            } finally {
                recycleSafely(child)
            }
        }
    }

    private fun isMeaningfulText(text: String): Boolean {
        if (text.length < 2) return false
        if (text.length > 600) return false
        // Skip pure numbers, timestamps, URLs-only noise, or symbols
        if (!text.any { it.isLetter() }) return false
        return true
    }

    private fun isValidBounds(rect: Rect, screenRect: Rect): Boolean {
        if (rect.width() < 28 || rect.height() < 18) return false
        if (!Rect.intersects(rect, screenRect)) return false
        return rect.intersect(screenRect)
    }

    private fun deduplicateNodes(items: List<RawNodeText>): List<RawNodeText> {
        val result = mutableListOf<RawNodeText>()
        for (item in items) {
            val duplicate = result.any { existing ->
                existing.text == item.text && rectsAlmostEqual(existing.bounds, item.bounds)
            }
            if (!duplicate) {
                result.add(item)
            }
        }
        return result
    }

    private fun rectsAlmostEqual(a: Rect, b: Rect): Boolean {
        val tolerance = 16
        return kotlin.math.abs(a.left - b.left) <= tolerance &&
            kotlin.math.abs(a.top - b.top) <= tolerance &&
            kotlin.math.abs(a.right - b.right) <= tolerance &&
            kotlin.math.abs(a.bottom - b.bottom) <= tolerance
    }

    @Suppress("DEPRECATION")
    private fun recycleSafely(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { node.recycle() }
        }
    }

    private data class RawNodeText(val text: String, val bounds: Rect)

    companion object {
        private const val MAX_DEPTH = 32
        private const val MAX_NODES = 120

        @Volatile
        private var serviceRef: WeakReference<ScreenTextAccessibilityService>? = null

        val instance: ScreenTextAccessibilityService?
            get() = serviceRef?.get()
    }
}
