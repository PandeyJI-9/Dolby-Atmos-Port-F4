/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.domain.models

enum class BandMode(val value: String, val displayName: String, val bandCount: Int) {
    TEN_BAND("10", "10 Bands", 10),
    FIFTEEN_BAND("15", "15 Bands", 15),
    TWENTY_BAND("20", "20 Bands", 20);
    
    companion object {
        fun fromValue(value: String): BandMode {
            return values().find { it.value == value } ?: TEN_BAND
        }
    }
}

data class DolbyProfile(
    val id: Int,
    val nameResId: Int
)

data class DolbySettings(
    val enabled: Boolean = true,
    val currentProfile: Int = 0,
    val bassEnhancerEnabled: Boolean = false,
    val volumeLevelerEnabled: Boolean = false,
    val volumeLevelerAmount: Int = 7,
    val keepAliveEnabled: Boolean = true,
    val bandMode: BandMode = BandMode.TEN_BAND,
    val engineAvailable: Boolean = true
)

data class BackgroundStatus(
    val notificationsAllowed: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val controllerRunning: Boolean = false,
    val keepAliveEnabled: Boolean = true
) {
    val needsAttention: Boolean
        get() = !notificationsAllowed || (keepAliveEnabled && !controllerRunning)
}

data class ProfileSettings(
    val profile: Int,
    val ieqPreset: Int = 0,
    val headphoneVirtualizerEnabled: Boolean = false,
    val speakerVirtualizerEnabled: Boolean = false,
    val stereoWideningAmount: Int = 32,
    val dialogueEnhancerEnabled: Boolean = false,
    val dialogueEnhancerAmount: Int = 6,
    val bassLevel: Int = 0,
    val midLevel: Int = 0,
    val trebleLevel: Int = 0,
    val bassCurve: Int = 0,
    val subBassLevel: Int = 0,
    val midBassLevel: Int = 0,
    val upperBassLevel: Int = 0
)

/**
 * Result of a live Tuning Lab probe. [supported] maps raw DAP parameter IDs to
 * their current/applied values. Only IDs the HAL actually accepted are listed.
 */
data class DapLabState(
    val supported: Map<Int, Int> = emptyMap(),
    val probing: Boolean = false,
    val error: String? = null
)

data class EqualizerPreset(
    val name: String,
    val bandGains: List<BandGain>,
    val isUserDefined: Boolean = false,
    val isCustom: Boolean = false,
    val bandMode: BandMode = BandMode.TEN_BAND
)

data class BandGain(
    val frequency: Int,
    val gain: Int = 0
)

sealed class DolbyUiState {
    object Loading : DolbyUiState()
    data class Success(
        val settings: DolbySettings,
        val profileSettings: ProfileSettings,
        val currentPresetName: String,
        val isOnSpeaker: Boolean
    ) : DolbyUiState()
    data class Error(val message: String) : DolbyUiState()
}

sealed class EqualizerUiState {
    object Loading : EqualizerUiState()
    data class Success(
        val presets: List<EqualizerPreset>,
        val currentPreset: EqualizerPreset,
        val bandGains: List<BandGain>,
        val bandMode: BandMode
    ) : EqualizerUiState()
    data class Error(val message: String) : EqualizerUiState()
}
