package com.santiagorodriguez.countaway.data

import com.santiagorodriguez.countaway.model.CountUpProgress
import com.santiagorodriguez.countaway.model.CountdownDocument
import com.santiagorodriguez.countaway.model.EventTag
import org.json.JSONObject
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import com.santiagorodriguez.countaway.model.ReminderOption
import com.santiagorodriguez.countaway.model.RepeatRule
import com.santiagorodriguez.countaway.notification.ArrivalNotificationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CountdownStorageContractInstrumentedTest {
    @Test fun customIntervalsAreAtomicAndOnlyUpgradeWhenNeeded() = withIsolatedRepository { _, repository ->
        val basic = event("basic", "Before").copy(repeatRule = RepeatRule.WEEKLY)
        val archived = event("custom", "Cycle").copy(archived = true, note = "記録",
            eventTime = java.time.LocalTime.of(18, 47), eventZone = java.time.ZoneId.of("Europe/Madrid"),
            repeatRule = RepeatRule.every(4, com.santiagorodriguez.countaway.model.RepeatUnit.WEEKS))
        val old = CountdownStorageCodec.encode(listOf(basic))
        assertEquals(8, JSONObject(old).getInt("schemaVersion"))
        repository.importPayload(old)
        assertEquals(old, repository.exportPayload())
        val mixed = listOf(basic, archived)
        val payload = CountdownStorageCodec.encode(mixed)
        assertEquals(12, JSONObject(payload).getInt("schemaVersion"))
        assertEquals(2, repository.previewImport(payload))
        assertEquals(2, repository.importPayload(payload))
        assertEquals(mixed, successfulEvents(repository.loadResult()))
        assertEquals(mixed, CountdownStorageCodec.decodeForImport(repository.exportPayload()))
        for (invalid in listOf(JSONObject(payload).put("schemaVersion", 11).toString(),
                JSONObject(payload).put("schemaVersion", 13).toString(),
                payload.replace("weeks:4", "weeks:0"), payload.replace("weeks:4", "weeks:53"))) {
            assertTrue(runCatching { repository.importPayload(invalid) }.exceptionOrNull() is CountdownDataException)
            assertEquals(payload, repository.exportPayload())
        }
        val changed = archived.copy(repeatRule = RepeatRule.MONTHLY)
        assertFalse(EventRevision.of(archived) == EventRevision.of(changed))
        assertEquals(CountdownMutationResult.APPLIED, repository.saveEvent(archived, changed))
        assertEquals(10, JSONObject(repository.exportPayload()).getInt("schemaVersion"))
        assertEquals(CountdownMutationResult.APPLIED, repository.deleteEvent(changed))
        assertEquals(old, repository.exportPayload())
    }

    @Test fun timedHistorySurvivesModeChangesAndRejectsIncompleteTimestamps() {
        val start = java.time.ZonedDateTime.parse("2026-12-01T08:00Z")
        val source = event("timer", "Test").copy(countMode = CountMode.COUNT_UP,
            eventTime = start.toLocalTime(), eventZone = start.zone,
            progress = CountUpProgress(1, true).afterReset(start.toLocalDate().minusDays(2), start.toLocalDate()))
        val result = requireNotNull(com.santiagorodriguez.countaway.countdown.TimedProgress.reset(
            source, start.plusMinutes(95)))
        for (item in listOf(result, result.copy(eventTime = null, eventZone = null))) {
            val payload = CountdownStorageCodec.encode(listOf(item))
            val root = JSONObject(payload)
            assertEquals(11, root.getInt("schemaVersion"))
            assertEquals(listOf(item), CountdownStorageCodec.decodeForImport(payload))
            assertDataProblem(CountdownDataProblem.CORRUPT, root.put("schemaVersion", 10).toString())
            val period = root.put("schemaVersion", 11).getJSONArray("events").getJSONObject(0)
                .getJSONObject("progress").getJSONArray("history").getJSONObject(0)
            period.put("endAt", "2026-12-01T09:36Z")
            val revised = CountdownStorageCodec.decodeForImport(root.toString()).single()
            assertFalse(EventRevision.of(item) == EventRevision.of(revised))
            period.put("endAt", "2026-12-01T07:59Z")
            assertDataProblem(CountdownDataProblem.CORRUPT, root.toString())
            period.remove("endAt")
            assertDataProblem(CountdownDataProblem.CORRUPT, root.toString())
        }
    }

    @Test
    fun progressRoundTripsThroughBackupAndParticipatesInRevisionChecks() {
        val start = LocalDate.of(2024, 2, 28)
        val goal = CountUpProgress(goalDays = 2, recording = true)
        assertEquals(LocalDate.of(2024, 3, 1), goal.goalDate(start))
        assertEquals(0L, goal.daysUntilGoal(start, start.plusDays(3)))
        assertEquals(goal, goal.afterReset(start, start.minusDays(1)))
        var recorded = goal
        repeat(13) { index ->
            val day = start.plusDays(index.toLong())
            recorded = recorded.afterReset(day, day.plusDays(1))
        }
        assertEquals(12, recorded.history.size)
        assertEquals(start.plusDays(1), recorded.history.last().start)
        val original = event("progress", "Routine").copy(countMode = CountMode.COUNT_UP)
        val updated = original.copy(progress = recorded)
        val payload = CountdownStorageCodec.encode(listOf(updated))
        assertTrue(payload.contains("\"schemaVersion\":9"))
        assertEquals(listOf(updated), CountdownStorageCodec.decodeForImport(payload))
        assertFalse(EventRevision.of(original) == EventRevision.of(updated))
        assertDataProblem(CountdownDataProblem.CORRUPT, payload.replace("\"recording\":true", "\"recording\":1"))
    }

    @Test
    fun releasedSchemaFixturesDecodeOnAndroidRuntime() {
        val fixtures = listOf(
            SCHEMA_1_FIXTURE,
            SCHEMA_2_FIXTURE,
            SCHEMA_3_FIXTURE,
            SCHEMA_4_FIXTURE,
            SCHEMA_5_FIXTURE,
            SCHEMA_6_FIXTURE,
        )

        fixtures.forEach { payload ->
            val decoded = CountdownStorageCodec.decode(payload)
            assertEquals(1, decoded.size)
            assertEquals(CountMode.COUNT_DOWN, decoded.single().countMode)
        }
    }

    @Test
    fun schemasBeforeVersion5MigrateToNonRepeatingEvents() {
        listOf(
            SCHEMA_1_FIXTURE,
            SCHEMA_2_FIXTURE,
            SCHEMA_3_FIXTURE,
            SCHEMA_4_FIXTURE,
        ).forEach { payload ->
            assertEquals(RepeatRule.NONE, CountdownStorageCodec.decode(payload).single().repeatRule)
        }
    }

    @Test
    fun schema5KeepsYearlyLeapDayAndRoundTripsSemantically() {
        val decoded = CountdownStorageCodec.decode(SCHEMA_5_FIXTURE)
        val event = decoded.single()

        assertEquals(RepeatRule.YEARLY, event.repeatRule)
        assertEquals("2024-02-29", event.date.toString())
        assertEquals(decoded, CountdownStorageCodec.decode(CountdownStorageCodec.encode(decoded)))
    }

    @Test
    fun schema6RemainsReadableAsCountdownWithExpandedRecurrence() {
        listOf(
            SCHEMA_6_WEEKLY_FIXTURE to RepeatRule.WEEKLY,
            SCHEMA_6_FIXTURE to RepeatRule.MONTHLY,
        ).forEach { (payload, expectedRule) ->
            val decoded = CountdownStorageCodec.decode(payload).single()
            assertEquals(expectedRule, decoded.repeatRule)
            assertEquals(CountMode.COUNT_DOWN, decoded.countMode)
        }
    }

    @Test
    fun schema8MixedDateOnlyModesRoundTripLosslesslyOnAndroidRuntime() {
        val events = listOf(
            event("schema-7-down", "Countdown").copy(
                reminder = ReminderOption.ONE_DAY,
                repeatRule = RepeatRule.WEEKLY,
            ),
            event("schema-7-up", "Since launch 🚀").copy(countMode = CountMode.COUNT_UP),
        )

        val payload = CountdownStorageCodec.encode(events)
        val restored = CountdownStorageCodec.decodeForImport(payload)

        assertEquals(events, restored)
        assertTrue(payload.contains("\"schemaVersion\":8"))
        assertTrue(payload.contains("\"countMode\":\"count_down\""))
        assertTrue(payload.contains("\"countMode\":\"count_up\""))
    }

    @Test
    fun schema7RequiresKnownStringCountModeOnAndroidRuntime() {
        listOf(
            SCHEMA_7_MISSING_MODE_FIXTURE,
            SCHEMA_7_UNKNOWN_MODE_FIXTURE,
            SCHEMA_7_NON_STRING_MODE_FIXTURE,
        ).forEach { payload ->
            assertDataProblem(CountdownDataProblem.CORRUPT, payload)
        }
    }

    @Test
    fun currentSchemaWeeklyAndMonthlyRoundTripThroughAndroidImport() {
        val events = listOf(
            event("weekly-schema-5", "Weekly").copy(
                date = LocalDate.of(2026, 10, 31),
                repeatRule = RepeatRule.WEEKLY,
            ),
            event("monthly-schema-5", "Monthly").copy(
                date = LocalDate.of(2026, 10, 31),
                repeatRule = RepeatRule.MONTHLY,
            ),
        )

        val payload = CountdownStorageCodec.encode(events)
        val restored = CountdownStorageCodec.decodeForImport(payload)

        assertEquals(events, restored)
        assertTrue(payload.contains("\"schemaVersion\":${CountdownStorageSchema.OPTIONAL_TIME_VERSION}"))
        assertTrue(payload.contains("\"repeatRule\":\"weekly\""))
        assertTrue(payload.contains("\"repeatRule\":\"monthly\""))
    }

    @Test
    fun historicalLongTitleRoundTripsThroughImport() {
        val decoded = CountdownStorageCodec.decode(legacyLongTitleFixture())
        val exported = CountdownStorageCodec.encode(decoded)
        val restored = CountdownStorageCodec.decodeForImport(exported)

        assertTrue(decoded.single().title.length > CountdownValidation.MAX_TITLE_LENGTH)
        assertEquals(decoded, restored)
    }

    @Test
    fun futureSchemaFixtureIsClassifiedAsUnsupported() {
        assertDataProblem(CountdownDataProblem.UNSUPPORTED_SCHEMA, FUTURE_SCHEMA_FIXTURE)
    }

    @Test
    fun corruptFixtureIsClassifiedAsCorrupt() {
        assertDataProblem(CountdownDataProblem.CORRUPT, CORRUPT_FIXTURE)
    }

    @Test
    fun schemaVersionStringIsRejectedInsteadOfCoerced() {
        assertDataProblem(
            CountdownDataProblem.CORRUPT,
            """{"schemaVersion":"5","events":[]}""",
        )
    }

    @Test
    fun dateOutsideProductDomainIsRejectedBeforeImportCanReplaceData() {
        assertDataProblem(CountdownDataProblem.CORRUPT, extremeDateFixture())
    }

    @Test
    fun repositoryRoundTripExercisesAndroidAtomicFileWithoutTouchingAppData() {
        withIsolatedRepository { _, repository ->
            val events = CountdownStorageCodec.decode(SCHEMA_5_FIXTURE)

            repository.save(events)

            assertEquals(events, successfulEvents(repository.loadResult()))
        }
    }

    @Test
    fun backupOnlyAtomicFileStateIsRecoveredInsteadOfReturningAnEmptyList() {
        withIsolatedRepository { filesDir, repository ->
            filesDir.mkdirs()
            File(filesDir, "countaways.json.bak").writeText(SCHEMA_5_FIXTURE, Charsets.UTF_8)

            val loaded = successfulEvents(repository.loadResult())

            assertEquals(CountdownStorageCodec.decode(SCHEMA_5_FIXTURE), loaded)
            assertTrue(File(filesDir, "countaways.json").isFile)
        }
    }

    @Test
    fun baseAndBackupAtomicFileStateRecoversTheLastCommittedBackup() {
        withIsolatedRepository { filesDir, repository ->
            filesDir.mkdirs()
            File(filesDir, "countaways.json").writeText(SCHEMA_5_FIXTURE, Charsets.UTF_8)
            File(filesDir, "countaways.json.bak").writeText(SCHEMA_4_FIXTURE, Charsets.UTF_8)

            val loaded = successfulEvents(repository.loadResult())

            assertEquals(CountdownStorageCodec.decode(SCHEMA_4_FIXTURE), loaded)
        }
    }

    @Test
    fun orphanNewFileIsNotMisclassifiedAsNeverHavingStoredData() {
        withIsolatedRepository { filesDir, repository ->
            filesDir.mkdirs()
            File(filesDir, "countaways.json.new").writeText("partial", Charsets.UTF_8)

            val loaded = repository.loadResult()

            assertTrue(loaded is CountdownLoadResult.Failure)
            assertEquals(
                CountdownDataProblem.CORRUPT,
                (loaded as CountdownLoadResult.Failure).problem,
            )
        }
    }

    @Test
    fun invalidImportLeavesExistingRepositoryUntouched() {
        withIsolatedRepository { _, repository ->
            val original = CountdownStorageCodec.decode(SCHEMA_5_FIXTURE)
            repository.save(original)

            try {
                repository.importPayload(extremeDateFixture())
                throw AssertionError("Expected CountdownDataException")
            } catch (error: CountdownDataException) {
                assertEquals(CountdownDataProblem.CORRUPT, error.problem)
            }

            assertEquals(original, successfulEvents(repository.loadResult()))
        }
    }

    @Test
    fun invalidOrFutureImportLeavesExistingFileBytesUntouched() {
        withIsolatedRepository { filesDir, repository ->
            val original = listOf(event("preserved", "Preserved"))
            repository.save(original)
            val storageFile = File(filesDir, "countaways.json")
            val originalBytes = storageFile.readBytes()

            listOf(
                CountdownDataProblem.CORRUPT to SCHEMA_7_INVALID_COUNT_UP_FIXTURE,
                CountdownDataProblem.UNSUPPORTED_SCHEMA to FUTURE_SCHEMA_FIXTURE,
            ).forEach { (expectedProblem, payload) ->
                try {
                    repository.importPayload(payload)
                    throw AssertionError("Expected CountdownDataException")
                } catch (error: CountdownDataException) {
                    assertEquals(expectedProblem, error.problem)
                }
                assertTrue(originalBytes.contentEquals(storageFile.readBytes()))
                assertEquals(original, successfulEvents(repository.loadResult()))
            }
        }
    }

    @Test
    fun staleEditorSaveCannotOverwriteNewerEventState() {
        withIsolatedRepository { _, repository ->
            val original = event("shared", "Original")
            val newer = original.copy(title = "Newer")
            val stale = original.copy(title = "Stale")
            repository.save(listOf(original))
            repository.save(listOf(newer))

            assertEquals(
                CountdownMutationResult.CONFLICT,
                repository.saveEvent(original, stale),
            )
            assertEquals(listOf(newer), successfulEvents(repository.loadResult()))
        }
    }

    @Test
    fun staleEditorSaveCannotOverwriteConcurrentModeChange() {
        withIsolatedRepository { _, repository ->
            val original = event("mode-shared", "Original")
            val newer = original.copy(countMode = CountMode.COUNT_UP)
            val stale = original.copy(title = "Stale")
            repository.save(listOf(original))
            assertEquals(CountdownMutationResult.APPLIED, repository.saveEvent(original, newer))

            assertEquals(
                CountdownMutationResult.CONFLICT,
                repository.saveEvent(original, stale),
            )
            assertEquals(listOf(newer), successfulEvents(repository.loadResult()))
        }
    }

    @Test
    fun staleEditorDeleteCannotDeleteNewerEventState() {
        withIsolatedRepository { _, repository ->
            val original = event("shared", "Original")
            val newer = original.copy(title = "Newer")
            repository.save(listOf(original))
            repository.save(listOf(newer))

            assertEquals(
                CountdownMutationResult.CONFLICT,
                repository.deleteEvent(original),
            )
            assertEquals(listOf(newer), successfulEvents(repository.loadResult()))
        }
    }

    @Test
    fun notificationFailuresAreBoundedWithoutBeingMarkedDelivered() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val state = ArrivalNotificationState(context)
        val event = event("retry-state", "Retry").copy(reminder = ReminderOption.ON_DAY)
        val scheduledDate = LocalDate.of(2026, 12, 1)
        state.remove(event.id)

        try {
            repeat(ArrivalNotificationState.MAX_DELIVERY_ATTEMPTS) {
                assertTrue(state.canAttempt(event, scheduledDate))
                val failedAt = scheduledDate.atTime(12, it).toInstant(java.time.ZoneOffset.UTC)
                state.recordFailure(event, scheduledDate, failedAt)
                assertEquals(failedAt, ArrivalNotificationState(context).lastFailure(event, scheduledDate))
                assertEquals(null, state.lastFailure(event, scheduledDate.plusDays(1)))
            }

            assertFalse(state.canAttempt(event, scheduledDate))
            assertFalse(state.wasDelivered(event, scheduledDate))
            state.markDelivered(event, scheduledDate)
            assertEquals(null, state.lastFailure(event, scheduledDate))
            assertTrue(state.wasDelivered(event, scheduledDate))
        } finally {
            state.remove(event.id)
        }
    }

    @Test
    fun independentImportSnapshotsDoNotCrossPayloads() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val first = CountdownImportSnapshot.create(context)
        val second = CountdownImportSnapshot.create(context)

        try {
            assertFalse(first.identity == second.identity)
            first.write(SCHEMA_4_FIXTURE)
            second.write(SCHEMA_5_FIXTURE)

            first.clear()

            assertFalse(first.exists())
            assertTrue(second.exists())
            assertEquals(SCHEMA_5_FIXTURE, second.readPayload())
            assertEquals(second.identity, CountdownImportSnapshot.restore(context, second.identity)?.identity)
        } finally {
            first.clear()
            second.clear()
        }
    }

    @Test fun restoringHistoricalDocumentsReplacesTheEntireCatalog() = withIsolatedRepository { _, repository ->
        val tagged = CountdownDocument(emptyList(), listOf(EventTag("unused", "Unused", "#000000")))
        val schema7 = SCHEMA_7_INVALID_COUNT_UP_FIXTURE.replace("one_day", "off")
        val item = event("up", "Since").copy(countMode = CountMode.COUNT_UP)
        val schema8 = CountdownStorageCodec.encode(listOf(item))
        val schema9 = CountdownStorageCodec.encode(listOf(item.copy(progress = CountUpProgress(goalDays = 30))))
        val fixtures = listOf(SCHEMA_1_FIXTURE, SCHEMA_2_FIXTURE, SCHEMA_3_FIXTURE, SCHEMA_4_FIXTURE,
            SCHEMA_5_FIXTURE, SCHEMA_6_FIXTURE, schema7, schema8, schema9)
        fixtures.forEachIndexed { index, payload ->
            assertEquals(index + 1, JSONObject(payload).getInt("schemaVersion"))
            repository.importPayload(CountdownStorageCodec.encode(tagged))
            val expected = CountdownStorageCodec.decodeForImport(payload)
            repository.importPayload(payload, repository.importBaseline().revision)
            val exported = repository.exportPayload()
            assertEquals(if (index == 8) 9 else 8, JSONObject(exported).getInt("schemaVersion"))
            assertEquals(CountdownDocument(expected), CountdownStorageCodec.decodeDocument(exported))
        }
    }

    @Test fun catalogAndEventsAreAtomicAndConflictSafe() = withIsolatedRepository { _, repository ->
        val tag = EventTag("travel", "Viajes", "#1144AA")
        val active = event("one", "Trip").copy(tagIds = setOf(tag.id), note = "東京\n✈")
        val archived = active.copy(id = "two", archived = true, countMode = CountMode.COUNT_UP,
            progress = CountUpProgress(goalDays = 30, recording = true))
        val document = CountdownDocument(listOf(active, archived), listOf(tag))
        val payload = CountdownStorageCodec.encode(document)
        assertEquals(10, JSONObject(payload).getInt("schemaVersion"))
        assertEquals(2, repository.importPayload(payload))
        assertEquals(document, CountdownStorageCodec.decodeDocument(repository.exportPayload(), true))
        val before = repository.importBaseline()
        val renamed = listOf(tag.copy(name = "Travel", color = null))
        assertEquals(CountdownMutationResult.APPLIED, repository.replaceCatalog(document, renamed))
        assertEquals(CountdownMutationResult.CONFLICT, repository.replaceCatalog(document, emptyList()))
        assertTrue(runCatching { repository.importPayload(payload, before.revision) }
            .exceptionOrNull() is ImportConflictException)
        val edited = active.copy(title = "Updated")
        assertEquals(CountdownMutationResult.APPLIED, repository.saveEvent(active, edited))
        val current = (repository.loadResult() as CountdownLoadResult.Success).document
        assertEquals(CountdownDocument(listOf(edited, archived), renamed), current)
        assertEquals(CountdownMutationResult.APPLIED, repository.replaceCatalog(current, emptyList()))
        assertEquals(CountdownMutationResult.CONFLICT, repository.saveEvent(edited, active))
        assertEquals(CountdownMutationResult.CONFLICT, repository.saveEvent(null, active.copy(id = "new")))
        assertEquals(listOf(edited.copy(tagIds = emptySet()), archived.copy(tagIds = emptySet())),
            successfulEvents(repository.loadResult()))
        val unassigned = CountdownDocument(emptyList(), renamed)
        repository.importPayload(CountdownStorageCodec.encode(unassigned))
        assertEquals(unassigned, CountdownStorageCodec.decodeDocument(repository.exportPayload()))
    }

    @Test fun malformedOrganizationNeverReplacesValidData() = withIsolatedRepository { _, repository ->
        val tag = EventTag("a", "Travel", "#887766")
        val item = event("item", "Original").copy(tagIds = setOf("a"), note = "Test")
        val payload = CountdownStorageCodec.encode(CountdownDocument(listOf(item), listOf(tag)))
        repository.importPayload(payload)
        val changes = listOf<(JSONObject) -> Unit>(
            { it.getJSONArray("events").getJSONObject(0).put("note", 123) },
            { it.getJSONArray("events").getJSONObject(0).put("archived", "false") },
            { it.getJSONArray("events").getJSONObject(0).getJSONArray("tagIds").put("a") },
            { it.getJSONArray("events").getJSONObject(0).getJSONArray("tagIds").put("missing") },
            { it.getJSONArray("tags").getJSONObject(0).put("color", "#12345678") },
            { it.getJSONArray("tags").getJSONObject(0).put("id", false) },
            { it.put("schemaVersion", 9) },
            { it.remove("tags") },
        )
        for (change in changes) {
            val invalid = JSONObject(payload).apply(change).toString()
            assertTrue(runCatching { repository.importPayload(invalid) }.exceptionOrNull() is CountdownDataException)
            assertEquals(payload, repository.exportPayload())
        }
        val oversized = item.copy(title = "\u0001".repeat(900_000))
        assertTrue(runCatching { repository.saveEvent(item, oversized) }.exceptionOrNull() is CountdownDataException)
        assertEquals(payload, repository.exportPayload())
    }

    private fun assertDataProblem(expected: CountdownDataProblem, payload: String) {
        try {
            CountdownStorageCodec.decodeForImport(payload)
            throw AssertionError("Expected CountdownDataException")
        } catch (error: CountdownDataException) {
            assertEquals(expected, error.problem)
        }
    }

    private fun successfulEvents(result: CountdownLoadResult): List<CountdownEvent> {
        assertTrue(result is CountdownLoadResult.Success)
        return (result as CountdownLoadResult.Success).events
    }

    private fun withIsolatedRepository(block: (File, CountdownRepository) -> Unit) {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedFilesDir = File(
            targetContext.cacheDir,
            "countaway-contract-${UUID.randomUUID()}",
        )
        val isolatedContext = object : ContextWrapper(targetContext) {
            override fun getFilesDir(): File = isolatedFilesDir
        }

        try {
            block(isolatedFilesDir, CountdownRepository(isolatedContext))
        } finally {
            isolatedFilesDir.deleteRecursively()
        }
    }

    private fun event(id: String, title: String): CountdownEvent = CountdownEvent(
        id = id,
        title = title,
        date = LocalDate.of(2026, 12, 1),
        type = EventType.EVENT,
        createdAt = Instant.parse("2026-08-23T12:00:00Z"),
    )

    private fun legacyLongTitleFixture(): String {
        val longTitle = "L".repeat(CountdownValidation.MAX_TITLE_LENGTH + 1)
        return """
            {
              "schemaVersion": 4,
              "events": [
                {
                  "id": "legacy-long-title",
                  "title": "$longTitle",
                  "date": "2026-12-24",
                  "type": "event",
                  "iconKey": "calendar",
                  "reminderKey": "off",
                  "createdAt": "2020-01-01T00:00:00Z"
                }
              ]
            }
        """.trimIndent()
    }

    private fun extremeDateFixture(): String = """
        {
          "schemaVersion": 5,
          "events": [
            {
              "id": "extreme-date",
              "title": "Extreme",
              "date": "+999999999-12-31",
              "type": "event",
              "iconKey": "calendar",
              "reminderKey": "on_day",
              "repeatRule": "none",
              "createdAt": "2020-01-01T00:00:00Z"
            }
          ]
        }
    """.trimIndent()

    private companion object {
        val SCHEMA_1_FIXTURE = """
            {
              "schemaVersion": 1,
              "events": [
                {
                  "id": "schema-1",
                  "title": "Legacy birthday",
                  "date": "2024-02-29",
                  "type": "BIRTHDAY",
                  "createdAt": "2020-01-01T00:00:00Z"
                }
              ]
            }
        """.trimIndent()

        val SCHEMA_2_FIXTURE = """
            {
              "schemaVersion": 2,
              "events": [
                {
                  "id": "schema-2",
                  "title": "Stored key",
                  "date": "2026-11-12",
                  "type": "birthday",
                  "createdAt": "2020-01-01T00:00:00Z"
                }
              ]
            }
        """.trimIndent()

        val SCHEMA_3_FIXTURE = """
            {
              "schemaVersion": 3,
              "events": [
                {
                  "id": "schema-3",
                  "title": "Notification migration",
                  "date": "2026-10-02",
                  "type": "birthday",
                  "iconKey": "cake",
                  "notifyOnArrival": true,
                  "createdAt": "2020-01-01T00:00:00Z"
                }
              ]
            }
        """.trimIndent()

        val SCHEMA_4_FIXTURE = """
            {
              "schemaVersion": 4,
              "events": [
                {
                  "id": "schema-4",
                  "title": "Reminder migration",
                  "date": "2026-10-03",
                  "type": "event",
                  "iconKey": "calendar",
                  "reminderKey": "one_day",
                  "createdAt": "2020-01-01T00:00:00Z"
                }
              ]
            }
        """.trimIndent()

        val SCHEMA_5_FIXTURE = """
            {
              "schemaVersion": 5,
              "events": [
                {
                  "id": "schema-5",
                  "title": "Yearly leap day",
                  "date": "2024-02-29",
                  "type": "birthday",
                  "iconKey": "cake",
                  "reminderKey": "seven_days",
                  "repeatRule": "yearly",
                  "createdAt": "2020-01-01T00:00:00Z"
                }
              ]
            }
        """.trimIndent()

        val SCHEMA_6_WEEKLY_FIXTURE = """
            {
              "schemaVersion": 6,
              "events": [
                {
                  "id": "schema-6-weekly",
                  "title": "Weekly recurrence",
                  "date": "2026-10-31",
                  "type": "event",
                  "iconKey": "calendar",
                  "reminderKey": "one_day",
                  "repeatRule": "weekly",
                  "createdAt": "2020-01-01T00:00:00Z"
                }
              ]
            }
        """.trimIndent()

        val SCHEMA_6_FIXTURE = """
            {
              "schemaVersion": 6,
              "events": [
                {
                  "id": "schema-6",
                  "title": "Monthly recurrence",
                  "date": "2026-10-31",
                  "type": "event",
                  "iconKey": "calendar",
                  "reminderKey": "three_days",
                  "repeatRule": "monthly",
                  "createdAt": "2020-01-01T00:00:00Z"
                }
              ]
            }
        """.trimIndent()

        val SCHEMA_7_INVALID_COUNT_UP_FIXTURE = """
            {
              "schemaVersion": 7,
              "events": [
                {
                  "id": "invalid-count-up",
                  "title": "Invalid",
                  "date": "2026-10-31",
                  "type": "event",
                  "iconKey": "calendar",
                  "reminderKey": "one_day",
                  "repeatRule": "none",
                  "countMode": "count_up",
                  "createdAt": "2020-01-01T00:00:00Z"
                }
              ]
            }
        """.trimIndent()

        val SCHEMA_7_MISSING_MODE_FIXTURE = """
            {
              "schemaVersion": 7,
              "events": [
                {
                  "id": "missing-mode",
                  "title": "Missing mode",
                  "date": "2026-10-31",
                  "type": "event",
                  "iconKey": "calendar",
                  "reminderKey": "off",
                  "repeatRule": "none",
                  "createdAt": "2020-01-01T00:00:00Z"
                }
              ]
            }
        """.trimIndent()

        val SCHEMA_7_UNKNOWN_MODE_FIXTURE = SCHEMA_7_MISSING_MODE_FIXTURE
            .replace("\"createdAt\"", "\"countMode\": \"sideways\",\n                  \"createdAt\"")

        val SCHEMA_7_NON_STRING_MODE_FIXTURE = SCHEMA_7_MISSING_MODE_FIXTURE
            .replace("\"createdAt\"", "\"countMode\": 7,\n                  \"createdAt\"")

        val FUTURE_SCHEMA_FIXTURE = """
            {
              "schemaVersion": ${CountdownStorageSchema.CURRENT_VERSION + 1},
              "events": []
            }
        """.trimIndent()

        val CORRUPT_FIXTURE = """
            {
              "schemaVersion": 5,
              "events": [
                {
                  "id": "broken"
                }
              ]
            }
        """.trimIndent()
    }
}
