package com.scripting404.pulseeyemusic.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class RadialItem(
    val id: String,
    val label: String,
    val icon: RadialIcon,
    val active: Boolean = false,
    /** true = menu tetap terbuka setelah dipilih (mis. gain +/-). */
    val keepOpen: Boolean = false
)

/**
 * Menu melingkar: ikon-ikon muncul MENGELILINGI tombol mengambang (pengganti dropdown teks).
 * Posisi ikon otomatis menyesuaikan agar tidak keluar layar saat tombol dekat tepi.
 */
class RadialMenuView(
    context: Context,
    private val anchorX: Float,
    private val anchorY: Float,
    items: List<RadialItem>,
    private val primary: Int,
    private val secondary: Int,
    private val onPick: (RadialItem) -> Unit,
    private val onDismiss: () -> Unit
) : View(context) {

    var items: List<RadialItem> = items
        set(value) {
            field = value
            layoutItems()
            invalidate()
        }

    private val d = resources.displayMetrics.density
    private val itemR = 22f * d
    private val hubR = 28f * d
    private val positions = ArrayList<PointF>()
    private var hovered = -1
    private var progress = 0f
    private var toastText: String? = null
    private var toastUntil = 0L
    private val handler = Handler(Looper.getMainLooper())
    private var animator: ValueAnimator? = null
    private val overshoot = OvershootInterpolator(1.25f)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * d
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 12.5f * d
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val pillRect = RectF()

    private val idleDismiss = Runnable { onDismiss() }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutItems()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        resetIdle()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null)
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    private fun resetIdle() {
        handler.removeCallbacks(idleDismiss)
        handler.postDelayed(idleDismiss, 7000L)
    }

    /** Menyusun posisi ikon di sekeliling tombol; hanya memakai sudut yang masih muat di layar. */
    private fun layoutItems() {
        positions.clear()
        val n = items.size
        if (n == 0 || width == 0 || height == 0) return
        val margin = itemR + 8f * d
        val spacing = itemR * 2f + 8f * d
        var radius = 86f * d

        fun validAngles(r: Float): List<Float> {
            val out = ArrayList<Float>()
            for (k in 0 until 72) {
                val a = (k * 5f) * PI.toFloat() / 180f
                val px = anchorX + cos(a) * r
                val py = anchorY + sin(a) * r
                if (px >= margin && px <= width - margin && py >= margin && py <= height - margin) out.add(a)
            }
            return out
        }

        repeat(4) {
            val valid = validAngles(radius)
            val frac = (valid.size / 72f).coerceAtLeast(0.10f)
            val needed = spacing * n / (2f * PI.toFloat() * frac)
            radius = needed.coerceIn(86f * d, 150f * d)
        }
        val slots = validAngles(radius)
        for (i in 0 until n) {
            if (slots.isEmpty()) {
                // layar sangat sempit: letakkan berjajar di tengah sebagai cadangan
                val px = (width / 2f + (i - (n - 1) / 2f) * spacing).coerceIn(margin, width - margin)
                positions.add(PointF(px, anchorY.coerceIn(margin, height - margin)))
            } else {
                val idx = (((i + 0.5f) * slots.size) / n).toInt().coerceIn(0, slots.size - 1)
                val a = slots[idx]
                positions.add(PointF(anchorX + cos(a) * radius, anchorY + sin(a) * radius))
            }
        }
    }

    fun animateOpen() {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(progress, 1f).apply {
            duration = 340L
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    fun animateClose(end: () -> Unit) {
        handler.removeCallbacks(idleDismiss)
        animator?.cancel()
        animator = ValueAnimator.ofFloat(progress, 0f).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) { end() }
            })
            start()
        }
    }

    fun showToast(text: String) {
        toastText = text
        toastUntil = System.currentTimeMillis() + 1400L
        invalidate()
        handler.postDelayed({ invalidate() }, 1450L)
    }

    private fun itemProgress(i: Int): Float {
        val stagger = 0.30f / items.size.coerceAtLeast(1)
        return ((progress - i * stagger) / (1f - 0.30f)).coerceIn(0f, 1f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.argb((125 * progress).toInt(), 0, 0, 0))

        // Hub tengah (tempat tombol mata berada) — ketuk untuk menutup
        fillPaint.color = Color.argb((235 * progress).toInt(), 10, 14, 26)
        canvas.drawCircle(anchorX, anchorY, hubR * (0.7f + 0.3f * progress), fillPaint)
        strokePaint.color = primary
        strokePaint.alpha = (255 * progress).toInt()
        canvas.drawCircle(anchorX, anchorY, hubR * (0.7f + 0.3f * progress), strokePaint)
        IconPainter.draw(canvas, RadialIcon.CLOSE, anchorX, anchorY, hubR * 0.85f, Color.argb((255 * progress).toInt(), 255, 255, 255))

        for (i in items.indices) {
            val target = positions.getOrNull(i) ?: continue
            val p = itemProgress(i)
            if (p <= 0f) continue
            val e = overshoot.getInterpolation(p)
            val px = anchorX + (target.x - anchorX) * e
            val py = anchorY + (target.y - anchorY) * e
            val item = items[i]
            val isHover = i == hovered
            val r = itemR * (0.45f + 0.55f * p.coerceIn(0f, 1f)) * (if (isHover) 1.14f else 1f)
            val alpha = (255 * p).toInt().coerceIn(0, 255)

            if (item.active || isHover) {
                fillPaint.color = primary
                fillPaint.alpha = if (isHover) 80 else 55
                canvas.drawCircle(px, py, r * 1.3f, fillPaint)
            }
            fillPaint.color = if (item.active) primary else Color.rgb(16, 20, 34)
            fillPaint.alpha = if (item.active) alpha else (alpha * 0.94f).toInt()
            canvas.drawCircle(px, py, r, fillPaint)

            strokePaint.color = if (item.active) Color.WHITE else if (isHover) primary else Color.WHITE
            strokePaint.alpha = if (item.active || isHover) alpha else (alpha * 0.22f).toInt()
            canvas.drawCircle(px, py, r, strokePaint)

            val iconColor = if (item.active) Color.rgb(6, 9, 16) else Color.WHITE
            IconPainter.draw(canvas, item.icon, px, py, r * 1.05f, Color.argb(alpha, Color.red(iconColor), Color.green(iconColor), Color.blue(iconColor)))
        }

        // Label: ikon yang sedang disentuh, atau umpan balik singkat (mis. "Gain +3 dB")
        val label = when {
            hovered in items.indices -> items[hovered].label
            System.currentTimeMillis() < toastUntil -> toastText
            else -> null
        }
        if (label != null && progress > 0.6f) {
            val tw = textPaint.measureText(label) + 28f * d
            val th = 26f * d
            val above = anchorY > height / 2f
            val cy = if (above) anchorY - hubR - 22f * d else anchorY + hubR + 22f * d
            pillRect.set(anchorX - tw / 2f, cy - th / 2f, anchorX + tw / 2f, cy + th / 2f)
            val shift = when {
                pillRect.left < 8f * d -> 8f * d - pillRect.left
                pillRect.right > width - 8f * d -> (width - 8f * d) - pillRect.right
                else -> 0f
            }
            pillRect.offset(shift, 0f)
            fillPaint.color = Color.argb(240, 10, 14, 26)
            canvas.drawRoundRect(pillRect, th / 2f, th / 2f, fillPaint)
            strokePaint.color = secondary
            strokePaint.alpha = 200
            canvas.drawRoundRect(pillRect, th / 2f, th / 2f, strokePaint)
            val ty = pillRect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(label, pillRect.centerX(), ty, textPaint)
        }
    }

    private fun hit(x: Float, y: Float): Int {
        val hr = itemR * 1.3f
        for (i in positions.indices) {
            val p = positions[i]
            if (hypot(x - p.x, y - p.y) <= hr) return i
        }
        return -1
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val h = hit(e.x, e.y)
                if (h != hovered) { hovered = h; invalidate() }
                resetIdle()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val h = hit(e.x, e.y)
                hovered = -1
                invalidate()
                if (h in items.indices) {
                    val it = items[h]
                    onPick(it)
                } else {
                    onDismiss()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                hovered = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(e)
    }
}
