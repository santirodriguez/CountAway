package com.santiagorodriguez.countaway.data

import com.santiagorodriguez.countaway.model.CountUpProgress
import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventIcon
import com.santiagorodriguez.countaway.model.EventType
import com.santiagorodriguez.countaway.model.ReminderOption
import com.santiagorodriguez.countaway.model.RepeatRule
import com.santiagorodriguez.countaway.model.CountdownDocument
import com.santiagorodriguez.countaway.model.EventTag
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import com.santiagorodriguez.countaway.model.CompletedInterval
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class CountdownDataProblem {
    CORRUPT,
    UNSUPPORTED_SCHEMA,
}

class CountdownDataException(
    val problem: CountdownDataProblem,
    cause: Throwable? = null,
) : Exception(cause)

object CountdownStorageSchema {
    const val LEGACY_VERSION = 1
    const val PREVIOUS_VERSION = 2
    const val NOTIFICATION_VERSION = 3
    const val REMINDER_VERSION = 4
    const val REPEAT_RULE_VERSION = 5
    const val EXPANDED_RECURRENCE_VERSION = 6
    const val COUNT_MODE_VERSION = 7
    const val OPTIONAL_TIME_VERSION = 8
    const val PROGRESS_VERSION = 9
    const val ORGANIZATION_VERSION = 10
    const val TIMED_PROGRESS_VERSION = 11
    const val CURRENT_VERSION = 12

    fun isSupported(version: Int): Boolean = version in LEGACY_VERSION..CURRENT_VERSION

    fun problemFor(version: Int): CountdownDataProblem? = when {
        isSupported(version) -> null
        version > CURRENT_VERSION -> CountdownDataProblem.UNSUPPORTED_SCHEMA
        else -> CountdownDataProblem.CORRUPT
    }

    fun repeatRuleFor(version: Int, rawStorageKey: String?): RepeatRule? = when (version) {
        LEGACY_VERSION,
        PREVIOUS_VERSION,
        NOTIFICATION_VERSION,
        REMINDER_VERSION,
        -> RepeatRule.NONE
        REPEAT_RULE_VERSION,
        EXPANDED_RECURRENCE_VERSION,
        COUNT_MODE_VERSION,
        OPTIONAL_TIME_VERSION,
        PROGRESS_VERSION,
        ORGANIZATION_VERSION,
        TIMED_PROGRESS_VERSION,
        CURRENT_VERSION,
        -> rawStorageKey?.let(RepeatRule::fromStorageKey)?.takeUnless { it.isCustom && version < 12 }
        else -> null
    }

    fun countModeFor(version: Int, rawStorageKey: String?): CountMode? = when (version) {
        LEGACY_VERSION,
        PREVIOUS_VERSION,
        NOTIFICATION_VERSION,
        REMINDER_VERSION,
        REPEAT_RULE_VERSION,
        EXPANDED_RECURRENCE_VERSION,
        -> CountMode.COUNT_DOWN
        COUNT_MODE_VERSION,
        OPTIONAL_TIME_VERSION,
        PROGRESS_VERSION,
        ORGANIZATION_VERSION,
        TIMED_PROGRESS_VERSION,
        CURRENT_VERSION,
        -> rawStorageKey?.let(CountMode::fromStorageKey)
        else -> null
    }
}

object CountdownStorageCodec {
    fun readUtf8Payload(input: InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(READ_BUFFER_BYTES)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > CountdownValidation.MAX_PAYLOAD_BYTES) {
                throw CountdownDataException(CountdownDataProblem.CORRUPT)
            }
            output.write(buffer, 0, count)
        }

        return try {
            Charsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(output.toByteArray()))
                .toString()
        } catch (error: CharacterCodingException) {
            throw CountdownDataException(CountdownDataProblem.CORRUPT, error)
        }
    }

    fun decode(payload: String): List<CountdownEvent> = decodeDocument(payload).events

    fun decodeForImport(payload: String): List<CountdownEvent> = decodeDocument(payload, true).events

    fun decodeDocument(payload: String, enforceImportLimits: Boolean = false): CountdownDocument {
        CountdownValidation.validatePayloadSize(payload)

        try {
            val root = JSONObject(payload)
            if (!root.has(KEY_SCHEMA_VERSION)) {
                throw CountdownDataException(CountdownDataProblem.CORRUPT)
            }

            val rawSchemaVersion = root.get(KEY_SCHEMA_VERSION)
            if (rawSchemaVersion !is Int) {
                throw CountdownDataException(CountdownDataProblem.CORRUPT)
            }
            val schemaVersion = rawSchemaVersion
            CountdownStorageSchema.problemFor(schemaVersion)?.let { problem ->
                throw CountdownDataException(problem)
            }
            if (!root.has(KEY_EVENTS)) {
                throw CountdownDataException(CountdownDataProblem.CORRUPT)
            }

            val events = root.getJSONArray(KEY_EVENTS)
            if (events.length() > CountdownValidation.MAX_EVENTS) {
                throw CountdownDataException(CountdownDataProblem.CORRUPT)
            }

            val parsed = buildList {
                for (index in 0 until events.length()) {
                    add(parseEvent(events.getJSONObject(index), schemaVersion))
                }
            }
            if (enforceImportLimits) {
                CountdownValidation.validateImportedEvents(parsed)
            } else {
                CountdownValidation.validateStoredEvents(parsed)
            }
            val tags = if (schemaVersion >= 10) {
                val catalog = root.getJSONArray("tags")
                require(catalog.length() <= CountdownValidation.MAX_TAGS)
                List(catalog.length()) { index ->
                    val tag = catalog.getJSONObject(index)
                    EventTag(tag.get("id") as String, tag.get("name") as String,
                        if (tag.has("color")) tag.get("color") as String else null)
                }
            } else {
                require(!root.has("tags"))
                emptyList()
            }
            return CountdownDocument(parsed, tags).also(CountdownValidation::validateOrganization)
        } catch (error: CountdownDataException) {
            throw error
        } catch (error: Exception) {
            throw CountdownDataException(CountdownDataProblem.CORRUPT, error)
        }
    }

    fun encode(events: List<CountdownEvent>): String = encode(CountdownDocument(events))

    fun encode(document: CountdownDocument): String {
        val events = document.events
        CountdownValidation.validateStoredEvents(events)
        CountdownValidation.validateOrganization(document)
        val version = when {
            events.any { it.repeatRule.isCustom } -> CountdownStorageSchema.CURRENT_VERSION
            events.any { e -> (e.eventTime != null && e.progress.hasData) ||
                e.progress.history.any { it.timed != null } } -> CountdownStorageSchema.TIMED_PROGRESS_VERSION
            document.needsOrganizationSchema -> CountdownStorageSchema.ORGANIZATION_VERSION
            events.any { it.progress.hasData } -> CountdownStorageSchema.PROGRESS_VERSION
            else -> CountdownStorageSchema.OPTIONAL_TIME_VERSION
        }
        val payload = JSONObject()
            .put(KEY_SCHEMA_VERSION, version)
            .apply {
                if (version >= 10) put("tags", JSONArray().apply {
                    document.tags.forEach { tag ->
                        put(JSONObject().put("id", tag.id).put("name", tag.name).apply {
                            tag.color?.let { put("color", it) }
                        })
                    }
                })
            }
            .put(KEY_EVENTS, JSONArray().apply {
                events.forEach { put(toJson(it)) }
            })
            .toString()
        CountdownValidation.validatePayloadSize(payload)
        return payload
    }

    private fun parseEvent(json: JSONObject, schemaVersion: Int): CountdownEvent {
        if (schemaVersion < 10) {
            require(!json.has("skippedReminderDate") && !json.has("tagIds") && !json.has("note") && !json.has("archived"))
        } else {
            for (key in listOf(KEY_ID, KEY_TITLE, KEY_DATE, KEY_TYPE, KEY_ICON, KEY_REMINDER,
                    KEY_REPEAT_RULE, KEY_COUNT_MODE, KEY_CREATED_AT)) require(json.get(key) is String)
        }
        val rawType = json.getString(KEY_TYPE)
        val type = when (schemaVersion) {
            CountdownStorageSchema.LEGACY_VERSION -> EventType.fromLegacyName(rawType)
            CountdownStorageSchema.PREVIOUS_VERSION,
            CountdownStorageSchema.NOTIFICATION_VERSION,
            CountdownStorageSchema.REMINDER_VERSION,
            CountdownStorageSchema.REPEAT_RULE_VERSION,
            CountdownStorageSchema.EXPANDED_RECURRENCE_VERSION,
            CountdownStorageSchema.COUNT_MODE_VERSION,
            CountdownStorageSchema.OPTIONAL_TIME_VERSION,
            CountdownStorageSchema.PROGRESS_VERSION,
            CountdownStorageSchema.ORGANIZATION_VERSION,
            CountdownStorageSchema.TIMED_PROGRESS_VERSION,
            CountdownStorageSchema.CURRENT_VERSION,
            -> EventType.fromStorageKey(rawType)
            else -> null
        } ?: throw CountdownDataException(CountdownDataProblem.CORRUPT)

        val icon = when (schemaVersion) {
            CountdownStorageSchema.LEGACY_VERSION,
            CountdownStorageSchema.PREVIOUS_VERSION,
            -> EventIcon.defaultFor(type)
            CountdownStorageSchema.NOTIFICATION_VERSION ->
                EventIcon.fromStorageKey(json.optString(KEY_ICON)) ?: EventIcon.defaultFor(type)
            CountdownStorageSchema.REMINDER_VERSION,
            CountdownStorageSchema.REPEAT_RULE_VERSION,
            CountdownStorageSchema.EXPANDED_RECURRENCE_VERSION,
            CountdownStorageSchema.COUNT_MODE_VERSION,
            CountdownStorageSchema.OPTIONAL_TIME_VERSION,
            CountdownStorageSchema.PROGRESS_VERSION,
            CountdownStorageSchema.ORGANIZATION_VERSION,
            CountdownStorageSchema.TIMED_PROGRESS_VERSION,
            CountdownStorageSchema.CURRENT_VERSION,
            -> EventIcon.fromStorageKey(json.getString(KEY_ICON))
                ?: throw CountdownDataException(CountdownDataProblem.CORRUPT)
            else -> throw CountdownDataException(CountdownDataProblem.CORRUPT)
        }

        val reminder = when (schemaVersion) {
            CountdownStorageSchema.LEGACY_VERSION,
            CountdownStorageSchema.PREVIOUS_VERSION,
            -> ReminderOption.OFF
            CountdownStorageSchema.NOTIFICATION_VERSION ->
                if (json.optBoolean(KEY_NOTIFY_ON_ARRIVAL, false)) {
                    ReminderOption.ON_DAY
                } else {
                    ReminderOption.OFF
                }
            CountdownStorageSchema.REMINDER_VERSION,
            CountdownStorageSchema.REPEAT_RULE_VERSION,
            CountdownStorageSchema.EXPANDED_RECURRENCE_VERSION,
            CountdownStorageSchema.COUNT_MODE_VERSION,
            CountdownStorageSchema.OPTIONAL_TIME_VERSION,
            CountdownStorageSchema.PROGRESS_VERSION,
            CountdownStorageSchema.ORGANIZATION_VERSION,
            CountdownStorageSchema.TIMED_PROGRESS_VERSION,
            CountdownStorageSchema.CURRENT_VERSION,
            -> ReminderOption.fromStorageKey(json.getString(KEY_REMINDER))
                ?: throw CountdownDataException(CountdownDataProblem.CORRUPT)
            else -> throw CountdownDataException(CountdownDataProblem.CORRUPT)
        }

        val repeatRule = CountdownStorageSchema.repeatRuleFor(
            schemaVersion,
            if (schemaVersion >= CountdownStorageSchema.REPEAT_RULE_VERSION) {
                json.getString(KEY_REPEAT_RULE)
            } else {
                null
            },
        ) ?: throw CountdownDataException(CountdownDataProblem.CORRUPT)

        val countMode = CountdownStorageSchema.countModeFor(
            schemaVersion,
            if (schemaVersion >= CountdownStorageSchema.COUNT_MODE_VERSION) {
                json.getString(KEY_COUNT_MODE)
            } else {
                null
            },
        ) ?: throw CountdownDataException(CountdownDataProblem.CORRUPT)

        val supportsTime = schemaVersion >= CountdownStorageSchema.OPTIONAL_TIME_VERSION
        val hasTime = supportsTime && json.has(KEY_EVENT_TIME)
        val hasZone = supportsTime && json.has(KEY_EVENT_ZONE)
        if (hasTime != hasZone) throw CountdownDataException(CountdownDataProblem.CORRUPT)

        val eventTime = if (hasTime) {
            val raw = json.get(KEY_EVENT_TIME) as? String
                ?: throw CountdownDataException(CountdownDataProblem.CORRUPT)
            if (!TIME_FORMAT.matches(raw)) throw CountdownDataException(CountdownDataProblem.CORRUPT)
            LocalTime.parse(raw)
        } else null
        val eventZone = if (hasZone) {
            val raw = json.get(KEY_EVENT_ZONE) as? String
                ?: throw CountdownDataException(CountdownDataProblem.CORRUPT)
            ZoneId.of(raw)
        } else null

        return CountdownEvent(
            id = json.getString(KEY_ID),
            title = json.getString(KEY_TITLE),
            date = LocalDate.parse(json.getString(KEY_DATE)),
            type = type,
            icon = icon,
            reminder = reminder,
            createdAt = Instant.parse(json.getString(KEY_CREATED_AT)),
            repeatRule = repeatRule,
            countMode = countMode,
            eventTime = eventTime,
            eventZone = eventZone,
            note = if (json.has("note")) json.get("note") as String else null,
            skippedReminderDate = if (json.has("skippedReminderDate"))
                LocalDate.parse(json.get("skippedReminderDate") as String) else null,
            archived = if (json.has("archived")) json.get("archived") as Boolean else false,
            tagIds = if (json.has("tagIds")) {
                val ids = json.getJSONArray("tagIds")
                require(ids.length() <= CountdownValidation.MAX_TAGS_PER_EVENT)
                buildSet<String> {
                    for (i in 0 until ids.length()) require(add(ids.get(i) as String))
                }
            } else emptySet(),
            progress = if (schemaVersion >= CountdownStorageSchema.PROGRESS_VERSION && json.has("progress")) {
                decodeProgress(json.getJSONObject("progress"), schemaVersion).also {
                    require(schemaVersion >= 11 || !hasTime || !it.hasData)
                }
            } else CountUpProgress(),
        )
    }

    private fun decodeProgress(json: JSONObject, schemaVersion: Int): CountUpProgress {
        val intervals = json.getJSONArray("history")
        require(intervals.length() <= CountUpProgress.HISTORY_LIMIT)
        return CountUpProgress(
            goalDays = if (json.has("goalDays")) json.get("goalDays") as Int else null,
            recording = json.get("recording") as Boolean,
            history = List(intervals.length()) { index ->
                val interval = intervals.getJSONObject(index)
                CompletedInterval(
                    LocalDate.parse(interval.get("start") as String),
                    LocalDate.parse(interval.get("end") as String),
                    if (interval.has("startAt") || interval.has("endAt")) {
                        require(schemaVersion >= 11)
                        com.santiagorodriguez.countaway.model.TimedInterval(
                            java.time.OffsetDateTime.parse(interval.get("startAt") as String),
                            java.time.OffsetDateTime.parse(interval.get("endAt") as String),
                        )
                    } else null,
                )
            },
        )
    }

    private fun toJson(event: CountdownEvent): JSONObject = JSONObject()
        .put(KEY_ID, event.id)
        .put(KEY_TITLE, event.title)
        .put(KEY_DATE, event.date.toString())
        .put(KEY_TYPE, event.type.storageKey)
        .put(KEY_ICON, event.icon.storageKey)
        .put(KEY_REMINDER, event.reminder.storageKey)
        .put(KEY_REPEAT_RULE, event.repeatRule.storageKey)
        .put(KEY_COUNT_MODE, event.countMode.storageKey)
        .put(KEY_CREATED_AT, event.createdAt.toString())
        .apply {
            event.skippedReminderDate?.let { put("skippedReminderDate", it.toString()) }
            if (event.archived) put("archived", true)
            event.note?.let { put("note", it) }
            if (event.tagIds.isNotEmpty()) put("tagIds", JSONArray(event.tagIds.sorted()))
            val progress = event.progress
            if (progress.hasData) put("progress", JSONObject().apply {
                progress.goalDays?.let { put("goalDays", it) }
                put("recording", progress.recording)
                put("history", JSONArray().apply {
                    progress.history.forEach { interval ->
                        put(JSONObject().put("start", interval.start.toString()).put("end", interval.end.toString()).apply {
                            interval.timed?.let {
                                put("startAt", it.start.toString())
                                put("endAt", it.end.toString())
                            }
                        })
                    }
                })
            })
            if (event.eventTime != null && event.eventZone != null) {
                put(KEY_EVENT_TIME, event.eventTime.toString())
                put(KEY_EVENT_ZONE, event.eventZone.id)
            }
        }

    private const val KEY_SCHEMA_VERSION = "schemaVersion"
    private const val KEY_EVENTS = "events"
    private const val KEY_ID = "id"
    private const val KEY_TITLE = "title"
    private const val KEY_DATE = "date"
    private const val KEY_TYPE = "type"
    private const val KEY_ICON = "iconKey"
    private const val KEY_REMINDER = "reminderKey"
    private const val KEY_REPEAT_RULE = "repeatRule"
    private const val KEY_COUNT_MODE = "countMode"
    private const val KEY_EVENT_TIME = "eventTime"
    private const val KEY_EVENT_ZONE = "eventZone"
    private val TIME_FORMAT = Regex("""\d{2}:\d{2}""")
    private const val KEY_NOTIFY_ON_ARRIVAL = "notifyOnArrival"
    private const val KEY_CREATED_AT = "createdAt"
    private const val READ_BUFFER_BYTES = 16 * 1024
}
