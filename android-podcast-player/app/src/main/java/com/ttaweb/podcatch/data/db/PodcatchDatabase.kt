package com.ttaweb.podcatch.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Podcast::class, Episode::class, QueueItem::class],
    version = 1,
    exportSchema = true,
)
abstract class PodcatchDatabase : RoomDatabase() {

    abstract fun podcastDao(): PodcastDao
    abstract fun episodeDao(): EpisodeDao
    abstract fun queueDao(): QueueDao

    companion object {
        private const val NAME = "podcatch.db"

        @Volatile
        private var instance: PodcatchDatabase? = null

        fun get(context: Context): PodcatchDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PodcatchDatabase::class.java,
                    NAME,
                )
                    .build()
                    .also { instance = it }
            }
    }
}
