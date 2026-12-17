/*
 * Copyright (C) 2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.data

import android.content.Context

/**
 * A single DAP effect per process. The UI has two ViewModels and the services
 * live in :dolby_core; opening one effect per owner makes the clients fight
 * over effect control and causes avoidable audio-thread churn.
 */
object DolbyRepositoryProvider {

    private var repository: DolbyRepository? = null
    private var references = 0

    @Synchronized
    fun acquire(context: Context): DolbyRepository {
        val existing = repository
        if (existing != null) {
            references++
            return existing
        }
        val created = DolbyRepository(context.applicationContext)
        repository = created
        references = 1
        return created
    }

    @Synchronized
    fun release() {
        if (references > 0) references--
        if (references == 0) {
            runCatching { repository?.close() }
            repository = null
        }
    }
}
