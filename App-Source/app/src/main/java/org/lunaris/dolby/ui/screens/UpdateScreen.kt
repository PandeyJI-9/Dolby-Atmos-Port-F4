/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import org.lunaris.dolby.BuildConfig
import org.lunaris.dolby.R
import org.lunaris.dolby.ui.components.ModernSettingsCard
import org.lunaris.dolby.ui.viewmodel.UpdateViewModel
import org.lunaris.dolby.updater.UpdateRelease
import org.lunaris.dolby.updater.UpdateUiState
import java.util.Locale

@Composable
fun UpdateCard(
    viewModel: UpdateViewModel,
    navController: NavController
) {
    val state by viewModel.uiState.collectAsState()

    ModernSettingsCard(
        title = stringResource(R.string.dolby_update_title),
        icon = Icons.Default.NewReleases
    ) {
        when (val current = state) {
            UpdateUiState.Checking -> {
                UpdateStatusRow(
                    icon = null,
                    title = stringResource(R.string.dolby_update_card_checking),
                    caption = null,
                    trailing = {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp
                        )
                    }
                )
            }

            UpdateUiState.UpToDate -> {
                UpdateStatusRow(
                    icon = Icons.Default.CheckCircle,
                    title = stringResource(
                        R.string.dolby_update_card_up_to_date,
                        BuildConfig.VERSION_NAME
                    ),
                    caption = stringResource(R.string.dolby_update_verification_note),
                    trailing = {
                        TextButton(onClick = { viewModel.checkForUpdates() }) {
                            Text(stringResource(R.string.dolby_update_check_again))
                        }
                    }
                )
            }

            is UpdateUiState.Available -> {
                UpdateStatusRow(
                    icon = Icons.Default.NewReleases,
                    title = stringResource(
                        R.string.dolby_update_card_available,
                        current.release.versionName
                    ),
                    caption = current.release.title,
                    trailing = {
                        TextButton(
                            onClick = {
                                navController.navigate(Screen.Update.route) {
                                    launchSingleTop = true
                                }
                            }
                        ) {
                            Text(stringResource(R.string.dolby_update_card_open))
                        }
                    }
                )
            }

            is UpdateUiState.Downloading -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize()
                ) {
                    UpdateStatusRow(
                        icon = Icons.Default.Download,
                        title = stringResource(
                            R.string.dolby_update_card_downloading,
                            current.release.versionName,
                            (current.progress * 100).toInt()
                        ),
                        caption = null,
                        trailing = {
                            TextButton(
                                onClick = {
                                    navController.navigate(Screen.Update.route) {
                                        launchSingleTop = true
                                    }
                                }
                            ) {
                                Text(stringResource(R.string.dolby_update_card_open))
                            }
                        }
                    )
                    LinearProgressIndicator(
                        progress = { current.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    )
                }
            }

            is UpdateUiState.Ready -> {
                UpdateStatusRow(
                    icon = Icons.Default.CheckCircle,
                    title = stringResource(
                        R.string.dolby_update_card_ready,
                        current.release.versionName
                    ),
                    caption = stringResource(R.string.dolby_update_verification_note),
                    trailing = {
                        TextButton(
                            onClick = {
                                navController.navigate(Screen.Update.route) {
                                    launchSingleTop = true
                                }
                            }
                        ) {
                            Text(stringResource(R.string.dolby_update_card_open))
                        }
                    }
                )
            }

            is UpdateUiState.Error -> {
                UpdateStatusRow(
                    icon = Icons.Default.Error,
                    title = stringResource(R.string.dolby_update_card_error),
                    caption = current.message,
                    trailing = {
                        if (current.release == null) {
                            TextButton(onClick = { viewModel.checkForUpdates() }) {
                                Text(stringResource(R.string.dolby_update_card_retry))
                            }
                        } else {
                            TextButton(
                                onClick = {
                                    navController.navigate(Screen.Update.route) {
                                        launchSingleTop = true
                                    }
                                }
                            ) {
                                Text(stringResource(R.string.dolby_update_card_open))
                            }
                        }
                    }
                )
            }

            UpdateUiState.Idle -> {
                UpdateStatusRow(
                    icon = Icons.Default.Refresh,
                    title = stringResource(R.string.dolby_update_card_idle),
                    caption = null,
                    trailing = {
                        TextButton(onClick = { viewModel.checkForUpdates() }) {
                            Text(stringResource(R.string.dolby_update_check))
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun UpdateStatusRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    title: String,
    caption: String?,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (!caption.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        trailing()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateScreen(
    viewModel: UpdateViewModel,
    navController: NavController
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val release = state.releaseOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.dolby_update_title),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.navigateUp() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.dolby_update_later),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            UpdateHero(state = state)

            Text(
                text = updateTitle(state),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = updateDescription(state),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            Spacer(modifier = Modifier.height(20.dp))
            VersionRow(release = release)

            AnimatedVisibility(
                visible = release != null,
                enter = fadeIn(animationSpec = tween(350)) +
                    expandVertically(animationSpec = tween(350)),
                exit = fadeOut(animationSpec = tween(200)) +
                    shrinkVertically(animationSpec = tween(200))
            ) {
                if (release != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                            .animateContentSize()
                    ) {
                        ReleaseNotesCard(release = release, context = context)
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
            UpdateActions(
                state = state,
                context = context,
                onCheck = viewModel::checkForUpdates,
                onDownload = viewModel::downloadUpdate,
                onInstall = { viewModel.install(context) },
                onLater = { navController.navigateUp() }
            )
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun UpdateHero(state: UpdateUiState) {
    val transition = rememberInfiniteTransition(label = "updateHeroPulse")
    val scale by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "updateHeroScale"
    )
    val glowAlpha by transition.animateFloat(
        initialValue = 0.18f,
        targetValue = 0.42f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "updateHeroGlow"
    )

    val icon = when (state) {
        is UpdateUiState.Available -> Icons.Default.NewReleases
        is UpdateUiState.Downloading -> Icons.Default.Download
        is UpdateUiState.Ready, UpdateUiState.UpToDate -> Icons.Default.CheckCircle
        is UpdateUiState.Error -> Icons.Default.Error
        else -> Icons.Default.Refresh
    }
    val container = when (state) {
        is UpdateUiState.Error -> MaterialTheme.colorScheme.errorContainer
        is UpdateUiState.Ready, UpdateUiState.UpToDate -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val tint = when (state) {
        is UpdateUiState.Error -> MaterialTheme.colorScheme.onErrorContainer
        is UpdateUiState.Ready, UpdateUiState.UpToDate -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(168.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(150.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = glowAlpha
                }
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                            Color.Transparent
                        )
                    ),
                    shape = CircleShape
                )
        )
        Surface(
            modifier = Modifier.size(104.dp),
            shape = CircleShape,
            color = container,
            tonalElevation = 8.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(48.dp)
                )
            }
        }
    }
}

@Composable
private fun VersionRow(release: UpdateRelease?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        VersionTile(
            label = stringResource(R.string.dolby_update_current_version),
            value = BuildConfig.VERSION_NAME,
            modifier = Modifier.weight(1f)
        )
        if (release != null) {
            VersionTile(
                label = stringResource(R.string.dolby_update_latest_version),
                value = release.versionName,
                modifier = Modifier.weight(1f),
                highlighted = true
            )
        }
    }
}

@Composable
private fun VersionTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (highlighted) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (highlighted) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

@Composable
private fun ReleaseNotesCard(release: UpdateRelease, context: Context) {
    val date = release.publishedAt
        .take(10)
        .takeIf { it.length == 10 && it != "null" }
        ?: stringResource(R.string.dolby_update_release_date_unknown)
    val size = if (release.sizeBytes > 0L) {
        formatBytes(release.sizeBytes)
    } else {
        stringResource(R.string.dolby_update_size_unknown)
    }

    ModernSettingsCard(
        title = stringResource(R.string.dolby_update_whats_new),
        icon = Icons.Default.NewReleases
    ) {
        Text(
            text = release.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(
                R.string.dolby_update_release_details,
                release.versionName,
                date,
                size
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.dolby_update_version_code, release.versionCode),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 14.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )
        Text(
            text = release.changelog.ifBlank {
                stringResource(R.string.dolby_update_no_changelog)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            lineHeight = MaterialTheme.typography.bodyMedium.lineHeight
        )
        if (release.releaseUrl.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(onClick = { openUrl(context, release.releaseUrl) }) {
                Icon(
                    imageVector = Icons.Default.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.dolby_update_open_github))
            }
        }
    }
}

@Composable
private fun UpdateActions(
    state: UpdateUiState,
    context: Context,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onLater: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (state) {
            UpdateUiState.Checking -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = stringResource(R.string.dolby_update_checking_title),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            UpdateUiState.UpToDate -> {
                Button(
                    onClick = onCheck,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.dolby_update_check_again))
                }
                TextButton(onClick = onLater) {
                    Text(stringResource(R.string.dolby_update_later))
                }
            }

            is UpdateUiState.Available -> {
                Button(
                    onClick = onDownload,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Download, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.dolby_update_download))
                }
                TextButton(onClick = onLater) {
                    Text(stringResource(R.string.dolby_update_later))
                }
            }

            is UpdateUiState.Downloading -> {
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(10.dp))
                val progressText = if (state.totalBytes > 0L) {
                    stringResource(
                        R.string.dolby_update_progress,
                        (state.progress * 100).toInt(),
                        formatBytes(state.downloadedBytes),
                        formatBytes(state.totalBytes)
                    )
                } else {
                    stringResource(
                        R.string.dolby_update_progress_unknown,
                        formatBytes(state.downloadedBytes)
                    )
                }
                Text(
                    text = progressText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.dolby_update_verification_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            is UpdateUiState.Ready -> {
                Button(
                    onClick = onInstall,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.dolby_update_install))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.dolby_update_install_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                TextButton(onClick = onLater) {
                    Text(stringResource(R.string.dolby_update_later))
                }
            }

            is UpdateUiState.Error -> {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (state.release != null) onDownload() else onCheck()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        stringResource(
                            if (state.release != null) {
                                R.string.dolby_update_retry
                            } else {
                                R.string.dolby_update_check_again
                            }
                        )
                    )
                }
                if (state.release != null) {
                    TextButton(onClick = onCheck) {
                        Text(stringResource(R.string.dolby_update_check_again))
                    }
                } else {
                    TextButton(onClick = onLater) {
                        Text(stringResource(R.string.dolby_update_later))
                    }
                }
            }

            UpdateUiState.Idle -> {
                Button(
                    onClick = onCheck,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.dolby_update_check))
                }
            }
        }
    }
}

@Composable
private fun updateTitle(state: UpdateUiState): String = when (state) {
    UpdateUiState.Checking -> stringResource(R.string.dolby_update_checking_title)
    UpdateUiState.UpToDate -> stringResource(R.string.dolby_update_up_to_date_title)
    is UpdateUiState.Available -> stringResource(R.string.dolby_update_available_title)
    is UpdateUiState.Downloading -> stringResource(R.string.dolby_update_downloading_title)
    is UpdateUiState.Ready -> stringResource(R.string.dolby_update_ready_title)
    is UpdateUiState.Error -> stringResource(R.string.dolby_update_error_title)
    UpdateUiState.Idle -> stringResource(R.string.dolby_update_title)
}

@Composable
private fun updateDescription(state: UpdateUiState): String = when (state) {
    UpdateUiState.Checking -> stringResource(R.string.dolby_update_checking_desc)
    UpdateUiState.UpToDate -> stringResource(
        R.string.dolby_update_up_to_date_desc,
        BuildConfig.VERSION_NAME
    )
    is UpdateUiState.Available -> stringResource(
        R.string.dolby_update_available_desc,
        state.release.versionName
    )
    is UpdateUiState.Downloading -> stringResource(R.string.dolby_update_downloading_desc)
    is UpdateUiState.Ready -> stringResource(R.string.dolby_update_ready_desc)
    is UpdateUiState.Error -> state.message
    UpdateUiState.Idle -> stringResource(R.string.dolby_update_idle_desc)
}

private fun UpdateUiState.releaseOrNull(): UpdateRelease? = when (this) {
    is UpdateUiState.Available -> release
    is UpdateUiState.Downloading -> release
    is UpdateUiState.Ready -> release
    is UpdateUiState.Error -> release
    else -> null
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val megabytes = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", megabytes)
}

private fun openUrl(context: Context, url: String) {
    if (url.isBlank()) return
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        // The release page is optional; keep the updater usable offline.
    }
}
