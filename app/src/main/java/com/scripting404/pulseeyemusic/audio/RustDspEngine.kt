package com.scripting404.pulseeyemusic.audio

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Mesin analisis frekuensi.
 *
 * v2: skala dB relatif puncak + AGC (auto-gain) + gain dalam dB. Keluaran SELALU 0..1,
 * sehingga bar tidak lagi penuh terus. Memakai library Rust (librust_dsp.so) bila ada,
 * otomatis jatuh ke jalur Kotlin yang identik bila tidak.
 */
object RustDspEngine {
    val isNativeLoaded: Boolean

    init {
        isNativeLoaded = try {
            System.loadLibrary("rust_dsp")
            true
        } catch (_: Throwable) {
            false
        }
    }

    private external fun nativeProcessFft(
        fftBytes: ByteArray,
        prevBands: FloatArray,
        outBands: FloatArray,
        gainLinear: Float,
        attack: Float,
        release: Float,
        sampleRateHz: Float,
        autoGain: Boolean
    ): Float

    private external fun nativeLastPeakHz(): Float
    private external fun nativeResetAgc()

    /** Frekuensi puncak (Hz) dari frame terakhir. */
    @Volatile
    var lastPeakHz: Int = 0
        private set

    // Status AGC untuk jalur fallback Kotlin
    private var kAgcPeak = 0f

    fun reset() {
        kAgcPeak = 0f
        lastPeakHz = 0
        if (isNativeLoaded) {
            try { nativeResetAgc() } catch (_: Throwable) {}
        }
    }

    fun processFft(
        fftBytes: ByteArray,
        prevBands: FloatArray,
        outBands: FloatArray,
        gainLinear: Float,
        attack: Float,
        release: Float,
        sampleRateHz: Int,
        autoGain: Boolean
    ): Float {
        if (isNativeLoaded) {
            try {
                val bass = nativeProcessFft(
                    fftBytes, prevBands, outBands, gainLinear, attack, release,
                    sampleRateHz.toFloat(), autoGain
                )
                lastPeakHz = nativeLastPeakHz().toInt()
                return bass
            } catch (_: Throwable) {
                // lanjut ke fallback
            }
        }
        return fallbackProcessFft(fftBytes, prevBands, outBands, gainLinear, attack, release, sampleRateHz, autoGain)
    }

    private const val AGC_MIN_REF = 6f
    private const val FIXED_REF = 90f
    private const val DB_RANGE = 50f
    private const val HEADROOM = 2f
    private const val CURVE = 1.6f

    private fun fallbackProcessFft(
        fft: ByteArray,
        prev: FloatArray,
        out: FloatArray,
        gainLinear: Float,
        attack: Float,
        release: Float,
        sampleRateHz: Int,
        autoGain: Boolean
    ): Float {
        val bins = fft.size / 2
        val numBands = out.size
        if (bins < 4 || numBands == 0) return 0f

        val sr = if (sampleRateHz > 8000) sampleRateHz.toFloat() else 44100f
        val nyquist = sr * 0.5f
        val hzPerBin = sr / fft.size.toFloat()

        val mags = FloatArray(bins)
        for (i in 1 until bins) {
            val r = fft[2 * i].toFloat()
            val im = fft[2 * i + 1].toFloat()
            mags[i] = sqrt(r * r + im * im)
        }

        val lowHz = 30f
        val highHz = max(min(nyquist * 0.95f, 16000f), lowHz * 4f)
        val ratio = highHz / lowHz

        val raw = FloatArray(numBands)
        var frameMax = 0f
        for (b in 0 until numBands) {
            val t0 = b.toFloat() / numBands
            val t1 = (b + 1).toFloat() / numBands
            val f0 = lowHz * ratio.pow(t0)
            val f1 = lowHz * ratio.pow(t1)
            val s = floor(f0 / hzPerBin).toInt().coerceIn(1, bins - 1)
            val e = min(bins, max(s + 1, ceil(f1 / hzPerBin).toInt()))
            var peak = 0f
            var sum = 0f
            for (idx in s until e) {
                val v = mags[idx]
                if (v > peak) peak = v
                sum += v
            }
            val avg = sum / max(1, e - s)
            val v = peak * 0.6f + avg * 0.4f
            raw[b] = v
            if (v > frameMax) frameMax = v
        }

        var ref = kAgcPeak
        if (autoGain) {
            ref = if (frameMax > ref) ref + (frameMax - ref) * 0.30f else ref * 0.9975f
            if (ref < AGC_MIN_REF) ref = AGC_MIN_REF
            kAgcPeak = ref
        } else {
            ref = FIXED_REF
        }

        val gainDb = 20f * log10(gainLinear.coerceIn(0.05f, 20f))
        val att = attack.coerceIn(0.05f, 1f)
        val rel = release.coerceIn(0.02f, 1f)
        val bassCount = max(1, numBands / 5)
        var bassSum = 0f
        var bestB = 0
        var bestV = -1f

        for (b in 0 until numBands) {
            val t = (b + 0.5f) / numBands
            val norm = max(raw[b] / (ref * HEADROOM), 1e-5f)
            val db = 20f * log10(norm) + t * 4f + gainDb
            val target = ((db + DB_RANGE) / DB_RANGE).coerceIn(0f, 1f).pow(CURVE)
            val p = if (b < prev.size) prev[b] else 0f
            val smooth = if (target > p) p + (target - p) * att else p + (target - p) * rel
            val v = smooth.coerceIn(0f, 1f)
            out[b] = v
            if (v > bestV) { bestV = v; bestB = b }
            if (b < bassCount) bassSum += v
        }

        val tc = (bestB + 0.5f) / numBands
        lastPeakHz = if (bestV > 0.05f) (lowHz * ratio.pow(tc)).toInt() else 0
        return (bassSum / bassCount).coerceIn(0f, 1f)
    }
}
