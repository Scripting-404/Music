package com.scripting404.pulseeyemusic.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Service aksesibilitas HANYA untuk membaca tombol keyboard fisik agar overlay ikut menyala.
 * Tidak membaca isi layar dan tidak mengubah/menahan input (selalu return false).
 */
class PulseEyeKeyService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        HardwareInputBus.clear()
        HardwareInputBus.setServiceConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {
        HardwareInputBus.clear()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        HardwareInputBus.setServiceConnected(false)
        HardwareInputBus.clear()
        return super.onUnbind(intent)
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event != null) HardwareInputBus.onKeyEvent(event)
        // Selalu false: keyboard fisik tetap bekerja normal di game/aplikasi lain.
        return false
    }
}
