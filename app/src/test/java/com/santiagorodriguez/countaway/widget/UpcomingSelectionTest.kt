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

    @Test fun compactRowsStayStableAsTheHostGrows() {
        val normal = UpcomingLayout.plan(220, 156, 1f)
        assertEquals(3, normal.capacity)
        assertEquals(26, normal.headerDp)
        assertEquals(36, normal.rowDp)
        assertEquals(normal.rowDp, UpcomingLayout.plan(220, 380, 1f).rowDp)
        assertEquals(1, UpcomingLayout.plan(124, 48, 1f).capacity)
        val extras = UpcomingOptions(UpcomingDesign.AGENDA, header = true, date = true, comfortable = true)
        val small = UpcomingLayout.plan(124, 48, 1f, extras)
        assertEquals(1, small.capacity)
        assertFalse(small.date)
        assertEquals(0, small.headerDp)
        val large = UpcomingLayout.plan(260, 220, 1f, extras)
        assertEquals(3, large.capacity)
        assertTrue(large.date)
        assertEquals(26, large.headerDp)
    }

    @Test fun growingTheWidgetNeverDropsAnEvent() {
        for (width in listOf(124, 220, 400)) for (scale in listOf(1f, 1.3f, 2f)) {
            for (flags in 0..7) {
                val options = UpcomingOptions(header = flags and 1 != 0, date = flags and 2 != 0,
                    comfortable = flags and 4 != 0)
                var previous = 0
                for (height in 44..600) {
                    val layout = UpcomingLayout.plan(width, height, scale, options)
                    assertTrue(layout.capacity >= previous)
                    assertTrue(layout.headerDp + layout.rowDp * layout.capacity <= height - 12)
                    previous = layout.capacity
                }
            }
        }
    }

    @Test fun wrappingSpendsOnlySpaceLeftAfterVisibleRowsAndDetails() {
        for (scale in listOf(1f, 1.3f, 2f)) for (width in listOf(124, 170, 179, 180, 220, 280, 400)) {
            for (flags in 0..7) {
                val options = UpcomingOptions(header = flags and 1 != 0, date = flags and 2 != 0,
                    comfortable = flags and 4 != 0)
                for (height in listOf(48, 110, 156, 210, 480)) {
                    val plan = UpcomingLayout.plan(width, height, scale, options)
                    if (width < 180 * scale) assertFalse(plan.date)
                    for (count in listOf(0, 1, 2, 3, 8, 12)) {
                        val visible = minOf(count, plan.capacity)
                        for (detail in listOf(true, false)) {
                            val lines = plan.titleLines(height, visible, scale, detail)
                            if (lines == 2) {
                                val budget = kotlin.math.ceil((if (detail) 68 else 48) * scale).toInt()
                                assertTrue(visible > 0 && 12 + plan.headerDp + visible * budget <= height)
                            } else assertEquals(1, lines)
                        }
                    }
                }
            }
        }
        val narrow = UpcomingLayout.plan(220, 156, 1f)
        assertEquals(1, narrow.titleLines(156, 3, 1f, false))
        assertEquals(2, narrow.titleLines(156, 2, 1f, false))
        assertEquals(1, narrow.titleLines(156, 2, 1f, true))
        assertTrue(UpcomingLayout.plan(180, 210, 1f, UpcomingOptions(date = true)).date)
    }

    @Test fun oldWidgetsKeepTheirSettingsAndDefaultToCapsules() {
        val original = UpcomingStyle("work", WidgetAppearance.DARK, WidgetBackground.MONOGRAM)
        val legacy = original.encode().split('|').take(4).joinToString("|")
        assertEquals(original, UpcomingStyle.decode(legacy))
        assertEquals(UpcomingDesign.CAPSULES, UpcomingStyle.decode(legacy)?.layout?.design)
        for (design in UpcomingDesign.entries) {
            val changed = original.copy(layout = UpcomingOptions(design, true, true, true))
            assertEquals(changed, UpcomingStyle.decode(changed.encode()))
        }
        assertNull(UpcomingStyle.decode("$legacy|UNKNOWN|true|false|false"))
    }

    @Test fun geometryAndSettingsStayIndependent() {
        assertEquals(2, UpcomingLayout.plan(170, 110, 1f).capacity)
        assertEquals(5, UpcomingLayout.plan(280, 210, 1f).capacity)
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
