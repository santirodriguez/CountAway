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

internal enum class UpcomingDesign { CAPSULES, AGENDA, ESSENTIAL }

internal data class UpcomingOptions(
    val design: UpcomingDesign = UpcomingDesign.CAPSULES,
    val header: Boolean = true,
    val date: Boolean = false,
    val comfortable: Boolean = false,
)

internal data class UpcomingLayout(
    val capacity: Int,
    val icons: Boolean,
    val compact: Boolean,
    val rowDp: Int,
    val headerDp: Int,
    val date: Boolean,
) {
    // The host wraps only overflowing labels. Reserve the worst case for every
    // visible row before allowing it, without enlarging the minimum row height.
    fun titleLines(height: Int, visible: Int, fontScale: Float, detail: Boolean): Int {
        if (visible !in 1..capacity) return 1
        val available = (height - 12 - headerDp) / visible
        val needed = kotlin.math.ceil((if (detail) 68 else 48) * fontScale.coerceAtLeast(1f)).toInt()
        return if (available >= maxOf(needed, rowDp)) 2 else 1
    }

    companion object {
        fun plan(width: Int, height: Int, fontScale: Float, options: UpcomingOptions = UpcomingOptions()): UpcomingLayout {
            val scale = fontScale.coerceAtLeast(1f)
            fun scaled(dp: Int) = kotlin.math.ceil(dp * scale).toInt()
            val available = height - 12
            val minimum = scaled(32)
            val date = options.date && available >= scaled(48) && width >= scaled(180)
            val normal = scaled(if (date) 48 else 36)
            val comfortable = maxOf(normal + 8, 48)
            val required = if (options.comfortable) comfortable else if (date) normal else minimum
            val header = if (options.header && available >= required + scaled(26)) scaled(26) else 0
            val space = available - header
            val row = when {
                options.comfortable && space >= comfortable -> comfortable
                date -> normal
                // Tighten only when the shorter rows fit another event.
                (space / minimum).coerceAtMost(8) > space / normal -> minimum
                else -> normal
            }
            val capacity = if (width < 124) 0 else (space / row).coerceIn(0, 8)
            return UpcomingLayout(capacity, width >= scaled(176), width < scaled(248), row, header, date)
        }
    }
}
