/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.utils

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * Best-effort media output route detection for a normal (non-privileged) app.
 *
 * Android 17 protects getDevicesForAttributes() with a signature permission,
 * so the old reflection call fails for a standalone APK. The privileged path is
 * still used when the app is installed as a privileged system app; otherwise we
 * fall back to public AudioManager flags and the connected output list.
 */
object AudioRouteHelper {

    private const val PRIVILEGED_ROUTING_PERMISSION =
        "android.permission.MODIFY_AUDIO_ROUTING"

    private val ATTRIBUTES_MEDIA = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val BLUETOOTH_TYPES = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO
    )

    private val WIRED_TYPES = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY
    )

    private val EXTERNAL_TYPES = BLUETOOTH_TYPES + WIRED_TYPES + setOf(
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_HEARING_AID,
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_HDMI_EARC,
        AudioDeviceInfo.TYPE_DOCK,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_AUX_LINE
    )

    fun getActiveOutputDevice(context: Context, audioManager: AudioManager): AudioDeviceInfo? {
        val outputs = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.isSink }
        }.getOrDefault(emptyList())

        if (outputs.isEmpty()) return null

        privilegedOutputDevice(context, audioManager, outputs)?.let { return it }
        return heuristicOutputDevice(audioManager, outputs)
    }

    fun isOnSpeaker(context: Context, audioManager: AudioManager): Boolean {
        val active = getActiveOutputDevice(context, audioManager)
        if (active != null) {
            return active.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        }
        return runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .any { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        }.getOrDefault(false)
    }

    private fun privilegedOutputDevice(
        context: Context,
        audioManager: AudioManager,
        outputs: List<AudioDeviceInfo>
    ): AudioDeviceInfo? {
        if (context.checkSelfPermission(PRIVILEGED_ROUTING_PERMISSION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }

        return try {
            val method = audioManager.javaClass.getMethod(
                "getDevicesForAttributes",
                AudioAttributes::class.java
            )
            val routed = (method.invoke(audioManager, ATTRIBUTES_MEDIA) as? List<*>)
                ?.firstOrNull() ?: return null
            val type = routed.javaClass.getMethod("getType").invoke(routed) as? Int
                ?: return null
            val address = (routed.javaClass.getMethod("getAddress").invoke(routed) as? String)
                .orEmpty()

            outputs.firstOrNull { device ->
                device.type == type &&
                    (address.isEmpty() || device.address == address)
            } ?: outputs.firstOrNull { it.type == type }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun heuristicOutputDevice(
        audioManager: AudioManager,
        outputs: List<AudioDeviceInfo>
    ): AudioDeviceInfo? {
        if (runCatching { audioManager.isBluetoothA2dpOn }.getOrDefault(false)) {
            outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
                ?.let { return it }
        }

        if (runCatching { audioManager.isBluetoothScoOn }.getOrDefault(false)) {
            outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
                ?.let { return it }
        }

        if (runCatching { audioManager.isWiredHeadsetOn }.getOrDefault(false)) {
            outputs.firstOrNull { it.type in WIRED_TYPES }?.let { return it }
        }

        // BLE, USB, HDMI and dock outputs do not have a reliable public
        // "active" flag. If one is connected, prefer it over the built-in
        // speaker; this is the best non-privileged approximation available.
        outputs.firstOrNull {
            it.type in EXTERNAL_TYPES && it.type !in BLUETOOTH_TYPES
        }?.let { return it }

        // Some Android 17 builds deny the deprecated A2DP/SCO flags to normal
        // apps. A connected Bluetooth sink is still a better guess than the
        // built-in speaker, so use it as the final external fallback.
        outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
            ?.let { return it }
        outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            ?.let { return it }

        outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            ?.let { return it }

        return outputs.firstOrNull()
    }
}
