package com.ttaweb.podcatch.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import com.ttaweb.podcatch.ui.components.EmptyState
import com.ttaweb.podcatch.ui.components.EpisodeRow
import com.ttaweb.podcatch.ui.components.EpisodeSheet
import com.ttaweb.podcatch.ui.components.SectionHeader
import com.ttaweb.podcatch.util.formatRemaining

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    playerState: PlayerUiState,
    onOpenPodcast: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiscover: () -> Unit,
    contentPadding: PaddingValues,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val queuedIds by viewModel.queuedIds.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var sheetItem by remember { mutableStateOf<EpisodeWithPodcast?>(null) }

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val actions = remember(viewModel) {
        viewModel.interactor.actions(
            onOpen = { sheetItem = it },
            onOpenPodcast = onOpenPodcast,
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Podcatch") },
                actions = {
                    IconButton(onClick = viewModel::refresh, enabled = !isRefreshing) {
                        if (isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh feeds")
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        if (state.isLoaded && !state.hasSubscriptions) {
            EmptyState(
                icon = Icons.Filled.Podcasts,
                title = "No podcasts yet",
                message = "Find a show to subscribe to, or paste a feed URL from the Library tab.",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                action = {
                    TextButton(onClick = onOpenDiscover) {
                        Icon(Icons.Filled.Search, contentDescription = null)
                        Text("Find podcasts", modifier = Modifier.padding(start = 6.dp))
                    }
                },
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
            if (state.inProgress.isNotEmpty()) {
                item { SectionHeader("Continue listening") }
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(state.inProgress, key = { it.episode.id }) { item ->
                            ContinueCard(
                                item = item,
                                onClick = { actions.onPlay(item) },
                            )
                        }
                    }
                }
            }

            item { SectionHeader("Latest episodes") }

            items(state.latest, key = { it.episode.id }) { item ->
                EpisodeRow(
                    item = item,
                    actions = actions,
                    isCurrent = playerState.episodeId == item.episode.id,
                    isPlaying = playerState.isPlaying,
                    isQueued = item.episode.id in queuedIds,
                )
            }

            if (state.isLoaded && state.latest.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Filled.Podcasts,
                        title = "Nothing here yet",
                        message = "Pull a refresh to fetch the latest episodes from your shows.",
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
}

@Composable
private fun ContinueCard(item: EpisodeWithPodcast, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .width(220.dp)
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(
                    url = item.episode.imageUrl ?: item.podcast.imageUrl,
                    size = 40.dp,
                    cornerRadius = 6.dp,
                )
                Text(
                    text = item.podcast.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            Text(
                text = item.episode.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )

            Text(
                text = formatRemaining(item.episode.durationMs, item.episode.positionMs),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            LinearProgressIndicator(
                progress = { item.episode.progressFraction ?: 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
        }
    }
}
