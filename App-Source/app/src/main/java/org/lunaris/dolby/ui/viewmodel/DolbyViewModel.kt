/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.ui.viewmodel

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.lunaris.dolby.DolbyConstants
import org.lunaris.dolby.data.DolbyRepository
import org.lunaris.dolby.data.DolbyRepositoryProvider
import org.lunaris.dolby.domain.models.*
import org.lunaris.dolby.service.DolbyEffectService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelChildren

class DolbyViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = DolbyRepositoryProvider.acquire(application)

    private val _uiState = MutableStateFlow<DolbyUiState>(DolbyUiState.Loading)
    val uiState: StateFlow<DolbyUiState> = _uiState.asStateFlow()
    val currentProfile: StateFlow<Int> = repository.currentProfile

    private val _labState = MutableStateFlow(DapLabState())
    val labState: StateFlow<DapLabState> = _labState.asStateFlow()

    private val _backgroundStatus = MutableStateFlow(BackgroundStatus())
    val backgroundStatus: StateFlow<BackgroundStatus> = _backgroundStatus.asStateFlow()

    private var speakerStateJob: Job? = null
    private var profileChangeJob: Job? = null
    private var settingsLoadJob: Job? = null
    private var labRestoredProfile: Int? = null
    @Volatile private var isCleared = false

    init {
        DolbyConstants.dlog(TAG, "ViewModel initialized")
        loadSettings()
        observeSpeakerState()
        observeProfileChanges()
        refreshBackgroundStatus()
    }

    /**
     * Called every time the UI comes to the foreground. HOS4's direct-offload
     * DAP may drop its enabled state when the previous effect client is gone,
     * so re-assert the saved state and make sure the controller service is up.
     */
    fun onAppOpened() {
        if (isCleared) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (repository.getDolbyEnabled()) {
                    DolbyEffectService.start(getApplication())
                    repository.applySavedState()
                }
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error restoring state on app open: ${e.message}")
            }
            loadSettings()
            refreshBackgroundStatus()
        }
    }

    fun refreshBackgroundStatus() {
        if (isCleared) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val powerManager = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
                _backgroundStatus.value = BackgroundStatus(
                    notificationsAllowed = NotificationManagerCompat.from(app)
                        .areNotificationsEnabled(),
                    batteryUnrestricted = powerManager
                        ?.isIgnoringBatteryOptimizations(app.packageName) == true,
                    controllerRunning = isControllerRunning(app),
                    keepAliveEnabled = repository.getKeepAliveEnabled()
                )
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error reading background status: ${e.message}")
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun isControllerRunning(app: Application): Boolean {
        return try {
            val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            manager.getRunningServices(Int.MAX_VALUE).any { info ->
                info.service.className == DolbyEffectService::class.java.name &&
                    info.pid > 0
            }
        } catch (_: Exception) {
            false
        }
    }

    fun restartController() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (repository.getDolbyEnabled()) {
                    DolbyEffectService.start(getApplication())
                    delay(500)
                }
                refreshBackgroundStatus()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error restarting controller: ${e.message}")
            }
        }
    }
    
    private fun observeSpeakerState() {
        speakerStateJob?.cancel()
        speakerStateJob = viewModelScope.launch {
            repository.isOnSpeaker.collect { 
                if (!isCleared) {
                    DolbyConstants.dlog(TAG, "Speaker state changed: $it")
                    loadSettings()
                }
            }
        }
    }
    
    private fun observeProfileChanges() {
        profileChangeJob?.cancel()
        profileChangeJob = viewModelScope.launch {
            repository.currentProfile.collect {
                if (!isCleared) {
                    DolbyConstants.dlog(TAG, "Profile changed to: $it")
                    _labState.value = DapLabState()
                    labRestoredProfile = null
                    loadSettings()
                }
            }
        }
    }

    fun loadSettings() {
        if (isCleared) {
            DolbyConstants.dlog(TAG, "ViewModel cleared, skipping loadSettings")
            return
        }
        
        settingsLoadJob?.cancel()
        settingsLoadJob = viewModelScope.launch(Dispatchers.IO) {
            // Coalesce the burst of setters emitted by sliders and cards.
            delay(50)
            try {
                val enabled = repository.getDolbyEnabled()
                val profile = repository.getCurrentProfile()
                val bandMode = repository.getBandMode()
                
                val settings = DolbySettings(
                    enabled = enabled,
                    currentProfile = profile,
                    bassEnhancerEnabled = repository.getBassEnhancerEnabled(profile),
                    volumeLevelerEnabled = repository.getVolumeLevelerEnabled(profile),
                    volumeLevelerAmount = repository.getVolumeLevelerAmount(profile),
                    keepAliveEnabled = repository.getKeepAliveEnabled(),
                    bandMode = bandMode,
                    engineAvailable = repository.isEffectAvailable()
                )
                
                val profileSettings = ProfileSettings(
                    profile = profile,
                    ieqPreset = repository.getIeqPreset(profile),
                    headphoneVirtualizerEnabled = repository.getHeadphoneVirtualizerEnabled(profile),
                    speakerVirtualizerEnabled = repository.getSpeakerVirtualizerEnabled(profile),
                    stereoWideningAmount = repository.getStereoWideningAmount(profile),
                    dialogueEnhancerEnabled = repository.getDialogueEnhancerEnabled(profile),
                    dialogueEnhancerAmount = repository.getDialogueEnhancerAmount(profile),
                    bassLevel = repository.getBassLevel(profile),
                    midLevel = repository.getMidLevel(profile),
                    trebleLevel = repository.getTrebleLevel(profile),
                    bassCurve = repository.getBassCurve(profile),
                    subBassLevel = repository.getSubBassLevel(profile),
                    midBassLevel = repository.getMidBassLevel(profile),
                    upperBassLevel = repository.getUpperBassLevel(profile)
                )
                
                if (!isCleared) {
                    _uiState.value = DolbyUiState.Success(
                        settings = settings,
                        profileSettings = profileSettings,
                        currentPresetName = repository.getPresetName(profile),
                        isOnSpeaker = repository.isOnSpeaker.value
                    )
                    // The Tuning Lab only showed sliders after a manual probe.
                    // Restore it automatically when this profile has saved lab
                    // values, so closing/reopening the app does not look like
                    // the parameters were switched off.
                    if (enabled && labRestoredProfile != profile &&
                        repository.getLabParams(profile).isNotEmpty()) {
                        labRestoredProfile = profile
                        probeDapLabInternal(silent = true)
                    }
                    refreshBackgroundStatus()
                }
            } catch (e: Exception) {
                if (!isCleared) {
                    DolbyConstants.dlog(TAG, "Error loading settings: ${e.message}")
                    _uiState.value = DolbyUiState.Error(e.message ?: "Unknown error")
                }
            }
        }
    }

    fun setDolbyEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.setDolbyEnabled(enabled)
                if (enabled) {
                    DolbyEffectService.start(getApplication())
                } else {
                    DolbyEffectService.stop(getApplication())
                }
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting Dolby enabled: ${e.message}")
            }
        }
    }

    fun setProfile(profile: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.setCurrentProfile(profile)
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting profile: ${e.message}")
            }
        }
    }

    fun setBassEnhancer(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setBassEnhancerEnabled(profile, enabled)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting bass enhancer: ${e.message}")
            }
        }
    }

    fun setBassLevel(level: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setBassLevel(profile, level)
                loadSettings()
            } catch (e: IllegalArgumentException) {
                DolbyConstants.dlog(TAG, "Invalid bass level: ${e.message}")
                _uiState.value = DolbyUiState.Error("Invalid bass level: ${e.message}")
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting bass level: ${e.message}")
                _uiState.value = DolbyUiState.Error("Failed to set bass level")
            }
        }
    }

    fun setBassCurve(curve: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setBassCurve(profile, curve)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting bass curve: ${e.message}")
            }
        }
    }

    fun setMidLevel(level: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setMidLevel(profile, level)
                loadSettings()
            } catch (e: IllegalArgumentException) {
                DolbyConstants.dlog(TAG, "Invalid mid level: ${e.message}")
                _uiState.value = DolbyUiState.Error("Invalid mid level: ${e.message}")
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting mid level: ${e.message}")
                _uiState.value = DolbyUiState.Error("Failed to set mid level")
            }
        }
    }

    fun setTrebleLevel(level: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setTrebleLevel(profile, level)
                loadSettings()
            } catch (e: IllegalArgumentException) {
                DolbyConstants.dlog(TAG, "Invalid treble level: ${e.message}")
                _uiState.value = DolbyUiState.Error("Invalid treble level: ${e.message}")
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting treble level: ${e.message}")
                _uiState.value = DolbyUiState.Error("Failed to set treble level")
            }
        }
    }

    fun setVolumeLeveler(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setVolumeLevelerEnabled(profile, enabled)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting volume leveler: ${e.message}")
            }
        }
    }

    fun setVolumeLevelerAmount(amount: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setVolumeLevelerAmount(profile, amount)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting volume leveler amount: ${e.message}")
            }
        }
    }

    fun setKeepAlive(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.setKeepAliveEnabled(enabled)
                DolbyEffectService.updateKeepAlive(getApplication(), enabled)
                delay(400)
                refreshBackgroundStatus()
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting keep-alive: ${e.message}")
            }
        }
    }

    fun setSubBassLevel(level: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setSubBassLevel(profile, level)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting sub-bass trim: ${e.message}")
            }
        }
    }

    fun setMidBassLevel(level: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setMidBassLevel(profile, level)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting mid-bass trim: ${e.message}")
            }
        }
    }

    fun setUpperBassLevel(level: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setUpperBassLevel(profile, level)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting upper-bass trim: ${e.message}")
            }
        }
    }

    fun probeDapLab() {
        probeDapLabInternal(silent = false)
    }

    private fun probeDapLabInternal(silent: Boolean) {
        if (_labState.value.probing) return
        _labState.value = _labState.value.copy(probing = true, error = null)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                val supported = repository.probeLabParameters(profile)
                _labState.value = DapLabState(
                    supported = supported,
                    error = if (supported.isEmpty() && !silent) {
                        "No extra DAP parameters responded. The engine may be busy, or this HAL exposes only the documented IDs."
                    } else null
                )
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "DAP lab probe failed: ${e.message}")
                _labState.value = DapLabState(
                    error = if (silent) null else e.message ?: "Probe failed"
                )
            }
        }
    }

    fun setLabParam(paramId: Int, value: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                val ok = repository.setLabParam(profile, paramId, value)
                if (ok) {
                    _labState.value = _labState.value.copy(
                        supported = _labState.value.supported + (paramId to value),
                        error = null
                    )
                } else {
                    _labState.value = _labState.value.copy(
                        error = "DAP parameter $paramId rejected the write."
                    )
                }
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting lab param $paramId: ${e.message}")
                _labState.value = _labState.value.copy(error = e.message ?: "Write failed")
            }
        }
    }

    fun resetDapLab() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.resetLabParams(profile)
                labRestoredProfile = profile
                _labState.value = DapLabState()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error resetting DAP lab: ${e.message}")
            }
        }
    }

    fun setIeqPreset(preset: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setIeqPreset(profile, preset)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting IEQ preset: ${e.message}")
            }
        }
    }

    fun setHeadphoneVirtualizer(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setHeadphoneVirtualizerEnabled(profile, enabled)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting headphone virtualizer: ${e.message}")
            }
        }
    }

    fun setSpeakerVirtualizer(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setSpeakerVirtualizerEnabled(profile, enabled)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting speaker virtualizer: ${e.message}")
            }
        }
    }

    fun setStereoWidening(amount: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setStereoWideningAmount(profile, amount)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting stereo widening: ${e.message}")
            }
        }
    }

    fun setDialogueEnhancer(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setDialogueEnhancerEnabled(profile, enabled)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting dialogue enhancer: ${e.message}")
            }
        }
    }

    fun setDialogueEnhancerAmount(amount: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val profile = repository.getCurrentProfile()
                repository.setDialogueEnhancerAmount(profile, amount)
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error setting dialogue enhancer amount: ${e.message}")
            }
        }
    }

    fun resetAllProfiles() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.resetAllProfiles()
                loadSettings()
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Error resetting profiles: ${e.message}")
            }
        }
    }

    fun updateSpeakerState() {
        if (!isCleared) {
            viewModelScope.launch(Dispatchers.IO) {
                repository.updateSpeakerState()
            }
        }
    }
    
    override fun onCleared() {
        DolbyConstants.dlog(TAG, "ViewModel onCleared")
        isCleared = true
        viewModelScope.coroutineContext.cancelChildren()
        speakerStateJob?.cancel()
        speakerStateJob = null
        profileChangeJob?.cancel()
        profileChangeJob = null
        settingsLoadJob?.cancel()
        settingsLoadJob = null
        DolbyRepositoryProvider.release()
        super.onCleared()
    }
    
    companion object {
        private const val TAG = "DolbyViewModel"
    }
}
