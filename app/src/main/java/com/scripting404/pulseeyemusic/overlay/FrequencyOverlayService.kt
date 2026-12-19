package com.scripting404.pulseeyemusic.overlay

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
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
import com.scripting404.pulseeyemusic.PulseEyeApp
import com.scripting404.pulseeyemusic.R
import com.scripting404.pulseeyemusic.audio.PlayerStateHolder
import com.scripting404.pulseeyemusic.data.AppPrefs
import com.scripting404.pulseeyemusic.model.EdgeSnap
import com.scripting404.pulseeyemusic.model.VisualizerStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Floating Music Frequency Bar Overlay:
 * - Snaps STRICTLY to TOP or BOTTOM edge only (never left/right).
 * - Auto-rotates 180 degrees when snapped to the TOP edge.
 * - Left & right edge drag handles resize the bar length live.
 * - Saves edge, offset, and width persistently.
 */
class FrequencyOverlayService : Service() {

    private lateinit var wm: WindowManager
    private var barView: FrequencyBarView? = null
    private lateinit var params: WindowManager.LayoutParams
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startForeground(
            NOTIF_ID,
            NotificationCompat.Builder(this, PulseEyeApp.CHANNEL_OVERLAY)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(getString(R.string.freq_overlay))
                .setContentText("Snap Top/Bottom • Drag handles to resize")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        )
        attachOverlay()
        AppPrefs.setFreqOverlayActive(true)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlay() {
        val dm = resources.displayMetrics
        val cfg = AppPrefs.visualizer.value
        val heightPx = (cfg.heightDp * dm.density).toInt().coerceIn(80, 360)
        val widthPx = cfg.widthPx.coerceIn(220, dm.widthPixels)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            type,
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
        view.edgeSnap = cfg.edgeSnap

        var startRawX = 0f
        var startRawY = 0f
        var startWidth = widthPx
        var startOffsetX = cfg.offsetX
        var mode = 0 // 0=move, 1=resize left, 2=resize right

        view.setOnTouchListener { _, event ->
            val currentCfg = AppPrefs.visualizer.value
            if (currentCfg.locked) return@setOnTouchListener false

            val handleZone = (30 * dm.density)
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
                        1 -> {
                            val newW = (startWidth - dx * 2).coerceIn(220, dm.widthPixels)
                            params.width = newW
                            wm.updateViewLayout(view, params)
                        }
                        2 -> {
                            val newW = (startWidth + dx * 2).coerceIn(220, dm.widthPixels)
                            params.width = newW
                            wm.updateViewLayout(view, params)
                        }
                        else -> {
                            params.x = (startOffsetX + dx).coerceIn(-dm.widthPixels / 2, dm.widthPixels / 2)
                            // Live preview flip when crossing screen midline
                            val midY = dm.heightPixels / 2
                            val newEdge = if (event.rawY < midY) EdgeSnap.TOP else EdgeSnap.BOTTOM
                            if (view.edgeSnap != newEdge) {
                                view.edgeSnap = newEdge
                                params.gravity = (if (newEdge == EdgeSnap.TOP) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
                            }
                            params.y = if (newEdge == EdgeSnap.TOP) dy.coerceIn(0, midY) else (-dy).coerceIn(0, midY)
                            wm.updateViewLayout(view, params)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    // Always snap strictly to TOP or BOTTOM edge ONLY (never left/right)
                    val targetEdge = if (event.rawY < dm.heightPixels / 2f) EdgeSnap.TOP else EdgeSnap.BOTTOM
                    view.edgeSnap = targetEdge
                    params.gravity = (if (targetEdge == EdgeSnap.TOP) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
                    params.y = 0
                    wm.updateViewLayout(view, params)

                    AppPrefs.updateVisualizer(
                        currentCfg.copy(
                            edgeSnap = targetEdge,
                            offsetX = params.x,
                            widthPx = params.width
                        )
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
                view.bands = st.bands
                view.invalidate()
            }
        }
        scope.launch {
            AppPrefs.visualizer.collectLatest { c ->
                val targetH = (c.heightDp * dm.density).toInt().coerceIn(80, 360)
                val targetW = c.widthPx.coerceIn(220, dm.widthPixels)
                view.edgeSnap = c.edgeSnap
                view.style = c.style
                view.showGlow = c.showBackgroundGlow
                view.locked = c.locked
                params.gravity = (if (c.edgeSnap == EdgeSnap.TOP) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
                params.width = targetW
                params.height = targetH
                params.flags = if (c.locked) {
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                } else {
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                }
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
                Toast.makeText(
                    this,
                    if (next == EdgeSnap.TOP) "Snapped Top (180° Auto-Rotate)" else "Snapped Bottom",
                    Toast.LENGTH_SHORT
                ).show()
            }
            ACTION_STOP -> stopSelf()
        }
        return START_STICKY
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
        var bands: FloatArray = FloatArray(36)
        var edgeSnap: EdgeSnap = EdgeSnap.BOTTOM
        var style: VisualizerStyle = VisualizerStyle.BARS
        var showGlow: Boolean = true
        var locked: Boolean = false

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
        private var peaks = FloatArray(36)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val theme = AppPrefs.theme.value
            val primary = theme.primaryHex.toInt()
            val secondary = theme.secondaryHex.toInt()

            if (showGlow) {
                bgPaint.color = Color.argb(72, 9, 12, 22)
                canvas.drawRoundRect(0f, 0f, w, h, 22f, 22f, bgPaint)
            }

            // Draw resize drag handles when unlocked
            if (!locked) {
                val hy1 = h * 0.28f
                val hy2 = h * 0.72f
                canvas.drawRoundRect(8f, hy1, 16f, hy2, 4f, 4f, handlePaint)
                canvas.drawRoundRect(w - 16f, hy1, w - 8f, hy2, 4f, 4f, handlePaint)
            }

            // Auto-rotate 180 degrees when snapped to the TOP edge!
            canvas.save()
            if (edgeSnap == EdgeSnap.TOP) {
                canvas.rotate(180f, w / 2f, h / 2f)
            }

            val padX = 28f
            val usableW = (w - padX * 2).coerceAtLeast(10f)
            val n = bands.size.coerceAtLeast(1)
            if (peaks.size != n) peaks = FloatArray(n)
            val step = usableW / n
            val barW = (step * 0.66f).coerceAtLeast(2.5f)

            barPaint.shader = LinearGradient(
                0f, h, 0f, 0f,
                intArrayOf(primary, secondary),
                null,
                Shader.TileMode.CLAMP
            )
            linePaint.shader = barPaint.shader

            when (style) {
                VisualizerStyle.BARS, VisualizerStyle.NEON_PEAKS -> {
                    for (i in 0 until n) {
                        val v = if (AppPrefs.visualizer.value.allowUnlimitedHeight) bands[i].coerceAtLeast(0.04f) else bands[i].coerceIn(0.04f, 1f)
                        if (v > peaks[i]) peaks[i] = v else peaks[i] = (peaks[i] - 0.018f).coerceAtLeast(v)
                        if (theme.isRainbow || AppPrefs.visualizer.value.rhythmRandomColor) {
                            barPaint.shader = null
                            val hueShift = if (AppPrefs.visualizer.value.rhythmRandomColor) (PlayerStateHolder.state.value.bassEnergy * 240f + System.currentTimeMillis() / 30L) % 360f else 0f
                            barPaint.color = Color.HSVToColor(floatArrayOf(((i.toFloat() / n) * 360f + hueShift) % 360f, 0.92f, 1f))
                        }
                        val bh = v * (h * 0.84f)
                        val x = padX + i * step + (step - barW) / 2f
                        rect.set(x, h - bh, x + barW, h - 4f)
                        canvas.drawRoundRect(rect, barW / 2f, barW / 2f, barPaint)

                        if (style == VisualizerStyle.NEON_PEAKS) {
                            val py = h - peaks[i] * (h * 0.84f) - 6f
                            canvas.drawRoundRect(x, py - 4f, x + barW, py, 2f, 2f, handlePaint)
                        }
                    }
                }
                VisualizerStyle.MIRROR -> {
                    val cy = h / 2f
                    for (i in 0 until n) {
                        val v = if (AppPrefs.visualizer.value.allowUnlimitedHeight) bands[i].coerceAtLeast(0.04f) else bands[i].coerceIn(0.04f, 1f)
                        val half = v * (h * 0.42f)
                        val x = padX + i * step + (step - barW) / 2f
                        if (theme.isRainbow || AppPrefs.visualizer.value.rhythmRandomColor) {
                            barPaint.shader = null
                            val hueShift = if (AppPrefs.visualizer.value.rhythmRandomColor) (PlayerStateHolder.state.value.bassEnergy * 240f + System.currentTimeMillis() / 30L) % 360f else 0f
                            barPaint.color = Color.HSVToColor(floatArrayOf(((i.toFloat() / n) * 360f + hueShift) % 360f, 0.92f, 1f))
                        }
                        rect.set(x, cy - half, x + barW, cy + half)
                        canvas.drawRoundRect(rect, barW / 2f, barW / 2f, barPaint)
                    }
                }
                VisualizerStyle.WAVE -> {
                    path.reset()
                    for (i in 0 until n) {
                        val x = padX + i * step + step / 2f
                        val y = h - 8f - bands[i].coerceIn(0.02f, 1f) * (h * 0.80f)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    canvas.drawPath(path, linePaint)
                }
                VisualizerStyle.DOTS -> {
                    for (i in 0 until n) {
                        val v = if (AppPrefs.visualizer.value.allowUnlimitedHeight) bands[i].coerceAtLeast(0.04f) else bands[i].coerceIn(0.04f, 1f)
                        val x = padX + i * step + step / 2f
                        val y = h - 10f - v * (h * 0.80f)
                        if (theme.isRainbow || AppPrefs.visualizer.value.rhythmRandomColor) {
                            barPaint.shader = null
                            val hueShift = if (AppPrefs.visualizer.value.rhythmRandomColor) (PlayerStateHolder.state.value.bassEnergy * 240f + System.currentTimeMillis() / 30L) % 360f else 0f
                            barPaint.color = Color.HSVToColor(floatArrayOf(((i.toFloat() / n) * 360f + hueShift) % 360f, 0.92f, 1f))
                        }
                        canvas.drawCircle(x, y, (barW * 0.58f).coerceAtLeast(3.5f), barPaint)
                    }
                }
            }

            canvas.restore()
        }
    }

    companion object {
        const val ACTION_FLIP_EDGE = "com.scripting404.pulseeyemusic.FREQ_FLIP"
        const val ACTION_STOP = "com.scripting404.pulseeyemusic.FREQ_STOP"
        private const val NOTIF_ID = 1002

        fun start(context: Context) {
            val i = Intent(context, FrequencyOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
            else context.startService(i)
        }

        fun flipEdge(context: Context) {
            val i = Intent(context, FrequencyOverlayService::class.java).apply { action = ACTION_FLIP_EDGE }
            context.startService(i)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FrequencyOverlayService::class.java))
        }
    }
}
