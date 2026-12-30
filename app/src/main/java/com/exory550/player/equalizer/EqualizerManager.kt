package com.exory550.player.equalizer

import android.content.Context
import androidx.core.content.edit

/** Gains in dB at 31, 62, 125, 250, 500 Hz, 1, 2, 4, 8 and 16 kHz. */
enum class EqualizerPreset(vararg val gainsDb: Int) {
    FLAT(0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
    ROCK(4, 4, 3, 1, -1, -1, 1, 3, 4, 4),
    POP(-1, 0, 1, 3, 4, 3, 1, 0, -1, -1),
    COUNTRY(2, 2, 1, 0, 0, 1, 2, 3, 3, 2),
    JAZZ(3, 3, 2, 1, -1, -1, 0, 1, 2, 3),
    CLASSICAL(3, 2, 1, 0, 0, 0, 0, 1, 2, 3),
    DANCE(6, 5, 3, 0, -1, 0, 1, 3, 4, 3),
    DJ(4, 5, 5, 6, 1, 2, 3, 5, 4, 2),
    VOCAL(-3, -2, -1, 1, 3, 4, 4, 2, 0, -1),
    BASS(7, 6, 5, 3, 1, 0, 0, 0, 0, 0),
    CUSTOM();

    /** Levels in millibels (100 mB = 1 dB), one per band. */
    fun levels(): IntArray =
        IntArray(SoundEngine.BANDS_HZ.size) { (gainsDb.getOrNull(it) ?: 0) * 100 }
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

    /** Spectrum bars on the player screen. Works with the equalizer off too. */
    var visualizer: Boolean
        get() = prefs.getBoolean("visualizer", true)
        set(value) = prefs.edit { putBoolean("visualizer", value) }

    var visualizerShape: Int
        get() = prefs.getInt("visualizer_shape", 0)
        set(value) = prefs.edit { putInt("visualizer_shape", value) }

    var visualizerColor: Int
        get() = prefs.getInt("visualizer_color", 0)
        set(value) = prefs.edit { putInt("visualizer_color", value) }

    /** 0..100 */
    var bass: Int
        get() = prefs.getInt("bass", 0)
        set(value) = prefs.edit { putInt("bass", value) }

    /** 0..100 */
    var volume: Int
        get() = prefs.getInt("volume", 0)
        set(value) = prefs.edit { putInt("volume", value) }

    /** 0..100 */
    var virtualizer: Int
        get() = prefs.getInt("virtualizer", 0)
        set(value) = prefs.edit { putInt("virtualizer", value) }
}

/** Hands the saved settings to the audio thread. */
object EqualizerManager {
    @Volatile
    var params = SoundParams()
        private set

    fun update(context: Context) {
        val settings = EqualizerSettings(context)
        val levels = settings.levels
        params = SoundParams(
            enabled = settings.enabled,
            gainsDb = FloatArray(SoundEngine.BANDS_HZ.size) { levels.getOrElse(it) { 0 } / 100f },
            bass = settings.bass / 100f,
            virtualizer = settings.virtualizer / 100f,
            volume = settings.volume / 100f
        )
    }
}
