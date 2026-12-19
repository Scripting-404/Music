package com.scripting404.pulseeyemusic.overlay

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pusat input keyboard/mouse fisik (USB / OTG / Bluetooth).
 *
 * v2:
 * - memetakan SEMUA tombol (huruf, angka, F1-F12, panah, numpad, simbol, dll)
 *   dan tombol tak dikenal tetap bisa dipakai lewat nama bawaan Android (mis. "page_up")
 * - hanya menerima event dari keyboard fisik (tombol volume/daya HP diabaikan)
 * - pelacak per-keyCode: SHIFT kiri+kanan ditangani benar
 * - penjaga "tombol nyangkut": modifier disinkronkan dari metaState, tombol biasa kedaluwarsa otomatis
 * - deteksi keberadaan keyboard/mouse fisik secara real-time
 */
object HardwareInputBus {
    private val _pressedKeys = MutableStateFlow<Set<String>>(emptySet())
    val pressedKeys: StateFlow<Set<String>> = _pressedKeys.asStateFlow()

    private val _mouseZone = MutableStateFlow(0)
    val mouseZone: StateFlow<Int> = _mouseZone.asStateFlow()

    private val _keyboardPresent = MutableStateFlow(false)
    val keyboardPresent: StateFlow<Boolean> = _keyboardPresent.asStateFlow()

    private val _mousePresent = MutableStateFlow(false)
    val mousePresent: StateFlow<Boolean> = _mousePresent.asStateFlow()

    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private val downCodes = HashMap<Int, String>()
    private val lastSeen = HashMap<Int, Long>()
    private val modifierIds = setOf("shift", "ctrl", "alt", "win", "caps")
    private const val STALE_MS = 1600L

    private val watchdog = object : Runnable {
        override fun run() {
            if (downCodes.isEmpty()) return
            val now = SystemClock.uptimeMillis()
            val stale = downCodes.entries
                .filter { it.value !in modifierIds && now - (lastSeen[it.key] ?: 0L) > STALE_MS }
                .map { it.key }
            if (stale.isNotEmpty()) {
                stale.forEach { downCodes.remove(it); lastSeen.remove(it) }
                publish()
            }
            if (downCodes.isNotEmpty()) handler.postDelayed(this, 500L)
        }
    }

    private val clearZone = Runnable { _mouseZone.value = 0 }

    private val systemKeys = setOf(
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
        KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_CAMERA, KeyEvent.KEYCODE_HEADSETHOOK,
        KeyEvent.KEYCODE_APP_SWITCH, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_WAKEUP
    )

    private val keyMap: Map<Int, String> by lazy {
        val m = HashMap<Int, String>()
        for (i in 0..25) m[KeyEvent.KEYCODE_A + i] = ('a' + i).toString()
        for (i in 0..9) m[KeyEvent.KEYCODE_0 + i] = i.toString()
        for (i in 0..11) m[KeyEvent.KEYCODE_F1 + i] = "f${i + 1}"
        for (i in 0..9) m[KeyEvent.KEYCODE_NUMPAD_0 + i] = "num$i"
        m[KeyEvent.KEYCODE_SPACE] = "space"
        m[KeyEvent.KEYCODE_SHIFT_LEFT] = "shift"
        m[KeyEvent.KEYCODE_SHIFT_RIGHT] = "shift"
        m[KeyEvent.KEYCODE_CTRL_LEFT] = "ctrl"
        m[KeyEvent.KEYCODE_CTRL_RIGHT] = "ctrl"
        m[KeyEvent.KEYCODE_ALT_LEFT] = "alt"
        m[KeyEvent.KEYCODE_ALT_RIGHT] = "alt"
        m[KeyEvent.KEYCODE_META_LEFT] = "win"
        m[KeyEvent.KEYCODE_META_RIGHT] = "win"
        m[KeyEvent.KEYCODE_TAB] = "tab"
        m[KeyEvent.KEYCODE_CAPS_LOCK] = "caps"
        m[KeyEvent.KEYCODE_ENTER] = "enter"
        m[KeyEvent.KEYCODE_NUMPAD_ENTER] = "enter"
        m[KeyEvent.KEYCODE_ESCAPE] = "esc"
        m[KeyEvent.KEYCODE_DEL] = "bksp"
        m[KeyEvent.KEYCODE_FORWARD_DEL] = "del"
        m[KeyEvent.KEYCODE_INSERT] = "ins"
        m[KeyEvent.KEYCODE_MOVE_HOME] = "home"
        m[KeyEvent.KEYCODE_MOVE_END] = "end"
        m[KeyEvent.KEYCODE_PAGE_UP] = "pgup"
        m[KeyEvent.KEYCODE_PAGE_DOWN] = "pgdn"
        m[KeyEvent.KEYCODE_DPAD_UP] = "up"
        m[KeyEvent.KEYCODE_DPAD_DOWN] = "down"
        m[KeyEvent.KEYCODE_DPAD_LEFT] = "left"
        m[KeyEvent.KEYCODE_DPAD_RIGHT] = "right"
        m[KeyEvent.KEYCODE_GRAVE] = "tilde"
        m[KeyEvent.KEYCODE_MINUS] = "minus"
        m[KeyEvent.KEYCODE_EQUALS] = "equals"
        m[KeyEvent.KEYCODE_LEFT_BRACKET] = "lbracket"
        m[KeyEvent.KEYCODE_RIGHT_BRACKET] = "rbracket"
        m[KeyEvent.KEYCODE_BACKSLASH] = "backslash"
        m[KeyEvent.KEYCODE_SEMICOLON] = "semicolon"
        m[KeyEvent.KEYCODE_APOSTROPHE] = "quote"
        m[KeyEvent.KEYCODE_COMMA] = "comma"
        m[KeyEvent.KEYCODE_PERIOD] = "dot"
        m[KeyEvent.KEYCODE_SLASH] = "slash"
        m[KeyEvent.KEYCODE_NUMPAD_ADD] = "num_add"
        m[KeyEvent.KEYCODE_NUMPAD_SUBTRACT] = "num_sub"
        m[KeyEvent.KEYCODE_NUMPAD_MULTIPLY] = "num_mul"
        m[KeyEvent.KEYCODE_NUMPAD_DIVIDE] = "num_div"
        m[KeyEvent.KEYCODE_NUMPAD_DOT] = "num_dot"
        m[KeyEvent.KEYCODE_NUM_LOCK] = "numlock"
        m[KeyEvent.KEYCODE_SCROLL_LOCK] = "scrlk"
        m[KeyEvent.KEYCODE_BREAK] = "pause"
        m[KeyEvent.KEYCODE_SYSRQ] = "prtsc"
        m
    }

    /** ID tombol untuk keyCode. Tombol tak dikenal -> nama bawaan Android (huruf kecil, tanpa KEYCODE_). */
    fun mapKeyCodeToId(keyCode: Int): String? {
        keyMap[keyCode]?.let { return it }
        if (keyCode in systemKeys || keyCode == KeyEvent.KEYCODE_UNKNOWN) return null
        return KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_").lowercase()
    }

    private fun isHardwareKeyboardEvent(event: KeyEvent): Boolean {
        val dev = event.device ?: return event.keyCode !in systemKeys
        if (dev.isVirtual) return false
        if (dev.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC) return event.keyCode !in systemKeys
        // Perangkat non-alfabet (tombol bawaan HP): hanya terima tombol yang jelas dikenal
        return (dev.sources and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD &&
            event.keyCode !in systemKeys && keyMap.containsKey(event.keyCode)
    }

    fun onKeyEvent(event: KeyEvent) {
        if (!isHardwareKeyboardEvent(event)) return
        val id = mapKeyCodeToId(event.keyCode) ?: return
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                downCodes[event.keyCode] = id
                lastSeen[event.keyCode] = SystemClock.uptimeMillis()
            }
            KeyEvent.ACTION_UP -> {
                downCodes.remove(event.keyCode)
                lastSeen.remove(event.keyCode)
            }
            else -> return
        }
        syncModifiers(event)
        publish()
    }

    /** Jika metaState bilang modifier sudah dilepas tetapi masih tercatat "ditekan" -> bersihkan. */
    private fun syncModifiers(event: KeyEvent) {
        val meta = event.metaState
        fun drop(id: String) {
            val it = downCodes.entries.iterator()
            while (it.hasNext()) {
                val e = it.next()
                if (e.value == id && e.key != event.keyCode) { it.remove(); lastSeen.remove(e.key) }
            }
        }
        if (meta and KeyEvent.META_SHIFT_ON == 0) drop("shift")
        if (meta and KeyEvent.META_CTRL_ON == 0) drop("ctrl")
        if (meta and KeyEvent.META_ALT_ON == 0) drop("alt")
        if (meta and KeyEvent.META_META_ON == 0) drop("win")
    }

    private fun publish() {
        _pressedKeys.value = downCodes.values.toSet()
        handler.removeCallbacks(watchdog)
        if (downCodes.isNotEmpty()) handler.postDelayed(watchdog, 500L)
    }

    /** Dipanggil saat overlay muncul / service aksesibilitas tersambung: tidak ada tombol yang menyala. */
    fun clear() {
        downCodes.clear()
        lastSeen.clear()
        publish()
        _mouseZone.value = 0
    }

    fun setServiceConnected(connected: Boolean) {
        _serviceConnected.value = connected
    }

    fun setMouseZone(zone: Int) {
        _mouseZone.value = zone
    }

    /** Nyalakan indikator tombol mouse sesaat (klik hanya terdeteksi sebagai kedipan). */
    fun flashMouse(zone: Int) {
        _mouseZone.value = zone
        handler.removeCallbacks(clearZone)
        handler.postDelayed(clearZone, 140L)
    }

    // ---------- deteksi perangkat ----------

    private var deviceListener: InputManager.InputDeviceListener? = null
    private var watchers = 0

    fun startDeviceWatch(context: Context) {
        watchers++
        if (deviceListener != null) { refreshDevices(); return }
        try {
            val im = context.applicationContext.getSystemService(Context.INPUT_SERVICE) as InputManager
            val l = object : InputManager.InputDeviceListener {
                override fun onInputDeviceAdded(deviceId: Int) { refreshDevices() }
                override fun onInputDeviceRemoved(deviceId: Int) { refreshDevices(); clear() }
                override fun onInputDeviceChanged(deviceId: Int) { refreshDevices() }
            }
            im.registerInputDeviceListener(l, handler)
            deviceListener = l
        } catch (_: Exception) {}
        refreshDevices()
    }

    fun stopDeviceWatch(context: Context) {
        watchers = (watchers - 1).coerceAtLeast(0)
        if (watchers > 0) return
        try {
            val im = context.applicationContext.getSystemService(Context.INPUT_SERVICE) as InputManager
            deviceListener?.let { im.unregisterInputDeviceListener(it) }
        } catch (_: Exception) {}
        deviceListener = null
    }

    fun refreshDevices() {
        var kb = false
        var ms = false
        try {
            for (id in InputDevice.getDeviceIds()) {
                val d = InputDevice.getDevice(id) ?: continue
                if (d.isVirtual) continue
                val src = d.sources
                if (d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC &&
                    (src and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD) kb = true
                if ((src and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE) ms = true
            }
        } catch (_: Exception) {}
        _keyboardPresent.value = kb
        _mousePresent.value = ms
    }
}
