package com.ttaweb.podcatch.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ttaweb.podcatch.data.db.DownloadState
import com.ttaweb.podcatch.data.db.EpisodeWithPodcast
import com.ttaweb.podcatch.util.formatBytes
import com.ttaweb.podcatch.util.formatDurationCompact
import com.ttaweb.podcatch.util.formatRelativeDate

/** Full show notes and the actions that do not fit on a list row. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpisodeSheet(
    item: EpisodeWithPodcast,
    actions: EpisodeActions,
    isQueued: Boolean,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val episode = item.episode

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(url = episode.imageUrl ?: item.podcast.imageUrl, size = 64.dp)
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    Text(
                        text = item.podcast.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = listOfNotNull(
                            formatRelativeDate(episode.publishedAt).takeIf { it.isNotEmpty() },
                            formatDurationCompact(episode.durationMs).takeIf { it.isNotEmpty() },
                            formatBytes(episode.sizeBytes).takeIf { it.isNotEmpty() },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(text = episode.title, style = MaterialTheme.typography.titleLarge)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    actions.onPlay(item)
                    onDismiss()
                }) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Text(
                        text = if (episode.isStarted) "Resume" else "Play",
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }

                TextButton(onClick = {
                    if (isQueued) actions.onRemoveFromQueue(item) else actions.onAddToQueue(item)
                }) {
                    Icon(Icons.Filled.PlaylistAdd, contentDescription = null)
                    Text(
                        text = if (isQueued) "In queue" else "Queue",
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (episode.downloadState == DownloadState.NONE || episode.downloadState == DownloadState.FAILED) {
                    TextButton(onClick = { actions.onDownload(item) }) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Text("Download", modifier = Modifier.padding(start = 6.dp))
                    }
                } else {
                    TextButton(onClick = { actions.onDeleteDownload(item) }) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Text("Remove file", modifier = Modifier.padding(start = 6.dp))
                    }
                }

                TextButton(onClick = { actions.onTogglePlayed(item) }) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null)
                    Text(
                        text = if (episode.isPlayed) "Mark unplayed" else "Mark played",
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }

            if (episode.description.isNotBlank()) {
                Text(
                    text = episode.description,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 24.dp),
                )
            }
        }
    }
}
