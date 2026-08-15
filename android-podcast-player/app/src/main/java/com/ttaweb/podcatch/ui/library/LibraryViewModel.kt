package com.ttaweb.podcatch.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ttaweb.podcatch.AppContainer
import com.ttaweb.podcatch.PodcatchApplication
import com.ttaweb.podcatch.data.db.Podcast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

data class LibraryUiState(
    val podcasts: List<Podcast> = emptyList(),
    val unplayedCounts: Map<Long, Int> = emptyMap(),
    val downloadCount: Int = 0,
    val isLoaded: Boolean = false,
)

data class AddFeedState(
    val isSubmitting: Boolean = false,
    val error: String? = null,
    val addedPodcastId: Long? = null,
)

class LibraryViewModel(container: AppContainer) : ViewModel() {

    private val repository = container.podcastRepository

    val uiState: StateFlow<LibraryUiState> = combine(
        repository.observePodcasts(),
        repository.observeUnplayedCounts(),
        repository.observeDownloads(),
    ) { podcasts, counts, downloads ->
        LibraryUiState(
            podcasts = podcasts,
            unplayedCounts = counts.associate { it.podcastId to it.count },
            downloadCount = downloads.count { it.episode.isDownloaded },
            isLoaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    private val _addFeed = MutableStateFlow(AddFeedState())
    val addFeed: StateFlow<AddFeedState> = _addFeed.asStateFlow()

    /** Subscribes by feed URL — or by website URL, which the feed service resolves. */
    fun addFeed(url: String) {
        if (url.isBlank() || _addFeed.value.isSubmitting) return

        viewModelScope.launch {
            _addFeed.value = AddFeedState(isSubmitting = true)
            try {
                val id = repository.subscribe(url.trim())
                _addFeed.value = if (id > 0) {
                    AddFeedState(addedPodcastId = id)
                } else {
                    AddFeedState(error = "Couldn't add that feed.")
                }
            } catch (e: IOException) {
                _addFeed.value = AddFeedState(error = e.message ?: "Couldn't reach that feed.")
            }
        }
    }

    fun clearAddFeedState() = _addFeed.update { AddFeedState() }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as PodcatchApplication
                LibraryViewModel(app.container)
            }
        }
    }
}
