package com.ttaweb.podcatch.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** Fetches a feed URL and turns it into a [ParsedFeed]. */
class FeedService(private val client: OkHttpClient) {

    private val feedLinkRegex = Regex(
        """<link[^>]+type=["']application/(?:rss|atom)\+xml["'][^>]*>""",
        RegexOption.IGNORE_CASE,
    )
    private val hrefRegex = Regex("""href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    /**
     * @param url a feed URL, or a website URL whose HTML advertises one.
     * @return the parsed feed together with the URL it was ultimately read from,
     *         which may differ after redirects or feed discovery.
     */
    @Throws(IOException::class)
    suspend fun fetch(url: String): Pair<String, ParsedFeed> = fetch(url, discoveryHops = 1)

    private suspend fun fetch(url: String, discoveryHops: Int): Pair<String, ParsedFeed> {
        val normalized = url.normalizeFeedUrl()
        val request = Request.Builder().url(normalized).withUserAgent().build()

        val response = withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { httpResponse ->
                if (!httpResponse.isSuccessful) {
                    throw IOException("Feed returned HTTP ${httpResponse.code}")
                }
                val body = httpResponse.body ?: throw IOException("Feed returned an empty response")
                val finalUrl = httpResponse.request.url.toString()
                val contentType = httpResponse.header("Content-Type").orEmpty().lowercase()

                // Someone pasted a website address rather than a feed address.
                if (contentType.startsWith("text/html")) {
                    FetchResult.WebPage(discoverFeedUrl(body.string(), finalUrl))
                } else {
                    FetchResult.Feed(finalUrl, FeedParser.parse(body.byteStream()))
                }
            }
        }

        return when (response) {
            is FetchResult.Feed -> response.url to response.feed

            is FetchResult.WebPage -> {
                val discovered = response.feedUrl
                if (discovered == null || discoveryHops <= 0) {
                    throw FeedParseException("That page does not link to a podcast feed.")
                }
                fetch(discovered, discoveryHops - 1)
            }
        }
    }

    private sealed interface FetchResult {
        data class Feed(val url: String, val feed: ParsedFeed) : FetchResult
        data class WebPage(val feedUrl: String?) : FetchResult
    }

    private fun discoverFeedUrl(html: String, baseUrl: String): String? {
        val tag = feedLinkRegex.find(html)?.value ?: return null
        val href = hrefRegex.find(tag)?.groupValues?.get(1) ?: return null
        return resolveAgainst(baseUrl, href.trim())
    }

    private fun resolveAgainst(baseUrl: String, href: String): String {
        return when {
            href.startsWith("http://", true) || href.startsWith("https://", true) -> href
            href.startsWith("//") -> "https:$href"
            href.startsWith("/") -> originOf(baseUrl)?.plus(href) ?: href
            else -> baseUrl.substringBeforeLast('/') + "/" + href
        }
    }

    private fun originOf(url: String): String? = Regex("^https?://[^/]+").find(url)?.value
}
