package com.github.woodsmarshes.chat.core.ui.utils

import com.github.woodsmarshes.chat.core.ui.resources.getLocaleStrings
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

fun formatMessageTime(
    instant: Instant,
    strings: com.github.woodsmarshes.chat.lyricist.Strings = getLocaleStrings(),
): String {
    val timeZone = TimeZone.currentSystemDefault()
    val msgLocal = instant.toLocalDateTime(timeZone)
    val nowLocal = Clock.System.now().toLocalDateTime(timeZone)

    val msgDate = msgLocal.date
    val nowDate = nowLocal.date
    val daysDiff = msgDate.daysUntil(nowDate) // Days between the message date and today (positive = past).

    val hour =
        msgLocal.time.hour
            .toString()
            .padStart(2, '0')
    val minute =
        msgLocal.time.minute
            .toString()
            .padStart(2, '0')
    val timeStr = "$hour:$minute"

    return when (daysDiff) {
        0 -> {
            timeStr
        }

        1 -> {
            strings.yesterdayFormat(timeStr)
        }

        in 2..6 -> {
            val dayLabel =
                when (msgDate.dayOfWeek) {
                    DayOfWeek.MONDAY -> strings.monday
                    DayOfWeek.TUESDAY -> strings.tuesday
                    DayOfWeek.WEDNESDAY -> strings.wednesday
                    DayOfWeek.THURSDAY -> strings.thursday
                    DayOfWeek.FRIDAY -> strings.friday
                    DayOfWeek.SATURDAY -> strings.saturday
                    DayOfWeek.SUNDAY -> strings.sunday
                }
            "$dayLabel $timeStr"
        }

        else -> {
            // Month and day are separate strings: Lyricist substitutes only one %s per string.
            val month = msgDate.month.number.toString()
            val day = msgDate.day.toString()
            "${strings.monthFmt(month)}${strings.dayFmt(day)} $timeStr"
        }
    }
}
