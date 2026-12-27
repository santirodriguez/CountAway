package com.santiagorodriguez.countaway.countdown

import com.santiagorodriguez.countaway.model.*
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** Match the minute precision of the editor and the elapsed clock on Home. */
object TimedProgress {
    fun start(event: CountdownEvent): ZonedDateTime =
        event.date.atTime(requireNotNull(event.eventTime)).atZone(requireNotNull(event.eventZone))

    fun validGoal(date: LocalDate, time: LocalTime?, zone: ZoneId?, days: Int): Boolean {
        if (days !in 1..CountUpProgress.MAX_GOAL_DAYS || !CountdownDateDomain.contains(date)) return false
        val target = if (time == null) date.plusDays(days.toLong())
            else date.atTime(time).atZone(zone ?: return false).plusHours(days * 24L).toLocalDate()
        return CountdownDateDomain.contains(target)
    }

    fun canReset(event: CountdownEvent): Boolean =
        event.countMode == CountMode.COUNT_UP && event.eventTime != null && event.eventZone != null &&
            event.repeatRule == RepeatRule.NONE && event.reminder == ReminderOption.OFF

    fun anchor(event: CountdownEvent, now: ZonedDateTime): ZonedDateTime =
        now.withZoneSameInstant(requireNotNull(event.eventZone)).truncatedTo(ChronoUnit.MINUTES)

    fun requiresGoalRemoval(event: CountdownEvent, at: ZonedDateTime): Boolean =
        event.progress.goalDays?.let { !validGoal(at.toLocalDate(), at.toLocalTime(), at.zone, it) } == true

    fun reset(event: CountdownEvent, now: ZonedDateTime, allowGoalRemoval: Boolean = false): CountdownEvent? {
        if (!canReset(event)) return null
        val at = anchor(event, now)
        val start = start(event)
        // The persisted wall clock resolves overlaps to their first occurrence.
        if (!CountdownDateDomain.contains(at.toLocalDate()) || at != at.withEarlierOffsetAtOverlap() ||
            Duration.between(start, at).toMinutes() <= 0) return null
        val remove = requiresGoalRemoval(event, at)
        if (remove && !allowGoalRemoval) return null
        val progress = event.progress
        val history = if (progress.recording) {
            val period = CompletedInterval(start.toLocalDate(), at.toLocalDate(),
                TimedInterval(start.toOffsetDateTime(), at.toOffsetDateTime()))
            (listOf(period) + progress.history).take(CountUpProgress.HISTORY_LIMIT)
        } else progress.history
        return event.copy(date = at.toLocalDate(), eventTime = at.toLocalTime(),
            progress = progress.copy(goalDays = if (remove) null else progress.goalDays, history = history))
    }
}
