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
    val sizeBytes: Long
)

enum class EdgeSnap {
    TOP,
    BOTTOM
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
    DARK("dark", "Dark Obsidian", 0xFF00E5FF, 0xFFB388FF, 0xFF00FFA3, 0xFF090C16, 0xFF12182B),
    RAINBOW("rainbow", "Rainbow Neon", 0xFFFF3D81, 0xFF00E5FF, 0xFFFFEA00, 0xFF0A0A14, 0xFF17172A, true),
    CYBERPUNK("cyberpunk", "Cyberpunk", 0xFFFF2A85, 0xFF00F0FF, 0xFFFCEE0A, 0xFF0B0816, 0xFF18112E),
    AURORA("aurora", "Aurora Mint", 0xFF00FFA3, 0xFF00C2FF, 0xFF7B61FF, 0xFF071316, 0xFF0F2429),
    SUNSET("sunset", "Sunset Gold", 0xFFFF7A18, 0xFFFF2E63, 0xFFFFD166, 0xFF150C12, 0xFF25151F),
    PASTEL("pastel", "Pastel Dream", 0xFFA8DADC, 0xFFF4ACB7, 0xFFCDB4DB, 0xFF141522, 0xFF202236),
    MONO("mono", "Monochrome", 0xFFFFFFFF, 0xFFB0BEC5, 0xFF78909C, 0xFF090A0D, 0xFF16191F)
}

enum class RepeatMode { OFF, ALL, ONE }

enum class VirtualizerMode(val label: String) {
    KEYBOARD_ONLY("Keyboard Only"),
    MOUSE_ONLY("Mouse Cursor Only"),
    BOTH("Both")
}

enum class KeyboardPreset(val label: String) {
    GAMING("Gaming WASD"),
    COMPACT("Compact"),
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
    val idleColorHex: Long = 0xCC12182B,
    val activeColorHex: Long = 0xFF00E5FF,
    val borderColorHex: Long = 0xAA00E5FF,
    val textColorHex: Long = 0xFFFFFFFF,
    val selected: Boolean = false
)

data class VisualizerConfig(
    val edgeSnap: EdgeSnap = EdgeSnap.BOTTOM,
    val offsetX: Int = 0,
    val widthPx: Int = 920,
    val heightDp: Int = 78,
    val barCount: Int = 36,
    val style: VisualizerStyle = VisualizerStyle.BARS,
    val sensitivity: Float = 1.45f,
    val attack: Float = 0.62f,
    val release: Float = 0.22f,
    val locked: Boolean = false,
    val showBackgroundGlow: Boolean = true
)

data class VirtualizerConfig(
    val mode: VirtualizerMode = VirtualizerMode.BOTH,
    val preset: KeyboardPreset = KeyboardPreset.GAMING,
    val kbX: Int = 40,
    val kbY: Int = 320,
    val kbWidthDp: Int = 270,
    val kbHeightDp: Int = 175,
    val mouseX: Int = 330,
    val mouseY: Int = 320,
    val mouseSizeDp: Int = 86,
    val opacity: Float = 0.88f,
    val locked: Boolean = false,
    val customCodeJson: String = DEFAULT_GAMING_JSON,
    val selectedKeyIds: Set<String> = emptySet(),
    val idleColorHex: Long = 0xCC12182B,
    val clickColorHex: Long = 0xFF00E5FF
) {
    companion object {
        const val DEFAULT_GAMING_JSON = """{
  "name": "Gaming WASD",
  "keys": [
    { "id": "q", "label": "Q", "x": 0.0, "y": 0.0, "w": 1.0, "h": 1.0, "idle": "#CC12182B", "active": "#FF00E5FF" },
    { "id": "w", "label": "W", "x": 1.1, "y": 0.0, "w": 1.0, "h": 1.0, "idle": "#CC1B2644", "active": "#FFFF2A85" },
    { "id": "e", "label": "E", "x": 2.2, "y": 0.0, "w": 1.0, "h": 1.0, "idle": "#CC12182B", "active": "#FF00E5FF" },
    { "id": "r", "label": "R", "x": 3.3, "y": 0.0, "w": 1.0, "h": 1.0, "idle": "#CC12182B", "active": "#FF00FFA3" },
    { "id": "a", "label": "A", "x": 0.0, "y": 1.1, "w": 1.0, "h": 1.0, "idle": "#CC1B2644", "active": "#FFFF2A85" },
    { "id": "s", "label": "S", "x": 1.1, "y": 1.1, "w": 1.0, "h": 1.0, "idle": "#CC1B2644", "active": "#FFFF2A85" },
    { "id": "d", "label": "D", "x": 2.2, "y": 1.1, "w": 1.0, "h": 1.0, "idle": "#CC1B2644", "active": "#FFFF2A85" },
    { "id": "f", "label": "F", "x": 3.3, "y": 1.1, "w": 1.0, "h": 1.0, "idle": "#CC12182B", "active": "#FFFFD166" },
    { "id": "shift", "label": "SHF", "x": 0.0, "y": 2.2, "w": 1.4, "h": 0.9, "idle": "#CC12182B", "active": "#FFB388FF" },
    { "id": "space", "label": "SPACE", "x": 1.5, "y": 2.2, "w": 2.8, "h": 0.9, "idle": "#CC162038", "active": "#FF00FFA3" }
  ]
}"""

        const val DEFAULT_COMPACT_JSON = """{
  "name": "Compact Pad",
  "keys": [
    { "id": "1", "label": "1", "x": 0.0, "y": 0.0, "w": 1.0, "h": 1.0, "idle": "#CC12182B", "active": "#FF00E5FF" },
    { "id": "2", "label": "2", "x": 1.1, "y": 0.0, "w": 1.0, "h": 1.0, "idle": "#CC12182B", "active": "#FF00E5FF" },
    { "id": "3", "label": "3", "x": 2.2, "y": 0.0, "w": 1.0, "h": 1.0, "idle": "#CC12182B", "active": "#FF00E5FF" },
    { "id": "z", "label": "Z", "x": 0.0, "y": 1.1, "w": 1.0, "h": 1.0, "idle": "#CC12182B", "active": "#FFFF2A85" },
    { "id": "x", "label": "X", "x": 1.1, "y": 1.1, "w": 1.0, "h": 1.0, "idle": "#CC12182B", "active": "#FFFF2A85" },
    { "id": "c", "label": "C", "x": 2.2, "y": 1.1, "w": 1.0, "h": 1.0, "idle": "#CC12182B", "active": "#FFFF2A85" }
  ]
}"""

        const val DEFAULT_MACRO_JSON = """{
  "name": "Macro 2x2",
  "keys": [
    { "id": "m1", "label": "M1", "x": 0.0, "y": 0.0, "w": 1.4, "h": 1.2, "idle": "#CC12182B", "active": "#FF00FFA3" },
    { "id": "m2", "label": "M2", "x": 1.5, "y": 0.0, "w": 1.4, "h": 1.2, "idle": "#CC12182B", "active": "#FFFFD166" },
    { "id": "m3", "label": "M3", "x": 0.0, "y": 1.3, "w": 1.4, "h": 1.2, "idle": "#CC12182B", "active": "#FFFF2A85" },
    { "id": "m4", "label": "M4", "x": 1.5, "y": 1.3, "w": 1.4, "h": 1.2, "idle": "#CC12182B", "active": "#FF00E5FF" }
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
    val bands: FloatArray = FloatArray(36),
    val bassEnergy: Float = 0f,
    val usingRustEngine: Boolean = false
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
            usingRustEngine == other.usingRustEngine &&
            tracks.size == other.tracks.size &&
            bands.contentEquals(other.bands)
    }

    override fun hashCode(): Int {
        return currentIndex * 31 + (if (isPlaying) 1 else 0) + positionMs.toInt()
    }
}
