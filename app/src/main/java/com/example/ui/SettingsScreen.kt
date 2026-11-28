package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CopyPadStorage
import com.example.data.StoragePermissionHelper
import com.example.ui.theme.SuccessGreen
import com.example.viewmodel.CopyPadViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: CopyPadViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsState()
    val hasAllFilesAccess by viewModel.hasAllFilesAccess.collectAsState()
    val history by viewModel.history.collectAsState()

    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showResetDefaultsDialog by remember { mutableStateOf(false) }

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshStorageState(forceReloadFromDisk = true)
    }

    // Back gesture/button returns to CopyPad home screen instead of exiting app
    BackHandler {
        onNavigateBack()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold
                        )
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Storage & Files Section
                item(key = "storage_section") {
                    SettingsSectionCard(
                        title = stringResource(R.string.storage_section_title),
                        icon = Icons.Default.FolderOpen
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (hasAllFilesAccess) Icons.Default.CheckCircle else Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = if (hasAllFilesAccess) SuccessGreen else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = if (hasAllFilesAccess) {
                                            stringResource(R.string.storage_granted)
                                        } else {
                                            stringResource(R.string.storage_not_granted)
                                        },
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (hasAllFilesAccess) {
                                            "Writing directly to /sdcard/ files"
                                        } else {
                                            "Using app-private fallback until access is granted"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        StoragePathRow(
                            label = "Settings file",
                            path = CopyPadStorage.DISPLAY_SETTINGS_PATH,
                            isActive = hasAllFilesAccess
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        StoragePathRow(
                            label = "Clipboard XML",
                            path = CopyPadStorage.DISPLAY_CLIPBOARD_PATH,
                            isActive = hasAllFilesAccess
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!hasAllFilesAccess) {
                                Button(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                            StoragePermissionHelper.launchAllFilesAccessSettings(context)
                                        } else {
                                            legacyStorageLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.READ_EXTERNAL_STORAGE,
                                                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                                                )
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_grant_storage_button"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(stringResource(R.string.storage_grant_action))
                                }
                            }

                            FilledTonalButton(
                                onClick = {
                                    viewModel.refreshStorageState(forceReloadFromDisk = true)
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(
                                            if (viewModel.hasAllFilesAccess.value) {
                                                "Reloaded from /sdcard/.copypad and /sdcard/.copypad_clipboard"
                                            } else {
                                                "Grant All Files Access to sync with /sdcard/"
                                            }
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_reload_files_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.setting_reload_files_title))
                            }
                        }
                    }
                }

                // 2. Clipboard & Auto-Copy Section
                item(key = "clipboard_section") {
                    SettingsSectionCard(
                        title = stringResource(R.string.clipboard_section_title),
                        icon = Icons.Default.ContentCopy
                    ) {
                        SettingsSwitchRow(
                            title = stringResource(R.string.setting_auto_copy_title),
                            description = stringResource(R.string.setting_auto_copy_desc),
                            checked = settings.autoCopyOnExit,
                            testTag = "setting_auto_copy_switch",
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(autoCopyOnExit = enabled) }
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        SettingsSwitchRow(
                            title = stringResource(R.string.setting_capture_external_title),
                            description = stringResource(R.string.setting_capture_external_desc),
                            checked = settings.captureExternalCopies,
                            testTag = "setting_capture_external_switch",
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(captureExternalCopies = enabled) }
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        SettingsSwitchRow(
                            title = stringResource(R.string.setting_auto_clear_title),
                            description = stringResource(R.string.setting_auto_clear_desc),
                            checked = settings.autoClearAfterCopy,
                            testTag = "setting_auto_clear_switch",
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(autoClearAfterCopy = enabled) }
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        SettingsSwitchRow(
                            title = stringResource(R.string.setting_trim_copy_title),
                            description = stringResource(R.string.setting_trim_copy_desc),
                            checked = settings.trimWhitespaceOnCopy,
                            testTag = "setting_trim_copy_switch",
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(trimWhitespaceOnCopy = enabled) }
                            }
                        )
                    }
                }

                // 3. Editor & Display Section
                item(key = "editor_section") {
                    SettingsSectionCard(
                        title = stringResource(R.string.editor_section_title),
                        icon = Icons.Default.Tune
                    ) {
                        Text(
                            text = stringResource(R.string.setting_font_size_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val fontOptions = listOf(
                            14 to "Small",
                            16 to "Medium",
                            19 to "Large",
                            22 to "XL"
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            fontOptions.forEach { (sizeSp, label) ->
                                FilterChip(
                                    selected = settings.editorFontSizeSp == sizeSp,
                                    onClick = {
                                        viewModel.updateSettings { it.copy(editorFontSizeSp = sizeSp) }
                                    },
                                    label = { Text("$label (${sizeSp}sp)") },
                                    modifier = Modifier.testTag("font_size_chip_$sizeSp")
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        SettingsSwitchRow(
                            title = stringResource(R.string.setting_show_counts_title),
                            description = stringResource(R.string.setting_show_counts_desc),
                            checked = settings.showWordCount,
                            testTag = "setting_show_counts_switch",
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(showWordCount = enabled) }
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        SettingsSwitchRow(
                            title = stringResource(R.string.setting_show_actions_title),
                            description = stringResource(R.string.setting_show_actions_desc),
                            checked = settings.showSecondaryActions,
                            testTag = "setting_show_actions_switch",
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(showSecondaryActions = enabled) }
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        SettingsSwitchRow(
                            title = stringResource(R.string.setting_show_tools_title),
                            description = stringResource(R.string.setting_show_tools_desc),
                            checked = settings.showQuickTools,
                            testTag = "setting_show_tools_switch",
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(showQuickTools = enabled) }
                            }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        SettingsSwitchRow(
                            title = stringResource(R.string.setting_show_metadata_title),
                            description = stringResource(R.string.setting_show_metadata_desc),
                            checked = settings.showItemMetadata,
                            testTag = "setting_show_metadata_switch",
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(showItemMetadata = enabled) }
                            }
                        )
                    }
                }

                // 4. History Management Section
                item(key = "history_section") {
                    SettingsSectionCard(
                        title = stringResource(R.string.history_section_title),
                        icon = Icons.Default.History
                    ) {
                        Text(
                            text = stringResource(R.string.setting_max_history_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        val limitOptions = listOf(
                            20 to "20",
                            50 to "50",
                            100 to "100",
                            200 to "200",
                            0 to "Unlimited"
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            limitOptions.forEach { (limit, label) ->
                                FilterChip(
                                    selected = settings.maxHistoryItems == limit,
                                    onClick = {
                                        viewModel.updateSettings { it.copy(maxHistoryItems = limit) }
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("history_limit_chip_$limit")
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        SettingsSwitchRow(
                            title = stringResource(R.string.setting_ignore_duplicates_title),
                            description = stringResource(R.string.setting_ignore_duplicates_desc),
                            checked = settings.ignoreDuplicates,
                            testTag = "setting_ignore_duplicates_switch",
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(ignoreDuplicates = enabled) }
                            }
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showClearHistoryDialog = true },
                                enabled = history.isNotEmpty(),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_clear_history_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Clear (${history.size})")
                            }

                            OutlinedButton(
                                onClick = { showResetDefaultsDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_reset_defaults_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RestartAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reset")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text(stringResource(R.string.setting_clear_history_title)) },
            text = {
                Text("This will delete all ${history.size} saved clipboard entries from the list and /sdcard/.copypad_clipboard.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearAllHistory()
                        showClearHistoryDialog = false
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Clipboard history cleared")
                        }
                    }
                ) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showResetDefaultsDialog) {
        AlertDialog(
            onDismissRequest = { showResetDefaultsDialog = false },
            title = { Text(stringResource(R.string.setting_reset_defaults_title)) },
            text = {
                Text("Restore all CopyPad preferences in /sdcard/.copypad to their default values? Your clipboard history will not be deleted.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.resetSettingsToDefaults()
                        showResetDefaultsDialog = false
                        coroutineScope.launch {
                            snackbarHostState.showSnackbar("Settings restored to defaults")
                        }
                    }
                ) {
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDefaultsDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun StoragePathRow(
    label: String,
    path: String,
    isActive: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = if (isActive) path else "$path (pending permission)",
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
