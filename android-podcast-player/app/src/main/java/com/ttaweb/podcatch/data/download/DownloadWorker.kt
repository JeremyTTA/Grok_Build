package com.ttaweb.podcatch.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.ttaweb.podcatch.PodcatchApplication
import com.ttaweb.podcatch.R
import com.ttaweb.podcatch.data.db.DownloadState
import com.ttaweb.podcatch.data.remote.withUserAgent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Downloads one episode to app storage, writing progress into the database as it goes
 * so any screen showing that episode updates itself.
 *
 * Partial downloads are kept as `.part` files and resumed with a Range request, which
 * matters on a phone that loses signal halfway through a two-hour show.
 */
class DownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    private val container get() = (applicationContext as PodcatchApplication).container

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val episodeId = inputData.getLong(KEY_EPISODE_ID, -1L)
        if (episodeId <= 0) return@withContext Result.failure()

        val episodeDao = container.database.episodeDao()
        val episode = episodeDao.getById(episodeId) ?: return@withContext Result.failure()
        val fileStore = container.fileStore

        // Already on disk from an earlier run.
        if (episode.isDownloaded && episode.localPath?.let { File(it).exists() } == true) {
            return@withContext Result.success()
        }

        val target = fileStore.fileFor(episodeId, episode.audioUrl)
        val partial = fileStore.partialFileFor(episodeId, episode.audioUrl)
        val alreadyHave = if (partial.exists()) partial.length() else 0L

        episodeDao.updateDownload(
            id = episodeId,
            state = DownloadState.DOWNLOADING,
            localPath = null,
            downloadedBytes = alreadyHave,
            totalBytes = episode.sizeBytes,
        )

        try {
            setForegroundSafely(episode.title, 0)

            val requestBuilder = Request.Builder().url(episode.audioUrl).withUserAgent()
            if (alreadyHave > 0) requestBuilder.header("Range", "bytes=$alreadyHave-")

            container.httpClient.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")

                val resuming = response.code == 206 && alreadyHave > 0
                val body = response.body ?: throw IOException("Empty response")
                val contentLength = body.contentLength().takeIf { it > 0 } ?: 0L
                val totalBytes = if (resuming) alreadyHave + contentLength else contentLength

                if (!resuming && partial.exists()) partial.delete()

                var written = if (resuming) alreadyHave else 0L
                var lastPublished = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partial, resuming).use { output ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            written += read

                            if (written - lastPublished >= PROGRESS_STEP_BYTES) {
                                lastPublished = written
                                episodeDao.updateDownload(
                                    id = episodeId,
                                    state = DownloadState.DOWNLOADING,
                                    localPath = null,
                                    downloadedBytes = written,
                                    totalBytes = totalBytes,
                                )
                                val percent = if (totalBytes > 0) {
                                    ((written * 100) / totalBytes).toInt()
                                } else {
                                    0
                                }
                                setForegroundSafely(episode.title, percent)
                            }
                        }
                        output.flush()
                    }
                }

                if (!partial.renameTo(target)) throw IOException("Could not finalise the download")

                episodeDao.updateDownload(
                    id = episodeId,
                    state = DownloadState.DOWNLOADED,
                    localPath = target.absolutePath,
                    downloadedBytes = target.length(),
                    totalBytes = target.length(),
                )
            }
            Result.success()
        } catch (e: Exception) {
            // A cancelled job keeps its .part file so the next attempt can resume.
            // NonCancellable because the surrounding scope is already dead by then.
            withContext(NonCancellable) {
                val state = if (isStopped) DownloadState.NONE else DownloadState.FAILED
                episodeDao.updateDownload(episodeId, state, null, partial.length(), 0)
            }
            when {
                isStopped -> Result.failure()
                runAttemptCount < MAX_ATTEMPTS -> Result.retry()
                else -> Result.failure()
            }
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        foregroundInfo(inputData.getString(KEY_EPISODE_TITLE).orEmpty(), 0)

    private suspend fun setForegroundSafely(title: String, percent: Int) {
        // Foreground promotion is best-effort: it fails if notifications are denied or
        // the OS declines the expedited slot, neither of which should fail the download.
        runCatching { setForeground(foregroundInfo(title, percent)) }
    }

    private fun foregroundInfo(title: String, percent: Int): ForegroundInfo {
        createChannel()

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle(title.ifEmpty { "Downloading episode" })
            .setContentText(if (percent > 0) "$percent%" else "Starting…")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, percent, percent <= 0)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun createChannel() {
        val manager = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                applicationContext.getString(R.string.download_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
    }

    companion object {
        const val KEY_EPISODE_ID = "episode_id"
        const val KEY_EPISODE_TITLE = "episode_title"

        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 2001
        private const val BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_STEP_BYTES = 256 * 1024L
        private const val MAX_ATTEMPTS = 3

        fun workName(episodeId: Long) = "download-episode-$episodeId"
    }
}
