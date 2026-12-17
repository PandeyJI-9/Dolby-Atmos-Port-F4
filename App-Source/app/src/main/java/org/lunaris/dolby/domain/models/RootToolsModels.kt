/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.domain.models

/** Stable identifiers written to dax-choice.conf and read by the root module. */
object DaxChoice {
    const val DEVICE = "device"
    const val GOLDEN = "golden"
    const val STOCK_A14 = "stock_a14"

    val all = listOf(DEVICE, GOLDEN, STOCK_A14)
}

object DaxHashes {
    /** Live HyperOS 1.0.9.0 A14 stock F4 tuning (85171 bytes). */
    const val STOCK_A14 = "eb91b9c0cd38250773c4a1d080c3d749fb2e295d22fe430e741f338cc8178860"

    /**
     * Safe Golden: stock A14 tuning with a small +4 max-volume boost.
     * The stock leveler, speaker optimizer, regulator, and protection remain
     * intact. The old v3 Golden is kept only so diagnostics can identify it.
     */
    const val GOLDEN = "8b0dbc230c56099bd0e4b04bd375b30aaf704c9ffd565ebae05ccb46718b6270"

    /** The withdrawn v3 Golden payload. Aggressive and unsafe at high volume. */
    const val GOLDEN_LEGACY = "b26cb0abf002176581c73c3db311e54304ff8e6c311642795d2d6e83fed2298d"
}

data class DaxStatus(
    val sha256: String? = null,
    val sizeBytes: Long? = null,
    val label: String? = null,
    val error: String? = null
)

data class ModuleStatus(
    val installed: Boolean = false,
    val enabled: Boolean = false,
    val removed: Boolean = false,
    val version: String? = null
)

data class RootToolsUiState(
    val loading: Boolean = false,
    val rootChecked: Boolean = false,
    val rootAvailable: Boolean = false,
    val suPath: String? = null,
    val rootMessage: String? = null,
    val dax: DaxStatus = DaxStatus(),
    val daxModule: ModuleStatus = ModuleStatus(),
    val sysAppModule: ModuleStatus = ModuleStatus(),
    val choice: String = DaxChoice.DEVICE,
    val busy: Boolean = false,
    val message: String? = null,
    val diagnosticsPath: String? = null,
    val isSystemApp: Boolean = false
)
