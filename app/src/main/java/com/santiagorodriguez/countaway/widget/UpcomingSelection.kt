package com.santiagorodriguez.countaway.widget

import com.santiagorodriguez.countaway.countdown.CountdownOccurrenceResolver
import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.RepeatRule
import java.time.ZonedDateTime

internal data class UpcomingItem(val event: CountdownEvent, val target: ZonedDateTime) {
    // Project timed occurrences into the device's date for the days-only Next widget.
    fun displayEvent() = if (event.eventTime == null) event
        else event.copy(date = target.toLocalDate(), repeatRule = RepeatRule.NONE)
}

internal object UpcomingSelection {
    const val UNTAGGED = ":untagged"

    fun next(event: CountdownEvent, now: ZonedDateTime): UpcomingItem? {
        if (event.archived || event.countMode != CountMode.COUNT_DOWN) return null
        val time = event.eventTime
        val zone = event.eventZone ?: now.zone
        val today = now.withZoneSameInstant(zone).toLocalDate()
        val date = CountdownOccurrenceResolver.nextOccurrenceOnOrAfter(event, today) ?: return null
        if (time == null) return UpcomingItem(event, date.atStartOfDay(now.zone))
        var target = date.atTime(time).atZone(zone)
        if (!target.isAfter(now)) {
            val following = CountdownOccurrenceResolver.nextOccurrenceOnOrAfter(event, date.plusDays(1)) ?: return null
            target = following.atTime(time).atZone(zone)
        }
        return UpcomingItem(event, target.withZoneSameInstant(now.zone))
    }

    private val order = compareBy<UpcomingItem>({ it.target.toInstant() }, { it.event.createdAt }, { it.event.id })

    fun ordered(events: List<CountdownEvent>, now: ZonedDateTime, filter: String? = null) =
        events.asSequence().filter {
            when (filter) {
                null -> true
                UNTAGGED -> it.tagIds.isEmpty()
                else -> filter in it.tagIds
            }
        }.mapNotNull { next(it, now) }.sortedWith(order).take(8).toList()

    fun boundary(events: List<CountdownEvent>, now: ZonedDateTime): ZonedDateTime {
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        return events.asSequence().filter { it.eventTime != null }.mapNotNull { next(it, now)?.target }
            .filter { it.isBefore(midnight) }.minOrNull() ?: midnight
    }
}

internal data class UpcomingLayout(val capacity: Int, val icons: Boolean, val compact: Boolean) {
    companion object {
        fun plan(width: Int, height: Int, fontScale: Float): UpcomingLayout {
            val scale = fontScale.coerceAtLeast(1f)
            val row = maxOf(48, kotlin.math.ceil(38 * scale).toInt())
            val capacity = if (width < 152) 0 else ((height - 12) / row).coerceIn(0, 8)
            return UpcomingLayout(capacity, width >= 245 * scale, width < 215 * scale)
        }
    }
}
