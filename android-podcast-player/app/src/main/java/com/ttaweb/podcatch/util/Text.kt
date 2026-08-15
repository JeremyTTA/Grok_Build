package com.ttaweb.podcatch.util

import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private val TAG_REGEX = Regex("<[^>]*>")
private val WHITESPACE_REGEX = Regex("[ \\t\\x0B\\f]{2,}")
private val BLANK_LINES_REGEX = Regex("\n{3,}")

private val ENTITIES = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'",
    "nbsp" to " ", "hellip" to "…", "mdash" to "—", "ndash" to "–",
    "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
    "bull" to "•", "middot" to "·", "trade" to "™", "copy" to "©", "reg" to "®",
    "deg" to "°", "eacute" to "é", "egrave" to "è", "uuml" to "ü", "ouml" to "ö",
)

private val ENTITY_REGEX = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);")

/**
 * Turns feed HTML into readable plain text. Show notes are HTML far more often than
 * not, and rendering raw markup in a list item looks broken.
 */
fun String.stripHtml(): String {
    if (isEmpty()) return ""

    val withBreaks = replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</p\\s*>"), "\n\n")
        .replace(Regex("(?i)</li\\s*>"), "\n")
        .replace(Regex("(?i)<li[^>]*>"), "• ")

    return withBreaks
        .replace(TAG_REGEX, "")
        .decodeHtmlEntities()
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace(WHITESPACE_REGEX, " ")
        .replace(BLANK_LINES_REGEX, "\n\n")
        .trim()
}

private fun String.decodeHtmlEntities(): String = ENTITY_REGEX.replace(this) { match ->
    val body = match.groupValues[1]
    when {
        body.startsWith("#x", ignoreCase = true) ->
            body.drop(2).toIntOrNull(16)?.toChar()?.toString() ?: match.value

        body.startsWith("#") ->
            body.drop(1).toIntOrNull()?.toChar()?.toString() ?: match.value

        else -> ENTITIES[body.lowercase()] ?: match.value
    }
}

/** Collapses show notes to a single line, for use in list subtitles. */
fun String.toSingleLine(): String = replace(Regex("\\s+"), " ").trim()

private val DATE_PATTERNS = listOf(
    "EEE, dd MMM yyyy HH:mm:ss zzz",
    "EEE, dd MMM yyyy HH:mm:ss Z",
    "EEE, dd MMM yyyy HH:mm:ss",
    "EEE, dd MMM yyyy HH:mm zzz",
    "EEE, dd MMM yyyy HH:mm Z",
    "dd MMM yyyy HH:mm:ss zzz",
    "dd MMM yyyy HH:mm:ss Z",
    "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
    "yyyy-MM-dd'T'HH:mm:ssXXX",
    "yyyy-MM-dd'T'HH:mm:ss",
    "yyyy-MM-dd HH:mm:ss",
    "yyyy-MM-dd",
)

private val dateFormats: List<SimpleDateFormat> by lazy {
    DATE_PATTERNS.map { pattern ->
        SimpleDateFormat(pattern, Locale.US).apply {
            isLenient = true
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }
}

/**
 * Parses the date formats podcast feeds actually use: RFC 822 for RSS, ISO 8601 for
 * Atom, and a long tail of near-misses. Returns 0 when nothing matches.
 */
fun String.parseFeedDate(): Long {
    val value = trim()
    if (value.isEmpty()) return 0L

    synchronized(dateFormats) {
        for (format in dateFormats) {
            try {
                return format.parse(value)?.time ?: continue
            } catch (_: ParseException) {
                // Try the next pattern.
            }
        }
    }
    return 0L
}

/**
 * Parses an `<itunes:duration>`, which may be `HH:MM:SS`, `MM:SS`, or plain seconds.
 * Returns 0 when the value is missing or nonsense.
 */
fun String.parseHhMmSsToMillis(): Long {
    val value = trim()
    if (value.isEmpty()) return 0L

    if (!value.contains(':')) {
        val seconds = value.substringBefore('.').toLongOrNull() ?: return 0L
        return if (seconds > 0) seconds * 1000 else 0L
    }

    val parts = value.split(':')
    if (parts.size > 3) return 0L

    var totalSeconds = 0L
    for (part in parts) {
        val unit = part.substringBefore('.').trim().toLongOrNull() ?: return 0L
        totalSeconds = totalSeconds * 60 + unit
    }
    return if (totalSeconds > 0) totalSeconds * 1000 else 0L
}
