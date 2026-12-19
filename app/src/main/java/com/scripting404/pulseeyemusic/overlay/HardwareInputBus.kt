package com.scripting404.pulseeyemusic.overlay

import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object HardwareInputBus {
    private val _pressedKeys = MutableStateFlow<Set<String>>(emptySet())
    val pressedKeys: StateFlow<Set<String>> = _pressedKeys.asStateFlow()

    private val _mouseZone = MutableStateFlow(0)
    val mouseZone: StateFlow<Int> = _mouseZone.asStateFlow()

    fun onKeyEvent(event: KeyEvent) {
        val id = mapKeyCodeToId(event.keyCode) ?: return
        when (event.action) {
            KeyEvent.ACTION_DOWN -> _pressedKeys.update { it + id }
            KeyEvent.ACTION_UP -> _pressedKeys.update { it - id }
        }
    }

    fun setMouseZone(zone: Int) {
        _mouseZone.value = zone
    }

    fun mapKeyCodeToId(keyCode: Int): String? = when (keyCode) {
        KeyEvent.KEYCODE_A -> "a"
        KeyEvent.KEYCODE_B -> "b"
        KeyEvent.KEYCODE_C -> "c"
        KeyEvent.KEYCODE_D -> "d"
        KeyEvent.KEYCODE_E -> "e"
        KeyEvent.KEYCODE_F -> "f"
        KeyEvent.KEYCODE_G -> "g"
        KeyEvent.KEYCODE_H -> "h"
        KeyEvent.KEYCODE_I -> "i"
        KeyEvent.KEYCODE_J -> "j"
        KeyEvent.KEYCODE_K -> "k"
        KeyEvent.KEYCODE_L -> "l"
        KeyEvent.KEYCODE_M -> "m"
        KeyEvent.KEYCODE_N -> "n"
        KeyEvent.KEYCODE_O -> "o"
        KeyEvent.KEYCODE_P -> "p"
        KeyEvent.KEYCODE_Q -> "q"
        KeyEvent.KEYCODE_R -> "r"
        KeyEvent.KEYCODE_S -> "s"
        KeyEvent.KEYCODE_T -> "t"
        KeyEvent.KEYCODE_U -> "u"
        KeyEvent.KEYCODE_V -> "v"
        KeyEvent.KEYCODE_W -> "w"
        KeyEvent.KEYCODE_X -> "x"
        KeyEvent.KEYCODE_Y -> "y"
        KeyEvent.KEYCODE_Z -> "z"
        KeyEvent.KEYCODE_0 -> "0"
        KeyEvent.KEYCODE_1 -> "1"
        KeyEvent.KEYCODE_2 -> "2"
        KeyEvent.KEYCODE_3 -> "3"
        KeyEvent.KEYCODE_4 -> "4"
        KeyEvent.KEYCODE_5 -> "5"
        KeyEvent.KEYCODE_6 -> "6"
        KeyEvent.KEYCODE_7 -> "7"
        KeyEvent.KEYCODE_8 -> "8"
        KeyEvent.KEYCODE_9 -> "9"
        KeyEvent.KEYCODE_SPACE -> "space"
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> "shift"
        KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> "ctrl"
        KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> "alt"
        KeyEvent.KEYCODE_TAB -> "tab"
        KeyEvent.KEYCODE_CAPS_LOCK -> "caps"
        KeyEvent.KEYCODE_ENTER -> "enter"
        KeyEvent.KEYCODE_ESCAPE -> "esc"
        KeyEvent.KEYCODE_GRAVE -> "tilde"
        KeyEvent.KEYCODE_COMMA -> "comma"
        KeyEvent.KEYCODE_PERIOD -> "dot"
        KeyEvent.KEYCODE_SLASH -> "slash"
        KeyEvent.KEYCODE_F1 -> "f1"
        KeyEvent.KEYCODE_F2 -> "f2"
        KeyEvent.KEYCODE_F3 -> "f3"
        KeyEvent.KEYCODE_F4 -> "f4"
        else -> null
    }
}
