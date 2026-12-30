package com.exory550.player.equalizer

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/** Where the sound goes, for settings that differ between speaker and headphones. */
enum class OutputProfile {
    SPEAKER, WIRED, BLUETOOTH;

    companion object {
        fun current(context: Context): OutputProfile {
            val types = context.getSystemService(AudioManager::class.java)
                .getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .map { it.type }
            val bluetooth = listOf(
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER
            )
            val wired = listOf(
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_USB_HEADSET
            )
            return when {
                types.any { it in bluetooth } -> BLUETOOTH
                types.any { it in wired } -> WIRED
                else -> SPEAKER
            }
        }
    }
}
