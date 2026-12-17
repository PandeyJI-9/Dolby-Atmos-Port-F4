/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import org.lunaris.dolby.R
import org.lunaris.dolby.domain.models.BackgroundStatus

@Composable
fun BackgroundStatusCard(
    status: BackgroundStatus,
    onRefresh: () -> Unit,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showHelp by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { onRefresh() }

    LaunchedEffect(Unit) {
        onRefresh()
    }

    ModernSettingsCard(
        title = stringResource(R.string.dolby_background_status_title),
        icon = Icons.Default.Shield,
        modifier = modifier
    ) {
        if (status.needsAttention) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.dolby_background_status_attention),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        BackgroundStatusRow(
            title = stringResource(R.string.dolby_background_status_notifications),
            value = stringResource(
                if (status.notificationsAllowed) {
                    R.string.dolby_background_status_allowed
                } else {
                    R.string.dolby_background_status_blocked
                }
            ),
            healthy = status.notificationsAllowed,
            action = {
                TextButton(onClick = {
                    if (status.notificationsAllowed ||
                        hasNotificationPermission(context) ||
                        wasNotificationPermissionAsked(context)
                    ) {
                        openNotificationSettings(context)
                    } else {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }) {
                    Text(
                        stringResource(
                            if (status.notificationsAllowed) {
                                R.string.dolby_background_status_notification_settings
                            } else if (wasNotificationPermissionAsked(context)) {
                                R.string.dolby_background_status_notification_settings
                            } else {
                                R.string.dolby_background_status_allow_notifications
                            }
                        )
                    )
                }
            }
        )

        BackgroundStatusRow(
            title = stringResource(R.string.dolby_background_status_battery),
            value = stringResource(
                if (status.batteryUnrestricted) {
                    R.string.dolby_background_status_unrestricted
                } else {
                    R.string.dolby_background_status_optimized
                }
            ),
            healthy = status.batteryUnrestricted,
            action = {
                TextButton(onClick = { requestBatteryUnrestricted(context) }) {
                    Text(stringResource(R.string.dolby_background_status_battery_settings))
                }
            }
        )

        BackgroundStatusRow(
            title = stringResource(R.string.dolby_background_status_controller),
            value = stringResource(
                when {
                    !status.keepAliveEnabled -> R.string.dolby_background_status_disabled
                    status.controllerRunning -> R.string.dolby_background_status_running
                    else -> R.string.dolby_background_status_stopped
                }
            ),
            healthy = !status.keepAliveEnabled || status.controllerRunning,
            action = {
                if (status.keepAliveEnabled) {
                    TextButton(onClick = onRestart) {
                        Text(stringResource(R.string.dolby_background_status_restart))
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.dolby_background_status_refresh))
            }
            OutlinedButton(
                onClick = { showHelp = true },
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.dolby_background_status_hyperos_help))
            }
        }
    }

    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Memory,
                    contentDescription = null
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.dolby_background_status_hyperos_title),
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.dolby_background_status_hyperos_text),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = {
                    openAppInfo(context)
                    showHelp = false
                }) {
                    Text(stringResource(R.string.dolby_background_status_open_app_info))
                }
            },
            dismissButton = {
                TextButton(onClick = { showHelp = false }) {
                    Text(stringResource(R.string.dolby_background_status_close))
                }
            }
        )
    }
}

@Composable
fun BackgroundWarningBanner(
    status: BackgroundStatus,
    onRefresh: () -> Unit,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val needsAttention = status.needsAttention
    if (!needsAttention) return

    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { onRefresh() }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.dolby_background_status_banner_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(
                    if (!status.notificationsAllowed) {
                        R.string.dolby_background_status_banner_notifications
                    } else {
                        R.string.dolby_background_status_banner_controller
                    }
                ),
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        when {
                            !status.notificationsAllowed &&
                                !hasNotificationPermission(context) &&
                                !wasNotificationPermissionAsked(context) ->
                                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            !status.notificationsAllowed ->
                                openNotificationSettings(context)
                            else -> onRestart()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Icon(
                        imageVector = if (!status.notificationsAllowed) {
                            Icons.Default.NotificationsActive
                        } else {
                            Icons.Default.RestartAlt
                        },
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        stringResource(
                            when {
                                !status.notificationsAllowed &&
                                    !hasNotificationPermission(context) &&
                                    !wasNotificationPermissionAsked(context) ->
                                    R.string.dolby_background_status_allow_notifications
                                !status.notificationsAllowed ->
                                    R.string.dolby_background_status_notification_settings
                                else -> R.string.dolby_background_status_restart
                            }
                        )
                    )
                }
                TextButton(onClick = { openAppInfo(context) }) {
                    Text(stringResource(R.string.dolby_background_status_open_app_info))
                }
            }
        }
    }
}

@Composable
private fun BackgroundStatusRow(
    title: String,
    value: String,
    healthy: Boolean,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (healthy) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (healthy) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }
        }
        action?.invoke()
    }
}

private const val PREF_NOTIFICATION_PROMPTED =
    "notification_permission_prompted_beta42"

private fun hasNotificationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED

private fun wasNotificationPermissionAsked(context: Context): Boolean =
    context.getSharedPreferences("dolby_prefs", Context.MODE_PRIVATE)
        .getBoolean(PREF_NOTIFICATION_PROMPTED, false)

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
        .onFailure { openAppInfo(context) }
}

private fun openAppInfo(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun requestBatteryUnrestricted(context: Context) {
    val intent = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
        .onFailure {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(fallback) }
        }
}
