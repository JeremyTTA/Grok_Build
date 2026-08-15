package com.ttaweb.podcatch.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class QueueDao {

    @Transaction
    @Query(
        """
        SELECT e.* FROM episodes e
        INNER JOIN queue q ON q.episodeId = e.id
        ORDER BY q.position ASC
        """
    )
    abstract fun observeQueue(): Flow<List<EpisodeWithPodcast>>

    @Query("SELECT episodeId FROM queue ORDER BY position ASC")
    abstract suspend fun getEpisodeIds(): List<Long>

    @Query("SELECT COUNT(*) FROM queue")
    abstract fun observeCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(items: List<QueueItem>)

    @Query("DELETE FROM queue")
    abstract suspend fun clear()

    /**
     * The player's playlist is the source of truth for order; this mirrors it so the
     * queue survives the process being killed.
     */
    @Transaction
    open suspend fun replaceAll(episodeIds: List<Long>) {
        clear()
        if (episodeIds.isNotEmpty()) {
            insertAll(episodeIds.mapIndexed { index, id -> QueueItem(episodeId = id, position = index) })
        }
    }
}
