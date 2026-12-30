package com.exory550.player.equalizer

import android.content.Intent
import android.content.res.ColorStateList
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.media.AudioDeviceCallback
import android.media.audiofx.AudioEffect
import android.os.Bundle
import android.text.InputFilter
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout
import android.widget.EditText
import androidx.appcompat.widget.SwitchCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.exory550.themehelper.util.ToolbarContentTintHelper
import com.exory550.player.R
import com.exory550.player.activities.base.AbsThemeActivity
import com.exory550.player.databinding.ActivityEqualizerBinding
import com.exory550.player.extensions.accentColor
import com.exory550.player.extensions.accentOutlineColor
import com.exory550.player.extensions.drawAboveSystemBars
import com.exory550.player.helper.MusicPlayerRemote
import com.exory550.player.util.PreferenceUtil
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class EqualizerActivity : AbsThemeActivity() {
    private companion object {
        /** Slider range in millibels: -12 to +12 dB. */
        const val LIMIT = 1200
    }

    private lateinit var binding: ActivityEqualizerBinding
    private lateinit var settings: EqualizerSettings
    private lateinit var shownOutput: OutputProfile

    // Shows the other output's settings when headphones are plugged or unplugged
    private val outputWatcher = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()

        private fun refresh() {
            if (settings.perOutput && OutputProfile.current(this@EqualizerActivity) != shownOutput) {
                recreate()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        getSystemService(AudioManager::class.java)
            .registerAudioDeviceCallback(outputWatcher, null)
    }

    override fun onStop() {
        getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(outputWatcher)
        super.onStop()
    }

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
        setUpOutput()
        setUpPresets()
        binding.savePreset.accentOutlineColor()
        binding.savePreset.setOnClickListener { askPresetName() }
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
            settings.userPreset = ""
            checkPresetChip()
            EqualizerManager.update(this)
        }

        binding.bass.value = settings.bass
        binding.bass.onValueChanged = {
            settings.bass = it
            leaveUserPreset()
            EqualizerManager.update(this)
        }
        binding.virtualizer.value = settings.virtualizer
        binding.virtualizer.onValueChanged = {
            settings.virtualizer = it
            leaveUserPreset()
            EqualizerManager.update(this)
        }
        binding.volume.value = settings.volume
        binding.volume.onValueChanged = {
            settings.volume = it
            leaveUserPreset()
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

    private fun setUpOutput() {
        shownOutput = OutputProfile.current(this)
        tintSwitch(binding.perOutput)
        binding.perOutput.isChecked = settings.perOutput
        showOutputName()
        binding.perOutput.setOnCheckedChangeListener { _, checked ->
            settings.perOutput = checked
            showOutputName()
            EqualizerManager.update(this)
        }
    }

    private fun showOutputName() {
        val names = resources.getStringArray(R.array.equalizer_outputs)
        binding.outputName.isVisible = settings.perOutput
        binding.outputName.text =
            getString(R.string.equalizer_editing, names[shownOutput.ordinal])
    }

    private fun setUpPresets() {
        binding.presets.removeAllViews()
        val names = resources.getStringArray(R.array.equalizer_presets)
        EqualizerPreset.entries.forEach { preset ->
            val chip = createChip(names[preset.ordinal])
            chip.tag = preset
            chip.setOnClickListener {
                settings.preset = preset
                settings.userPreset = ""
                if (preset != EqualizerPreset.CUSTOM) {
                    settings.levels = preset.levels()
                    binding.bands.setBands(SoundEngine.BANDS_HZ, settings.levels, LIMIT)
                    EqualizerManager.update(this)
                }
                checkPresetChip()
            }
            binding.presets.addView(chip)
        }
        settings.userPresets.forEach { saved ->
            val chip = createChip(saved.name)
            chip.tag = userTag(saved.name)
            chip.setOnClickListener { apply(saved) }
            chip.setOnLongClickListener {
                askDelete(saved.name)
                true
            }
            binding.presets.addView(chip)
        }
        checkPresetChip()
    }

    private fun userTag(name: String) = "user:$name"

    private fun apply(saved: UserPreset) {
        settings.preset = EqualizerPreset.CUSTOM
        settings.userPreset = saved.name
        settings.levels = saved.levels
        settings.bass = saved.bass
        settings.virtualizer = saved.virtualizer
        settings.volume = saved.volume
        binding.bands.setBands(SoundEngine.BANDS_HZ, saved.levels, LIMIT)
        binding.bass.value = saved.bass
        binding.virtualizer.value = saved.virtualizer
        binding.volume.value = saved.volume
        EqualizerManager.update(this)
        checkPresetChip()
    }

    private fun leaveUserPreset() {
        if (settings.userPreset.isEmpty()) return
        settings.userPreset = ""
        checkPresetChip()
    }

    private fun askPresetName() {
        val input = EditText(this)
        input.setSingleLine()
        input.filters = arrayOf(InputFilter.LengthFilter(24))
        input.setHint(R.string.equalizer_preset_name)
        input.setText(settings.userPreset)
        val frame = FrameLayout(this)
        val padding = (20 * resources.displayMetrics.density).toInt()
        frame.setPadding(padding, 0, padding, 0)
        frame.addView(input)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.equalizer_save_preset)
            .setView(frame)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) save(name)
            }
            .show()
    }

    private fun save(name: String) {
        val saved = UserPreset(
            name, settings.levels, settings.bass, settings.virtualizer, settings.volume
        )
        // Saving under an existing name replaces that preset
        settings.userPresets = settings.userPresets.filter { it.name != name } + saved
        settings.preset = EqualizerPreset.CUSTOM
        settings.userPreset = name
        setUpPresets()
        updateEnabledState()
    }

    private fun askDelete(name: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.equalizer_delete_preset, name))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                settings.userPresets = settings.userPresets.filter { it.name != name }
                if (settings.userPreset == name) settings.userPreset = ""
                setUpPresets()
                updateEnabledState()
            }
            .show()
    }

    private fun checkPresetChip() {
        val saved = binding.presets.findViewWithTag<Chip>(userTag(settings.userPreset))
        val chip = if (settings.preset == EqualizerPreset.CUSTOM && saved != null) {
            saved
        } else {
            binding.presets.findViewWithTag<Chip>(settings.preset)
        } ?: return
        binding.presets.check(chip.id)
    }

    private fun updateEnabledState() {
        val enabled = settings.enabled
        val views = listOf(
            binding.bands, binding.bass, binding.virtualizer, binding.volume, binding.savePreset
        ) +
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
