package com.scripting404.pulseeyemusic.data

import android.content.Context
import android.content.SharedPreferences
import com.scripting404.pulseeyemusic.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

object AppPrefs {
    private const val PREF_NAME = "pulseeye_prefs"
    private lateinit var prefs: SharedPreferences

    private val _theme = MutableStateFlow(ThemePreset.AMOLED_RED)
    val theme: StateFlow<ThemePreset> = _theme.asStateFlow()

    private val _visualizer = MutableStateFlow(VisualizerConfig())
    val visualizer: StateFlow<VisualizerConfig> = _visualizer.asStateFlow()

    private val _virtualizer = MutableStateFlow(VirtualizerConfig())
    val virtualizer: StateFlow<VirtualizerConfig> = _virtualizer.asStateFlow()

    private val _eq = MutableStateFlow(EqConfig())
    val eq: StateFlow<EqConfig> = _eq.asStateFlow()

    private val _sortMode = MutableStateFlow(SortMode.NEWEST)
    val sortMode: StateFlow<SortMode> = _sortMode.asStateFlow()

    private val _favorites = MutableStateFlow<Set<String>>(emptySet())
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    private val _freqOverlayActive = MutableStateFlow(false)
    val freqOverlayActive: StateFlow<Boolean> = _freqOverlayActive.asStateFlow()

    private val _eyeOverlayActive = MutableStateFlow(false)
    val eyeOverlayActive: StateFlow<Boolean> = _eyeOverlayActive.asStateFlow()

    private val _virtOverlayActive = MutableStateFlow(false)
    val virtOverlayActive: StateFlow<Boolean> = _virtOverlayActive.asStateFlow()

    private val _eyePos = MutableStateFlow(Pair(80, 380))
    val eyePos: StateFlow<Pair<Int, Int>> = _eyePos.asStateFlow()

    private val _languageTag = MutableStateFlow("")
    val languageTag: StateFlow<String> = _languageTag.asStateFlow()

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        migrateIfNeeded()
        val tId = prefs.getString("theme_id", ThemePreset.AMOLED_RED.id)
        _theme.value = ThemePreset.entries.firstOrNull { it.id == tId } ?: ThemePreset.AMOLED_RED

        _visualizer.value = VisualizerConfig(
            edgeSnap = if (prefs.getString("vis_edge", "BOTTOM") == "TOP") EdgeSnap.TOP else EdgeSnap.BOTTOM,
            offsetX = prefs.getInt("vis_offset_x", 0),
            widthPx = prefs.getInt("vis_width_px", 980),
            heightDp = prefs.getInt("vis_height_dp", 96),
            barCount = prefs.getInt("vis_bar_count", 48).coerceIn(16, 128),
            style = VisualizerStyle.entries.firstOrNull {
                it.name == prefs.getString("vis_style", VisualizerStyle.BARS.name)
            } ?: VisualizerStyle.BARS,
            gainDb = prefs.getFloat("vis_gain_db", 0f).coerceIn(VisualizerConfig.GAIN_MIN_DB, VisualizerConfig.GAIN_MAX_DB),
            autoGain = prefs.getBoolean("vis_auto_gain", true),
            heightScale = prefs.getFloat("vis_height_scale", 1f).coerceIn(0.5f, 3f),
            attack = prefs.getFloat("vis_attack_v2", 0.62f),
            release = prefs.getFloat("vis_release_v2", 0.22f),
            locked = prefs.getBoolean("vis_locked", false),
            showBackgroundGlow = prefs.getBoolean("vis_glow", false),
            rhythmRandomColor = prefs.getBoolean("vis_rhythm_col", false),
            eyeCenterMode = EyeCenterMode.entries.firstOrNull {
                it.name == prefs.getString("eye_center_mode", EyeCenterMode.EYE.name)
            } ?: EyeCenterMode.EYE
        )

        val eqBandsStr = prefs.getString("eq_bands", "0,0,0,0,0") ?: "0,0,0,0,0"
        val eqBands = eqBandsStr.split(",").mapNotNull { it.toIntOrNull() }.ifEmpty { listOf(0, 0, 0, 0, 0) }
        _eq.value = EqConfig(
            enabled = prefs.getBoolean("eq_enabled", false),
            presetName = prefs.getString("eq_preset", "Flat") ?: "Flat",
            bandLevels = eqBands,
            bassBoostStrength = prefs.getInt("eq_bass", 350),
            virtualizerStrength = prefs.getInt("eq_virt", 250)
        )

        val selectedRaw = prefs.getStringSet("virt_selected_keys", emptySet()) ?: emptySet()
        _virtualizer.value = VirtualizerConfig(
            mode = VirtualizerMode.entries.firstOrNull {
                it.name == prefs.getString("virt_mode", VirtualizerMode.BOTH.name)
            } ?: VirtualizerMode.BOTH,
            preset = KeyboardPreset.entries.firstOrNull {
                it.name == prefs.getString("virt_preset", KeyboardPreset.STANDARD.name)
            } ?: KeyboardPreset.STANDARD,
            kbX = prefs.getInt("virt_kb_x", 24),
            kbY = prefs.getInt("virt_kb_y", 300),
            kbWidthDp = prefs.getInt("virt_kb_w", 380),
            kbHeightDp = prefs.getInt("virt_kb_h", 150),
            scale = prefs.getFloat("virt_scale", 1.0f),
            mouseX = prefs.getInt("virt_m_x", 360),
            mouseY = prefs.getInt("virt_m_y", 300),
            mouseSizeDp = prefs.getInt("virt_m_size", 110),
            opacity = prefs.getFloat("virt_opacity", 0.90f),
            locked = prefs.getBoolean("virt_locked", false),
            customCodeJson = prefs.getString("virt_code", VirtualizerConfig.DEFAULT_STANDARD_JSON)
                ?: VirtualizerConfig.DEFAULT_STANDARD_JSON,
            selectedKeyIds = selectedRaw.toSet(),
            idleColorHex = prefs.getLong("virt_idle_col", 0xB80E1238),
            clickColorHex = prefs.getLong("virt_click_col", 0xFFE8355E)
        )

        _sortMode.value = SortMode.entries.firstOrNull {
            it.name == prefs.getString("sort_mode", SortMode.NEWEST.name)
        } ?: SortMode.NEWEST
        _favorites.value = (prefs.getStringSet("fav_paths", emptySet()) ?: emptySet()).toSet()
        _eyePos.value = Pair(prefs.getInt("eye_x", 80), prefs.getInt("eye_y", 380))
        _languageTag.value = prefs.getString("lang_tag", "") ?: ""
    }

    fun isOnboarded(): Boolean = prefs.getBoolean("onboarded", false)

    fun setOnboarded() {
        prefs.edit().putBoolean("onboarded", true).apply()
    }

    /**
     * Migrasi v1 -> v2:
     * - layout keyboard lama punya tombol dengan warna idle terang (tampak "menyala" saat muncul) -> diganti layout baru
     * - pilihan tombol "selected" dibersihkan (warna idle khusus bisa membuat tombol tampak menyala)
     * - pengaturan frekuensi memakai kunci baru (gain dB + auto-gain)
     */
    private fun migrateIfNeeded() {
        val ver = prefs.getInt("prefs_version", 1)
        if (ver >= 2) return
        val e = prefs.edit()
        if (prefs.getString("virt_preset", "STANDARD") != KeyboardPreset.CUSTOM.name) {
            val (w, h) = KeyboardLayouts.defaultSize(KeyboardPreset.STANDARD)
            e.putString("virt_preset", KeyboardPreset.STANDARD.name)
                .putString("virt_code", KeyboardLayouts.standard())
                .putInt("virt_kb_w", w)
                .putInt("virt_kb_h", h)
        }
        e.putStringSet("virt_selected_keys", emptySet())
        e.putInt("prefs_version", 2)
        e.apply()
    }

    fun setTheme(preset: ThemePreset) {
        _theme.value = preset
        prefs.edit().putString("theme_id", preset.id).apply()
    }

    fun setSortMode(mode: SortMode) {
        _sortMode.value = mode
        prefs.edit().putString("sort_mode", mode.name).apply()
    }

    fun toggleFavorite(path: String) {
        val next = _favorites.value.toMutableSet()
        if (!next.add(path)) next.remove(path)
        _favorites.value = next
        prefs.edit().putStringSet("fav_paths", next).apply()
    }

    fun updateVisualizer(config: VisualizerConfig) {
        _visualizer.value = config
        prefs.edit()
            .putString("vis_edge", config.edgeSnap.name)
            .putInt("vis_offset_x", config.offsetX)
            .putInt("vis_width_px", config.widthPx)
            .putInt("vis_height_dp", config.heightDp)
            .putInt("vis_bar_count", config.barCount)
            .putString("vis_style", config.style.name)
            .putFloat("vis_gain_db", config.gainDb)
            .putBoolean("vis_auto_gain", config.autoGain)
            .putFloat("vis_height_scale", config.heightScale)
            .putFloat("vis_attack_v2", config.attack)
            .putFloat("vis_release_v2", config.release)
            .putBoolean("vis_locked", config.locked)
            .putBoolean("vis_glow", config.showBackgroundGlow)
            .putBoolean("vis_rhythm_col", config.rhythmRandomColor)
            .putString("eye_center_mode", config.eyeCenterMode.name)
            .apply()
    }

    fun updateEq(eq: EqConfig) {
        _eq.value = eq
        prefs.edit()
            .putBoolean("eq_enabled", eq.enabled)
            .putString("eq_preset", eq.presetName)
            .putString("eq_bands", eq.bandLevels.joinToString(","))
            .putInt("eq_bass", eq.bassBoostStrength)
            .putInt("eq_virt", eq.virtualizerStrength)
            .apply()
    }

    fun updateVirtualizer(config: VirtualizerConfig) {
        _virtualizer.value = config
        prefs.edit()
            .putString("virt_mode", config.mode.name)
            .putString("virt_preset", config.preset.name)
            .putInt("virt_kb_x", config.kbX)
            .putInt("virt_kb_y", config.kbY)
            .putInt("virt_kb_w", config.kbWidthDp)
            .putInt("virt_kb_h", config.kbHeightDp)
            .putFloat("virt_scale", config.scale)
            .putInt("virt_m_x", config.mouseX)
            .putInt("virt_m_y", config.mouseY)
            .putInt("virt_m_size", config.mouseSizeDp)
            .putFloat("virt_opacity", config.opacity)
            .putBoolean("virt_locked", config.locked)
            .putString("virt_code", config.customCodeJson)
            .putStringSet("virt_selected_keys", config.selectedKeyIds)
            .putLong("virt_idle_col", config.idleColorHex)
            .putLong("virt_click_col", config.clickColorHex)
            .apply()
    }

    fun saveEyePos(x: Int, y: Int) {
        _eyePos.value = Pair(x, y)
        prefs.edit().putInt("eye_x", x).putInt("eye_y", y).apply()
    }

    fun setLanguageTag(tag: String) {
        _languageTag.value = tag
        prefs.edit().putString("lang_tag", tag).apply()
    }

    fun setFreqOverlayActive(active: Boolean) { _freqOverlayActive.value = active }
    fun setEyeOverlayActive(active: Boolean) { _eyeOverlayActive.value = active }
    fun setVirtOverlayActive(active: Boolean) { _virtOverlayActive.value = active }

    fun parseKeysFromJson(jsonStr: String, selectedIds: Set<String> = emptySet()): List<CustomKeySpec> {
        return try {
            val root = JSONObject(jsonStr)
            val arr: JSONArray = root.optJSONArray("keys") ?: return emptyList()
            val out = mutableListOf<CustomKeySpec>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("id", "k$i")
                out.add(
                    CustomKeySpec(
                        id = id,
                        label = o.optString("label", id.uppercase()),
                        x = o.optDouble("x", i.toDouble()).toFloat(),
                        y = o.optDouble("y", 0.0).toFloat(),
                        w = o.optDouble("w", 1.0).toFloat(),
                        h = o.optDouble("h", 1.0).toFloat(),
                        idleColorHex = parseHexColor(o.optString("idle", "#CC121647"), 0xCC121647),
                        activeColorHex = parseHexColor(o.optString("active", "#FFE8355E"), 0xFFE8355E),
                        borderColorHex = parseHexColor(o.optString("border", "#FFFFFFFF"), 0xFFFFFFFF),
                        textColorHex = parseHexColor(o.optString("text", "#FFFFFFFF"), 0xFFFFFFFF),
                        selected = selectedIds.contains(id)
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseHexColor(hex: String, fallback: Long): Long {
        return try {
            val clean = hex.trim().removePrefix("#")
            when (clean.length) {
                6 -> ("FF$clean").toLong(16)
                8 -> clean.toLong(16)
                else -> fallback
            }
        } catch (_: Exception) {
            fallback
        }
    }
}
