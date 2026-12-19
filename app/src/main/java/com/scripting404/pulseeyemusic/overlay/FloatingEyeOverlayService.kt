package com.scripting404.pulseeyemusic.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.scripting404.pulseeyemusic.PulseEyeApp
import com.scripting404.pulseeyemusic.R
import com.scripting404.pulseeyemusic.audio.MusicService
import com.scripting404.pulseeyemusic.audio.PlayerStateHolder
import com.scripting404.pulseeyemusic.data.AppPrefs
import com.scripting404.pulseeyemusic.model.EdgeSnap
import com.scripting404.pulseeyemusic.model.EyeCenterMode
import com.scripting404.pulseeyemusic.model.VisualizerConfig
import com.scripting404.pulseeyemusic.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Tombol bulat mengambang.
 * - Ring frekuensi di tepi lingkaran, mata natural di tengah.
 * - Ketuk: ikon-ikon fungsi MUNCUL MELINGKAR mengelilingi tombol (pengganti dropdown teks).
 * - Tekan lama: putar/jeda cepat. Seret: pindah, otomatis menempel ke sisi kiri/kanan.
 */
class FloatingEyeOverlayService : Service() {

    private lateinit var wm: WindowManager
    private var eyeView: EyeButtonView? = null
    private var menuView: RadialMenuView? = null
    private lateinit var eyeParams: WindowManager.LayoutParams
    private var eyeSizePx = 0
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val uiHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val stopPi = PendingIntent.getService(
            this, 12,
            Intent(this, FloatingEyeOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, PulseEyeApp.CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle(getString(R.string.eye_overlay))
            .setContentText("Ketuk tombol untuk kontrol cepat • tekan lama = putar/jeda")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Tutup", stopPi)
            .build()
        try {
            val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            ServiceCompat.startForeground(this, NOTIF_ID, notif, type)
        } catch (_: Exception) {}

        if (!android.provider.Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izin 'Tampil di atas aplikasi lain' belum diberikan", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        try {
            attachEyeButton()
            AppPrefs.setEyeOverlayActive(true)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopSelf()
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        dismissMenuNow()
        val (sw, sh) = ScreenUtil.size(this, wm)
        if (eyeView != null) {
            eyeParams.x = eyeParams.x.coerceIn(0, (sw - eyeSizePx).coerceAtLeast(0))
            eyeParams.y = eyeParams.y.coerceIn(0, (sh - eyeSizePx).coerceAtLeast(0))
            try { wm.updateViewLayout(eyeView, eyeParams) } catch (_: Exception) {}
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachEyeButton() {
        val d = resources.displayMetrics.density
        val (sw, sh) = ScreenUtil.size(this, wm)
        eyeSizePx = (72 * d).toInt()
        val saved = AppPrefs.eyePos.value

        eyeParams = WindowManager.LayoutParams(
            eyeSizePx, eyeSizePx, ScreenUtil.overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = saved.first.coerceIn(0, (sw - eyeSizePx).coerceAtLeast(0))
            y = saved.second.coerceIn(0, (sh - eyeSizePx).coerceAtLeast(0))
        }

        val view = EyeButtonView(this)
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        var longPressed = false
        val longPress = Runnable {
            if (!moved) {
                longPressed = true
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                MusicService.send(this, MusicService.ACTION_TOGGLE)
            }
        }

        view.setOnTouchListener { _, event ->
            val (w, h) = ScreenUtil.size(this, wm)
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = eyeParams.x
                    initY = eyeParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    longPressed = false
                    uiHandler.postDelayed(longPress, 480L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 * d || abs(dy) > 10 * d) {
                        if (!moved) uiHandler.removeCallbacks(longPress)
                        moved = true
                    }
                    if (moved) {
                        eyeParams.x = (initX + dx).coerceIn(0, (w - eyeSizePx).coerceAtLeast(0))
                        eyeParams.y = (initY + dy).coerceIn(0, (h - eyeSizePx).coerceAtLeast(0))
                        try { wm.updateViewLayout(view, eyeParams) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    uiHandler.removeCallbacks(longPress)
                    if (event.action == MotionEvent.ACTION_UP) {
                        when {
                            longPressed -> Unit
                            !moved -> openMenu()
                            else -> snapToSide(w)
                        }
                    }
                    true
                }
                else -> false
            }
        }

        eyeView = view
        wm.addView(view, eyeParams)

        scope.launch {
            PlayerStateHolder.state.collectLatest { st ->
                view.setAudio(st.bands, st.bassEnergy)
            }
        }
        scope.launch {
            AppPrefs.visualizer.collectLatest { c -> view.cfg = c }
        }
    }

    /** Menempel halus ke sisi kiri/kanan terdekat setelah digeser. */
    private fun snapToSide(screenW: Int) {
        val d = resources.displayMetrics.density
        val margin = (4 * d).toInt()
        val toRight = eyeParams.x + eyeSizePx / 2 > screenW / 2
        val targetX = if (toRight) screenW - eyeSizePx - margin else margin
        val startX = eyeParams.x
        ValueAnimator.ofInt(startX, targetX).apply {
            duration = 200L
            addUpdateListener {
                eyeParams.x = it.animatedValue as Int
                try { eyeView?.let { v -> wm.updateViewLayout(v, eyeParams) } } catch (_: Exception) {}
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    AppPrefs.saveEyePos(eyeParams.x, eyeParams.y)
                }
            })
            start()
        }
    }

    // ---------------- menu melingkar ----------------

    private fun buildItems(): List<RadialItem> {
        val st = PlayerStateHolder.state.value
        val vis = AppPrefs.visualizer.value
        val virt = AppPrefs.virtualizer.value
        val freqActive = AppPrefs.freqOverlayActive.value
        val virtActive = AppPrefs.virtOverlayActive.value
        val bothLocked = vis.locked && virt.locked
        val eyeMode = vis.eyeCenterMode == EyeCenterMode.EYE
        return listOf(
            RadialItem("toggle", if (st.isPlaying) "Jeda" else "Putar", if (st.isPlaying) RadialIcon.PAUSE else RadialIcon.PLAY),
            RadialItem("next", "Lagu berikutnya", RadialIcon.NEXT),
            RadialItem("prev", "Lagu sebelumnya", RadialIcon.PREV),
            RadialItem("freq", if (freqActive) "Sembunyikan frekuensi" else "Tampilkan frekuensi", RadialIcon.BARS, active = freqActive),
            RadialItem("flip", "Pindah atas / bawah", RadialIcon.FLIP),
            RadialItem("gain_down", "Gain turun", RadialIcon.GAIN_DOWN, keepOpen = true),
            RadialItem("gain_up", "Gain naik", RadialIcon.GAIN_UP, keepOpen = true),
            RadialItem("virt", if (virtActive) "Sembunyikan keyboard/mouse" else "Tampilkan keyboard/mouse", RadialIcon.KEYBOARD, active = virtActive),
            RadialItem("lock", if (bothLocked) "Buka kunci overlay" else "Kunci overlay (tembus sentuh)", if (bothLocked) RadialIcon.UNLOCK else RadialIcon.LOCK, active = bothLocked),
            RadialItem("mode", if (eyeMode) "Mode kode frekuensi" else "Mode mata natural", if (eyeMode) RadialIcon.CODE else RadialIcon.EYE),
            RadialItem("color", if (vis.rhythmRandomColor) "Warna ritme: aktif" else "Warna ritme acak", RadialIcon.COLOR, active = vis.rhythmRandomColor),
            RadialItem("app", "Buka aplikasi", RadialIcon.APP),
            RadialItem("close", "Tutup tombol mengambang", RadialIcon.CLOSE)
        )
    }

    private fun openMenu() {
        if (menuView != null) return
        val eye = eyeView ?: return
        val primary = AppPrefs.theme.value.primaryHex.toInt()
        val secondary = AppPrefs.theme.value.secondaryHex.toInt()
        val ax = eyeParams.x + eyeSizePx / 2f
        val ay = eyeParams.y + eyeSizePx / 2f

        lateinit var menu: RadialMenuView
        menu = RadialMenuView(
            this, ax, ay, buildItems(), primary, secondary,
            onPick = { item -> handlePick(item, menu) },
            onDismiss = { closeMenu() }
        )
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            ScreenUtil.overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        try {
            wm.addView(menu, lp)
            menuView = menu
            eye.visibility = View.INVISIBLE
            menu.animateOpen()
        } catch (_: Exception) {
            menuView = null
        }
    }

    private fun handlePick(item: RadialItem, menu: RadialMenuView) {
        when (item.id) {
            "toggle" -> MusicService.send(this, MusicService.ACTION_TOGGLE)
            "next" -> MusicService.send(this, MusicService.ACTION_NEXT)
            "prev" -> MusicService.send(this, MusicService.ACTION_PREV)
            "freq" -> {
                if (AppPrefs.freqOverlayActive.value) FrequencyOverlayService.stop(this)
                else FrequencyOverlayService.start(this)
            }
            "flip" -> {
                if (AppPrefs.freqOverlayActive.value) FrequencyOverlayService.flipEdge(this)
                else {
                    val cfg = AppPrefs.visualizer.value
                    val next = if (cfg.edgeSnap == EdgeSnap.TOP) EdgeSnap.BOTTOM else EdgeSnap.TOP
                    AppPrefs.updateVisualizer(cfg.copy(edgeSnap = next))
                    FrequencyOverlayService.start(this)
                }
            }
            "gain_down" -> adjustGain(-3f, menu)
            "gain_up" -> adjustGain(+3f, menu)
            "virt" -> {
                if (AppPrefs.virtOverlayActive.value) VirtualizerOverlayService.stop(this)
                else VirtualizerOverlayService.start(this)
            }
            "lock" -> {
                val v = AppPrefs.visualizer.value
                val k = AppPrefs.virtualizer.value
                val next = !(v.locked && k.locked)
                AppPrefs.updateVisualizer(v.copy(locked = next))
                AppPrefs.updateVirtualizer(k.copy(locked = next))
            }
            "mode" -> {
                val c = AppPrefs.visualizer.value
                val next = if (c.eyeCenterMode == EyeCenterMode.EYE) EyeCenterMode.REACTIVE_CODE else EyeCenterMode.EYE
                AppPrefs.updateVisualizer(c.copy(eyeCenterMode = next))
            }
            "color" -> {
                val c = AppPrefs.visualizer.value
                AppPrefs.updateVisualizer(c.copy(rhythmRandomColor = !c.rhythmRandomColor))
            }
            "app" -> {
                try {
                    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {}
            }
            "close" -> {
                dismissMenuNow()
                stopSelf()
                return
            }
        }
        if (item.keepOpen) {
            menu.items = buildItems()
        } else {
            closeMenu()
        }
    }

    private fun adjustGain(deltaDb: Float, menu: RadialMenuView) {
        val c = AppPrefs.visualizer.value
        val next = (c.gainDb + deltaDb).coerceIn(VisualizerConfig.GAIN_MIN_DB, VisualizerConfig.GAIN_MAX_DB)
        AppPrefs.updateVisualizer(c.copy(gainDb = next))
        menu.showToast(String.format(Locale.US, "Gain %+.0f dB", next))
    }

    private fun closeMenu() {
        val m = menuView ?: return
        menuView = null
        m.animateClose {
            try { wm.removeView(m) } catch (_: Exception) {}
            eyeView?.visibility = View.VISIBLE
        }
    }

    private fun dismissMenuNow() {
        val m = menuView ?: return
        menuView = null
        try { wm.removeView(m) } catch (_: Exception) {}
        eyeView?.visibility = View.VISIBLE
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
        dismissMenuNow()
        AppPrefs.setEyeOverlayActive(false)
        scope.cancel()
        eyeView?.let {
            it.stopLoop()
            try { wm.removeView(it) } catch (_: Exception) {}
        }
        eyeView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Animasi mata natural prosedural + ring frekuensi melingkar. */
    private class EyeButtonView(context: Context) : View(context) {
        var cfg: VisualizerConfig = VisualizerConfig()
        private var targetBands: FloatArray = FloatArray(0)
        private var bassEnergy: Float = 0f
        private val smoother = BandSmoother()

        private val uiHandler = Handler(Looper.getMainLooper())
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 4.5f
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 10, 14, 26)
            style = Paint.Style.FILL
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val scleraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(238, 248, 255)
            style = Paint.Style.FILL
        }
        private val irisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val pupilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(8, 10, 20)
            style = Paint.Style.FILL
        }
        private val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.MONOSPACE
            isFakeBoldText = true
        }
        private val catchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val eyePath = Path()

        private var targetGazeX = 0f
        private var targetGazeY = 0f
        private var gazeX = 0f
        private var gazeY = 0f
        private var blinkOpenness = 1f
        private var blinkPhase = 0
        private var doubleBlinkPending = false
        private var nextBlinkAt = System.currentTimeMillis() + Random.nextLong(2200L, 5200L)
        private var nextGazeAt = System.currentTimeMillis() + Random.nextLong(900L, 2800L)
        private var running = true

        fun setAudio(bands: FloatArray, bass: Float) {
            targetBands = bands
            bassEnergy = bass
        }

        private val ticker = object : Runnable {
            override fun run() {
                if (!running) return
                val now = System.currentTimeMillis()
                if (now >= nextGazeAt) {
                    val roll = Random.nextFloat()
                    if (roll < 0.28f) {
                        targetGazeX = 0f
                        targetGazeY = 0f
                    } else {
                        targetGazeX = (Random.nextFloat() * 2f - 1f) * 0.85f
                        targetGazeY = (Random.nextFloat() * 2f - 1f) * 0.55f
                    }
                    nextGazeAt = now + Random.nextLong(750L, 3400L)
                }
                gazeX += (targetGazeX - gazeX) * 0.16f
                gazeY += (targetGazeY - gazeY) * 0.16f

                if (blinkPhase == 0 && now >= nextBlinkAt) {
                    blinkPhase = 1
                    doubleBlinkPending = Random.nextFloat() < 0.22f
                }
                when (blinkPhase) {
                    1 -> {
                        blinkOpenness -= 0.28f
                        if (blinkOpenness <= 0.04f) {
                            blinkOpenness = 0.04f
                            blinkPhase = 2
                        }
                    }
                    2 -> {
                        blinkOpenness += 0.22f
                        if (blinkOpenness >= 1f) {
                            blinkOpenness = 1f
                            blinkPhase = 0
                            nextBlinkAt = if (doubleBlinkPending) {
                                doubleBlinkPending = false
                                now + 180L
                            } else {
                                now + Random.nextLong(2100L, 6200L)
                            }
                        }
                    }
                }
                invalidate()
                uiHandler.postDelayed(this, 24L)
            }
        }

        init { uiHandler.post(ticker) }

        fun stopLoop() {
            running = false
            uiHandler.removeCallbacks(ticker)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val maxR = minOf(cx, cy) - 6f
            val innerR = maxR * 0.64f
            val theme = AppPrefs.theme.value
            val primary = theme.primaryHex.toInt()
            val secondary = theme.secondaryHex.toInt()

            smoother.update(targetBands, attack = 0.5f, release = 0.18f)
            val bands = smoother.values

            val count = 32
            for (i in 0 until count) {
                val angle = (i.toFloat() / count) * (Math.PI * 2.0) - Math.PI / 2.0
                val amp = if (bands.isNotEmpty()) bands[(i * bands.size) / count] else 0f
                val len = (maxR - innerR) * (0.16f + (amp * cfg.heightScale).coerceIn(0f, 1f) * 0.84f)
                val x1 = cx + cos(angle).toFloat() * innerR
                val y1 = cy + sin(angle).toFloat() * innerR
                val x2 = cx + cos(angle).toFloat() * (innerR + len)
                val y2 = cy + sin(angle).toFloat() * (innerR + len)
                barPaint.color = if (theme.isRainbow) {
                    Color.HSVToColor(floatArrayOf((i.toFloat() / count) * 360f, 0.9f, 1f))
                } else {
                    if (i % 2 == 0) primary else secondary
                }
                canvas.drawLine(x1, y1, x2, y2, barPaint)
            }

            canvas.drawCircle(cx, cy, innerR * 0.95f, bgPaint)
            ringPaint.color = primary
            canvas.drawCircle(cx, cy, innerR * 0.95f, ringPaint)

            if (cfg.eyeCenterMode == EyeCenterMode.REACTIVE_CODE) {
                val snap = PlayerStateHolder.state.value
                val hz = snap.peakFreqHz
                val bassPct = (snap.bassEnergy * 100).toInt().coerceIn(0, 999)
                val tokens = arrayOf(
                    "0x" + hz.toString(16).uppercase(),
                    "${hz}Hz",
                    "BASS:$bassPct",
                    "FFT:${bands.size}",
                    if (snap.isPlaying) "PLAY" else "IDLE"
                )
                val active = tokens[abs(((System.currentTimeMillis() / 160L) + bassPct).toInt()) % tokens.size]
                codePaint.color = if (cfg.rhythmRandomColor) {
                    Color.HSVToColor(floatArrayOf((snap.bassEnergy * 280f + System.currentTimeMillis() / 25L) % 360f, 0.9f, 1f))
                } else primary
                codePaint.textSize = (innerR * 0.34f).coerceIn(12f, 26f)
                val ty = cy - (codePaint.descent() + codePaint.ascent()) / 2f
                canvas.drawText(active, cx, ty, codePaint)
                codePaint.textSize = (innerR * 0.22f).coerceIn(9f, 16f)
                codePaint.color = secondary
                canvas.drawText("dB:${bassPct / 2}", cx, ty + innerR * 0.32f, codePaint)
                return
            }

            val eyeHalfW = innerR * 0.72f
            val eyeHalfH = innerR * 0.44f * blinkOpenness.coerceAtLeast(0.05f)
            eyePath.reset()
            val steps = 40
            for (k in 0..steps) {
                val a = (k.toDouble() / steps) * Math.PI * 2.0
                val px = cx + eyeHalfW * cos(a).toFloat()
                val sa = sin(a)
                val py = cy + eyeHalfH * sa.toFloat() * abs(sa).pow(0.25).toFloat()
                if (k == 0) eyePath.moveTo(px, py) else eyePath.lineTo(px, py)
            }
            eyePath.close()
            canvas.drawPath(eyePath, scleraPaint)

            canvas.save()
            canvas.clipPath(eyePath)
            val irisR = innerR * 0.31f
            val ix = cx + gazeX * eyeHalfW * 0.34f
            val iy = cy + gazeY * innerR * 0.16f
            irisPaint.color = primary
            canvas.drawCircle(ix, iy, irisR, irisPaint)
            val pupilR = irisR * (0.44f + bassEnergy.coerceIn(0f, 1f) * 0.18f)
            canvas.drawCircle(ix, iy, pupilR, pupilPaint)
            canvas.drawCircle(ix - irisR * 0.32f, iy - irisR * 0.28f, irisR * 0.21f, catchPaint)
            canvas.drawCircle(ix + irisR * 0.26f, iy + irisR * 0.22f, irisR * 0.10f, catchPaint)
            canvas.restore()

            ringPaint.color = secondary
            canvas.drawPath(eyePath, ringPaint)
        }
    }

    companion object {
        const val ACTION_STOP = "com.scripting404.pulseeyemusic.EYE_STOP"
        private const val NOTIF_ID = 1003

        fun start(context: Context) {
            val i = Intent(context, FloatingEyeOverlayService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
                else context.startService(i)
            } catch (_: Exception) {}
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingEyeOverlayService::class.java))
        }
    }
}
