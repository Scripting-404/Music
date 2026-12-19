package com.scripting404.pulseeyemusic.model

data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val path: String,
    val uriString: String,
    val folderName: String,
    val sizeBytes: Long,
    val dateAddedSec: Long = 0L
)

enum class EdgeSnap { TOP, BOTTOM }

enum class SortMode(val label: String) {
    NEWEST("Terbaru"),
    TITLE("Nama A–Z"),
    ARTIST("Artis"),
    DURATION("Durasi")
}

enum class EyeCenterMode(val label: String) {
    EYE("Mata Natural"),
    REACTIVE_CODE("Kode Frekuensi")
}

enum class VisualizerStyle(val label: String) {
    BARS("Bars"),
    MIRROR("Mirror"),
    WAVE("Wave"),
    DOTS("Dots"),
    NEON_PEAKS("Neon Peaks")
}

enum class ThemePreset(
    val id: String,
    val displayName: String,
    val primaryHex: Long,
    val secondaryHex: Long,
    val accentHex: Long,
    val bgHex: Long,
    val surfaceHex: Long,
    val isRainbow: Boolean = false
) {
    AMOLED_RED("amoled_red", "AMOLED Crimson", 0xFFE8355E, 0xFFFF6B8B, 0xFF00E5FF, 0xFF000000, 0xFF101014),
    DARK("dark", "Dark Obsidian", 0xFF00E5FF, 0xFFB388FF, 0xFF00FFA3, 0xFF06080F, 0xFF111522),
    RAINBOW("rainbow", "Rainbow Neon", 0xFFFF3D81, 0xFF00E5FF, 0xFFFFEA00, 0xFF05050A, 0xFF141422, true),
    CYBERPUNK("cyberpunk", "Cyberpunk", 0xFFFF2A85, 0xFF00F0FF, 0xFFFCEE0A, 0xFF06040C, 0xFF150E24),
    AURORA("aurora", "Aurora Mint", 0xFF00FFA3, 0xFF00C2FF, 0xFF7B61FF, 0xFF040B0D, 0xFF0D1E22),
    SUNSET("sunset", "Sunset Gold", 0xFFFF7A18, 0xFFFF2E63, 0xFFFFD166, 0xFF0D070A, 0xFF1E1117),
    MONO("mono", "Monochrome", 0xFFFFFFFF, 0xFFB0BEC5, 0xFF78909C, 0xFF000000, 0xFF14161A)
}

enum class RepeatMode { OFF, ALL, ONE }

enum class VirtualizerMode(val label: String) {
    KEYBOARD_ONLY("Keyboard Only"),
    MOUSE_ONLY("Mouse Only"),
    BOTH("Both")
}

enum class KeyboardPreset(val label: String) {
    GAMING("Gaming (NohBoard)"),
    STANDARD("Standard Full"),
    MACRO("Macro Pad"),
    CUSTOM("Custom Code")
}

data class CustomKeySpec(
    val id: String,
    val label: String,
    val x: Float,
    val y: Float,
    val w: Float = 1f,
    val h: Float = 1f,
    val idleColorHex: Long = 0xAA0C1026,
    val activeColorHex: Long = 0xFFE8355E,
    val borderColorHex: Long = 0xFFFFFFFF,
    val textColorHex: Long = 0xFFFFFFFF,
    val selected: Boolean = false
)

data class VisualizerConfig(
    val edgeSnap: EdgeSnap = EdgeSnap.BOTTOM,
    val offsetX: Int = 0,
    val widthPx: Int = 980,
    val heightDp: Int = 82,
    val barCount: Int = 64,
    val style: VisualizerStyle = VisualizerStyle.BARS,
    val sensitivity: Float = 1.65f,
    val allowUnlimitedHeight: Boolean = true,
    val attack: Float = 0.72f,
    val release: Float = 0.24f,
    val locked: Boolean = false,
    val showBackgroundGlow: Boolean = false,
    val rhythmRandomColor: Boolean = false,
    val eyeCenterMode: EyeCenterMode = EyeCenterMode.EYE
)

data class EqConfig(
    val enabled: Boolean = false,
    val presetName: String = "Flat",
    val bandLevels: List<Int> = listOf(0, 0, 0, 0, 0),
    val bassBoostStrength: Int = 350,
    val virtualizerStrength: Int = 250
)

data class VirtualizerConfig(
    val mode: VirtualizerMode = VirtualizerMode.BOTH,
    val preset: KeyboardPreset = KeyboardPreset.STANDARD,
    val kbX: Int = 24,
    val kbY: Int = 300,
    val kbWidthDp: Int = 330,
    val kbHeightDp: Int = 170,
    val scale: Float = 1.0f,
    val mouseX: Int = 360,
    val mouseY: Int = 300,
    val mouseSizeDp: Int = 110,
    val slant: Float = 0.22f,
    val opacity: Float = 0.90f,
    val locked: Boolean = false,
    val customCodeJson: String = DEFAULT_STANDARD_JSON,
    val selectedKeyIds: Set<String> = emptySet(),
    val idleColorHex: Long = 0xB80E1238,
    val clickColorHex: Long = 0xFFE8355E
) {
    companion object {
        const val DEFAULT_GAMING_JSON = """{
  "name": "Gaming NohBoard",
  "slant": 0.24,
  "keys": [
    { "id": "1", "label": "1", "x": 1.0, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "2", "label": "2", "x": 2.02, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "3", "label": "3", "x": 3.04, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "4", "label": "4", "x": 4.06, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "5", "label": "5", "x": 5.08, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "tab", "label": "TAB", "x": 0.0, "y": 1.04, "w": 1.05, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "q", "label": "Q", "x": 1.12, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "w", "label": "W", "x": 2.14, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FF00E5FF", "border": "#FFFFFFFF" },
    { "id": "e", "label": "E", "x": 3.16, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "r", "label": "R", "x": 4.18, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "t", "label": "T", "x": 5.20, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "a", "label": "A", "x": 1.25, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FF00E5FF", "border": "#FFFFFFFF" },
    { "id": "s", "label": "S", "x": 2.27, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FF00E5FF", "border": "#FFFFFFFF" },
    { "id": "d", "label": "D", "x": 3.29, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FF00E5FF", "border": "#FFFFFFFF" },
    { "id": "f", "label": "F", "x": 4.31, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "g", "label": "G", "x": 5.33, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "tilde", "label": "~", "x": 0.0, "y": 3.12, "w": 1.05, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "z", "label": "Z", "x": 1.12, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "x", "label": "X", "x": 2.14, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "c", "label": "C", "x": 3.16, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "v", "label": "V", "x": 4.18, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "b", "label": "B", "x": 5.20, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "ctrl", "label": "CTRL", "x": 0.0, "y": 4.16, "w": 1.05, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "alt", "label": "ALT", "x": 2.14, "y": 4.16, "w": 1.05, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "space", "label": "", "x": 3.26, "y": 4.16, "w": 2.89, "h": 0.95, "idle": "#CC000000", "active": "#FFE8355E", "border": "#FFFFFFFF" },
    { "id": "shift", "label": "SHIFT", "x": 6.26, "y": 3.12, "w": 1.2, "h": 0.95, "idle": "#CC000000", "active": "#FF00FFA3", "border": "#FFFFFFFF" }
  ]
}"""

        const val DEFAULT_STANDARD_JSON = """{
  "name": "Standard Full",
  "slant": 0.22,
  "keys": [
    { "id": "tilde", "label": "~", "x": 0.0, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#FFD9A3CD", "active": "#FFFFFFFF", "border": "#FFFFFFFF" },
    { "id": "1", "label": "1", "x": 1.02, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "2", "label": "2", "x": 2.04, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#FFD9A3CD", "active": "#FFFFFFFF", "border": "#FFFFFFFF" },
    { "id": "3", "label": "3", "x": 3.06, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "4", "label": "4", "x": 4.08, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "5", "label": "5", "x": 5.10, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "6", "label": "6", "x": 6.12, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "7", "label": "7", "x": 7.14, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "8", "label": "8", "x": 8.16, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "9", "label": "9", "x": 9.18, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "0", "label": "0", "x": 10.20, "y": 0.0, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "tab", "label": "TAB", "x": 0.0, "y": 1.04, "w": 1.05, "h": 0.95, "idle": "#CC16302B", "active": "#FF80FFCC", "border": "#FFB8FFE0" },
    { "id": "q", "label": "Q", "x": 1.12, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "w", "label": "W", "x": 2.14, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "e", "label": "E", "x": 3.16, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "r", "label": "R", "x": 4.18, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "t", "label": "T", "x": 5.20, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "y", "label": "Y", "x": 6.22, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "u", "label": "U", "x": 7.24, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "i", "label": "I", "x": 8.26, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "o", "label": "O", "x": 9.28, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "p", "label": "P", "x": 10.30, "y": 1.04, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "caps", "label": "CAPS", "x": 0.0, "y": 2.08, "w": 1.2, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "a", "label": "A", "x": 1.27, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "s", "label": "S", "x": 2.29, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "d", "label": "D", "x": 3.31, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "f", "label": "F", "x": 4.33, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "g", "label": "G", "x": 5.35, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "h", "label": "H", "x": 6.37, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "j", "label": "J", "x": 7.39, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "k", "label": "K", "x": 8.41, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "l", "label": "L", "x": 9.43, "y": 2.08, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "enter", "label": "ENTER", "x": 10.45, "y": 2.08, "w": 1.1, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "shift", "label": "SHIFT", "x": 0.0, "y": 3.12, "w": 1.15, "h": 0.95, "idle": "#CC16302B", "active": "#FF80FFCC", "border": "#FFB8FFE0" },
    { "id": "z", "label": "Z", "x": 1.22, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "x", "label": "X", "x": 2.24, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "c", "label": "C", "x": 3.26, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "v", "label": "V", "x": 4.28, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "b", "label": "B", "x": 5.30, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "n", "label": "N", "x": 6.32, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "m", "label": "M", "x": 7.34, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "comma", "label": ",", "x": 8.36, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "dot", "label": ".", "x": 9.38, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "slash", "label": "/", "x": 10.40, "y": 3.12, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "esc", "label": "ESC", "x": 0.0, "y": 4.16, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "ctrl", "label": "CTRL", "x": 1.02, "y": 4.16, "w": 1.05, "h": 0.95, "idle": "#FFD9A3CD", "active": "#FFFFFFFF", "border": "#FFFFFFFF" },
    { "id": "alt", "label": "ALT", "x": 2.14, "y": 4.16, "w": 1.0, "h": 0.95, "idle": "#FFD9A3CD", "active": "#FFFFFFFF", "border": "#FFFFFFFF" },
    { "id": "space", "label": "", "x": 3.21, "y": 4.16, "w": 3.05, "h": 0.95, "idle": "#FFD9A3CD", "active": "#FFFFFFFF", "border": "#FFFFFFFF" },
    { "id": "f1", "label": "F1", "x": 6.38, "y": 4.16, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "f2", "label": "F2", "x": 7.40, "y": 4.16, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "f3", "label": "F3", "x": 8.42, "y": 4.16, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" },
    { "id": "f4", "label": "F4", "x": 9.44, "y": 4.16, "w": 0.95, "h": 0.95, "idle": "#CC121647", "active": "#FFD9A3CD", "border": "#FFFFFFFF" }
  ]
}"""

        const val DEFAULT_MACRO_JSON = """{
  "name": "Macro 2x2",
  "slant": 0.16,
  "keys": [
    { "id": "m1", "label": "M1", "x": 0.0, "y": 0.0, "w": 1.4, "h": 1.2, "idle": "#CC121647", "active": "#FF00FFA3", "border": "#FFFFFFFF" },
    { "id": "m2", "label": "M2", "x": 1.5, "y": 0.0, "w": 1.4, "h": 1.2, "idle": "#CC121647", "active": "#FFFFD166", "border": "#FFFFFFFF" },
    { "id": "m3", "label": "M3", "x": 0.0, "y": 1.3, "w": 1.4, "h": 1.2, "idle": "#CC121647", "active": "#FFFF2A85", "border": "#FFFFFFFF" },
    { "id": "m4", "label": "M4", "x": 1.5, "y": 1.3, "w": 1.4, "h": 1.2, "idle": "#CC121647", "active": "#FF00E5FF", "border": "#FFFFFFFF" }
  ]
}"""
    }
}

data class PlayerSnapshot(
    val tracks: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.ALL,
    val bands: FloatArray = FloatArray(64),
    val bassEnergy: Float = 0f,
    val peakFreqHz: Int = 0,
    val usingRustEngine: Boolean = false,
    val scanning: Boolean = false,
    val scanStatus: String = ""
) {
    val currentTrack: Track?
        get() = tracks.getOrNull(currentIndex)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PlayerSnapshot) return false
        return currentIndex == other.currentIndex &&
            isPlaying == other.isPlaying &&
            positionMs == other.positionMs &&
            durationMs == other.durationMs &&
            shuffle == other.shuffle &&
            repeatMode == other.repeatMode &&
            bassEnergy == other.bassEnergy &&
            peakFreqHz == other.peakFreqHz &&
            usingRustEngine == other.usingRustEngine &&
            scanning == other.scanning &&
            scanStatus == other.scanStatus &&
            tracks.size == other.tracks.size &&
            bands.contentEquals(other.bands)
    }

    override fun hashCode(): Int {
        return currentIndex * 31 + (if (isPlaying) 1 else 0) + positionMs.toInt() + tracks.size
    }
}
