/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.data

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.SystemClock
import org.lunaris.dolby.DolbyConstants
import org.lunaris.dolby.DolbyConstants.DsParam
import org.lunaris.dolby.R
import org.lunaris.dolby.audio.DolbyAudioEffect
import org.lunaris.dolby.domain.models.*
import org.lunaris.dolby.utils.AudioRouteHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class DolbyRepository(private val context: Context) : AutoCloseable {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var dolbyEffect = createDolbyEffect()
    private var lastEffectAttemptAt = 0L
    private var restoredProfileForEffect: Int? = null

    private val defaultPrefs = context.getSharedPreferences("dolby_prefs", Context.MODE_PRIVATE)
    private val presetsPrefs = context.getSharedPreferences(DolbyConstants.PREF_FILE_PRESETS, Context.MODE_PRIVATE)
    
    private val _isOnSpeaker = MutableStateFlow(checkIsOnSpeaker())
    val isOnSpeaker: StateFlow<Boolean> = _isOnSpeaker.asStateFlow()
    
    private val _currentProfile = MutableStateFlow(0)
    val currentProfile: StateFlow<Int> = _currentProfile.asStateFlow()

    val stereoWideningSupported = context.resources.getBoolean(R.bool.dolby_stereo_widening_supported)
    val volumeLevelerSupported = context.resources.getBoolean(R.bool.dolby_volume_leveler_supported)
    
    private var isReleased = false
    
    private var cachedPresets: List<EqualizerPreset>? = null
    private val presetCacheLock = Any()

    private val labSupport = mutableMapOf<Int, Boolean>()
    private val labSupportLock = Any()

    private fun createDolbyEffect(): DolbyAudioEffect {
        return try {
            DolbyAudioEffect(EFFECT_PRIORITY, audioSession = 0)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Failed to create Dolby effect: ${e.message}")
            DolbyAudioEffect(0, 0)
        }
    }

    /**
     * Re-open a DAP effect only when needed and rate-limit retries. Creating an
     * effect on every slider event is expensive and can fight with the service
     * process for effect control on HyperOS.
     */
    @Synchronized
    private fun checkEffect(): Boolean {
        if (isReleased) return false

        val effect = dolbyEffect
        if (effect.isAvailable && effect.hasControl()) return true

        val now = SystemClock.elapsedRealtime()
        if (now - lastEffectAttemptAt < EFFECT_RETRY_INTERVAL_MS) return false
        lastEffectAttemptAt = now

        DolbyConstants.dlog(TAG, "DAP control unavailable, reopening effect")
        effect.release()
        dolbyEffect = createDolbyEffect()
        restoredProfileForEffect = null
        return dolbyEffect.isAvailable && dolbyEffect.hasControl()
    }

    private fun readSavedProfile(): Int? {
        return defaultPrefs.getString(DolbyConstants.PREF_PROFILE, null)
            ?.toIntOrNull()
    }

    private fun readSavedGains(profile: Int): IntArray? {
        val raw = getProfilePrefs(profile).getString(DolbyConstants.PREF_PRESET, null) ?: return null
        val gains = raw.split(",").mapNotNull { it.trim().toIntOrNull() }
        return if (gains.size == 20) gains.toIntArray() else null
    }

    /**
     * Prefer the locally persisted curve. Direct-offload DAP is setter-only on
     * HyperOS 4 and returns zero-filled readback buffers; using those zeroes as
     * the base for bass/mid/treble changes would erase the user's equalizer.
     */
    private fun readGainsForUpdate(profile: Int): IntArray {
        readSavedGains(profile)?.let { return it.copyOf() }
        if (checkEffect()) {
            val gains = dolbyEffect.getDapParameter(DsParam.GEQ_BAND_GAINS, profile)
            if (gains.size == 20) return gains
        }
        return IntArray(20)
    }

    private fun restoreSavedProfileIfNeeded() {
        if (!dolbyEffect.isAvailable) return
        val savedProfile = readSavedProfile() ?: return
        if (restoredProfileForEffect == savedProfile) return
        restoredProfileForEffect = savedProfile
        if (dolbyEffect.profile != savedProfile) {
            dolbyEffect.profile = savedProfile
        }
        restoreProfilePreset(savedProfile)
        applyProfileSettings(savedProfile)
    }

    private fun isEffectReady(): Boolean = dolbyEffect.isAvailable && dolbyEffect.hasControl()

    private fun applyProfileSettings(profile: Int) {
        if (!dolbyEffect.isAvailable) return
        try {
            val prefs = getProfilePrefs(profile)

            // Only write settings the user has actually changed. This keeps the
            // stock HyperOS tuning untouched on first launch and after an
            // update, instead of silently applying app defaults to the DAP.
            if (prefs.contains(DolbyConstants.PREF_IEQ)) {
                val ieqPreset = prefs.getString(DolbyConstants.PREF_IEQ, "0")?.toIntOrNull() ?: 0
                dolbyEffect.setDapParameter(DsParam.IEQ_PRESET, ieqPreset, profile)
            }

            if (prefs.contains(DolbyConstants.PREF_HP_VIRTUALIZER)) {
                val hpVirtualizer = prefs.getBoolean(DolbyConstants.PREF_HP_VIRTUALIZER, false)
                dolbyEffect.setDapParameter(DsParam.HEADPHONE_VIRTUALIZER, hpVirtualizer, profile)
            }

            if (prefs.contains(DolbyConstants.PREF_SPK_VIRTUALIZER)) {
                val spkVirtualizer = prefs.getBoolean(DolbyConstants.PREF_SPK_VIRTUALIZER, false)
                dolbyEffect.setDapParameter(DsParam.SPEAKER_VIRTUALIZER, spkVirtualizer, profile)
            }

            if (stereoWideningSupported && prefs.contains(DolbyConstants.PREF_STEREO_WIDENING)) {
                val stereoWidening = prefs.getInt(DolbyConstants.PREF_STEREO_WIDENING, 32)
                dolbyEffect.setDapParameter(DsParam.STEREO_WIDENING_AMOUNT, stereoWidening, profile)
            }

            if (prefs.contains(DolbyConstants.PREF_DIALOGUE)) {
                val dialogueEnabled = prefs.getBoolean(DolbyConstants.PREF_DIALOGUE, false)
                dolbyEffect.setDapParameter(DsParam.DIALOGUE_ENHANCER_ENABLE, dialogueEnabled, profile)
            }

            if (prefs.contains(DolbyConstants.PREF_DIALOGUE_AMOUNT)) {
                val dialogueAmount = prefs.getInt(DolbyConstants.PREF_DIALOGUE_AMOUNT, 6)
                dolbyEffect.setDapParameter(DsParam.DIALOGUE_ENHANCER_AMOUNT, dialogueAmount, profile)
            }

            if (prefs.contains(DolbyConstants.PREF_BASS)) {
                val bassEnabled = prefs.getBoolean(DolbyConstants.PREF_BASS, false)
                dolbyEffect.setDapParameter(DsParam.BASS_ENHANCER_ENABLE, bassEnabled, profile)
            }

            if (volumeLevelerSupported && prefs.contains(DolbyConstants.PREF_VOLUME)) {
                val volumeLeveler = prefs.getBoolean(DolbyConstants.PREF_VOLUME, false)
                dolbyEffect.setDapParameter(DsParam.VOLUME_LEVELER_ENABLE, volumeLeveler, profile)
            }

            if (volumeLevelerSupported && prefs.contains(DolbyConstants.PREF_VOLUME_AMOUNT)) {
                runCatching {
                    val amount = prefs.getInt(
                        DolbyConstants.PREF_VOLUME_AMOUNT,
                        DolbyConstants.LEVELER_AMOUNT_DEFAULT
                    ).coerceIn(DolbyConstants.LEVELER_AMOUNT_MIN, DolbyConstants.LEVELER_AMOUNT_MAX)
                    dolbyEffect.setDapParameter(DsParam.VOLUME_LEVELER_AMOUNT, amount, profile)
                }.onFailure {
                    DolbyConstants.dlog(TAG, "Volume leveler amount (116) unsupported: ${it.message}")
                }
            }

            restoreLabParams(profile)

            DolbyConstants.dlog(TAG, "Restored saved settings for profile $profile")
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Failed to restore profile settings: ${e.message}")
        }
    }

    private var isCallActive = false

    fun setCallActive(active: Boolean) {
        if (isCallActive == active) return
        isCallActive = active
        if (active) {
            DolbyConstants.dlog(TAG, "Call active: completely bypassing Dolby effect for crystal-clear call audio")
            dolbyEffect.dsOn = false
        } else {
            DolbyConstants.dlog(TAG, "Call ended: restoring Dolby effect")
            applySavedState()
        }
    }

    fun applySavedState() {
        if (!checkEffect()) return
        val mode = audioManager.mode
        if (isCallActive || mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) {
            DolbyConstants.dlog(TAG, "Call in progress, keeping Dolby bypassed")
            dolbyEffect.dsOn = false
            return
        }
        val enabled = defaultPrefs.getBoolean(DolbyConstants.PREF_ENABLE, true)
        dolbyEffect.dsOn = enabled
        if (enabled) {
            restoreSavedProfileIfNeeded()
        }
    }

    private fun checkIsOnSpeaker(): Boolean =
        AudioRouteHelper.isOnSpeaker(context, audioManager)

    fun updateSpeakerState() {
        if (!isReleased) {
            _isOnSpeaker.value = checkIsOnSpeaker()
        }
    }

    fun isEffectAvailable(): Boolean = checkEffect()

    fun getDolbyEnabled(): Boolean {
        // HOS4's direct-offload DAP is effectively setter-only: a newly opened
        // AudioEffect can report enabled=false even while the service has the
        // effect active. The pref is the user's intent and is the reliable
        // source of truth for the UI.
        return defaultPrefs.getBoolean(DolbyConstants.PREF_ENABLE, true)
    }

    fun setDolbyEnabled(enabled: Boolean) {
        if (isReleased) return
        defaultPrefs.edit().putBoolean(DolbyConstants.PREF_ENABLE, enabled).apply()

        if (checkEffect()) {
            try {
                dolbyEffect.dsOn = enabled
                if (enabled) restoreSavedProfileIfNeeded()
                try {
                    android.provider.Settings.System.putInt(
                        context.contentResolver,
                        "dolby_open",
                        if (enabled) 1 else 0
                    )
                } catch (_: Exception) {}
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting Dolby enabled: ${e.message}")
            }
        }
    }

    fun getKeepAliveEnabled(): Boolean =
        defaultPrefs.getBoolean(DolbyConstants.PREF_KEEP_ALIVE, true)

    fun setKeepAliveEnabled(enabled: Boolean) {
        defaultPrefs.edit().putBoolean(DolbyConstants.PREF_KEEP_ALIVE, enabled).apply()
    }

    fun getCurrentProfile(): Int {
        readSavedProfile()?.let { return it }
        return if (checkEffect()) {
            try {
                dolbyEffect.profile
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error getting current profile: ${e.message}")
                0
            }
        } else {
            0
        }
    }

    fun setCurrentProfile(profile: Int) {
        if (isReleased) return
        defaultPrefs.edit().putString(DolbyConstants.PREF_PROFILE, profile.toString()).apply()
        _currentProfile.value = profile

        if (checkEffect()) {
            try {
                dolbyEffect.profile = profile
                restoreProfilePreset(profile)
                applyProfileSettings(profile)
                restoredProfileForEffect = profile
                DolbyConstants.dlog(TAG, "Profile set to: $profile")
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting current profile: ${e.message}")
            }
        }
    }

    private fun restoreProfilePreset(profile: Int) {
        try {
            val prefs = getProfilePrefs(profile)
            val savedPresetGains = prefs.getString(DolbyConstants.PREF_PRESET, null)
            
            if (savedPresetGains != null) {
                val gains = savedPresetGains.split(",").mapNotNull { it.toIntOrNull() }.toIntArray()
                if (gains.size == 20) {
                    dolbyEffect.setDapParameter(DsParam.GEQ_BAND_GAINS, gains, profile)
                    DolbyConstants.dlog(TAG, "Restored preset for profile $profile")
                }
            }
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Failed to restore preset for profile $profile: ${e.message}")
        }
    }

    fun verifyProfileSaved(profile: Int): Boolean {
        val prefs = defaultPrefs.getString(DolbyConstants.PREF_PROFILE, "0")?.toIntOrNull()
        val saved = prefs == profile
        DolbyConstants.dlog(TAG, "Profile verification: requested=$profile, saved=$prefs, match=$saved")
        return saved
    }

    private fun getProfilePrefs(profile: Int): SharedPreferences {
        return context.getSharedPreferences("profile_$profile", Context.MODE_PRIVATE)
    }

    fun getBandMode(): BandMode {
        val mode = defaultPrefs.getString(DolbyConstants.PREF_BAND_MODE, "10")
        return when (mode) {
            "10" -> BandMode.TEN_BAND
            "15" -> BandMode.FIFTEEN_BAND
            "20" -> BandMode.TWENTY_BAND
            else -> BandMode.TEN_BAND
        }
    }

    fun setBandMode(mode: BandMode) {
        defaultPrefs.edit().putString(DolbyConstants.PREF_BAND_MODE, mode.value).apply()
    }

    fun getBassEnhancerEnabled(profile: Int): Boolean {
        val prefs = getProfilePrefs(profile)
        if (prefs.contains(DolbyConstants.PREF_BASS)) {
            return prefs.getBoolean(DolbyConstants.PREF_BASS, false)
        }
        return try {
            dolbyEffect.getDapParameterBool(DsParam.BASS_ENHANCER_ENABLE, profile)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error getting bass enhancer: ${e.message}")
            false
        }
    }

    fun setBassEnhancerEnabled(profile: Int, enabled: Boolean) {
        if (isReleased) return
        
        try {
            checkEffect()
            dolbyEffect.setDapParameter(DsParam.BASS_ENHANCER_ENABLE, enabled, profile)
            getProfilePrefs(profile).edit().putBoolean(DolbyConstants.PREF_BASS, enabled).apply()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error setting bass enhancer: ${e.message}")
        }
    }

    fun getBassLevel(profile: Int): Int {
        val prefs = getProfilePrefs(profile)
        return prefs.getInt(DolbyConstants.PREF_BASS_LEVEL, 0)
    }

    fun getBassCurve(profile: Int): Int {
        val prefs = getProfilePrefs(profile)
        return prefs.getInt(DolbyConstants.PREF_BASS_CURVE, 0)
    }

    fun setBassCurve(profile: Int, curve: Int) {
        if (isReleased) return
        
        try {
            val prefs = getProfilePrefs(profile)
            val previousCurve = prefs.getInt(DolbyConstants.PREF_BASS_CURVE, 0)
            val level = prefs.getInt(DolbyConstants.PREF_BASS_LEVEL, 0)
            if (previousCurve == curve) return

            prefs.edit().putInt(DolbyConstants.PREF_BASS_CURVE, curve).apply()

            if (level <= 0) return
            checkEffect()
            val modifiedGains = readGainsForUpdate(profile)
            applyBassCurve(modifiedGains, level, previousCurve, -1)
            applyBassCurve(modifiedGains, level, curve, 1)
            dolbyEffect.setDapParameter(DsParam.GEQ_BAND_GAINS, modifiedGains, profile)
            
            val gainsString = modifiedGains.joinToString(",")
            prefs.edit().putString(DolbyConstants.PREF_PRESET, gainsString).apply()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error setting bass curve: ${e.message}")
            throw e
        }
    }

    private fun applyBassCurve(gains: IntArray, level: Int, curve: Int, direction: Int) {
        val weights = BASS_CURVES.getOrElse(curve) { BASS_CURVES[0] }
        val baseGain = level * BASS_GAIN_MULTIPLIER
        for (i in weights.indices) {
            if (i >= gains.size) break
            val weightedGain = (baseGain * weights[i] * direction).toInt()
            gains[i] = (gains[i] + weightedGain).coerceIn(-150, 150)
        }
    }

    fun setBassLevel(profile: Int, level: Int) {
        if (isReleased) return
        
        DolbyConstants.dlog(TAG, "setBassLevel: profile=$profile level=$level")

        if (level !in 0..100) {
            DolbyConstants.dlog(TAG, "setBassLevel: invalid level $level")
            throw IllegalArgumentException("Bass level must be between 0 and 100")
        }
        
        try {
            val prefs = getProfilePrefs(profile)
            val previousLevel = prefs.getInt(DolbyConstants.PREF_BASS_LEVEL, 0)
            
            prefs.edit().putInt(DolbyConstants.PREF_BASS_LEVEL, level).apply()
            
            setBassEnhancerEnabled(profile, level > 0)
            
            checkEffect()
            val modifiedGains = readGainsForUpdate(profile)
            
            val curve = prefs.getInt(DolbyConstants.PREF_BASS_CURVE, 0)
            if (previousLevel > 0) {
                applyBassCurve(modifiedGains, previousLevel, curve, -1)
            }

            if (level > 0) {
                applyBassCurve(modifiedGains, level, curve, 1)
            }
            dolbyEffect.setDapParameter(DsParam.GEQ_BAND_GAINS, modifiedGains, profile)
            
            val gainsString = modifiedGains.joinToString(",")
            prefs.edit().putString(DolbyConstants.PREF_PRESET, gainsString).apply()
            
            DolbyConstants.dlog(TAG, "setBassLevel: success")
        } catch (e: IllegalArgumentException) {
            DolbyConstants.dlog(TAG, "setBassLevel: validation error - ${e.message}")
            val prefs = getProfilePrefs(profile)
            prefs.edit().putInt(DolbyConstants.PREF_BASS_LEVEL, 0).apply()
            throw e
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "setBassLevel: unexpected error - ${e.message}")
            throw e
        }
    }

    fun getSubBassLevel(profile: Int): Int =
        getProfilePrefs(profile).getInt(DolbyConstants.PREF_SUB_BASS_LEVEL, 0)

    fun getMidBassLevel(profile: Int): Int =
        getProfilePrefs(profile).getInt(DolbyConstants.PREF_MID_BASS_LEVEL, 0)

    fun getUpperBassLevel(profile: Int): Int =
        getProfilePrefs(profile).getInt(DolbyConstants.PREF_UPPER_BASS_LEVEL, 0)

    fun setSubBassLevel(profile: Int, level: Int) =
        setBassTrim(profile, DolbyConstants.PREF_SUB_BASS_LEVEL, "Sub-bass", level, 0..1)

    fun setMidBassLevel(profile: Int, level: Int) =
        setBassTrim(profile, DolbyConstants.PREF_MID_BASS_LEVEL, "Mid-bass", level, 2..4)

    fun setUpperBassLevel(profile: Int, level: Int) =
        setBassTrim(profile, DolbyConstants.PREF_UPPER_BASS_LEVEL, "Upper-bass", level, 5..7)

    /**
     * Fine bass trims are applied as deltas on top of the persisted 20-band
     * curve. Keeping the previous level and subtracting it before adding the
     * new one makes repeated slider moves idempotent.
     */
    private fun setBassTrim(
        profile: Int,
        prefKey: String,
        label: String,
        level: Int,
        bandIndices: IntRange
    ) {
        if (level !in 0..100) {
            throw IllegalArgumentException("$label level must be between 0 and 100")
        }
        if (isReleased) return
        try {
            checkEffect()
            val prefs = getProfilePrefs(profile)
            val previous = prefs.getInt(prefKey, 0)
            if (previous == level) return
            val gains = readGainsForUpdate(profile)
            val delta = ((level - previous) * BASS_GAIN_MULTIPLIER).toInt()
            for (index in bandIndices) {
                if (index in gains.indices) {
                    gains[index] = (gains[index] + delta).coerceIn(-150, 150)
                }
            }
            dolbyEffect.setDapParameter(DsParam.GEQ_BAND_GAINS, gains, profile)
            prefs.edit()
                .putInt(prefKey, level)
                .putString(DolbyConstants.PREF_PRESET, gains.joinToString(","))
                .apply()
            DolbyConstants.dlog(TAG, "setBassTrim($label): profile=$profile level=$level")
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "setBassTrim($label) failed: ${e.message}")
        }
    }

    private fun restoreLabParams(profile: Int) {
        if (!dolbyEffect.isAvailable) return
        val prefs = getProfilePrefs(profile)
        for (paramId in DolbyConstants.LAB_DAP_PARAM_IDS) {
            val key = DolbyConstants.labParamPref(paramId)
            if (!prefs.contains(key)) continue
            val value = prefs.getInt(key, DolbyConstants.LAB_PARAM_MIN)
            runCatching {
                dolbyEffect.setRawDapParameter(paramId, value, profile)
            }.onFailure {
                DolbyConstants.dlog(TAG, "Lab param $paramId rejected on restore: ${it.message}")
            }
        }
    }

    /**
     * Probe undocumented DAP IDs once and cache which ones this HAL accepts.
     * A read returning 0 is still a supported ID; a binder/HAL error or a
     * negative status is treated as unsupported.
     */
    fun probeLabParameters(profile: Int): Map<Int, Int> {
        if (!checkEffect()) return emptyMap()
        val prefs = getProfilePrefs(profile)
        val result = linkedMapOf<Int, Int>()
        for (paramId in DolbyConstants.LAB_DAP_PARAM_IDS) {
            try {
                val live = dolbyEffect.getRawDapParameter(paramId, profile)
                val supported = live != null
                synchronized(labSupportLock) { labSupport[paramId] = supported }
                if (supported) {
                    val key = DolbyConstants.labParamPref(paramId)
                    result[paramId] = if (prefs.contains(key)) {
                        prefs.getInt(key, live!!)
                    } else {
                        live!!
                    }
                }
            } catch (e: Exception) {
                synchronized(labSupportLock) { labSupport[paramId] = false }
                DolbyConstants.dlog(TAG, "Lab probe $paramId failed: ${e.message}")
            }
        }
        return result
    }

    fun getLabParams(profile: Int): Map<Int, Int> {
        val prefs = getProfilePrefs(profile)
        return DolbyConstants.LAB_DAP_PARAM_IDS.mapNotNull { paramId ->
            val key = DolbyConstants.labParamPref(paramId)
            if (prefs.contains(key)) paramId to prefs.getInt(key, 0) else null
        }.toMap()
    }

    fun setLabParam(profile: Int, paramId: Int, value: Int): Boolean {
        if (paramId !in DolbyConstants.LAB_DAP_PARAM_IDS) return false
        if (value !in DolbyConstants.LAB_PARAM_MIN..DolbyConstants.LAB_PARAM_MAX) return false
        if (!checkEffect()) return false
        val ok = runCatching {
            dolbyEffect.setRawDapParameter(paramId, value, profile)
        }.getOrDefault(false)
        if (ok) {
            getProfilePrefs(profile).edit()
                .putInt(DolbyConstants.labParamPref(paramId), value)
                .apply()
        }
        return ok
    }

    fun resetLabParams(profile: Int) {
        val editor = getProfilePrefs(profile).edit()
        DolbyConstants.LAB_DAP_PARAM_IDS.forEach { editor.remove(DolbyConstants.labParamPref(it)) }
        editor.apply()
        synchronized(labSupportLock) { labSupport.clear() }
    }

    fun getTrebleEnhancerEnabled(profile: Int): Boolean {
        val prefs = getProfilePrefs(profile)
        return prefs.getBoolean(DolbyConstants.PREF_TREBLE, false)
    }

    fun setTrebleEnhancerEnabled(profile: Int, enabled: Boolean) {
        getProfilePrefs(profile).edit().putBoolean(DolbyConstants.PREF_TREBLE, enabled).apply()
    }

    fun getTrebleLevel(profile: Int): Int {
        val prefs = getProfilePrefs(profile)
        return prefs.getInt(DolbyConstants.PREF_TREBLE_LEVEL, 0)
    }

    fun setTrebleLevel(profile: Int, level: Int) {
        if (isReleased) return
        
        DolbyConstants.dlog(TAG, "setTrebleLevel: profile=$profile level=$level")

        if (level !in 0..100) {
            DolbyConstants.dlog(TAG, "setTrebleLevel: invalid level $level")
            throw IllegalArgumentException("Treble level must be between 0 and 100")
        }

        try {
            val prefs = getProfilePrefs(profile)
            val previousLevel = prefs.getInt(DolbyConstants.PREF_TREBLE_LEVEL, 0)

            prefs.edit().putInt(DolbyConstants.PREF_TREBLE_LEVEL, level).apply()
            setTrebleEnhancerEnabled(profile, level > 0)

            checkEffect()
            val modifiedGains = readGainsForUpdate(profile)

            if (previousLevel > 0) {
                val previousGain = (previousLevel * TREBLE_GAIN_MULTIPLIER).toInt()
                for (i in 14..19) {
                    if (i < modifiedGains.size) {
                        modifiedGains[i] = (modifiedGains[i] - previousGain).coerceIn(-150, 150)
                    }
                }
            }

            if (level > 0) {
                val trebleGain = (level * TREBLE_GAIN_MULTIPLIER).toInt()
                for (i in 14..19) {
                    if (i < modifiedGains.size) {
                        modifiedGains[i] = (modifiedGains[i] + trebleGain).coerceIn(-150, 150)
                    }
                }
            }

            dolbyEffect.setDapParameter(DsParam.GEQ_BAND_GAINS, modifiedGains, profile)
            
            val gainsString = modifiedGains.joinToString(",")
            prefs.edit().putString(DolbyConstants.PREF_PRESET, gainsString).apply()
            
            DolbyConstants.dlog(TAG, "setTrebleLevel: success")
        } catch (e: IllegalArgumentException) {
            DolbyConstants.dlog(TAG, "setTrebleLevel: validation error - ${e.message}")
            val prefs = getProfilePrefs(profile)
            prefs.edit().putInt(DolbyConstants.PREF_TREBLE_LEVEL, 0).apply()
            throw e
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "setTrebleLevel: unexpected error - ${e.message}")
            throw e
        }
    }

    fun getVolumeLevelerEnabled(profile: Int): Boolean {
        if (!volumeLevelerSupported) return false
        val prefs = getProfilePrefs(profile)
        if (prefs.contains(DolbyConstants.PREF_VOLUME)) {
            return prefs.getBoolean(DolbyConstants.PREF_VOLUME, false)
        }
        return try {
            dolbyEffect.getDapParameterBool(DsParam.VOLUME_LEVELER_ENABLE, profile)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error getting volume leveler: ${e.message}")
            false
        }
    }

    fun setVolumeLevelerEnabled(profile: Int, enabled: Boolean) {
        if (!volumeLevelerSupported || isReleased) return
        
        try {
            checkEffect()
            dolbyEffect.setDapParameter(DsParam.VOLUME_LEVELER_ENABLE, enabled, profile)
            getProfilePrefs(profile).edit().putBoolean(DolbyConstants.PREF_VOLUME, enabled).apply()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error setting volume leveler: ${e.message}")
        }
    }

    fun getVolumeLevelerAmount(profile: Int): Int {
        if (!volumeLevelerSupported) return DolbyConstants.LEVELER_AMOUNT_DEFAULT
        val prefs = getProfilePrefs(profile)
        if (prefs.contains(DolbyConstants.PREF_VOLUME_AMOUNT)) {
            return prefs.getInt(
                DolbyConstants.PREF_VOLUME_AMOUNT,
                DolbyConstants.LEVELER_AMOUNT_DEFAULT
            ).coerceIn(DolbyConstants.LEVELER_AMOUNT_MIN, DolbyConstants.LEVELER_AMOUNT_MAX)
        }
        return try {
            if (!checkEffect()) return DolbyConstants.LEVELER_AMOUNT_DEFAULT
            dolbyEffect.getDapParameterInt(DsParam.VOLUME_LEVELER_AMOUNT, profile)
                .takeIf { it in DolbyConstants.LEVELER_AMOUNT_MIN..DolbyConstants.LEVELER_AMOUNT_MAX }
                ?: DolbyConstants.LEVELER_AMOUNT_DEFAULT
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error getting volume leveler amount: ${e.message}")
            DolbyConstants.LEVELER_AMOUNT_DEFAULT
        }
    }

    fun setVolumeLevelerAmount(profile: Int, amount: Int) {
        if (!volumeLevelerSupported || isReleased) return
        if (amount !in DolbyConstants.LEVELER_AMOUNT_MIN..DolbyConstants.LEVELER_AMOUNT_MAX) {
            throw IllegalArgumentException("Volume leveler amount must be 0..10")
        }
        try {
            checkEffect()
            runCatching {
                dolbyEffect.setDapParameter(DsParam.VOLUME_LEVELER_AMOUNT, amount, profile)
            }.onFailure {
                DolbyConstants.dlog(TAG, "Volume leveler amount (116) rejected: ${it.message}")
            }
            getProfilePrefs(profile).edit()
                .putInt(DolbyConstants.PREF_VOLUME_AMOUNT, amount)
                .apply()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error setting volume leveler amount: ${e.message}")
        }
    }

    fun getIeqPreset(profile: Int): Int {
        val prefs = getProfilePrefs(profile)
        prefs.getString(DolbyConstants.PREF_IEQ, null)?.toIntOrNull()?.let { return it }
        return try {
            if (!checkEffect()) return 0
            dolbyEffect.getDapParameterInt(DsParam.IEQ_PRESET, profile)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error getting IEQ preset: ${e.message}")
            0
        }
    }

    fun setIeqPreset(profile: Int, preset: Int) {
        if (isReleased) return
        
        try {
            checkEffect()
            dolbyEffect.setDapParameter(DsParam.IEQ_PRESET, preset, profile)
            getProfilePrefs(profile).edit().putString(DolbyConstants.PREF_IEQ, preset.toString()).apply()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error setting IEQ preset: ${e.message}")
        }
    }

    fun getHeadphoneVirtualizerEnabled(profile: Int): Boolean {
        val prefs = getProfilePrefs(profile)
        if (prefs.contains(DolbyConstants.PREF_HP_VIRTUALIZER)) {
            return prefs.getBoolean(DolbyConstants.PREF_HP_VIRTUALIZER, false)
        }
        return try {
            dolbyEffect.getDapParameterBool(DsParam.HEADPHONE_VIRTUALIZER, profile)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error getting headphone virtualizer: ${e.message}")
            false
        }
    }

    fun setHeadphoneVirtualizerEnabled(profile: Int, enabled: Boolean) {
        if (isReleased) return
        
        try {
            checkEffect()
            dolbyEffect.setDapParameter(DsParam.HEADPHONE_VIRTUALIZER, enabled, profile)
            getProfilePrefs(profile).edit().putBoolean(DolbyConstants.PREF_HP_VIRTUALIZER, enabled).apply()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error setting headphone virtualizer: ${e.message}")
        }
    }

    fun getSpeakerVirtualizerEnabled(profile: Int): Boolean {
        val prefs = getProfilePrefs(profile)
        if (prefs.contains(DolbyConstants.PREF_SPK_VIRTUALIZER)) {
            return prefs.getBoolean(DolbyConstants.PREF_SPK_VIRTUALIZER, false)
        }
        return try {
            dolbyEffect.getDapParameterBool(DsParam.SPEAKER_VIRTUALIZER, profile)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error getting speaker virtualizer: ${e.message}")
            false
        }
    }

    fun setSpeakerVirtualizerEnabled(profile: Int, enabled: Boolean) {
        if (isReleased) return
        
        try {
            checkEffect()
            dolbyEffect.setDapParameter(DsParam.SPEAKER_VIRTUALIZER, enabled, profile)
            getProfilePrefs(profile).edit().putBoolean(DolbyConstants.PREF_SPK_VIRTUALIZER, enabled).apply()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error setting speaker virtualizer: ${e.message}")
        }
    }

    fun getStereoWideningAmount(profile: Int): Int {
        if (!stereoWideningSupported) return 0
        val prefs = getProfilePrefs(profile)
        if (prefs.contains(DolbyConstants.PREF_STEREO_WIDENING)) {
            return prefs.getInt(DolbyConstants.PREF_STEREO_WIDENING, 32)
        }
        return try {
            dolbyEffect.getDapParameterInt(DsParam.STEREO_WIDENING_AMOUNT, profile)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error getting stereo widening: ${e.message}")
            32
        }
    }

    fun setStereoWideningAmount(profile: Int, amount: Int) {
        if (!stereoWideningSupported || isReleased) return
        
        try {
            checkEffect()
            dolbyEffect.setDapParameter(DsParam.STEREO_WIDENING_AMOUNT, amount, profile)
            getProfilePrefs(profile).edit().putInt(DolbyConstants.PREF_STEREO_WIDENING, amount).apply()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error setting stereo widening: ${e.message}")
        }
    }

    fun getDialogueEnhancerEnabled(profile: Int): Boolean {
        val prefs = getProfilePrefs(profile)
        if (prefs.contains(DolbyConstants.PREF_DIALOGUE)) {
            return prefs.getBoolean(DolbyConstants.PREF_DIALOGUE, false)
        }
        return try {
            dolbyEffect.getDapParameterBool(DsParam.DIALOGUE_ENHANCER_ENABLE, profile)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error getting dialogue enhancer: ${e.message}")
            false
        }
    }

    fun setDialogueEnhancerEnabled(profile: Int, enabled: Boolean) {
        if (isReleased) return
        
        try {
            checkEffect()
            dolbyEffect.setDapParameter(DsParam.DIALOGUE_ENHANCER_ENABLE, enabled, profile)
            getProfilePrefs(profile).edit().putBoolean(DolbyConstants.PREF_DIALOGUE, enabled).apply()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error setting dialogue enhancer: ${e.message}")
        }
    }

    fun getDialogueEnhancerAmount(profile: Int): Int {
        val prefs = getProfilePrefs(profile)
        if (prefs.contains(DolbyConstants.PREF_DIALOGUE_AMOUNT)) {
            return prefs.getInt(DolbyConstants.PREF_DIALOGUE_AMOUNT, 6)
        }
        return try {
            dolbyEffect.getDapParameterInt(DsParam.DIALOGUE_ENHANCER_AMOUNT, profile)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error getting dialogue enhancer amount: ${e.message}")
            6
        }
    }

    fun setDialogueEnhancerAmount(profile: Int, amount: Int) {
        if (isReleased) return
        
        try {
            checkEffect()
            dolbyEffect.setDapParameter(DsParam.DIALOGUE_ENHANCER_AMOUNT, amount, profile)
            getProfilePrefs(profile).edit().putInt(DolbyConstants.PREF_DIALOGUE_AMOUNT, amount).apply()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error setting dialogue enhancer amount: ${e.message}")
        }
    }

    fun getEqualizerGains(profile: Int, bandMode: BandMode): List<BandGain> {
        return try {
            val saved = readSavedGains(profile)
            val gains = saved ?: if (checkEffect()) {
                dolbyEffect.getDapParameter(DsParam.GEQ_BAND_GAINS, profile)
            } else {
                IntArray(20)
            }
            deserializeGains(gains, bandMode)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error getting equalizer gains: ${e.message}")
            val frequencies = when (bandMode) {
                BandMode.TEN_BAND -> BAND_FREQUENCIES_10
                BandMode.FIFTEEN_BAND -> BAND_FREQUENCIES_15
                BandMode.TWENTY_BAND -> BAND_FREQUENCIES_20
            }
            frequencies.map { BandGain(frequency = it, gain = 0) }
        }
    }

    fun setEqualizerGains(profile: Int, bandGains: List<BandGain>, bandMode: BandMode) {
        if (isReleased) return
        
        try {
            checkEffect()
            val gains = serializeGains(bandGains, bandMode)
            dolbyEffect.setDapParameter(DsParam.GEQ_BAND_GAINS, gains, profile)
            val gainsString = gains.joinToString(",")
            getProfilePrefs(profile).edit().putString(DolbyConstants.PREF_PRESET, gainsString).apply()
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error setting equalizer gains: ${e.message}")
        }
    }

    fun getPresetName(profile: Int): String {
        return try {
            val gains = readSavedGains(profile) ?: if (checkEffect()) {
                dolbyEffect.getDapParameter(DsParam.GEQ_BAND_GAINS, profile)
            } else {
                return context.getString(R.string.dolby_preset_custom)
            }
            
            val tenBandGains = gains.filterIndexed { index, _ -> index % 2 == 0 }
            val currentGainsString = tenBandGains.joinToString(",")
            
            val presetValues = context.resources.getStringArray(R.array.dolby_preset_values)
            val presetNames = context.resources.getStringArray(R.array.dolby_preset_entries)
            
            presetValues.forEachIndexed { index, preset ->
                val presetTenBand = convertTo10Band(preset)
                if (gainsMatch(presetTenBand, currentGainsString)) {
                    return presetNames[index]
                }
            }
            
            presetsPrefs.all.forEach { (name, value) ->
                val presetTenBand = convertTo10Band(value.toString())
                if (gainsMatch(presetTenBand, currentGainsString)) {
                    return name
                }
            }
            
            context.getString(R.string.dolby_preset_custom)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error getting preset name: ${e.message}")
            context.getString(R.string.dolby_preset_custom)
        }
    }

    private fun convertTo10Band(gainsString: String): String {
        val gains = gainsString.split(",").map { it.trim().toIntOrNull() ?: 0 }
        
        if (gains.size == 10) {
            return gains.joinToString(",")
        }
        
        if (gains.size == 20) {
            val tenBand = gains.filterIndexed { index, _ -> index % 2 == 0 }
            return tenBand.joinToString(",")
        }
        
        return gainsString
    }

    private fun gainsMatch(gains1: String, gains2: String): Boolean {
        val g1 = gains1.split(",").map { it.trim().toIntOrNull() ?: 0 }
        val g2 = gains2.split(",").map { it.trim().toIntOrNull() ?: 0 }
        
        if (g1.size != g2.size) return false
        
        return g1.zip(g2).all { (a, b) -> kotlin.math.abs(a - b) <= 1 }
    }

    fun getUserPresets(): List<EqualizerPreset> {
        synchronized(presetCacheLock) {
            cachedPresets?.let { return it }
            
            val bandMode = getBandMode()
            val presets = presetsPrefs.all.mapNotNull { (name, value) ->
                try {
                    val valueStr = value as? String ?: return@mapNotNull null
                    parsePreset(name, valueStr)
                } catch (e: Exception) {
                    DolbyConstants.dlog(TAG, "Error parsing preset $name: ${e.message}")
                    null
                }
            }
            
            cachedPresets = presets
            return presets
        }
    }

    private fun parsePreset(name: String, valueStr: String): EqualizerPreset? {
        return try {
            if (valueStr.contains("|")) {
                val parts = valueStr.split("|")
                val presetBandMode = BandMode.fromValue(parts[1])
                val gains = parts[0].split(",").map { it.toInt() }.toIntArray()
                EqualizerPreset(
                    name = name,
                    bandGains = deserializeGains(gains, presetBandMode),
                    isUserDefined = true,
                    bandMode = presetBandMode
                )
            } else {
                val gains = valueStr.split(",").map { it.toInt() }.toIntArray()
                EqualizerPreset(
                    name = name,
                    bandGains = deserializeGains(gains, BandMode.TEN_BAND),
                    isUserDefined = true,
                    bandMode = BandMode.TEN_BAND
                )
            }
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error parsing preset value: ${e.message}")
            null
        }
    }

    fun addUserPreset(name: String, bandGains: List<BandGain>, bandMode: BandMode) {
        try {
            val gains = serializeGains(bandGains, bandMode).joinToString(",")
            val value = "$gains|${bandMode.value}"
            presetsPrefs.edit().putString(name, value).apply()
            
            synchronized(presetCacheLock) {
                cachedPresets = null
            }
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error adding user preset: ${e.message}")
        }
    }

    fun deleteUserPreset(name: String) {
        try {
            presetsPrefs.edit().remove(name).apply()
            
            synchronized(presetCacheLock) {
                cachedPresets = null
            }
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error deleting user preset: ${e.message}")
        }
    }

    fun resetProfile(profile: Int) {
        if (isReleased) return
        
        try {
            checkEffect()
            dolbyEffect.resetProfileSpecificSettings(profile)
            context.deleteSharedPreferences("profile_$profile")
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error resetting profile: ${e.message}")
        }
    }

    fun resetAllProfiles() {
        if (isReleased) return
        
        try {
            checkEffect()
            context.resources.getStringArray(R.array.dolby_profile_values)
                .map { it.toInt() }
                .forEach { resetProfile(it) }
            setCurrentProfile(0)
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error resetting all profiles: ${e.message}")
        }
    }

    private fun deserializeGains(gains: IntArray, bandMode: BandMode): List<BandGain> {
        val frequencies = when (bandMode) {
            BandMode.TEN_BAND -> BAND_FREQUENCIES_10
            BandMode.FIFTEEN_BAND -> BAND_FREQUENCIES_15
            BandMode.TWENTY_BAND -> BAND_FREQUENCIES_20
        }
        
        val indices = when (bandMode) {
            BandMode.TEN_BAND -> TEN_BAND_INDICES
            BandMode.FIFTEEN_BAND -> FIFTEEN_BAND_INDICES
            BandMode.TWENTY_BAND -> (0..19).toList()
        }
        
        return frequencies.mapIndexed { index, freq ->
            val gainIndex = indices.getOrNull(index) ?: index
            BandGain(frequency = freq, gain = gains.getOrElse(gainIndex) { 0 })
        }
    }

    private fun serializeGains(bandGains: List<BandGain>, bandMode: BandMode): IntArray {
        val result = IntArray(20) { 0 }
        
        when (bandMode) {
            BandMode.TEN_BAND -> {
                TEN_BAND_INDICES.forEachIndexed { index, targetIndex ->
                    if (index < bandGains.size && targetIndex < 20) {
                        result[targetIndex] = bandGains[index].gain
                    }
                }
                for (i in 0 until 19 step 2) {
                    if (i + 2 < 20) {
                        result[i + 1] = (result[i] + result[i + 2]) / 2
                    }
                }   
                result[19] = result[18]
            }
            BandMode.FIFTEEN_BAND -> {
                FIFTEEN_BAND_INDICES.forEachIndexed { index, targetIndex ->
                    if (index < bandGains.size && targetIndex < 20) {
                        result[targetIndex] = bandGains[index].gain
                    }
                }
                val missing = (0..19).filter { it !in FIFTEEN_BAND_INDICES }
                missing.forEach { idx ->
                    val prev = FIFTEEN_BAND_INDICES.filter { it < idx }.maxOrNull() ?: 0
                    val next = FIFTEEN_BAND_INDICES.filter { it > idx }.minOrNull() ?: 19
                    
                    if (prev < idx && next > idx && prev < 20 && next < 20) {
                        val prevValue = result[prev]
                        val nextValue = result[next]
                        val ratio = (idx - prev).toFloat() / (next - prev)
                        result[idx] = (prevValue + ratio * (nextValue - prevValue)).toInt()
                    } else if (prev < 20) {
                        result[idx] = result[prev]
                    }
                }
            }
            BandMode.TWENTY_BAND -> {
                bandGains.forEachIndexed { index, bandGain ->
                    if (index < 20) {
                        result[index] = bandGain.gain
                    }
                }
            }
        }
        
        return result
    }

    fun getMidEnhancerEnabled(profile: Int): Boolean {
        val prefs = getProfilePrefs(profile)
        return prefs.getBoolean(DolbyConstants.PREF_MID, false)
    }

    fun setMidEnhancerEnabled(profile: Int, enabled: Boolean) {
        getProfilePrefs(profile).edit().putBoolean(DolbyConstants.PREF_MID, enabled).apply()
    }

    fun getMidLevel(profile: Int): Int {
        val prefs = getProfilePrefs(profile)
        return prefs.getInt(DolbyConstants.PREF_MID_LEVEL, 0)
    }

    fun setMidLevel(profile: Int, level: Int) {
        if (isReleased) return
        
        DolbyConstants.dlog(TAG, "setMidLevel: profile=$profile level=$level")

        if (level !in 0..100) {
            DolbyConstants.dlog(TAG, "setMidLevel: invalid level $level")
            throw IllegalArgumentException("Mid level must be between 0 and 100")
        }

        try {
            val prefs = getProfilePrefs(profile)
            val previousLevel = prefs.getInt(DolbyConstants.PREF_MID_LEVEL, 0)

            prefs.edit().putInt(DolbyConstants.PREF_MID_LEVEL, level).apply()
            setMidEnhancerEnabled(profile, level > 0)

            checkEffect()
            val modifiedGains = readGainsForUpdate(profile)

            if (previousLevel > 0) {
                val previousGain = (previousLevel * MID_GAIN_MULTIPLIER).toInt()
                for (i in 5..13) {
                    if (i < modifiedGains.size) {
                        modifiedGains[i] = (modifiedGains[i] - previousGain).coerceIn(-150, 150)
                    }
                }
            }

            if (level > 0) {
                val midGain = (level * MID_GAIN_MULTIPLIER).toInt()
                for (i in 5..13) {
                    if (i < modifiedGains.size) {
                        modifiedGains[i] = (modifiedGains[i] + midGain).coerceIn(-150, 150)
                    }
                }
            }

            dolbyEffect.setDapParameter(DsParam.GEQ_BAND_GAINS, modifiedGains, profile)
            
            val gainsString = modifiedGains.joinToString(",")
            prefs.edit().putString(DolbyConstants.PREF_PRESET, gainsString).apply()
            
            DolbyConstants.dlog(TAG, "setMidLevel: success")
        } catch (e: IllegalArgumentException) {
            DolbyConstants.dlog(TAG, "setMidLevel: validation error - ${e.message}")
            val prefs = getProfilePrefs(profile)
            prefs.edit().putInt(DolbyConstants.PREF_MID_LEVEL, 0).apply()
            throw e
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "setMidLevel: unexpected error - ${e.message}")
            throw e
        }
    }
    
    private fun release() {
        if (!isReleased) {
            DolbyConstants.dlog(TAG, "Releasing repository resources")
            isReleased = true
            try {
                dolbyEffect.release()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error releasing effect: ${e.message}")
            }
        }
    }
    
    override fun close() {
        release()
    }

    companion object {
        private const val TAG = "DolbyRepository"
        private const val EFFECT_PRIORITY = 0
        private const val EFFECT_RETRY_INTERVAL_MS = 4_000L
        
        private const val BASS_GAIN_MULTIPLIER = 1.4f
        private const val MID_GAIN_MULTIPLIER = 1.3f
        private const val TREBLE_GAIN_MULTIPLIER = 1.5f

        val BAND_FREQUENCIES_10 = listOf(32, 64, 125, 250, 500, 1000, 2250, 5000, 10000, 19688)
        
        val BAND_FREQUENCIES_15 = listOf(
            32, 47, 94, 141, 234, 469, 844, 1313, 2250, 3750, 5813, 9000, 11250, 13875, 19688
        )
        
        val BAND_FREQUENCIES_20 = listOf(
            32, 47, 141, 234, 328, 469, 656, 844, 1031, 1313,
            1688, 2250, 3000, 3750, 4688, 5813, 7125, 9000, 11250, 19688
        )
        
        private val TEN_BAND_INDICES = listOf(0, 2, 4, 6, 8, 10, 12, 14, 16, 18)
        
        private val FIFTEEN_BAND_INDICES = listOf(0, 1, 2, 3, 4, 5, 6, 8, 11, 12, 14, 15, 17, 18, 19)
        
        private val BASS_CURVES = listOf(
            floatArrayOf(
                1.00f, 1.00f, 0.95f, 0.90f, 0.80f, 0.70f, 0.55f, 0.40f, 0.25f, 0.15f,
                0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f
            ),
            floatArrayOf(
                1.20f, 1.15f, 1.05f, 0.90f, 0.70f, 0.55f, 0.40f, 0.25f, 0.10f, 0.05f,
                0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f
            ),
            floatArrayOf(
                0.90f, 0.95f, 1.00f, 1.00f, 0.90f, 0.75f, 0.60f, 0.45f, 0.30f, 0.20f,
                0.10f, 0.05f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f, 0.00f
            )
        )
    }
}
