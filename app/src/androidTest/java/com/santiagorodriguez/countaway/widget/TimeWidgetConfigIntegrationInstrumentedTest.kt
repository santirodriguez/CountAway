package com.santiagorodriguez.countaway.widget

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.widget.Button
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withTagValue
import org.hamcrest.CoreMatchers.equalTo
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

/** The time provider has its own fixed-event configuration and saves one bound instance. */
class TimeWidgetConfigIntegrationInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val repository = CountdownRepository(app)

    @Test fun timedPickerFiltersDateOnlyAndPersistsAcrossActivityRecreation() {
        val before = (repository.loadResult() as CountdownLoadResult.Success).events
        val host = AppWidgetHost(app, 1_240_057)
        val manager = AppWidgetManager.getInstance(app)
        val preferences = WidgetPreferences(app)
        val userId = shell("am get-current-user").toInt()
        var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        try {
            assertTrue(shell("appwidget grantbind --package ${app.packageName} --user $userId").isBlank())
            host.deleteHost()
            widgetId = host.allocateAppWidgetId()
            assertTrue(manager.bindAppWidgetIdIfAllowed(widgetId,
                ComponentName(app, TimeWidgetProvider::class.java), Bundle().apply {
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 240)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180)
                }))
            val zone = ZoneId.of("America/Argentina/Buenos_Aires")
            val timed = CountdownEvent(
                id = "time-config-" + UUID.randomUUID(), title = "Timed option",
                date = LocalDate.now(zone).plusDays(4),
                type = EventType.EVENT, createdAt = Instant.now(),
                eventTime = LocalTime.of(16, 30), eventZone = zone,
            )
            val dateOnly = CountdownEvent(
                id = "date-config-" + UUID.randomUUID(), title = "Date-only option",
                date = LocalDate.now(zone).plusDays(3),
                type = EventType.EVENT, createdAt = Instant.now(),
            )
            repository.save(before + timed + dateOnly)
            ActivityScenario.launch<TimeWidgetConfigActivity>(
                Intent(app, TimeWidgetConfigActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            ).use { scenario ->
                drain()
                scenario.onActivity { activity ->
                    val list = activity.findViewById<ListView>(R.id.widgetEventList)
                    // Bound time widget: header, exactly one timed option, footer.
                    // This test's fixture must not leak into other instrumentation cases.
                    assertEquals(3, list.count)
                    assertTrue(list.adapter.getItem(1).toString().contains("Timed option"))
                    assertFalse(list.adapter.getItem(1).toString().contains("Date-only option"))
                    list.performItemClick(list.getChildAt(1 - list.firstVisiblePosition),
                        1, list.adapter.getItemId(1))
                    assertTrue(activity.findViewById<Button>(R.id.widgetSaveButton).isEnabled)
                    val options = activity.findViewById<android.view.View>(R.id.widgetCustomizeOptions)
                    assertEquals(android.view.View.GONE, options.visibility)
                    activity.findViewById<android.view.View>(R.id.widgetCustomizeToggle).performClick()
                    assertEquals(android.view.View.VISIBLE, options.visibility)
                    activity.findViewById<Spinner>(R.id.widgetAppearanceSpinner).setSelection(
                        WidgetAppearance.entries.indexOf(WidgetAppearance.DARK))
                    activity.findViewById<Button>(R.id.widgetCustomizeStyles).performClick()
                }
                onView(withTagValue(equalTo<Any>(WidgetBackground.MONOGRAM))).inRoot(isDialog())
                    .perform(scrollTo(), click())
                scenario.onActivity { activity ->
                    assertEquals(
                        activity.getString(R.string.widget_style_summary,
                            activity.getString(R.string.widget_background_six),
                            activity.getString(R.string.widget_appearance_dark)),
                        activity.findViewById<TextView>(R.id.widgetStyleSummary).text.toString(),
                    )
                }
                scenario.onActivity { activity ->
                    val list = activity.findViewById<ListView>(R.id.widgetEventList)
                    list.setSelection(list.count - 1)
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    activity.findViewById<android.widget.Switch>(R.id.widgetCustomizeShowName).isChecked = false
                    activity.findViewById<android.widget.Switch>(R.id.widgetCustomizeShowIcon).isChecked = false
                }
                scenario.recreate()
                drain()
                scenario.onActivity { activity ->
                    val list = activity.findViewById<ListView>(R.id.widgetEventList)
                    list.setSelection(list.count - 1)
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val list = activity.findViewById<ListView>(R.id.widgetEventList)
                    assertEquals(1, list.checkedItemPosition)
                    assertEquals(WidgetAppearance.entries.indexOf(WidgetAppearance.DARK),
                        activity.findViewById<Spinner>(R.id.widgetAppearanceSpinner).selectedItemPosition)
                    assertTrue(activity.findViewById<Button>(R.id.widgetCustomizeStyles).text
                        .contains(activity.getString(R.string.widget_background_six)))
                    assertTrue(activity.findViewById<Button>(R.id.widgetSaveButton).isEnabled)
                    val frame = activity.findViewById<android.widget.FrameLayout>(R.id.widgetPreviewFrame)
                    assertNull(frame.findViewById<android.view.View>(R.id.timeWidgetTitle))
                    assertFalse(activity.findViewById<android.widget.Switch>(R.id.widgetCustomizeShowName).isChecked)
                    assertFalse(activity.findViewById<android.widget.Switch>(R.id.widgetCustomizeShowIcon).isChecked)
                    val density = activity.resources.displayMetrics.density
                    assertTrue(kotlin.math.abs((240 * density).toInt() - frame.layoutParams.width) <= 1)
                    assertTrue(kotlin.math.abs((180 * density).toInt() - frame.layoutParams.height) <= 1)
                    assertEquals(frame.scaleX, frame.scaleY, 0.0001f)
                    val bitmap = android.graphics.Bitmap.createBitmap(frame.width, frame.height,
                        android.graphics.Bitmap.Config.ARGB_8888)
                    frame.draw(android.graphics.Canvas(bitmap))
                    val file = java.io.File(activity.filesDir, "layout-evidence/p3d-time-config-preview.png")
                    file.parentFile!!.mkdirs()
                    file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                    activity.findViewById<Button>(R.id.widgetSaveButton).performClick()
                }
            }
            drain()
            val stored = requireNotNull(preferences.get(widgetId))
            assertEquals(timed.id, stored.eventId)
            assertEquals(WidgetEventSelection.FIXED, stored.eventSelection)
            assertEquals(WidgetBackground.MONOGRAM, stored.background)
            assertEquals(WidgetAppearance.DARK, stored.appearance)
            assertEquals(WidgetCustomization(showIcon = false, showTitle = false), stored.customization)
        } finally {
            runCatching { host.stopListening() }
            runCatching { host.deleteHost() }
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) preferences.remove(widgetId)
            repository.save(before)
            drain()
            shell("appwidget revokebind --package ${app.packageName} --user $userId")
        }
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(command)
        ).use { it.readBytes().toString(Charsets.UTF_8).trim() }

    private fun drain() {
        val done = CountDownLatch(1)
        CountdownIo.submit({ Unit }) { done.countDown() }
        assertTrue(done.await(15, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
    }
}
