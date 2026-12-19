package com.scripting404.pulseeyemusic.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.scripting404.pulseeyemusic.model.ThemePreset

@Composable
fun PulseEyeTheme(preset: ThemePreset, content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Color(preset.primaryHex),
        secondary = Color(preset.secondaryHex),
        tertiary = Color(preset.accentHex),
        background = Color(preset.bgHex),
        surface = Color(preset.surfaceHex),
        surfaceVariant = Color(preset.surfaceHex),
        onPrimary = Color(0xFF060910),
        onBackground = Color(0xFFF4F7FF),
        onSurface = Color(0xFFF4F7FF)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
