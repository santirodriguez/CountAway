package com.santiagorodriguez.countaway.widget

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.Button
import android.widget.RadioGroup
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.matcher.ViewMatchers.withTagValue
import org.hamcrest.CoreMatchers.equalTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility
import androidx.test.espresso.matcher.ViewMatchers.Visibility
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownTimeSnapshot
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import com.santiagorodriguez.countaway.model.RepeatRule
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class WidgetPinFreshnessInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val repository = CountdownRepository(context)

    @Test fun initialLoadAfterPauseAndEditedEventOnResumeKeepChosenAppearance() {
        val original = (repository.loadResult() as CountdownLoadResult.Success).events
        val event = CountdownEvent(UUID.randomUUID().toString(), "Before", LocalDate.of(2026, 1, 31),
            EventType.EVENT, createdAt = Instant.parse("2026-01-01T00:00:00Z"), repeatRule = RepeatRule.MONTHLY)
        repository.save(original + event)
        val release = CountDownLatch(1)
        val entered = CountDownLatch(1)
        CountdownIo.execute { entered.countDown(); check(release.await(15, TimeUnit.SECONDS)) }
        assertTrue(entered.await(15, TimeUnit.SECONDS))
        val scenario = ActivityScenario.launch<WidgetPinSetupActivity>(Intent(context, WidgetPinSetupActivity::class.java)
            .putExtra(WidgetPinSetupActivity.EXTRA_EVENT_ID, event.id))
        try {
            scenario.moveToState(Lifecycle.State.CREATED)
            release.countDown()
            drain()
            scenario.moveToState(Lifecycle.State.RESUMED)
            drain()
            scenario.onActivity {
                assertTrue(it.findViewById<Button>(R.id.widgetPinSetupAddButton).isEnabled)
                it.findViewById<RadioGroup>(R.id.widgetPinSetupAppearanceGroup).check(R.id.widgetPinSetupAppearanceDark)
            }
            scenario.moveToState(Lifecycle.State.CREATED)
            repository.save(original + event.copy(title = "After"))
            scenario.moveToState(Lifecycle.State.RESUMED)
            drain()
            scenario.onActivity {
                assertEquals("After", it.findViewById<TextView>(R.id.widgetPinSetupEventTitle).text.toString())
                assertEquals(R.id.widgetPinSetupAppearanceDark,
                    it.findViewById<RadioGroup>(R.id.widgetPinSetupAppearanceGroup).checkedRadioButtonId)
                val update = WidgetPinSetupActivity::class.java.getDeclaredMethod("updatePreview", CountdownTimeSnapshot::class.java)
                    .apply { isAccessible = true }
                for (day in listOf(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 1))) {
                    update.invoke(it, CountdownTimeSnapshot(day.atStartOfDay(ZoneId.of("UTC"))))
                    assertEquals(it.findViewById<TextView>(R.id.widgetPinSetupEventDate).text.toString(),
                        it.findViewById<TextView>(R.id.widgetDate).text.toString())
                }
            }
        } finally {
            release.countDown()
            drain()
            scenario.close()
            repository.save(original)
        }
    }
    @Test fun archivingWhileEditingTimeClosesSetupBeforeDaysCanBePinned() {
        val original = (repository.loadResult() as CountdownLoadResult.Success).events
        val event = CountdownEvent(UUID.randomUUID().toString(), "Archived during setup",
            LocalDate.now().plusDays(1), EventType.EVENT, createdAt = Instant.EPOCH)
        try {
            repository.save(original + event)
            ActivityScenario.launch<WidgetPinSetupActivity>(Intent(context, WidgetPinSetupActivity::class.java)
                .putExtra(WidgetPinSetupActivity.EXTRA_EVENT_ID, event.id)).use { scenario ->
                drain()
                scenario.onActivity {
                    it.findViewById<android.widget.RadioButton>(R.id.widgetPinSetupCounter).performClick()
                    assertFalse(it.findViewById<Button>(R.id.widgetPinSetupAddButton).isEnabled)
                }
                scenario.moveToState(Lifecycle.State.CREATED)
                repository.save(original + event.copy(archived = true))
                // The archive reload can finish the activity before ActivityScenario
                // observes RESUMED. Hold that read until the transition is observable.
                val resumeComplete = CountDownLatch(1)
                CountdownIo.execute { resumeComplete.await(15, TimeUnit.SECONDS) }
                try {
                    scenario.moveToState(Lifecycle.State.RESUMED)
                } finally {
                    resumeComplete.countDown()
                }
                // An idle IO queue does not mean Android has finished the window transition.
                // Observe destruction before use{} closes the scenario on our behalf.
                val deadline = SystemClock.uptimeMillis() + 5_000L
                while (scenario.state != Lifecycle.State.DESTROYED && SystemClock.uptimeMillis() < deadline) {
                    SystemClock.sleep(25L)
                }
                assertEquals(Lifecycle.State.DESTROYED, scenario.state)
            }
        } finally {
            repository.save(original)
        }
    }

    @Test fun timeSelectionSurvivesRecreationAndTracksSavedEventTime() {
        val original = (repository.loadResult() as CountdownLoadResult.Success).events
        val event = CountdownEvent(UUID.randomUUID().toString(), "Home widget choice",
            LocalDate.now().plusDays(1), EventType.EVENT, createdAt = Instant.now())
        val timed = event.copy(eventTime = LocalTime.NOON, eventZone = ZoneId.of("UTC"))
        repository.save(original + event)
        try {
            ActivityScenario.launch<WidgetPinSetupActivity>(Intent(context, WidgetPinSetupActivity::class.java)
                .putExtra(WidgetPinSetupActivity.EXTRA_EVENT_ID, event.id)).use { scenario ->
                drain()
                scenario.onActivity {
                    val family = it.findViewById<android.widget.LinearLayout>(R.id.widgetPinSetupFamily)
                    assertTrue(it.findViewById<android.widget.RadioButton>(R.id.widgetPinSetupDays).isChecked)
                    assertEquals(R.id.widgetPinSetupDaysRow, family.getChildAt(0).id)
                    assertTrue(it.findViewById<Button>(R.id.widgetPinSetupAddButton).isEnabled)
                    it.findViewById<android.widget.RadioButton>(R.id.widgetPinSetupCounter).performClick()
                    assertFalse(it.findViewById<Button>(R.id.widgetPinSetupAddButton).isEnabled)
                    assertEquals(android.view.View.VISIBLE,
                        it.findViewById<Button>(R.id.widgetPinSetupEditEvent).visibility)
                }
                scenario.moveToState(Lifecycle.State.CREATED)
                repository.save(original + timed)
                scenario.moveToState(Lifecycle.State.RESUMED)
                drain()
                scenario.recreate()
                drain()
                scenario.onActivity {
                    assertTrue(it.findViewById<android.widget.RadioButton>(R.id.widgetPinSetupCounter).isChecked)
                    assertEquals(R.id.widgetPinSetupTimeRow,
                        it.findViewById<android.widget.LinearLayout>(R.id.widgetPinSetupFamily).getChildAt(0).id)
                    assertTrue(it.findViewById<Button>(R.id.widgetPinSetupAddButton).isEnabled)
                    assertEquals("Home widget choice",
                        it.findViewById<TextView>(R.id.timeWidgetTitle).text.toString())
                }
                scenario.moveToState(Lifecycle.State.CREATED)
                repository.save(original + event)
                scenario.moveToState(Lifecycle.State.RESUMED)
                drain()
                scenario.onActivity {
                    assertFalse(it.findViewById<Button>(R.id.widgetPinSetupAddButton).isEnabled)
                    assertEquals(android.view.View.VISIBLE,
                        it.findViewById<Button>(R.id.widgetPinSetupEditEvent).visibility)
                }
            }
        } finally {
            drain()
            repository.save(original)
        }
    }

    @Test
    fun pendingPinSavedStateRestoresCustomStyleAndAcceptsLegacyState() {
        val original = (repository.loadResult() as CountdownLoadResult.Success).events
        val event = CountdownEvent(UUID.randomUUID().toString(), "Pending pin",
            LocalDate.now().plusDays(1), EventType.EVENT, createdAt = Instant.now())
        repository.save(original + event)
        val type = WidgetPinSetupActivity::class.java
        val pending = type.getDeclaredField("pendingSnapshot").apply { isAccessible = true }
        val awaiting = type.getDeclaredField("awaitingPinResult").apply { isAccessible = true }
        val save = type.getDeclaredMethod("onSaveInstanceState", Bundle::class.java).apply { isAccessible = true }
        val restore = type.getDeclaredMethod("restorePendingSnapshot", Bundle::class.java)
            .apply { isAccessible = true }
        val style = WidgetStyleSelection(WidgetAppearance.DARK, WidgetBackground.FOREST,
            WidgetCustomization(solidRgb = 0, showIcon = false))
        val snapshot = WidgetPinRequestSnapshot.create(event.id, style, requestToken = "pending")
        try {
            ActivityScenario.launch<WidgetPinSetupActivity>(Intent(context, type)
                .putExtra(WidgetPinSetupActivity.EXTRA_EVENT_ID, event.id)).use { scenario ->
                drain()
                scenario.onActivity { activity ->
                    pending.set(activity, snapshot)
                    awaiting.setBoolean(activity, true)
                    try {
                        val saved = Bundle()
                        save.invoke(activity, saved)
                        assertEquals(snapshot, restore.invoke(activity, saved))
                        val legacy = Bundle().apply {
                            putString("pin_setup_request_token", snapshot.requestToken)
                            putString("pin_setup_request_event_id", snapshot.eventId)
                            putString("pin_setup_request_appearance", style.appearance.name)
                            putString("pin_setup_request_background", style.background.name)
                        }
                        assertEquals(snapshot.copy(style = style.copy(customization = WidgetCustomization.DEFAULT)),
                            restore.invoke(activity, legacy))
                    } finally {
                        awaiting.setBoolean(activity, false)
                        pending.set(activity, null)
                    }
                }
            }
        } finally {
            drain()
            repository.save(original)
        }
    }

    @Test fun hexPickerPreviewsOnlyValidColorsAndRestoresTheDraft() {
        val original = (repository.loadResult() as CountdownLoadResult.Success).events
        val event = CountdownEvent(UUID.randomUUID().toString(), "Custom preview",
            LocalDate.now().plusDays(7), EventType.EVENT, createdAt = Instant.now())
        repository.save(original + event)
        try {
            ActivityScenario.launch<WidgetPinSetupActivity>(Intent(context, WidgetPinSetupActivity::class.java)
                .putExtra(WidgetPinSetupActivity.EXTRA_EVENT_ID, event.id)).use { scenario ->
                drain()
                scenario.onActivity { activity ->
                    activity.findViewById<Button>(R.id.widgetCustomizeToggle).performClick()
                    activity.findViewById<Button>(R.id.widgetCustomizeCountColor).performClick()
                }
                val input = onView(withId(R.id.widgetCustomizeHexInput)).inRoot(isDialog())
                val apply = onView(withText(R.string.widget_customize_apply)).inRoot(isDialog())
                val error = onView(withId(R.id.widgetCustomizeHexError)).inRoot(isDialog())
                val advanced = onView(withText(R.string.widget_customize_hex_advanced)).inRoot(isDialog())
                advanced.perform(scrollTo(), click())
                input.perform(scrollTo(), replaceText("#123"))
                apply.perform(click())
                error.check(matches(withEffectiveVisibility(Visibility.VISIBLE)))
                input.perform(replaceText("#B8c7D2"))
                error.check(matches(withEffectiveVisibility(Visibility.GONE)))
                apply.perform(click())
                scenario.onActivity { activity ->
                    val color = activity.findViewById<Button>(R.id.widgetCustomizeCountColor)
                    assertTrue("Applied color before recreation: ${color.text}", color.text.contains("#B8C7D2"))
                }
                scenario.recreate()
                drain()
                scenario.onActivity { activity ->
                    val color = activity.findViewById<Button>(R.id.widgetCustomizeCountColor)
                    assertTrue("Restored color after recreation: ${color.text}", color.text.contains("#B8C7D2"))
                    assertTrue(activity.findViewById<Button>(R.id.widgetCustomizeIconColor).isEnabled)
                    val frame = activity.findViewById<android.view.View>(R.id.widgetPinSetupPreviewFrame)
                    assertEquals(0xFFB8C7D2.toInt(), frame.findViewById<TextView>(R.id.widgetCount).currentTextColor)
                    color.performClick()
                }
                advanced.perform(scrollTo(), click())
                input.perform(scrollTo(), replaceText("#FFFFFF"))
                onView(withText(android.R.string.cancel)).inRoot(isDialog()).perform(click())
                scenario.onActivity { activity ->
                    assertTrue(activity.findViewById<Button>(R.id.widgetCustomizeCountColor).text.contains("#B8C7D2"))
                    activity.findViewById<Button>(R.id.widgetCustomizeCountColor).performClick()
                }
                val automatic = onView(withText(R.string.widget_customize_auto)).inRoot(isDialog())
                automatic.perform(scrollTo(), click())
                onView(withText(android.R.string.cancel)).inRoot(isDialog()).perform(click())
                scenario.onActivity { activity ->
                    val color = activity.findViewById<Button>(R.id.widgetCustomizeCountColor)
                    assertTrue(color.text.contains("#B8C7D2"))
                    color.performClick()
                }
                automatic.perform(scrollTo(), click())
                apply.perform(click())
                scenario.onActivity { activity ->
                    val color = activity.findViewById<Button>(R.id.widgetCustomizeCountColor)
                    assertTrue(color.text.contains(activity.getString(R.string.widget_customize_auto)))
                    activity.findViewById<Button>(R.id.widgetCustomizeStyles).performClick()
                }
                onView(androidx.test.espresso.matcher.ViewMatchers.withContentDescription(R.string.widget_customize_solid_color))
                    .inRoot(isDialog()).perform(scrollTo(), click())
                onView(androidx.test.espresso.matcher.ViewMatchers.withContentDescription(R.string.widget_customize_black)).inRoot(isDialog()).perform(scrollTo(), click())
                apply.perform(click())
                scenario.onActivity { activity ->
                    assertTrue(activity.findViewById<Button>(R.id.widgetCustomizeBackgroundColor).isSelected)
                    activity.findViewById<Button>(R.id.widgetCustomizeStyles).performClick()
                }
                onView(withText(android.R.string.cancel)).inRoot(isDialog()).perform(click())
                scenario.onActivity { activity ->
                    assertTrue(activity.findViewById<Button>(R.id.widgetCustomizeBackgroundColor).isSelected)
                    activity.findViewById<Button>(R.id.widgetCustomizeStyles).performClick()
                }
                onView(withTagValue(equalTo<Any>(WidgetBackground.PULSE))).inRoot(isDialog())
                    .perform(scrollTo(), click())
                scenario.onActivity { activity ->
                    assertTrue(activity.findViewById<Button>(R.id.widgetCustomizeStyles).isSelected)
                    assertTrue(activity.findViewById<TextView>(R.id.widgetPinSetupStyleSummary).text
                        .contains(activity.getString(R.string.widget_background_pulse)))
                    activity.findViewById<Button>(R.id.widgetCustomizeStyles).performClick()
                }
                onView(androidx.test.espresso.matcher.ViewMatchers.withContentDescription(R.string.widget_customize_solid_color))
                    .inRoot(isDialog()).perform(scrollTo(), click())
                onView(androidx.test.espresso.matcher.ViewMatchers.withContentDescription(R.string.widget_customize_black)).inRoot(isDialog()).perform(click())
                apply.perform(click())
                scenario.onActivity { activity ->
                    assertTrue(activity.findViewById<TextView>(R.id.widgetPinSetupStyleSummary).text.contains("#000000"))
                    activity.findViewById<android.widget.Switch>(R.id.widgetCustomizeShowName).isChecked = false
                    assertTrue(!activity.findViewById<Button>(R.id.widgetCustomizeTitleColor).isEnabled)
                    activity.findViewById<android.widget.Switch>(R.id.widgetCustomizeShowIcon).isChecked = false
                    assertTrue(!activity.findViewById<Button>(R.id.widgetCustomizeIconColor).isEnabled)
                    val frame = activity.findViewById<android.view.View>(R.id.widgetPinSetupPreviewFrame)
                    assertNull(frame.findViewById<android.view.View>(R.id.widgetTitle))
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val panel = activity.findViewById<android.view.View>(R.id.widgetCustomization)
                    val options = panel.findViewById<android.view.View>(R.id.widgetCustomizeOptions)
                    assertEquals(android.view.View.VISIBLE, options.visibility)
                    assertTrue("Customization panel must have a measured size", panel.width > 0 && options.height > 0)
                    val bitmap = android.graphics.Bitmap.createBitmap(panel.width, panel.height,
                        android.graphics.Bitmap.Config.ARGB_8888)
                    try {
                        panel.draw(android.graphics.Canvas(bitmap))
                        val file = java.io.File(context.filesDir, "layout-evidence/widget-customization/pin-controls.png")
                        file.parentFile!!.mkdirs()
                        file.outputStream().use { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        } finally {
            drain()
            repository.save(original)
        }
    }

    private fun drain() {
        val done = CountDownLatch(1)
        CountdownIo.submit({ Unit }) { done.countDown() }
        assertTrue(done.await(15, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
    }
}
