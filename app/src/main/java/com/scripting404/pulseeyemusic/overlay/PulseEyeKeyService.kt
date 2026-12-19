package com.scripting404.pulseeyemusic.overlay

import android.accessibilityservice.AccessibilityService
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

class PulseEyeKeyService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event != null) {
            HardwareInputBus.onKeyEvent(event)
        }
        // Always return false so physical keyboard continues typing/playing normally in games/apps!
        return false
    }
}
