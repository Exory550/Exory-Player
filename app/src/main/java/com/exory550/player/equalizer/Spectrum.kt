package com.exory550.player.equalizer

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/**
 * Turns audio into bar heights (0..1) on a musical frequency scale. A long block
 * gives the low notes their detail, a short one keeps the high notes quick.
 */
class Spectrum(private val bars: Int) {
    companion object {
        const val LONG_SIZE = 8192
        const val SHORT_SIZE = 2048
        private const val LOW_HZ = 20.0
        private const val HIGH_HZ = 16000.0
        private const val SPLIT_HZ = 500.0
    }

    private val long = Fft(LONG_SIZE)
    private val short = Fft(SHORT_SIZE)

    fun analyze(longBlock: FloatArray, shortBlock: FloatArray, rate: Int, out: FloatArray) {
        long.run(longBlock)
        short.run(shortBlock)
        for (bar in 0 until bars) {
            val from = LOW_HZ * (HIGH_HZ / LOW_HZ).pow(bar.toDouble() / bars)
            val to = LOW_HZ * (HIGH_HZ / LOW_HZ).pow((bar + 1.0) / bars)
            val middle = (from + to) / 2
            val fft = if (middle < SPLIT_HZ) long else short
            val power = fft.peakPower(from * fft.size / rate, to * fft.size / rate)
            // 1.0 is a full scale tone. High notes get a lift so they stay visible,
            // low notes are shown almost as they are.
            val tilt = maxOf(-3.0, 3 * log10(middle / 1000) / log10(2.0))
            val db = 10 * log10(power + 1e-12) + tilt
            out[bar] = ((db + 48) / 45).toFloat().coerceIn(0f, 1f)
        }
    }

    private class Fft(val size: Int) {
        private val window = FloatArray(size) { (0.5 - 0.5 * cos(2 * PI * it / (size - 1))).toFloat() }
        private val re = DoubleArray(size)
        private val im = DoubleArray(size)
        private val power = DoubleArray(size / 2)

        /** Loudest point between two positions, given in (fractional) bins. */
        fun peakPower(from: Double, to: Double): Double {
            fun at(position: Double): Double {
                val p = position.coerceIn(0.0, size / 2 - 2.0)
                val i = p.toInt()
                return power[i] + (power[i + 1] - power[i]) * (p - i)
            }
            var peak = maxOf(at(from), at(to), at((from + to) / 2))
            var bin = from.toInt() + 1
            while (bin <= to && bin < size / 2) {
                peak = maxOf(peak, power[bin])
                bin++
            }
            return peak
        }

        fun run(samples: FloatArray) {
            for (i in 0 until size) {
                re[i] = (samples[i] * window[i]).toDouble()
                im[i] = 0.0
            }
            transform()
            val full = (size / 4.0) * (size / 4.0)
            for (k in 0 until size / 2) power[k] = (re[k] * re[k] + im[k] * im[k]) / full
        }

        private fun transform() {
            var j = 0
            for (i in 1 until size) {
                var bit = size shr 1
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
            while (length <= size) {
                val angle = -2 * PI / length
                val stepRe = cos(angle)
                val stepIm = sin(angle)
                var start = 0
                while (start < size) {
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
}
