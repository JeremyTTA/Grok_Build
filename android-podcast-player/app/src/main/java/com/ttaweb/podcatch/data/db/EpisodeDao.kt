package com.ttaweb.podcatch.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** Row shape for the per-show unplayed badge in the library. */
data class UnplayedCount(val podcastId: Long, val count: Int)

@Dao
interface EpisodeDao {

    @Query(
        """
        SELECT * FROM episodes
        WHERE podcastId = :podcastId AND (isArchived = 0 OR :includeArchived = 1)
        ORDER BY publishedAt DESC
        """
    )
    fun observeForPodcast(podcastId: Long, includeArchived: Boolean): Flow<List<Episode>>

    @Transaction
    @Query(
        """
        SELECT * FROM episodes
        WHERE isArchived = 0
        ORDER BY publishedAt DESC
        LIMIT :limit
        """
    )
    fun observeLatest(limit: Int): Flow<List<EpisodeWithPodcast>>

    @Transaction
    @Query(
        """
        SELECT * FROM episodes
        WHERE positionMs > 0 AND isPlayed = 0 AND isArchived = 0
        ORDER BY publishedAt DESC
        LIMIT :limit
        """
    )
    fun observeInProgress(limit: Int): Flow<List<EpisodeWithPodcast>>

    @Transaction
    @Query(
        """
        SELECT * FROM episodes
        WHERE downloadState != 0
        ORDER BY publishedAt DESC
        """
    )
    fun observeDownloads(): Flow<List<EpisodeWithPodcast>>

    @Transaction
    @Query("SELECT * FROM episodes WHERE id = :id")
    fun observeWithPodcast(id: Long): Flow<EpisodeWithPodcast?>

    @Transaction
    @Query("SELECT * FROM episodes WHERE id = :id")
    suspend fun getWithPodcast(id: Long): EpisodeWithPodcast?

    @Query("SELECT * FROM episodes WHERE id = :id")
    suspend fun getById(id: Long): Episode?

    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId AND guid = :guid")
    suspend fun getByGuid(podcastId: Long, guid: String): Episode?

    @Query("SELECT guid FROM episodes WHERE podcastId = :podcastId")
    suspend fun getGuids(podcastId: Long): List<String>

    @Query(
        """
        SELECT podcastId, COUNT(*) AS count FROM episodes
        WHERE isPlayed = 0 AND isArchived = 0
        GROUP BY podcastId
        """
    )
    fun observeUnplayedCounts(): Flow<List<UnplayedCount>>

    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId AND localPath IS NOT NULL")
    suspend fun getWithLocalFiles(podcastId: Long): List<Episode>

    @Query("SELECT localPath FROM episodes WHERE localPath IS NOT NULL")
    suspend fun getAllLocalPaths(): List<String>

    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId AND downloadState != 0")
    suspend fun getDownloadsForPodcast(podcastId: Long): List<Episode>

    /** New episodes only — an IGNORE conflict keeps local playback state intact. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(episodes: List<Episode>): List<Long>

    @Query(
        """
        UPDATE episodes SET
            title = :title,
            description = :description,
            audioUrl = :audioUrl,
            imageUrl = :imageUrl,
            websiteUrl = :websiteUrl,
            publishedAt = :publishedAt,
            durationMs = CASE WHEN :durationMs > 0 THEN :durationMs ELSE durationMs END,
            sizeBytes = CASE WHEN :sizeBytes > 0 THEN :sizeBytes ELSE sizeBytes END
        WHERE podcastId = :podcastId AND guid = :guid
        """
    )
    suspend fun refreshFeedFields(
        podcastId: Long,
        guid: String,
        title: String,
        description: String,
        audioUrl: String,
        imageUrl: String?,
        websiteUrl: String?,
        publishedAt: Long,
        durationMs: Long,
        sizeBytes: Long,
    )

    @Query("UPDATE episodes SET positionMs = :positionMs WHERE id = :id")
    suspend fun updatePosition(id: Long, positionMs: Long)

    @Query("UPDATE episodes SET positionMs = :positionMs, isPlayed = :isPlayed WHERE id = :id")
    suspend fun updateProgress(id: Long, positionMs: Long, isPlayed: Boolean)

    @Query("UPDATE episodes SET isPlayed = :isPlayed, positionMs = CASE WHEN :isPlayed THEN 0 ELSE positionMs END WHERE id = :id")
    suspend fun setPlayed(id: Long, isPlayed: Boolean)

    @Query("UPDATE episodes SET isArchived = :isArchived WHERE id = :id")
    suspend fun setArchived(id: Long, isArchived: Boolean)

    @Query("UPDATE episodes SET durationMs = :durationMs WHERE id = :id AND durationMs != :durationMs")
    suspend fun updateDuration(id: Long, durationMs: Long)

    @Query(
        """
        UPDATE episodes SET
            downloadState = :state,
            localPath = :localPath,
            downloadedBytes = :downloadedBytes,
            sizeBytes = CASE WHEN :totalBytes > 0 THEN :totalBytes ELSE sizeBytes END
        WHERE id = :id
        """
    )
    suspend fun updateDownload(
        id: Long,
        state: Int,
        localPath: String?,
        downloadedBytes: Long,
        totalBytes: Long,
    )

    @Query("UPDATE episodes SET downloadState = :state WHERE id = :id")
    suspend fun updateDownloadState(id: Long, state: Int)

    @Query("UPDATE episodes SET downloadState = 0, localPath = NULL, downloadedBytes = 0 WHERE id = :id")
    suspend fun clearDownload(id: Long)

    @Query("UPDATE episodes SET downloadState = 0, localPath = NULL, downloadedBytes = 0 WHERE downloadState != 0")
    suspend fun clearAllDownloads()

    @Query("DELETE FROM episodes WHERE podcastId = :podcastId")
    suspend fun deleteForPodcast(podcastId: Long)
}
