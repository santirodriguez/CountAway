package com.santiagorodriguez.countaway.data

import com.santiagorodriguez.countaway.model.CountUpProgress
import com.santiagorodriguez.countaway.countdown.CountdownDateDomain
import com.santiagorodriguez.countaway.countdown.CountdownOccurrenceResolver
import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.ReminderOption
import com.santiagorodriguez.countaway.model.RepeatRule
import com.santiagorodriguez.countaway.model.CountdownDocument
import com.santiagorodriguez.countaway.model.EventTag
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object CountdownValidation {
    const val MAX_TITLE_LENGTH = 256
    const val MAX_EVENTS = 10_000
    const val MAX_PAYLOAD_BYTES = 5 * 1024 * 1024

    const val MAX_TAGS = 100
    const val MAX_TAGS_PER_EVENT = 10
    const val MAX_NOTE_LENGTH = 1_000
    private val color = Regex("#[0-9a-fA-F]{6}")
    private val tagId = Regex("[A-Za-z0-9_-]{1,64}")

    private fun validText(text: String, limit: Int): Boolean =
        text.length <= limit * 2 && text.codePointCount(0, text.length) <= limit &&
            Charsets.UTF_8.newEncoder().canEncode(text)

    fun validateOrganization(document: CountdownDocument) {
        if (document.tags.size > MAX_TAGS) throw corruptData()
        val ids = HashSet<String>()
        val names = HashSet<String>()
        for (tag in document.tags) {
            if (!tagId.matches(tag.id) || !ids.add(tag.id) ||
                tag.name.isBlank() || !validText(tag.name, EventTag.MAX_NAME_LENGTH) ||
                tag.name.any { it.isISOControl() } || tag.name != EventTag.displayName(tag.name) ||
                !names.add(EventTag.nameKey(tag.name)) ||
                (tag.color != null && !color.matches(tag.color))
            ) throw corruptData()
        }
        for (event in document.events) {
            event.skippedReminderDate?.let { skipped ->
                val offset = event.reminder.daysBefore ?: throw corruptData()
                val valid = runCatching {
                    val target = skipped.plusDays(offset.toLong())
                    CountdownOccurrenceResolver.nextOccurrenceOnOrAfter(event, target) == target
                }.getOrDefault(false)
                if (!valid) throw corruptData()
            }
            if (event.tagIds.size > MAX_TAGS_PER_EVENT || !ids.containsAll(event.tagIds) ||
                (event.note != null && !validText(event.note, MAX_NOTE_LENGTH))
            ) throw corruptData()
        }
    }

    /** Reject a nonexistent user-selected anchor; later recurring DST gaps normalize separately. */
    fun isSelectableTimedOccurrence(date: LocalDate, time: LocalTime, zone: ZoneId): Boolean =
        zone.rules.getValidOffsets(LocalDateTime.of(date, time)).isNotEmpty()

    fun validateStoredEvents(events: List<CountdownEvent>) {
        if (events.size > MAX_EVENTS) throw corruptData()

        val ids = HashSet<String>(events.size)
        events.forEach { event ->
            val progress = event.progress
            if (progress.hasData && (
                    event.countMode != CountMode.COUNT_UP || event.eventTime != null ||
                    progress.history.size > CountUpProgress.HISTORY_LIMIT ||
                    progress.history.any { !CountdownDateDomain.contains(it.start) ||
                        !CountdownDateDomain.contains(it.end) || !it.start.isBefore(it.end) } ||
                    progress.goalDays?.let { it !in 1..CountUpProgress.MAX_GOAL_DAYS ||
                        !CountdownDateDomain.contains(event.date) ||
                        !CountdownDateDomain.contains(event.date.plusDays(it.toLong())) } == true
                )) throw corruptData()
            if (
                event.id.isBlank() ||
                event.title.isBlank() ||
                !CountdownDateDomain.contains(event.date) ||
                !ids.add(event.id) ||
                ((event.eventTime == null) != (event.eventZone == null)) ||
                (event.eventTime?.second ?: 0) != 0 ||
                (event.eventTime?.nano ?: 0) != 0 ||
                (event.eventTime != null && event.eventZone != null &&
                    !isSelectableTimedOccurrence(event.date, event.eventTime, event.eventZone)) ||
                (
                    event.countMode == CountMode.COUNT_UP &&
                        (event.repeatRule != RepeatRule.NONE || event.reminder != ReminderOption.OFF)
                )
            ) {
                throw corruptData()
            }
        }
    }

    fun validateImportedEvents(events: List<CountdownEvent>) {
        // A CountAway backup can legitimately contain historical fields that predate current
        // editor limits. The file-size/event-count limits remain the abuse boundary, while
        // semantic storage validation preserves self-backup round trips without truncation.
        validateStoredEvents(events)
    }

    fun validatePayloadSize(payload: String) {
        if (payload.toByteArray(Charsets.UTF_8).size > MAX_PAYLOAD_BYTES) {
            throw corruptData()
        }
    }

    fun isTitleWithinLimit(title: String): Boolean = title.length <= MAX_TITLE_LENGTH

    private fun corruptData(): CountdownDataException =
        CountdownDataException(CountdownDataProblem.CORRUPT)
}
