package com.scripting404.pulseeyemusic.overlay

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.scripting404.pulseeyemusic.PulseEyeApp
import com.scripting404.pulseeyemusic.R
import com.scripting404.pulseeyemusic.audio.PlayerStateHolder
import com.scripting404.pulseeyemusic.data.AppPrefs
import com.scripting404.pulseeyemusic.model.EdgeSnap
import com.scripting404.pulseeyemusic.model.VisualizerConfig
import com.scripting404.pulseeyemusic.model.VisualizerStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Overlay frekuensi mengambang.
 * - Menempel HANYA di tepi atas / bawah, otomatis berputar 180° di tepi atas.
 * - Pegangan kiri/kanan untuk memanjang/memendekkan; tinggi bisa diatur 48dp .. 80% layar.
 * - v2: gerak dihaluskan di sisi tampilan (mulus), level bar dibatasi 0..1 (tidak penuh terus).
 */
class FrequencyOverlayService : Service() {

    private lateinit var wm: WindowManager
    private var barView: FrequencyBarView? = null
    private lateinit var params: WindowManager.LayoutParams
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val stopPi = PendingIntent.getService(
            this, 11,
            Intent(this, FrequencyOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, PulseEyeApp.CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle(getString(R.string.freq_overlay))
            .setContentText("Geser untuk pindah • tarik pegangan untuk ubah panjang")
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
            attachOverlay()
            AppPrefs.setFreqOverlayActive(true)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlay() {
        val d = resources.displayMetrics.density
        val (screenW, screenH) = ScreenUtil.size(this, wm)
        val cfg = AppPrefs.visualizer.value
        val heightPx = (cfg.heightDp * d).toInt().coerceIn((48 * d).toInt(), (screenH * 0.8f).toInt())
        val widthPx = cfg.widthPx.coerceIn(220, screenW)

        params = WindowManager.LayoutParams(
            widthPx, heightPx, ScreenUtil.overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (cfg.edgeSnap == EdgeSnap.TOP) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
            x = cfg.offsetX
            y = 0
        }

        val view = FrequencyBarView(this)
        view.applyConfig(cfg)

        var startRawX = 0f
        var startRawY = 0f
        var startWidth = widthPx
        var startOffsetX = cfg.offsetX
        var mode = 0 // 0=pindah, 1=ubah kiri, 2=ubah kanan

        view.setOnTouchListener { _, event ->
            val currentCfg = AppPrefs.visualizer.value
            if (currentCfg.locked) return@setOnTouchListener false
            val (sw, sh) = ScreenUtil.size(this, wm)
            val handleZone = 34 * d
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startWidth = params.width
                    startOffsetX = params.x
                    mode = when {
                        event.x < handleZone -> 1
                        event.x > view.width - handleZone -> 2
                        else -> 0
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - startRawX).toInt()
                    val dy = (event.rawY - startRawY).toInt()
                    when (mode) {
                        1 -> params.width = (startWidth - dx * 2).coerceIn(220, sw)
                        2 -> params.width = (startWidth + dx * 2).coerceIn(220, sw)
                        else -> {
                            params.x = (startOffsetX + dx).coerceIn(-sw / 2, sw / 2)
                            val midY = sh / 2
                            val newEdge = if (event.rawY < midY) EdgeSnap.TOP else EdgeSnap.BOTTOM
                            if (view.edgeSnap != newEdge) {
                                view.edgeSnap = newEdge
                                params.gravity = (if (newEdge == EdgeSnap.TOP) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
                            }
                            params.y = if (newEdge == EdgeSnap.TOP) dy.coerceIn(0, midY) else (-dy).coerceIn(0, midY)
                        }
                    }
                    try { wm.updateViewLayout(view, params) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    // Selalu menempel ke tepi ATAS atau BAWAH saja (tidak pernah kiri/kanan)
                    val targetEdge = if (event.rawY < sh / 2f) EdgeSnap.TOP else EdgeSnap.BOTTOM
                    view.edgeSnap = targetEdge
                    params.gravity = (if (targetEdge == EdgeSnap.TOP) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
                    params.y = 0
                    try { wm.updateViewLayout(view, params) } catch (_: Exception) {}
                    view.invalidate()
                    AppPrefs.updateVisualizer(
                        currentCfg.copy(edgeSnap = targetEdge, offsetX = params.x, widthPx = params.width)
                    )
                    true
                }
                else -> false
            }
        }

        barView = view
        wm.addView(view, params)

        scope.launch {
            PlayerStateHolder.state.collectLatest { st ->
                view.setTarget(st.bands)
            }
        }
        scope.launch {
            AppPrefs.visualizer.collectLatest { c ->
                val (sw, sh) = ScreenUtil.size(this@FrequencyOverlayService, wm)
                val targetH = (c.heightDp * d).toInt().coerceIn((48 * d).toInt(), (sh * 0.8f).toInt())
                val targetW = c.widthPx.coerceIn(220, sw)
                view.applyConfig(c)
                params.gravity = (if (c.edgeSnap == EdgeSnap.TOP) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
                params.width = targetW
                params.height = targetH
                var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                if (c.locked) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                params.flags = flags
                params.x = c.offsetX
                params.y = 0
                try { wm.updateViewLayout(view, params) } catch (_: Exception) {}
                view.invalidate()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_FLIP_EDGE -> {
                val cfg = AppPrefs.visualizer.value
                val next = if (cfg.edgeSnap == EdgeSnap.TOP) EdgeSnap.BOTTOM else EdgeSnap.TOP
                AppPrefs.updateVisualizer(cfg.copy(edgeSnap = next))
            }
            ACTION_STOP -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        AppPrefs.setFreqOverlayActive(false)
        scope.cancel()
        barView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        barView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private class FrequencyBarView(context: Context) : View(context) {
        var edgeSnap: EdgeSnap = EdgeSnap.BOTTOM
        private var cfg: VisualizerConfig = VisualizerConfig()
        private var target: FloatArray = FloatArray(0)
        private val smoother = BandSmoother()

        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(135, 255, 255, 255)
            style = Paint.Style.FILL
        }
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val rect = RectF()
        private var peaks = FloatArray(0)
        private var gradient: LinearGradient? = null
        private var gradH = -1f
        private var gradKey = 0L

        fun applyConfig(c: VisualizerConfig) {
            cfg = c
            invalidate()
        }

        fun setTarget(bands: FloatArray) {
            target = bands
            postInvalidateOnAnimation()
        }

        private fun colorFor(i: Int, n: Int, theme: com.scripting404.pulseeyemusic.model.ThemePreset): Int? {
            if (!(theme.isRainbow || cfg.rhythmRandomColor)) return null
            val hueShift = if (cfg.rhythmRandomColor)
                (PlayerStateHolder.state.value.bassEnergy * 240f + System.currentTimeMillis() / 30L) % 360f
            else 0f
            return Color.HSVToColor(floatArrayOf(((i.toFloat() / n) * 360f + hueShift) % 360f, 0.92f, 1f))
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            smoother.update(target, attack = 0.55f, release = 0.16f)
            val bands = smoother.values
            val n = bands.size
            val theme = AppPrefs.theme.value
            val primary = theme.primaryHex.toInt()
            val secondary = theme.secondaryHex.toInt()

            if (cfg.showBackgroundGlow) {
                bgPaint.color = Color.argb(72, 9, 12, 22)
                canvas.drawRoundRect(0f, 0f, w, h, 22f, 22f, bgPaint)
            }
            if (!cfg.locked) {
                val hy1 = h * 0.28f
                val hy2 = h * 0.72f
                canvas.drawRoundRect(8f, hy1, 16f, hy2, 4f, 4f, handlePaint)
                canvas.drawRoundRect(w - 16f, hy1, w - 8f, hy2, 4f, 4f, handlePaint)
            }
            if (n == 0) return

            canvas.save()
            if (edgeSnap == EdgeSnap.TOP) canvas.rotate(180f, w / 2f, h / 2f)

            val padX = 28f
            val usableW = (w - padX * 2).coerceAtLeast(10f)
            if (peaks.size != n) peaks = FloatArray(n)
            val step = usableW / n
            val barW = (step * 0.66f).coerceAtLeast(2.5f)

            val key = primary.toLong() * 31 + secondary
            if (gradient == null || gradH != h || gradKey != key) {
                gradient = LinearGradient(0f, h, 0f, 0f, intArrayOf(primary, secondary), null, Shader.TileMode.CLAMP)
                gradH = h
                gradKey = key
            }
            barPaint.shader = gradient
            linePaint.shader = gradient

            val scale = cfg.heightScale
            when (cfg.style) {
                VisualizerStyle.BARS, VisualizerStyle.NEON_PEAKS -> {
                    for (i in 0 until n) {
                        val v = (bands[i] * scale).coerceIn(0.03f, 1f)
                        if (v > peaks[i]) peaks[i] = v else peaks[i] = (peaks[i] - 0.012f).coerceAtLeast(v)
                        colorFor(i, n, theme)?.let { barPaint.shader = null; barPaint.color = it }
                        val bh = v * (h * 0.90f)
                        val x = padX + i * step + (step - barW) / 2f
                        rect.set(x, h - 4f - bh, x + barW, h - 4f)
                        canvas.drawRoundRect(rect, barW / 2f, barW / 2f, barPaint)
                        if (cfg.style == VisualizerStyle.NEON_PEAKS) {
                            val py = h - 4f - peaks[i] * (h * 0.90f) - 6f
                            canvas.drawRoundRect(x, py - 4f, x + barW, py, 2f, 2f, handlePaint)
                        }
                    }
                }
                VisualizerStyle.MIRROR -> {
                    val cy = h / 2f
                    for (i in 0 until n) {
                        val v = (bands[i] * scale).coerceIn(0.03f, 1f)
                        val half = v * (h * 0.46f)
                        val x = padX + i * step + (step - barW) / 2f
                        colorFor(i, n, theme)?.let { barPaint.shader = null; barPaint.color = it }
                        rect.set(x, cy - half, x + barW, cy + half)
                        canvas.drawRoundRect(rect, barW / 2f, barW / 2f, barPaint)
                    }
                }
                VisualizerStyle.WAVE -> {
                    path.reset()
                    for (i in 0 until n) {
                        val x = padX + i * step + step / 2f
                        val y = h - 8f - (bands[i] * scale).coerceIn(0.02f, 1f) * (h * 0.84f)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    canvas.drawPath(path, linePaint)
                }
                VisualizerStyle.DOTS -> {
                    for (i in 0 until n) {
                        val v = (bands[i] * scale).coerceIn(0.03f, 1f)
                        val x = padX + i * step + step / 2f
                        val y = h - 10f - v * (h * 0.84f)
                        colorFor(i, n, theme)?.let { barPaint.shader = null; barPaint.color = it }
                        canvas.drawCircle(x, y, (barW * 0.58f).coerceAtLeast(3.5f), barPaint)
                    }
                }
            }
            canvas.restore()

            // Lanjut menganimasikan sampai bar tenang (mulus ±60 fps tanpa loop terpisah)
            if (smoother.moving) postInvalidateOnAnimation()
        }
    }

    companion object {
        const val ACTION_FLIP_EDGE = "com.scripting404.pulseeyemusic.FREQ_FLIP"
        const val ACTION_STOP = "com.scripting404.pulseeyemusic.FREQ_STOP"
        private const val NOTIF_ID = 1002

        fun start(context: Context) {
            val i = Intent(context, FrequencyOverlayService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
                else context.startService(i)
            } catch (_: Exception) {}
        }

        fun flipEdge(context: Context) {
            val i = Intent(context, FrequencyOverlayService::class.java).apply { action = ACTION_FLIP_EDGE }
            try { context.startService(i) } catch (_: Exception) {}
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FrequencyOverlayService::class.java))
        }
    }
}
