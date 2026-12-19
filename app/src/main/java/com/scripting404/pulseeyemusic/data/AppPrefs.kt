package com.scripting404.pulseeyemusic.data

import android.content.Context
import android.content.SharedPreferences
import com.scripting404.pulseeyemusic.model.CustomKeySpec
import com.scripting404.pulseeyemusic.model.EdgeSnap
import com.scripting404.pulseeyemusic.model.KeyboardPreset
import com.scripting404.pulseeyemusic.model.ThemePreset
import com.scripting404.pulseeyemusic.model.VirtualizerConfig
import com.scripting404.pulseeyemusic.model.VirtualizerMode
import com.scripting404.pulseeyemusic.model.VisualizerConfig
import com.scripting404.pulseeyemusic.model.VisualizerStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

object AppPrefs {
    private const val PREF_NAME = "pulseeye_prefs"
    private lateinit var prefs: SharedPreferences

    private val _theme = MutableStateFlow(ThemePreset.DARK)
    val theme: StateFlow<ThemePreset> = _theme.asStateFlow()

    private val _visualizer = MutableStateFlow(VisualizerConfig())
    val visualizer: StateFlow<VisualizerConfig> = _visualizer.asStateFlow()

    private val _virtualizer = MutableStateFlow(VirtualizerConfig())
    val virtualizer: StateFlow<VirtualizerConfig> = _virtualizer.asStateFlow()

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
        val tId = prefs.getString("theme_id", ThemePreset.DARK.id)
        _theme.value = ThemePreset.entries.firstOrNull { it.id == tId } ?: ThemePreset.DARK

        _visualizer.value = VisualizerConfig(
            edgeSnap = if (prefs.getString("vis_edge", "BOTTOM") == "TOP") EdgeSnap.TOP else EdgeSnap.BOTTOM,
            offsetX = prefs.getInt("vis_offset_x", 0),
            widthPx = prefs.getInt("vis_width_px", 920),
            heightDp = prefs.getInt("vis_height_dp", 78),
            barCount = prefs.getInt("vis_bar_count", 36),
            style = VisualizerStyle.entries.firstOrNull {
                it.name == prefs.getString("vis_style", VisualizerStyle.BARS.name)
            } ?: VisualizerStyle.BARS,
            sensitivity = prefs.getFloat("vis_sensitivity", 1.45f),
            attack = prefs.getFloat("vis_attack", 0.62f),
            release = prefs.getFloat("vis_release", 0.22f),
            locked = prefs.getBoolean("vis_locked", false),
            showBackgroundGlow = prefs.getBoolean("vis_glow", true)
        )

        val selectedRaw = prefs.getStringSet("virt_selected_keys", emptySet()) ?: emptySet()
        _virtualizer.value = VirtualizerConfig(
            mode = VirtualizerMode.entries.firstOrNull {
                it.name == prefs.getString("virt_mode", VirtualizerMode.BOTH.name)
            } ?: VirtualizerMode.BOTH,
            preset = KeyboardPreset.entries.firstOrNull {
                it.name == prefs.getString("virt_preset", KeyboardPreset.STANDARD.name)
            } ?: KeyboardPreset.STANDARD,
            kbX = prefs.getInt("virt_kb_x", 40),
            kbY = prefs.getInt("virt_kb_y", 320),
            kbWidthDp = prefs.getInt("virt_kb_w", 270),
            kbHeightDp = prefs.getInt("virt_kb_h", 175),
            mouseX = prefs.getInt("virt_m_x", 330),
            mouseY = prefs.getInt("virt_m_y", 320),
            mouseSizeDp = prefs.getInt("virt_m_size", 86),
            opacity = prefs.getFloat("virt_opacity", 0.88f),
            locked = prefs.getBoolean("virt_locked", false),
            customCodeJson = prefs.getString("virt_code", VirtualizerConfig.DEFAULT_STANDARD_JSON)
                ?: VirtualizerConfig.DEFAULT_STANDARD_JSON,
            selectedKeyIds = selectedRaw.toSet(),
            idleColorHex = prefs.getLong("virt_idle_col", 0xCC12182B),
            clickColorHex = prefs.getLong("virt_click_col", 0xFF00E5FF)
        )

        _eyePos.value = Pair(prefs.getInt("eye_x", 80), prefs.getInt("eye_y", 380))
        _languageTag.value = prefs.getString("lang_tag", "") ?: ""
    }

    fun setTheme(preset: ThemePreset) {
        _theme.value = preset
        prefs.edit().putString("theme_id", preset.id).apply()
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
            .putFloat("vis_sensitivity", config.sensitivity)
            .putFloat("vis_attack", config.attack)
            .putFloat("vis_release", config.release)
            .putBoolean("vis_locked", config.locked)
            .putBoolean("vis_glow", config.showBackgroundGlow)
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
                        idleColorHex = parseHexColor(o.optString("idle", "#CC12182B"), 0xCC12182B),
                        activeColorHex = parseHexColor(o.optString("active", "#FF00E5FF"), 0xFF00E5FF),
                        borderColorHex = parseHexColor(o.optString("border", "#AA00E5FF"), 0xAA00E5FF),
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
