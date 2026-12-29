package com.santiagorodriguez.countaway.ui

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.DatePicker
import android.widget.EditText
import android.widget.TimePicker
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.matcher.ViewMatchers.isDisplayingAtLeast
import androidx.test.espresso.action.ViewActions.clearText
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.typeTextIntoFocusedView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.hasFocus
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class OptionalTimeEditorInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val repository = CountdownRepository(context)

    @Test fun timeIsOffByDefaultAndPickerSavesOnlyWhenExplicitlyChosen() = isolated {
        val event = fixture()
        repository.save(original() + event)
        ActivityScenario.launch<EditorActivity>(intent(event)).use { scenario ->
            drain()
            scenario.onActivity { activity ->
                assertEquals(View.GONE,
                    activity.findViewById<View>(R.id.removeTimeButton).visibility)
                activity.findViewById<Button>(R.id.timeButton).performClick()
            }
            var offeredTime: LocalTime? = null
            var pickerFocusBeforeConfirm = ""
            lateinit var dialogRoot: View
            onView(isAssignableFrom(TimePicker::class.java)).inRoot(isDialog()).check { view, _ ->
                val picker = view as TimePicker
                dialogRoot = picker.rootView
                offeredTime = LocalTime.of(picker.hour, picker.minute)
                assertTrue("A new native picker must expose a valid initial time",
                    picker.validateInput())
                val focused = picker.findFocus()
                pickerFocusBeforeConfirm = "is24Hour=${picker.is24HourView}; " +
                    "focused=${focused?.javaClass?.simpleName}; shown=${focused?.isShown}"
            }
            val expectedTime = requireNotNull(offeredTime)
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(confirmTimeOnce())
            scenario.onActivity { activity ->
                android.util.Log.i("CountAwayDialogTest", "time result: dialogAttached=${dialogRoot.isAttachedToWindow} " +
                    "editorFocus=${activity.hasWindowFocus()} removeVisible=${activity.findViewById<View>(R.id.removeTimeButton).isShown}")
                assertEditorTime(activity, expectedTime, "after dialog confirmation ($pickerFocusBeforeConfirm)")
            }
            scenario.recreate()
            drain()
            scenario.onActivity { activity ->
                assertEditorTime(activity, expectedTime, "after Activity recreation")
                activity.findViewById<Button>(R.id.saveButton).performClick()
            }
            drain()
            val saved = events().single { it.id == event.id }
            assertEquals("after repository save", expectedTime, saved.eventTime)
            assertNotNull(saved.eventZone)
        }
    }

    @Test fun midnightAndNoonRemainsConfirmableInNativeTimePicker() = isolated {
        val base = fixture().copy(eventZone = ZoneId.of("America/Argentina/Buenos_Aires"))
        for (selected in listOf(LocalTime.of(0, 5), LocalTime.of(0, 20), LocalTime.NOON, LocalTime.of(12, 20))) {
            val event = base.copy(eventTime = selected)
            repository.save(original() + event)
            ActivityScenario.launch<EditorActivity>(intent(event)).use { scenario ->
                drain()
                scenario.onActivity { activity ->
                    activity.findViewById<Button>(R.id.timeButton).performClick()
                }
                onView(isAssignableFrom(TimePicker::class.java)).inRoot(isDialog()).check { view, error ->
                    if (error != null) throw error
                    val picker = view as TimePicker
                    assertEquals("Initial native hour", selected.hour, picker.hour)
                    assertEquals("Initial native minute", selected.minute, picker.minute)
                    assertTrue("Native time should validate when no edits were entered", picker.validateInput())
                }
                onView(withId(android.R.id.button1)).inRoot(isDialog()).check { view, error ->
                    if (error != null) throw error
                    assertTrue("A valid initial time must permit confirmation", view.isEnabled)
                }.perform(confirmTimeOnce("initial $selected"))
                scenario.onActivity { activity ->
                    assertEditorTime(activity, selected, "after native confirmation at $selected")
                }
            }
        }
    }

    @Test fun afternoonTimeSurvivesNativePickerAndRecreation() = isolated {
        val event = fixture().copy(eventTime = LocalTime.of(18, 30),
            eventZone = ZoneId.of("America/Argentina/Buenos_Aires"))
        repository.save(original() + event)
        ActivityScenario.launch<EditorActivity>(intent(event)).use { scenario ->
            drain()
            scenario.onActivity { activity ->
                activity.findViewById<Button>(R.id.timeButton).performClick()
            }
            onView(isAssignableFrom(TimePicker::class.java)).inRoot(isDialog()).check { view, _ ->
                val picker = view as TimePicker
                assertEquals(18, picker.hour)
                assertEquals(30, picker.minute)
            }
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(confirmTimeOnce())
            scenario.onActivity { activity ->
                assertEditorTime(activity, LocalTime.of(18, 30), "existing time after OK")
            }
            scenario.recreate()
            drain()
            scenario.onActivity { activity ->
                assertEquals(View.VISIBLE,
                    activity.findViewById<View>(R.id.removeTimeButton).visibility)
                activity.findViewById<Button>(R.id.saveButton).performClick()
            }
            drain()
            assertEquals(event, events().single { it.id == event.id })
        }
    }

    @Test fun changingExistingEveningTimePersistsAfterRecreation() = isolated {
        val event = fixture().copy(eventTime = LocalTime.of(18, 30),
            eventZone = ZoneId.of("America/Argentina/Buenos_Aires"))
        repository.save(original() + event)
        ActivityScenario.launch<EditorActivity>(intent(event)).use { scenario ->
            drain()
            scenario.onActivity { activity ->
                activity.findViewById<Button>(R.id.timeButton).performClick()
            }
            openNativeTimeFields()
            val hourText = if (android.text.format.DateFormat.is24HourFormat(context)) "21" else "9"
            onView(withId(timeFieldId("input_hour"))).inRoot(isDialog())
                .perform(readyTap("time-hour"), replaceText(hourText))
            // Type into the focused field as in the minute-only case. Dismissing
            // the IME here can transfer focus before the confirmation check.
            onView(withId(timeFieldId("input_minute"))).inRoot(isDialog())
                .perform(focusMinuteField(), clearText())
                .check(matches(hasFocus()))
                .perform(typeTextIntoFocusedView("45"))
                .check(matches(withText("45")))
            onView(isAssignableFrom(TimePicker::class.java)).inRoot(isDialog()).check { view, _ ->
                val picker = view as TimePicker
                assertTrue("Minute input must retain focus before confirming 21:45",
                    picker.findViewById<EditText>(timeFieldId("input_minute")).hasFocus())
                assertTrue("Changed evening time must be valid before OK", picker.validateInput())
                assertEquals(21, picker.hour)
                assertEquals(45, picker.minute)
            }
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(confirmTimeOnce())
            scenario.onActivity { activity ->
                assertEditorTime(activity, LocalTime.of(21, 45), "changed time after OK")
            }
            scenario.recreate()
            drain()
            scenario.onActivity { activity ->
                assertEditorTime(activity, LocalTime.of(21, 45), "changed time after recreation")
                activity.findViewById<Button>(R.id.saveButton).performClick()
            }
            drain()
            assertEquals(event.copy(eventTime = LocalTime.of(21, 45)),
                events().single { it.id == event.id })
        }
    }

    @Test fun typedNativeMinuteIsCommittedBeforeSaving() = isolated {
        val event = fixture().copy(eventTime = LocalTime.of(18, 30),
            eventZone = ZoneId.of("America/Argentina/Buenos_Aires"))
        repository.save(original() + event)
        ActivityScenario.launch<EditorActivity>(intent(event)).use { scenario ->
            drain()
            scenario.onActivity { activity ->
                activity.findViewById<Button>(R.id.timeButton).performClick()
            }
            openNativeTimeFields()
            onView(withId(timeFieldId("input_minute"))).inRoot(isDialog())
                .perform(focusMinuteField(), clearText())
                .check(matches(hasFocus()))
                .perform(typeTextIntoFocusedView("47"))
                .check(matches(withText("47")))
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(confirmTimeOnce())
            scenario.onActivity { activity ->
                assertEditorTime(activity, LocalTime.of(18, 47),
                    "typed minute after native confirmation")
            }
            scenario.recreate()
            drain()
            scenario.onActivity { activity ->
                assertEditorTime(activity, LocalTime.of(18, 47),
                    "typed minute after Activity recreation")
                activity.findViewById<Button>(R.id.saveButton).performClick()
            }
            drain()
            assertEquals(event.copy(eventTime = LocalTime.of(18, 47)),
                events().single { it.id == event.id })
        }
    }

    @Test fun cancellingAnIncompleteMinuteKeepsTheSavedTime() = isolated {
        val event = fixture().copy(eventTime = LocalTime.of(18, 30), eventZone = ZoneId.of("Asia/Tokyo"))
        repository.save(original() + event)
        ActivityScenario.launch<EditorActivity>(intent(event)).use { scenario ->
            drain()
            scenario.onActivity { it.findViewById<Button>(R.id.timeButton).performClick() }
            openNativeTimeFields()
            onView(withId(timeFieldId("input_minute"))).inRoot(isDialog())
                .perform(focusMinuteField(), clearText()).check(matches(withText("")))
            onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(readyTap("time-cancel"))
            scenario.onActivity { assertEditorTime(it, requireNotNull(event.eventTime), "after cancel") }
            assertEquals(event, events().single { it.id == event.id })
        }
    }

    @Test fun selectingANonexistentDstDateTimeDoesNotSave() = isolated {
        // Start with a valid 02:30. Changing only the date into a DST gap must
        // reject the edited event without silently normalizing the wall time.
        // Use DatePicker so this test cannot alter TimePicker state across tests.
        val event = fixture().copy(date = LocalDate.of(2026, 3, 9),
            eventTime = LocalTime.of(2, 30), eventZone = ZoneId.of("America/New_York"))
        repository.save(original() + event)
        ActivityScenario.launch<EditorActivity>(intent(event)).use { scenario ->
            drain()
            scenario.onActivity { activity ->
                activity.findViewById<Button>(R.id.dateButton).performClick()
            }
            onView(isAssignableFrom(DatePicker::class.java)).inRoot(isDialog()).check { view, _ ->
                val picker = view as DatePicker
                picker.updateDate(2026, 2, 8)
                assertEquals(2026, picker.year)
                assertEquals(2, picker.month)
                assertEquals(8, picker.dayOfMonth)
            }
            DialogEvidenceCapture.save(instrumentation, "editor-date-picker")
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
            scenario.onActivity { activity ->
                activity.findViewById<Button>(R.id.saveButton).performClick()
            }
            drain()
            assertEquals(event, events().single { it.id == event.id })
            scenario.onActivity { activity -> assertFalse(activity.isFinishing) }
        }
    }

    @Test fun removingTimeDoesNotChangeDateTitleOrIdentity() = isolated {
        val event = fixture().copy(
            eventTime = LocalTime.of(16, 30),
            eventZone = ZoneId.of("America/Argentina/Buenos_Aires"))
        repository.save(original() + event)
        ActivityScenario.launch<EditorActivity>(intent(event)).use { scenario ->
            drain()
            scenario.recreate()
            drain()
            scenario.onActivity { activity ->
                assertEquals(View.VISIBLE,
                    activity.findViewById<View>(R.id.removeTimeButton).visibility)
                activity.findViewById<Button>(R.id.removeTimeButton).performClick()
                assertEquals(View.GONE,
                    activity.findViewById<View>(R.id.removeTimeButton).visibility)
                activity.findViewById<Button>(R.id.saveButton).performClick()
            }
            drain()
            assertEquals(event.copy(eventTime = null, eventZone = null),
                events().single { it.id == event.id })
        }
    }

    @Test fun timeControlsStayInsideTheirRowWithOrWithoutSelectedTime() = isolated {
        val dateOnly = fixture()
        repository.save(original() + dateOnly)
        ActivityScenario.launch<EditorActivity>(intent(dateOnly)).use { scenario ->
            drain()
            scenario.onActivity { activity ->
                assertTimeControlsContained(activity, "date-only")
            }
        }

        val timed = dateOnly.copy(eventTime = LocalTime.of(18, 30),
            eventZone = ZoneId.of("America/Argentina/Buenos_Aires"))
        repository.save(original() + timed)
        ActivityScenario.launch<EditorActivity>(intent(timed)).use { scenario ->
            drain()
            scenario.onActivity { activity ->
                assertTimeControlsContained(activity, "timed")
            }
        }
    }

    private fun confirmTimeOnce(case: String = "picker"): ViewAction {
        // This runs on the instrumentation thread before Espresso enters the main thread.
        // A laid-out button can still belong to a moving native dialog.
        instrumentation.uiAutomation.waitForIdle(250L, 5_000L)
        return confirmRenderedTime(case)
    }

    private fun confirmRenderedTime(case: String) = object : ViewAction {
        override fun getConstraints() = isAssignableFrom(Button::class.java)
        override fun getDescription() = "Confirm the rendered time once and wait for dismissal"

        override fun perform(controller: UiController, view: View) {
            val root = view.rootView
            fun awaitState(description: String, ready: () -> Boolean) {
                val deadline = SystemClock.uptimeMillis() + 3_000L
                while (!ready()) {
                    check(SystemClock.uptimeMillis() < deadline) {
                        "Timeout waiting for $description: attached=${root.isAttachedToWindow} " +
                            "focus=${root.hasWindowFocus()} enabled=${view.isEnabled} shown=${view.isShown}"
                    }
                    controller.loopMainThreadForAtLeast(16L)
                }
            }

            readyTap("time-confirm $case", traceTouch = true).perform(controller, view)
            awaitState("time dialog dismissal after one tap") { !root.isAttachedToWindow }
        }
    }

    private fun timeFieldId(name: String) = context.resources.getIdentifier(name, "id", "android")

    // Establish keyboard focus through the native EditText instead of aiming
    // at coordinates while the hour field is opening the IME. Digits are still
    // injected as key events and confirmation still requires one touchscreen tap.
    private fun focusMinuteField() = object : ViewAction {
        override fun getConstraints() = isAssignableFrom(EditText::class.java)
        override fun getDescription() = "Focus the visible minute input before typing"

        override fun perform(controller: UiController, view: View) {
            check(view.isEnabled && view.isShown && view.requestFocus()) {
                "Native minute input cannot accept focus"
            }
            val deadline = SystemClock.uptimeMillis() + 3000L
            val visible = isDisplayingAtLeast(90)
            while (!view.hasWindowFocus() || !view.hasFocus() || view.isLayoutRequested ||
                !visible.matches(view)) {
                check(view.isAttachedToWindow && SystemClock.uptimeMillis() < deadline) {
                    "Native minute input did not retain focus"
                }
                controller.loopMainThreadForAtLeast(16L)
            }
            controller.loopMainThreadUntilIdle()
            check(view.hasFocus() && view.hasWindowFocus()) { "Lost native minute focus" }
        }
    }

    private fun openNativeTimeFields() {
        onView(isAssignableFrom(TimePicker::class.java)).inRoot(isDialog()).perform(object : ViewAction {
            override fun getConstraints() = isAssignableFrom(TimePicker::class.java)
            override fun getDescription() = "Wait for both native time fields to finish layout"

            override fun perform(controller: UiController, view: View) {
                val fields = listOf("input_hour", "input_minute").map { name ->
                    requireNotNull(view.findViewById<EditText>(timeFieldId(name))) { "Missing $name" }
                }
                // Enter input mode deterministically. A coordinate tap during dialog
                // startup can leave both fields inside the hidden keyboard panel.
                if (fields.none { it.isShown }) {
                    val toggle = requireNotNull(view.findViewById<View>(timeFieldId("toggle_mode")))
                    check(toggle.isShown && toggle.isEnabled && toggle.performClick()) {
                        "Native time mode switch unavailable"
                    }
                }
                check(fields.all { it.isShown }) { "Keyboard panel is hidden after mode switch" }
                view.requestLayout()
                val visible = isDisplayingAtLeast(90)
                val deadline = SystemClock.uptimeMillis() + 5_000L
                while (!fields.all { it.isLaidOut && !it.isLayoutRequested && visible.matches(it) }) {
                    check(SystemClock.uptimeMillis() < deadline) {
                        "Native time fields did not finish layout: $fields"
                    }
                    controller.loopMainThreadForAtLeast(16L)
                }
            }
        })
    }

    private fun assertTimeControlsContained(activity: EditorActivity, stage: String) {
        val row = activity.findViewById<ViewGroup>(R.id.timeControlsRow)
        assertTrue("$stage: time controls row was not laid out", row.height > 0)
        // A child may fit inside its parent and still be clipped by its padding.
        val contentTop = if (row.clipToPadding) row.paddingTop else 0
        val contentBottom = if (row.clipToPadding) row.height - row.paddingBottom else row.height
        for (id in listOf(R.id.timeButton, R.id.removeTimeButton)) {
            val control = activity.findViewById<View>(id)
            if (control.visibility != View.VISIBLE) continue
            assertTrue(
                "$stage: control $id is clipped by the time row: top=${control.top}, " +
                    "bottom=${control.bottom}, visibleContent=$contentTop..$contentBottom",
                control.top >= contentTop && control.bottom <= contentBottom,
            )
        }
    }

    private fun assertEditorTime(activity: EditorActivity, expected: LocalTime, stage: String) {
        val formatted = EventTimeText.time(activity, expected)
        val label = activity.findViewById<Button>(R.id.timeButton).text.toString()
        assertEquals("$stage: time label",
            activity.getString(R.string.editor_selected_time, formatted), label)
        assertEquals("$stage: remove-time visibility", View.VISIBLE,
            activity.findViewById<View>(R.id.removeTimeButton).visibility)
    }

    private var initialEvents: List<CountdownEvent> = emptyList()
    private fun original(): List<CountdownEvent> = initialEvents
    private fun events(): List<CountdownEvent> =
        (repository.loadResult() as CountdownLoadResult.Success).events
    private fun intent(event: CountdownEvent): Intent = Intent(context, EditorActivity::class.java)
        .putExtra(EditorActivity.EXTRA_EVENT_ID, event.id)
    private fun fixture() = CountdownEvent(UUID.randomUUID().toString(), "Timed editor",
        LocalDate.now().plusDays(10), EventType.EVENT,
        createdAt = Instant.parse("2026-01-01T00:00:00Z"))
    private fun drain() {
        val gate = CountDownLatch(1)
        CountdownIo.submit({ Unit }) { gate.countDown() }
        assertTrue(gate.await(15, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
    }
    private fun isolated(action: () -> Unit) {
        drain()
        val originals = listOf("countaways.json", "countaways.json.bak", "countaways.json.new")
            .associate { name -> File(context.filesDir, name).let { it to
                if (it.exists()) it.readBytes() else null } }
        initialEvents = events()
        try { action() } finally {
            drain()
            originals.forEach { (file, bytes) ->
                if (bytes == null) file.delete() else file.writeBytes(bytes)
            }
        }
    }
}
