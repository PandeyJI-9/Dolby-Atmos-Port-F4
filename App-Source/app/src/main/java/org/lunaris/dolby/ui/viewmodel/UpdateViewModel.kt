/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lunaris.dolby.BuildConfig
import org.lunaris.dolby.R
import org.lunaris.dolby.updater.UpdateCheckResult
import org.lunaris.dolby.updater.UpdateChecker
import org.lunaris.dolby.updater.UpdateDownloader
import org.lunaris.dolby.updater.UpdateInstaller
import org.lunaris.dolby.updater.UpdateNotifier
import org.lunaris.dolby.updater.UpdateUiState

class UpdateViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val uiState = _uiState.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    init {
        checkForUpdates()
    }

    fun checkForUpdates() {
        val current = _uiState.value
        if (current is UpdateUiState.Checking || current is UpdateUiState.Downloading) {
            return
        }

        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            _uiState.value = UpdateUiState.Checking
            try {
                val result = withContext(Dispatchers.IO) {
                    UpdateChecker.check(BuildConfig.VERSION_CODE)
                }
                when (result) {
                    UpdateCheckResult.UpToDate -> {
                        _uiState.value = UpdateUiState.UpToDate
                    }
                    is UpdateCheckResult.Available -> {
                        _uiState.value = UpdateUiState.Available(result.release)
                        UpdateNotifier.notifyIfNeeded(getApplication<Application>(), result.release)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.value = UpdateUiState.Error(
                    error.message ?: getString(R.string.dolby_update_error_desc)
                )
            }
        }
    }

    fun downloadUpdate() {
        val release = when (val current = _uiState.value) {
            is UpdateUiState.Available -> current.release
            is UpdateUiState.Error -> current.release
            else -> null
        } ?: return

        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            _uiState.value = UpdateUiState.Downloading(
                release = release,
                progress = 0f,
                downloadedBytes = 0L,
                totalBytes = release.sizeBytes.coerceAtLeast(0L)
            )
            try {
                val file = UpdateDownloader.download(
                    context = getApplication<Application>(),
                    release = release
                ) { progress, downloadedBytes, totalBytes ->
                    _uiState.value = UpdateUiState.Downloading(
                        release = release,
                        progress = progress,
                        downloadedBytes = downloadedBytes,
                        totalBytes = totalBytes
                    )
                }
                _uiState.value = UpdateUiState.Ready(release, file)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _uiState.value = UpdateUiState.Error(
                    error.message ?: getString(R.string.dolby_update_download_failed),
                    release
                )
            }
        }
    }

    fun install(context: Context) {
        val ready = _uiState.value as? UpdateUiState.Ready ?: return
        try {
            if (!UpdateInstaller.canRequestPackageInstalls(context)) {
                UpdateInstaller.openInstallPermissionSettings(context)
                return
            }
            UpdateInstaller.install(context, ready.file)
        } catch (error: Exception) {
            _uiState.value = UpdateUiState.Error(
                error.message ?: getString(R.string.dolby_update_install_failed),
                ready.release
            )
        }
    }

    private fun getString(resId: Int): String = getApplication<Application>().getString(resId)
}
