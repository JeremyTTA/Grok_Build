package com.ttaweb.podcatch

import com.ttaweb.podcatch.data.remote.Http
import com.ttaweb.podcatch.data.remote.PodcastSearchService
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PodcastSearchServiceTest {

    private val service = PodcastSearchService(Http.client())

    @Test
    fun `maps a search response onto results`() {
        val results = service.parseResults(
            JSONObject(
                """
                {"resultCount": 2, "results": [
                  {
                    "collectionId": 111,
                    "collectionName": "The Example Show",
                    "artistName": "Example Media",
                    "feedUrl": "https://example.com/feed.xml",
                    "artworkUrl600": "https://example.com/600.jpg",
                    "artworkUrl100": "https://example.com/100.jpg",
                    "primaryGenreName": "Technology",
                    "trackCount": 212
                  },
                  {
                    "collectionId": 222,
                    "trackName": "Fallback Name",
                    "artistName": "Someone",
                    "feedUrl": "https://other.example.com/rss",
                    "artworkUrl100": "https://other.example.com/100.jpg",
                    "primaryGenreName": "News",
                    "trackCount": 0
                  }
                ]}
                """.trimIndent()
            )
        )

        assertEquals(2, results.size)

        val first = results[0]
        assertEquals(111L, first.collectionId)
        assertEquals("The Example Show", first.title)
        assertEquals("Example Media", first.author)
        assertEquals("https://example.com/feed.xml", first.feedUrl)
        assertEquals("https://example.com/600.jpg", first.artworkUrl)
        assertEquals("Technology", first.genre)
        assertEquals(212, first.episodeCount)

        // Falls back to trackName and the small artwork.
        assertEquals("Fallback Name", results[1].title)
        assertEquals("https://other.example.com/100.jpg", results[1].artworkUrl)
    }

    @Test
    fun `drops entries with no feed url`() {
        val results = service.parseResults(
            JSONObject(
                """
                {"results": [
                  {"collectionId": 1, "collectionName": "No feed here", "artistName": "X"},
                  {"collectionId": 2, "collectionName": "Has a feed", "feedUrl": "https://ok.example.com/f.xml"}
                ]}
                """.trimIndent()
            )
        )

        assertEquals(1, results.size)
        assertEquals("Has a feed", results.single().title)
    }

    @Test
    fun `returns nothing for an empty or malformed payload`() {
        assertTrue(service.parseResults(JSONObject("""{"resultCount": 0, "results": []}""")).isEmpty())
        assertTrue(service.parseResults(JSONObject("""{"errorMessage": "nope"}""")).isEmpty())
    }
}
