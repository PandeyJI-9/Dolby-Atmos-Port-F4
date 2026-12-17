/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.updater

import java.io.File

/**
 * One release described by the repository update manifest.
 */
data class UpdateRelease(
    val versionName: String,
    val versionCode: Int,
    val title: String,
    val changelog: String,
    val releaseUrl: String,
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256: String?,
    val publishedAt: String
)

sealed interface UpdateCheckResult {
    data object UpToDate : UpdateCheckResult
    data class Available(val release: UpdateRelease) : UpdateCheckResult
}

sealed interface UpdateUiState {
    data object Idle : UpdateUiState

    data object Checking : UpdateUiState

    data object UpToDate : UpdateUiState

    data class Available(val release: UpdateRelease) : UpdateUiState

    data class Downloading(
        val release: UpdateRelease,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateUiState

    data class Ready(
        val release: UpdateRelease,
        val file: File
    ) : UpdateUiState

    data class Error(
        val message: String,
        val release: UpdateRelease? = null
    ) : UpdateUiState
}
