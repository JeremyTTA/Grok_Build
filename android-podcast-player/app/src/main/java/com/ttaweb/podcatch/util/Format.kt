package com.ttaweb.podcatch.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
private val DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

/** `1:02:03` for anything over an hour, `2:03` below it. */
fun formatClock(millis: Long): String {
    if (millis <= 0) return "0:00"
    val totalSeconds = millis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
    }
}

/** `1h 5m` / `45 min` — for list metadata, where a running clock is overkill. */
fun formatDurationCompact(millis: Long): String {
    if (millis <= 0) return ""
    val totalMinutes = (millis / 60_000.0).roundToInt()
    if (totalMinutes < 1) return "<1 min"
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
        hours > 0 -> "${hours}h"
        else -> "$totalMinutes min"
    }
}

/** How much is left to listen, given a saved position. */
fun formatRemaining(durationMs: Long, positionMs: Long): String {
    val remaining = durationMs - positionMs
    if (durationMs <= 0 || remaining <= 0) return ""
    return "${formatDurationCompact(remaining)} left"
}

fun formatRelativeDate(epochMillis: Long, today: LocalDate = LocalDate.now()): String {
    if (epochMillis <= 0) return ""
    val date = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    val days = today.toEpochDay() - date.toEpochDay()
    return when {
        days == 0L -> "Today"
        days == 1L -> "Yesterday"
        days in 2..6 -> "${days}d ago"
        date.year == today.year -> date.format(DAY_MONTH)
        else -> date.format(DAY_MONTH_YEAR)
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return ""
    val units = listOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unitIndex = 0
    while (value >= 1024 && unitIndex < units.lastIndex) {
        value /= 1024
        unitIndex++
    }
    return if (unitIndex == 0 || value >= 100) {
        "${value.roundToInt()} ${units[unitIndex]}"
    } else {
        String.format(Locale.getDefault(), "%.1f %s", value, units[unitIndex])
    }
}

/** `1.0x` / `1.25x`, trimming the pointless trailing zero. */
fun formatSpeed(speed: Float): String {
    val rounded = (speed * 100).roundToInt() / 100f
    return if (abs(rounded - rounded.toInt()) < 0.005f) {
        "${rounded.toInt()}.0x"
    } else {
        String.format(Locale.getDefault(), "%.2fx", rounded).replace("0x", "x")
    }
}
