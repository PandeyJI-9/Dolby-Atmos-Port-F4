/*
 * SPDX-FileCopyrightText: 2026 kenway214
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.content.SharedPreferences
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.lunaris.dolby.DolbyConstants
import org.lunaris.dolby.R
import org.lunaris.dolby.data.DeviceStateManager
import org.lunaris.dolby.data.DolbyRepository
import org.lunaris.dolby.data.DolbyRepositoryProvider
import org.lunaris.dolby.ui.DolbyActivity
import org.lunaris.dolby.utils.AudioRouteHelper

class DolbyEffectService : Service() {

    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private val dolbyPrefs: SharedPreferences by lazy {
        getSharedPreferences("dolby_prefs", Context.MODE_PRIVATE)
    }
    private val isDeviceStateMemoryEnabled: Boolean
        get() = dolbyPrefs.getBoolean(DolbyConstants.PREF_DEVICE_STATE_MEMORY, false)
    private val isKeepAliveEnabled: Boolean
        get() = dolbyPrefs.getBoolean(DolbyConstants.PREF_KEEP_ALIVE, true)
    private lateinit var handlerThread: HandlerThread
    private lateinit var handler: Handler
    private lateinit var repository: DolbyRepository
    private lateinit var deviceStateManager: DeviceStateManager
    private var previousActiveDevice: AudioDeviceInfo? = null

    @Suppress("DEPRECATION")
    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>?) {
            val isRecording = configs?.isNotEmpty() == true
            repository.setCallActive(isRecording)
            if (!isRecording) {
                // Post delayed restore to guarantee Dolby reactivates once telephony audio mode fully transitions back to normal
                handler.postDelayed({ repository.applySavedState() }, 500)
                handler.postDelayed({ repository.applySavedState() }, 1200)
            }
        }
    }

    private val systemSettingsObserver = object : android.database.ContentObserver(null) {
        override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
            super.onChange(selfChange, uri)
            handler.post { syncWithSystemSettings() }
        }
    }

    private fun syncWithSystemSettings() {
        try {
            val dolbyOpen = android.provider.Settings.System.getInt(contentResolver, "dolby_open", -1)
            val v2Sound = android.provider.Settings.System.getInt(contentResolver, "v2_sound_effect", -1)
            val sysVal = if (dolbyOpen != -1) dolbyOpen else v2Sound
            if (sysVal != -1) {
                val shouldBeEnabled = sysVal == 1
                if (repository.getDolbyEnabled() != shouldBeEnabled) {
                    Log.d(TAG, "Syncing with HyperOS system QS tile: enabled=$shouldBeEnabled")
                    repository.setDolbyEnabled(shouldBeEnabled)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to sync system settings: ${e.message}")
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
            Log.d(TAG, "Devices added: ${addedDevices.map { it.debugString() }}")
            handleDeviceChange()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
            Log.d(TAG, "Devices removed: ${removedDevices.map { it.debugString() }}")
            if (isDeviceStateMemoryEnabled) {
                removedDevices.forEach { device ->
                    val key = deviceStateManager.deviceKey(device)
                    Log.d(TAG, "Snapshotting state for removed device: $key")
                    deviceStateManager.saveSnapshot(key, repository)
                }
            }
            handleDeviceChange()
        }
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>?) {
            val isActive = configs?.any { config ->
                try {
                    val method = config.javaClass.getMethod("isActive")
                    method.invoke(config) as? Boolean == true
                } catch (e: Exception) {
                    true
                }
            } == true
            if (isActive) {
                repository.applySavedState()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        if (isKeepAliveEnabled) {
            applyForegroundMode(true)
        }
        handlerThread = HandlerThread("DolbyEffectService").also { it.start() }
        handler = Handler(handlerThread.looper)
        repository = DolbyRepositoryProvider.acquire(this)
        deviceStateManager = DeviceStateManager(this)

        handler.post {
            try {
                val currentDevice = getCurrentOutputDevice()
                if (currentDevice != null) {
                    previousActiveDevice = currentDevice
                    if (isDeviceStateMemoryEnabled) {
                        val key = deviceStateManager.deviceKey(currentDevice)
                        val restored = deviceStateManager.restoreSnapshot(key, repository)
                        if (!restored) repository.applySavedState()
                    } else {
                        repository.applySavedState()
                    }
                } else {
                    repository.applySavedState()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to initialize audio state", e)
            }
        }

        audioManager.registerAudioDeviceCallback(audioDeviceCallback, handler)
        audioManager.registerAudioPlaybackCallback(playbackCallback, handler)

        audioManager.registerAudioRecordingCallback(recordingCallback, handler)

        try {
            contentResolver.registerContentObserver(
                android.provider.Settings.System.getUriFor("dolby_open"),
                false,
                systemSettingsObserver
            )
            contentResolver.registerContentObserver(
                android.provider.Settings.System.getUriFor("v2_sound_effect"),
                false,
                systemSettingsObserver
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register system settings observer", e)
        }

        Log.d(TAG, "Dolby effect service created")
    }

    private fun handleDeviceChange() {
        val newDevice = getCurrentOutputDevice()
        val oldDevice = previousActiveDevice

        if (oldDevice != null) {
            if (isDeviceStateMemoryEnabled) {
                val oldKey = deviceStateManager.deviceKey(oldDevice)
                Log.d(TAG, "Saving snapshot for previous device: $oldKey")
                deviceStateManager.saveSnapshot(oldKey, repository)
            }
        }

        if (newDevice != null) {
            val newKey = deviceStateManager.deviceKey(newDevice)
            if (isDeviceStateMemoryEnabled) {
                Log.d(TAG, "Restoring snapshot for new device: $newKey")
                val restored = deviceStateManager.restoreSnapshot(newKey, repository)
                if (!restored) {
                    Log.d(TAG, "First time device, applying saved state as base")
                    repository.applySavedState()
                }
            } else {
                Log.d(TAG, "Device state memory disabled, applying saved state")
                repository.applySavedState()
            }
            previousActiveDevice = newDevice
        } else {
            repository.updateSpeakerState()
            repository.applySavedState()
            previousActiveDevice = null
        }
    }

    private fun getCurrentOutputDevice(): AudioDeviceInfo? =
        AudioRouteHelper.getActiveOutputDevice(this, audioManager)

    private fun AudioDeviceInfo.debugString(): String =
        "name=$productName,type=$type,id=$id,address=$address,isSink=$isSink"

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_SET_KEEP_ALIVE) {
            val enabled = intent.getBooleanExtra(EXTRA_KEEP_ALIVE, isKeepAliveEnabled)
            applyForegroundMode(enabled)
        } else if (isKeepAliveEnabled) {
            applyForegroundMode(true)
        }
        handler.post { repository.applySavedState() }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (isDeviceStateMemoryEnabled) {
            previousActiveDevice?.let { device ->
                val key = deviceStateManager.deviceKey(device)
                deviceStateManager.saveSnapshot(key, repository)
            }
        }
        audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        audioManager.unregisterAudioPlaybackCallback(playbackCallback)
        audioManager.unregisterAudioRecordingCallback(recordingCallback)
        try {
            contentResolver.unregisterContentObserver(systemSettingsObserver)
        } catch (_: Exception) {}
        handler.removeCallbacksAndMessages(null)
        handlerThread.quitSafely()
        DolbyRepositoryProvider.release()
        Log.d(TAG, "Dolby effect service destroyed")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.dolby_keep_alive_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.dolby_keep_alive_channel_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, DolbyActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_dolby_qs)
            .setContentTitle(getString(R.string.dolby_keep_alive_notification_title))
            .setContentText(getString(R.string.dolby_keep_alive_notification_text))
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun applyForegroundMode(enabled: Boolean) {
        try {
            if (enabled) {
                val notification = buildNotification()
                if (Build.VERSION.SDK_INT >= 34) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                Log.d(TAG, "Background keep-alive foreground mode enabled")
            } else {
                stopForeground(STOP_FOREGROUND_REMOVE)
                Log.d(TAG, "Background keep-alive foreground mode disabled")
            }
        } catch (e: Exception) {
            // The service can still hold the effect in the background; it is
            // simply more likely to be reclaimed under memory pressure.
            Log.w(TAG, "Could not change foreground mode: ${e.message}")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "DolbyEffectService"
        private const val CHANNEL_ID = "dolby_keep_alive"
        private const val NOTIFICATION_ID = 0xD01B
        private const val ACTION_SET_KEEP_ALIVE = "org.lunaris.dolby.action.SET_KEEP_ALIVE"
        private const val EXTRA_KEEP_ALIVE = "keep_alive"

        fun start(context: Context) {
            val intent = Intent(context, DolbyEffectService::class.java)
            val keepAlive = context.getSharedPreferences("dolby_prefs", Context.MODE_PRIVATE)
                .getBoolean(DolbyConstants.PREF_KEEP_ALIVE, true)
            try {
                if (keepAlive) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "startService failed, retrying as background service: ${e.message}")
                runCatching { context.startService(intent) }
            }
        }

        fun updateKeepAlive(context: Context, enabled: Boolean) {
            val intent = Intent(context, DolbyEffectService::class.java)
                .setAction(ACTION_SET_KEEP_ALIVE)
                .putExtra(EXTRA_KEEP_ALIVE, enabled)
            try {
                if (enabled) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not update keep-alive mode: ${e.message}")
                runCatching { context.startService(intent) }
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, DolbyEffectService::class.java)
            context.stopService(intent)
        }
    }
}
