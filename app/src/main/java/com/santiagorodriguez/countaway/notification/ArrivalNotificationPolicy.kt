package com.santiagorodriguez.countaway.notification

import com.santiagorodriguez.countaway.countdown.CountdownOccurrenceResolver
import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.ReminderOption
import com.santiagorodriguez.countaway.model.RepeatRule
import java.time.LocalDate

object ArrivalNotificationPolicy {
    fun scheduledDate(event: CountdownEvent): LocalDate? =
        if (event.archived || event.countMode == CountMode.COUNT_UP) null else
            scheduledDate(event.date, event.reminder)?.takeUnless { it == event.skippedReminderDate }

    fun scheduledDate(event: CountdownEvent, today: LocalDate): LocalDate? =
        if (event.archived || event.countMode == CountMode.COUNT_UP) null else
            scheduledDate(event.date, event.repeatRule, event.reminder, today)?.let { first ->
                if (first == event.skippedReminderDate) {
                    scheduledDate(event.date, event.repeatRule, event.reminder, first.plusDays(1))
                } else first
            }

    /** Do not let normal same-day catch-up deliver an alert missed in the archive. */
    fun restore(event: CountdownEvent, now: java.time.ZonedDateTime): CountdownEvent {
        val active = event.copy(archived = false)
        val today = localToday(active, now)
        val date = scheduledDate(active, today) ?: return active
        val zone = active.eventZone ?: now.zone
        val time = active.eventTime ?: java.time.LocalTime.of(9, 0)
        return if (date == today && !date.atTime(time).atZone(zone).toInstant().isAfter(now.toInstant()))
            active.copy(skippedReminderDate = date) else active
    }

    /** Timed reminders follow the event's civil date, never the phone's date abroad. */
    fun localToday(event: CountdownEvent, now: java.time.ZonedDateTime): LocalDate =
        event.eventZone?.takeIf { event.eventTime != null }
            ?.let { now.withZoneSameInstant(it).toLocalDate() } ?: now.toLocalDate()

    fun scheduledDate(event: CountdownEvent, now: java.time.ZonedDateTime): LocalDate? =
        scheduledDate(event, localToday(event, now))

    fun scheduledDate(
        targetDate: LocalDate,
        repeatRule: RepeatRule,
        reminder: ReminderOption,
        today: LocalDate,
    ): LocalDate? = nextScheduledDate(targetDate, repeatRule, reminder, today)

    fun scheduledDate(targetDate: LocalDate, reminder: ReminderOption): LocalDate? =
        reminder.daysBefore?.let { days -> targetDate.minusDays(days.toLong()) }

    fun isSchedulePossible(targetDate: LocalDate, reminder: ReminderOption, today: LocalDate): Boolean =
        isSchedulePossible(targetDate, reminder, RepeatRule.NONE, today)

    fun isSchedulePossible(
        targetDate: LocalDate,
        reminder: ReminderOption,
        repeatRule: RepeatRule,
        today: LocalDate,
    ): Boolean {
        if (reminder == ReminderOption.OFF) return true
        return nextScheduledDate(targetDate, repeatRule, reminder, today) != null
    }

    fun isDue(event: CountdownEvent, today: LocalDate, deliveredForDate: LocalDate?): Boolean {
        val scheduledDate = scheduledDate(event, today) ?: return false
        return scheduledDate == today && deliveredForDate != scheduledDate
    }

    fun nextPendingDate(
        events: List<CountdownEvent>,
        today: LocalDate,
        wasDelivered: (CountdownEvent, LocalDate) -> Boolean,
    ): LocalDate? = nextPendingDate(
        events = events,
        today = today,
        wasDelivered = wasDelivered,
        canAttempt = { _, _ -> true },
    )

    fun nextPendingDate(
        events: List<CountdownEvent>,
        today: LocalDate,
        wasDelivered: (CountdownEvent, LocalDate) -> Boolean,
        canAttempt: (CountdownEvent, LocalDate) -> Boolean,
    ): LocalDate? = events.asSequence()
        .mapNotNull { event -> nextPendingDate(event, today, wasDelivered, canAttempt) }
        .minOrNull()

    fun shouldResetDeliveryState(previous: CountdownEvent?, updated: CountdownEvent): Boolean =
        previous == null ||
            previous.date != updated.date ||
            previous.reminder != updated.reminder ||
            previous.repeatRule != updated.repeatRule ||
            previous.countMode != updated.countMode ||
            previous.eventTime != updated.eventTime ||
            previous.eventZone != updated.eventZone

    internal fun nextPendingDate(
        event: CountdownEvent,
        today: LocalDate,
        wasDelivered: (CountdownEvent, LocalDate) -> Boolean,
        canAttempt: (CountdownEvent, LocalDate) -> Boolean,
    ): LocalDate? {
        val first = scheduledDate(event, today) ?: return null
        if (!wasDelivered(event, first) && canAttempt(event, first)) return first
        if (event.repeatRule == RepeatRule.NONE) return null
        return scheduledDate(event, first.plusDays(1))
    }

    private fun nextScheduledDate(
        targetDate: LocalDate,
        repeatRule: RepeatRule,
        reminder: ReminderOption,
        today: LocalDate,
    ): LocalDate? {
        val daysBefore = reminder.daysBefore ?: return null
        val occurrenceThreshold = today.plusDays(daysBefore.toLong())
        val occurrence = CountdownOccurrenceResolver.nextOccurrenceOnOrAfter(
            targetDate,
            repeatRule,
            occurrenceThreshold,
        ) ?: return null
        return occurrence.minusDays(daysBefore.toLong())
    }
}
