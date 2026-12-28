package com.exory550.player.equalizer

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import com.exory550.player.util.logE
import kotlin.math.ln
import kotlin.math.roundToInt

/** Band layout of the device equalizer. Levels are in millibels (100 mB = 1 dB). */
class EqualizerInfo(val centersHz: IntArray, val minLevel: Int, val maxLevel: Int)

enum class EqualizerPreset(vararg val gainsDb: Float) {
    FLAT(0f, 0f, 0f, 0f, 0f),
    ROCK(4f, 2f, -1f, 2f, 3f),
    POP(-1f, 1f, 3f, 2f, -1f),
    COUNTRY(2f, 1f, 0f, 2f, 2f),
    JAZZ(3f, 1f, -1f, 1f, 2f),
    CLASSICAL(2f, 1f, 0f, 1f, 2f),
    DANCE(4f, 2f, 0f, 1f, 3f),
    VOCAL(-2f, 0f, 3f, 2f, 0f),
    BASS(5f, 3f, 0f, 0f, 0f),
    CUSTOM();

    /** Fits the preset curve to whatever band frequencies the device has. */
    fun levelsFor(centersHz: IntArray): IntArray = IntArray(centersHz.size) { i ->
        if (gainsDb.isEmpty()) return@IntArray 0
        val anchors = floatArrayOf(60f, 230f, 910f, 3600f, 14000f)
        val f = centersHz[i].toFloat()
        val db = when {
            f <= anchors.first() -> gainsDb.first()
            f >= anchors.last() -> gainsDb.last()
            else -> {
                val hi = anchors.indexOfFirst { it >= f }
                val t = (ln(f) - ln(anchors[hi - 1])) / (ln(anchors[hi]) - ln(anchors[hi - 1]))
                gainsDb[hi - 1] + t * (gainsDb[hi] - gainsDb[hi - 1])
            }
        }
        (db * 100).roundToInt()
    }
}

class EqualizerSettings(context: Context) {
    private val prefs = context.getSharedPreferences("equalizer", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit { putBoolean("enabled", value) }

    var preset: EqualizerPreset
        get() = EqualizerPreset.entries.getOrElse(prefs.getInt("preset", 0)) { EqualizerPreset.FLAT }
        set(value) = prefs.edit { putInt("preset", value.ordinal) }

    var levels: IntArray
        get() = prefs.getString("levels", "").orEmpty()
            .split(",").mapNotNull { it.toIntOrNull() }.toIntArray()
        set(value) = prefs.edit { putString("levels", value.joinToString(",")) }

    /** 0..100 */
    var bass: Int
        get() = prefs.getInt("bass", 0)
        set(value) = prefs.edit { putInt("bass", value) }

    /** 0..100 */
    var virtualizer: Int
        get() = prefs.getInt("virtualizer", 0)
        set(value) = prefs.edit { putInt("virtualizer", value) }
}

/**
 * Owns the audio effects of the player's audio session. When the equalizer is
 * switched off every effect is released, so the audio is left untouched.
 */
object EqualizerManager {
    private const val RAMP_STEPS = 8
    private const val RAMP_STEP_MS = 15L

    private val handler = Handler(Looper.getMainLooper())
    private var sessionId = 0
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var applied = IntArray(0)

    fun deviceInfo(context: Context): EqualizerInfo? {
        return try {
            val audioManager = context.getSystemService(AudioManager::class.java)
            val probe = Equalizer(0, audioManager.generateAudioSessionId())
            try {
                val centers = IntArray(probe.numberOfBands.toInt()) {
                    probe.getCenterFreq(it.toShort()) / 1000
                }
                EqualizerInfo(centers, probe.bandLevelRange[0].toInt(), probe.bandLevelRange[1].toInt())
            } finally {
                probe.release()
            }
        } catch (e: Exception) {
            logE(e)
            null
        }
    }

    /** @return true when our equalizer is processing this session. */
    @Synchronized
    fun attach(context: Context, audioSessionId: Int): Boolean {
        if (audioSessionId <= 0) return false
        if (audioSessionId != sessionId) {
            release()
            sessionId = audioSessionId
        }
        return apply(context)
    }

    /** Applies the saved settings to the attached session. */
    @Synchronized
    fun apply(context: Context): Boolean {
        handler.removeCallbacksAndMessages(null)
        val settings = EqualizerSettings(context)
        if (!settings.enabled) {
            rampTo(IntArray(applied.size)) { releaseEffects() }
            return false
        }
        if (sessionId <= 0) return false
        return try {
            val eq = equalizer ?: Equalizer(0, sessionId).also {
                equalizer = it
                applied = IntArray(it.numberOfBands.toInt())
                applied.indices.forEach { band -> it.setBandLevel(band.toShort(), 0) }
            }
            eq.enabled = true
            applyBassBoost(settings.bass)
            applyVirtualizer(settings.virtualizer)
            rampTo(targetLevels(eq, settings))
            true
        } catch (e: Exception) {
            logE(e)
            releaseEffects()
            false
        }
    }

    @Synchronized
    fun release() {
        handler.removeCallbacksAndMessages(null)
        releaseEffects()
    }

    /**
     * Band levels to send to the device. The bass knob also lifts the low bands,
     * so it is audible where the system bass boost does nothing. Then all bands
     * are lowered by the largest boost, which leaves headroom against clipping.
     */
    private fun targetLevels(eq: Equalizer, settings: EqualizerSettings): IntArray {
        val saved = settings.levels
        val bass = settings.bass
        val wanted = IntArray(applied.size) { band ->
            val hz = eq.getCenterFreq(band.toShort()) / 1000
            val weight = when {
                hz <= 100 -> 1f
                hz <= 350 -> 0.7f
                else -> 0f
            }
            saved.getOrElse(band) { 0 } + (bass * 6 * weight).roundToInt()
        }
        val headroom = maxOf(0, wanted.maxOrNull() ?: 0) + bass * 3 / 2
        val min = eq.bandLevelRange[0].toInt()
        val max = eq.bandLevelRange[1].toInt()
        return IntArray(wanted.size) { (wanted[it] - headroom).coerceIn(min, max) }
    }

    private fun applyBassBoost(value: Int) {
        if (value == 0) {
            bassBoost?.release()
            bassBoost = null
            return
        }
        try {
            val effect = bassBoost ?: BassBoost(0, sessionId).also { bassBoost = it }
            // Capped at 60% so small speakers do not rattle
            if (effect.strengthSupported) effect.setStrength((value * 6).toShort())
            effect.enabled = true
        } catch (e: Exception) {
            logE(e)
        }
    }

    @Suppress("DEPRECATION")
    private fun applyVirtualizer(value: Int) {
        if (value == 0) {
            virtualizer?.release()
            virtualizer = null
            return
        }
        try {
            val effect = virtualizer ?: Virtualizer(0, sessionId).also { virtualizer = it }
            if (effect.strengthSupported) effect.setStrength((value * 8).toShort())
            effect.enabled = true
        } catch (e: Exception) {
            logE(e)
        }
    }

    /** Moves the bands in small steps to avoid audible clicks. */
    private fun rampTo(target: IntArray, onEnd: () -> Unit = {}) {
        val eq = equalizer ?: return
        if (target.size != applied.size) return
        val start = applied.copyOf()
        fun step(n: Int) {
            synchronized(this) {
                if (equalizer !== eq) return
                try {
                    for (band in target.indices) {
                        val level = start[band] + (target[band] - start[band]) * n / RAMP_STEPS
                        eq.setBandLevel(band.toShort(), level.toShort())
                        applied[band] = level
                    }
                } catch (e: Exception) {
                    logE(e)
                }
                if (n < RAMP_STEPS) {
                    handler.postDelayed({ step(n + 1) }, RAMP_STEP_MS)
                } else {
                    onEnd()
                }
            }
        }
        step(1)
    }

    private fun releaseEffects() {
        equalizer?.release()
        bassBoost?.release()
        virtualizer?.release()
        equalizer = null
        bassBoost = null
        virtualizer = null
        applied = IntArray(0)
    }
}
