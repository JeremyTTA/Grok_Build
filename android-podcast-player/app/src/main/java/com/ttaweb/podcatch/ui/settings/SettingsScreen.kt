package com.ttaweb.podcatch.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ttaweb.podcatch.data.repository.SettingsRepository
import com.ttaweb.podcatch.util.formatBytes
import com.ttaweb.podcatch.util.formatSpeed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    contentPadding: PaddingValues,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showSkipBackDialog by remember { mutableStateOf(false) }
    var showSkipForwardDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .padding(bottom = contentPadding.calculateBottomPadding() + 24.dp),
        ) {
            SettingsSection("Playback")

            ClickableSetting(
                title = "Skip back",
                subtitle = "${state.skipBackSeconds} seconds",
                onClick = { showSkipBackDialog = true },
            )
            ClickableSetting(
                title = "Skip forward",
                subtitle = "${state.skipForwardSeconds} seconds",
                onClick = { showSkipForwardDialog = true },
            )
            ClickableSetting(
                title = "Default speed",
                subtitle = formatSpeed(state.playbackSpeed),
                onClick = { showSpeedDialog = true },
            )
            SwitchSetting(
                title = "Mark as played near the end",
                subtitle = "Counts an episode as finished with ${state.markPlayedThresholdSeconds}s to go",
                checked = state.markPlayedThresholdSeconds > 0,
                onCheckedChange = viewModel::setMarkPlayedThresholdEnabled,
            )

            HorizontalDivider()
            SettingsSection("Downloads")

            SwitchSetting(
                title = "Download on Wi-Fi only",
                subtitle = "Keeps episode downloads off your mobile data",
                checked = state.downloadOnWifiOnly,
                onCheckedChange = viewModel::setWifiOnly,
            )
            SwitchSetting(
                title = "Delete after playing",
                subtitle = "Removes the file once you finish an episode",
                checked = state.deleteAfterPlaying,
                onCheckedChange = viewModel::setDeleteAfterPlaying,
            )
            ClickableSetting(
                title = "Storage used",
                subtitle = if (state.usedBytes > 0) formatBytes(state.usedBytes) else "Nothing downloaded",
                onClick = { if (state.usedBytes > 0) showClearDialog = true },
            )

            HorizontalDivider()
            SettingsSection("Feeds")

            SwitchSetting(
                title = "Refresh in the background",
                subtitle = "Checks your subscriptions for new episodes every few hours",
                checked = state.autoRefreshEnabled,
                onCheckedChange = viewModel::setAutoRefresh,
            )

            HorizontalDivider()
            SettingsSection("About")
            ClickableSetting(
                title = "Podcatch",
                subtitle = "Version ${state.versionName} · plays your feeds, talks to nobody else",
                onClick = {},
            )
        }
    }

    if (showSkipBackDialog) {
        OptionDialog(
            title = "Skip back",
            options = SettingsRepository.SKIP_OPTIONS,
            current = state.skipBackSeconds,
            label = { "$it seconds" },
            onSelect = {
                viewModel.setSkipBack(it)
                showSkipBackDialog = false
            },
            onDismiss = { showSkipBackDialog = false },
        )
    }

    if (showSkipForwardDialog) {
        OptionDialog(
            title = "Skip forward",
            options = SettingsRepository.SKIP_OPTIONS,
            current = state.skipForwardSeconds,
            label = { "$it seconds" },
            onSelect = {
                viewModel.setSkipForward(it)
                showSkipForwardDialog = false
            },
            onDismiss = { showSkipForwardDialog = false },
        )
    }

    if (showSpeedDialog) {
        OptionDialog(
            title = "Default speed",
            options = SettingsRepository.SPEED_STEPS,
            current = state.playbackSpeed,
            label = { formatSpeed(it) },
            onSelect = {
                viewModel.setSpeed(it)
                showSpeedDialog = false
            },
            onDismiss = { showSpeedDialog = false },
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Delete all downloads?") },
            text = { Text("This frees ${formatBytes(state.usedBytes)}. Listening progress is kept.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    viewModel.deleteAllDownloads()
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SettingsSection(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp),
    )
}

@Composable
private fun ClickableSetting(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SwitchSetting(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun <T> OptionDialog(
    title: String,
    options: List<T>,
    current: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    TextButton(
                        onClick = { onSelect(option) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = label(option),
                            color = if (option == current) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
