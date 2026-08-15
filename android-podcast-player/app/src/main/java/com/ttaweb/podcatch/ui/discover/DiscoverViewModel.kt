package com.ttaweb.podcatch.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ttaweb.podcatch.AppContainer
import com.ttaweb.podcatch.PodcatchApplication
import com.ttaweb.podcatch.data.remote.PodcastSearchResult
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

data class DiscoverUiState(
    val query: String = "",
    val results: List<PodcastSearchResult> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val showingCharts: Boolean = true,
    /** Feeds being subscribed to right now, so their buttons can show a spinner. */
    val subscribing: Set<String> = emptySet(),
)

@OptIn(FlowPreview::class)
class DiscoverViewModel(container: AppContainer) : ViewModel() {

    private val repository = container.podcastRepository

    private val _state = MutableStateFlow(DiscoverUiState())
    val state: StateFlow<DiscoverUiState> = _state.asStateFlow()

    /** Feed URLs already in the library, so results can say "Subscribed". */
    val subscribedFeeds: StateFlow<Set<String>> = repository.observeSubscribedFeedUrls()
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private var searchJob: Job? = null

    init {
        loadCharts()
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        searchJob?.cancel()

        if (query.isBlank()) {
            loadCharts()
            return
        }

        searchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(SEARCH_DEBOUNCE_MS)
            runSearch(query)
        }
    }

    fun retry() {
        val query = _state.value.query
        if (query.isBlank()) loadCharts() else viewModelScope.launch { runSearch(query) }
    }

    private suspend fun runSearch(query: String) {
        _state.update { it.copy(isLoading = true, error = null) }
        try {
            val results = repository.search(query)
            _state.update {
                it.copy(
                    results = results,
                    isLoading = false,
                    showingCharts = false,
                    error = if (results.isEmpty()) "No shows matched \"$query\"." else null,
                )
            }
        } catch (e: IOException) {
            _state.update {
                it.copy(isLoading = false, error = e.message ?: "Search failed. Check your connection.")
            }
        }
    }

    private fun loadCharts() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null, showingCharts = true) }
            try {
                val results = repository.topPodcasts()
                _state.update { it.copy(results = results, isLoading = false) }
            } catch (e: IOException) {
                _state.update {
                    it.copy(
                        results = emptyList(),
                        isLoading = false,
                        error = "Couldn't load popular shows. Search still works.",
                    )
                }
            }
        }
    }

    fun subscribe(result: PodcastSearchResult, onSubscribed: (Long) -> Unit) {
        if (result.feedUrl in _state.value.subscribing) return

        viewModelScope.launch {
            _state.update { it.copy(subscribing = it.subscribing + result.feedUrl) }
            try {
                val id = repository.subscribe(result.feedUrl)
                if (id > 0) onSubscribed(id)
            } catch (e: IOException) {
                _state.update { it.copy(error = "Couldn't subscribe to ${result.title}.") }
            } finally {
                _state.update { it.copy(subscribing = it.subscribing - result.feedUrl) }
            }
        }
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 350L

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as PodcatchApplication
                DiscoverViewModel(app.container)
            }
        }
    }
}
