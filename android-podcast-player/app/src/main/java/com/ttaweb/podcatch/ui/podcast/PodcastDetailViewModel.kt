package com.ttaweb.podcatch.ui.podcast

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ttaweb.podcatch.AppContainer
import com.ttaweb.podcatch.PodcatchApplication
import com.ttaweb.podcatch.data.db.EpisodeWithPodcast
import com.ttaweb.podcatch.data.db.Podcast
import com.ttaweb.podcatch.ui.EpisodeInteractor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException

data class PodcastDetailUiState(
    val podcast: Podcast? = null,
    val episodes: List<EpisodeWithPodcast> = emptyList(),
    val showArchived: Boolean = false,
    val isLoaded: Boolean = false,
)

class PodcastDetailViewModel(
    private val container: AppContainer,
    private val podcastId: Long,
) : ViewModel() {

    private val repository = container.podcastRepository

    val interactor = EpisodeInteractor(container, viewModelScope)
    val queuedIds: StateFlow<Set<Long>> = container.playerController.queuedIds

    private val showArchived = MutableStateFlow(false)

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** True once the show has been removed, so the screen can navigate back. */
    private val _unsubscribed = MutableStateFlow(false)
    val unsubscribed: StateFlow<Boolean> = _unsubscribed.asStateFlow()

    val uiState: StateFlow<PodcastDetailUiState> = combine(
        repository.observePodcast(podcastId),
        repository.observeEpisodes(podcastId, includeArchived = true),
        showArchived,
    ) { podcast, episodes, archived ->
        if (podcast == null) {
            PodcastDetailUiState(isLoaded = true)
        } else {
            PodcastDetailUiState(
                podcast = podcast,
                episodes = episodes
                    .filter { archived || !it.isArchived }
                    .map { EpisodeWithPodcast(it, podcast) },
                showArchived = archived,
                isLoaded = true,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PodcastDetailUiState())

    fun refresh() {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                val result = repository.refresh(podcastId)
                val podcast = uiState.value.podcast
                if (podcast?.autoDownload == true && result.newEpisodes.isNotEmpty()) {
                    container.downloadRepository.enqueueAll(result.newEpisodes)
                }
                _message.value = when (result.newEpisodes.size) {
                    0 -> "Up to date"
                    1 -> "1 new episode"
                    else -> "${result.newEpisodes.size} new episodes"
                }
            } catch (e: IOException) {
                _message.value = e.message ?: "Couldn't refresh this feed."
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun toggleArchived() {
        showArchived.value = !showArchived.value
    }

    fun toggleAutoDownload() {
        val current = uiState.value.podcast ?: return
        viewModelScope.launch {
            repository.setAutoDownload(podcastId, !current.autoDownload)
        }
    }

    fun unsubscribe() {
        viewModelScope.launch {
            container.downloadRepository.cancelForPodcast(podcastId)
            uiState.value.episodes.forEach { container.playerController.removeFromQueue(it.episode.id) }
            repository.unsubscribe(podcastId)
            _unsubscribed.value = true
        }
    }

    fun markAllPlayed() {
        viewModelScope.launch {
            uiState.value.episodes
                .filterNot { it.episode.isPlayed }
                .forEach { repository.setPlayed(it.episode.id, true) }
        }
    }

    fun downloadLatest(count: Int = 3) {
        viewModelScope.launch {
            uiState.value.episodes
                .filterNot { it.episode.isDownloaded }
                .take(count)
                .forEach { container.downloadRepository.enqueue(it.episode) }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    companion object {
        fun factory(podcastId: Long) = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as PodcatchApplication
                PodcastDetailViewModel(app.container, podcastId)
            }
        }
    }
}
