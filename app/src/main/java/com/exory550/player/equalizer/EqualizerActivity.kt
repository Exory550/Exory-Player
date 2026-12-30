package com.exory550.player.equalizer

import android.content.Intent
import android.content.res.ColorStateList
import android.media.audiofx.AudioEffect
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.exory550.themehelper.util.ToolbarContentTintHelper
import com.exory550.player.R
import com.exory550.player.activities.base.AbsThemeActivity
import com.exory550.player.databinding.ActivityEqualizerBinding
import com.exory550.player.extensions.accentColor
import com.exory550.player.extensions.drawAboveSystemBars
import com.exory550.player.helper.MusicPlayerRemote
import com.exory550.player.util.PreferenceUtil
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

class EqualizerActivity : AbsThemeActivity() {
    private companion object {
        /** Slider range in millibels: -12 to +12 dB. */
        const val LIMIT = 1200
    }

    private lateinit var binding: ActivityEqualizerBinding
    private lateinit var settings: EqualizerSettings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEqualizerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        ToolbarContentTintHelper.colorBackButton(binding.toolbar)
        binding.container.drawAboveSystemBars()
        settings = EqualizerSettings(this)

        if (settings.levels.size != SoundEngine.BANDS_HZ.size) {
            settings.levels = settings.preset.levels()
        }
        EqualizerManager.update(this)

        setUpSwitch()
        setUpPresets()
        setUpChoices(binding.visualizerShapes, R.array.visualizer_shapes, settings.visualizerShape) {
            settings.visualizerShape = it
        }
        setUpChoices(binding.visualizerColors, R.array.visualizer_colors, settings.visualizerColor) {
            settings.visualizerColor = it
        }

        binding.crossfadeWarning.isVisible = PreferenceUtil.crossFadeDuration > 0
        binding.bands.setBands(SoundEngine.BANDS_HZ, settings.levels, LIMIT)
        binding.bands.onLevelsChanged = {
            settings.levels = it
            settings.preset = EqualizerPreset.CUSTOM
            checkPresetChip()
            EqualizerManager.update(this)
        }

        binding.bass.value = settings.bass
        binding.bass.onValueChanged = {
            settings.bass = it
            EqualizerManager.update(this)
        }
        binding.virtualizer.value = settings.virtualizer
        binding.virtualizer.onValueChanged = {
            settings.virtualizer = it
            EqualizerManager.update(this)
        }
        binding.volume.value = settings.volume
        binding.volume.onValueChanged = {
            settings.volume = it
            EqualizerManager.update(this)
        }

        updateEnabledState()
    }

    private fun tintSwitch(view: SwitchCompat) {
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val accent = accentColor()
        view.thumbTintList = ColorStateList(states, intArrayOf(accent, 0xFFBDBDBD.toInt()))
        view.trackTintList = ColorStateList(
            states,
            intArrayOf(ColorUtils.setAlphaComponent(accent, 110), 0x66888888)
        )
    }

    private fun setUpSwitch() {
        tintSwitch(binding.enable)
        tintSwitch(binding.showVisualizer)
        binding.showVisualizer.isChecked = settings.visualizer
        binding.showVisualizer.setOnCheckedChangeListener { _, checked ->
            settings.visualizer = checked
        }
        binding.enable.isChecked = settings.enabled
        binding.enable.setOnCheckedChangeListener { _, checked ->
            settings.enabled = checked
            EqualizerManager.update(this)
            updateEnabledState()
            // Keeps external equalizers from processing the same sound twice
            notifyExternalEffects(
                if (checked) {
                    AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION
                } else {
                    AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION
                }
            )
        }
    }

    private fun notifyExternalEffects(action: String) {
        val sessionId = MusicPlayerRemote.audioSessionId
        if (sessionId <= 0) return
        sendBroadcast(
            Intent(action)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        )
    }

    private fun createChip(label: String): Chip {
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val accent = accentColor()
        val chip = Chip(this)
        chip.id = View.generateViewId()
        chip.text = label
        chip.isCheckable = true
        chip.isCheckedIconVisible = false
        chip.chipBackgroundColor = ColorStateList(
            states,
            intArrayOf(ColorUtils.setAlphaComponent(accent, 90), 0x00000000)
        )
        chip.chipStrokeColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 140))
        chip.chipStrokeWidth = resources.displayMetrics.density
        return chip
    }

    private fun setUpChoices(
        group: ChipGroup,
        namesId: Int,
        selected: Int,
        onSelected: (Int) -> Unit
    ) {
        resources.getStringArray(namesId).forEachIndexed { index, name ->
            val chip = createChip(name)
            chip.setOnClickListener { onSelected(index) }
            group.addView(chip)
            if (index == selected) group.check(chip.id)
        }
    }

    private fun setUpPresets() {
        val names = resources.getStringArray(R.array.equalizer_presets)
        EqualizerPreset.entries.forEach { preset ->
            val chip = createChip(names[preset.ordinal])
            chip.tag = preset
            chip.setOnClickListener {
                settings.preset = preset
                if (preset != EqualizerPreset.CUSTOM) {
                    settings.levels = preset.levels()
                    binding.bands.setBands(SoundEngine.BANDS_HZ, settings.levels, LIMIT)
                    EqualizerManager.update(this)
                }
                checkPresetChip()
            }
            binding.presets.addView(chip)
        }
        checkPresetChip()
    }

    private fun checkPresetChip() {
        val chip = binding.presets.findViewWithTag<Chip>(settings.preset) ?: return
        binding.presets.check(chip.id)
    }

    private fun updateEnabledState() {
        val enabled = settings.enabled
        val views = listOf(binding.bands, binding.bass, binding.virtualizer, binding.volume) +
                (0 until binding.presets.childCount).map { binding.presets.getChildAt(it) }
        views.forEach {
            it.isEnabled = enabled
            it.alpha = if (enabled) 1f else 0.4f
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
