package com.scripting404.pulseeyemusic.overlay

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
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
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.scripting404.pulseeyemusic.PulseEyeApp
import com.scripting404.pulseeyemusic.R
import com.scripting404.pulseeyemusic.audio.MusicService
import com.scripting404.pulseeyemusic.audio.PlayerStateHolder
import com.scripting404.pulseeyemusic.data.AppPrefs
import com.scripting404.pulseeyemusic.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Floating Circular Multi-Function Eye Button:
 * - Outer circular border renders live radial music frequency bars.
 * - Center animated eye blinks, glances, looks around naturally using
 *   procedural random timers & spring-damped saccades (no static animation loops!).
 * - Tap opens a quick multi-function menu (toggle/flip frequency bar, play/pause,
 *   next/prev, toggle virtualizer keyboard/mouse, open app, hide).
 */
class FloatingEyeOverlayService : Service() {

    private lateinit var wm: WindowManager
    private var eyeView: EyeButtonView? = null
    private var menuView: View? = null
    private lateinit var eyeParams: WindowManager.LayoutParams
    private var menuParams: WindowManager.LayoutParams? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startForeground(
            NOTIF_ID,
            NotificationCompat.Builder(this, PulseEyeApp.CHANNEL_OVERLAY)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(getString(R.string.eye_overlay))
                .setContentText("Tap for quick music & overlay controls")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        )
        attachEyeButton()
        AppPrefs.setEyeOverlayActive(true)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachEyeButton() {
        val dm = resources.displayMetrics
        val sizePx = (78 * dm.density).toInt()
        val saved = AppPrefs.eyePos.value

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        eyeParams = WindowManager.LayoutParams(
            sizePx, sizePx, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = saved.first.coerceIn(0, (dm.widthPixels - sizePx).coerceAtLeast(0))
            y = saved.second.coerceIn(0, (dm.heightPixels - sizePx).coerceAtLeast(0))
        }

        val view = EyeButtonView(this)
        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = eyeParams.x
                    initY = eyeParams.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    eyeParams.x = (initX + dx).coerceIn(0, dm.widthPixels - sizePx)
                    eyeParams.y = (initY + dy).coerceIn(0, dm.heightPixels - sizePx)
                    wm.updateViewLayout(view, eyeParams)
                    if (moved && menuView != null) dismissMenu()
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        toggleMenu()
                    } else {
                        AppPrefs.saveEyePos(eyeParams.x, eyeParams.y)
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
                view.bands = st.bands
                view.bassEnergy = st.bassEnergy
            }
        }
    }

    private fun toggleMenu() {
        if (menuView != null) {
            dismissMenu()
            return
        }
        val dm = resources.displayMetrics
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 20, 24, 20)
            setBackgroundColor(Color.argb(232, 12, 16, 30))
        }

        fun addBtn(label: String, action: () -> Unit) {
            val tv = TextView(this).apply {
                text = label
                textSize = 13.5f
                setTextColor(Color.WHITE)
                setPadding(20, 16, 20, 16)
                setOnClickListener {
                    action()
                    dismissMenu()
                }
            }
            container.addView(tv)
        }

        addBtn("⏯  Play / Pause") { MusicService.send(this, MusicService.ACTION_TOGGLE) }
        addBtn("⏭  Next Track") { MusicService.send(this, MusicService.ACTION_NEXT) }
        addBtn("⏮  Previous Track") { MusicService.send(this, MusicService.ACTION_PREV) }
        addBtn(if (AppPrefs.freqOverlayActive.value) "📊  Hide Frequency Bar" else "📊  Show Frequency Bar") {
            if (AppPrefs.freqOverlayActive.value) FrequencyOverlayService.stop(this)
            else FrequencyOverlayService.start(this)
        }
        addBtn("↕  Snap Bar Top / Bottom") {
            if (AppPrefs.freqOverlayActive.value) FrequencyOverlayService.flipEdge(this)
            else {
                val cfg = AppPrefs.visualizer.value
                val next = if (cfg.edgeSnap == com.scripting404.pulseeyemusic.model.EdgeSnap.TOP)
                    com.scripting404.pulseeyemusic.model.EdgeSnap.BOTTOM else com.scripting404.pulseeyemusic.model.EdgeSnap.TOP
                AppPrefs.updateVisualizer(cfg.copy(edgeSnap = next))
                FrequencyOverlayService.start(this)
            }
        }
        addBtn(if (AppPrefs.virtOverlayActive.value) "⌨  Hide Virtualizer" else "⌨  Show Virtualizer") {
            if (AppPrefs.virtOverlayActive.value) VirtualizerOverlayService.stop(this)
            else VirtualizerOverlayService.start(this)
        }
        addBtn("🚀  Open Full App") {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        addBtn(if (AppPrefs.visualizer.value.eyeCenterMode == com.scripting404.pulseeyemusic.model.EyeCenterMode.EYE) "💻  Mode Kode Frekuensi" else "👁  Mode Mata Natural") {
            val c = AppPrefs.visualizer.value
            val next = if (c.eyeCenterMode == com.scripting404.pulseeyemusic.model.EyeCenterMode.EYE)
                com.scripting404.pulseeyemusic.model.EyeCenterMode.REACTIVE_CODE
            else com.scripting404.pulseeyemusic.model.EyeCenterMode.EYE
            AppPrefs.updateVisualizer(c.copy(eyeCenterMode = next))
        }
        addBtn(if (AppPrefs.visualizer.value.locked) "🔓  Buka Kunci Frekuensi" else "🔒  Kunci Bar (Tembus Sentuh)") {
            val c = AppPrefs.visualizer.value
            AppPrefs.updateVisualizer(c.copy(locked = !c.locked))
        }
        addBtn(if (AppPrefs.virtualizer.value.locked) "🔓  Buka Kunci Keyboard" else "🔒  Kunci Keyboard (Tembus Sentuh)") {
            val v = AppPrefs.virtualizer.value
            AppPrefs.updateVirtualizer(v.copy(locked = !v.locked))
        }
        addBtn(if (AppPrefs.visualizer.value.rhythmRandomColor) "🎨  Warna Ritme: ON" else "🎨  Warna Ritme Acak: OFF") {
            val c = AppPrefs.visualizer.value
            AppPrefs.updateVisualizer(c.copy(rhythmRandomColor = !c.rhythmRandomColor))
        }
        addBtn("✖  Tutup Tombol Mengambang") { stopSelf() }

        val mp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (eyeParams.x + 20).coerceIn(16, (dm.widthPixels - 520).coerceAtLeast(16))
            y = (eyeParams.y + 180).coerceIn(40, (dm.heightPixels - 700).coerceAtLeast(40))
        }

        menuView = container
        menuParams = mp
        wm.addView(container, mp)
    }

    private fun dismissMenu() {
        menuView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        menuView = null
    }

    override fun onDestroy() {
        dismissMenu()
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

    /**
     * Procedural natural eye animation + outer circular music frequency ring.
     */
    private class EyeButtonView(context: Context) : View(context) {
        var bands: FloatArray = FloatArray(36)
        var bassEnergy: Float = 0f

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
        private val irisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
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

        // Procedural random state
        private var targetGazeX = 0f
        private var targetGazeY = 0f
        private var gazeX = 0f
        private var gazeY = 0f
        private var blinkOpenness = 1f // 1 = open, 0 = shut
        private var blinkPhase = 0 // 0=idle, 1=closing, 2=opening
        private var doubleBlinkPending = false
        private var nextBlinkAt = System.currentTimeMillis() + Random.nextLong(2200L, 5200L)
        private var nextGazeAt = System.currentTimeMillis() + Random.nextLong(900L, 2800L)
        private var running = true

        private val ticker = object : Runnable {
            override fun run() {
                if (!running) return
                val now = System.currentTimeMillis()

                // Procedural random saccades / glancing
                if (now >= nextGazeAt) {
                    val roll = Random.nextFloat()
                    if (roll < 0.28f) {
                        // Look back to center naturally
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

                // Procedural random blinking (with occasional natural double blink)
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

        init {
            uiHandler.post(ticker)
        }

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

            // Outer circular frequency ring
            val count = 32
            for (i in 0 until count) {
                val angle = (i.toFloat() / count) * (Math.PI * 2.0) - Math.PI / 2.0
                val bIdx = (i * bands.size) / count
                val amp = if (bIdx in bands.indices) bands[bIdx] else 0.08f
                val len = (maxR - innerR) * (0.20f + amp.coerceIn(0f, 1f) * 0.80f)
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

            // Inner circle backing
            canvas.drawCircle(cx, cy, innerR * 0.95f, bgPaint)
            ringPaint.color = primary
            canvas.drawCircle(cx, cy, innerR * 0.95f, ringPaint)

            if (AppPrefs.visualizer.value.eyeCenterMode == com.scripting404.pulseeyemusic.model.EyeCenterMode.REACTIVE_CODE) {
                val snap = PlayerStateHolder.state.value
                val hz = snap.peakFreqHz
                val bassPct = (snap.bassEnergy * 100).toInt().coerceIn(0, 999)
                val codeTokens = arrayOf(
                    "0x" + hz.toString(16).uppercase(),
                    "${hz}Hz",
                    "BASS:$bassPct",
                    "FFT:${bands.size}",
                    if (snap.isPlaying) "PLAY" else "IDLE"
                )
                val activeToken = codeTokens[((System.currentTimeMillis() / 160L) + bassPct).toInt().let { kotlin.math.abs(it) % codeTokens.size }]
                codePaint.color = if (AppPrefs.visualizer.value.rhythmRandomColor) {
                    Color.HSVToColor(floatArrayOf((snap.bassEnergy * 280f + System.currentTimeMillis() / 25L) % 360f, 0.9f, 1f))
                } else primary
                codePaint.textSize = (innerR * 0.34f).coerceIn(12f, 26f)
                val ty = cy - (codePaint.descent() + codePaint.ascent()) / 2f
                canvas.drawText(activeToken, cx, ty, codePaint)
                codePaint.textSize = (innerR * 0.22f).coerceIn(9f, 16f)
                codePaint.color = secondary
                canvas.drawText("dB:${bassPct / 2}", cx, ty + innerR * 0.32f, codePaint)
                return
            }

            // Animated Eye Almond Path scaled by blinkOpenness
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

            // Clip iris & pupil inside eye almond contour
            canvas.save()
            canvas.clipPath(eyePath)

            val irisR = innerR * 0.31f
            val maxShiftX = eyeHalfW * 0.34f
            val maxShiftY = innerR * 0.16f
            val ix = cx + gazeX * maxShiftX
            val iy = cy + gazeY * maxShiftY

            irisPaint.color = primary
            canvas.drawCircle(ix, iy, irisR, irisPaint)

            // Bass-reactive pupil dilation
            val pupilR = irisR * (0.44f + bassEnergy.coerceIn(0f, 1f) * 0.18f)
            canvas.drawCircle(ix, iy, pupilR, pupilPaint)

            // Catchlight dots
            canvas.drawCircle(ix - irisR * 0.32f, iy - irisR * 0.28f, irisR * 0.21f, catchPaint)
            canvas.drawCircle(ix + irisR * 0.26f, iy + irisR * 0.22f, irisR * 0.10f, catchPaint)

            canvas.restore()

            // Eyelid stroke
            ringPaint.color = secondary
            canvas.drawPath(eyePath, ringPaint)
        }
    }

    companion object {
        private const val NOTIF_ID = 1003

        fun start(context: Context) {
            val i = Intent(context, FloatingEyeOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
            else context.startService(i)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingEyeOverlayService::class.java))
        }
    }
}
