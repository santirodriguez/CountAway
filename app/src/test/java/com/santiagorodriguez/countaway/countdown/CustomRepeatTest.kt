package com.santiagorodriguez.countaway.countdown

import com.santiagorodriguez.countaway.data.CountdownStorageSchema
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import com.santiagorodriguez.countaway.model.ReminderOption
import com.santiagorodriguez.countaway.model.RepeatRule
import com.santiagorodriguez.countaway.model.RepeatUnit
import com.santiagorodriguez.countaway.notification.ArrivalNotificationPolicy
import com.santiagorodriguez.countaway.widget.UpcomingSelection
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class CustomRepeatTest {
    private val anchor = LocalDate.of(2024, 1, 31)
    private val four = RepeatRule.every(4, RepeatUnit.WEEKS)
    private val event = CountdownEvent("cycle", "Cycle", anchor, EventType.EVENT,
        reminder = ReminderOption.ONE_DAY, createdAt = Instant.EPOCH, repeatRule = four)

    @Test fun everyLegalIntervalRoundTripsAndSeeksFromTheAnchor() {
        for (unit in RepeatUnit.entries) for (n in 1..unit.limit) {
            val rule = RepeatRule.every(n, unit)
            assertEquals(rule, CountdownStorageSchema.repeatRuleFor(12, rule.storageKey))
            if (rule.isCustom) for (schema in 5..11) {
                assertNull(CountdownStorageSchema.repeatRuleFor(schema, rule.storageKey))
            }
            fun date(i: Long) = when (unit) {
                RepeatUnit.DAYS -> anchor.plusDays(n * i)
                RepeatUnit.WEEKS -> anchor.plusWeeks(n * i)
                RepeatUnit.MONTHS -> anchor.plusMonths(n * i)
                RepeatUnit.YEARS -> anchor.plusYears(n * i)
            }
            fun next(day: LocalDate) = CountdownOccurrenceResolver.nextOccurrenceOnOrAfter(anchor, rule, day)
            assertEquals(anchor, next(anchor.minusDays(1)))
            for (i in 0L..5L) {
                assertEquals(date(i), next(date(i)))
                assertEquals(date(i + 1), next(date(i).plusDays(1)))
            }
        }
    }

    @Test fun canonicalKeysAndBounds() {
        assertSame(RepeatRule.WEEKLY, RepeatRule.every(7, RepeatUnit.DAYS))
        assertSame(RepeatRule.MONTHLY, RepeatRule.every(1, RepeatUnit.MONTHS))
        assertSame(RepeatRule.YEARLY, RepeatRule.every(12, RepeatUnit.MONTHS))
        assertEquals(four, RepeatRule.every(28, RepeatUnit.DAYS))
        for (unit in RepeatUnit.entries) for (n in listOf(-1, 0, unit.limit + 1)) {
            assertTrue(runCatching { RepeatRule.every(n, unit) }.isFailure)
        }
        for (bad in listOf("days:0", "days:366", "weeks:-2", "weeks:04", "weeks:53",
            "months:13", "years:11", "weeks:1", "days:7", "days:2.5", "days:999999999999", "bad:5")) {
            assertNull(bad, RepeatRule.fromStorageKey(bad))
        }
    }

    @Test fun monthEndAndLeapDayRecoverAfterClipping() {
        val month = RepeatRule.every(3, RepeatUnit.MONTHS)
        assertEquals(LocalDate.of(2024, 7, 31), CountdownOccurrenceResolver.displayDate(
            anchor, month, LocalDate.of(2024, 5, 1)))
        val leap = LocalDate.of(2024, 2, 29)
        val two = RepeatRule.every(2, RepeatUnit.YEARS)
        assertEquals(leap.plusYears(2), CountdownOccurrenceResolver.displayDate(leap, two, leap.plusDays(1)))
        assertEquals(leap.plusYears(4), CountdownOccurrenceResolver.displayDate(leap, two, leap.plusYears(2).plusDays(1)))
    }

    @Test fun calendarReminderArchiveAndDeliveryUseTheSameInterval() {
        val days = CalendarOccurrences.grid(YearMonth.of(2024, 2), Locale.US)
        val result = CalendarOccurrences.resolve(listOf(event), days, ZoneId.of("UTC"))
        assertEquals(setOf(anchor, anchor.plusDays(28)), result.keys)
        assertEquals(anchor.plusDays(27), ArrivalNotificationPolicy.scheduledDate(event, anchor))
        assertEquals(anchor.plusDays(55), ArrivalNotificationPolicy.nextPendingDate(
            listOf(event), anchor) { _, date -> date == anchor.plusDays(27) })
        assertNull(ArrivalNotificationPolicy.scheduledDate(event.copy(archived = true), anchor))
        assertTrue(ArrivalNotificationPolicy.shouldResetDeliveryState(event, event.copy(repeatRule = RepeatRule.WEEKLY)))
    }

    @Test fun timedWidgetAndCountdownKeepLocalTimeAcrossDaylightSaving() {
        val zone = ZoneId.of("America/New_York")
        val start = LocalDate.of(2026, 3, 1)
        val item = event.copy(date = start, eventTime = LocalTime.NOON, eventZone = zone)
        val now = start.atTime(13, 0).atZone(zone)
        val next = start.plusDays(28).atTime(12, 0).atZone(zone)
        assertEquals(next, TimedEventResolver.resolve(item, now)?.target)
        assertEquals(next, UpcomingSelection.next(item, now)?.target)
        assertNull(UpcomingSelection.next(item.copy(archived = true), now))
    }
}
