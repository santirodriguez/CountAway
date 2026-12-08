package com.santiagorodriguez.countaway.countdown

import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.ReminderOption
import com.santiagorodriguez.countaway.model.RepeatRule
import java.time.LocalDate

/** A date-only shortcut, deliberately excluding timed count-up and recurrence semantics. */
object DateOnlyResetPolicy {
    fun canReset(event: CountdownEvent, today: LocalDate): Boolean =
        event.countMode == CountMode.COUNT_UP &&
            event.eventTime == null &&
            event.eventZone == null &&
            event.repeatRule == RepeatRule.NONE &&
            event.reminder == ReminderOption.OFF &&
            event.date != today

    fun requiresGoalRemoval(event: CountdownEvent, today: LocalDate): Boolean =
        event.progress.goalDate(today)?.let { !CountdownDateDomain.contains(it) } == true

    fun reset(
        event: CountdownEvent,
        today: LocalDate,
        allowGoalRemoval: Boolean = false,
    ): CountdownEvent? {
        if (!canReset(event, today)) return null
        val removeGoal = requiresGoalRemoval(event, today)
        if (removeGoal && !allowGoalRemoval) return null
        val progress = event.progress.afterReset(event.date, today)
        return event.copy(date = today, progress = if (removeGoal) progress.copy(goalDays = null) else progress)
    }
}
