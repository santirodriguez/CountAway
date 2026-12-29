package com.santiagorodriguez.countaway.countdown

import com.santiagorodriguez.countaway.model.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class TimedProgressTest {
    private fun event(at: ZonedDateTime) = CountdownEvent(
        id = "clock", title = "Reading", date = at.toLocalDate(), type = EventType.CUSTOM,
        createdAt = Instant.EPOCH, countMode = CountMode.COUNT_UP, eventTime = at.toLocalTime(),
        eventZone = at.zone, progress = CountUpProgress(1, true),
    )

    @Test fun midnightUsesElapsedMinutesNotCalendarDays() {
        val start = ZonedDateTime.parse("2026-12-01T23:00Z")
        val original = event(start)
        val now = start.plusHours(9).plusSeconds(50).withZoneSameInstant(ZoneId.of("Asia/Tokyo"))
        val reset = requireNotNull(TimedProgress.reset(original, now))
        assertEquals(LocalTime.of(8, 0), reset.eventTime)
        assertEquals(540L, reset.progress.history.single().minutes)
        assertNull(TimedProgress.reset(reset, now))
        assertNull(TimedProgress.reset(reset, start))
        val again = requireNotNull(TimedProgress.reset(reset, now.plusMinutes(7)))
        assertEquals(listOf(7L, 540L), again.progress.history.map { it.minutes })
        val paused = again.copy(progress = again.progress.copy(recording = false))
        assertEquals(paused.progress, TimedProgress.reset(paused, now.plusHours(1))?.progress)
    }

    @Test fun daylightSavingGapsAndRepeatedHoursNeverInventTime() {
        val zone = ZoneId.of("America/New_York")
        val spring = ZonedDateTime.of(2026, 3, 8, 1, 30, 0, 0, zone)
        val reset = requireNotNull(TimedProgress.reset(event(spring), spring.plusHours(1)))
        assertEquals(60L, reset.progress.history.single().minutes)
        assertEquals(LocalTime.of(3, 30), reset.eventTime)
        val fall = ZonedDateTime.of(2026, 11, 1, 0, 30, 0, 0, zone)
        assertNull(TimedProgress.reset(event(fall), fall.plusHours(2)))
        assertEquals(180L, TimedProgress.reset(event(fall), fall.plusHours(3))?.progress?.history?.single()?.minutes)
    }

    @Test fun resetIsBoundedAndGoalRemovalNeedsConsent() {
        val start = ZonedDateTime.parse("2100-12-30T08:00Z")
        var source = event(start)
        repeat(15) { source = requireNotNull(TimedProgress.reset(source, start.plusMinutes(it + 1L))) }
        assertEquals(12, source.progress.history.size)
        assertNull(TimedProgress.reset(source, start.plusDays(1)))
        val result = requireNotNull(TimedProgress.reset(source, start.plusDays(1), true))
        assertNull(result.progress.goalDays)
        assertEquals(12, result.progress.history.size)
        assertFalse(TimedProgress.canReset(source.copy(countMode = CountMode.COUNT_DOWN)))
    }
}
