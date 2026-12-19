package com.scripting404.pulseeyemusic.audio

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

object RustDspEngine {
    val isNativeLoaded: Boolean

    init {
        isNativeLoaded = try {
            System.loadLibrary("rust_dsp")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    private external fun nativeProcessFft(
        fftBytes: ByteArray,
        prevBands: FloatArray,
        outBands: FloatArray,
        sensitivity: Float,
        attack: Float,
        release: Float
    ): Float

    private external fun nativeAnalyzeWaveform(
        waveBytes: ByteArray,
        prevBands: FloatArray,
        outBands: FloatArray,
        sensitivity: Float,
        isUnsigned: Boolean
    ): Int

    /**
     * Ultra-fast frequency band analysis. Uses compiled Rust JNI library when available,
     * falling back seamlessly to an identical Kotlin DSP path if needed.
     */
    fun processFft(
        fftBytes: ByteArray,
        prevBands: FloatArray,
        outBands: FloatArray,
        sensitivity: Float,
        attack: Float,
        release: Float
    ): Float {
        if (isNativeLoaded) {
            return try {
                nativeProcessFft(fftBytes, prevBands, outBands, sensitivity, attack, release)
            } catch (_: Throwable) {
                fallbackProcessFft(fftBytes, prevBands, outBands, sensitivity, attack, release)
            }
        }
        return fallbackProcessFft(fftBytes, prevBands, outBands, sensitivity, attack, release)
    }

    private fun fallbackProcessFft(
        fft: ByteArray,
        prev: FloatArray,
        out: FloatArray,
        sensitivity: Float,
        attack: Float,
        release: Float
    ): Float {
        val bins = fft.size / 2
        if (bins < 2 || out.isEmpty()) return 0f
        val mags = FloatArray(bins)
        for (i in 1 until bins) {
            val r = fft[2 * i].toFloat()
            val im = fft[2 * i + 1].toFloat()
            mags[i] = sqrt(r * r + im * im) / 128f
        }
        val numBands = out.size
        val maxBin = (bins - 1).toFloat()
        val bassCount = max(1, numBands / 5)
        var bassSum = 0f
        for (b in 0 until numBands) {
            val t0 = b.toFloat() / numBands
            val t1 = (b + 1).toFloat() / numBands
            val s = floor(maxBin.pow(t0)).toInt().coerceIn(1, bins - 1)
            val e = min(bins, max(s + 1, ceil(maxBin.pow(t1)).toInt()))
            var peak = 0f
            var sum = 0f
            for (idx in s until e) {
                val v = mags[idx]
                if (v > peak) peak = v
                sum += v
            }
            val avg = sum / max(1, e - s)
            val raw = ((peak * 0.65f + avg * 0.35f) * sensitivity * (1f + t0 * 0.65f)).coerceIn(0f, 1f)
            val p = if (b < prev.size) prev[b] else 0f
            out[b] = if (raw > p) {
                (p + (raw - p) * attack.coerceIn(0.05f, 1f)).coerceIn(0f, 1f)
            } else {
                (p + (raw - p) * release.coerceIn(0.02f, 1f)).coerceIn(0f, 1f)
            }
            if (b < bassCount) bassSum += out[b]
        }
        return (bassSum / bassCount).coerceIn(0f, 1f)
    }
}
