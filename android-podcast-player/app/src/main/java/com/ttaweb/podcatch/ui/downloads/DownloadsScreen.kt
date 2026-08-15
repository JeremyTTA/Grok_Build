package com.ttaweb.podcatch.ui.downloads

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ttaweb.podcatch.AppContainer
import com.ttaweb.podcatch.PodcatchApplication
import com.ttaweb.podcatch.data.db.EpisodeWithPodcast
import com.ttaweb.podcatch.playback.PlayerUiState
import com.ttaweb.podcatch.ui.EpisodeInteractor
import com.ttaweb.podcatch.ui.components.EmptyState
import com.ttaweb.podcatch.ui.components.EpisodeRow
import com.ttaweb.podcatch.ui.components.EpisodeSheet
import com.ttaweb.podcatch.util.formatBytes
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DownloadsViewModel(private val container: AppContainer) : ViewModel() {

    val interactor = EpisodeInteractor(container, viewModelScope)
    val queuedIds: StateFlow<Set<Long>> = container.playerController.queuedIds

    val downloads: StateFlow<List<EpisodeWithPodcast>> = container.podcastRepository
        .observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Recomputed whenever the download list changes, which is when it can change. */
    val usedBytes: StateFlow<Long> = container.podcastRepository.observeDownloads()
        .map { container.downloadRepository.usedBytes() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    fun deleteAll() {
        viewModelScope.launch { container.downloadRepository.deleteAllDownloads() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as PodcatchApplication
                DownloadsViewModel(app.container)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    playerState: PlayerUiState,
    onBack: () -> Unit,
    contentPadding: PaddingValues,
    viewModel: DownloadsViewModel = viewModel(factory = DownloadsViewModel.Factory),
) {
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val usedBytes by viewModel.usedBytes.collectAsStateWithLifecycle()
    val queuedIds by viewModel.queuedIds.collectAsStateWithLifecycle()

    var sheetItem by remember { mutableStateOf<EpisodeWithPodcast?>(null) }
    var showDeleteAllDialog by remember { mutableStateOf(false) }

    val actions = remember(viewModel) {
        viewModel.interactor.actions(onOpen = { sheetItem = it })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (usedBytes > 0) "Downloads · ${formatBytes(usedBytes)}" else "Downloads",
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (downloads.isNotEmpty()) {
                        TextButton(onClick = { showDeleteAllDialog = true }) { Text("Delete all") }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (downloads.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.Download,
                title = "No downloads",
                message = "Downloaded episodes play without a connection and appear here.",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() + 16.dp,
            ),
        ) {
            items(downloads, key = { it.episode.id }) { item ->
                EpisodeRow(
                    item = item,
                    actions = actions,
                    isCurrent = playerState.episodeId == item.episode.id,
                    isPlaying = playerState.isPlaying,
                    isQueued = item.episode.id in queuedIds,
                )
            }
        }
    }

    sheetItem?.let { item ->
        EpisodeSheet(
            item = item,
            actions = actions,
            isQueued = item.episode.id in queuedIds,
            onDismiss = { sheetItem = null },
        )
    }

    if (showDeleteAllDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllDialog = false },
            title = { Text("Delete all downloads?") },
            text = {
                Text(
                    text = "This frees ${formatBytes(usedBytes)}. Your listening progress is kept.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteAllDialog = false
                    viewModel.deleteAll()
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllDialog = false }) { Text("Cancel") }
            },
        )
    }
}
