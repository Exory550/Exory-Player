package com.exory550.player.equalizer

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Turns a block of samples into bar heights (0..1) on a musical frequency scale. */
class Spectrum(private val bars: Int) {
    companion object {
        const val SIZE = 2048
        private const val LOW_HZ = 50.0
        private const val HIGH_HZ = 16000.0
    }

    private val window = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / (SIZE - 1))).toFloat() }
    private val re = DoubleArray(SIZE)
    private val im = DoubleArray(SIZE)

    fun analyze(samples: FloatArray, rate: Int, out: FloatArray) {
        for (i in 0 until SIZE) {
            re[i] = (samples[i] * window[i]).toDouble()
            im[i] = 0.0
        }
        fft()
        for (bar in 0 until bars) {
            val from = LOW_HZ * (HIGH_HZ / LOW_HZ).pow(bar.toDouble() / bars)
            val to = LOW_HZ * (HIGH_HZ / LOW_HZ).pow((bar + 1.0) / bars)
            val first = (from * SIZE / rate).roundToInt().coerceIn(1, SIZE / 2 - 1)
            val last = (to * SIZE / rate).roundToInt().coerceIn(first, SIZE / 2 - 1)
            var power = 0.0
            for (k in first..last) power = maxOf(power, re[k] * re[k] + im[k] * im[k])
            // 1.0 is a full scale tone; high notes get a lift so they stay visible
            val db = 10 * log10(power / (SIZE / 4.0).pow(2) + 1e-12) +
                    3 * log10((from + to) / 2 / 1000) / log10(2.0)
            out[bar] = ((db + 54) / 48).toFloat().coerceIn(0f, 1f)
        }
    }

    private fun fft() {
        var j = 0
        for (i in 1 until SIZE) {
            var bit = SIZE shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val r = re[i]
                re[i] = re[j]
                re[j] = r
                val m = im[i]
                im[i] = im[j]
                im[j] = m
            }
        }
        var length = 2
        while (length <= SIZE) {
            val angle = -2 * PI / length
            val stepRe = cos(angle)
            val stepIm = sin(angle)
            var start = 0
            while (start < SIZE) {
                var wRe = 1.0
                var wIm = 0.0
                for (k in 0 until length / 2) {
                    val a = start + k
                    val b = a + length / 2
                    val tRe = re[b] * wRe - im[b] * wIm
                    val tIm = re[b] * wIm + im[b] * wRe
                    re[b] = re[a] - tRe
                    im[b] = im[a] - tIm
                    re[a] += tRe
                    im[a] += tIm
                    val next = wRe * stepRe - wIm * stepIm
                    wIm = wRe * stepIm + wIm * stepRe
                    wRe = next
                }
                start += length
            }
            length = length shl 1
        }
    }
}
