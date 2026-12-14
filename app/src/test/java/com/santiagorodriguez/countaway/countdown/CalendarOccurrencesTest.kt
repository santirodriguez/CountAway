package com.santiagorodriguez.countaway.countdown

import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import com.santiagorodriguez.countaway.model.RepeatRule
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class CalendarOccurrencesTest {
    private val utc = ZoneId.of("UTC")
    private fun day(date: String) = LocalDate.parse(date)
    private fun grid(month: String) = CalendarOccurrences.grid(YearMonth.parse(month), Locale.US)
    private fun item(date: String, rule: RepeatRule = RepeatRule.NONE) =
        CountdownEvent(date, "Test", day(date), EventType.EVENT, createdAt = Instant.EPOCH, repeatRule = rule)

    @Test fun localeAndDomainBoundaries() {
        assertEquals(42, grid("2026-08").size)
        assertEquals(day("1899-12-31"), grid("1900-01").first())
        assertEquals(day("1900-01-01"), CalendarOccurrences.grid(YearMonth.of(1900, 1), Locale.FRANCE).first())
        val rows = CalendarOccurrences.resolve(listOf(item("1900-01-01", RepeatRule.WEEKLY)), grid("2100-12"), utc)
        assertTrue(rows.isNotEmpty())
        assertTrue(rows.keys.all(CountdownDateDomain::contains))
    }

    @Test fun clippedDaysRecoverAndPastOccurrencesRemainVisible() {
        val monthly = item("2024-01-31", RepeatRule.MONTHLY)
        val leap = item("2024-02-29", RepeatRule.YEARLY)
        fun dates(month: String) = CalendarOccurrences.resolve(listOf(monthly, leap), grid(month), utc)
        assertEquals(2, dates("2025-02")[day("2025-02-28")]?.size)
        assertTrue(day("2025-03-31") in dates("2025-03"))
        assertTrue(day("2028-02-29") in dates("2028-02"))
        assertTrue(dates("2023-12").isEmpty())
    }

    @Test fun timedMonthCrossingAndStableAgendaOrder() {
        val tokyo = item("2026-12-01").copy(eventTime = LocalTime.of(0, 30), eventZone = ZoneId.of("Asia/Tokyo"))
        val start = item("2026-11-30").copy(countMode = CountMode.COUNT_UP)
        val rows = CalendarOccurrences.resolve(listOf(tokyo, start.copy(id = "b"), start.copy(id = "a"),
            start.copy(id = "hidden", archived = true)), grid("2026-11"), ZoneId.of("America/Argentina/Buenos_Aires"))
        val events = rows.getValue(day("2026-11-30"))
        assertEquals(listOf("a", "b", tokyo.id), events.map { it.event.id })
        assertEquals(LocalTime.of(12, 30), events.last().local?.toLocalTime())
        assertEquals(1, rows.size)
    }

    @Test fun weeklyCivilTimeSurvivesGapsAndOverlaps() {
        val weekly = item("2026-03-01", RepeatRule.WEEKLY).copy(eventTime = LocalTime.of(2, 30),
            eventZone = ZoneId.of("America/New_York"))
        val march = CalendarOccurrences.resolve(listOf(weekly), grid("2026-03"), utc)
        assertEquals(5, march.size)
        assertEquals(3, march.getValue(day("2026-03-08")).single().original?.hour)
        assertEquals(2, march.getValue(day("2026-03-15")).single().original?.hour)
        val fall = CalendarOccurrences.resolve(listOf(weekly.copy(eventTime = LocalTime.of(1, 30))), grid("2026-11"), utc)
        assertEquals(5, fall.getValue(day("2026-11-01")).single().local?.hour)
    }
}
