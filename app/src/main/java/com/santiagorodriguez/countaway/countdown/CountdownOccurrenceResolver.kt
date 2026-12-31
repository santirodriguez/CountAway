package com.santiagorodriguez.countaway.countdown

import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.RepeatRule
import com.santiagorodriguez.countaway.model.RepeatUnit
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

object CountdownOccurrenceResolver {
    fun displayDate(event: CountdownEvent, today: LocalDate): LocalDate =
        displayDate(event.date, event.repeatRule, today)

    fun displayDate(anchorDate: LocalDate, repeatRule: RepeatRule, today: LocalDate): LocalDate =
        when (repeatRule) {
            RepeatRule.NONE -> anchorDate
            else -> checkNotNull(nextOccurrenceOnOrAfter(anchorDate, repeatRule, today))
        }

    fun nextOccurrenceOnOrAfter(event: CountdownEvent, threshold: LocalDate): LocalDate? =
        nextOccurrenceOnOrAfter(event.date, event.repeatRule, threshold)

    fun nextOccurrenceOnOrAfter(
        anchorDate: LocalDate,
        repeatRule: RepeatRule,
        threshold: LocalDate,
    ): LocalDate? {
        if (threshold <= anchorDate) return anchorDate
        val step = repeatRule.interval.toLong()
        // Seek from the original date in constant time. A clipped February never
        // changes the anchor of the following month or leap year.
        return when (repeatRule.unit) {
            null -> null
            RepeatUnit.DAYS, RepeatUnit.WEEKS -> {
                val days = if (repeatRule.unit == RepeatUnit.WEEKS) step * 7 else step
                val elapsed = ChronoUnit.DAYS.between(anchorDate, threshold)
                anchorDate.plusDays(((elapsed - 1) / days + 1) * days)
            }
            RepeatUnit.MONTHS, RepeatUnit.YEARS -> {
                val months = if (repeatRule.unit == RepeatUnit.YEARS) step * 12 else step
                val elapsed = ChronoUnit.MONTHS.between(YearMonth.from(anchorDate), YearMonth.from(threshold))
                val offset = elapsed / months * months
                val candidate = anchorDate.plusMonths(offset)
                if (candidate < threshold) anchorDate.plusMonths(offset + months) else candidate
            }
        }
    }
}
