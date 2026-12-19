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
    GAMING("Gaming (WASD)"),
    STANDARD("Standar Lengkap"),
    COMPACT("Ringkas"),
    MACRO("Macro Pad"),
    CUSTOM("Kode Kustom")
}

enum class VisualizerStatus { IDLE, LIVE, NO_PERMISSION, UNAVAILABLE }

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
    val heightDp: Int = 96,
    val barCount: Int = 48,
    val style: VisualizerStyle = VisualizerStyle.BARS,
    /** Gain dalam dB (-12..+24). 0 dB = normal. Mudah diatur, tidak ada batas "naik" lagi. */
    val gainDb: Float = 0f,
    /** Auto-gain: level otomatis menyesuaikan keras-pelannya lagu agar bar tidak penuh terus. */
    val autoGain: Boolean = true,
    /** Skala tinggi bar di layar (0.5x..3x). Bar tetap dipotong rapi di tepi overlay. */
    val heightScale: Float = 1.0f,
    val attack: Float = 0.62f,
    val release: Float = 0.22f,
    val locked: Boolean = false,
    val showBackgroundGlow: Boolean = false,
    val rhythmRandomColor: Boolean = false,
    val eyeCenterMode: EyeCenterMode = EyeCenterMode.EYE
) {
    /** Gain linear untuk mesin DSP. */
    val gainLinear: Float
        get() = Math.pow(10.0, gainDb / 20.0).toFloat()

    companion object {
        const val GAIN_MIN_DB = -12f
        const val GAIN_MAX_DB = 24f
    }
}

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
    val kbWidthDp: Int = 380,
    val kbHeightDp: Int = 150,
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
        val DEFAULT_GAMING_JSON: String = KeyboardLayouts.gaming()
        val DEFAULT_STANDARD_JSON: String = KeyboardLayouts.standard()
        val DEFAULT_COMPACT_JSON: String = KeyboardLayouts.compact()
        val DEFAULT_MACRO_JSON: String = KeyboardLayouts.macro()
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
    val visualizerStatus: VisualizerStatus = VisualizerStatus.IDLE,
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
            visualizerStatus == other.visualizerStatus &&
            scanning == other.scanning &&
            scanStatus == other.scanStatus &&
            tracks.size == other.tracks.size &&
            bands.contentEquals(other.bands)
    }

    override fun hashCode(): Int {
        return currentIndex * 31 + (if (isPlaying) 1 else 0) + positionMs.toInt() + tracks.size
    }
}
