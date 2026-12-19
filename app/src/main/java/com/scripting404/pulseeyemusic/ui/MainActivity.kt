package com.scripting404.pulseeyemusic.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.scripting404.pulseeyemusic.overlay.HardwareInputBus
import com.scripting404.pulseeyemusic.overlay.VirtualizerOverlayService
import com.scripting404.pulseeyemusic.ui.theme.PulseEyeTheme
import org.json.JSONObject
import java.util.Locale
import kotlin.random.Random

/** Dinaikkan tiap onResume agar status izin di layar ikut diperbarui setelah kembali dari Pengaturan. */
private val resumeTick = mutableIntStateOf(0)

class MainActivity : AppCompatActivity() {
    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
        // izin audio baru diberikan -> sambungkan ulang Visualizer
        if (PermissionHelper.hasAudioRecord(this)) {
            MusicService.send(this, MusicService.ACTION_REFRESH_FX)
        }
    }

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
                PulseEyeMusicShell()
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        HardwareInputBus.onKeyEvent(event)
        return super.dispatchKeyEvent(event)
    }
}

private enum class HomeTab(val title: String) {
    DAFTAR("Daftar"),
    LAGU("Lagu"),
    ARTIS("Artis"),
    ALBUM("Album")
}

private enum class ScreenRoute {
    HOME, NOW_PLAYING, EQUALIZER, OVERLAYS, VIRTUALIZER, SETTINGS, PERMISSIONS
}

@Composable
private fun PulseEyeMusicShell() {
    val ctx = LocalContext.current
    val theme by AppPrefs.theme.collectAsState()
    val player by PlayerStateHolder.state.collectAsState()
    val sortMode by AppPrefs.sortMode.collectAsState()
    val favs by AppPrefs.favorites.collectAsState()

    // Pertama kali dibuka: langsung tampilkan layar izin
    val backStack = remember {
        mutableStateListOf(ScreenRoute.HOME).apply { if (!AppPrefs.isOnboarded()) add(ScreenRoute.PERMISSIONS) }
    }
    val currentRoute = backStack.lastOrNull() ?: ScreenRoute.HOME
    var homeTab by remember { mutableStateOf(HomeTab.LAGU) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }

    fun navigate(to: ScreenRoute) {
        if (backStack.lastOrNull() != to) backStack.add(to)
    }

    fun goBack(): Boolean {
        return when {
            searchOpen -> { searchOpen = false; searchQuery = ""; true }
            backStack.size > 1 -> { backStack.removeAt(backStack.lastIndex); true }
            homeTab != HomeTab.LAGU -> { homeTab = HomeTab.LAGU; true }
            else -> false
        }
    }

    // Proper back button stack — never abruptly exits app when inside another tab/screen!
    BackHandler(enabled = searchOpen || backStack.size > 1 || homeTab != HomeTab.LAGU) {
        goBack()
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        MusicRepository.triggerScan(ctx)
    }

    fun requestPermissionsAndScan() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.READ_MEDIA_AUDIO)
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val missing = perms.filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray())
        else MusicRepository.triggerScan(ctx)
    }

    LaunchedEffect(Unit) {
        MusicRepository.startRealTimeWatching(ctx)
    }

    val sortedTracks = remember(player.tracks, sortMode, searchQuery) {
        val base = if (searchQuery.isBlank()) player.tracks
        else player.tracks.filter {
            it.title.contains(searchQuery, true) ||
                it.artist.contains(searchQuery, true) ||
                it.folderName.contains(searchQuery, true)
        }
        when (sortMode) {
            SortMode.NEWEST -> base.sortedByDescending { it.dateAddedSec }
            SortMode.TITLE -> base.sortedBy { it.title.lowercase() }
            SortMode.ARTIST -> base.sortedBy { it.artist.lowercase() }
            SortMode.DURATION -> base.sortedByDescending { it.durationMs }
        }
    }

    val accent = Color(theme.primaryHex)
    val bgColor = Color(theme.bgHex)
    val surfaceColor = Color(theme.surfaceHex)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {
        AnimatedContent(
            targetState = currentRoute,
            transitionSpec = {
                if (targetState == ScreenRoute.NOW_PLAYING) {
                    (slideInVertically { it / 3 } + fadeIn()) togetherWith fadeOut()
                } else {
                    fadeIn() togetherWith fadeOut()
                }
            },
            label = "route_anim"
        ) { route ->
            when (route) {
                ScreenRoute.HOME -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    ) {
                        // Native-style top header ("Musik" + Search + 3-dot Menu)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            if (searchOpen) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text(stringResource(R.string.search_hint), fontSize = 13.sp) },
                                    singleLine = true,
                                    trailingIcon = {
                                        IconButton(onClick = { searchOpen = false; searchQuery = "" }) {
                                            Icon(Icons.Rounded.Close, null, tint = Color.White)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp)
                                )
                            } else {
                                Text(
                                    text = "Musik",
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { searchOpen = true }) {
                                        Icon(Icons.Rounded.Search, "Search", tint = Color.White)
                                    }
                                    Box {
                                        IconButton(onClick = { menuExpanded = true }) {
                                            Icon(Icons.Rounded.MoreVert, "Menu", tint = Color.White)
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false },
                                            containerColor = surfaceColor
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Pindai Lagu (All Files)", color = Color.White) },
                                                leadingIcon = { Icon(Icons.Rounded.Refresh, null, tint = accent) },
                                                onClick = { menuExpanded = false; requestPermissionsAndScan() }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Equalizer & Efek Audio", color = Color.White) },
                                                leadingIcon = { Icon(Icons.Rounded.Tune, null, tint = accent) },
                                                onClick = { menuExpanded = false; navigate(ScreenRoute.EQUALIZER) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Overlay Frekuensi & Mata", color = Color.White) },
                                                leadingIcon = { Icon(Icons.Rounded.Visibility, null, tint = accent) },
                                                onClick = { menuExpanded = false; navigate(ScreenRoute.OVERLAYS) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Virtualizer Keyboard & Mouse", color = Color.White) },
                                                leadingIcon = { Icon(Icons.Rounded.Keyboard, null, tint = accent) },
                                                onClick = { menuExpanded = false; navigate(ScreenRoute.VIRTUALIZER) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Izin Aplikasi", color = Color.White) },
                                                leadingIcon = { Icon(Icons.Rounded.Security, null, tint = accent) },
                                                onClick = { menuExpanded = false; navigate(ScreenRoute.PERMISSIONS) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Pengaturan & Tema", color = Color.White) },
                                                leadingIcon = { Icon(Icons.Rounded.Settings, null, tint = accent) },
                                                onClick = { menuExpanded = false; navigate(ScreenRoute.SETTINGS) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Native-style top tabs: Daftar | Lagu | Artis | Album
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            HomeTab.entries.forEach { tab ->
                                val selected = homeTab == tab
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { homeTab = tab }
                                        .padding(top = 8.dp)
                                ) {
                                    Text(
                                        text = tab.title,
                                        color = if (selected) Color.White else Color(0xFF9EA3B0),
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 15.sp
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(if (selected) 28.dp else 0.dp)
                                            .height(2.5.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(accent)
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 0.6.dp)

                        val tick = resumeTick.intValue
                        if (!remember(tick) { PermissionHelper.coreGranted(ctx) }) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(accent.copy(alpha = 0.14f))
                                    .clickable { navigate(ScreenRoute.PERMISSIONS) }
                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Security, null, tint = accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Text("Izin belum lengkap — ketuk untuk mengatur", color = Color.White, fontSize = 12.sp)
                            }
                        }

                        // Tab Body
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when (homeTab) {
                                HomeTab.DAFTAR -> DaftarTabContent(
                                    tracks = player.tracks,
                                    favCount = favs.size,
                                    accent = accent,
                                    surface = surfaceColor,
                                    onOpenEq = { navigate(ScreenRoute.EQUALIZER) },
                                    onOpenOverlays = { navigate(ScreenRoute.OVERLAYS) },
                                    onOpenVirt = { navigate(ScreenRoute.VIRTUALIZER) },
                                    onOpenSettings = { navigate(ScreenRoute.SETTINGS) },
                                    onPickTab = { homeTab = it }
                                )
                                HomeTab.LAGU -> LaguTabContent(
                                    tracks = sortedTracks,
                                    allTracks = player.tracks,
                                    currentIndex = player.currentIndex,
                                    isPlaying = player.isPlaying,
                                    sortMode = sortMode,
                                    scanStatus = player.scanStatus,
                                    accent = accent,
                                    onShufflePlay = {
                                        if (player.tracks.isNotEmpty()) {
                                            if (!player.shuffle) PlayerStateHolder.toggleShuffle()
                                            MusicService.send(ctx, MusicService.ACTION_PLAY_INDEX, index = Random.nextInt(player.tracks.size))
                                        }
                                    },
                                    onCycleSort = {
                                        val next = SortMode.entries[(sortMode.ordinal + 1) % SortMode.entries.size]
                                        AppPrefs.setSortMode(next)
                                    },
                                    onPlayTrack = { t ->
                                        val realIdx = player.tracks.indexOfFirst { it.id == t.id }
                                        if (realIdx >= 0) MusicService.send(ctx, MusicService.ACTION_PLAY_INDEX, index = realIdx)
                                    }
                                )
                                HomeTab.ARTIS -> GroupedTabContent(
                                    groups = player.tracks.groupBy { it.artist },
                                    icon = Icons.Rounded.Person,
                                    accent = accent,
                                    onPlayFirst = { list ->
                                        val idx = player.tracks.indexOfFirst { it.id == list.first().id }
                                        if (idx >= 0) MusicService.send(ctx, MusicService.ACTION_PLAY_INDEX, index = idx)
                                    }
                                )
                                HomeTab.ALBUM -> GroupedTabContent(
                                    groups = player.tracks.groupBy { it.folderName },
                                    icon = Icons.Rounded.Folder,
                                    accent = accent,
                                    onPlayFirst = { list ->
                                        val idx = player.tracks.indexOfFirst { it.id == list.first().id }
                                        if (idx >= 0) MusicService.send(ctx, MusicService.ACTION_PLAY_INDEX, index = idx)
                                    }
                                )
                            }
                        }

                        // Docked Vivo-style Mini Player Bar with thin top crimson progress bar
                        val dur = player.durationMs.coerceAtLeast(1L)
                        val prog = (player.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0A0A0D))
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .clickable { navigate(ScreenRoute.NOW_PLAYING) }
                        ) {
                            Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.08f))) {
                                Box(modifier = Modifier.fillMaxWidth(prog).fillMaxHeight().background(accent))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF1A1A22)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.MusicNote, null, tint = if (player.isPlaying) accent else Color(0xFF9EA3B0))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = player.currentTrack?.title ?: "Pilih Lagu",
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = player.currentTrack?.artist ?: "${player.tracks.size} lagu siap diputar",
                                        color = Color(0xFF9EA3B0),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { MusicService.send(ctx, MusicService.ACTION_TOGGLE) }) {
                                    Icon(if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play", tint = Color.White)
                                }
                                IconButton(onClick = { MusicService.send(ctx, MusicService.ACTION_NEXT) }) {
                                    Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White)
                                }
                                IconButton(onClick = { navigate(ScreenRoute.EQUALIZER) }) {
                                    Icon(Icons.Rounded.Equalizer, "EQ", tint = accent)
                                }
                            }
                        }
                    }
                }

                ScreenRoute.NOW_PLAYING -> NowPlayingScreen(
                    player = player,
                    sortedTracks = sortedTracks,
                    theme = theme,
                    accent = accent,
                    isFav = player.currentTrack?.let { favs.contains(it.path) } == true,
                    onBack = { goBack() },
                    onOpenEq = { navigate(ScreenRoute.EQUALIZER) },
                    onOpenOverlays = { navigate(ScreenRoute.OVERLAYS) },
                    onToggleFav = { player.currentTrack?.let { AppPrefs.toggleFavorite(it.path) } }
                )

                ScreenRoute.EQUALIZER -> EqualizerScreen(accent, surfaceColor, onBack = { goBack() })
                ScreenRoute.OVERLAYS -> OverlaysScreen(theme, accent, surfaceColor, onBack = { goBack() })
                ScreenRoute.VIRTUALIZER -> VirtualizerScreen(accent, surfaceColor, onBack = { goBack() })
                ScreenRoute.SETTINGS -> SettingsScreen(theme, accent, surfaceColor, onBack = { goBack() })
                ScreenRoute.PERMISSIONS -> PermissionsScreen(accent, surfaceColor, onBack = { AppPrefs.setOnboarded(); goBack() }, onDone = { AppPrefs.setOnboarded(); MusicRepository.triggerScan(ctx); goBack() })
            }
        }
    }
}

@Composable
private fun DaftarTabContent(
    tracks: List<Track>,
    favCount: Int,
    accent: Color,
    surface: Color,
    onOpenEq: () -> Unit,
    onOpenOverlays: () -> Unit,
    onOpenVirt: () -> Unit,
    onOpenSettings: () -> Unit,
    onPickTab: (HomeTab) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        NativeMenuRow("Baru ditambahkan", "${tracks.take(25).size} lagu terbaru", Icons.Rounded.Schedule, accent) { onPickTab(HomeTab.LAGU) }
        NativeMenuRow("Daftar folder", "${tracks.map { it.folderName }.distinct().size} folder", Icons.Rounded.Folder, accent) { onPickTab(HomeTab.ALBUM) }
        NativeMenuRow("Favorit saya", "$favCount lagu", Icons.Rounded.Favorite, accent) { onPickTab(HomeTab.LAGU) }
        Spacer(Modifier.height(14.dp))
        Text("ALAT & FITUR", fontSize = 11.sp, color = Color(0xFF7D8291), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 6.dp))
        NativeMenuRow("Equalizer & Bass Boost", "Efek suara & surround real-time", Icons.Rounded.Tune, accent, onOpenEq)
        NativeMenuRow("Frekuensi & Tombol Mata", "Bar mengambang + mode kode frekuensi", Icons.Rounded.Visibility, accent, onOpenOverlays)
        NativeMenuRow("Virtualizer Keyboard & Mouse", "NohBoard Gaming / Full + USB & Bluetooth", Icons.Rounded.Keyboard, accent, onOpenVirt)
        NativeMenuRow("Pengaturan & Tema", "Tinggi tanpa batas, warna ritme, bahasa", Icons.Rounded.Palette, accent, onOpenSettings)
    }
}

@Composable
private fun NativeMenuRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, accent: Color, onClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(subtitle, color = Color(0xFF8C909E), fontSize = 12.sp)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = Color(0xFF555866))
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.5.dp)
    }
}

@Composable
private fun LaguTabContent(
    tracks: List<Track>,
    allTracks: List<Track>,
    currentIndex: Int,
    isPlaying: Boolean,
    sortMode: SortMode,
    scanStatus: String,
    accent: Color,
    onShufflePlay: () -> Unit,
    onCycleSort: () -> Unit,
    onPlayTrack: (Track) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Vivo-style "Acak" pill + song count + sort button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = 0.22f))
                        .clickable { onShufflePlay() }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Shuffle, null, tint = accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Acak", color = accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Text("${tracks.size} lagu", color = Color(0xFF9EA3B0), fontSize = 12.5.sp)
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onCycleSort() }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(sortMode.label, color = Color(0xFFB5BAC7), fontSize = 11.sp)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.Sort, "Urutkan", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        if (scanStatus.isNotEmpty()) {
            Text(scanStatus, fontSize = 10.sp, color = accent, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp))
        }

        if (tracks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.no_tracks), color = Color(0xFF8C909E), fontSize = 14.sp)
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(tracks, key = { it.id }) { track ->
                    val realIdx = allTracks.indexOfFirst { it.id == track.id }
                    val isCurr = realIdx == currentIndex
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPlayTrack(track) }
                            .padding(horizontal = 18.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    track.title,
                                    color = if (isCurr) accent else Color.White,
                                    fontSize = 14.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${track.artist} • ${track.folderName}",
                                    color = Color(0xFF8C909E),
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isCurr && isPlaying) {
                                Icon(Icons.Rounded.GraphicEq, null, tint = accent, modifier = Modifier.size(18.dp))
                            } else {
                                Text(formatTime(track.durationMs), color = Color(0xFF6B7080), fontSize = 11.sp)
                            }
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.5.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupedTabContent(
    groups: Map<String, List<Track>>,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onPlayFirst: (List<Track>) -> Unit
) {
    val entries = groups.entries.sortedByDescending { it.value.size }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
        items(entries) { (name, list) ->
            Column(modifier = Modifier.fillMaxWidth().clickable { if (list.isNotEmpty()) onPlayFirst(list) }) {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(42.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF23242B)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, null, tint = Color(0xFFD0D4DE))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(name, color = Color.White, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${list.size} lagu", color = Color(0xFF8C909E), fontSize = 12.sp)
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.5.dp)
            }
        }
    }
}

@Composable
private fun NowPlayingScreen(
    player: PlayerSnapshot,
    sortedTracks: List<Track>,
    theme: ThemePreset,
    accent: Color,
    isFav: Boolean,
    onBack: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenOverlays: () -> Unit,
    onToggleFav: () -> Unit
) {
    val ctx = LocalContext.current
    val visCfg by AppPrefs.visualizer.collectAsState()
    val pulseScale by animateFloatAsState(
        targetValue = 1f + (player.bassEnergy.coerceIn(0f, 1.5f) * 0.14f),
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "speaker_pulse"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Rounded.KeyboardArrowDown, "Back", tint = Color.White, modifier = Modifier.size(30.dp)) }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(player.currentTrack?.title ?: "No Track", color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(player.currentTrack?.artist ?: "Unknown", color = Color(0xFF9EA3B0), fontSize = 12.sp, maxLines = 1)
            }
            IconButton(onClick = onOpenEq) { Icon(Icons.Rounded.Tune, "EQ", tint = accent) }
        }

        // Animated Speaker Pulse + Live Spectrum (matching Vivo speaker vibe!)
        Box(
            modifier = Modifier.fillMaxWidth().height(230.dp).padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(185.dp).scale(pulseScale)) {
                val cx = size.width / 2f; val cy = size.height / 2f
                val r = size.minDimension / 2f
                drawCircle(color = Color(0xFF14151B), radius = r)
                drawCircle(color = accent.copy(alpha = 0.45f), radius = r, style = Stroke(width = 3f))
                drawCircle(color = Color(0xFF1E2029), radius = r * 0.72f)
                drawCircle(color = accent.copy(alpha = 0.25f), radius = r * 0.48f, style = Stroke(width = 2f))
            }
            Canvas(modifier = Modifier.fillMaxWidth().height(72.dp).align(Alignment.BottomCenter)) {
                val bands = player.bands
                val n = bands.size.coerceAtLeast(1)
                val step = size.width / n
                val bw = (step * 0.62f).coerceAtLeast(2f)
                for (i in 0 until n) {
                    val v = (bands[i] * visCfg.heightScale).coerceIn(0.04f, 1f)
                    val h = v * size.height * 0.95f
                    val col = if (theme.isRainbow || visCfg.rhythmRandomColor) {
                        Color.hsv(((i.toFloat() / n) * 360f + player.bassEnergy * 200f) % 360f, 0.9f, 1f)
                    } else accent
                    drawRoundRect(
                        color = col,
                        topLeft = Offset(i * step, size.height - h),
                        size = Size(bw, h),
                        cornerRadius = CornerRadius(bw / 2f, bw / 2f)
                    )
                }
            }
        }

        // Seekbar + Controls
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            val dur = player.durationMs.coerceAtLeast(1L)
            Slider(
                value = (player.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f),
                onValueChange = { MusicService.send(ctx, MusicService.ACTION_SEEK, seekMs = (it * dur).toInt()) },
                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = Color.White.copy(alpha = 0.2f))
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(player.positionMs), fontSize = 11.sp, color = Color(0xFF9EA3B0))
                Text(formatTime(player.durationMs), fontSize = 11.sp, color = Color(0xFF9EA3B0))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { PlayerStateHolder.toggleShuffle() }) {
                    Icon(Icons.Rounded.Shuffle, null, tint = if (player.shuffle) accent else Color(0xFF8C909E))
                }
                IconButton(onClick = { MusicService.send(ctx, MusicService.ACTION_PREV) }) {
                    Icon(Icons.Rounded.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
                Box(
                    modifier = Modifier.size(64.dp).clip(CircleShape).background(accent).clickable { MusicService.send(ctx, MusicService.ACTION_TOGGLE) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = { MusicService.send(ctx, MusicService.ACTION_NEXT) }) {
                    Icon(Icons.Rounded.SkipNext, null, tint = Color.White, modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = onToggleFav) {
                    Icon(if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null, tint = if (isFav) accent else Color(0xFF8C909E))
                }
            }
        }

        // Embedded Up-Next / Track List filling empty space directly inside Player screen!
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Daftar Lagu (${sortedTracks.size})", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onOpenOverlays) { Text("Overlay", color = accent, fontSize = 12.sp) }
        }
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(sortedTracks, key = { it.id }) { t ->
                val idx = player.tracks.indexOfFirst { it.id == t.id }
                val isCurr = idx == player.currentIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { if (idx >= 0) MusicService.send(ctx, MusicService.ACTION_PLAY_INDEX, index = idx) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(t.title, color = if (isCurr) accent else Color.White, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, color = Color(0xFF8C909E), fontSize = 11.sp, maxLines = 1)
                    }
                    Text(formatTime(t.durationMs), color = Color(0xFF6B7080), fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun EqualizerScreen(accent: Color, surface: Color, onBack: () -> Unit) {
    val eq by AppPrefs.eq.collectAsState()
    val presets = mapOf(
        "Flat" to listOf(0, 0, 0, 0, 0),
        "Bass Boost" to listOf(900, 500, 0, 100, 200),
        "Mega Bass" to listOf(1400, 900, 0, 200, 400),
        "Vocal" to listOf(-200, 100, 600, 700, 200),
        "Electronic" to listOf(800, 400, -100, 500, 900),
        "Rock" to listOf(700, 300, -200, 400, 800)
    )
    val bandLabels = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SubHeader("Equalizer & Efek Audio", onBack)
        Card(colors = CardDefaults.cardColors(containerColor = surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Aktifkan Equalizer", color = Color.White, fontWeight = FontWeight.Bold)
                    Switch(checked = eq.enabled, onCheckedChange = { AppPrefs.updateEq(eq.copy(enabled = it)) })
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { (name, levels) ->
                        FilterChip(
                            selected = eq.presetName == name,
                            onClick = { AppPrefs.updateEq(eq.copy(enabled = true, presetName = name, bandLevels = levels)) },
                            label = { Text(name, fontSize = 11.sp) }
                        )
                    }
                }
                bandLabels.forEachIndexed { idx, lbl ->
                    val valInt = eq.bandLevels.getOrElse(idx) { 0 }
                    Column {
                        Text("$lbl  (${valInt / 100} dB)", color = Color(0xFFB8BECC), fontSize = 12.sp)
                        Slider(
                            value = valInt.toFloat(),
                            onValueChange = { nv ->
                                val mut = eq.bandLevels.toMutableList()
                                while (mut.size <= idx) mut.add(0)
                                mut[idx] = nv.toInt()
                                AppPrefs.updateEq(eq.copy(enabled = true, presetName = "Custom", bandLevels = mut))
                            },
                            valueRange = -1500f..1500f,
                            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                        )
                    }
                }
                Text("Bass Boost: ${eq.bassBoostStrength / 10}%", color = accent, fontSize = 12.sp)
                Slider(
                    value = eq.bassBoostStrength.toFloat(),
                    onValueChange = { AppPrefs.updateEq(eq.copy(enabled = true, bassBoostStrength = it.toInt())) },
                    valueRange = 0f..1000f
                )
                Text("3D Surround Virtualizer: ${eq.virtualizerStrength / 10}%", color = accent, fontSize = 12.sp)
                Slider(
                    value = eq.virtualizerStrength.toFloat(),
                    onValueChange = { AppPrefs.updateEq(eq.copy(enabled = true, virtualizerStrength = it.toInt())) },
                    valueRange = 0f..1000f
                )
            }
        }
    }
}

@Composable
private fun OverlaysScreen(theme: ThemePreset, accent: Color, surface: Color, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val cfg by AppPrefs.visualizer.collectAsState()
    val freqActive by AppPrefs.freqOverlayActive.collectAsState()
    val eyeActive by AppPrefs.eyeOverlayActive.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SubHeader("Overlay Frekuensi & Mata", onBack)
        if (!Settings.canDrawOverlays(ctx)) {
            Button(onClick = { ensureOverlayPermission(ctx) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.grant_overlay))
            }
        }
        VisualizerStatusBanner(accent)
        Card(colors = CardDefaults.cardColors(containerColor = surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Frekuensi Mengambang", color = Color.White, fontWeight = FontWeight.Bold)
                    Switch(checked = freqActive, onCheckedChange = { on ->
                        if (!ensureOverlayPermission(ctx)) return@Switch
                        if (on) FrequencyOverlayService.start(ctx) else FrequencyOverlayService.stop(ctx)
                    })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = cfg.edgeSnap == EdgeSnap.TOP, onClick = { AppPrefs.updateVisualizer(cfg.copy(edgeSnap = EdgeSnap.TOP)) }, label = { Text("Atas (180°)") })
                    FilterChip(selected = cfg.edgeSnap == EdgeSnap.BOTTOM, onClick = { AppPrefs.updateVisualizer(cfg.copy(edgeSnap = EdgeSnap.BOTTOM)) }, label = { Text("Bawah") })
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VisualizerStyle.entries.forEach { st ->
                        FilterChip(selected = cfg.style == st, onClick = { AppPrefs.updateVisualizer(cfg.copy(style = st)) }, label = { Text(st.label, fontSize = 11.sp) })
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Kunci & Tembus Sentuh (Tak Ganggu Belakang)", fontSize = 12.sp, color = Color.White)
                    Switch(checked = cfg.locked, onCheckedChange = { AppPrefs.updateVisualizer(cfg.copy(locked = it)) })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Warna Acak Sesuai Ritme Musik", fontSize = 12.sp, color = Color.White)
                    Switch(checked = cfg.rhythmRandomColor, onCheckedChange = { AppPrefs.updateVisualizer(cfg.copy(rhythmRandomColor = it)) })
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Tombol Bulat Mengambang", color = Color.White, fontWeight = FontWeight.Bold)
                    Switch(checked = eyeActive, onCheckedChange = { on ->
                        if (!ensureOverlayPermission(ctx)) return@Switch
                        if (on) FloatingEyeOverlayService.start(ctx) else FloatingEyeOverlayService.stop(ctx)
                    })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EyeCenterMode.entries.forEach { m ->
                        FilterChip(
                            selected = cfg.eyeCenterMode == m,
                            onClick = { AppPrefs.updateVisualizer(cfg.copy(eyeCenterMode = m)) },
                            label = { Text(m.label, fontSize = 11.sp) }
                        )
                    }
                }
            }
        }
        FrequencyTuningCard(cfg, accent, surface)
    }
}

@Composable
private fun VirtualizerScreen(accent: Color, surface: Color, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val cfg by AppPrefs.virtualizer.collectAsState()
    val virtActive by AppPrefs.virtOverlayActive.collectAsState()
    var codeText by remember(cfg.customCodeJson) { mutableStateOf(cfg.customCodeJson) }
    var status by remember { mutableStateOf("NohBoard JSON Siap") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SubHeader("Virtualizer Keyboard & Mouse", onBack)
        Card(colors = CardDefaults.cardColors(containerColor = surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Tampilkan Overlay", color = Color.White, fontWeight = FontWeight.Bold)
                    Switch(checked = virtActive, onCheckedChange = { on ->
                        if (!ensureOverlayPermission(ctx)) return@Switch
                        if (on) VirtualizerOverlayService.start(ctx) else VirtualizerOverlayService.stop(ctx)
                    })
                }
                val kbPresent by HardwareInputBus.keyboardPresent.collectAsState()
                val msPresent by HardwareInputBus.mousePresent.collectAsState()
                val tick = resumeTick.intValue
                val a11yOn = remember(tick) { PermissionHelper.isAccessibilityEnabled(ctx) }
                DisposableEffect(Unit) {
                    HardwareInputBus.startDeviceWatch(ctx)
                    onDispose { HardwareInputBus.stopDeviceWatch(ctx) }
                }
                Text(
                    "Keyboard fisik: ${if (kbPresent) "terdeteksi ✓" else "tidak terdeteksi"}   •   Mouse fisik: ${if (msPresent) "terdeteksi ✓" else "tidak terdeteksi"}",
                    color = Color(0xFFB8BECC), fontSize = 11.5.sp
                )
                if (!a11yOn) {
                    Text(
                        "Agar tombol keyboard fisik menyalakan overlay, aktifkan layanan aksesibilitas 'PulseEye Music'. Di Android 13+ untuk APK di luar Play Store, buka Info Aplikasi → menu ⋮ → 'Izinkan setelan terbatas' dulu.",
                        color = Color(0xFF9EA3B0), fontSize = 11.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { PermissionHelper.openAppDetails(ctx) },
                            colors = ButtonDefaults.buttonColors(containerColor = accent.copy(alpha = 0.2f))
                        ) { Text("Setelan terbatas", color = accent, fontSize = 11.sp) }
                        Button(
                            onClick = { PermissionHelper.openAccessibilitySettings(ctx) },
                            colors = ButtonDefaults.buttonColors(containerColor = accent.copy(alpha = 0.2f))
                        ) { Text("Buka Aksesibilitas", color = accent, fontSize = 11.sp) }
                    }
                } else {
                    Text("Layanan input keyboard fisik: AKTIF ✓", color = accent, fontSize = 11.5.sp)
                }
                Text(
                    "Catatan mouse: Android tidak mengizinkan aplikasi membaca tombol mouse global, jadi klik mouse fisik hanya tampil sebagai kedipan LMB/RMB; scroll wheel tidak terbaca di luar aplikasi ini.",
                    color = Color(0xFF8C909E), fontSize = 10.5.sp
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VirtualizerMode.entries.forEach { m ->
                        FilterChip(selected = cfg.mode == m, onClick = { AppPrefs.updateVirtualizer(cfg.copy(mode = m)) }, label = { Text(m.label, fontSize = 11.sp) })
                    }
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KeyboardPreset.entries.forEach { p ->
                        FilterChip(
                            selected = cfg.preset == p,
                            onClick = {
                                val nextJson = when (p) {
                                    KeyboardPreset.GAMING -> VirtualizerConfig.DEFAULT_GAMING_JSON
                                    KeyboardPreset.STANDARD -> VirtualizerConfig.DEFAULT_STANDARD_JSON
                                    KeyboardPreset.COMPACT -> VirtualizerConfig.DEFAULT_COMPACT_JSON
                                    KeyboardPreset.MACRO -> VirtualizerConfig.DEFAULT_MACRO_JSON
                                    KeyboardPreset.CUSTOM -> codeText
                                }
                                codeText = nextJson
                                val (pw, ph) = KeyboardLayouts.defaultSize(p)
                                AppPrefs.updateVirtualizer(cfg.copy(preset = p, customCodeJson = nextJson, kbWidthDp = pw, kbHeightDp = ph))
                            },
                            label = { Text(p.label, fontSize = 11.sp) }
                        )
                    }
                }
                Text("Skala Perbesar Keyboard & Mouse: ${String.format(Locale.US, "%.2f", cfg.scale)}x", color = accent, fontSize = 12.sp)
                Slider(
                    value = cfg.scale,
                    onValueChange = { AppPrefs.updateVirtualizer(cfg.copy(scale = it)) },
                    valueRange = 0.5f..2.6f
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Kunci & Tembus Sentuh (Mode Tampilan Saja)", fontSize = 12.sp, color = Color.White)
                    Switch(checked = cfg.locked, onCheckedChange = { AppPrefs.updateVirtualizer(cfg.copy(locked = it)) })
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = surface)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Kode Visual Kustom (JSON)", fontWeight = FontWeight.Bold, color = Color.White)
                Text(status, fontSize = 11.sp, color = accent)
                OutlinedTextField(
                    value = codeText,
                    onValueChange = { codeText = it },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                    modifier = Modifier.fillMaxWidth().height(210.dp)
                )
                Button(
                    onClick = {
                        try {
                            JSONObject(codeText)
                            AppPrefs.updateVirtualizer(cfg.copy(preset = KeyboardPreset.CUSTOM, customCodeJson = codeText))
                            status = "Kode berhasil diterapkan live!"
                        } catch (e: Exception) {
                            status = "JSON Error: ${e.message}"
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Terapkan & Simpan Kode") }
            }
        }
    }
}

@Composable
private fun SettingsScreen(theme: ThemePreset, accent: Color, surface: Color, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val vis by AppPrefs.visualizer.collectAsState()
    val currentLang by AppPrefs.languageTag.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SubHeader("Pengaturan, Frekuensi & Tema", onBack)

        FrequencyTuningCard(vis, accent, surface)

        // Theme Picker
        Text("Tema Warna", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
        ThemePreset.entries.forEach { preset ->
            val selected = preset == theme
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(preset.surfaceHex))
                    .border(if (selected) 2.dp else 1.dp, if (selected) Color(preset.primaryHex) else Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                    .clickable { AppPrefs.setTheme(preset) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(Color(preset.primaryHex)))
                    Box(Modifier.size(18.dp).clip(CircleShape).background(Color(preset.secondaryHex)))
                    Text(preset.displayName, color = Color.White, fontSize = 13.5.sp)
                }
                if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = Color(preset.primaryHex))
            }
        }

        // Language Picker
        Text(stringResource(R.string.language_label), fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
        val langs = listOf("" to stringResource(R.string.follow_system), "id" to "Indonesia", "en" to "English", "es" to "Español", "ja" to "日本語", "zh-CN" to "中文")
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            langs.forEach { (tag, label) ->
                FilterChip(
                    selected = currentLang == tag,
                    onClick = {
                        AppPrefs.setLanguageTag(tag)
                        AppCompatDelegate.setApplicationLocales(
                            if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
                        )
                    },
                    label = { Text(label, fontSize = 12.sp) }
                )
            }
        }

        Text(
            text = if (RustDspEngine.isNativeLoaded) "Engine: Rust Native DSP (librust_dsp.so) AKTIF" else "Engine: Kotlin DSP Fallback",
            fontSize = 11.sp,
            color = accent
        )
    }
}

@Composable
private fun SubHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
        Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

private fun ensureOverlayPermission(ctx: android.content.Context): Boolean {
    if (Settings.canDrawOverlays(ctx)) return true
    Toast.makeText(ctx, "Izinkan Tampil di Atas Aplikasi lain terlebih dahulu", Toast.LENGTH_LONG).show()
    try {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {}
    return false
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%d:%02d", totalSec / 60L, totalSec % 60L)
}


@Composable
private fun VisualizerStatusBanner(accent: Color) {
    val ctx = LocalContext.current
    val player by PlayerStateHolder.state.collectAsState()
    val text = when (player.visualizerStatus) {
        VisualizerStatus.NO_PERMISSION -> "Izin Rekam Audio belum diberikan, jadi frekuensi hanya animasi simulasi. Ketuk untuk mengizinkan."
        VisualizerStatus.UNAVAILABLE -> "Visualizer audio tidak tersedia di perangkat/lagu ini; frekuensi memakai animasi simulasi."
        else -> null
    } ?: return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF3A1E24))
            .clickable { if (player.visualizerStatus == VisualizerStatus.NO_PERMISSION) PermissionHelper.openAppDetails(ctx) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Warning, null, tint = accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = Color.White, fontSize = 12.sp)
    }
}

/** Setelan frekuensi yang singkat: preset + satu slider gain (dB) + auto-gain; tidak ada batas naik tersembunyi. */
@Composable
private fun FrequencyTuningCard(vis: VisualizerConfig, accent: Color, surface: Color) {
    val player by PlayerStateHolder.state.collectAsState()
    val peak = player.peakFreqHz
    Card(colors = CardDefaults.cardColors(containerColor = surface)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Setelan Frekuensi", color = Color.White, fontWeight = FontWeight.Bold)
            Text(
                "Puncak sekarang: ${if (peak > 0) "$peak Hz" else "—"}  •  Engine: ${if (player.usingRustEngine) "Rust" else "Kotlin"}",
                color = Color(0xFF9EA3B0), fontSize = 11.sp
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-gain (disarankan)", color = Color.White, fontSize = 13.sp)
                    Text("Level menyesuaikan keras-pelannya lagu, bar tidak penuh terus", color = Color(0xFF9EA3B0), fontSize = 10.5.sp)
                }
                Switch(checked = vis.autoGain, onCheckedChange = { AppPrefs.updateVisualizer(vis.copy(autoGain = it)) })
            }
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Rendah" to -6f, "Normal" to 0f, "Tinggi" to 6f, "Maks" to 12f).forEach { (label, db) ->
                    FilterChip(
                        selected = vis.gainDb == db,
                        onClick = { AppPrefs.updateVisualizer(vis.copy(gainDb = db)) },
                        label = { Text(label, fontSize = 11.sp) }
                    )
                }
            }
            Text("Gain: ${String.format(Locale.US, "%+.0f", vis.gainDb)} dB", color = accent, fontSize = 12.sp)
            Slider(
                value = vis.gainDb,
                onValueChange = { AppPrefs.updateVisualizer(vis.copy(gainDb = Math.round(it).toFloat())) },
                valueRange = VisualizerConfig.GAIN_MIN_DB..VisualizerConfig.GAIN_MAX_DB
            )
            Text("Tinggi bar: ${String.format(Locale.US, "%.1f", vis.heightScale)}x", color = accent, fontSize = 12.sp)
            Slider(
                value = vis.heightScale,
                onValueChange = { AppPrefs.updateVisualizer(vis.copy(heightScale = it)) },
                valueRange = 0.5f..3f
            )
            Text("Tinggi jendela overlay: ${vis.heightDp} dp", color = accent, fontSize = 12.sp)
            Slider(
                value = vis.heightDp.toFloat(),
                onValueChange = { AppPrefs.updateVisualizer(vis.copy(heightDp = it.toInt())) },
                valueRange = 48f..600f
            )
            Text("Jumlah pita frekuensi: ${vis.barCount}", color = accent, fontSize = 12.sp)
            Slider(
                value = vis.barCount.toFloat(),
                onValueChange = { AppPrefs.updateVisualizer(vis.copy(barCount = it.toInt())) },
                valueRange = 16f..128f
            )
            Text("Kehalusan turun: ${String.format(Locale.US, "%.2f", vis.release)}", color = accent, fontSize = 12.sp)
            Slider(
                value = vis.release,
                onValueChange = { AppPrefs.updateVisualizer(vis.copy(release = it)) },
                valueRange = 0.05f..0.6f
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Warna acak sesuai ritme", color = Color.White, fontSize = 13.sp)
                Switch(checked = vis.rhythmRandomColor, onCheckedChange = { AppPrefs.updateVisualizer(vis.copy(rhythmRandomColor = it)) })
            }
            TextButton(onClick = {
                AppPrefs.updateVisualizer(vis.copy(gainDb = 0f, autoGain = true, heightScale = 1f, barCount = 48, attack = 0.62f, release = 0.22f))
            }) { Text("Reset ke bawaan", color = accent, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun PermRow(title: String, desc: String, granted: Boolean, optional: Boolean, accent: Color, surface: Color, actionLabel: String, onAction: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = surface)) {
        Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    if (optional) Text("  (opsional)", color = Color(0xFF8C909E), fontSize = 11.sp)
                }
                Spacer(Modifier.height(2.dp))
                Text(desc, color = Color(0xFF9EA3B0), fontSize = 11.5.sp)
            }
            Spacer(Modifier.width(10.dp))
            if (granted) {
                Icon(Icons.Rounded.CheckCircle, "OK", tint = accent)
            } else {
                Button(onClick = onAction, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                    Text(actionLabel, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun PermissionsScreen(accent: Color, surface: Color, onBack: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val tick = resumeTick.intValue
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        resumeTick.intValue++
        MusicRepository.triggerScan(ctx)
        MusicService.send(ctx, MusicService.ACTION_REFRESH_FX)
    }
    val audio = remember(tick) { PermissionHelper.hasAudioRecord(ctx) }
    val media = remember(tick) { PermissionHelper.hasMediaRead(ctx) }
    val notif = remember(tick) { PermissionHelper.hasNotifications(ctx) }
    val overlay = remember(tick) { PermissionHelper.hasOverlay(ctx) }
    val a11y = remember(tick) { PermissionHelper.isAccessibilityEnabled(ctx) }
    val battery = remember(tick) { PermissionHelper.isBatteryUnrestricted(ctx) }
    val allFiles = remember(tick) { PermissionHelper.hasAllFiles(ctx) }
    val requestRuntime = { launcher.launch(PermissionHelper.runtimePermissions()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SubHeader("Izin Aplikasi", onBack)
        Text("Izin diminta hanya untuk fitur yang memakainya. Anda bisa melewati yang opsional.", color = Color(0xFF9EA3B0), fontSize = 12.sp)
        if (!(audio && media && notif)) {
            Button(onClick = { requestRuntime() }, modifier = Modifier.fillMaxWidth()) { Text("Berikan izin dasar sekaligus") }
        }
        PermRow("Rekam Audio", "Dibutuhkan Visualizer agar frekuensi mengikuti musik (tidak merekam suara mikrofon).", audio, false, accent, surface, "Izinkan") { requestRuntime() }
        PermRow("Akses Musik", "Memindai dan memutar lagu di perangkat.", media, false, accent, surface, "Izinkan") { requestRuntime() }
        PermRow("Notifikasi", "Kontrol pemutar di bilah notifikasi dan layar kunci.", notif, true, accent, surface, "Izinkan") { requestRuntime() }
        PermRow("Tampil di atas aplikasi lain", "Untuk frekuensi mengambang, tombol bulat, dan overlay keyboard/mouse.", overlay, false, accent, surface, "Buka") { PermissionHelper.openOverlaySettings(ctx) }
        PermRow("Keyboard fisik (Aksesibilitas)", "Agar overlay menyala saat Anda menekan keyboard USB/Bluetooth. Android 13+: aktifkan dulu 'Izinkan setelan terbatas' di Info Aplikasi.", a11y, true, accent, surface, "Buka") { PermissionHelper.openAccessibilitySettings(ctx) }
        if (!a11y) {
            TextButton(onClick = { PermissionHelper.openAppDetails(ctx) }) { Text("Buka Info Aplikasi (setelan terbatas)", color = accent, fontSize = 12.sp) }
        }
        PermRow("Abaikan optimasi baterai", "Mencegah sistem menghentikan musik dan overlay di latar belakang. Di vivo/OriginOS aktifkan juga 'Mulai otomatis' dan 'Aktivitas latar belakang tinggi' lewat Info Aplikasi.", battery, true, accent, surface, "Atur") { PermissionHelper.openBatterySettings(ctx) }
        PermRow("Akses semua file", "Memindai folder yang tidak terlihat oleh MediaStore.", allFiles, true, accent, surface, "Buka") { PermissionHelper.openAllFiles(ctx) }
        Spacer(Modifier.height(4.dp))
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Selesai") }
        Spacer(Modifier.height(24.dp))
    }
}
