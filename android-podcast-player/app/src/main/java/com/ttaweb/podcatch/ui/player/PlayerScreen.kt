package com.ttaweb.podcatch.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ttaweb.podcatch.data.repository.SettingsRepository
import com.ttaweb.podcatch.playback.PlaybackCommands
import com.ttaweb.podcatch.playback.PlayerUiState
import com.ttaweb.podcatch.ui.components.Artwork
import com.ttaweb.podcatch.util.formatClock
import com.ttaweb.podcatch.util.formatSpeed
import kotlin.math.abs

/** Actions the full-screen player needs; supplied by the host so it stays stateless. */
data class PlayerActions(
    val onTogglePlayPause: () -> Unit,
    val onSeekToFraction: (Float) -> Unit,
    val onSkipBack: () -> Unit,
    val onSkipForward: () -> Unit,
    val onSkipNext: () -> Unit,
    val onSetSpeed: (Float) -> Unit,
    val onSetSleepTimer: (Long) -> Unit,
    val onOpenQueue: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    state: PlayerUiState,
    actions: PlayerActions,
    skipBackSeconds: Int,
    skipForwardSeconds: Int,
    onCollapse: () -> Unit,
) {
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }

    // While the thumb is held, the slider follows the finger rather than the player.
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Now playing", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onCollapse) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Collapse player")
                    }
                },
                actions = {
                    IconButton(onClick = actions.onOpenQueue) {
                        Icon(Icons.Filled.QueueMusic, contentDescription = "Queue")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Artwork(
                url = state.artworkUrl,
                size = 300.dp,
                cornerRadius = 20.dp,
                modifier = Modifier.padding(top = 16.dp),
            )

            Text(
                text = state.title,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 28.dp),
            )

            Text(
                text = state.podcastTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )

            Slider(
                value = if (scrubbing) scrubFraction else state.progressFraction,
                onValueChange = {
                    scrubbing = true
                    scrubFraction = it
                },
                onValueChangeFinished = {
                    actions.onSeekToFraction(scrubFraction)
                    scrubbing = false
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                val shownPosition = if (scrubbing) {
                    (state.durationMs * scrubFraction).toLong()
                } else {
                    state.positionMs
                }
                Text(
                    text = formatClock(shownPosition),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(modifier = Modifier.weight(1f))
                Text(
                    text = "-${formatClock((state.durationMs - shownPosition).coerceAtLeast(0))}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.padding(top = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconButton(onClick = actions.onSkipBack, modifier = Modifier.size(64.dp)) {
                    SkipIcon(
                        icon = Icons.Filled.FastRewind,
                        seconds = skipBackSeconds,
                        description = "Skip back $skipBackSeconds seconds",
                    )
                }

                FilledIconButton(
                    onClick = actions.onTogglePlayPause,
                    modifier = Modifier.size(76.dp),
                ) {
                    if (state.isBuffering && !state.isPlaying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 3.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }

                IconButton(onClick = actions.onSkipForward, modifier = Modifier.size(64.dp)) {
                    SkipIcon(
                        icon = Icons.Filled.FastForward,
                        seconds = skipForwardSeconds,
                        description = "Skip forward $skipForwardSeconds seconds",
                    )
                }

                IconButton(
                    onClick = actions.onSkipNext,
                    enabled = state.hasNext,
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next episode")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { showSpeedDialog = true }) {
                    Icon(Icons.Filled.Speed, contentDescription = null)
                    Text(formatSpeed(state.speed), modifier = Modifier.padding(start = 6.dp))
                }

                TextButton(onClick = { showSleepDialog = true }) {
                    Icon(Icons.Filled.Bedtime, contentDescription = null)
                    Text(
                        text = when {
                            state.sleepAtEndOfEpisode -> "End of episode"
                            state.sleepTimerEndsAtMs != null -> "Timer on"
                            else -> "Sleep"
                        },
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }

                TextButton(onClick = actions.onOpenQueue) {
                    Icon(Icons.Filled.QueueMusic, contentDescription = null)
                    Text("Queue (${state.queueSize})", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }

    if (showSpeedDialog) {
        SpeedDialog(
            current = state.speed,
            onSelect = {
                actions.onSetSpeed(it)
                showSpeedDialog = false
            },
            onDismiss = { showSpeedDialog = false },
        )
    }

    if (showSleepDialog) {
        SleepTimerDialog(
            isActive = state.sleepTimerEndsAtMs != null || state.sleepAtEndOfEpisode,
            onSelect = {
                actions.onSetSleepTimer(it)
                showSleepDialog = false
            },
            onDismiss = { showSleepDialog = false },
        )
    }
}

/**
 * Skip button glyph. The interval is a setting, so it is printed under the arrow
 * rather than baked into the icon.
 */
@Composable
private fun SkipIcon(icon: ImageVector, seconds: Int, description: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(32.dp))
        Text(
            text = "${seconds}s",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SpeedDialog(current: Float, onSelect: (Float) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Playback speed") },
        text = {
            Column {
                SettingsRepository.SPEED_STEPS.forEach { speed ->
                    TextButton(
                        onClick = { onSelect(speed) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = formatSpeed(speed),
                            color = if (abs(speed - current) < 0.01f) {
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

@Composable
private fun SleepTimerDialog(isActive: Boolean, onSelect: (Long) -> Unit, onDismiss: () -> Unit) {
    val options = listOf(
        "5 minutes" to 5 * 60_000L,
        "15 minutes" to 15 * 60_000L,
        "30 minutes" to 30 * 60_000L,
        "45 minutes" to 45 * 60_000L,
        "1 hour" to 60 * 60_000L,
        "End of episode" to PlaybackCommands.SLEEP_END_OF_EPISODE,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sleep timer") },
        text = {
            Column {
                options.forEach { (label, millis) ->
                    TextButton(onClick = { onSelect(millis) }, modifier = Modifier.fillMaxWidth()) {
                        Text(label)
                    }
                }
            }
        },
        confirmButton = {
            if (isActive) {
                Button(onClick = { onSelect(0L) }) { Text("Turn off") }
            } else {
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
        dismissButton = {
            if (isActive) TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
