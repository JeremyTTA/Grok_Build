package com.ttaweb.podcatch.data.remote

import com.ttaweb.podcatch.util.toSingleLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

data class PodcastSearchResult(
    val collectionId: Long,
    val title: String,
    val author: String,
    val feedUrl: String,
    val artworkUrl: String?,
    val genre: String,
    val episodeCount: Int,
)

/**
 * Podcast discovery through Apple's public iTunes Search API: no key, no account, no
 * rate-limit registration. Results only supply the feed URL — everything after that
 * comes from the podcast's own RSS.
 */
class PodcastSearchService(private val client: OkHttpClient) {

    private companion object {
        const val SEARCH_URL = "https://itunes.apple.com/search"
        const val LOOKUP_URL = "https://itunes.apple.com/lookup"
        const val CHARTS_URL = "https://itunes.apple.com/%s/rss/toppodcasts/limit=%d/json"
    }

    @Throws(IOException::class)
    suspend fun search(term: String, limit: Int = 40): List<PodcastSearchResult> {
        if (term.isBlank()) return emptyList()

        val url = SEARCH_URL.toHttpUrl().newBuilder()
            .addQueryParameter("term", term.trim())
            .addQueryParameter("media", "podcast")
            .addQueryParameter("entity", "podcast")
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("country", country())
            .build()
            .toString()

        return parseResults(getJson(url))
    }

    /**
     * The top shows chart. The chart feed itself only carries collection ids, so the
     * ids are resolved to real feed URLs with one batched lookup call.
     */
    @Throws(IOException::class)
    suspend fun topPodcasts(limit: Int = 30): List<PodcastSearchResult> {
        val chartsUrl = String.format(Locale.US, CHARTS_URL, country(), limit)
        val chart = getJson(chartsUrl)

        val entries = chart.optJSONObject("feed")?.optJSONArray("entry") ?: return emptyList()
        val ids = buildList {
            for (i in 0 until entries.length()) {
                val id = entries.optJSONObject(i)
                    ?.optJSONObject("id")
                    ?.optJSONObject("attributes")
                    ?.optString("im:id")
                    ?.takeIf { it.isNotBlank() }
                if (id != null) add(id)
            }
        }
        if (ids.isEmpty()) return emptyList()

        val lookupUrl = LOOKUP_URL.toHttpUrl().newBuilder()
            .addQueryParameter("id", ids.joinToString(","))
            .addQueryParameter("entity", "podcast")
            .build()
            .toString()

        // The lookup response is unordered; restore the chart ranking.
        val rank: Map<Long, Int> = ids.withIndex()
            .mapNotNull { (index, id) -> id.toLongOrNull()?.let { it to index } }
            .toMap()
        return parseResults(getJson(lookupUrl))
            .sortedBy { rank[it.collectionId] ?: Int.MAX_VALUE }
    }

    /** Internal rather than private so unit tests can feed it canned responses. */
    internal fun parseResults(json: JSONObject): List<PodcastSearchResult> {
        val results = json.optJSONArray("results") ?: return emptyList()
        return buildList {
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val feedUrl = item.optString("feedUrl").takeIf { it.isNotBlank() } ?: continue
                val title = item.optString("collectionName").ifBlank { item.optString("trackName") }
                if (title.isBlank()) continue

                add(
                    PodcastSearchResult(
                        collectionId = item.optLong("collectionId"),
                        title = title.toSingleLine(),
                        author = item.optString("artistName").toSingleLine(),
                        feedUrl = feedUrl,
                        artworkUrl = item.optString("artworkUrl600").takeIf { it.isNotBlank() }
                            ?: item.optString("artworkUrl100").takeIf { it.isNotBlank() },
                        genre = item.optString("primaryGenreName"),
                        episodeCount = item.optInt("trackCount"),
                    )
                )
            }
        }
    }

    @Throws(IOException::class)
    private suspend fun getJson(url: String): JSONObject = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).withUserAgent().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Search failed (HTTP ${response.code})")
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) throw IOException("Search returned an empty response")
            JSONObject(body)
        }
    }

    private fun country(): String =
        Locale.getDefault().country.takeIf { it.length == 2 }?.lowercase() ?: "us"
}
