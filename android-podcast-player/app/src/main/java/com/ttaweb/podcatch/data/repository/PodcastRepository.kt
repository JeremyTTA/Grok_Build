package com.ttaweb.podcatch.data.repository

import android.util.Log
import com.ttaweb.podcatch.data.db.Episode
import com.ttaweb.podcatch.data.db.EpisodeDao
import com.ttaweb.podcatch.data.db.EpisodeWithPodcast
import com.ttaweb.podcatch.data.db.Podcast
import com.ttaweb.podcatch.data.db.PodcastDao
import com.ttaweb.podcatch.data.db.QueueDao
import com.ttaweb.podcatch.data.db.UnplayedCount
import com.ttaweb.podcatch.data.download.EpisodeFileStore
import com.ttaweb.podcatch.data.remote.FeedService
import com.ttaweb.podcatch.data.remote.ParsedFeed
import com.ttaweb.podcatch.data.remote.PodcastSearchResult
import com.ttaweb.podcatch.data.remote.PodcastSearchService
import com.ttaweb.podcatch.data.remote.normalizeFeedUrl
import kotlinx.coroutines.flow.Flow
import java.io.IOException

private const val TAG = "PodcastRepository"

/** Result of pulling one feed. */
data class RefreshResult(val podcastId: Long, val newEpisodes: List<Episode>)

class PodcastRepository(
    private val podcastDao: PodcastDao,
    private val episodeDao: EpisodeDao,
    private val queueDao: QueueDao,
    private val feedService: FeedService,
    private val searchService: PodcastSearchService,
    private val fileStore: EpisodeFileStore,
) {

    fun observePodcasts(): Flow<List<Podcast>> = podcastDao.observeAll()

    fun observePodcast(id: Long): Flow<Podcast?> = podcastDao.observeById(id)

    fun observeEpisodes(podcastId: Long, includeArchived: Boolean = false): Flow<List<Episode>> =
        episodeDao.observeForPodcast(podcastId, includeArchived)

    fun observeLatestEpisodes(limit: Int = 150): Flow<List<EpisodeWithPodcast>> =
        episodeDao.observeLatest(limit)

    fun observeInProgress(limit: Int = 20): Flow<List<EpisodeWithPodcast>> =
        episodeDao.observeInProgress(limit)

    fun observeDownloads(): Flow<List<EpisodeWithPodcast>> = episodeDao.observeDownloads()

    fun observeUnplayedCounts(): Flow<List<UnplayedCount>> = episodeDao.observeUnplayedCounts()

    fun observeSubscribedFeedUrls(): Flow<List<String>> = podcastDao.observeSubscribedFeedUrls()

    fun observeEpisode(id: Long): Flow<EpisodeWithPodcast?> = episodeDao.observeWithPodcast(id)

    suspend fun getEpisode(id: Long): Episode? = episodeDao.getById(id)

    suspend fun getEpisodeWithPodcast(id: Long): EpisodeWithPodcast? = episodeDao.getWithPodcast(id)

    // ---------------------------------------------------------------- discovery

    suspend fun search(term: String): List<PodcastSearchResult> = searchService.search(term)

    suspend fun topPodcasts(): List<PodcastSearchResult> = searchService.topPodcasts()

    // ------------------------------------------------------------- subscriptions

    /**
     * Subscribes to [feedUrl], fetching the feed first so the library never shows a
     * show we could not actually read.
     *
     * @return the podcast id, or the existing id when already subscribed.
     */
    @Throws(IOException::class)
    suspend fun subscribe(feedUrl: String): Long {
        val normalized = feedUrl.normalizeFeedUrl()
        podcastDao.getByFeedUrl(normalized)?.let { return it.id }

        val (resolvedUrl, feed) = feedService.fetch(normalized)
        podcastDao.getByFeedUrl(resolvedUrl)?.let { existing ->
            syncEpisodes(existing.id, feed)
            return existing.id
        }

        val now = System.currentTimeMillis()
        val podcast = Podcast(
            feedUrl = resolvedUrl,
            title = feed.title,
            author = feed.author,
            description = feed.description,
            imageUrl = feed.imageUrl,
            websiteUrl = feed.websiteUrl,
            category = feed.category,
            subscribedAt = now,
            lastRefreshedAt = now,
        )
        val id = podcastDao.insert(podcast)
        val podcastId = if (id > 0) id else podcastDao.getByFeedUrl(resolvedUrl)?.id ?: return -1L

        syncEpisodes(podcastId, feed)
        return podcastId
    }

    suspend fun unsubscribe(podcastId: Long) {
        // Reclaim the audio before the rows pointing at it are cascade-deleted.
        episodeDao.getWithLocalFiles(podcastId).forEach { fileStore.delete(it.localPath) }
        podcastDao.deleteById(podcastId)
    }

    suspend fun setAutoDownload(podcastId: Long, enabled: Boolean) =
        podcastDao.setAutoDownload(podcastId, enabled)

    // ----------------------------------------------------------------- refresh

    @Throws(IOException::class)
    suspend fun refresh(podcastId: Long): RefreshResult {
        val podcast = podcastDao.getById(podcastId) ?: return RefreshResult(podcastId, emptyList())
        val (_, feed) = feedService.fetch(podcast.feedUrl)
        podcastDao.updateMetadata(
            id = podcast.id,
            title = feed.title,
            author = feed.author.ifEmpty { podcast.author },
            description = feed.description.ifEmpty { podcast.description },
            imageUrl = feed.imageUrl ?: podcast.imageUrl,
            websiteUrl = feed.websiteUrl ?: podcast.websiteUrl,
            category = feed.category.ifEmpty { podcast.category },
            refreshedAt = System.currentTimeMillis(),
        )
        return RefreshResult(podcastId, syncEpisodes(podcastId, feed))
    }

    /**
     * Refreshes every subscription. One unreachable feed must not stop the rest, so
     * failures are logged and skipped.
     */
    suspend fun refreshAll(): List<RefreshResult> = podcastDao.getAll().mapNotNull { podcast ->
        try {
            refresh(podcast.id)
        } catch (e: IOException) {
            Log.w(TAG, "Refresh failed for ${podcast.title}: ${e.message}")
            null
        }
    }

    /** Inserts episodes new to us and refreshes the feed-owned fields of the rest. */
    private suspend fun syncEpisodes(podcastId: Long, feed: ParsedFeed): List<Episode> {
        val known = episodeDao.getGuids(podcastId).toHashSet()
        val now = System.currentTimeMillis()

        val fresh = feed.episodes
            .filter { it.guid !in known }
            .map { parsed ->
                Episode(
                    podcastId = podcastId,
                    guid = parsed.guid,
                    title = parsed.title,
                    description = parsed.description,
                    audioUrl = parsed.audioUrl,
                    imageUrl = parsed.imageUrl,
                    websiteUrl = parsed.websiteUrl,
                    publishedAt = parsed.publishedAt,
                    durationMs = parsed.durationMs,
                    sizeBytes = parsed.sizeBytes,
                    discoveredAt = now,
                )
            }

        if (fresh.isNotEmpty()) episodeDao.insertAll(fresh)

        // Titles get fixed and media URLs get re-hosted; keep the recent window current
        // without rewriting a decade of back catalogue on every refresh.
        feed.episodes
            .filter { it.guid in known }
            .sortedByDescending { it.publishedAt }
            .take(RECENT_WINDOW)
            .forEach { parsed ->
                episodeDao.refreshFeedFields(
                    podcastId = podcastId,
                    guid = parsed.guid,
                    title = parsed.title,
                    description = parsed.description,
                    audioUrl = parsed.audioUrl,
                    imageUrl = parsed.imageUrl,
                    websiteUrl = parsed.websiteUrl,
                    publishedAt = parsed.publishedAt,
                    durationMs = parsed.durationMs,
                    sizeBytes = parsed.sizeBytes,
                )
            }

        // Read back so callers get real row ids for the new episodes.
        return if (fresh.isEmpty()) {
            emptyList()
        } else {
            fresh.mapNotNull { episodeDao.getByGuid(podcastId, it.guid) }
        }
    }

    // ------------------------------------------------------------ episode state

    suspend fun savePosition(episodeId: Long, positionMs: Long) =
        episodeDao.updatePosition(episodeId, positionMs)

    suspend fun saveProgress(episodeId: Long, positionMs: Long, isPlayed: Boolean) =
        episodeDao.updateProgress(episodeId, positionMs, isPlayed)

    suspend fun setPlayed(episodeId: Long, isPlayed: Boolean) = episodeDao.setPlayed(episodeId, isPlayed)

    suspend fun setArchived(episodeId: Long, archived: Boolean) =
        episodeDao.setArchived(episodeId, archived)

    suspend fun updateDuration(episodeId: Long, durationMs: Long) =
        episodeDao.updateDuration(episodeId, durationMs)

    // ------------------------------------------------------------------- queue

    fun observeQueue(): Flow<List<EpisodeWithPodcast>> = queueDao.observeQueue()

    fun observeQueueCount(): Flow<Int> = queueDao.observeCount()

    suspend fun queuedEpisodeIds(): List<Long> = queueDao.getEpisodeIds()

    suspend fun persistQueue(episodeIds: List<Long>) = queueDao.replaceAll(episodeIds)

    companion object {
        private const val RECENT_WINDOW = 50
    }
}
