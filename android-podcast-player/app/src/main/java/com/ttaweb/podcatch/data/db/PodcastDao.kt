package com.ttaweb.podcatch.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PodcastDao {

    @Query("SELECT * FROM podcasts ORDER BY title COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<Podcast>>

    @Query("SELECT * FROM podcasts ORDER BY title COLLATE NOCASE ASC")
    suspend fun getAll(): List<Podcast>

    @Query("SELECT * FROM podcasts WHERE id = :id")
    fun observeById(id: Long): Flow<Podcast?>

    @Query("SELECT * FROM podcasts WHERE id = :id")
    suspend fun getById(id: Long): Podcast?

    @Query("SELECT * FROM podcasts WHERE feedUrl = :feedUrl")
    suspend fun getByFeedUrl(feedUrl: String): Podcast?

    @Query("SELECT feedUrl FROM podcasts")
    fun observeSubscribedFeedUrls(): Flow<List<String>>

    /** Returns the new row id, or -1 when we are already subscribed. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(podcast: Podcast): Long

    @Update
    suspend fun update(podcast: Podcast)

    @Delete
    suspend fun delete(podcast: Podcast)

    @Query("DELETE FROM podcasts WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query(
        """
        UPDATE podcasts SET
            title = :title,
            author = :author,
            description = :description,
            imageUrl = :imageUrl,
            websiteUrl = :websiteUrl,
            category = :category,
            lastRefreshedAt = :refreshedAt
        WHERE id = :id
        """
    )
    suspend fun updateMetadata(
        id: Long,
        title: String,
        author: String,
        description: String,
        imageUrl: String?,
        websiteUrl: String?,
        category: String,
        refreshedAt: Long,
    )

    @Query("UPDATE podcasts SET autoDownload = :enabled WHERE id = :id")
    suspend fun setAutoDownload(id: Long, enabled: Boolean)
}
