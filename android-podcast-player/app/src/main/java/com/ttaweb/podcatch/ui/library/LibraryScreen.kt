package com.ttaweb.podcatch.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ttaweb.podcatch.data.db.Podcast
import com.ttaweb.podcatch.ui.components.Artwork
import com.ttaweb.podcatch.ui.components.EmptyState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenPodcast: (Long) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenDiscover: () -> Unit,
    contentPadding: PaddingValues,
    initialFeedUrl: String? = null,
    onInitialFeedHandled: () -> Unit = {},
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val addFeed by viewModel.addFeed.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }

    // A feed URL handed to us by another app opens the dialog pre-filled.
    LaunchedEffect(initialFeedUrl) {
        if (!initialFeedUrl.isNullOrBlank()) showAddDialog = true
    }

    LaunchedEffect(addFeed.addedPodcastId) {
        addFeed.addedPodcastId?.let { id ->
            showAddDialog = false
            viewModel.clearAddFeedState()
            onInitialFeedHandled()
            onOpenPodcast(id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Library") },
                actions = {
                    if (state.downloadCount > 0) {
                        IconButton(onClick = onOpenDownloads) {
                            BadgedBox(badge = { Badge { Text(state.downloadCount.toString()) } }) {
                                Icon(Icons.Filled.DownloadDone, contentDescription = "Downloads")
                            }
                        }
                    } else {
                        IconButton(onClick = onOpenDownloads) {
                            Icon(Icons.Filled.DownloadDone, contentDescription = "Downloads")
                        }
                    }
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "Add feed by URL")
                    }
                },
            )
        },
    ) { innerPadding ->
        if (state.isLoaded && state.podcasts.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.LibraryMusic,
                title = "Your library is empty",
                message = "Search for a show, or add a feed URL directly with the + button.",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                action = {
                    TextButton(onClick = onOpenDiscover) { Text("Browse podcasts") }
                },
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + 16.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(state.podcasts, key = { it.id }) { podcast ->
                    PodcastTile(
                        podcast = podcast,
                        unplayed = state.unplayedCounts[podcast.id] ?: 0,
                        onClick = { onOpenPodcast(podcast.id) },
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddFeedDialog(
            initialUrl = initialFeedUrl.orEmpty(),
            isSubmitting = addFeed.isSubmitting,
            error = addFeed.error,
            onSubmit = viewModel::addFeed,
            onDismiss = {
                showAddDialog = false
                viewModel.clearAddFeedState()
                onInitialFeedHandled()
            },
        )
    }
}

@Composable
private fun PodcastTile(podcast: Podcast, unplayed: Int, onClick: () -> Unit) {
    Column(
        modifier = Modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Artwork(url = podcast.imageUrl, size = 150.dp, cornerRadius = 12.dp)
            if (unplayed > 0) {
                Badge(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                ) {
                    Text(if (unplayed > 99) "99+" else unplayed.toString())
                }
            }
        }

        Text(
            text = podcast.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )

        if (podcast.author.isNotEmpty()) {
            Text(
                text = podcast.author,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AddFeedDialog(
    initialUrl: String,
    isSubmitting: Boolean,
    error: String?,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var url by remember { mutableStateOf(initialUrl) }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = { Text("Add a podcast feed") },
        text = {
            Column {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Feed or website URL") },
                    singleLine = true,
                    enabled = !isSubmitting,
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(url) }, enabled = !isSubmitting && url.isNotBlank()) {
                if (isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Subscribe")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSubmitting) { Text("Cancel") }
        },
    )
}
