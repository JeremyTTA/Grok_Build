package com.ttaweb.podcatch.data.repository

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * App preferences, on SharedPreferences rather than DataStore so the playback service
 * can read skip intervals synchronously while it builds the player.
 */
class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var playbackSpeed: Float
        get() = prefs.getFloat(KEY_SPEED, 1f).coerceIn(MIN_SPEED, MAX_SPEED)
        set(value) = prefs.edit().putFloat(KEY_SPEED, value.coerceIn(MIN_SPEED, MAX_SPEED)).apply()

    var skipBackSeconds: Int
        get() = prefs.getInt(KEY_SKIP_BACK, 15)
        set(value) = prefs.edit().putInt(KEY_SKIP_BACK, value).apply()

    var skipForwardSeconds: Int
        get() = prefs.getInt(KEY_SKIP_FORWARD, 30)
        set(value) = prefs.edit().putInt(KEY_SKIP_FORWARD, value).apply()

    /** Only download over unmetered connections. */
    var downloadOnWifiOnly: Boolean
        get() = prefs.getBoolean(KEY_WIFI_ONLY, true)
        set(value) = prefs.edit().putBoolean(KEY_WIFI_ONLY, value).apply()

    /** Reclaim space by deleting the file once an episode is finished. */
    var deleteAfterPlaying: Boolean
        get() = prefs.getBoolean(KEY_DELETE_AFTER_PLAYING, true)
        set(value) = prefs.edit().putBoolean(KEY_DELETE_AFTER_PLAYING, value).apply()

    /** Treat an episode as finished this many seconds from the end. */
    var markPlayedThresholdSeconds: Int
        get() = prefs.getInt(KEY_PLAYED_THRESHOLD, 30)
        set(value) = prefs.edit().putInt(KEY_PLAYED_THRESHOLD, value).apply()

    var autoRefreshEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_REFRESH, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_REFRESH, value).apply()

    /** Play the next queued episode automatically when one ends. */
    var continuousPlayback: Boolean
        get() = prefs.getBoolean(KEY_CONTINUOUS, true)
        set(value) = prefs.edit().putBoolean(KEY_CONTINUOUS, value).apply()

    /** Emits on every preference change, so screens can re-read whatever they show. */
    fun changes(): Flow<String?> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> trySend(key) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(null)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    companion object {
        private const val NAME = "podcatch_settings"
        private const val KEY_SPEED = "playback_speed"
        private const val KEY_SKIP_BACK = "skip_back_seconds"
        private const val KEY_SKIP_FORWARD = "skip_forward_seconds"
        private const val KEY_WIFI_ONLY = "download_wifi_only"
        private const val KEY_DELETE_AFTER_PLAYING = "delete_after_playing"
        private const val KEY_PLAYED_THRESHOLD = "played_threshold_seconds"
        private const val KEY_AUTO_REFRESH = "auto_refresh"
        private const val KEY_CONTINUOUS = "continuous_playback"

        const val MIN_SPEED = 0.5f
        const val MAX_SPEED = 3.0f
        val SPEED_STEPS = listOf(0.8f, 1.0f, 1.2f, 1.5f, 1.8f, 2.0f, 2.5f, 3.0f)
        val SKIP_OPTIONS = listOf(5, 10, 15, 30, 45, 60, 90)
    }
}
