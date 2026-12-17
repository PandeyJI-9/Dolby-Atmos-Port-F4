/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import org.lunaris.dolby.R
import org.lunaris.dolby.data.DolbyRepository
import org.lunaris.dolby.data.DolbyRepositoryProvider

class DolbyTileService : TileService() {

    private var repository: DolbyRepository? = null

    private fun repo(): DolbyRepository =
        repository ?: DolbyRepositoryProvider.acquire(applicationContext).also { repository = it }

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val enabled = repo().getDolbyEnabled()
        repo().setDolbyEnabled(!enabled)
        updateTile()
    }

    private fun updateTile() {
        qsTile?.apply {
            val enabled = repo().getDolbyEnabled()
            state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            subtitle = getProfileName()
            updateTile()
        }
    }

    override fun onDestroy() {
        if (repository != null) {
            DolbyRepositoryProvider.release()
            repository = null
        }
        super.onDestroy()
    }

    private fun getProfileName(): String {
        val profile = repo().getCurrentProfile()
        val profiles = resources.getStringArray(R.array.dolby_profile_entries)
        val profileValues = resources.getStringArray(R.array.dolby_profile_values)
        
        return try {
            val index = profileValues.indexOf(profile.toString())
            if (index != -1) profiles[index] else getString(R.string.dolby_unknown)
        } catch (e: Exception) {
            getString(R.string.dolby_unknown)
        }
    }
}
