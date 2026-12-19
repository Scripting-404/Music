package com.scripting404.pulseeyemusic.audio

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.audiofx.Visualizer
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.scripting404.pulseeyemusic.PulseEyeApp
import com.scripting404.pulseeyemusic.R
import com.scripting404.pulseeyemusic.data.AppPrefs
import com.scripting404.pulseeyemusic.model.RepeatMode
import com.scripting404.pulseeyemusic.ui.MainActivity
import kotlin.math.sin
import kotlin.random.Random

class MusicService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var visualizer: Visualizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var currentIndex: Int = -1
    private var prevBands = FloatArray(36)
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
            // Fallback smooth visual pulse when Visualizer permission is absent or device blocks session capture
            if (playing && !hasVisualizerData) {
                val cfg = AppPrefs.visualizer.value
                val count = cfg.barCount.coerceIn(12, 64)
                if (prevBands.size != count) prevBands = FloatArray(count)
                simPhase += 0.24f
                val out = FloatArray(count)
                var bass = 0f
                for (i in 0 until count) {
                    val f = i.toFloat() / count
                    val target = (0.35f + 0.35f * kotlin.math.abs(sin(simPhase * 1.4f + i * 0.42f))
                        + 0.25f * Random.nextFloat() * (1f - f * 0.4f)).coerceIn(0.05f, 1f)
                    out[i] = prevBands[i] + (target - prevBands[i]) * 0.45f
                    if (i < count / 5) bass += out[i]
                }
                prevBands = out
                PlayerStateHolder.updateSpectrum(out, (bass / (count / 5).coerceAtLeast(1)).coerceIn(0f, 1f))
            } else if (!playing) {
                var any = false
                for (i in prevBands.indices) {
                    prevBands[i] *= 0.85f
                    if (prevBands[i] > 0.01f) any = true
                }
                if (any) PlayerStateHolder.updateSpectrum(prevBands, 0f)
            }
            handler.postDelayed(this, 33L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        handler.post(progressRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_INDEX -> {
                val idx = intent.getIntExtra(EXTRA_INDEX, 0)
                playIndex(idx)
            }
            ACTION_TOGGLE -> togglePlayPause()
            ACTION_NEXT -> playNext()
            ACTION_PREV -> playPrevious()
            ACTION_SEEK -> {
                val pos = intent.getIntExtra(EXTRA_SEEK_MS, 0)
                try { mediaPlayer?.seekTo(pos) } catch (_: Exception) {}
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
        } catch (_: Exception) {
        }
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
                        val count = cfg.barCount.coerceIn(12, 64)
                        if (prevBands.size != count) prevBands = FloatArray(count)
                        val out = FloatArray(count)
                        val bass = RustDspEngine.processFft(
                            fft, prevBands, out,
                            cfg.sensitivity, cfg.attack, cfg.release
                        )
                        prevBands = out
                        PlayerStateHolder.updateSpectrum(out, bass)
                    }
                }, Visualizer.getMaxCaptureRate() / 2, false, true)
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
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val prevPi = servicePi(ACTION_PREV, 1)
        val togglePi = servicePi(ACTION_TOGGLE, 2)
        val nextPi = servicePi(ACTION_NEXT, 3)

        return NotificationCompat.Builder(this, PulseEyeApp.CHANNEL_PLAYBACK)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(openIntent)
            .setOngoing(isPlaying)
            .addAction(android.R.drawable.ic_media_previous, "Prev", prevPi)
            .addAction(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isPlaying) "Pause" else "Play",
                togglePi
            )
            .addAction(android.R.drawable.ic_media_next, "Next", nextPi)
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
        try { mediaPlayer?.release() } catch (_: Exception) {}
        mediaPlayer = null
    }

    override fun onDestroy() {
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
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
