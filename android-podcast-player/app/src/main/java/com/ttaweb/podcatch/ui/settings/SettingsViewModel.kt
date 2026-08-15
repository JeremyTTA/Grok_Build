package com.ttaweb.podcatch.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ttaweb.podcatch.AppContainer
import com.ttaweb.podcatch.BuildConfig
import com.ttaweb.podcatch.PodcatchApplication
import com.ttaweb.podcatch.data.work.RefreshWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SettingsUiState(
    val skipBackSeconds: Int = 15,
    val skipForwardSeconds: Int = 30,
    val playbackSpeed: Float = 1f,
    val markPlayedThresholdSeconds: Int = 30,
    val downloadOnWifiOnly: Boolean = true,
    val deleteAfterPlaying: Boolean = true,
    val autoRefreshEnabled: Boolean = true,
    val usedBytes: Long = 0,
    val versionName: String = BuildConfig.VERSION_NAME,
)

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    private val settings = container.settingsRepository

    private val _state = MutableStateFlow(read())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private fun read() = SettingsUiState(
        skipBackSeconds = settings.skipBackSeconds,
        skipForwardSeconds = settings.skipForwardSeconds,
        playbackSpeed = settings.playbackSpeed,
        markPlayedThresholdSeconds = settings.markPlayedThresholdSeconds,
        downloadOnWifiOnly = settings.downloadOnWifiOnly,
        deleteAfterPlaying = settings.deleteAfterPlaying,
        autoRefreshEnabled = settings.autoRefreshEnabled,
        usedBytes = container.downloadRepository.usedBytes(),
    )

    private fun refresh() {
        _state.value = read()
    }

    fun setSkipBack(seconds: Int) {
        settings.skipBackSeconds = seconds
        refresh()
    }

    fun setSkipForward(seconds: Int) {
        settings.skipForwardSeconds = seconds
        refresh()
    }

    fun setSpeed(speed: Float) {
        container.playerController.setSpeed(speed)
        refresh()
    }

    fun setMarkPlayedThresholdEnabled(enabled: Boolean) {
        settings.markPlayedThresholdSeconds = if (enabled) DEFAULT_PLAYED_THRESHOLD else 0
        refresh()
    }

    fun setWifiOnly(enabled: Boolean) {
        settings.downloadOnWifiOnly = enabled
        refresh()
    }

    fun setDeleteAfterPlaying(enabled: Boolean) {
        settings.deleteAfterPlaying = enabled
        refresh()
    }

    fun setAutoRefresh(enabled: Boolean) {
        settings.autoRefreshEnabled = enabled
        RefreshWorker.schedule(container.applicationContext, enabled)
        refresh()
    }

    fun deleteAllDownloads() {
        viewModelScope.launch {
            container.downloadRepository.deleteAllDownloads()
            refresh()
        }
    }

    companion object {
        private const val DEFAULT_PLAYED_THRESHOLD = 30

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as PodcatchApplication
                SettingsViewModel(app.container)
            }
        }
    }
}
