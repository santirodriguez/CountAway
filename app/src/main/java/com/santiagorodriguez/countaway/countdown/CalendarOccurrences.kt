package com.santiagorodriguez.countaway.countdown

import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.RepeatRule
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.WeekFields
import java.util.Locale

internal data class CalendarEntry(
    val event: CountdownEvent,
    val original: ZonedDateTime?,
    val local: ZonedDateTime?,
)

internal object CalendarOccurrences {
    fun grid(month: YearMonth, locale: Locale): List<LocalDate> {
        val first = month.atDay(1)
        val offset = first.get(WeekFields.of(locale).dayOfWeek()) - 1
        val start = first.minusDays(offset.toLong())
        val cells = (offset + month.lengthOfMonth() + 6) / 7 * 7
        return List(cells) { start.plusDays(it.toLong()) }
    }

    fun resolve(events: List<CountdownEvent>, days: List<LocalDate>, zone: ZoneId): Map<LocalDate, List<CalendarEntry>> {
        val start = days.first().atStartOfDay(zone).toInstant()
        val end = days.last().plusDays(1).atStartOfDay(zone).toInstant()
        val rows = mutableMapOf<LocalDate, MutableList<CalendarEntry>>()
        for (event in events) {
            if (event.archived) continue
            val source = event.eventZone
            val time = event.eventTime
            val first = source?.let { start.atZone(it).toLocalDate() } ?: days.first()
            val last = source?.let { end.minusNanos(1).atZone(it).toLocalDate() } ?: days.last()
            val repeats = event.countMode == CountMode.COUNT_DOWN && event.repeatRule != RepeatRule.NONE
            var threshold = first
            while (threshold <= last) {
                // Always seek from the original anchor so clipped months recover the requested day.
                val date = if (repeats) CountdownOccurrenceResolver.nextOccurrenceOnOrAfter(event, threshold)
                    ?: break else event.date
                if (date < first || date > last || !CountdownDateDomain.contains(date)) break
                val original = if (source != null && time != null) date.atTime(time).atZone(source) else null
                val local = original?.withZoneSameInstant(zone)
                val day = local?.toLocalDate() ?: date
                if (day >= days.first() && day <= days.last() && CountdownDateDomain.contains(day)) {
                    rows.getOrPut(day) { mutableListOf() }.add(CalendarEntry(event, original, local))
                }
                if (!repeats) break
                threshold = date.plusDays(1)
            }
        }
        val order = compareBy<CalendarEntry>({ it.local?.toInstant() }, { it.event.createdAt }, { it.event.id })
        rows.values.forEach { it.sortWith(order) }
        return rows
    }
}
