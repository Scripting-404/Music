package com.scripting404.pulseeyemusic.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.scripting404.pulseeyemusic.R
import com.scripting404.pulseeyemusic.audio.MusicService
import com.scripting404.pulseeyemusic.audio.PlayerStateHolder
import com.scripting404.pulseeyemusic.audio.RustDspEngine
import com.scripting404.pulseeyemusic.data.AppPrefs
import com.scripting404.pulseeyemusic.data.MusicRepository
import com.scripting404.pulseeyemusic.model.*
import com.scripting404.pulseeyemusic.overlay.FloatingEyeOverlayService
import com.scripting404.pulseeyemusic.overlay.FrequencyOverlayService
import com.scripting404.pulseeyemusic.overlay.VirtualizerOverlayService
import com.scripting404.pulseeyemusic.ui.theme.PulseEyeTheme
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        setContent {
            val theme by AppPrefs.theme.collectAsState()
            PulseEyeTheme(preset = theme) {
                PulseEyeRootScreen()
            }
        }
    }
}

private enum class AppTab(val icon: ImageVector, val labelRes: Int) {
    PLAYER(Icons.Rounded.GraphicEq, R.string.tab_player),
    LIBRARY(Icons.Rounded.LibraryMusic, R.string.tab_library),
    OVERLAY(Icons.Rounded.Visibility, R.string.tab_overlays),
    VIRTUALIZER(Icons.Rounded.Keyboard, R.string.tab_virtualizer),
    SETTINGS(Icons.Rounded.Palette, R.string.tab_settings)
}

@Composable
private fun PulseEyeRootScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val theme by AppPrefs.theme.collectAsState()
    val player by PlayerStateHolder.state.collectAsState()
    var activeTab by remember { mutableStateOf(AppTab.PLAYER) }
    var scanning by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        scope.launch {
            scanning = true
            val found = MusicRepository.scanAllDeviceMusic(ctx)
            PlayerStateHolder.setTracks(found)
            scanning = false
        }
    }

    fun requestPermissionsAndScan() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.READ_MEDIA_AUDIO)
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permLauncher.launch(missing.toTypedArray())
        } else {
            scope.launch {
                scanning = true
                val found = MusicRepository.scanAllDeviceMusic(ctx)
                PlayerStateHolder.setTracks(found)
                scanning = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (player.tracks.isEmpty()) {
            val found = MusicRepository.scanAllDeviceMusic(ctx)
            if (found.isNotEmpty()) PlayerStateHolder.setTracks(found)
        }
    }

    // True full-screen edge-to-edge background spanning behind system bars
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(theme.bgHex),
                        Color(theme.surfaceHex),
                        Color(theme.bgHex)
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        ) {
            // Compact Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = if (RustDspEngine.isNativeLoaded) "Rust Native FFT Engine • Live" else "DSP Engine Ready",
                        fontSize = 11.sp,
                        color = Color(theme.primaryHex)
                    )
                }
                IconButton(onClick = { requestPermissionsAndScan() }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Scan", tint = Color(theme.primaryHex))
                }
            }

            // Tab Content
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (activeTab) {
                    AppTab.PLAYER -> PlayerScreen(player, theme)
                    AppTab.LIBRARY -> LibraryScreen(player, theme, scanning, onScan = { requestPermissionsAndScan() })
                    AppTab.OVERLAY -> OverlaysScreen(theme)
                    AppTab.VIRTUALIZER -> VirtualizerScreen(theme)
                    AppTab.SETTINGS -> SettingsThemeScreen(theme)
                }
            }

            // Floating Edge-to-Edge Bottom Navigation Bar
            Surface(
                color = Color(theme.surfaceHex).copy(alpha = 0.94f),
                tonalElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) Color(theme.primaryHex).copy(alpha = 0.16f) else Color.Transparent)
                                .clickable { activeTab = tab }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                tab.icon,
                                contentDescription = stringResource(tab.labelRes),
                                tint = if (selected) Color(theme.primaryHex) else Color(0xFF9AA3B8),
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = stringResource(tab.labelRes),
                                fontSize = 10.sp,
                                color = if (selected) Color(theme.primaryHex) else Color(0xFF9AA3B8),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerScreen(player: PlayerSnapshot, theme: ThemePreset) {
    val ctx = LocalContext.current
    val track = player.currentTrack
    val primary = Color(theme.primaryHex)
    val secondary = Color(theme.secondaryHex)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(12.dp))

        // Live Spectrum Preview Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Color.Black.copy(alpha = 0.35f))
                .border(1.dp, primary.copy(alpha = 0.35f), RoundedCornerShape(28.dp))
                .padding(16.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val bands = player.bands
                val n = bands.size.coerceAtLeast(1)
                val step = size.width / n
                val barW = (step * 0.62f).coerceAtLeast(3f)
                for (i in 0 until n) {
                    val v = bands[i].coerceIn(0.05f, 1f)
                    val h = v * size.height * 0.90f
                    val col = if (theme.isRainbow) {
                        Color.hsv((i.toFloat() / n) * 360f, 0.9f, 1f)
                    } else {
                        if (i % 2 == 0) primary else secondary
                    }
                    drawRoundRect(
                        color = col,
                        topLeft = Offset(i * step + (step - barW) / 2f, size.height - h),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        Text(
            text = track?.title ?: "No Track Selected",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track?.artist ?: "Scan your storage in the Library tab",
            fontSize = 14.sp,
            color = Color(0xFFB0BCD6),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(18.dp))

        // Seekbar
        val dur = player.durationMs.coerceAtLeast(1L)
        Slider(
            value = (player.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
            onValueChange = { frac ->
                MusicService.send(ctx, MusicService.ACTION_SEEK, seekMs = (frac * dur).toInt())
            },
            colors = SliderDefaults.colors(
                thumbColor = primary,
                activeTrackColor = primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.2f)
            )
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(player.positionMs), fontSize = 12.sp, color = Color(0xFF9AA3B8))
            Text(formatTime(player.durationMs), fontSize = 12.sp, color = Color(0xFF9AA3B8))
        }

        Spacer(Modifier.height(18.dp))

        // Playback Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { PlayerStateHolder.toggleShuffle() }) {
                Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (player.shuffle) primary else Color(0xFF9AA3B8))
            }
            IconButton(onClick = { MusicService.send(ctx, MusicService.ACTION_PREV) }, modifier = Modifier.size(54.dp)) {
                Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(34.dp))
            }
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(primary, secondary)))
                    .clickable { MusicService.send(ctx, MusicService.ACTION_TOGGLE) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    "Play/Pause",
                    tint = Color(0xFF060910),
                    modifier = Modifier.size(38.dp)
                )
            }
            IconButton(onClick = { MusicService.send(ctx, MusicService.ACTION_NEXT) }, modifier = Modifier.size(54.dp)) {
                Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = { PlayerStateHolder.cycleRepeat() }) {
                val icon = if (player.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
                Icon(icon, "Repeat", tint = if (player.repeatMode != RepeatMode.OFF) primary else Color(0xFF9AA3B8))
            }
        }

        Spacer(Modifier.height(22.dp))

        // Quick Floating Toggle Buttons
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val freqActive by AppPrefs.freqOverlayActive.collectAsState()
            val eyeActive by AppPrefs.eyeOverlayActive.collectAsState()
            Button(
                onClick = {
                    if (!ensureOverlayPermission(ctx)) return@Button
                    if (freqActive) FrequencyOverlayService.stop(ctx) else FrequencyOverlayService.start(ctx)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = if (freqActive) primary else Color(theme.surfaceHex))
            ) {
                Text(if (freqActive) "Hide Bar" else "Float Bar", color = if (freqActive) Color.Black else Color.White, fontSize = 12.sp)
            }
            Button(
                onClick = {
                    if (!ensureOverlayPermission(ctx)) return@Button
                    if (eyeActive) FloatingEyeOverlayService.stop(ctx) else FloatingEyeOverlayService.start(ctx)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = if (eyeActive) secondary else Color(theme.surfaceHex))
            ) {
                Text(if (eyeActive) "Hide Eye" else "Float Eye", color = if (eyeActive) Color.Black else Color.White, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun LibraryScreen(player: PlayerSnapshot, theme: ThemePreset, scanning: Boolean, onScan: () -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(player.tracks, query) {
        if (query.isBlank()) player.tracks
        else player.tracks.filter {
            it.title.contains(query, true) || it.artist.contains(query, true) || it.folderName.contains(query, true)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            shape = RoundedCornerShape(16.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${filtered.size} tracks", fontSize = 12.sp, color = Color(theme.primaryHex))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                    TextButton(onClick = {
                        try {
                            ctx.startActivity(
                                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                    data = Uri.parse("package:${ctx.packageName}")
                                }
                            )
                        } catch (_: Exception) {}
                    }) {
                        Text("All Files", fontSize = 12.sp, color = Color(theme.secondaryHex))
                    }
                }
                TextButton(onClick = onScan) {
                    Text(if (scanning) "Scanning..." else stringResource(R.string.scan_music), fontSize = 12.sp)
                }
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.no_tracks), color = Color(0xFF9AA3B8), fontSize = 14.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(filtered, key = { _, t -> t.id }) { _, track ->
                    val realIdx = player.tracks.indexOfFirst { it.id == track.id }
                    val isCurrent = realIdx == player.currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isCurrent) Color(theme.primaryHex).copy(alpha = 0.16f)
                                else Color(theme.surfaceHex).copy(alpha = 0.65f)
                            )
                            .clickable {
                                if (realIdx >= 0) MusicService.send(ctx, MusicService.ACTION_PLAY_INDEX, index = realIdx)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (isCurrent && player.isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                            null,
                            tint = if (isCurrent) Color(theme.primaryHex) else Color(0xFF9AA3B8),
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${track.artist} • ${track.folderName}", color = Color(0xFF9AA3B8), fontSize = 11.sp, maxLines = 1)
                        }
                        Text(formatTime(track.durationMs), color = Color(0xFF9AA3B8), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlaysScreen(theme: ThemePreset) {
    val ctx = LocalContext.current
    val cfg by AppPrefs.visualizer.collectAsState()
    val freqActive by AppPrefs.freqOverlayActive.collectAsState()
    val eyeActive by AppPrefs.eyeOverlayActive.collectAsState()
    val primary = Color(theme.primaryHex)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!Settings.canDrawOverlays(ctx)) {
            Button(
                onClick = { ensureOverlayPermission(ctx) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = primary)
            ) {
                Text(stringResource(R.string.grant_overlay), color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }

        // Frequency Overlay Card
        Card(colors = CardDefaults.cardColors(containerColor = Color(theme.surfaceHex))) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.freq_overlay), fontWeight = FontWeight.Bold, color = Color.White)
                    Switch(
                        checked = freqActive,
                        onCheckedChange = { on ->
                            if (!ensureOverlayPermission(ctx)) return@Switch
                            if (on) FrequencyOverlayService.start(ctx) else FrequencyOverlayService.stop(ctx)
                        }
                    )
                }
                Text("Snap hanya Atas & Bawah • Auto-rotasi 180° di tepi atas • Tarik ujung kiri/kanan untuk atur panjang.", fontSize = 11.sp, color = Color(0xFF9AA3B8))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = cfg.edgeSnap == EdgeSnap.TOP,
                        onClick = { AppPrefs.updateVisualizer(cfg.copy(edgeSnap = EdgeSnap.TOP)) },
                        label = { Text(stringResource(R.string.snap_top), fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = cfg.edgeSnap == EdgeSnap.BOTTOM,
                        onClick = { AppPrefs.updateVisualizer(cfg.copy(edgeSnap = EdgeSnap.BOTTOM)) },
                        label = { Text(stringResource(R.string.snap_bottom), fontSize = 11.sp) }
                    )
                }

                // Style Picker
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VisualizerStyle.entries.forEach { st ->
                        FilterChip(
                            selected = cfg.style == st,
                            onClick = { AppPrefs.updateVisualizer(cfg.copy(style = st)) },
                            label = { Text(st.label, fontSize = 11.sp) }
                        )
                    }
                }

                Text("Length: ${cfg.widthPx} px", fontSize = 12.sp, color = primary)
                Slider(
                    value = cfg.widthPx.toFloat(),
                    onValueChange = { AppPrefs.updateVisualizer(cfg.copy(widthPx = it.toInt())) },
                    valueRange = 280f..1440f
                )

                Text("Height: ${cfg.heightDp} dp • Bars: ${cfg.barCount}", fontSize = 12.sp, color = primary)
                Slider(
                    value = cfg.heightDp.toFloat(),
                    onValueChange = { AppPrefs.updateVisualizer(cfg.copy(heightDp = it.toInt())) },
                    valueRange = 36f..160f
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Lock Position", fontSize = 13.sp, color = Color.White)
                    Switch(checked = cfg.locked, onCheckedChange = { AppPrefs.updateVisualizer(cfg.copy(locked = it)) })
                }

                Button(
                    onClick = {
                        AppPrefs.updateVisualizer(cfg)
                        Toast.makeText(ctx, ctx.getString(R.string.saved_ok), Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.save_layout))
                }
            }
        }

        // Floating Eye Button Card
        Card(colors = CardDefaults.cardColors(containerColor = Color(theme.surfaceHex))) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.eye_overlay), fontWeight = FontWeight.Bold, color = Color.White)
                    Switch(
                        checked = eyeActive,
                        onCheckedChange = { on ->
                            if (!ensureOverlayPermission(ctx)) return@Switch
                            if (on) FloatingEyeOverlayService.start(ctx) else FloatingEyeOverlayService.stop(ctx)
                        }
                    )
                }
                Text("Ring frekuensi di sekeliling lingkaran + mata di tengah dengan gerakan kedip, melihat, melirik acak natural.", fontSize = 12.sp, color = Color(0xFFB0BCD6))
            }
        }
    }
}

@Composable
private fun VirtualizerScreen(theme: ThemePreset) {
    val ctx = LocalContext.current
    val cfg by AppPrefs.virtualizer.collectAsState()
    val virtActive by AppPrefs.virtOverlayActive.collectAsState()
    var codeText by remember(cfg.customCodeJson) { mutableStateOf(cfg.customCodeJson) }
    var parseStatus by remember { mutableStateOf("JSON Ready") }
    val parsedKeys = remember(codeText, cfg.selectedKeyIds) {
        AppPrefs.parseKeysFromJson(codeText, cfg.selectedKeyIds)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = Color(theme.surfaceHex))) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.virt_overlay), fontWeight = FontWeight.Bold, color = Color.White)
                    Switch(
                        checked = virtActive,
                        onCheckedChange = { on ->
                            if (!ensureOverlayPermission(ctx)) return@Switch
                            if (on) VirtualizerOverlayService.start(ctx) else VirtualizerOverlayService.stop(ctx)
                        }
                    )
                }

                // Mode selector
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VirtualizerMode.entries.forEach { m ->
                        FilterChip(
                            selected = cfg.mode == m,
                            onClick = { AppPrefs.updateVirtualizer(cfg.copy(mode = m)) },
                            label = { Text(m.label, fontSize = 11.sp) }
                        )
                    }
                }

                // Preset selector
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KeyboardPreset.entries.forEach { p ->
                        FilterChip(
                            selected = cfg.preset == p,
                            onClick = {
                                val nextJson = when (p) {
                                    KeyboardPreset.GAMING -> VirtualizerConfig.DEFAULT_GAMING_JSON
                                    KeyboardPreset.COMPACT -> VirtualizerConfig.DEFAULT_COMPACT_JSON
                                    KeyboardPreset.MACRO -> VirtualizerConfig.DEFAULT_MACRO_JSON
                                    KeyboardPreset.CUSTOM -> codeText
                                }
                                codeText = nextJson
                                AppPrefs.updateVirtualizer(cfg.copy(preset = p, customCodeJson = nextJson))
                            },
                            label = { Text(p.label, fontSize = 11.sp) }
                        )
                    }
                }

                // Multi-select keys strip
                Text("Multi-Select Keys (${cfg.selectedKeyIds.size} selected):", fontSize = 12.sp, color = Color(theme.primaryHex))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    parsedKeys.forEach { k ->
                        FilterChip(
                            selected = cfg.selectedKeyIds.contains(k.id),
                            onClick = {
                                val set = cfg.selectedKeyIds.toMutableSet()
                                if (!set.add(k.id)) set.remove(k.id)
                                AppPrefs.updateVirtualizer(cfg.copy(selectedKeyIds = set))
                            },
                            label = { Text(k.label, fontSize = 11.sp) }
                        )
                    }
                }

                Text("Keyboard Width: ${cfg.kbWidthDp} dp • Mouse Size: ${cfg.mouseSizeDp} dp", fontSize = 12.sp, color = Color(0xFFB0BCD6))
                Slider(
                    value = cfg.kbWidthDp.toFloat(),
                    onValueChange = { AppPrefs.updateVirtualizer(cfg.copy(kbWidthDp = it.toInt())) },
                    valueRange = 160f..440f
                )
                Slider(
                    value = cfg.mouseSizeDp.toFloat(),
                    onValueChange = { AppPrefs.updateVirtualizer(cfg.copy(mouseSizeDp = it.toInt())) },
                    valueRange = 54f..140f
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Lock Overlay Position", fontSize = 13.sp, color = Color.White)
                    Switch(checked = cfg.locked, onCheckedChange = { AppPrefs.updateVirtualizer(cfg.copy(locked = it)) })
                }
            }
        }

        // In-App Custom Code Editor
        Card(colors = CardDefaults.cardColors(containerColor = Color(theme.surfaceHex))) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.code_editor), fontWeight = FontWeight.Bold, color = Color.White)
                Text(parseStatus, fontSize = 11.sp, color = Color(theme.primaryHex))
                OutlinedTextField(
                    value = codeText,
                    onValueChange = { codeText = it },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp),
                    modifier = Modifier.fillMaxWidth().height(230.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            try {
                                JSONObject(codeText)
                                AppPrefs.updateVirtualizer(cfg.copy(preset = KeyboardPreset.CUSTOM, customCodeJson = codeText))
                                parseStatus = "Saved & applied live!"
                                Toast.makeText(ctx, ctx.getString(R.string.saved_ok), Toast.LENGTH_SHORT).show()
                            } catch (e: Exception) {
                                parseStatus = "JSON Error: ${e.message}"
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.apply_code), fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = {
                        codeText = VirtualizerConfig.DEFAULT_GAMING_JSON
                        AppPrefs.updateVirtualizer(cfg.copy(preset = KeyboardPreset.GAMING, customCodeJson = codeText))
                        parseStatus = "Reset to Gaming preset"
                    }) {
                        Text(stringResource(R.string.reset_code), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsThemeScreen(theme: ThemePreset) {
    val ctx = LocalContext.current
    val currentLang by AppPrefs.languageTag.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Themes & Visualizer Colors", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
        ThemePreset.entries.forEach { preset ->
            val selected = preset == theme
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(preset.surfaceHex))
                    .border(if (selected) 2.dp else 1.dp, if (selected) Color(preset.primaryHex) else Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                    .clickable { AppPrefs.setTheme(preset) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(20.dp).clip(CircleShape).background(Color(preset.primaryHex)))
                    Box(Modifier.size(20.dp).clip(CircleShape).background(Color(preset.secondaryHex)))
                    Box(Modifier.size(20.dp).clip(CircleShape).background(Color(preset.accentHex)))
                    Spacer(Modifier.width(6.dp))
                    Text(preset.displayName, color = Color.White, fontWeight = FontWeight.Medium)
                }
                if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = Color(preset.primaryHex))
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.language_label), fontWeight = FontWeight.Bold, color = Color.White, fontSize = 16.sp)
        val langs = listOf(
            "" to stringResource(R.string.follow_system),
            "id" to "Bahasa Indonesia",
            "en" to "English",
            "es" to "Español",
            "ja" to "日本語",
            "zh-CN" to "中文"
        )
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            langs.forEach { (tag, label) ->
                FilterChip(
                    selected = currentLang == tag,
                    onClick = {
                        AppPrefs.setLanguageTag(tag)
                        val locales = if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList()
                        else LocaleListCompat.forLanguageTags(tag)
                        AppCompatDelegate.setApplicationLocales(locales)
                    },
                    label = { Text(label, fontSize = 12.sp) }
                )
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = Color(theme.surfaceHex))) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(stringResource(R.string.engine_label), fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    text = if (RustDspEngine.isNativeLoaded) "Rust Native DSP (librust_dsp.so) ACTIVE"
                    else "Kotlin Fallback FFT Engine Active (Rust .so built by GitHub Actions CI)",
                    fontSize = 12.sp,
                    color = Color(theme.primaryHex)
                )
            }
        }
    }
}

private fun ensureOverlayPermission(ctx: android.content.Context): Boolean {
    if (Settings.canDrawOverlays(ctx)) return true
    Toast.makeText(ctx, "Grant Draw Over Other Apps permission first", Toast.LENGTH_LONG).show()
    try {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {}
    return false
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%d:%02d", totalSec / 60L, totalSec % 60L)
}
