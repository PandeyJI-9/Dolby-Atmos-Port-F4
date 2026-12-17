/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.updater

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.lunaris.dolby.R
import org.lunaris.dolby.ui.DolbyActivity

/**
 * A tiny bridge used when an update notification opens or reuses the activity.
 */
object UpdateNavigation {
    private val _openUpdate = MutableStateFlow(false)
    val openUpdate = _openUpdate.asStateFlow()

    fun requestOpen() {
        _openUpdate.value = true
    }

    fun consume() {
        _openUpdate.value = false
    }
}

object UpdateNotifier {
    const val EXTRA_OPEN_UPDATE = "org.lunaris.dolby.extra.OPEN_UPDATE"

    private const val CHANNEL_ID = "dolby_updates"
    private const val NOTIFICATION_ID = 0x0D01
    private const val PREFS_NAME = "dolby_updater"
    private const val KEY_LAST_NOTIFIED_VERSION_CODE = "last_notified_version_code"

    fun notifyIfNeeded(context: Context, release: UpdateRelease) {
        if (!notificationsAllowed(context)) return

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getInt(KEY_LAST_NOTIFIED_VERSION_CODE, 0) >= release.versionCode) {
            return
        }

        createChannel(context)

        val openIntent = Intent(context, DolbyActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATE, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            1002,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notes = release.changelog.ifBlank {
            context.getString(R.string.dolby_update_no_changelog)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_dolby_qs)
            .setContentTitle(
                context.getString(R.string.dolby_update_notification_title, release.versionName)
            )
            .setContentText(context.getString(R.string.dolby_update_notification_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(notes))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            prefs.edit().putInt(KEY_LAST_NOTIFIED_VERSION_CODE, release.versionCode).apply()
        } catch (_: SecurityException) {
            // Notification permission can be revoked between the checks above.
        }
    }

    private fun notificationsAllowed(context: Context): Boolean {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.dolby_update_channel),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.dolby_update_channel_desc)
            setShowBadge(true)
        }
        manager.createNotificationChannel(channel)
    }
}
