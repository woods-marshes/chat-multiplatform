package com.github.woodsmarshes.chat.core.ui.utils

import com.github.woodsmarshes.chat.core.ui.resources.getLocaleStrings
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Formats relative time values such as "just now", "5 minutes ago", "2 hours ago",
 * "3 days ago", or "month/day".
 */
fun formatRelativeTime(
    instant: Instant?,
    strings: com.github.woodsmarshes.chat.lyricist.Strings = getLocaleStrings(),
): String {
    if (instant == null) return ""

    val now = Clock.System.now()
    val duration = now - instant
    // Tolerates minor clock skew between client and server (up to 60s ahead) as "just now"
    if (duration.inWholeSeconds < -60) return strings.future
    if (duration.inWholeSeconds < 60) return strings.justNow

    val totalMilliseconds = duration.inWholeMilliseconds
    val diffMinutes = totalMilliseconds / (60 * 1000)

    return when {
        diffMinutes < 1 -> {
            strings.justNow
        }

        diffMinutes < 60 -> {
            strings.minutesAgo(diffMinutes.toInt().toString())
        }

        diffMinutes < 60 * 24 -> {
            val hours = (diffMinutes / 60).toInt()
            strings.hoursAgo(hours.toString())
        }

        diffMinutes < 60 * 24 * 7 -> {
            val days = (diffMinutes / (60 * 24)).toInt()
            strings.daysAgo(days.toString())
        }

        else -> {
            // Older than 7 days: show month and day in the local time zone.
            val timeZone = TimeZone.currentSystemDefault()
            val localDate = instant.toLocalDateTime(timeZone).date
            val month = localDate.month.number.toString()
            val day = localDate.day.toString()
            strings.monthFmt(month) + strings.dayFmt(day)
        }
    }
}
