package com.santiagorodriguez.countaway.widget

import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import com.santiagorodriguez.countaway.model.RepeatRule
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class UpcomingSelectionTest {
    private val now = ZonedDateTime.parse("2026-12-14T12:30:00-03:00[America/Argentina/Buenos_Aires]")
    private val day = CountdownEvent("a", "Trip", now.toLocalDate(), EventType.TRIP, createdAt = Instant.EPOCH)
    private val tokyo = day.copy(id = "b", date = day.date.plusDays(1), eventTime = LocalTime.of(0, 30),
        eventZone = ZoneId.of("Asia/Tokyo"), tagIds = setOf("work"))

    @Test fun rolloverAtEqualityUsesTheEventZone() {
        assertNull(UpcomingSelection.next(tokyo, now))
        assertEquals(now, UpcomingSelection.next(tokyo, now.minusSeconds(1))?.target)
        val repeating = tokyo.copy(repeatRule = RepeatRule.WEEKLY)
        assertEquals(now.plusWeeks(1), UpcomingSelection.next(repeating, now)?.target)
        assertEquals(day.date.plusWeeks(1), WidgetEventResolver.resolveNext(listOf(repeating), now)?.date)
        assertEquals(now, UpcomingSelection.boundary(listOf(tokyo), now.minusMinutes(1)))
        assertEquals(day.date.plusDays(1).atStartOfDay(now.zone), UpcomingSelection.boundary(listOf(tokyo), now))
    }

    @Test fun activeDaysStayEligibleAndFiltersNeverBroaden() {
        val events = listOf(tokyo, day.copy(id = "c"), day, day.copy(id = "d", archived = true),
            day.copy(id = "e", countMode = CountMode.COUNT_UP))
        val before = now.minusSeconds(1)
        val rows = UpcomingSelection.ordered(events, before)
        assertEquals(listOf("a", "c", "b"), rows.map { it.event.id })
        assertEquals(rows.first().event.id, WidgetEventResolver.resolveNext(events, before)?.id)
        assertEquals(listOf("a", "c"), UpcomingSelection.ordered(events, now, UpcomingSelection.UNTAGGED).map { it.event.id })
        assertEquals(tokyo, UpcomingSelection.ordered(events, before, "work").single().event)
        assertTrue(UpcomingSelection.ordered(events, before, "deleted").isEmpty())
        assertTrue(UpcomingSelection.ordered(events, now.plusDays(1)).isEmpty())
    }

    @Test fun geometryAndSettingsStayIndependent() {
        assertEquals(2, UpcomingLayout.plan(170, 110, 1f).capacity)
        assertEquals(4, UpcomingLayout.plan(280, 210, 1f).capacity)
        assertEquals(8, UpcomingLayout.plan(480, 800, 1f).capacity)
        assertFalse(UpcomingLayout.plan(170, 110, 1f).icons)
        assertEquals(0, UpcomingLayout.plan(120, 110, 1f).capacity)
        assertTrue(UpcomingLayout.plan(280, 210, 2f).capacity < 4)
        val style = UpcomingStyle("work", WidgetAppearance.DARK, WidgetBackground.MONOGRAM,
            WidgetCustomization(solidRgb = 0, countRgb = 0x123456, showIcon = false))
        assertEquals(style, UpcomingStyle.decode(style.encode()))
        assertEquals(UpcomingStyle(), UpcomingStyle.decode(UpcomingStyle().encode()))
        assertNull(UpcomingStyle.decode("broken"))
    }
}
