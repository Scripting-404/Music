package com.scripting404.pulseeyemusic.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.view.WindowManager
import kotlin.math.abs

/** Penghalus bar frekuensi di sisi tampilan (±60 fps) supaya gerak mulus walau data masuk ±20 Hz. */
class BandSmoother {
    var values: FloatArray = FloatArray(0)
        private set
    var moving: Boolean = false
        private set

    fun update(target: FloatArray, attack: Float = 0.55f, release: Float = 0.16f) {
        if (values.size != target.size) values = FloatArray(target.size)
        var m = false
        for (i in target.indices) {
            val t = target[i].coerceIn(0f, 1f)
            val v = values[i]
            val nv = if (t > v) v + (t - v) * attack else v + (t - v) * release
            if (abs(nv - t) > 0.004f) m = true
            values[i] = nv
        }
        moving = m
    }
}

object ScreenUtil {
    /** Ukuran layar nyata (px) termasuk area status/navigasi. */
    fun size(context: Context, wm: WindowManager): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val dm = context.resources.displayMetrics
            dm.widthPixels to dm.heightPixels
        }
    }

    fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
}

enum class RadialIcon {
    PLAY, PAUSE, NEXT, PREV, BARS, FLIP, KEYBOARD, GAIN_UP, GAIN_DOWN,
    APP, LOCK, UNLOCK, EYE, CODE, COLOR, CLOSE
}

/** Menggambar ikon vektor lewat Canvas — tidak butuh file gambar. */
object IconPainter {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val rect = RectF()

    fun draw(c: Canvas, icon: RadialIcon, cx: Float, cy: Float, s: Float, color: Int) {
        fill.color = color
        stroke.color = color
        stroke.strokeWidth = s * 0.11f
        when (icon) {
            RadialIcon.PLAY -> {
                path.reset()
                path.moveTo(cx - s * 0.20f, cy - s * 0.32f)
                path.lineTo(cx - s * 0.20f, cy + s * 0.32f)
                path.lineTo(cx + s * 0.34f, cy)
                path.close()
                c.drawPath(path, fill)
            }
            RadialIcon.PAUSE -> {
                rect.set(cx - s * 0.28f, cy - s * 0.32f, cx - s * 0.07f, cy + s * 0.32f)
                c.drawRoundRect(rect, s * 0.05f, s * 0.05f, fill)
                rect.set(cx + s * 0.07f, cy - s * 0.32f, cx + s * 0.28f, cy + s * 0.32f)
                c.drawRoundRect(rect, s * 0.05f, s * 0.05f, fill)
            }
            RadialIcon.NEXT -> {
                path.reset()
                path.moveTo(cx - s * 0.30f, cy - s * 0.30f)
                path.lineTo(cx - s * 0.30f, cy + s * 0.30f)
                path.lineTo(cx + s * 0.18f, cy)
                path.close()
                c.drawPath(path, fill)
                rect.set(cx + s * 0.24f, cy - s * 0.30f, cx + s * 0.36f, cy + s * 0.30f)
                c.drawRoundRect(rect, s * 0.04f, s * 0.04f, fill)
            }
            RadialIcon.PREV -> {
                path.reset()
                path.moveTo(cx + s * 0.30f, cy - s * 0.30f)
                path.lineTo(cx + s * 0.30f, cy + s * 0.30f)
                path.lineTo(cx - s * 0.18f, cy)
                path.close()
                c.drawPath(path, fill)
                rect.set(cx - s * 0.36f, cy - s * 0.30f, cx - s * 0.24f, cy + s * 0.30f)
                c.drawRoundRect(rect, s * 0.04f, s * 0.04f, fill)
            }
            RadialIcon.BARS -> {
                val hs = floatArrayOf(0.35f, 0.70f, 0.50f, 0.90f)
                val bw = s * 0.13f
                for (i in hs.indices) {
                    val x = cx + (i - 1.5f) * s * 0.22f
                    val h = hs[i] * s * 0.7f
                    rect.set(x - bw / 2f, cy + s * 0.35f - h, x + bw / 2f, cy + s * 0.35f)
                    c.drawRoundRect(rect, bw / 2f, bw / 2f, fill)
                }
            }
            RadialIcon.FLIP -> {
                // panah atas (kiri) dan panah bawah (kanan)
                val lx = cx - s * 0.18f
                val rx = cx + s * 0.18f
                c.drawLine(lx, cy + s * 0.32f, lx, cy - s * 0.30f, stroke)
                c.drawLine(lx - s * 0.14f, cy - s * 0.16f, lx, cy - s * 0.32f, stroke)
                c.drawLine(lx + s * 0.14f, cy - s * 0.16f, lx, cy - s * 0.32f, stroke)
                c.drawLine(rx, cy - s * 0.32f, rx, cy + s * 0.30f, stroke)
                c.drawLine(rx - s * 0.14f, cy + s * 0.16f, rx, cy + s * 0.32f, stroke)
                c.drawLine(rx + s * 0.14f, cy + s * 0.16f, rx, cy + s * 0.32f, stroke)
            }
            RadialIcon.KEYBOARD -> {
                rect.set(cx - s * 0.40f, cy - s * 0.26f, cx + s * 0.40f, cy + s * 0.26f)
                c.drawRoundRect(rect, s * 0.08f, s * 0.08f, stroke)
                val d = s * 0.045f
                for (i in -1..1) {
                    c.drawCircle(cx + i * s * 0.22f, cy - s * 0.09f, d, fill)
                }
                c.drawLine(cx - s * 0.18f, cy + s * 0.12f, cx + s * 0.18f, cy + s * 0.12f, stroke)
            }
            RadialIcon.GAIN_UP -> {
                c.drawLine(cx - s * 0.28f, cy, cx + s * 0.28f, cy, stroke)
                c.drawLine(cx, cy - s * 0.28f, cx, cy + s * 0.28f, stroke)
            }
            RadialIcon.GAIN_DOWN -> {
                c.drawLine(cx - s * 0.28f, cy, cx + s * 0.28f, cy, stroke)
            }
            RadialIcon.APP -> {
                rect.set(cx - s * 0.34f, cy - s * 0.22f, cx + s * 0.22f, cy + s * 0.34f)
                c.drawRoundRect(rect, s * 0.08f, s * 0.08f, stroke)
                c.drawLine(cx - s * 0.02f, cy + s * 0.02f, cx + s * 0.34f, cy - s * 0.34f, stroke)
                c.drawLine(cx + s * 0.10f, cy - s * 0.34f, cx + s * 0.34f, cy - s * 0.34f, stroke)
                c.drawLine(cx + s * 0.34f, cy - s * 0.34f, cx + s * 0.34f, cy - s * 0.10f, stroke)
            }
            RadialIcon.LOCK, RadialIcon.UNLOCK -> {
                rect.set(cx - s * 0.28f, cy - s * 0.02f, cx + s * 0.28f, cy + s * 0.36f)
                c.drawRoundRect(rect, s * 0.07f, s * 0.07f, fill)
                path.reset()
                if (icon == RadialIcon.LOCK) {
                    rect.set(cx - s * 0.17f, cy - s * 0.38f, cx + s * 0.17f, cy + s * 0.10f)
                    path.arcTo(rect, 180f, 180f)
                    path.lineTo(cx + s * 0.17f, cy - s * 0.02f)
                    path.moveTo(cx - s * 0.17f, cy - s * 0.14f)
                    path.lineTo(cx - s * 0.17f, cy - s * 0.02f)
                } else {
                    rect.set(cx - s * 0.17f + s * 0.20f, cy - s * 0.38f, cx + s * 0.17f + s * 0.20f, cy + s * 0.10f)
                    path.arcTo(rect, 180f, 180f)
                    path.lineTo(cx + s * 0.37f, cy - s * 0.20f)
                    path.moveTo(cx + s * 0.03f, cy - s * 0.14f)
                    path.lineTo(cx + s * 0.03f, cy - s * 0.02f)
                }
                c.drawPath(path, stroke)
            }
            RadialIcon.EYE -> {
                path.reset()
                path.moveTo(cx - s * 0.42f, cy)
                path.quadTo(cx, cy - s * 0.46f, cx + s * 0.42f, cy)
                path.quadTo(cx, cy + s * 0.46f, cx - s * 0.42f, cy)
                path.close()
                c.drawPath(path, stroke)
                c.drawCircle(cx, cy, s * 0.13f, fill)
            }
            RadialIcon.CODE -> {
                c.drawLine(cx - s * 0.14f, cy - s * 0.24f, cx - s * 0.36f, cy, stroke)
                c.drawLine(cx - s * 0.36f, cy, cx - s * 0.14f, cy + s * 0.24f, stroke)
                c.drawLine(cx + s * 0.14f, cy - s * 0.24f, cx + s * 0.36f, cy, stroke)
                c.drawLine(cx + s * 0.36f, cy, cx + s * 0.14f, cy + s * 0.24f, stroke)
                c.drawLine(cx + s * 0.06f, cy - s * 0.30f, cx - s * 0.06f, cy + s * 0.30f, stroke)
            }
            RadialIcon.COLOR -> {
                val cols = intArrayOf(0xFFFF3D81.toInt(), 0xFF00E5FF.toInt(), 0xFFFFEA00.toInt())
                val offs = arrayOf(floatArrayOf(-0.16f, 0.10f), floatArrayOf(0.16f, 0.10f), floatArrayOf(0f, -0.20f))
                val saved = fill.color
                for (i in 0..2) {
                    fill.color = cols[i]
                    c.drawCircle(cx + offs[i][0] * s, cy + offs[i][1] * s, s * 0.20f, fill)
                }
                fill.color = saved
            }
            RadialIcon.CLOSE -> {
                c.drawLine(cx - s * 0.25f, cy - s * 0.25f, cx + s * 0.25f, cy + s * 0.25f, stroke)
                c.drawLine(cx + s * 0.25f, cy - s * 0.25f, cx - s * 0.25f, cy + s * 0.25f, stroke)
            }
        }
    }
}
