/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.ui.viewmodel

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.lunaris.dolby.data.RootManager
import org.lunaris.dolby.domain.models.DaxChoice
import org.lunaris.dolby.domain.models.DaxHashes
import org.lunaris.dolby.domain.models.RootToolsUiState

class RootToolsViewModel(application: Application) : AndroidViewModel(application) {

    private val rootManager = RootManager(application)

    private val _uiState = MutableStateFlow(
        RootToolsUiState(
            choice = rootManager.readChoice(),
            isSystemApp = rootManager.isSystemApp()
        )
    )
    val uiState: StateFlow<RootToolsUiState> = _uiState.asStateFlow()

    init {
        // Opening the screen should already show live dax/module status; the
        // user should not have to tap "Check root" first.
        checkRoot()
    }

    fun checkRoot() {
        if (_uiState.value.loading) return
        _uiState.update { it.copy(loading = true, message = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val result = rootManager.checkRoot()
            if (result.ok) {
                val dax = rootManager.readDaxStatus()
                val daxModule = rootManager.readModuleStatus(RootManager.DAX_MODULE_ID)
                val sysAppModule = rootManager.readModuleStatus(RootManager.SYSAPP_MODULE_ID)
                _uiState.update {
                    it.copy(
                        loading = false,
                        rootChecked = true,
                        rootAvailable = true,
                        suPath = rootManager.suDescription(),
                        rootMessage = "Root granted (uid 0)",
                        dax = dax,
                        daxModule = daxModule,
                        sysAppModule = sysAppModule,
                        choice = rootManager.readChoice(),
                        isSystemApp = rootManager.isSystemApp()
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        loading = false,
                        rootChecked = true,
                        rootAvailable = false,
                        suPath = rootManager.findSuBinary(),
                        rootMessage = result.detail,
                        dax = it.dax.copy(error = "Root required to inspect ${RootManager.DAX_TARGET}"),
                        message = "Root was not granted. You can still save a dax choice for the module."
                    )
                }
            }
        }
    }

    fun refresh() = checkRoot()

    fun setChoice(choice: String) {
        if (choice !in DaxChoice.all) return
        val state = _uiState.value
        if (
            choice == DaxChoice.GOLDEN &&
            state.daxModule.installed &&
            !isModuleVersionAtLeast(state.daxModule.version, MIN_GOLDEN_MODULE_VERSION)
        ) {
            _uiState.update {
                it.copy(message = "Update the dax module to $MIN_GOLDEN_MODULE_VERSION or newer before selecting Golden Safe.")
            }
            return
        }
        _uiState.update { it.copy(busy = true, message = null) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { rootManager.writeChoice(choice) }
                .onSuccess {
                    val moduleNote = if (_uiState.value.daxModule.installed) {
                        "The dax module will apply it on the next reboot."
                    } else {
                        "Install the optional dax selector module to apply it."
                    }
                    _uiState.update {
                        it.copy(
                            busy = false,
                            choice = choice,
                            message = "Selection saved. $moduleNote"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            busy = false,
                            message = "Could not save selection: ${error.message}"
                        )
                    }
                }
        }
    }

    fun applyNow() {
        val state = _uiState.value
        if (!state.rootAvailable) {
            _uiState.update { it.copy(message = "Check root first, then try again.") }
            return
        }
        if (
            state.choice == DaxChoice.GOLDEN &&
            state.daxModule.installed &&
            !isModuleVersionAtLeast(state.daxModule.version, MIN_GOLDEN_MODULE_VERSION)
        ) {
            _uiState.update {
                it.copy(message = "Update the dax module to $MIN_GOLDEN_MODULE_VERSION or newer before applying Golden Safe.")
            }
            return
        }
        if (state.busy) return
        _uiState.update { it.copy(busy = true, message = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val result = rootManager.applyDaxNow()
            val dax = rootManager.readDaxStatus()
            val daxModule = rootManager.readModuleStatus(RootManager.DAX_MODULE_ID)
            _uiState.update {
                it.copy(
                    busy = false,
                    dax = dax,
                    daxModule = daxModule,
                    message = if (result.ok) {
                        "Apply script finished. Reboot to make the Dolby HAL reload the tuning."
                    } else {
                        "Apply failed: ${result.detail}"
                    }
                )
            }
        }
    }

    fun exportDiagnostics() {
        _uiState.update { it.copy(busy = true, message = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val state = _uiState.value
                val packageInfo = getApplication<Application>().packageManager
                    .getPackageInfo(getApplication<Application>().packageName, 0)
                val text = buildString {
                    appendLine("Lunaris Dolby — diagnostics")
                    appendLine("generated=${System.currentTimeMillis()}")
                    appendLine("app=${packageInfo.versionName} (${packageInfo.longVersionCode})")
                    appendLine("device=${Build.DEVICE} / ${Build.MODEL}")
                    appendLine("android=${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                    appendLine("build=${Build.DISPLAY}")
                    appendLine("system_app=${state.isSystemApp}")
                    appendLine("root_checked=${state.rootChecked}")
                    appendLine("root_available=${state.rootAvailable}")
                    appendLine("su=${state.suPath ?: "not found"}")
                    appendLine("dax_choice=${state.choice}")
                    appendLine("dax_target=${RootManager.DAX_TARGET}")
                    appendLine("dax_sha256=${state.dax.sha256 ?: "unknown"}")
                    appendLine("dax_size=${state.dax.sizeBytes ?: "unknown"}")
                    appendLine("dax_label=${state.dax.label ?: "unknown"}")
                    appendLine("dax_error=${state.dax.error ?: ""}")
                    appendLine("stock_a14_sha256=${DaxHashes.STOCK_A14}")
                    appendLine("golden_sha256=${DaxHashes.GOLDEN}")
                    appendLine("golden_legacy_sha256=${DaxHashes.GOLDEN_LEGACY}")
                    appendLine("dax_module.installed=${state.daxModule.installed}")
                    appendLine("dax_module.enabled=${state.daxModule.enabled}")
                    appendLine("dax_module.removed=${state.daxModule.removed}")
                    appendLine("dax_module.version=${state.daxModule.version ?: "unknown"}")
                    appendLine("sysapp_module.installed=${state.sysAppModule.installed}")
                    appendLine("sysapp_module.enabled=${state.sysAppModule.enabled}")
                    appendLine("sysapp_module.version=${state.sysAppModule.version ?: "unknown"}")
                    if (state.rootAvailable) {
                        appendLine()
                        appendLine("--- /data/adb/lunaris-dolby/apply.log (tail) ---")
                        appendLine(rootManager.readApplyLog().ifBlank { "(empty)" })
                    }
                }
                val file = rootManager.diagnosticsFile()
                file.writeText(text)
                _uiState.update {
                    it.copy(
                        busy = false,
                        diagnosticsPath = file.absolutePath,
                        message = "Diagnostics exported. Use Share diagnostics to send it."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        busy = false,
                        message = "Diagnostics export failed: ${e.message}"
                    )
                }
            }
        }
    }

    fun reboot() {
        val state = _uiState.value
        if (!state.rootAvailable) {
            _uiState.update { it.copy(message = "Check root first, then try again.") }
            return
        }
        if (state.busy) return
        _uiState.update { it.copy(busy = true, message = "Rebooting…") }
        viewModelScope.launch(Dispatchers.IO) {
            val result = rootManager.runRoot("svc power reboot || reboot")
            if (!result.ok) {
                _uiState.update {
                    it.copy(busy = false, message = "Reboot failed: ${result.detail}")
                }
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private fun isModuleVersionAtLeast(version: String?, minimum: String): Boolean {
        if (version.isNullOrBlank()) return false
        val currentParts = version.split('.').map { it.toIntOrNull() ?: 0 }
        val requiredParts = minimum.split('.').map { it.toIntOrNull() ?: 0 }
        for (index in 0 until maxOf(currentParts.size, requiredParts.size)) {
            val current = currentParts.getOrElse(index) { 0 }
            val required = requiredParts.getOrElse(index) { 0 }
            if (current != required) return current > required
        }
        return true
    }

    private companion object {
        const val MIN_GOLDEN_MODULE_VERSION = "1.2.0"
    }
}
