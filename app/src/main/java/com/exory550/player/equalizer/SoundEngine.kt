package com.exory550.player.equalizer

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** What the user has set. Immutable, so the audio thread can read it safely. */
class SoundParams(
    val enabled: Boolean = false,
    val gainsDb: FloatArray = FloatArray(SoundEngine.BANDS_HZ.size),
    /** 0..1 */
    val bass: Float = 0f,
    /** 0..1 */
    val virtualizer: Float = 0f,
    /** 0..1 */
    val volume: Float = 0f
)

private class Biquad {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private var z1 = 0.0
    private var z2 = 0.0

    fun process(x: Double): Double {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    private fun set(n0: Double, n1: Double, n2: Double, d0: Double, d1: Double, d2: Double) {
        b0 = n0 / d0
        b1 = n1 / d0
        b2 = n2 / d0
        a1 = d1 / d0
        a2 = d2 / d0
    }

    fun peaking(rate: Int, hz: Double, q: Double, db: Double) {
        val a = 10.0.pow(db / 40)
        val w = 2 * PI * hz / rate
        val alpha = sin(w) / (2 * q)
        set(1 + alpha * a, -2 * cos(w), 1 - alpha * a, 1 + alpha / a, -2 * cos(w), 1 - alpha / a)
    }

    fun lowShelf(rate: Int, hz: Double, db: Double) {
        val a = 10.0.pow(db / 40)
        val w = 2 * PI * hz / rate
        val c = cos(w)
        val k = 2 * sqrt(a) * sin(w) / 2 * sqrt(2.0)
        set(
            a * ((a + 1) - (a - 1) * c + k),
            2 * a * ((a - 1) - (a + 1) * c),
            a * ((a + 1) - (a - 1) * c - k),
            (a + 1) + (a - 1) * c + k,
            -2 * ((a - 1) + (a + 1) * c),
            (a + 1) + (a - 1) * c - k
        )
    }

    fun lowPass(rate: Int, hz: Double) {
        val w = 2 * PI * hz / rate
        val c = cos(w)
        val alpha = sin(w) / sqrt(2.0)
        set((1 - c) / 2, 1 - c, (1 - c) / 2, 1 + alpha, -2 * c, 1 - alpha)
    }

    fun highPass(rate: Int, hz: Double) {
        val w = 2 * PI * hz / rate
        val c = cos(w)
        val alpha = sin(w) / sqrt(2.0)
        set((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + alpha, -2 * c, 1 - alpha)
    }
}

/**
 * The player's own sound processing: 10 band equalizer, bass, stereo widening,
 * volume boost and a limiter. Plain Kotlin, so it behaves the same on every phone.
 */
class SoundEngine(private val rate: Int, private val channels: Int) {
    companion object {
        val BANDS_HZ = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        private const val BLOCK = 64
        private const val CEILING = 0.97f

        /** Loud parts above this level are rounded off when the volume is boosted. */
        private const val KNEE = 0.5f
        private const val MAX_BOOST_DB = 15f
    }

    // Values in use. They glide towards the requested ones, so nothing clicks.
    private val gains = FloatArray(BANDS_HZ.size)
    private var bass = 0f
    private var width = 0f
    private var boostDb = 0f
    private var preGain = 1f

    private val bands = Array(channels) { Array(BANDS_HZ.size) { Biquad() } }
    private val shelf = Array(channels) { Biquad() }
    private val punch = Array(channels) { Biquad() }
    private val bassInput = Biquad().apply { lowPass(rate, 120.0) }
    private val harmonicHigh = Biquad().apply { highPass(rate, 140.0) }
    private val harmonicLow = Biquad().apply { lowPass(rate, 500.0) }
    private val spaceHigh = Biquad().apply { highPass(rate, 300.0) }
    private val space = FloatArray(maxOf(1, rate * 12 / 1000))
    private var spacePos = 0

    // Look ahead limiter
    private val lookAhead = maxOf(1, rate * 5 / 1000)
    private val delay = FloatArray(lookAhead * channels)
    private var delayPos = 0
    private var envelope = 0f
    private var hold = 0
    private var limiterGain = 1f
    private val release = exp(-1.0 / (rate * 0.12)).toFloat()
    private val attack = (1 - exp(-1.0 / (lookAhead / 6.0))).toFloat()

    private var counter = 0

    /** True once switched off and faded back to flat: the input can be passed on untouched. */
    fun isIdle(params: SoundParams) =
        !params.enabled && bass == 0f && width == 0f && boostDb == 0f && gains.all { it == 0f }

    fun reset() {
        delay.fill(0f)
        space.fill(0f)
        envelope = 0f
        hold = 0
        limiterGain = 1f
    }

    private fun glide(current: Float, target: Float, step: Float) =
        if (abs(target - current) <= step) target
        else if (target > current) current + step
        else current - step

    private fun update(params: SoundParams) {
        val on = params.enabled
        for (i in gains.indices) {
            val next = glide(gains[i], if (on) params.gainsDb.getOrElse(i) { 0f } else 0f, 0.4f)
            if (next != gains[i]) {
                gains[i] = next
                // Bands above what the sample rate can carry are left flat
                if (BANDS_HZ[i] < rate * 0.45) {
                    for (c in 0 until channels) {
                        bands[c][i].peaking(rate, BANDS_HZ[i].toDouble(), 1.41, next.toDouble())
                    }
                }
            }
        }
        val nextBass = glide(bass, if (on) params.bass else 0f, 0.03f)
        if (nextBass != bass) {
            bass = nextBass
            for (c in 0 until channels) {
                shelf[c].lowShelf(rate, 100.0, 9.0 * bass)
                punch[c].peaking(rate, 170.0, 1.0, 5.0 * bass)
            }
        }
        width = glide(width, if (on) params.virtualizer else 0f, 0.03f)
        val nextBoost = glide(boostDb, if (on) params.volume * MAX_BOOST_DB else 0f, 0.3f)
        if (nextBoost != boostDb) {
            boostDb = nextBoost
            preGain = 10f.pow(boostDb / 20f)
        }
    }

    /** Rounds off peaks above the knee; [amount] fades the effect in. */
    private fun saturate(x: Float, amount: Float): Float {
        val level = abs(x)
        if (level <= KNEE) return x
        val room = CEILING - KNEE
        val rounded = KNEE + room * tanh((level - KNEE) / room)
        return x + amount * ((if (x < 0f) -rounded else rounded) - x)
    }

    /** Processes one frame (one sample per channel) in place. Samples are -1..1. */
    fun process(frame: FloatArray, params: SoundParams) {
        if (counter == 0) update(params)
        counter = (counter + 1) % BLOCK

        // Harmonics of the deep bass, which small speakers can play
        var mono = 0f
        for (c in 0 until channels) mono += frame[c]
        mono /= channels
        val low = bassInput.process(mono.toDouble())
        val harmonics = harmonicLow.process(harmonicHigh.process(abs(low))).toFloat() * bass * 1.2f

        for (c in 0 until channels) {
            var x = frame[c].toDouble()
            for (i in gains.indices) {
                if (gains[i] != 0f && BANDS_HZ[i] < rate * 0.45) x = bands[c][i].process(x)
            }
            if (bass > 0f) x = punch[c].process(shelf[c].process(x))
            frame[c] = x.toFloat() + harmonics
        }

        if (channels == 2) {
            val mid = (frame[0] + frame[1]) / 2
            var side = (frame[0] - frame[1]) / 2
            // A short echo of the middle, put on the sides, gives a sense of room
            val echo = space[spacePos]
            space[spacePos] = spaceHigh.process(mid.toDouble()).toFloat()
            spacePos = (spacePos + 1) % space.size
            side = side * (1 + 1.5f * width) + echo * 0.35f * width
            frame[0] = mid + side
            frame[1] = mid - side
        }

        var peak = 0f
        for (c in 0 until channels) {
            frame[c] *= preGain
            // Raises the average level, which a limiter alone cannot do
            if (boostDb > 0f) frame[c] = saturate(frame[c], minOf(1f, boostDb / 6f))
            peak = maxOf(peak, abs(frame[c]))
        }
        if (peak >= envelope) {
            envelope = peak
            hold = lookAhead
        } else if (hold > 0) {
            hold--
        } else {
            envelope *= release
        }
        val wanted = if (envelope > CEILING) CEILING / envelope else 1f
        limiterGain = if (wanted < limiterGain) limiterGain + (wanted - limiterGain) * attack else wanted

        for (c in 0 until channels) {
            val index = delayPos * channels + c
            val out = delay[index]
            delay[index] = frame[c]
            frame[c] = (out * limiterGain).coerceIn(-1f, 1f)
        }
        delayPos = (delayPos + 1) % lookAhead
    }
}
