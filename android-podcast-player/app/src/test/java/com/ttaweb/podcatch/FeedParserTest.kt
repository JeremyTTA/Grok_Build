package com.ttaweb.podcatch

import com.ttaweb.podcatch.data.remote.FeedParseException
import com.ttaweb.podcatch.data.remote.FeedParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser

class FeedParserTest {

    /**
     * Android's own pull parser is kxml2, so constructing it directly gives these
     * tests the same parser the app uses on-device — without the stubbed android.jar.
     */
    private fun parse(xml: String) = FeedParser.parse(xml.byteInputStream()) { KXmlParser() }

    @Test
    fun `reads a standard rss podcast feed`() {
        val feed = parse(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
              <channel>
                <title>The Example Show</title>
                <link>https://example.com</link>
                <description>&lt;p&gt;A show about &amp;amp; things.&lt;/p&gt;</description>
                <itunes:author>Example Media</itunes:author>
                <itunes:image href="https://example.com/art.jpg"/>
                <itunes:category text="Technology"/>
                <item>
                  <title>Episode One</title>
                  <guid isPermaLink="false">ep-1</guid>
                  <pubDate>Tue, 12 Aug 2025 09:00:00 GMT</pubDate>
                  <itunes:duration>1:02:03</itunes:duration>
                  <description>First one.</description>
                  <enclosure url="https://cdn.example.com/1.mp3" type="audio/mpeg" length="48000000"/>
                </item>
                <item>
                  <title>Episode Two</title>
                  <guid>ep-2</guid>
                  <pubDate>Tue, 19 Aug 2025 09:00:00 GMT</pubDate>
                  <itunes:duration>2400</itunes:duration>
                  <enclosure url="https://cdn.example.com/2.mp3" type="audio/mpeg" length="24000000"/>
                </item>
              </channel>
            </rss>
            """.trimIndent()
        )

        assertEquals("The Example Show", feed.title)
        assertEquals("Example Media", feed.author)
        assertEquals("A show about & things.", feed.description)
        assertEquals("https://example.com/art.jpg", feed.imageUrl)
        assertEquals("Technology", feed.category)
        assertEquals("https://example.com", feed.websiteUrl)

        assertEquals(2, feed.episodes.size)

        val first = feed.episodes[0]
        assertEquals("Episode One", first.title)
        assertEquals("ep-1", first.guid)
        assertEquals("https://cdn.example.com/1.mp3", first.audioUrl)
        assertEquals(48_000_000L, first.sizeBytes)
        assertEquals(3_723_000L, first.durationMs)
        assertTrue(first.publishedAt > 0)

        assertEquals(2_400_000L, feed.episodes[1].durationMs)
    }

    @Test
    fun `falls back to the rss image wrapper for artwork`() {
        val feed = parse(
            """
            <rss version="2.0"><channel>
              <title>Wrapper Art</title>
              <image>
                <url>https://example.com/cover.png</url>
                <title>Wrapper Art</title>
                <link>https://example.com/show</link>
              </image>
              <item>
                <title>Only episode</title>
                <enclosure url="https://cdn.example.com/a.mp3" type="audio/mpeg"/>
              </item>
            </channel></rss>
            """.trimIndent()
        )

        assertEquals("https://example.com/cover.png", feed.imageUrl)
        assertEquals(1, feed.episodes.size)
    }

    @Test
    fun `skips items with no playable enclosure`() {
        val feed = parse(
            """
            <rss version="2.0"><channel>
              <title>Mixed</title>
              <item>
                <title>Blog post, no audio</title>
                <guid>post-1</guid>
              </item>
              <item>
                <title>A PDF is not audio</title>
                <enclosure url="https://example.com/notes.pdf" type="application/pdf"/>
              </item>
              <item>
                <title>Real episode</title>
                <enclosure url="https://cdn.example.com/real.mp3" type="audio/mpeg"/>
              </item>
            </channel></rss>
            """.trimIndent()
        )

        assertEquals(1, feed.episodes.size)
        assertEquals("Real episode", feed.episodes.single().title)
    }

    @Test
    fun `accepts an enclosure whose mime type is missing or generic`() {
        val feed = parse(
            """
            <rss version="2.0"><channel>
              <title>Sloppy</title>
              <item>
                <title>Octet stream</title>
                <enclosure url="https://cdn.example.com/ep.mp3?token=abc" type="application/octet-stream"/>
              </item>
              <item>
                <title>No type at all</title>
                <enclosure url="https://cdn.example.com/ep2.m4a"/>
              </item>
            </channel></rss>
            """.trimIndent()
        )

        assertEquals(2, feed.episodes.size)
    }

    @Test
    fun `uses the audio url as a guid when the feed omits one`() {
        val feed = parse(
            """
            <rss version="2.0"><channel>
              <title>No guids</title>
              <item>
                <title>Anonymous</title>
                <enclosure url="https://cdn.example.com/x.mp3" type="audio/mpeg"/>
              </item>
            </channel></rss>
            """.trimIndent()
        )

        assertEquals("https://cdn.example.com/x.mp3", feed.episodes.single().guid)
    }

    @Test
    fun `strips markup from titles and show notes`() {
        val feed = parse(
            """
            <rss version="2.0"><channel>
              <title>Marked Up</title>
              <item>
                <title>Plain &amp; simple</title>
                <description><![CDATA[<p>Line one.</p><p>Line <b>two</b>.</p>]]></description>
                <enclosure url="https://cdn.example.com/x.mp3" type="audio/mpeg"/>
              </item>
            </channel></rss>
            """.trimIndent()
        )

        val episode = feed.episodes.single()
        assertEquals("Plain & simple", episode.title)
        assertEquals("Line one.\n\nLine two.", episode.description)
    }

    @Test
    fun `reads an atom feed with enclosure links`() {
        val feed = parse(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Atom Cast</title>
              <link rel="alternate" href="https://atom.example.com"/>
              <entry>
                <title>Atom episode</title>
                <id>urn:uuid:1</id>
                <published>2025-08-12T09:00:00Z</published>
                <link rel="enclosure" type="audio/mpeg" href="https://cdn.example.com/atom.mp3"/>
              </entry>
            </feed>
            """.trimIndent()
        )

        assertEquals("Atom Cast", feed.title)
        assertEquals("https://atom.example.com", feed.websiteUrl)
        assertEquals(1, feed.episodes.size)
        assertEquals("https://cdn.example.com/atom.mp3", feed.episodes.single().audioUrl)
        assertTrue(feed.episodes.single().publishedAt > 0)
    }

    @Test
    fun `survives an item that contains nested markup`() {
        val feed = parse(
            """
            <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/">
              <channel>
                <title>Nested</title>
                <item>
                  <title>One</title>
                  <content:encoded>Text with <a href="https://example.com">a link</a> inside.</content:encoded>
                  <enclosure url="https://cdn.example.com/one.mp3" type="audio/mpeg"/>
                </item>
                <item>
                  <title>Two</title>
                  <enclosure url="https://cdn.example.com/two.mp3" type="audio/mpeg"/>
                </item>
              </channel>
            </rss>
            """.trimIndent()
        )

        // The nested <a> must not swallow the second item.
        assertEquals(2, feed.episodes.size)
        assertEquals(listOf("One", "Two"), feed.episodes.map { it.title })
    }

    @Test(expected = FeedParseException::class)
    fun `rejects a document that is not a feed`() {
        parse("<html><body><h1>Not a feed</h1></body></html>")
    }

    @Test
    fun `prefers episode artwork over the channel image`() {
        val feed = parse(
            """
            <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
              <channel>
                <title>Art</title>
                <itunes:image href="https://example.com/show.jpg"/>
                <item>
                  <title>Custom art</title>
                  <itunes:image href="https://example.com/episode.jpg"/>
                  <enclosure url="https://cdn.example.com/a.mp3" type="audio/mpeg"/>
                </item>
                <item>
                  <title>No art</title>
                  <enclosure url="https://cdn.example.com/b.mp3" type="audio/mpeg"/>
                </item>
              </channel>
            </rss>
            """.trimIndent()
        )

        assertEquals("https://example.com/episode.jpg", feed.episodes[0].imageUrl)
        assertNull(feed.episodes[1].imageUrl)
        assertEquals("https://example.com/show.jpg", feed.imageUrl)
    }
}
