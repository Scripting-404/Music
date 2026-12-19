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
import android.graphics.RectF
import android.os.Build
import android.os.IBinder
import android.content.pm.ServiceInfo
import android.view.InputDevice
import androidx.core.app.ServiceCompat
import android.widget.Toast
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.scripting404.pulseeyemusic.PulseEyeApp
import com.scripting404.pulseeyemusic.R
import com.scripting404.pulseeyemusic.data.AppPrefs
import com.scripting404.pulseeyemusic.model.CustomKeySpec
import com.scripting404.pulseeyemusic.model.VirtualizerMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.abs

/**
 * NohBoard-style Virtualizer Keyboard & Mouse Overlay:
 * - Slanted/italic parallelogram rounded keycaps matching NohBoard Gaming & Standard styles.
 * - Clean top-down outlined mouse body (Left Click, Right Click, Scroll Wheel)
 *   with NO left side buttons.
 * - Independently draggable, separable, resizable, with tap/click highlight feedback.
 */
class VirtualizerOverlayService : Service() {

    private lateinit var wm: WindowManager
    private var kbView: KeyboardOverlayView? = null
    private var mouseView: MouseOverlayView? = null
    private lateinit var kbParams: WindowManager.LayoutParams
    private lateinit var mouseParams: WindowManager.LayoutParams
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val notif = NotificationCompat.Builder(this, PulseEyeApp.CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_stat_pulse)
            .setContentTitle(getString(R.string.virt_overlay))
            .setContentText("Overlay keyboard & mouse aktif")
            .setPriority(NotificationCompat.PRIORITY_LOW)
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
            setupOverlays()
            AppPrefs.setVirtOverlayActive(true)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupOverlays() {
        val dm = resources.displayMetrics
        val type = ScreenUtil.overlayType()
        // Tidak ada tombol yang menyala saat overlay baru muncul
        HardwareInputBus.clear()
        HardwareInputBus.startDeviceWatch(this)

        val cfg = AppPrefs.virtualizer.value

        kbParams = WindowManager.LayoutParams(
            (cfg.kbWidthDp * dm.density).toInt(),
            (cfg.kbHeightDp * dm.density).toInt(),
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = cfg.kbX
            y = cfg.kbY
        }

        val mW = (cfg.mouseSizeDp * dm.density).toInt()
        val mH = (cfg.mouseSizeDp * 1.38f * dm.density).toInt()
        mouseParams = WindowManager.LayoutParams(
            mW, mH, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = cfg.mouseX
            y = cfg.mouseY
        }

        val kv = KeyboardOverlayView(this)
        val mv = MouseOverlayView(this)
        kbView = kv
        mouseView = mv

        // Keyboard drag & key press highlight
        var kx = 0; var ky = 0; var tx = 0f; var ty = 0f; var draggingKb = false
        kv.setOnTouchListener { _, e ->
            val current = AppPrefs.virtualizer.value
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    kx = kbParams.x; ky = kbParams.y; tx = e.rawX; ty = e.rawY
                    draggingKb = false
                    kv.pressedKeyId = kv.hitTestKey(e.x, e.y)
                    kv.invalidate()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!current.locked) {
                        val dx = (e.rawX - tx).toInt()
                        val dy = (e.rawY - ty).toInt()
                        if (abs(dx) > 10 || abs(dy) > 10) draggingKb = true
                        if (draggingKb) {
                            kbParams.x = (kx + dx).coerceIn(0, (dm.widthPixels - kbParams.width).coerceAtLeast(0))
                            kbParams.y = (ky + dy).coerceIn(0, (dm.heightPixels - kbParams.height).coerceAtLeast(0))
                            wm.updateViewLayout(kv, kbParams)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    kv.pressedKeyId = null
                    kv.invalidate()
                    if (draggingKb) {
                        AppPrefs.updateVirtualizer(current.copy(kbX = kbParams.x, kbY = kbParams.y))
                    }
                    true
                }
                else -> false
            }
        }

        // Mouse drag & independent LMB / RMB / Wheel highlight
        var mx = 0; var my = 0; var mtx = 0f; var mty = 0f; var draggingMouse = false
        mv.setOnTouchListener { _, e ->
            val current = AppPrefs.virtualizer.value
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    mx = mouseParams.x; my = mouseParams.y; mtx = e.rawX; mty = e.rawY
                    draggingMouse = false
                    mv.activeZone = mv.hitZone(e.x, e.y)
                    mv.invalidate()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!current.locked) {
                        val dx = (e.rawX - mtx).toInt()
                        val dy = (e.rawY - mty).toInt()
                        if (abs(dx) > 10 || abs(dy) > 10) draggingMouse = true
                        if (draggingMouse) {
                            mouseParams.x = (mx + dx).coerceIn(0, (dm.widthPixels - mouseParams.width).coerceAtLeast(0))
                            mouseParams.y = (my + dy).coerceIn(0, (dm.heightPixels - mouseParams.height).coerceAtLeast(0))
                            wm.updateViewLayout(mv, mouseParams)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mv.activeZone = 0
                    mv.invalidate()
                    if (draggingMouse && !current.locked) {
                        AppPrefs.updateVirtualizer(current.copy(mouseX = mouseParams.x, mouseY = mouseParams.y))
                    }
                    true
                }
                else -> false
            }
        }

        wm.addView(kv, kbParams)
        wm.addView(mv, mouseParams)

        scope.launch {
            HardwareInputBus.pressedKeys.collectLatest { pressed ->
                kv.hardwarePressedKeys = pressed
                kv.invalidate()
            }
        }
        scope.launch {
            HardwareInputBus.mouseZone.collectLatest { z ->
                mv.hwZone = z
                mv.invalidate()
            }
        }
        scope.launch {
            HardwareInputBus.mousePresent.collectLatest { p ->
                mv.hwPresent = p
                mv.invalidate()
            }
        }
        scope.launch {
            AppPrefs.virtualizer.collectLatest { c ->
                updateMouseWatcher(c.mode != VirtualizerMode.KEYBOARD_ONLY)
                kv.alpha = c.opacity
                mv.alpha = c.opacity
                kv.visibility = if (c.mode == VirtualizerMode.MOUSE_ONLY) View.GONE else View.VISIBLE
                mv.visibility = if (c.mode == VirtualizerMode.KEYBOARD_ONLY) View.GONE else View.VISIBLE

                kv.keys = AppPrefs.parseKeysFromJson(c.customCodeJson, c.selectedKeyIds)
                kv.slant = try {
                    JSONObject(c.customCodeJson).optDouble("slant", c.slant.toDouble()).toFloat()
                } catch (_: Exception) { c.slant }

                val s = c.scale.coerceIn(0.45f, 3.0f)
                kbParams.width = (c.kbWidthDp * s * dm.density).toInt()
                kbParams.height = (c.kbHeightDp * s * dm.density).toInt()
                kbParams.x = c.kbX
                kbParams.y = c.kbY
                kbParams.flags = if (c.locked) {
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                } else {
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                }

                val newMW = (c.mouseSizeDp * s * dm.density).toInt()
                val newMH = (c.mouseSizeDp * 1.38f * s * dm.density).toInt()
                mouseParams.width = newMW
                mouseParams.height = newMH
                mouseParams.x = c.mouseX
                mouseParams.y = c.mouseY
                mouseParams.flags = kbParams.flags

                try { wm.updateViewLayout(kv, kbParams) } catch (_: Exception) {}
                try { wm.updateViewLayout(mv, mouseParams) } catch (_: Exception) {}
                kv.invalidate()
                mv.invalidate()
            }
        }
    }

    private var watchView: View? = null

    /**
     * Jendela 1x1 pemantau klik di luar jendela sendiri. Android tidak mengizinkan aplikasi biasa
     * membaca tombol mouse global, jadi ini "usaha terbaik": klik mouse terdeteksi sebagai kedipan
     * LMB/RMB. Scroll wheel tidak bisa dibaca di luar aplikasi ini.
     */
    private fun updateMouseWatcher(enabled: Boolean) {
        if (enabled && watchView == null) {
            try {
                val v = OutsideWatchView(this)
                val lp = WindowManager.LayoutParams(
                    1, 1, ScreenUtil.overlayType(),
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                    PixelFormat.TRANSLUCENT
                ).apply { gravity = Gravity.TOP or Gravity.START; x = 0; y = 0 }
                wm.addView(v, lp)
                watchView = v
            } catch (_: Exception) {}
        } else if (!enabled && watchView != null) {
            try { wm.removeView(watchView) } catch (_: Exception) {}
            watchView = null
        }
    }

    private class OutsideWatchView(context: Context) : View(context) {
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                val isMouse = event.isFromSource(InputDevice.SOURCE_MOUSE) ||
                    (event.pointerCount > 0 && event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE)
                if (isMouse) {
                    val bs = event.buttonState
                    val zone = when {
                        bs and MotionEvent.BUTTON_SECONDARY != 0 -> 2
                        bs and MotionEvent.BUTTON_TERTIARY != 0 -> 3
                        else -> 1
                    }
                    HardwareInputBus.flashMouse(zone)
                }
            }
            return false
        }
    }

    override fun onDestroy() {
        updateMouseWatcher(false)
        HardwareInputBus.stopDeviceWatch(this)
        HardwareInputBus.clear()
        AppPrefs.setVirtOverlayActive(false)
        scope.cancel()
        kbView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        mouseView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        kbView = null
        mouseView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Slanted parallelogram rounded keycaps matching NohBoard visual style.
     */
    private class KeyboardOverlayView(context: Context) : View(context) {
        var keys: List<CustomKeySpec> = emptyList()
        var slant: Float = 0.22f
        var pressedKeyId: String? = null
        var hardwarePressedKeys: Set<String> = emptySet()

        private val rectMap = mutableMapOf<String, RectF>()
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            strokeJoin = Paint.Join.ROUND
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        private val keyPath = Path()

        fun hitTestKey(x: Float, y: Float): String? {
            return rectMap.entries.firstOrNull { it.value.contains(x, y) }?.key
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            rectMap.clear()
            if (keys.isEmpty()) return

            val maxX = keys.maxOf { it.x + it.w }.coerceAtLeast(1f)
            val maxY = keys.maxOf { it.y + it.h }.coerceAtLeast(1f)
            val slantMargin = (height * slant * 0.26f).coerceAtLeast(10f)
            val padY = 8f
            val unitW = (width - slantMargin * 2f) / maxX
            val unitH = (height - padY * 2f) / maxY
            val cfg = AppPrefs.virtualizer.value

            textPaint.textSize = (minOf(unitW, unitH) * 0.42f).coerceIn(11f, 34f)
            textPaint.textSkewX = -slant * 0.85f

            for (k in keys) {
                val left = slantMargin + k.x * unitW + 2.5f
                val top = padY + k.y * unitH + 2.5f
                val right = slantMargin + (k.x + k.w) * unitW - 2.5f
                val bottom = padY + (k.y + k.h) * unitH - 2.5f
                val r = RectF(left, top, right, bottom)
                rectMap[k.id] = r

                val skewPx = r.height() * slant
                keyPath.reset()
                keyPath.moveTo(r.left + skewPx * 0.55f, r.top)
                keyPath.lineTo(r.right + skewPx * 0.55f, r.top)
                keyPath.lineTo(r.right - skewPx * 0.45f, r.bottom)
                keyPath.lineTo(r.left - skewPx * 0.45f, r.bottom)
                keyPath.close()

                val isActive = pressedKeyId == k.id || hardwarePressedKeys.contains(k.id)
                fillPaint.color = when {
                    isActive -> if (k.selected) cfg.clickColorHex.toInt() else k.activeColorHex.toInt()
                    k.selected -> cfg.idleColorHex.toInt()
                    else -> k.idleColorHex.toInt()
                }
                strokePaint.color = if (isActive || k.selected) Color.WHITE else k.borderColorHex.toInt()
                strokePaint.strokeWidth = if (isActive) 4.5f else 2.5f

                canvas.drawPath(keyPath, fillPaint)
                canvas.drawPath(keyPath, strokePaint)

                if (k.label.isNotEmpty()) {
                    // Auto-shrink long labels like SHIFT / ENTER / CAPS
                    val baseSize = (minOf(unitW, unitH) * 0.42f).coerceIn(11f, 34f)
                    textPaint.textSize = if (k.label.length >= 4) baseSize * 0.68f else baseSize
                    textPaint.color = if (isActive) Color.BLACK else k.textColorHex.toInt()
                    val textY = r.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
                    canvas.drawText(k.label, r.centerX() + skewPx * 0.05f, textY, textPaint)
                }
            }
        }
    }

    /**
     * Clean top-down NohBoard Mouse Silhouette WITHOUT the 2 left side buttons.
     * Supports Left Click (zone 1), Right Click (zone 2), and Scroll Wheel (zone 3) feedback.
     */
    private class MouseOverlayView(context: Context) : View(context) {
        var activeZone: Int = 0 // sentuhan: 0=none, 1=LMB, 2=RMB, 3=Wheel
        var hwZone: Int = 0     // klik dari mouse fisik
        var hwPresent: Boolean = false

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        private val lmbPath = Path()
        private val rmbPath = Path()
        private val bodyPath = Path()
        private val wheelRect = RectF()

        fun hitZone(x: Float, y: Float): Int {
            if (wheelRect.contains(x, y)) return 3
            if (y < height * 0.44f) {
                return if (x < width / 2f) 1 else 2
            }
            return 0
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val theme = AppPrefs.theme.value
            val zone = if (activeZone != 0) activeZone else hwZone
            val w = width.toFloat()
            val h = height.toFloat()
            val pad = 8f
            val midX = w / 2f
            val gap = w * 0.035f
            val topBtnBottom = h * 0.42f
            val wheelW = w * 0.14f
            val wheelTop = h * 0.14f
            val wheelBottom = h * 0.39f

            wheelRect.set(midX - wheelW / 2f, wheelTop, midX + wheelW / 2f, wheelBottom)

            val idleFill = Color.argb(180, 12, 16, 46)
            val activeFill = theme.primaryHex.toInt()
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = (w * 0.028f).coerceIn(3f, 6.5f)

            // Left Click button (top-left contour)
            lmbPath.reset()
            lmbPath.moveTo(pad + w * 0.06f, h * 0.09f)
            lmbPath.quadTo(pad + w * 0.09f, pad, pad + w * 0.22f, pad)
            lmbPath.lineTo(midX - gap, pad)
            lmbPath.lineTo(midX - gap, topBtnBottom)
            lmbPath.lineTo(pad, topBtnBottom)
            lmbPath.close()

            fillPaint.color = if (zone == 1) activeFill else idleFill
            canvas.drawPath(lmbPath, fillPaint)
            canvas.drawPath(lmbPath, strokePaint)

            // Right Click button (top-right contour)
            rmbPath.reset()
            rmbPath.moveTo(midX + gap, pad)
            rmbPath.lineTo(w - pad - w * 0.22f, pad)
            rmbPath.quadTo(w - pad - w * 0.09f, pad, w - pad - w * 0.06f, h * 0.09f)
            rmbPath.lineTo(w - pad, topBtnBottom)
            rmbPath.lineTo(midX + gap, topBtnBottom)
            rmbPath.close()

            fillPaint.color = if (zone == 2) activeFill else idleFill
            canvas.drawPath(rmbPath, fillPaint)
            canvas.drawPath(rmbPath, strokePaint)

            // Scroll Wheel (center pill)
            fillPaint.color = if (zone == 3) theme.accentHex.toInt() else Color.argb(230, 14, 20, 48)
            canvas.drawRoundRect(wheelRect, wheelW / 2f, wheelW / 2f, fillPaint)
            canvas.drawRoundRect(wheelRect, wheelW / 2f, wheelW / 2f, strokePaint)

            // Clean lower mouse palm body — NO left side buttons!
            val bodyTop = topBtnBottom + gap * 0.9f
            bodyPath.reset()
            bodyPath.moveTo(pad, bodyTop)
            bodyPath.lineTo(w - pad, bodyTop)
            bodyPath.lineTo(w - pad - w * 0.09f, h - pad - h * 0.07f)
            bodyPath.quadTo(w - pad - w * 0.12f, h - pad, w - pad - w * 0.24f, h - pad)
            bodyPath.lineTo(pad + w * 0.24f, h - pad)
            bodyPath.quadTo(pad + w * 0.12f, h - pad, pad + w * 0.09f, h - pad - h * 0.07f)
            bodyPath.close()

            fillPaint.color = idleFill
            canvas.drawPath(bodyPath, fillPaint)
            canvas.drawPath(bodyPath, strokePaint)

            // Titik status: hijau = mouse fisik terdeteksi
            fillPaint.color = if (hwPresent) Color.rgb(0, 255, 163) else Color.argb(110, 255, 255, 255)
            canvas.drawCircle(w / 2f, h - pad - h * 0.12f, (w * 0.035f).coerceAtLeast(4f), fillPaint)
        }
    }

    companion object {
        private const val NOTIF_ID = 1004

        fun start(context: Context) {
            val i = Intent(context, VirtualizerOverlayService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
                else context.startService(i)
            } catch (_: Exception) {}
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, VirtualizerOverlayService::class.java))
        }
    }
}
