package com.ttaweb.podcatch.ui.podcast

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ttaweb.podcatch.data.db.EpisodeWithPodcast
import com.ttaweb.podcatch.playback.PlayerUiState
import com.ttaweb.podcatch.ui.components.Artwork
import com.ttaweb.podcatch.ui.components.EpisodeRow
import com.ttaweb.podcatch.ui.components.EpisodeSheet
import com.ttaweb.podcatch.ui.components.LoadingBox

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PodcastDetailScreen(
    podcastId: Long,
    playerState: PlayerUiState,
    onBack: () -> Unit,
    contentPadding: PaddingValues,
    viewModel: PodcastDetailViewModel = viewModel(
        factory = PodcastDetailViewModel.factory(podcastId),
        key = "podcast-$podcastId",
    ),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val queuedIds by viewModel.queuedIds.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val unsubscribed by viewModel.unsubscribed.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var sheetItem by remember { mutableStateOf<EpisodeWithPodcast?>(null) }
    var showUnsubscribeDialog by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(unsubscribed) { if (unsubscribed) onBack() }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val actions = remember(viewModel) {
        viewModel.interactor.actions(onOpen = { sheetItem = it })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.podcast?.title.orEmpty(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::refresh, enabled = !isRefreshing) {
                        if (isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh feed")
                        }
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Download latest 3") },
                                onClick = {
                                    menuExpanded = false
                                    viewModel.downloadLatest()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Mark all as played") },
                                onClick = {
                                    menuExpanded = false
                                    viewModel.markAllPlayed()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(if (state.showArchived) "Hide archived" else "Show archived")
                                },
                                onClick = {
                                    menuExpanded = false
                                    viewModel.toggleArchived()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Unsubscribe") },
                                onClick = {
                                    menuExpanded = false
                                    showUnsubscribeDialog = true
                                },
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        val podcast = state.podcast
        if (podcast == null) {
            if (!state.isLoaded) LoadingBox(modifier = Modifier.padding(innerPadding))
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() + 16.dp,
            ),
        ) {
            item {
                PodcastHeader(
                    title = podcast.title,
                    author = podcast.author,
                    description = podcast.description,
                    imageUrl = podcast.imageUrl,
                    episodeCount = state.episodes.size,
                    autoDownload = podcast.autoDownload,
                    onToggleAutoDownload = viewModel::toggleAutoDownload,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }

            items(state.episodes, key = { it.episode.id }) { item ->
                EpisodeRow(
                    item = item,
                    actions = actions,
                    isCurrent = playerState.episodeId == item.episode.id,
                    isPlaying = playerState.isPlaying,
                    isQueued = item.episode.id in queuedIds,
                    showPodcastTitle = false,
                )
            }

            if (state.episodes.isEmpty()) {
                item {
                    Text(
                        text = "This feed has no playable episodes yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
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

    if (showUnsubscribeDialog) {
        AlertDialog(
            onDismissRequest = { showUnsubscribeDialog = false },
            title = { Text("Unsubscribe?") },
            text = {
                Text("This removes ${state.podcast?.title.orEmpty()}, its episodes and any downloaded audio.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showUnsubscribeDialog = false
                    viewModel.unsubscribe()
                }) { Text("Unsubscribe") }
            },
            dismissButton = {
                TextButton(onClick = { showUnsubscribeDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun PodcastHeader(
    title: String,
    author: String,
    description: String,
    imageUrl: String?,
    episodeCount: Int,
    autoDownload: Boolean,
    onToggleAutoDownload: () -> Unit,
) {
    var descriptionExpanded by remember { mutableStateOf(false) }

    Column(modifier = Modifier.padding(16.dp)) {
        Row {
            Artwork(url = imageUrl, size = 110.dp, cornerRadius = 12.dp)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(text = title, style = MaterialTheme.typography.titleLarge, maxLines = 3)
                if (author.isNotEmpty()) {
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "$episodeCount episodes",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        FilterChip(
            selected = autoDownload,
            onClick = onToggleAutoDownload,
            label = { Text("Auto-download new episodes") },
            leadingIcon = {
                Icon(
                    Icons.Filled.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
            modifier = Modifier.padding(top = 12.dp),
        )

        if (description.isNotBlank()) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (descriptionExpanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = 12.dp)
                    .clickable { descriptionExpanded = !descriptionExpanded },
            )
            AnimatedVisibility(visible = !descriptionExpanded) {
                Text(
                    text = "Tap to read more",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
