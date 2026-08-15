package com.ttaweb.podcatch.ui

import com.ttaweb.podcatch.AppContainer
import com.ttaweb.podcatch.data.db.EpisodeWithPodcast
import com.ttaweb.podcatch.ui.components.EpisodeActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The episode actions every list shares, in one place so Home, Library, Downloads and
 * the podcast page all behave identically.
 */
class EpisodeInteractor(
    private val container: AppContainer,
    private val scope: CoroutineScope,
) {

    fun actions(
        onOpen: (EpisodeWithPodcast) -> Unit = {},
        onOpenPodcast: (Long) -> Unit = {},
    ): EpisodeActions {
        val player = container.playerController
        val downloads = container.downloadRepository
        val repository = container.podcastRepository

        return EpisodeActions(
            onOpen = onOpen,
            onPlay = { player.play(it) },
            onPause = { player.pause() },
            onPlayNext = { player.playNext(it) },
            onAddToQueue = { player.addToQueue(it) },
            onRemoveFromQueue = { player.removeFromQueue(it.episode.id) },
            onDownload = { item -> scope.launch { downloads.enqueue(item.episode) } },
            onCancelDownload = { item -> scope.launch { downloads.cancel(item.episode.id) } },
            onDeleteDownload = { item -> scope.launch { downloads.deleteDownload(item.episode.id) } },
            onTogglePlayed = { item ->
                scope.launch { repository.setPlayed(item.episode.id, !item.episode.isPlayed) }
            },
            onArchive = { item ->
                scope.launch {
                    repository.setArchived(item.episode.id, true)
                    player.removeFromQueue(item.episode.id)
                }
            },
            onOpenPodcast = onOpenPodcast,
        )
    }
}
