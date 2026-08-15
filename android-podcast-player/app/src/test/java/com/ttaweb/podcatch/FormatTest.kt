package com.ttaweb.podcatch

import com.ttaweb.podcatch.util.formatBytes
import com.ttaweb.podcatch.util.formatClock
import com.ttaweb.podcatch.util.formatDurationCompact
import com.ttaweb.podcatch.util.formatRelativeDate
import com.ttaweb.podcatch.util.formatRemaining
import com.ttaweb.podcatch.util.formatSpeed
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class FormatTest {

    @Test
    fun `formats a running clock`() {
        assertEquals("0:00", formatClock(0))
        assertEquals("0:07", formatClock(7_000))
        assertEquals("2:03", formatClock(123_000))
        assertEquals("1:02:03", formatClock(3_723_000))
    }

    @Test
    fun `formats durations for list metadata`() {
        assertEquals("", formatDurationCompact(0))
        assertEquals("<1 min", formatDurationCompact(20_000))
        assertEquals("41 min", formatDurationCompact(2_460_000))
        assertEquals("1h 2m", formatDurationCompact(3_723_000))
        assertEquals("2h", formatDurationCompact(7_200_000))
    }

    @Test
    fun `describes what is left to listen to`() {
        assertEquals("30 min left", formatRemaining(3_600_000, 1_800_000))
        assertEquals("", formatRemaining(3_600_000, 3_600_000))
        assertEquals("", formatRemaining(0, 0))
    }

    @Test
    fun `formats relative dates against a fixed today`() {
        val today = LocalDate.of(2025, 8, 20)
        fun at(year: Int, month: Int, day: Int) =
            LocalDate.of(year, month, day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        assertEquals("Today", formatRelativeDate(at(2025, 8, 20), today))
        assertEquals("Yesterday", formatRelativeDate(at(2025, 8, 19), today))
        assertEquals("3d ago", formatRelativeDate(at(2025, 8, 17), today))
        assertEquals("", formatRelativeDate(0, today))
    }

    @Test
    fun `formats file sizes`() {
        assertEquals("", formatBytes(0))
        assertEquals("512 B", formatBytes(512))
        assertEquals("1.0 KB", formatBytes(1024))
        assertEquals("45.8 MB", formatBytes(48_000_000))
    }

    @Test
    fun `formats playback speed without a trailing zero`() {
        assertEquals("1.0x", formatSpeed(1.0f))
        assertEquals("1.5x", formatSpeed(1.5f))
        assertEquals("1.25x", formatSpeed(1.25f))
        assertEquals("2.0x", formatSpeed(2.0f))
    }
}
