package com.scripting404.pulseeyemusic.audio

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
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
import androidx.core.app.NotificationCompat
import com.scripting404.pulseeyemusic.PulseEyeApp
import com.scripting404.pulseeyemusic.R
import com.scripting404.pulseeyemusic.data.AppPrefs
import com.scripting404.pulseeyemusic.model.RepeatMode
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
    private var hasVisualizerData = false
    private var simPhase = 0f

    private val progressRunnable = object : Runnable {
        override fun run() {
            val mp = mediaPlayer
            val playing = try { mp?.isPlaying == true } catch (_: Exception) { false }
            val pos = try { mp?.currentPosition?.toLong() ?: 0L } catch (_: Exception) { 0L }
            val dur = try { mp?.duration?.toLong() ?: 0L } catch (_: Exception) { 0L }
            if (currentIndex >= 0) {
                PlayerStateHolder.updatePlayback(currentIndex, playing, pos, dur)
            }
            if (playing && !hasVisualizerData) {
                val cfg = AppPrefs.visualizer.value
                val count = cfg.barCount.coerceIn(16, 128)
                if (prevBands.size != count) prevBands = FloatArray(count)
                simPhase += 0.28f
                val out = FloatArray(count)
                var bass = 0f
                var peakIdx = 0
                var peakVal = 0f
                for (i in 0 until count) {
                    val f = i.toFloat() / count
                    val base = (0.35f + 0.40f * abs(sin(simPhase * 1.4f + i * 0.35f)) +
                        0.25f * Random.nextFloat() * (1f - f * 0.35f))
                    val target = (base * cfg.sensitivity * 0.65f).let {
                        if (cfg.allowUnlimitedHeight) it.coerceAtLeast(0.04f) else it.coerceIn(0.04f, 1f)
                    }
                    out[i] = prevBands[i] + (target - prevBands[i]) * cfg.attack.coerceIn(0.1f, 1f)
                    if (out[i] > peakVal) { peakVal = out[i]; peakIdx = i }
                    if (i < count / 5) bass += out[i]
                }
                prevBands = out
                val approxHz = (40 + (peakIdx.toFloat() / count) * 14000).toInt()
                PlayerStateHolder.updateSpectrum(out, (bass / (count / 5).coerceAtLeast(1)).coerceIn(0f, 3f), approxHz)
            } else if (!playing) {
                var any = false
                for (i in prevBands.indices) {
                    prevBands[i] *= 0.85f
                    if (prevBands[i] > 0.01f) any = true
                }
                if (any) PlayerStateHolder.updateSpectrum(prevBands, 0f, 0)
            }
            handler.postDelayed(this, 28L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        handler.post(progressRunnable)
        serviceScope.launch {
            AppPrefs.eq.collectLatest { applyEqState(it) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_INDEX -> playIndex(intent.getIntExtra(EXTRA_INDEX, 0))
            ACTION_TOGGLE -> togglePlayPause()
            ACTION_NEXT -> playNext()
            ACTION_PREV -> playPrevious()
            ACTION_SEEK -> {
                try { mediaPlayer?.seekTo(intent.getIntExtra(EXTRA_SEEK_MS, 0)) } catch (_: Exception) {}
            }
            ACTION_STOP -> {
                releasePlayer()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun playIndex(index: Int) {
        val tracks = PlayerStateHolder.state.value.tracks
        if (tracks.isEmpty()) return
        val safeIdx = index.coerceIn(0, tracks.lastIndex)
        currentIndex = safeIdx
        val track = tracks[safeIdx]

        releasePlayer()
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(this@MusicService, Uri.parse(track.uriString))
                setOnPreparedListener {
                    start()
                    attachAudioFx(audioSessionId)
                    attachVisualizer(audioSessionId)
                    PlayerStateHolder.updatePlayback(safeIdx, true, 0L, duration.toLong())
                    startForeground(NOTIF_ID, buildNotification(track.title, track.artist, true))
                }
                setOnCompletionListener {
                    when (PlayerStateHolder.state.value.repeatMode) {
                        RepeatMode.ONE -> playIndex(currentIndex)
                        RepeatMode.ALL -> playNext()
                        RepeatMode.OFF -> {
                            if (currentIndex < tracks.lastIndex) playNext()
                            else PlayerStateHolder.updatePlayback(currentIndex, false, 0L, duration.toLong())
                        }
                    }
                }
                prepareAsync()
            }
            mediaPlayer = mp
            startForeground(NOTIF_ID, buildNotification(track.title, track.artist, true))
        } catch (_: Exception) {}
    }

    private fun attachAudioFx(sessionId: Int) {
        try {
            equalizer?.release()
            equalizer = Equalizer(0, sessionId)
        } catch (_: Exception) {}
        try {
            bassBoost?.release()
            bassBoost = BassBoost(0, sessionId)
        } catch (_: Exception) {}
        try {
            audioVirtualizer?.release()
            @Suppress("DEPRECATION")
            audioVirtualizer = Virtualizer(0, sessionId)
        } catch (_: Exception) {}
        applyEqState(AppPrefs.eq.value)
    }

    private fun applyEqState(cfg: com.scripting404.pulseeyemusic.model.EqConfig) {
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

    private fun attachVisualizer(sessionId: Int) {
        hasVisualizerData = false
        try {
            visualizer?.release()
            val v = Visualizer(sessionId).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}
                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                        if (fft == null || fft.size < 4) return
                        hasVisualizerData = true
                        val cfg = AppPrefs.visualizer.value
                        val count = cfg.barCount.coerceIn(16, 128)
                        if (prevBands.size != count) prevBands = FloatArray(count)
                        val out = FloatArray(count)
                        val rawBass = RustDspEngine.processFft(
                            fft, prevBands, out,
                            cfg.sensitivity.coerceAtMost(1f.let { if (cfg.allowUnlimitedHeight) 100f else 4f }),
                            cfg.attack, cfg.release
                        )
                        // Unlimited height multiplier applied cleanly on top of normalized Rust DSP output!
                        val gainMult = if (cfg.allowUnlimitedHeight) (cfg.sensitivity / 1.65f).coerceAtLeast(0.15f) else 1f
                        var peakIdx = 0
                        var peakVal = 0f
                        for (i in out.indices) {
                            val boosted = out[i] * gainMult
                            out[i] = boosted
                            if (boosted > peakVal) { peakVal = boosted; peakIdx = i }
                        }
                        prevBands = out
                        val sr = (samplingRate / 1000).coerceAtLeast(44100)
                        val approxHz = ((peakIdx.toFloat() / count) * (sr / 4f)).toInt().coerceAtLeast(20)
                        PlayerStateHolder.updateSpectrum(out, (rawBass * gainMult).coerceAtLeast(0f), approxHz)
                    }
                }, Visualizer.getMaxCaptureRate(), false, true)
                enabled = true
            }
            visualizer = v
        } catch (_: Exception) {
            hasVisualizerData = false
        }
    }

    private fun togglePlayPause() {
        val mp = mediaPlayer
        if (mp == null) {
            if (PlayerStateHolder.state.value.tracks.isNotEmpty()) playIndex(0)
            return
        }
        try {
            if (mp.isPlaying) {
                mp.pause()
                val t = PlayerStateHolder.state.value.currentTrack
                PlayerStateHolder.updatePlayback(currentIndex, false, mp.currentPosition.toLong(), mp.duration.toLong())
                if (t != null) startForeground(NOTIF_ID, buildNotification(t.title, t.artist, false))
            } else {
                mp.start()
                val t = PlayerStateHolder.state.value.currentTrack
                PlayerStateHolder.updatePlayback(currentIndex, true, mp.currentPosition.toLong(), mp.duration.toLong())
                if (t != null) startForeground(NOTIF_ID, buildNotification(t.title, t.artist, true))
            }
        } catch (_: Exception) {}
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
        val prev = if (currentIndex <= 0) st.tracks.lastIndex else currentIndex - 1
        playIndex(prev)
    }

    private fun buildNotification(title: String, artist: String, isPlaying: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, PulseEyeApp.CHANNEL_PLAYBACK)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(openIntent)
            .setOngoing(isPlaying)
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

    private fun releasePlayer() {
        try { visualizer?.enabled = false; visualizer?.release() } catch (_: Exception) {}
        visualizer = null
        try { equalizer?.release() } catch (_: Exception) {}
        equalizer = null
        try { bassBoost?.release() } catch (_: Exception) {}
        bassBoost = null
        try { audioVirtualizer?.release() } catch (_: Exception) {}
        audioVirtualizer = null
        try { mediaPlayer?.release() } catch (_: Exception) {}
        mediaPlayer = null
    }

    override fun onDestroy() {
        serviceScope.cancel()
        handler.removeCallbacks(progressRunnable)
        releasePlayer()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_PLAY_INDEX = "com.scripting404.pulseeyemusic.PLAY_INDEX"
        const val ACTION_TOGGLE = "com.scripting404.pulseeyemusic.TOGGLE"
        const val ACTION_NEXT = "com.scripting404.pulseeyemusic.NEXT"
        const val ACTION_PREV = "com.scripting404.pulseeyemusic.PREV"
        const val ACTION_SEEK = "com.scripting404.pulseeyemusic.SEEK"
        const val ACTION_STOP = "com.scripting404.pulseeyemusic.STOP"
        const val EXTRA_INDEX = "extra_index"
        const val EXTRA_SEEK_MS = "extra_seek_ms"
        private const val NOTIF_ID = 1001

        fun send(context: Context, action: String, index: Int? = null, seekMs: Int? = null) {
            val intent = Intent(context, MusicService::class.java).apply {
                this.action = action
                index?.let { putExtra(EXTRA_INDEX, it) }
                seekMs?.let { putExtra(EXTRA_SEEK_MS, it) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }
    }
}
