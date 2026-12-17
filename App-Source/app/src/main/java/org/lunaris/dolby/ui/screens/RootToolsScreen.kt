/*
 * Copyright (C) 2024-2025 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lunaris.dolby.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import org.lunaris.dolby.BuildConfig
import org.lunaris.dolby.R
import org.lunaris.dolby.domain.models.DaxChoice
import org.lunaris.dolby.domain.models.DaxHashes
import org.lunaris.dolby.domain.models.DaxStatus
import org.lunaris.dolby.domain.models.ModuleStatus
import org.lunaris.dolby.domain.models.RootToolsUiState
import org.lunaris.dolby.ui.components.ModernSettingsCard
import org.lunaris.dolby.ui.viewmodel.RootToolsViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RootToolsScreen(
    viewModel: RootToolsViewModel,
    navController: NavController
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showApplyDialog by remember { mutableStateOf(false) }
    var showRebootDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.root_tools_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                RootStatusCard(
                    state = state,
                    onCheckRoot = { viewModel.checkRoot() }
                )
            }

            item {
                DaxTuningCard(
                    state = state,
                    onChoice = { viewModel.setChoice(it) },
                    onApplyNow = { showApplyDialog = true }
                )
            }

            item {
                ModulesCard(state = state)
            }

            item {
                DiagnosticsCard(
                    state = state,
                    onExport = { viewModel.exportDiagnostics() },
                    onShare = {
                        val path = state.diagnosticsPath
                        if (path != null) {
                            runCatching {
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    BuildConfig.APPLICATION_ID + ".fileprovider",
                                    File(path)
                                )
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Lunaris Dolby diagnostics")
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(
                                    Intent.createChooser(intent, "Share diagnostics")
                                )
                            }
                        }
                    }
                )
            }

            item {
                RebootCard(
                    enabled = state.rootAvailable && !state.busy,
                    onReboot = { showRebootDialog = true }
                )
            }

            item {
                Text(
                    text = "Nothing here writes to /vendor directly. The dax module validates hashes and falls back to the installed file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
    }

    if (showApplyDialog) {
        AlertDialog(
            onDismissRequest = { showApplyDialog = false },
            title = { Text(stringResource(R.string.apply_confirm_title)) },
            text = { Text(stringResource(R.string.apply_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showApplyDialog = false
                    viewModel.applyNow()
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showApplyDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showRebootDialog) {
        AlertDialog(
            onDismissRequest = { showRebootDialog = false },
            title = { Text(stringResource(R.string.reboot_title)) },
            text = { Text(stringResource(R.string.reboot_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showRebootDialog = false
                    viewModel.reboot()
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showRebootDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun RootStatusCard(
    state: RootToolsUiState,
    onCheckRoot: () -> Unit
) {
    ModernSettingsCard(
        title = stringResource(R.string.root_status_title),
        icon = Icons.Default.AdminPanelSettings
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(
                            color = when {
                                state.rootAvailable -> Color(0xFF2E7D32)
                                state.rootChecked -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.outline
                            },
                            shape = CircleShape
                        )
                )
            }
            Text(
                text = when {
                    state.loading -> stringResource(R.string.root_status_checking)
                    state.rootAvailable -> stringResource(R.string.root_status_granted)
                    state.rootChecked -> stringResource(R.string.root_status_denied)
                    else -> stringResource(R.string.root_status_not_checked)
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }

        if (state.rootAvailable || state.suPath != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "su: ${state.suPath ?: "not found"}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!state.rootAvailable && state.rootChecked && !state.loading) {
            state.rootMessage?.let {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = onCheckRoot,
            enabled = !state.loading
        ) {
            Icon(
                if (state.rootChecked) Icons.Default.Refresh else Icons.Default.Security,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                stringResource(
                    if (state.rootChecked) R.string.root_refresh else R.string.root_check
                )
            )
        }
    }
}

@Composable
private fun DaxTuningCard(
    state: RootToolsUiState,
    onChoice: (String) -> Unit,
    onApplyNow: () -> Unit
) {
    ModernSettingsCard(
        title = stringResource(R.string.dax_tuning_title),
        icon = Icons.Default.GraphicEq
    ) {
        Text(
            text = stringResource(R.string.dax_tuning_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))
        ActiveDaxStatus(state.dax)

        if (state.dax.sha256 == DaxHashes.GOLDEN_LEGACY) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Text(
                    text = stringResource(R.string.dax_legacy_warning),
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        DaxChoiceRow(
            title = stringResource(R.string.dax_choice_device_title),
            subtitle = stringResource(R.string.dax_choice_device_desc),
            selected = state.choice == DaxChoice.DEVICE,
            onClick = { onChoice(DaxChoice.DEVICE) }
        )
        DaxChoiceRow(
            title = stringResource(R.string.dax_choice_golden_title),
            subtitle = stringResource(R.string.dax_choice_golden_desc),
            selected = state.choice == DaxChoice.GOLDEN,
            onClick = { onChoice(DaxChoice.GOLDEN) }
        )
        DaxChoiceRow(
            title = stringResource(R.string.dax_choice_stock_title),
            subtitle = stringResource(R.string.dax_choice_stock_desc),
            selected = state.choice == DaxChoice.STOCK_A14,
            onClick = { onChoice(DaxChoice.STOCK_A14) }
        )

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(
                when {
                    !state.rootAvailable -> R.string.module_root_hint
                    state.daxModule.installed -> R.string.dax_apply_next_reboot
                    else -> R.string.dax_module_required
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onApplyNow,
            enabled = state.rootAvailable && state.daxModule.installed && !state.busy
        ) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.dax_apply_now))
        }
    }
}

@Composable
private fun ActiveDaxStatus(dax: DaxStatus) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = dax.label ?: stringResource(R.string.dax_unknown),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = dax.sha256 ?: dax.error ?: "—",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = if (dax.error != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            dax.sizeBytes?.let {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$it bytes",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DaxChoiceRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick
        )
        Spacer(modifier = Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ModulesCard(state: RootToolsUiState) {
    ModernSettingsCard(
        title = stringResource(R.string.modules_title),
        icon = Icons.Default.Extension
    ) {
        if (!state.rootChecked) {
            Text(
                text = stringResource(R.string.module_root_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else if (!state.rootAvailable) {
            Text(
                text = stringResource(R.string.module_root_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        } else {
            ModuleStatusRow(
                label = stringResource(R.string.module_dax),
                status = state.daxModule
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
            ModuleStatusRow(
                label = stringResource(R.string.module_sysapp),
                status = state.sysAppModule
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
        Text(
            text = stringResource(R.string.settings_integration_title),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = stringResource(
                if (state.isSystemApp) {
                    R.string.settings_integration_system
                } else {
                    R.string.settings_integration_user
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_integration_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ModuleStatusRow(label: String, status: ModuleStatus) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = when {
                    !status.installed -> stringResource(R.string.module_missing)
                    status.removed -> stringResource(R.string.module_removed)
                    !status.enabled -> stringResource(R.string.module_disabled)
                    else -> stringResource(R.string.module_installed)
                },
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    !status.installed -> MaterialTheme.colorScheme.onSurfaceVariant
                    status.enabled -> Color(0xFF2E7D32)
                    else -> MaterialTheme.colorScheme.error
                }
            )
        }
        status.version?.let {
            Text(
                text = stringResource(R.string.module_version, it),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DiagnosticsCard(
    state: RootToolsUiState,
    onExport: () -> Unit,
    onShare: () -> Unit
) {
    ModernSettingsCard(
        title = stringResource(R.string.diagnostics_title),
        icon = Icons.Default.BugReport
    ) {
        Text(
            text = stringResource(R.string.diagnostics_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.diagnosticsPath?.let {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onExport,
                enabled = !state.busy
            ) {
                Icon(
                    Icons.Default.Save,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.diagnostics_export))
            }
            OutlinedButton(
                onClick = onShare,
                enabled = state.diagnosticsPath != null
            ) {
                Icon(
                    Icons.Default.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.diagnostics_share))
            }
        }
    }
}

@Composable
private fun RebootCard(
    enabled: Boolean,
    onReboot: () -> Unit
) {
    ModernSettingsCard(
        title = stringResource(R.string.reboot_title),
        icon = Icons.Default.RestartAlt
    ) {
        Text(
            text = stringResource(R.string.reboot_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onReboot,
            enabled = enabled,
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            )
        ) {
            Icon(
                Icons.Default.RestartAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.reboot_button))
        }
    }
}
