package com.ttaweb.podcatch

import com.ttaweb.podcatch.util.parseFeedDate
import com.ttaweb.podcatch.util.parseHhMmSsToMillis
import com.ttaweb.podcatch.util.stripHtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextTest {

    @Test
    fun `strips tags and decodes entities`() {
        assertEquals(
            "Bold and italic",
            "<p><b>Bold</b> and <i>italic</i></p>".stripHtml(),
        )
        assertEquals("Tom & Jerry's \"show\"", "Tom &amp; Jerry&apos;s &quot;show&quot;".stripHtml())
        assertEquals("café — open", "caf&#233; &mdash; open".stripHtml())
        assertEquals("A…B", "A&#x2026;B".stripHtml())
    }

    @Test
    fun `turns block level markup into line breaks`() {
        assertEquals("One\n\nTwo", "<p>One</p><p>Two</p>".stripHtml())
        assertEquals("One\nTwo", "One<br/>Two".stripHtml())
        assertEquals("• First\n• Second", "<ul><li>First</li><li>Second</li></ul>".stripHtml())
    }

    @Test
    fun `leaves plain text alone`() {
        assertEquals("Just words", "Just words".stripHtml())
        assertEquals("", "".stripHtml())
    }

    @Test
    fun `parses rfc 822 publication dates`() {
        val parsed = "Tue, 12 Aug 2025 09:00:00 GMT".parseFeedDate()
        assertEquals(1_754_989_200_000L, parsed)
    }

    @Test
    fun `parses the other date shapes feeds use`() {
        assertTrue("Tue, 12 Aug 2025 09:00:00 +0000".parseFeedDate() > 0)
        assertTrue("12 Aug 2025 09:00:00 GMT".parseFeedDate() > 0)
        assertTrue("2025-08-12T09:00:00Z".parseFeedDate() > 0)
        assertTrue("2025-08-12T09:00:00.000Z".parseFeedDate() > 0)
        assertTrue("2025-08-12".parseFeedDate() > 0)
    }

    @Test
    fun `returns zero for dates it cannot read`() {
        assertEquals(0L, "".parseFeedDate())
        assertEquals(0L, "sometime last tuesday".parseFeedDate())
    }

    @Test
    fun `parses itunes durations in every documented form`() {
        assertEquals(3_723_000L, "1:02:03".parseHhMmSsToMillis())
        assertEquals(123_000L, "02:03".parseHhMmSsToMillis())
        assertEquals(2_400_000L, "2400".parseHhMmSsToMillis())
        assertEquals(2_400_000L, "2400.5".parseHhMmSsToMillis())
    }

    @Test
    fun `returns zero for unusable durations`() {
        assertEquals(0L, "".parseHhMmSsToMillis())
        assertEquals(0L, "0".parseHhMmSsToMillis())
        assertEquals(0L, "not a duration".parseHhMmSsToMillis())
        assertEquals(0L, "1:2:3:4".parseHhMmSsToMillis())
    }
}
