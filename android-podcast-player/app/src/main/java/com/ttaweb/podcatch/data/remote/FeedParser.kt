package com.ttaweb.podcatch.data.remote

import android.util.Xml
import com.ttaweb.podcatch.util.parseFeedDate
import com.ttaweb.podcatch.util.parseHhMmSsToMillis
import com.ttaweb.podcatch.util.stripHtml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.InputStream

class FeedParseException(message: String, cause: Throwable? = null) : IOException(message, cause)

data class ParsedFeed(
    val title: String,
    val author: String,
    val description: String,
    val imageUrl: String?,
    val websiteUrl: String?,
    val category: String,
    val episodes: List<ParsedEpisode>,
)

data class ParsedEpisode(
    val guid: String,
    val title: String,
    val description: String,
    val audioUrl: String,
    val imageUrl: String?,
    val websiteUrl: String?,
    val publishedAt: Long,
    val durationMs: Long,
    val sizeBytes: Long,
)

/**
 * Parses RSS 2.0 (the podcast norm) and Atom feeds.
 *
 * Namespace awareness is deliberately off: feeds bind the iTunes namespace to a
 * dozen different prefixes and a few get the URI wrong entirely, so matching on the
 * literal tag name is what actually works in the wild.
 */
object FeedParser {

    private val AUDIO_HINTS = listOf("audio", "video/mp4", "video/x-m4v")

    /**
     * @param newParser injectable so the parser can be exercised by plain JVM unit
     *   tests; production uses Android's built-in pull parser.
     */
    @Throws(FeedParseException::class)
    fun parse(input: InputStream, newParser: () -> XmlPullParser = { Xml.newPullParser() }): ParsedFeed {
        return try {
            val parser = newParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                setInput(input, null)
            }
            parseDocument(parser)
        } catch (e: XmlPullParserException) {
            throw FeedParseException("This does not look like a podcast feed.", e)
        }
    }

    private fun parseDocument(parser: XmlPullParser): ParsedFeed {
        var title = ""
        var author = ""
        var description = ""
        var imageUrl: String? = null
        var websiteUrl: String? = null
        var category = ""
        val episodes = mutableListOf<ParsedEpisode>()

        // Channel-level artwork arrives either as an RSS <image><url>…</url></image>
        // wrapper or as an empty <itunes:image href="…"/>, so both shapes get handled.
        var inImageBlock = false

        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break

            when (event) {
                XmlPullParser.START_TAG -> {
                    when (val name = parser.name.lowercase()) {
                        "item", "entry" -> parseItem(parser, name)?.let(episodes::add)

                        "image" -> inImageBlock = true

                        "itunes:image" -> {
                            val href = parser.getAttributeValue(null, "href")?.trim()
                            if (imageUrl == null && !href.isNullOrEmpty()) imageUrl = href
                        }

                        "title" -> if (title.isEmpty()) title = readText(parser).stripHtml()

                        "itunes:author", "author", "managingeditor", "dc:creator" ->
                            if (author.isEmpty()) author = readText(parser).stripHtml()

                        "description", "itunes:summary", "subtitle", "summary" ->
                            if (description.isEmpty()) description = readText(parser).stripHtml()

                        "url" -> if (inImageBlock && imageUrl == null) {
                            imageUrl = readText(parser).trim()
                        }

                        "link" -> {
                            // Atom puts the URL in an attribute; RSS puts it in the body.
                            val href = parser.getAttributeValue(null, "href")
                            if (href != null) {
                                val rel = parser.getAttributeValue(null, "rel")
                                if (websiteUrl == null && (rel == null || rel == "alternate")) {
                                    websiteUrl = href.trim()
                                }
                            } else if (websiteUrl == null && !inImageBlock) {
                                websiteUrl = readText(parser).trim()
                            }
                        }

                        "itunes:category", "category" -> if (category.isEmpty()) {
                            val attr = parser.getAttributeValue(null, "text")?.trim()
                            category = if (!attr.isNullOrEmpty()) attr else readText(parser).trim()
                        }
                    }
                }

                XmlPullParser.END_TAG ->
                    if (parser.name.equals("image", ignoreCase = true)) inImageBlock = false
            }
        }

        if (title.isEmpty() && episodes.isEmpty()) {
            throw FeedParseException("No podcast found at that address.")
        }

        return ParsedFeed(
            title = title.ifEmpty { "Untitled podcast" },
            author = author,
            description = description,
            imageUrl = imageUrl,
            websiteUrl = websiteUrl,
            category = category,
            episodes = episodes,
        )
    }

    /** Reads one `<item>`/`<entry>`, returning null when it carries no playable audio. */
    private fun parseItem(parser: XmlPullParser, itemTag: String): ParsedEpisode? {
        var guid = ""
        var title = ""
        var description = ""
        var audioUrl = ""
        var imageUrl: String? = null
        var websiteUrl: String? = null
        var publishedAt = 0L
        var durationMs = 0L
        var sizeBytes = 0L

        var itemDepth = 1
        while (itemDepth > 0) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break

            if (event == XmlPullParser.END_TAG) {
                if (parser.name.equals(itemTag, ignoreCase = true)) itemDepth--
                continue
            }
            if (event != XmlPullParser.START_TAG) continue

            when (parser.name.lowercase()) {
                itemTag -> itemDepth++

                "guid", "id" -> if (guid.isEmpty()) guid = readText(parser).trim()

                "title" -> if (title.isEmpty()) title = readText(parser).stripHtml()

                "description", "itunes:summary", "content:encoded", "summary", "content" ->
                    if (description.length < 40) {
                        val text = readText(parser).stripHtml()
                        if (text.length > description.length) description = text
                    }

                "enclosure" -> {
                    val url = parser.getAttributeValue(null, "url")?.trim()
                    val type = parser.getAttributeValue(null, "type").orEmpty()
                    if (!url.isNullOrEmpty() && audioUrl.isEmpty() && looksPlayable(type, url)) {
                        audioUrl = url
                        sizeBytes = parser.getAttributeValue(null, "length")?.toLongOrNull() ?: 0L
                    }
                }

                // Atom, and feeds that use media RSS instead of an enclosure.
                "media:content" -> {
                    val url = parser.getAttributeValue(null, "url")?.trim()
                    val type = parser.getAttributeValue(null, "type").orEmpty()
                    if (!url.isNullOrEmpty() && audioUrl.isEmpty() && looksPlayable(type, url)) {
                        audioUrl = url
                    }
                }

                "link" -> {
                    val href = parser.getAttributeValue(null, "href")
                    val rel = parser.getAttributeValue(null, "rel")
                    val type = parser.getAttributeValue(null, "type").orEmpty()
                    when {
                        href != null && rel == "enclosure" && audioUrl.isEmpty() && looksPlayable(type, href) ->
                            audioUrl = href.trim()

                        href != null && websiteUrl == null && (rel == null || rel == "alternate") ->
                            websiteUrl = href.trim()

                        href == null && websiteUrl == null -> websiteUrl = readText(parser).trim()
                    }
                }

                "pubdate", "published", "updated", "dc:date" ->
                    if (publishedAt == 0L) publishedAt = readText(parser).trim().parseFeedDate()

                "itunes:duration" -> if (durationMs == 0L) durationMs = readText(parser).trim().parseHhMmSsToMillis()

                "itunes:image" -> if (imageUrl == null) {
                    imageUrl = parser.getAttributeValue(null, "href")?.trim()
                }
            }
        }

        if (audioUrl.isEmpty()) return null

        return ParsedEpisode(
            guid = guid.ifEmpty { audioUrl },
            title = title.ifEmpty { "Untitled episode" },
            description = description,
            audioUrl = audioUrl,
            imageUrl = imageUrl,
            websiteUrl = websiteUrl,
            publishedAt = publishedAt,
            durationMs = durationMs,
            sizeBytes = sizeBytes,
        )
    }

    private fun looksPlayable(mimeType: String, url: String): Boolean {
        val type = mimeType.lowercase()
        if (AUDIO_HINTS.any { type.startsWith(it) }) return true
        if (type.isNotEmpty() && !type.startsWith("application")) return false
        // Some feeds send application/octet-stream, or no type at all.
        val path = url.substringBefore('?').lowercase()
        return listOf(".mp3", ".m4a", ".aac", ".ogg", ".opus", ".wav", ".flac", ".mp4", ".m4v")
            .any { path.endsWith(it) }
    }

    /**
     * Consumes the element the parser is currently on and returns its text content,
     * leaving the parser on that element's END_TAG.
     *
     * Unlike [XmlPullParser.nextText] this survives elements containing child tags —
     * plenty of feeds ship unescaped HTML inside <description> — by skipping over the
     * children instead of throwing.
     */
    private fun readText(parser: XmlPullParser): String {
        val text = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (depth == 1) text.append(parser.text)
                XmlPullParser.END_DOCUMENT -> return text.toString()
            }
        }
        return text.toString()
    }
}
