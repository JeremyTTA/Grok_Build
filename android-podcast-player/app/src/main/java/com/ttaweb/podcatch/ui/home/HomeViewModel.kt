package com.ttaweb.podcatch.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ttaweb.podcatch.AppContainer
import com.ttaweb.podcatch.PodcatchApplication
import com.ttaweb.podcatch.data.db.EpisodeWithPodcast
import com.ttaweb.podcatch.ui.EpisodeInteractor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val inProgress: List<EpisodeWithPodcast> = emptyList(),
    val latest: List<EpisodeWithPodcast> = emptyList(),
    val hasSubscriptions: Boolean = true,
    val isLoaded: Boolean = false,
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val repository = container.podcastRepository

    val interactor = EpisodeInteractor(container, viewModelScope)
    val queuedIds: StateFlow<Set<Long>> = container.playerController.queuedIds

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeInProgress(10),
        repository.observeLatestEpisodes(150),
        repository.observePodcasts(),
    ) { inProgress, latest, podcasts ->
        HomeUiState(
            inProgress = inProgress,
            latest = latest,
            hasSubscriptions = podcasts.isNotEmpty(),
            isLoaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun refresh() {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            val results = repository.refreshAll()
            val newCount = results.sumOf { it.newEpisodes.size }

            // Honour per-show auto-download for anything that just arrived.
            for (result in results) {
                if (result.newEpisodes.isEmpty()) continue
                val podcast = container.database.podcastDao().getById(result.podcastId)
                if (podcast?.autoDownload == true) {
                    container.downloadRepository.enqueueAll(result.newEpisodes)
                }
            }

            _isRefreshing.value = false
            _message.update {
                when {
                    results.isEmpty() -> null
                    newCount == 0 -> "No new episodes"
                    newCount == 1 -> "1 new episode"
                    else -> "$newCount new episodes"
                }
            }
        }
    }

    fun clearMessage() = _message.update { null }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as PodcatchApplication
                HomeViewModel(app.container)
            }
        }
    }
}
