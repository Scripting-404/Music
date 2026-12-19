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

/**
 * Floating Virtualizer Overlay:
 * - Modes: Keyboard Only, Mouse Cursor Only, or Both (separable & independently draggable/resizable).
 * - Renders live custom keys parsed from the in-app JSON code editor.
 * - Multi-select highlight + tap/click visual feedback.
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
        startForeground(
            NOTIF_ID,
            NotificationCompat.Builder(this, PulseEyeApp.CHANNEL_OVERLAY)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(getString(R.string.virt_overlay))
                .setContentText("Keyboard & Mouse virtualizer active")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        )
        setupOverlays()
        AppPrefs.setVirtOverlayActive(true)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupOverlays() {
        val dm = resources.displayMetrics
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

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

        mouseParams = WindowManager.LayoutParams(
            (cfg.mouseSizeDp * dm.density).toInt(),
            (cfg.mouseSizeDp * dm.density).toInt(),
            type,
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

        // Keyboard drag & tap visual feedback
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
                        if (kotlin.math.abs(dx) > 10 || kotlin.math.abs(dy) > 10) draggingKb = true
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

        // Mouse drag & click ripple
        var mx = 0; var my = 0; var mtx = 0f; var mty = 0f
        mv.setOnTouchListener { _, e ->
            val current = AppPrefs.virtualizer.value
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    mx = mouseParams.x; my = mouseParams.y; mtx = e.rawX; mty = e.rawY
                    mv.isClicked = true
                    mv.invalidate()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!current.locked) {
                        mouseParams.x = (mx + (e.rawX - mtx).toInt()).coerceIn(0, (dm.widthPixels - mouseParams.width).coerceAtLeast(0))
                        mouseParams.y = (my + (e.rawY - mty).toInt()).coerceIn(0, (dm.heightPixels - mouseParams.height).coerceAtLeast(0))
                        wm.updateViewLayout(mv, mouseParams)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mv.isClicked = false
                    mv.invalidate()
                    if (!current.locked) {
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
            AppPrefs.virtualizer.collectLatest { c ->
                kv.alpha = c.opacity
                mv.alpha = c.opacity
                kv.visibility = if (c.mode == VirtualizerMode.MOUSE_ONLY) View.GONE else View.VISIBLE
                mv.visibility = if (c.mode == VirtualizerMode.KEYBOARD_ONLY) View.GONE else View.VISIBLE

                kv.keys = AppPrefs.parseKeysFromJson(c.customCodeJson, c.selectedKeyIds)
                kbParams.width = (c.kbWidthDp * dm.density).toInt()
                kbParams.height = (c.kbHeightDp * dm.density).toInt()
                kbParams.x = c.kbX
                kbParams.y = c.kbY
                mouseParams.width = (c.mouseSizeDp * dm.density).toInt()
                mouseParams.height = (c.mouseSizeDp * dm.density).toInt()
                mouseParams.x = c.mouseX
                mouseParams.y = c.mouseY
                try { wm.updateViewLayout(kv, kbParams) } catch (_: Exception) {}
                try { wm.updateViewLayout(mv, mouseParams) } catch (_: Exception) {}
                kv.invalidate()
                mv.invalidate()
            }
        }
    }

    override fun onDestroy() {
        AppPrefs.setVirtOverlayActive(false)
        scope.cancel()
        kbView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        mouseView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        kbView = null
        mouseView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private class KeyboardOverlayView(context: Context) : View(context) {
        var keys: List<CustomKeySpec> = emptyList()
        var pressedKeyId: String? = null
        private val rectMap = mutableMapOf<String, RectF>()
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }

        fun hitTestKey(x: Float, y: Float): String? {
            return rectMap.entries.firstOrNull { it.value.contains(x, y) }?.key
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            rectMap.clear()
            if (keys.isEmpty()) return
            val maxX = keys.maxOf { it.x + it.w }.coerceAtLeast(1f)
            val maxY = keys.maxOf { it.y + it.h }.coerceAtLeast(1f)
            val pad = 10f
            val unitW = (width - pad * 2) / maxX
            val unitH = (height - pad * 2) / maxY
            val cfg = AppPrefs.virtualizer.value

            textPaint.textSize = (minOf(unitW, unitH) * 0.34f).coerceIn(18f, 44f)

            for (k in keys) {
                val r = RectF(
                    pad + k.x * unitW + 4f,
                    pad + k.y * unitH + 4f,
                    pad + (k.x + k.w) * unitW - 4f,
                    pad + (k.y + k.h) * unitH - 4f
                )
                rectMap[k.id] = r
                val isActive = pressedKeyId == k.id
                fillPaint.color = when {
                    isActive -> if (k.selected) cfg.clickColorHex.toInt() else k.activeColorHex.toInt()
                    k.selected -> cfg.idleColorHex.toInt()
                    else -> k.idleColorHex.toInt()
                }
                strokePaint.color = if (isActive || k.selected) Color.WHITE else k.borderColorHex.toInt()
                strokePaint.strokeWidth = if (isActive) 5f else if (k.selected) 4f else 2.5f

                canvas.drawRoundRect(r, 14f, 14f, fillPaint)
                canvas.drawRoundRect(r, 14f, 14f, strokePaint)

                textPaint.color = if (isActive) Color.BLACK else k.textColorHex.toInt()
                val textY = r.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
                canvas.drawText(k.label, r.centerX(), textY, textPaint)
            }
        }
    }

    private class MouseOverlayView(context: Context) : View(context) {
        var isClicked = false
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        private val cursorPath = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val theme = AppPrefs.theme.value
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(cx, cy) - 6f

            bgPaint.color = if (isClicked) theme.primaryHex.toInt() else Color.argb(190, 14, 18, 34)
            canvas.drawCircle(cx, cy, r, bgPaint)
            strokePaint.color = if (isClicked) Color.WHITE else theme.primaryHex.toInt()
            canvas.drawCircle(cx, cy, r, strokePaint)

            // Crisp cursor arrow
            val s = r * 0.56f
            cursorPath.reset()
            cursorPath.moveTo(cx - s * 0.35f, cy - s * 0.65f)
            cursorPath.lineTo(cx - s * 0.35f, cy + s * 0.60f)
            cursorPath.lineTo(cx - s * 0.02f, cy + s * 0.30f)
            cursorPath.lineTo(cx + s * 0.35f, cy + s * 0.68f)
            cursorPath.lineTo(cx + s * 0.52f, cy + s * 0.52f)
            cursorPath.lineTo(cx + s * 0.14f, cy + s * 0.15f)
            cursorPath.lineTo(cx + s * 0.54f, cy + s * 0.12f)
            cursorPath.close()

            bgPaint.color = if (isClicked) Color.BLACK else Color.WHITE
            canvas.drawPath(cursorPath, bgPaint)
        }
    }

    companion object {
        private const val NOTIF_ID = 1004

        fun start(context: Context) {
            val i = Intent(context, VirtualizerOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i)
            else context.startService(i)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, VirtualizerOverlayService::class.java))
        }
    }
}
