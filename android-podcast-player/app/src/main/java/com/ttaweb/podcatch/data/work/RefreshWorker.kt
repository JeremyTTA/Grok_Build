package com.ttaweb.podcatch.data.work

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ttaweb.podcatch.PodcatchApplication
import java.util.concurrent.TimeUnit

private const val TAG = "RefreshWorker"

/**
 * Pulls every subscribed feed in the background and kicks off auto-downloads for shows
 * that asked for them.
 */
class RefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as PodcatchApplication).container

        return try {
            val results = container.podcastRepository.refreshAll()

            for (result in results) {
                if (result.newEpisodes.isEmpty()) continue
                val podcast = container.database.podcastDao().getById(result.podcastId) ?: continue
                if (podcast.autoDownload) {
                    container.downloadRepository.enqueueAll(result.newEpisodes)
                }
            }

            container.downloadRepository.pruneOrphanFiles()
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "Background refresh failed", e)
            if (runAttemptCount < 2) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val UNIQUE_NAME = "periodic-feed-refresh"

        fun schedule(context: Context, enabled: Boolean) {
            val workManager = WorkManager.getInstance(context.applicationContext)
            if (!enabled) {
                workManager.cancelUniqueWork(UNIQUE_NAME)
                return
            }

            val request = PeriodicWorkRequestBuilder<RefreshWorker>(6, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setInitialDelay(15, TimeUnit.MINUTES)
                .build()

            workManager.enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
