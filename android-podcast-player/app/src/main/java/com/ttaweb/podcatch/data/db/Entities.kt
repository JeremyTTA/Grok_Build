package com.ttaweb.podcatch.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(
    tableName = "podcasts",
    indices = [Index(value = ["feedUrl"], unique = true)],
)
data class Podcast(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val feedUrl: String,
    val title: String,
    val author: String = "",
    val description: String = "",
    val imageUrl: String? = null,
    val websiteUrl: String? = null,
    val category: String = "",
    val subscribedAt: Long = 0,
    val lastRefreshedAt: Long = 0,
    /** Download every new episode as soon as it shows up in the feed. */
    val autoDownload: Boolean = false,
)

object DownloadState {
    const val NONE = 0
    const val QUEUED = 1
    const val DOWNLOADING = 2
    const val DOWNLOADED = 3
    const val FAILED = 4
}

@Entity(
    tableName = "episodes",
    foreignKeys = [
        ForeignKey(
            entity = Podcast::class,
            parentColumns = ["id"],
            childColumns = ["podcastId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["podcastId"]),
        Index(value = ["podcastId", "guid"], unique = true),
        Index(value = ["publishedAt"]),
    ],
)
data class Episode(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val podcastId: Long,
    /** Feed-provided <guid>, falling back to the enclosure URL. */
    val guid: String,
    val title: String,
    val description: String = "",
    val audioUrl: String,
    val imageUrl: String? = null,
    val websiteUrl: String? = null,
    val publishedAt: Long = 0,
    /** Duration from the feed, corrected once the player knows better. 0 = unknown. */
    val durationMs: Long = 0,
    val sizeBytes: Long = 0,
    val positionMs: Long = 0,
    val isPlayed: Boolean = false,
    val isArchived: Boolean = false,
    val downloadState: Int = DownloadState.NONE,
    val localPath: String? = null,
    val downloadedBytes: Long = 0,
    val discoveredAt: Long = 0,
) {
    /** What the player should actually open: the local file once we have it. */
    val playbackUri: String get() = localPath?.takeIf { downloadState == DownloadState.DOWNLOADED } ?: audioUrl

    val isDownloaded: Boolean get() = downloadState == DownloadState.DOWNLOADED

    /** 0f..1f, or null when we have no duration to measure against. */
    val progressFraction: Float?
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else null

    val isStarted: Boolean get() = positionMs > 0 && !isPlayed
}

/** An episode plus the show it belongs to — what every list in the app wants. */
data class EpisodeWithPodcast(
    @Embedded val episode: Episode,
    @Relation(parentColumn = "podcastId", entityColumn = "id")
    val podcast: Podcast,
)

@Entity(
    tableName = "queue",
    foreignKeys = [
        ForeignKey(
            entity = Episode::class,
            parentColumns = ["id"],
            childColumns = ["episodeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["episodeId"], unique = true)],
)
data class QueueItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val episodeId: Long,
    val position: Int,
)
