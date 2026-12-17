/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.lunaris.dolby.DolbyConstants
import org.lunaris.dolby.ui.screens.DolbyNavHost
import org.lunaris.dolby.ui.theme.DolbyTheme
import org.lunaris.dolby.ui.viewmodel.DolbyViewModel
import org.lunaris.dolby.ui.viewmodel.EqualizerViewModel
import org.lunaris.dolby.updater.UpdateCheckWorker
import org.lunaris.dolby.updater.UpdateNavigation
import org.lunaris.dolby.updater.UpdateNotifier

class DolbyActivity : ComponentActivity() {

    private val dolbyViewModel: DolbyViewModel by viewModels()
    private val equalizerViewModel: EqualizerViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        DolbyConstants.dlog(TAG, "Notification permission granted=$granted")
        dolbyViewModel.refreshBackgroundStatus()
    }
    
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    
    private var isAudioCallbackRegistered = false
    private var isActivityActive = false
    
    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
            if (isActivityActive) {
                DolbyConstants.dlog(TAG, "Audio device added")
                handler.post {
                    dolbyViewModel.updateSpeakerState()
                }
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
            if (isActivityActive) {
                DolbyConstants.dlog(TAG, "Audio device removed")
                handler.post {
                    dolbyViewModel.updateSpeakerState()
                }
            }
        }
    }
    
    private val lifecycleObserver = object : DefaultLifecycleObserver {
        
        override fun onCreate(owner: LifecycleOwner) {
            super.onCreate(owner)
            DolbyConstants.dlog(TAG, "Lifecycle: onCreate")
        }
        
        override fun onStart(owner: LifecycleOwner) {
            super.onStart(owner)
            DolbyConstants.dlog(TAG, "Lifecycle: onStart")
            isActivityActive = true
            registerAudioCallback()
            dolbyViewModel.onAppOpened()
        }
        
        override fun onResume(owner: LifecycleOwner) {
            super.onResume(owner)
            DolbyConstants.dlog(TAG, "Lifecycle: onResume")
            dolbyViewModel.updateSpeakerState()
            dolbyViewModel.refreshBackgroundStatus()
        }
        
        override fun onPause(owner: LifecycleOwner) {
            super.onPause(owner)
            DolbyConstants.dlog(TAG, "Lifecycle: onPause")
        }
        
        override fun onStop(owner: LifecycleOwner) {
            super.onStop(owner)
            DolbyConstants.dlog(TAG, "Lifecycle: onStop")
            isActivityActive = false
            if (!isChangingConfigurations) {
                unregisterAudioCallback()
            }
        }
        
        override fun onDestroy(owner: LifecycleOwner) {
            super.onDestroy(owner)
            DolbyConstants.dlog(TAG, "Lifecycle: onDestroy")
            cleanupResources()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        DolbyConstants.dlog(TAG, "Activity onCreate")
        lifecycle.addObserver(lifecycleObserver)
        handleUpdateIntent(intent)
        UpdateCheckWorker.schedule(this)
        
        setContent {
            DolbyTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    DolbyNavHost(
                        dolbyViewModel = dolbyViewModel,
                        equalizerViewModel = equalizerViewModel
                    )
                }
            }
        }

        requestNotificationPermissionIfNeeded()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val prefs = getSharedPreferences("dolby_prefs", MODE_PRIVATE)
        if (prefs.getBoolean(PREF_NOTIFICATION_PROMPTED, false)) {
            return
        }
        prefs.edit().putBoolean(PREF_NOTIFICATION_PROMPTED, true).apply()

        window.decorView.post {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    
    private fun registerAudioCallback() {
        if (!isAudioCallbackRegistered) {
            try {
                audioManager.registerAudioDeviceCallback(audioDeviceCallback, handler)
                isAudioCallbackRegistered = true
                DolbyConstants.dlog(TAG, "Audio callback registered")
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Failed to register audio callback: ${e.message}")
            }
        }
    }
    
    private fun unregisterAudioCallback() {
        if (isAudioCallbackRegistered) {
            try {
                audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
                isAudioCallbackRegistered = false
                DolbyConstants.dlog(TAG, "Audio callback unregistered")
            } catch (e: Exception) {
                DolbyConstants.dlog(TAG, "Failed to unregister audio callback: ${e.message}")
            }
        }
    }
    
    private fun cleanupResources() {
        try {
            unregisterAudioCallback()
            handler.removeCallbacksAndMessages(null)
            lifecycle.removeObserver(lifecycleObserver)
            DolbyConstants.dlog(TAG, "Resources cleaned up successfully")
        } catch (e: Exception) {
            DolbyConstants.dlog(TAG, "Error during cleanup: ${e.message}")
        }
    }
    
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUpdateIntent(intent)
    }

    private fun handleUpdateIntent(intent: Intent?) {
        val updateIntent = intent ?: return
        if (!updateIntent.getBooleanExtra(UpdateNotifier.EXTRA_OPEN_UPDATE, false)) {
            return
        }
        updateIntent.removeExtra(UpdateNotifier.EXTRA_OPEN_UPDATE)
        UpdateNavigation.requestOpen()
    }

    override fun onDestroy() {
        DolbyConstants.dlog(TAG, "Activity onDestroy")
        super.onDestroy()
    }
    
    companion object {
        private const val TAG = "DolbyActivity"
        private const val PREF_NOTIFICATION_PROMPTED =
            "notification_permission_prompted_beta42"
    }
}
