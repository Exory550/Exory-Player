package com.exory550.player.equalizer

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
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

class EqualizerSettings(private val context: Context) {
    private companion object {
        /** Sound settings that can differ per output. */
        val SOUND_KEYS = listOf("preset", "user_preset", "levels", "bass", "volume", "virtualizer")
    }

    private val prefs = context.getSharedPreferences("equalizer", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit { putBoolean("enabled", value) }

    /** Separate sound settings for speaker, wired headphones and Bluetooth. */
    var perOutput: Boolean
        get() = prefs.getBoolean("per_output", false)
        set(value) {
            if (value == perOutput) return
            // Turning it on starts every output from the current sound, turning
            // it off keeps the sound that is in use right now.
            val number = listOf("preset", "bass", "volume", "virtualizer")
            val current = SOUND_KEYS.associateWith { key ->
                if (key in number) getInt(key).toString() else getText(key)
            }
            prefs.edit {
                putBoolean("per_output", value)
                OutputProfile.entries.forEach { output ->
                    SOUND_KEYS.forEach { remove("${output.name}_$it") }
                }
                if (!value) {
                    current.forEach { (key, text) ->
                        if (key in number) putInt(key, text.toInt()) else putString(key, text)
                    }
                }
            }
        }

    private fun ownKey(key: String) =
        if (perOutput) "${OutputProfile.current(context).name}_$key" else key

    private fun getInt(key: String): Int {
        val own = ownKey(key)
        return prefs.getInt(if (prefs.contains(own)) own else key, 0)
    }

    private fun getText(key: String): String {
        val own = ownKey(key)
        return prefs.getString(if (prefs.contains(own)) own else key, "").orEmpty()
    }

    private fun putInt(key: String, value: Int): Unit = prefs.edit { putInt(ownKey(key), value) }

    private fun putText(key: String, value: String): Unit = prefs.edit { putString(ownKey(key), value) }

    var preset: EqualizerPreset
        get() = EqualizerPreset.entries.getOrElse(getInt("preset")) { EqualizerPreset.FLAT }
        set(value) = putInt("preset", value.ordinal)

    /** Name of the saved preset in use, or empty. */
    var userPreset: String
        get() = getText("user_preset")
        set(value) = putText("user_preset", value)

    var userPresets: List<UserPreset>
        get() = UserPreset.fromJson(prefs.getString("user_presets", "[]").orEmpty())
        set(value) = prefs.edit { putString("user_presets", UserPreset.toJson(value)) }

    var levels: IntArray
        get() = getText("levels")
            .split(",").mapNotNull { it.toIntOrNull() }.toIntArray()
        set(value) = putText("levels", value.joinToString(","))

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
        get() = getInt("bass")
        set(value) = putInt("bass", value)

    /** 0..100 */
    var volume: Int
        get() = getInt("volume")
        set(value) = putInt("volume", value)

    /** 0..100 */
    var virtualizer: Int
        get() = getInt("virtualizer")
        set(value) = putInt("virtualizer", value)
}

/** Hands the saved settings to the audio thread. */
object EqualizerManager {
    @Volatile
    var params = SoundParams()
        private set

    private var watching = false

    /** Reapplies the settings when headphones or Bluetooth come and go. */
    private fun watchOutputs(context: Context) {
        if (watching) return
        watching = true
        context.getSystemService(AudioManager::class.java).registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                    update(context)
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                    update(context)
                }
            },
            Handler(Looper.getMainLooper())
        )
    }

    fun update(context: Context) {
        watchOutputs(context.applicationContext)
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
