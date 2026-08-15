package com.ttaweb.podcatch.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.ttaweb.podcatch.MainActivity
import com.ttaweb.podcatch.PodcatchApplication
import com.ttaweb.podcatch.R
import com.ttaweb.podcatch.data.download.DownloadRepository
import com.ttaweb.podcatch.data.repository.PodcastRepository
import com.ttaweb.podcatch.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Hosts the ExoPlayer instance and its MediaSession.
 *
 * Living in a service rather than the Activity is what makes playback survive the app
 * being backgrounded, and is what gives us lock-screen, notification, Bluetooth and
 * Android Auto controls for free.
 */
@UnstableApi
class PlaybackService : MediaSessionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null

    private lateinit var repository: PodcastRepository
    private lateinit var settings: SettingsRepository
    private lateinit var downloads: DownloadRepository

    private var sleepTimerRunnable: Runnable? = null
    private var pauseAtEndOfEpisode = false

    private val saveProgressTick = object : Runnable {
        override fun run() {
            if (player.isPlaying) saveProgress()
            handler.postDelayed(this, PROGRESS_SAVE_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val container = (application as PodcatchApplication).container
        repository = container.podcastRepository
        settings = container.settingsRepository
        downloads = container.downloadRepository

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            // Pause instead of blaring out of the phone speaker when headphones drop.
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(settings.skipBackSeconds * 1000L)
            .setSeekForwardIncrementMs(settings.skipForwardSeconds * 1000L)
            // Hold a wifi/wake lock only while actually playing.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.setPlaybackSpeed(settings.playbackSpeed)
        player.addListener(PlayerListener())

        session = MediaSession.Builder(this, player)
            .setCallback(SessionCallback())
            .setSessionActivity(openAppIntent())
            .build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(NOTIFICATION_CHANNEL_ID)
                .setChannelName(R.string.playback_channel_name)
                .setNotificationId(NOTIFICATION_ID)
                .build()
        )

        handler.postDelayed(saveProgressTick, PROGRESS_SAVE_INTERVAL_MS)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping the app away should not kill audio that is still playing.
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            saveProgress()
            stopSelf()
        }
    }

    override fun onDestroy() {
        saveProgress()
        handler.removeCallbacksAndMessages(null)
        cancelSleepTimer()
        session?.run {
            player.release()
            release()
        }
        session = null
        scope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------ session wiring

    private inner class SessionCallback : MediaSession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(PlaybackCommands.SLEEP_TIMER, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == PlaybackCommands.SLEEP_TIMER) {
                setSleepTimer(args.getLong(PlaybackCommands.EXTRA_SLEEP_MILLIS, 0L))
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
        }

        /**
         * A MediaItem loses its `localConfiguration` — and therefore its URI — when a
         * controller sends it across the Binder, so it is restored here from the
         * request metadata the app attached.
         */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val resolved = mediaItems.map { item ->
                val uri = item.requestMetadata.mediaUri
                if (item.localConfiguration != null || uri == null) item
                else item.buildUpon().setUri(uri).build()
            }.toMutableList()
            return Futures.immediateFuture(resolved)
        }

        /**
         * Resuming from the notification or a Bluetooth button after the app process
         * has died: rebuild the queue straight from the database.
         */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch {
                val queued = repository.queuedEpisodeIds()
                    .mapNotNull { repository.getEpisodeWithPodcast(it) }

                if (queued.isEmpty()) {
                    future.setException(UnsupportedOperationException("Nothing queued"))
                } else {
                    future.set(
                        MediaSession.MediaItemsWithStartPosition(
                            queued.map { it.toMediaItem() },
                            /* startIndex = */ 0,
                            /* startPositionMs = */ queued.first().episode.positionMs,
                        )
                    )
                }
            }
            return future
        }
    }

    // ---------------------------------------------------------------- listeners

    private inner class PlayerListener : Player.Listener {

        override fun onTimelineChanged(timeline: Timeline, reason: Int) = persistQueue()

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) saveProgress()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                oldPosition.mediaItem?.episodeId?.let(::completeEpisode)
            } else {
                // A manual seek or skip: the old position is still worth keeping.
                val id = oldPosition.mediaItem?.episodeId ?: return
                val position = oldPosition.positionMs
                if (id != newPosition.mediaItem?.episodeId) {
                    scope.launch { repository.savePosition(id, position) }
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> {
                    // The feed's stated duration is often wrong; trust the decoder.
                    val id = player.currentMediaItem?.episodeId ?: return
                    val duration = player.duration
                    if (duration > 0) scope.launch { repository.updateDuration(id, duration) }
                }

                Player.STATE_ENDED -> {
                    player.currentMediaItem?.episodeId?.let(::completeEpisode)
                    player.pause()
                }
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    /** Marks an episode finished, drops it from the queue, and tidies up its file. */
    private fun completeEpisode(episodeId: Long) {
        scope.launch {
            repository.saveProgress(episodeId, 0, isPlayed = true)
            if (settings.deleteAfterPlaying) downloads.deleteDownload(episodeId)
        }
        removeFromPlaylist(episodeId)

        if (pauseAtEndOfEpisode) {
            pauseAtEndOfEpisode = false
            player.pause()
        }
    }

    private fun removeFromPlaylist(episodeId: Long) {
        for (index in 0 until player.mediaItemCount) {
            if (player.getMediaItemAt(index).episodeId == episodeId) {
                player.removeMediaItem(index)
                return
            }
        }
    }

    private fun persistQueue() {
        val ids = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).episodeId }
        scope.launch { repository.persistQueue(ids) }
    }

    private fun saveProgress() {
        val episodeId = player.currentMediaItem?.episodeId ?: return
        val position = player.currentPosition
        val duration = player.duration
        if (position <= 0) return

        val threshold = settings.markPlayedThresholdSeconds * 1000L
        val finished = duration > 0 && position >= duration - threshold

        scope.launch {
            if (finished) {
                repository.saveProgress(episodeId, 0, isPlayed = true)
            } else {
                repository.savePosition(episodeId, position)
            }
        }
    }

    private fun setSleepTimer(millis: Long) {
        cancelSleepTimer()
        when {
            millis == PlaybackCommands.SLEEP_END_OF_EPISODE -> pauseAtEndOfEpisode = true
            millis > 0 -> {
                val runnable = Runnable {
                    player.pause()
                    saveProgress()
                    sleepTimerRunnable = null
                }
                sleepTimerRunnable = runnable
                handler.postDelayed(runnable, millis)
            }
        }
    }

    private fun cancelSleepTimer() {
        sleepTimerRunnable?.let(handler::removeCallbacks)
        sleepTimerRunnable = null
        pauseAtEndOfEpisode = false
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val NOTIFICATION_ID = 1001
        const val NOTIFICATION_CHANNEL_ID = "playback"
        const val PROGRESS_SAVE_INTERVAL_MS = 5_000L
    }
}
