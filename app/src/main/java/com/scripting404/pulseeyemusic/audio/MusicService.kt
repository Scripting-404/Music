package com.scripting404.pulseeyemusic.audio

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.media.audiofx.Visualizer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.scripting404.pulseeyemusic.PulseEyeApp
import com.scripting404.pulseeyemusic.R
import com.scripting404.pulseeyemusic.data.AppPrefs
import com.scripting404.pulseeyemusic.model.EqConfig
import com.scripting404.pulseeyemusic.model.RepeatMode
import com.scripting404.pulseeyemusic.model.VisualizerStatus
import com.scripting404.pulseeyemusic.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pemutar musik (foreground service).
 *
 * v2:
 * - selalu memanggil startForeground (menghilangkan crash "did not call startForeground")
 * - audio focus (telepon/video/aplikasi lain menjeda otomatis, lalu lanjut)
 * - jeda otomatis saat headset dicabut
 * - MediaSession: tombol headset/Bluetooth + kontrol layar kunci
 * - frekuensi memakai DSP baru (dB + auto-gain) dan frekuensi sampling yang benar
 * - lagu rusak dilewati otomatis, bukan macet
 */
class MusicService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var visualizer: Visualizer? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var audioVirtualizer: Virtualizer? = null

    private val handler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var currentIndex: Int = -1
    private var prevBands = FloatArray(64)
    @Volatile private var visualizerLive = false
    private var simPhase = 0f
    private var errorStreak = 0

    private lateinit var audioManager: AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var resumeOnFocusGain = false
    private var session: MediaSessionCompat? = null
    private var noisyRegistered = false

    private val audioAttrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    // ---------- loop ----------

    private val progressRunnable = object : Runnable {
        override fun run() {
            val mp = mediaPlayer
            if (mp != null && currentIndex >= 0) {
                PlayerStateHolder.updatePlayback(currentIndex, isPlayingNow(), safePos(), safeDur())
            }
            handler.postDelayed(this, 250L)
        }
    }

    /** Animasi cadangan HANYA bila Visualizer asli tidak tersedia (izin belum diberikan, dll). */
    private val spectrumRunnable = object : Runnable {
        override fun run() {
            if (!visualizerLive) runFallbackSpectrum()
            handler.postDelayed(this, 33L)
        }
    }

    private fun runFallbackSpectrum() {
        val cfg = AppPrefs.visualizer.value
        val count = cfg.barCount.coerceIn(16, 128)
        if (prevBands.size != count) prevBands = FloatArray(count)
        val playing = isPlayingNow()
        val out = FloatArray(count)
        var bass = 0f
        var any = false
        if (playing) {
            simPhase += 0.28f
            val gain = cfg.gainLinear.coerceIn(0.5f, 2f)
            for (i in 0 until count) {
                val f = i.toFloat() / count
                val base = 0.22f + 0.30f * abs(sin(simPhase * 1.3f + i * 0.35f)) +
                    0.14f * Random.nextFloat() * (1f - f * 0.4f)
                val target = (base * gain).coerceIn(0.03f, 1f)
                out[i] = prevBands[i] + (target - prevBands[i]) * cfg.attack.coerceIn(0.1f, 1f)
                if (i < count / 5) bass += out[i]
            }
            any = true
        } else {
            for (i in 0 until count) {
                out[i] = prevBands[i] * 0.85f
                if (out[i] > 0.01f) any = true
            }
        }
        prevBands = out
        if (any) {
            PlayerStateHolder.updateSpectrum(out, (bass / (count / 5).coerceAtLeast(1)).coerceIn(0f, 1f), 0)
        }
    }

    // ---------- lifecycle ----------

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        setupSession()
        registerNoisyReceiver()
        refreshNotification()
        handler.post(progressRunnable)
        handler.post(spectrumRunnable)
        serviceScope.launch {
            AppPrefs.eq.collectLatest { applyEqState(it) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Wajib: startForegroundService() harus diikuti startForeground() secepatnya.
        refreshNotification()
        when (intent?.action) {
            ACTION_PLAY_INDEX -> playIndex(intent.getIntExtra(EXTRA_INDEX, 0))
            ACTION_TOGGLE -> togglePlayPause()
            ACTION_PLAY -> resumePlayback()
            ACTION_PAUSE -> pausePlayback()
            ACTION_NEXT -> playNext()
            ACTION_PREV -> playPrevious()
            ACTION_SEEK -> seekTo(intent.getIntExtra(EXTRA_SEEK_MS, 0))
            ACTION_REFRESH_FX -> {
                val mp = mediaPlayer
                if (mp != null && visualizer == null) {
                    try { attachVisualizer(mp.audioSessionId) } catch (_: Exception) {}
                }
            }
            ACTION_STOP -> stopAll()
        }
        // Tidak ada yang diputar & tidak ada yang akan diputar -> jangan menahan notifikasi kosong
        if (mediaPlayer == null && intent?.action != ACTION_STOP) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        handler.removeCallbacksAndMessages(null)
        unregisterNoisyReceiver()
        releasePlayer()
        abandonFocus()
        session?.isActive = false
        session?.release()
        session = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ---------- playback ----------

    private fun isPlayingNow(): Boolean = try { mediaPlayer?.isPlaying == true } catch (_: Exception) { false }
    private fun safePos(): Long = try { mediaPlayer?.currentPosition?.toLong() ?: 0L } catch (_: Exception) { 0L }
    private fun safeDur(): Long = try { mediaPlayer?.duration?.toLong()?.coerceAtLeast(0L) ?: 0L } catch (_: Exception) { 0L }

    private fun playIndex(index: Int) {
        val tracks = PlayerStateHolder.state.value.tracks
        if (tracks.isEmpty()) return
        val safeIdx = index.coerceIn(0, tracks.lastIndex)
        currentIndex = safeIdx
        val track = tracks[safeIdx]

        releasePlayer()
        RustDspEngine.reset()
        prevBands = FloatArray(prevBands.size)
        requestFocus()
        PlayerStateHolder.updatePlayback(safeIdx, false, 0L, track.durationMs)

        try {
            val mp = MediaPlayer()
            mediaPlayer = mp
            mp.setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
            mp.setAudioAttributes(audioAttrs)
            mp.setDataSource(this, Uri.parse(track.uriString))
            mp.setOnPreparedListener { p ->
                if (mediaPlayer !== p) return@setOnPreparedListener
                errorStreak = 0
                p.start()
                attachAudioFx(p.audioSessionId)
                attachVisualizer(p.audioSessionId)
                PlayerStateHolder.updatePlayback(safeIdx, true, 0L, p.duration.toLong().coerceAtLeast(0L))
                updateSession()
                refreshNotification()
            }
            mp.setOnCompletionListener { p ->
                if (mediaPlayer === p) onTrackCompleted()
            }
            mp.setOnErrorListener { p, _, _ ->
                if (mediaPlayer === p) handlePlayError()
                true
            }
            mp.prepareAsync()
            refreshNotification()
        } catch (_: Exception) {
            handlePlayError()
        }
    }

    private fun handlePlayError() {
        errorStreak++
        val st = PlayerStateHolder.state.value
        if (errorStreak <= 3 && st.tracks.size > 1) {
            handler.postDelayed({ playNext() }, 400L)
        } else {
            releasePlayer()
            PlayerStateHolder.updatePlayback(currentIndex, false, 0L, 0L)
            updateSession()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    private fun onTrackCompleted() {
        val st = PlayerStateHolder.state.value
        when (st.repeatMode) {
            RepeatMode.ONE -> playIndex(currentIndex)
            RepeatMode.ALL -> playNext()
            RepeatMode.OFF -> {
                if (currentIndex < st.tracks.lastIndex) playNext()
                else {
                    PlayerStateHolder.updatePlayback(currentIndex, false, 0L, safeDur())
                    updateSession()
                    refreshNotification()
                }
            }
        }
    }

    private fun togglePlayPause() {
        if (mediaPlayer == null) {
            val st = PlayerStateHolder.state.value
            if (st.tracks.isNotEmpty()) playIndex(if (st.currentIndex >= 0) st.currentIndex else 0)
            return
        }
        if (isPlayingNow()) pausePlayback() else resumePlayback()
    }

    private fun pausePlayback() {
        val mp = mediaPlayer ?: return
        try { if (mp.isPlaying) mp.pause() } catch (_: Exception) {}
        PlayerStateHolder.updatePlayback(currentIndex, false, safePos(), safeDur())
        updateSession()
        refreshNotification()
    }

    private fun resumePlayback() {
        val mp = mediaPlayer
        if (mp == null) {
            togglePlayPause()
            return
        }
        requestFocus()
        try { mp.start() } catch (_: Exception) {}
        PlayerStateHolder.updatePlayback(currentIndex, true, safePos(), safeDur())
        updateSession()
        refreshNotification()
    }

    private fun seekTo(ms: Int) {
        try { mediaPlayer?.seekTo(ms) } catch (_: Exception) {}
        PlayerStateHolder.updatePlayback(currentIndex, isPlayingNow(), ms.toLong(), safeDur())
        updateSession()
    }

    private fun playNext() {
        val st = PlayerStateHolder.state.value
        if (st.tracks.isEmpty()) return
        val next = if (st.shuffle && st.tracks.size > 1) {
            var candidate = currentIndex
            while (candidate == currentIndex) candidate = Random.nextInt(st.tracks.size)
            candidate
        } else {
            (currentIndex + 1) % st.tracks.size
        }
        playIndex(next)
    }

    private fun playPrevious() {
        val st = PlayerStateHolder.state.value
        if (st.tracks.isEmpty()) return
        // Seperti pemutar modern: jika sudah > 3 detik, ulang lagu ini dulu
        if (safePos() > 3000L) {
            seekTo(0)
            return
        }
        val prev = if (currentIndex <= 0) st.tracks.lastIndex else currentIndex - 1
        playIndex(prev)
    }

    private fun stopAll() {
        releasePlayer()
        abandonFocus()
        PlayerStateHolder.updatePlayback(currentIndex, false, 0L, 0L)
        updateSession()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---------- audio focus & noisy ----------

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                pausePlayback()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (isPlayingNow()) {
                    resumeOnFocusGain = true
                    pausePlayback()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                try { mediaPlayer?.setVolume(0.25f, 0.25f) } catch (_: Exception) {}
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                try { mediaPlayer?.setVolume(1f, 1f) } catch (_: Exception) {}
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    resumePlayback()
                }
            }
        }
    }

    private fun requestFocus(): Boolean {
        return try {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(audioAttrs)
                .setOnAudioFocusChangeListener(focusListener)
                .build().also { focusRequest = it }
            audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    private fun abandonFocus() {
        try { focusRequest?.let { audioManager.abandonAudioFocusRequest(it) } } catch (_: Exception) {}
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && isPlayingNow()) {
                pausePlayback()
            }
        }
    }

    private fun registerNoisyReceiver() {
        if (noisyRegistered) return
        try {
            ContextCompat.registerReceiver(
                this, noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            noisyRegistered = true
        } catch (_: Exception) {}
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyRegistered) return
        try { unregisterReceiver(noisyReceiver) } catch (_: Exception) {}
        noisyRegistered = false
    }

    // ---------- media session ----------

    private fun setupSession() {
        try {
            val s = MediaSessionCompat(this, "PulseEyeSession")
            s.setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() { resumePlayback() }
                override fun onPause() { pausePlayback() }
                override fun onSkipToNext() { playNext() }
                override fun onSkipToPrevious() { playPrevious() }
                override fun onSeekTo(pos: Long) { seekTo(pos.toInt()) }
                override fun onStop() { stopAll() }
            })
            s.isActive = true
            session = s
            updateSession()
        } catch (_: Exception) {
            session = null
        }
    }

    private fun updateSession() {
        val s = session ?: return
        val playing = isPlayingNow()
        val state = when {
            playing -> PlaybackStateCompat.STATE_PLAYING
            mediaPlayer != null -> PlaybackStateCompat.STATE_PAUSED
            else -> PlaybackStateCompat.STATE_STOPPED
        }
        s.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                        PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or PlaybackStateCompat.ACTION_SEEK_TO or
                        PlaybackStateCompat.ACTION_STOP
                )
                .setState(state, safePos(), if (playing) 1f else 0f)
                .build()
        )
        PlayerStateHolder.state.value.currentTrack?.let { t ->
            s.setMetadata(
                MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE, t.title)
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, t.artist)
                    .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, t.album)
                    .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, safeDur().takeIf { it > 0 } ?: t.durationMs)
                    .build()
            )
        }
    }

    // ---------- audio fx & visualizer ----------

    private fun attachAudioFx(sessionId: Int) {
        try { equalizer?.release(); equalizer = Equalizer(0, sessionId) } catch (_: Exception) { equalizer = null }
        try { bassBoost?.release(); bassBoost = BassBoost(0, sessionId) } catch (_: Exception) { bassBoost = null }
        try {
            audioVirtualizer?.release()
            @Suppress("DEPRECATION")
            audioVirtualizer = Virtualizer(0, sessionId)
        } catch (_: Exception) { audioVirtualizer = null }
        applyEqState(AppPrefs.eq.value)
    }

    private fun applyEqState(cfg: EqConfig) {
        try {
            equalizer?.let { eq ->
                eq.enabled = cfg.enabled
                val bands = eq.numberOfBands.toInt()
                val min = eq.bandLevelRange[0].toInt()
                val max = eq.bandLevelRange[1].toInt()
                for (b in 0 until bands) {
                    val lvl = cfg.bandLevels.getOrElse(b) { 0 }.coerceIn(min, max)
                    eq.setBandLevel(b.toShort(), lvl.toShort())
                }
            }
        } catch (_: Exception) {}
        try {
            bassBoost?.let { bb ->
                bb.enabled = cfg.enabled
                bb.setStrength(cfg.bassBoostStrength.coerceIn(0, 1000).toShort())
            }
        } catch (_: Exception) {}
        try {
            audioVirtualizer?.let { vz ->
                vz.enabled = cfg.enabled
                vz.setStrength(cfg.virtualizerStrength.coerceIn(0, 1000).toShort())
            }
        } catch (_: Exception) {}
    }

    private fun releaseVisualizer() {
        visualizerLive = false
        try { visualizer?.enabled = false } catch (_: Exception) {}
        try { visualizer?.release() } catch (_: Exception) {}
        visualizer = null
    }

    private fun attachVisualizer(sessionId: Int) {
        releaseVisualizer()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            PlayerStateHolder.setVisualizerStatus(VisualizerStatus.NO_PERMISSION)
            return
        }
        try {
            val v = Visualizer(sessionId)
            val range = Visualizer.getCaptureSizeRange()
            v.captureSize = range[1].coerceAtMost(1024).coerceAtLeast(range[0])
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}
                override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    handleFft(fft, samplingRate)
                }
            }, Visualizer.getMaxCaptureRate(), false, true)
            v.enabled = true
            visualizer = v
            visualizerLive = true
            PlayerStateHolder.setVisualizerStatus(VisualizerStatus.LIVE)
        } catch (_: Throwable) {
            visualizerLive = false
            visualizer = null
            PlayerStateHolder.setVisualizerStatus(VisualizerStatus.UNAVAILABLE)
        }
    }

    private fun handleFft(fft: ByteArray?, samplingRateMilliHz: Int) {
        if (fft == null || fft.size < 8) return
        val cfg = AppPrefs.visualizer.value
        val count = cfg.barCount.coerceIn(16, 128)
        var prev = prevBands
        if (prev.size != count) prev = FloatArray(count)
        val out = FloatArray(count)
        // samplingRate dari Visualizer dalam milli-Hz (mis. 44100000)
        val sr = if (samplingRateMilliHz > 1000) samplingRateMilliHz / 1000 else 44100
        val bass = RustDspEngine.processFft(
            fft, prev, out, cfg.gainLinear, cfg.attack, cfg.release, sr, cfg.autoGain
        )
        prevBands = out
        PlayerStateHolder.updateSpectrum(out, bass, RustDspEngine.lastPeakHz, VisualizerStatus.LIVE)
    }

    private fun releasePlayer() {
        releaseVisualizer()
        try { equalizer?.release() } catch (_: Exception) {}
        equalizer = null
        try { bassBoost?.release() } catch (_: Exception) {}
        bassBoost = null
        try { audioVirtualizer?.release() } catch (_: Exception) {}
        audioVirtualizer = null
        val mp = mediaPlayer
        mediaPlayer = null
        try { mp?.setOnPreparedListener(null); mp?.setOnCompletionListener(null); mp?.setOnErrorListener(null) } catch (_: Exception) {}
        try { mp?.release() } catch (_: Exception) {}
    }

    // ---------- notification ----------

    private fun refreshNotification() {
        val st = PlayerStateHolder.state.value
        val t = st.currentTrack
        val n = buildNotification(
            t?.title ?: getString(R.string.app_name),
            t?.artist ?: "",
            isPlayingNow()
        )
        try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else 0
            ServiceCompat.startForeground(this, NOTIF_ID, n, type)
        } catch (_: Exception) {}
    }

    private fun buildNotification(title: String, artist: String, isPlaying: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val style = androidx.media.app.NotificationCompat.MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
        session?.let { style.setMediaSession(it.sessionToken) }
        return NotificationCompat.Builder(this, PulseEyeApp.CHANNEL_PLAYBACK)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(openIntent)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setStyle(style)
            .addAction(android.R.drawable.ic_media_previous, "Prev", servicePi(ACTION_PREV, 1))
            .addAction(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isPlaying) "Pause" else "Play",
                servicePi(ACTION_TOGGLE, 2)
            )
            .addAction(android.R.drawable.ic_media_next, "Next", servicePi(ACTION_NEXT, 3))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun servicePi(action: String, code: Int): PendingIntent {
        val i = Intent(this, MusicService::class.java).apply { this.action = action }
        return PendingIntent.getService(this, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        const val ACTION_PLAY_INDEX = "com.scripting404.pulseeyemusic.PLAY_INDEX"
        const val ACTION_TOGGLE = "com.scripting404.pulseeyemusic.TOGGLE"
        const val ACTION_PLAY = "com.scripting404.pulseeyemusic.PLAY"
        const val ACTION_PAUSE = "com.scripting404.pulseeyemusic.PAUSE"
        const val ACTION_NEXT = "com.scripting404.pulseeyemusic.NEXT"
        const val ACTION_PREV = "com.scripting404.pulseeyemusic.PREV"
        const val ACTION_SEEK = "com.scripting404.pulseeyemusic.SEEK"
        const val ACTION_STOP = "com.scripting404.pulseeyemusic.STOP"
        const val ACTION_REFRESH_FX = "com.scripting404.pulseeyemusic.REFRESH_FX"
        const val EXTRA_INDEX = "extra_index"
        const val EXTRA_SEEK_MS = "extra_seek_ms"
        private const val NOTIF_ID = 1001

        fun send(context: Context, action: String, index: Int? = null, seekMs: Int? = null) {
            val intent = Intent(context, MusicService::class.java).apply {
                this.action = action
                index?.let { putExtra(EXTRA_INDEX, it) }
                seekMs?.let { putExtra(EXTRA_SEEK_MS, it) }
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
                else context.startService(intent)
            } catch (_: Exception) {}
        }
    }
}
