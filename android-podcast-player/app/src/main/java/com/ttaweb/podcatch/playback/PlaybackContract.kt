package com.ttaweb.podcatch.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.ttaweb.podcatch.data.db.Episode
import com.ttaweb.podcatch.data.db.EpisodeWithPodcast

/** Custom session commands the app sends to [PlaybackService]. */
object PlaybackCommands {
    const val SLEEP_TIMER = "com.ttaweb.podcatch.command.SLEEP_TIMER"

    /** Milliseconds until playback pauses; 0 cancels, [SLEEP_END_OF_EPISODE] waits for the end. */
    const val EXTRA_SLEEP_MILLIS = "sleep_millis"
    const val SLEEP_END_OF_EPISODE = -1L
}

/**
 * Builds the [MediaItem] for an episode.
 *
 * The playback URI is carried in `requestMetadata` rather than on the item itself:
 * `localConfiguration` is dropped when a MediaItem crosses the Binder to the service,
 * so [PlaybackService] re-attaches the URI from here in `onAddMediaItems`.
 */
fun EpisodeWithPodcast.toMediaItem(): MediaItem = buildMediaItem(
    episode = episode,
    podcastTitle = podcast.title,
    podcastArtwork = podcast.imageUrl,
)

fun buildMediaItem(episode: Episode, podcastTitle: String, podcastArtwork: String?): MediaItem {
    val artwork = episode.imageUrl ?: podcastArtwork

    val metadata = MediaMetadata.Builder()
        .setTitle(episode.title)
        .setArtist(podcastTitle)
        .setAlbumTitle(podcastTitle)
        .setDisplayTitle(episode.title)
        .setSubtitle(podcastTitle)
        .setArtworkUri(artwork?.let(Uri::parse))
        .setIsBrowsable(false)
        .setIsPlayable(true)
        .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
        .setExtras(
            Bundle().apply {
                putLong(EXTRA_EPISODE_ID, episode.id)
                putLong(EXTRA_DURATION_MS, episode.durationMs)
            }
        )
        .build()

    return MediaItem.Builder()
        .setMediaId(episode.id.toString())
        .setUri(episode.playbackUri)
        .setMediaMetadata(metadata)
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder()
                .setMediaUri(Uri.parse(episode.playbackUri))
                .build()
        )
        .build()
}

const val EXTRA_EPISODE_ID = "episode_id"
const val EXTRA_DURATION_MS = "episode_duration_ms"

val MediaItem.episodeId: Long?
    get() = mediaId.toLongOrNull()
