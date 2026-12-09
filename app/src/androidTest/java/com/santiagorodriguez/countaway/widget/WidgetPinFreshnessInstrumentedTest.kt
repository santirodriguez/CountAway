package com.santiagorodriguez.countaway.widget

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.RadioGroup
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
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
                    val family = it.findViewById<RadioGroup>(R.id.widgetPinSetupFamily)
                    assertEquals(R.id.widgetPinSetupDays, family.checkedRadioButtonId)
                    assertEquals(R.id.widgetPinSetupDays, family.getChildAt(0).id)
                    assertTrue(it.findViewById<Button>(R.id.widgetPinSetupAddButton).isEnabled)
                    family.check(R.id.widgetPinSetupCounter)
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
                    assertEquals(R.id.widgetPinSetupCounter,
                        it.findViewById<RadioGroup>(R.id.widgetPinSetupFamily).checkedRadioButtonId)
                    assertEquals(R.id.widgetPinSetupTime,
                        it.findViewById<RadioGroup>(R.id.widgetPinSetupFamily).getChildAt(0).id)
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

    private fun drain() {
        val done = CountDownLatch(1)
        CountdownIo.submit({ Unit }) { done.countDown() }
        assertTrue(done.await(15, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
    }
}
