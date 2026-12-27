package com.santiagorodriguez.countaway.data

import com.santiagorodriguez.countaway.model.CountdownEvent
import java.nio.ByteBuffer
import java.security.MessageDigest

/** A bounded comparison token; never replaces event data in storage or backups. */
object EventRevision {
    fun of(event: CountdownEvent): String = ofFields(
        event.id, event.title, event.date.toString(), event.type.name, event.icon.name,
        event.reminder.name, event.createdAt.toString(), event.repeatRule.name, event.countMode.name,
        event.eventTime?.toString() ?: "", event.eventZone?.id ?: "",
        *if (event.progress.hasData) arrayOf(
            event.progress.goalDays?.toString().orEmpty(), event.progress.recording.toString(),
            event.progress.history.joinToString(";") { it.timed?.let { span -> "${span.start}/${span.end}" }
                ?: "${it.start}/${it.end}" },
        ) else emptyArray(),
        *if (event.skippedReminderDate != null) arrayOf("skip", event.skippedReminderDate.toString()) else emptyArray(),
        *if (event.archived || event.note != null || event.tagIds.isNotEmpty()) arrayOf(
            "organization", event.archived.toString(), (event.note != null).toString(),
            event.note.orEmpty(), *event.tagIds.sorted().toTypedArray(),
        ) else emptyArray(),
    )

    fun ofFields(vararg fields: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        fields.forEach { value ->
            val bytes = value.toByteArray(Charsets.UTF_8)
            digest.update(ByteBuffer.allocate(4).putInt(bytes.size).array())
            digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
