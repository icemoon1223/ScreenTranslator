package com.screentranslator.app.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight process-local state bus shared between foreground services and UI ViewModel.
 */
object ServiceStateBus {
    private val _overlayRunning = MutableStateFlow(false)
    val overlayRunning: StateFlow<Boolean> = _overlayRunning.asStateFlow()

    private val _screenCaptureReady = MutableStateFlow(false)
    val screenCaptureReady: StateFlow<Boolean> = _screenCaptureReady.asStateFlow()

    private val _accessibilityConnected = MutableStateFlow(false)
    val accessibilityConnected: StateFlow<Boolean> = _accessibilityConnected.asStateFlow()

    private val _lastErrorMessage = MutableStateFlow<String?>(null)
    val lastErrorMessage: StateFlow<String?> = _lastErrorMessage.asStateFlow()

    fun setOverlayRunning(running: Boolean) {
        _overlayRunning.value = running
    }

    fun setScreenCaptureReady(ready: Boolean) {
        _screenCaptureReady.value = ready
    }

    fun setAccessibilityConnected(connected: Boolean) {
        _accessibilityConnected.value = connected
    }

    fun postError(message: String?) {
        _lastErrorMessage.value = message
    }
}
