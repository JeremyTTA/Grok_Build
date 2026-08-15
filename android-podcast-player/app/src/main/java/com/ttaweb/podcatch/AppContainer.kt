package com.ttaweb.podcatch

import android.content.Context
import com.ttaweb.podcatch.data.db.PodcatchDatabase
import com.ttaweb.podcatch.data.download.DownloadRepository
import com.ttaweb.podcatch.data.download.EpisodeFileStore
import com.ttaweb.podcatch.data.remote.FeedService
import com.ttaweb.podcatch.data.remote.Http
import com.ttaweb.podcatch.data.remote.PodcastSearchService
import com.ttaweb.podcatch.data.repository.PodcastRepository
import com.ttaweb.podcatch.data.repository.SettingsRepository
import com.ttaweb.podcatch.playback.PlayerController
import okhttp3.OkHttpClient

/**
 * Hand-rolled dependency graph.
 *
 * An app this size does not need a DI framework, and skipping one keeps the build to a
 * single annotation processor.
 */
class AppContainer(context: Context) {

    val applicationContext: Context = context.applicationContext

    private val appContext get() = applicationContext

    val database: PodcatchDatabase by lazy { PodcatchDatabase.get(appContext) }

    val httpClient: OkHttpClient by lazy { Http.client() }

    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }

    val fileStore: EpisodeFileStore by lazy { EpisodeFileStore(appContext) }

    private val feedService: FeedService by lazy { FeedService(httpClient) }

    private val searchService: PodcastSearchService by lazy { PodcastSearchService(httpClient) }

    val podcastRepository: PodcastRepository by lazy {
        PodcastRepository(
            podcastDao = database.podcastDao(),
            episodeDao = database.episodeDao(),
            queueDao = database.queueDao(),
            feedService = feedService,
            searchService = searchService,
            fileStore = fileStore,
        )
    }

    val downloadRepository: DownloadRepository by lazy {
        DownloadRepository(
            context = appContext,
            episodeDao = database.episodeDao(),
            fileStore = fileStore,
            settings = settingsRepository,
        )
    }

    val playerController: PlayerController by lazy {
        PlayerController(appContext, settingsRepository)
    }
}
