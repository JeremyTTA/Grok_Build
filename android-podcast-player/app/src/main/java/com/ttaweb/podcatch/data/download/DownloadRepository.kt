package com.ttaweb.podcatch.data.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.ttaweb.podcatch.data.db.DownloadState
import com.ttaweb.podcatch.data.db.Episode
import com.ttaweb.podcatch.data.db.EpisodeDao
import com.ttaweb.podcatch.data.repository.SettingsRepository

/** Starts, cancels and cleans up episode downloads. */
class DownloadRepository(
    context: Context,
    private val episodeDao: EpisodeDao,
    private val fileStore: EpisodeFileStore,
    private val settings: SettingsRepository,
) {

    private val workManager = WorkManager.getInstance(context.applicationContext)

    suspend fun enqueue(episode: Episode) {
        if (episode.isDownloaded) return

        episodeDao.updateDownloadState(episode.id, DownloadState.QUEUED)

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (settings.downloadOnWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            )
            .setRequiresStorageNotLow(true)
            .build()

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(constraints)
            .setInputData(
                Data.Builder()
                    .putLong(DownloadWorker.KEY_EPISODE_ID, episode.id)
                    .putString(DownloadWorker.KEY_EPISODE_TITLE, episode.title)
                    .build()
            )
            .addTag(TAG_DOWNLOAD)
            .build()

        workManager.enqueueUniqueWork(
            DownloadWorker.workName(episode.id),
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    suspend fun enqueueAll(episodes: List<Episode>) = episodes.forEach { enqueue(it) }

    suspend fun cancel(episodeId: Long) {
        workManager.cancelUniqueWork(DownloadWorker.workName(episodeId))
        val episode = episodeDao.getById(episodeId)
        fileStore.delete(fileStore.partialFileFor(episodeId, episode?.audioUrl.orEmpty()).absolutePath)
        episodeDao.clearDownload(episodeId)
    }

    /** Removes the downloaded file but keeps the episode and its listening progress. */
    suspend fun deleteDownload(episodeId: Long) {
        workManager.cancelUniqueWork(DownloadWorker.workName(episodeId))
        val episode = episodeDao.getById(episodeId) ?: return
        fileStore.delete(episode.localPath)
        fileStore.delete(fileStore.partialFileFor(episodeId, episode.audioUrl).absolutePath)
        episodeDao.clearDownload(episodeId)
    }

    suspend fun cancelForPodcast(podcastId: Long) {
        episodeDao.getDownloadsForPodcast(podcastId).forEach {
            workManager.cancelUniqueWork(DownloadWorker.workName(it.id))
        }
    }

    suspend fun deleteAllDownloads() {
        workManager.cancelAllWorkByTag(TAG_DOWNLOAD)
        episodeDao.getAllLocalPaths().forEach { fileStore.delete(it) }
        episodeDao.clearAllDownloads()
        fileStore.deleteOrphans(emptySet())
    }

    /** Drops files left behind by crashes or force-stops. */
    suspend fun pruneOrphanFiles() {
        fileStore.deleteOrphans(episodeDao.getAllLocalPaths().toSet())
    }

    fun usedBytes(): Long = fileStore.usedBytes()

    private companion object {
        const val TAG_DOWNLOAD = "episode-download"
    }
}
