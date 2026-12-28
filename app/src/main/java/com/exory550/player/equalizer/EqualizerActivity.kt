package com.exory550.player.equalizer

import android.content.Intent
import android.content.res.ColorStateList
import android.media.audiofx.AudioEffect
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.exory550.themehelper.util.ToolbarContentTintHelper
import com.exory550.player.R
import com.exory550.player.activities.base.AbsThemeActivity
import com.exory550.player.databinding.ActivityEqualizerBinding
import com.exory550.player.extensions.accentColor
import com.exory550.player.extensions.drawAboveSystemBars
import com.exory550.player.helper.MusicPlayerRemote
import com.google.android.material.chip.Chip

class EqualizerActivity : AbsThemeActivity() {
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

        val info = EqualizerManager.deviceInfo(this)
        if (info == null) {
            binding.unsupported.isVisible = true
            binding.content.isVisible = false
            return
        }
        if (settings.levels.size != info.centersHz.size) {
            settings.levels = settings.preset.levelsFor(info.centersHz)
        }
        val limit = minOf(1000, info.maxLevel, -info.minLevel)

        setUpSwitch()
        setUpPresets(info, limit)

        binding.bands.setBands(info.centersHz, settings.levels, limit)
        binding.bands.onLevelsChanged = {
            settings.levels = it
            settings.preset = EqualizerPreset.CUSTOM
            checkPresetChip()
            EqualizerManager.apply(this)
        }

        binding.bass.value = settings.bass
        binding.bass.onValueChanged = {
            settings.bass = it
            EqualizerManager.apply(this)
        }
        binding.virtualizer.value = settings.virtualizer
        binding.virtualizer.onValueChanged = {
            settings.virtualizer = it
            EqualizerManager.apply(this)
        }

        updateEnabledState()
        if (settings.enabled) attach()
    }

    private fun setUpSwitch() {
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val accent = accentColor()
        binding.enable.thumbTintList = ColorStateList(states, intArrayOf(accent, 0xFFBDBDBD.toInt()))
        binding.enable.trackTintList = ColorStateList(
            states,
            intArrayOf(ColorUtils.setAlphaComponent(accent, 110), 0x66888888)
        )
        binding.enable.isChecked = settings.enabled
        binding.enable.setOnCheckedChangeListener { _, checked ->
            settings.enabled = checked
            updateEnabledState()
            if (checked) {
                attach()
            } else {
                EqualizerManager.apply(this)
                notifyExternalEffects(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            }
        }
    }

    private fun attach() {
        val sessionId = MusicPlayerRemote.audioSessionId
        if (sessionId > 0 && EqualizerManager.attach(this, sessionId)) {
            // Stops external equalizers so the sound is not processed twice
            notifyExternalEffects(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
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

    private fun setUpPresets(info: EqualizerInfo, limit: Int) {
        val names = resources.getStringArray(R.array.equalizer_presets)
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val accent = accentColor()
        EqualizerPreset.entries.forEach { preset ->
            val chip = Chip(this)
            chip.id = View.generateViewId()
            chip.tag = preset
            chip.text = names[preset.ordinal]
            chip.isCheckable = true
            chip.isCheckedIconVisible = false
            chip.chipBackgroundColor = ColorStateList(
                states,
                intArrayOf(ColorUtils.setAlphaComponent(accent, 90), 0x00000000)
            )
            chip.chipStrokeColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 140))
            chip.chipStrokeWidth = resources.displayMetrics.density
            chip.setOnClickListener {
                settings.preset = preset
                if (preset != EqualizerPreset.CUSTOM) {
                    settings.levels = preset.levelsFor(info.centersHz)
                    binding.bands.setBands(info.centersHz, settings.levels, limit)
                    EqualizerManager.apply(this)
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
        val views = listOf(binding.bands, binding.bass, binding.virtualizer) +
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
