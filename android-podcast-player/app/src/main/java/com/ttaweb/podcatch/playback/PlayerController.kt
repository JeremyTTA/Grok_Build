package com.ttaweb.podcatch.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.ttaweb.podcatch.data.db.EpisodeWithPodcast
import com.ttaweb.podcatch.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerUiState(
    val connected: Boolean = false,
    val episodeId: Long? = null,
    val title: String = "",
    val podcastTitle: String = "",
    val artworkUrl: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bufferedMs: Long = 0,
    val speed: Float = 1f,
    val hasNext: Boolean = false,
    val queueSize: Int = 0,
    val sleepTimerEndsAtMs: Long? = null,
    val sleepAtEndOfEpisode: Boolean = false,
    val errorMessage: String? = null,
) {
    val hasEpisode: Boolean get() = episodeId != null
    val progressFraction: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

data class QueueEntry(
    val episodeId: Long,
    val title: String,
    val podcastTitle: String,
    val artworkUrl: String?,
    val isCurrent: Boolean,
)

/**
 * The app's handle on [PlaybackService].
 *
 * Everything in the UI goes through here: it owns the [MediaController] connection and
 * republishes the player's state as flows Compose can collect. The player's playlist is
 * the single source of truth for the queue — the database only mirrors it so the queue
 * survives process death.
 */
class PlayerController(
    private val context: Context,
    private val settings: SettingsRepository,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controller: MediaController? = null
    private var connecting = false
    private var tickerJob: Job? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val _queue = MutableStateFlow<List<QueueEntry>>(emptyList())
    val queue: StateFlow<List<QueueEntry>> = _queue.asStateFlow()

    /** Just the ids, for lists that only need to know "is this queued?". */
    private val _queuedIds = MutableStateFlow<Set<Long>>(emptySet())
    val queuedIds: StateFlow<Set<Long>> = _queuedIds.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publishState()
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                )
            ) {
                publishQueue()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update { it.copy(errorMessage = error.friendlyMessage()) }
        }
    }

    fun connect() {
        if (controller != null || connecting) return
        connecting = true

        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                connecting = false
                controller = runCatching { future.get() }.getOrNull()
                controller?.let { mediaController ->
                    mediaController.addListener(playerListener)
                    mediaController.setPlaybackSpeed(settings.playbackSpeed)
                    publishState()
                    publishQueue()
                    startTicker()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun release() {
        tickerJob?.cancel()
        tickerJob = null
        controller?.removeListener(playerListener)
        controller?.release()
        controller = null
        _state.value = PlayerUiState()
        _queue.value = emptyList()
    }

    // ---------------------------------------------------------------- playback

    /** Plays [item] now, keeping whatever was queued behind it. */
    fun play(item: EpisodeWithPodcast) {
        val controller = controller ?: return
        val startPosition = item.episode.positionMs

        val existing = indexOf(item.episode.id)
        val target = if (existing >= 0) {
            existing
        } else {
            val insertAt = if (controller.mediaItemCount == 0) 0 else controller.currentMediaItemIndex + 1
            controller.addMediaItem(insertAt, item.toMediaItem())
            insertAt
        }

        controller.seekTo(target, startPosition)
        dropAlreadyPlayed()
        controller.prepare()
        controller.play()
        _state.update { it.copy(errorMessage = null) }
    }

    /** Queues [item] to play as soon as the current episode finishes. */
    fun playNext(item: EpisodeWithPodcast) {
        val controller = controller ?: return
        if (indexOf(item.episode.id) >= 0) return
        val insertAt = if (controller.mediaItemCount == 0) 0 else controller.currentMediaItemIndex + 1
        controller.addMediaItem(insertAt, item.toMediaItem())
        if (controller.mediaItemCount == 1) controller.prepare()
    }

    fun addToQueue(item: EpisodeWithPodcast) {
        val controller = controller ?: return
        if (indexOf(item.episode.id) >= 0) return
        controller.addMediaItem(item.toMediaItem())
        if (controller.mediaItemCount == 1) controller.prepare()
    }

    fun togglePlayPause() {
        val controller = controller ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
            controller.play()
        }
    }

    fun pause() {
        controller?.pause()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0))
    }

    fun seekToFraction(fraction: Float) {
        val controller = controller ?: return
        val duration = controller.duration
        if (duration > 0) controller.seekTo((duration * fraction).toLong().coerceIn(0, duration))
    }

    fun skipForward() {
        val controller = controller ?: return
        val target = controller.currentPosition + settings.skipForwardSeconds * 1000L
        val duration = controller.duration
        controller.seekTo(if (duration > 0) target.coerceAtMost(duration) else target)
    }

    fun skipBack() {
        val controller = controller ?: return
        controller.seekTo((controller.currentPosition - settings.skipBackSeconds * 1000L).coerceAtLeast(0))
    }

    fun skipToNext() {
        val controller = controller ?: return
        if (controller.hasNextMediaItem()) controller.seekToNextMediaItem()
    }

    /** Restarts the episode, or steps back a track if we are already at the start. */
    fun skipToPrevious() {
        val controller = controller ?: return
        if (controller.currentPosition > RESTART_THRESHOLD_MS || !controller.hasPreviousMediaItem()) {
            controller.seekTo(0)
        } else {
            controller.seekToPreviousMediaItem()
        }
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(SettingsRepository.MIN_SPEED, SettingsRepository.MAX_SPEED)
        settings.playbackSpeed = clamped
        controller?.setPlaybackSpeed(clamped)
        _state.update { it.copy(speed = clamped) }
    }

    // ------------------------------------------------------------- sleep timer

    fun setSleepTimer(millis: Long) {
        val controller = controller ?: return
        controller.sendCustomCommand(
            SessionCommand(PlaybackCommands.SLEEP_TIMER, Bundle.EMPTY),
            Bundle().apply { putLong(PlaybackCommands.EXTRA_SLEEP_MILLIS, millis) },
        )
        _state.update {
            it.copy(
                sleepTimerEndsAtMs = if (millis > 0) System.currentTimeMillis() + millis else null,
                sleepAtEndOfEpisode = millis == PlaybackCommands.SLEEP_END_OF_EPISODE,
            )
        }
    }

    fun cancelSleepTimer() = setSleepTimer(0L)

    // ------------------------------------------------------------------- queue

    fun playFromQueue(episodeId: Long) {
        val controller = controller ?: return
        val index = indexOf(episodeId)
        if (index < 0) return
        controller.seekTo(index, 0)
        dropAlreadyPlayed()
        controller.prepare()
        controller.play()
    }

    fun removeFromQueue(episodeId: Long) {
        val controller = controller ?: return
        val index = indexOf(episodeId)
        if (index >= 0) controller.removeMediaItem(index)
    }

    fun moveInQueue(fromIndex: Int, toIndex: Int) {
        val controller = controller ?: return
        if (fromIndex !in 0 until controller.mediaItemCount) return
        if (toIndex !in 0 until controller.mediaItemCount) return
        controller.moveMediaItem(fromIndex, toIndex)
    }

    fun clearQueue() {
        val controller = controller ?: return
        controller.clearMediaItems()
    }

    fun isQueued(episodeId: Long): Boolean = indexOf(episodeId) >= 0

    fun dismissError() = _state.update { it.copy(errorMessage = null) }

    // ----------------------------------------------------------------- private

    private fun indexOf(episodeId: Long): Int {
        val controller = controller ?: return -1
        for (index in 0 until controller.mediaItemCount) {
            if (controller.getMediaItemAt(index).episodeId == episodeId) return index
        }
        return -1
    }

    /** Keeps the queue to "now playing plus what's next" by dropping the items above it. */
    private fun dropAlreadyPlayed() {
        val controller = controller ?: return
        val current = controller.currentMediaItemIndex
        if (current > 0) controller.removeMediaItems(0, current)
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val controller = controller
                if (controller != null && controller.isPlaying) {
                    _state.update {
                        it.copy(
                            positionMs = controller.currentPosition.coerceAtLeast(0),
                            bufferedMs = controller.bufferedPosition.coerceAtLeast(0),
                            durationMs = controller.durationOrFallback(),
                        )
                    }
                }
                delay(POSITION_TICK_MS)
            }
        }
    }

    private fun publishState() {
        val controller = controller
        if (controller == null) {
            _state.value = PlayerUiState()
            return
        }
        val item = controller.currentMediaItem
        val metadata = item?.mediaMetadata

        _state.update { previous ->
            previous.copy(
                connected = true,
                episodeId = item?.episodeId,
                title = metadata?.title?.toString().orEmpty(),
                podcastTitle = metadata?.artist?.toString().orEmpty(),
                artworkUrl = metadata?.artworkUri?.toString(),
                isPlaying = controller.isPlaying,
                isBuffering = controller.playbackState == Player.STATE_BUFFERING,
                positionMs = controller.currentPosition.coerceAtLeast(0),
                durationMs = controller.durationOrFallback(),
                bufferedMs = controller.bufferedPosition.coerceAtLeast(0),
                speed = controller.playbackParameters.speed,
                hasNext = controller.hasNextMediaItem(),
                queueSize = controller.mediaItemCount,
            )
        }
    }

    private fun publishQueue() {
        val controller = controller
        if (controller == null) {
            _queue.value = emptyList()
            _queuedIds.value = emptySet()
            return
        }
        val current = controller.currentMediaItemIndex
        val entries = (0 until controller.mediaItemCount).mapNotNull { index ->
            val item = controller.getMediaItemAt(index)
            val id = item.episodeId ?: return@mapNotNull null
            QueueEntry(
                episodeId = id,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                podcastTitle = item.mediaMetadata.artist?.toString().orEmpty(),
                artworkUrl = item.mediaMetadata.artworkUri?.toString(),
                isCurrent = index == current,
            )
        }
        _queue.value = entries
        _queuedIds.value = entries.mapTo(mutableSetOf()) { it.episodeId }
    }

    private companion object {
        const val POSITION_TICK_MS = 500L
        const val RESTART_THRESHOLD_MS = 5_000L
    }
}

/** Falls back to the feed's stated duration until the decoder reports a real one. */
private fun MediaController.durationOrFallback(): Long {
    val reported = duration
    if (reported > 0) return reported
    val extras = currentMediaItem?.mediaMetadata?.extras ?: return 0
    return extras.getLong(EXTRA_DURATION_MS, 0L)
}

private fun PlaybackException.friendlyMessage(): String = when (errorCode) {
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    -> "Couldn't reach the episode — check your connection."

    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "That episode file is missing. Try downloading it again."
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "The podcast host refused the request."
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    -> "This audio format isn't supported."

    else -> "Playback failed. Give it another go."
}
