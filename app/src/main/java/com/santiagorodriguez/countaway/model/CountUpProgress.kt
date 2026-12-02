package com.santiagorodriguez.countaway.model

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class CompletedInterval(val start: LocalDate, val end: LocalDate)

data class CountUpProgress(
    val goalDays: Int? = null,
    val recording: Boolean = false,
    val history: List<CompletedInterval> = emptyList(),
) {
    val hasData: Boolean get() = goalDays != null || recording || history.isNotEmpty()

    fun goalDate(start: LocalDate): LocalDate? = goalDays?.let { start.plusDays(it.toLong()) }

    fun daysUntilGoal(start: LocalDate, today: LocalDate): Long? =
        goalDate(start)?.let { ChronoUnit.DAYS.between(today, it).coerceAtLeast(0) }

    fun afterReset(start: LocalDate, today: LocalDate): CountUpProgress =
        if (recording && start.isBefore(today)) {
            copy(history = (listOf(CompletedInterval(start, today)) + history).take(HISTORY_LIMIT))
        } else this

    companion object {
        const val HISTORY_LIMIT = 12
        const val MAX_GOAL_DAYS = 36_500
    }
}
