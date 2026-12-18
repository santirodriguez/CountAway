package com.santiagorodriguez.countaway.model

import java.text.Normalizer
import java.util.Locale

data class EventTag(val id: String, val name: String, val color: String? = null) {
    companion object {
        const val MAX_NAME_LENGTH = 40
        private val spaces = Regex("[\\s\\p{Z}]+")

        fun displayName(input: String): String =
            Normalizer.normalize(input.trim().replace(spaces, " "), Normalizer.Form.NFC)

        fun nameKey(input: String): String =
            Normalizer.normalize(displayName(input).lowercase(Locale.ROOT), Normalizer.Form.NFC)
    }
}

data class CountdownDocument(
    val events: List<CountdownEvent>,
    val tags: List<EventTag> = emptyList(),
) {
    val needsOrganizationSchema: Boolean
        get() = tags.isNotEmpty() || events.any { it.tagIds.isNotEmpty() || it.note != null || it.archived || it.skippedReminderDate != null }

    /** Replace the catalog and detach removed IDs in the same file transaction. */
    fun withCatalog(replacement: List<EventTag>): CountdownDocument {
        val removed = tags.map { it.id }.toSet() - replacement.map { it.id }.toSet()
        return copy(tags = replacement, events = if (removed.isEmpty()) events else events.map { event ->
            if (event.tagIds.any { it in removed }) event.copy(tagIds = event.tagIds - removed) else event
        })
    }
}
