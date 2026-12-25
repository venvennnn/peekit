package com.momentiko.core.ui.components

import java.util.Locale

/**
 * Formats milliseconds into `mm:ss` or `h:mm:ss` with tabular digits.
 */
fun formatTimestamp(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

/**
 * Formats milliseconds into human-readable spoken text for TalkBack,
 * e.g. "2 minutes 18 seconds".
 */
fun formatTalkBackTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    val parts = buildList {
        if (hours > 0) add("$hours ${if (hours == 1L) "hour" else "hours"}")
        if (minutes > 0) add("$minutes ${if (minutes == 1L) "minute" else "minutes"}")
        if (seconds > 0 || isEmpty()) add("$seconds ${if (seconds == 1L) "second" else "seconds"}")
    }
    return parts.joinToString(" ")
}

fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
