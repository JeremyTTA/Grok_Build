package com.ttaweb.podcatch.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ttaweb.podcatch.data.db.DownloadState
import com.ttaweb.podcatch.data.db.Episode
import com.ttaweb.podcatch.data.db.EpisodeWithPodcast
import com.ttaweb.podcatch.util.formatDurationCompact
import com.ttaweb.podcatch.util.formatRelativeDate
import com.ttaweb.podcatch.util.formatRemaining

/** Everything a list row can do to an episode, gathered so rows take one parameter. */
data class EpisodeActions(
    val onOpen: (EpisodeWithPodcast) -> Unit = {},
    val onPlay: (EpisodeWithPodcast) -> Unit = {},
    val onPause: () -> Unit = {},
    val onPlayNext: (EpisodeWithPodcast) -> Unit = {},
    val onAddToQueue: (EpisodeWithPodcast) -> Unit = {},
    val onRemoveFromQueue: (EpisodeWithPodcast) -> Unit = {},
    val onDownload: (EpisodeWithPodcast) -> Unit = {},
    val onCancelDownload: (EpisodeWithPodcast) -> Unit = {},
    val onDeleteDownload: (EpisodeWithPodcast) -> Unit = {},
    val onTogglePlayed: (EpisodeWithPodcast) -> Unit = {},
    val onArchive: (EpisodeWithPodcast) -> Unit = {},
    val onOpenPodcast: (Long) -> Unit = {},
)

@Composable
fun EpisodeRow(
    item: EpisodeWithPodcast,
    actions: EpisodeActions,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    isQueued: Boolean = false,
    showPodcastTitle: Boolean = true,
) {
    val episode = item.episode

    Column(modifier = modifier.clickable { actions.onOpen(item) }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Artwork(
                url = episode.imageUrl ?: item.podcast.imageUrl,
                size = 52.dp,
                cornerRadius = 8.dp,
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (showPodcastTitle) {
                    Text(
                        text = item.podcast.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = if (episode.isPlayed) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = episode.metaLine(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        episode.progressFraction?.takeIf { episode.isStarted }?.let { fraction ->
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 80.dp, end = 16.dp, top = 2.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 68.dp, end = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { if (isCurrent && isPlaying) actions.onPause() else actions.onPlay(item) },
            ) {
                Icon(
                    imageVector = if (isCurrent && isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (isCurrent && isPlaying) "Pause" else "Play",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }

            DownloadButton(item, actions)

            if (episode.isPlayed) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Played",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .size(18.dp),
                )
            }

            Box(modifier = Modifier.weight(1f))

            EpisodeOverflowMenu(item, actions, isQueued)
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
    }
}

@Composable
private fun DownloadButton(item: EpisodeWithPodcast, actions: EpisodeActions) {
    val episode = item.episode
    when (episode.downloadState) {
        DownloadState.DOWNLOADED -> Icon(
            imageVector = Icons.Filled.DownloadDone,
            contentDescription = "Downloaded",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .size(20.dp),
        )

        DownloadState.QUEUED -> IconButton(onClick = { actions.onCancelDownload(item) }) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        }

        DownloadState.DOWNLOADING -> IconButton(onClick = { actions.onCancelDownload(item) }) {
            val total = episode.sizeBytes
            if (total > 0) {
                CircularProgressIndicator(
                    progress = { (episode.downloadedBytes.toFloat() / total).coerceIn(0f, 1f) },
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }

        DownloadState.FAILED -> IconButton(onClick = { actions.onDownload(item) }) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = "Download failed, tap to retry",
                tint = MaterialTheme.colorScheme.error,
            )
        }

        else -> IconButton(onClick = { actions.onDownload(item) }) {
            Icon(
                imageVector = Icons.Filled.Download,
                contentDescription = "Download",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EpisodeOverflowMenu(
    item: EpisodeWithPodcast,
    actions: EpisodeActions,
    isQueued: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = "More options")
        }

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Play next") },
                onClick = {
                    expanded = false
                    actions.onPlayNext(item)
                },
            )
            if (isQueued) {
                DropdownMenuItem(
                    text = { Text("Remove from queue") },
                    onClick = {
                        expanded = false
                        actions.onRemoveFromQueue(item)
                    },
                )
            } else {
                DropdownMenuItem(
                    text = { Text("Add to queue") },
                    onClick = {
                        expanded = false
                        actions.onAddToQueue(item)
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(if (item.episode.isPlayed) "Mark as unplayed" else "Mark as played") },
                onClick = {
                    expanded = false
                    actions.onTogglePlayed(item)
                },
            )
            if (item.episode.downloadState != DownloadState.NONE) {
                DropdownMenuItem(
                    text = { Text("Remove download") },
                    onClick = {
                        expanded = false
                        actions.onDeleteDownload(item)
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("Archive") },
                onClick = {
                    expanded = false
                    actions.onArchive(item)
                },
            )
        }
    }
}

/** `12 Aug · 48 min` — or the time left once you have started listening. */
private fun Episode.metaLine(): String {
    val date = formatRelativeDate(publishedAt)
    val length = when {
        isStarted -> formatRemaining(durationMs, positionMs)
        else -> formatDurationCompact(durationMs)
    }
    return listOf(date, length).filter { it.isNotEmpty() }.joinToString(" · ")
}
