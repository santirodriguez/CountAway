package com.santiagorodriguez.countaway.widget

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.data.CountdownStorageCodec
import com.santiagorodriguez.countaway.model.CountdownDocument
import com.santiagorodriguez.countaway.model.EventTag
import com.santiagorodriguez.countaway.ui.EditorActivity
import com.santiagorodriguez.countaway.ui.MainActivity
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.model.CompletedInterval
import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountUpProgress
import com.santiagorodriguez.countaway.model.ReminderOption
import com.santiagorodriguez.countaway.model.RepeatRule
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import com.santiagorodriguez.countaway.ui.IsolatedStoreScreenshot
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test

/** Compiled against both versions so the fixture uses the original provider and storage code. */
class WidgetUpgradeInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val host = AppWidgetHost(app, 1_209_001)
    private val manager = AppWidgetManager.getInstance(app)
    private val repository = CountdownRepository(app)
    private val preferences = WidgetPreferences(app)
    private val fixture = app.getSharedPreferences("widget_upgrade_fixture", Context.MODE_PRIVATE)
    private val zone = ZoneId.systemDefault()

    private data class Slot(
        val name: String,
        val eventId: String?,
        val appearance: WidgetAppearance,
        val background: WidgetBackground,
        val format: TimeWidgetFormat = TimeWidgetFormat.LEGACY,
        val timed: Boolean = false,
        val label: String,
        val width: Int = 240,
        val height: Int = 160,
        val style: WidgetCustomization = WidgetCustomization.DEFAULT,
    ) {
        val selection = if (eventId == null) WidgetEventSelection.NEXT else WidgetEventSelection.FIXED
    }

    private val slots = listOf(
        Slot("fixed", "elapsed", WidgetAppearance.DARK, WidgetBackground.MONOGRAM, label = "Membership", width = 90, height = 90),
        Slot("count-only", "trip", WidgetAppearance.DARK, WidgetBackground.HORIZON, label = "",
            style = WidgetCustomization(solidRgb = 0, countRgb = 0x83E5DE, showTitle = false, showIcon = false)),
        Slot("next", null, WidgetAppearance.LIGHT, WidgetBackground.HORIZON, label = "Train trip", width = 180, height = 50),
        Slot("days-hours", "trip", WidgetAppearance.DARK, WidgetBackground.HORIZON, TimeWidgetFormat.DAYS_HOURS, true, "Train trip"),
        Slot("hours", "trip", WidgetAppearance.LIGHT, WidgetBackground.SUNSET, TimeWidgetFormat.HOURS, true, "Train trip"),
        Slot("full", "elapsed", WidgetAppearance.SYSTEM, WidgetBackground.MONOGRAM, TimeWidgetFormat.FULL_COUNTER, true, "Membership"),
    )

    private val tag = EventTag("family", "Familia", "#008C85")
    private val upcoming = UpcomingStyle(filter = tag.id, appearance = WidgetAppearance.DARK,
        background = WidgetBackground.CLASSIC, layout = UpcomingOptions(UpcomingDesign.AGENDA, header = false, date = true))

    @Test
    @IsolatedStoreScreenshot
    fun preserveBoundWidgetsAcrossPackageReplacement() {
        val stage = InstrumentationRegistry.getArguments().getString("widgetUpgradeStage")
        assumeNotNull(stage)
        check(stage == "before" || stage == "after")
        val user = shell("am get-current-user").toInt()
        val ids = if (stage == "before") {
            assertEquals("", shell("appwidget grantbind --package ${app.packageName} --user $user"))
            val today = LocalDate.now(zone)
            assertTrue(fixture.edit().putString("anchor", today.toString()).commit())
            repository.importPayload(CountdownStorageCodec.encode(upgradeDocument(today)))
            val upcomingId = host.allocateAppWidgetId()
            val options = Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 240)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 240)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 160)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 160)
            }
            assertTrue(manager.bindAppWidgetIdIfAllowed(upcomingId,
                ComponentName(app, UpcomingProvider::class.java), options))
            assertTrue(UpcomingProvider.preferences(app).edit()
                .putString(upcomingId.toString(), upcoming.encode()).commit())
            assertTrue(fixture.edit().putInt("upcoming", upcomingId).commit())
            slots.map { slot ->
                val id = host.allocateAppWidgetId()
                val options = Bundle().apply {
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, slot.width)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, slot.width)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, slot.height)
                    putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, slot.height)
                }
                assertTrue("Binding ${slot.name}", manager.bindAppWidgetIdIfAllowed(id, provider(slot), options))
                preferences.save(id, slot.eventId, slot.appearance, slot.background, slot.selection, slot.format, slot.style)
                assertTrue(fixture.edit().putInt(slot.name, id).commit())
                id
            }
        } else slots.map { fixture.getInt(it.name, AppWidgetManager.INVALID_APPWIDGET_ID) }

        val evidence = File(app.filesDir, "widget-upgrade/$stage").apply { mkdirs() }
        try {
            val saved = (repository.loadResult() as CountdownLoadResult.Success).document
            val anchor = LocalDate.parse(requireNotNull(fixture.getString("anchor", null)))
            val expected = upgradeDocument(anchor)
            assertEquals(expected.tags, saved.tags)
            assertEquals(expected.events.size, saved.events.size)
            assertEquals(expected.events.associateBy { it.id }, saved.events.associateBy { it.id })
            instrumentation.runOnMainSync { host.startListening() }
            slots.zip(ids).forEach { (slot, id) ->
                assertTrue("Widget ID for ${slot.name} survives", id != AppWidgetManager.INVALID_APPWIDGET_ID)
                assertTrue(id in manager.getAppWidgetIds(provider(slot)))
                val config = requireNotNull(preferences.get(id))
                assertEquals(slot.eventId, config.eventId)
                assertEquals(slot.appearance, config.appearance)
                assertEquals(slot.background, config.background)
                assertEquals(slot.selection, config.eventSelection)
                assertEquals(slot.format, config.timeFormat)
                assertEquals(slot.style, config.customization)
                val info = requireNotNull(manager.getAppWidgetInfo(id))
                val options = manager.getAppWidgetOptions(id)
                assertEquals(slot.width, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH))
                assertEquals(slot.height, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))
                lateinit var view: View
                val rootId = if (slot.timed) R.id.timeWidgetRoot else R.id.widgetRoot
                val titleId = if (slot.timed) R.id.timeWidgetTitle else R.id.widgetTitle
                instrumentation.runOnMainSync {
                    view = host.createView(app, id, info)
                }
                // On the after side, require the provider's package-replacement
                // refresh or the host's persisted view to render without a manual update.
                if (stage == "before") {
                    if (slot.timed) TimeWidgetProvider.updateWidget(app, manager, id)
                    else CountdownWidgetProvider.updateWidget(app, manager, id)
                }
                if (slot.style.countOnly) {
                    awaitCounter(view)
                } else awaitTitle(view, titleId, slot.label)
                instrumentation.runOnMainSync {
                    val density = app.resources.displayMetrics.density
                    val w = (slot.width * density).roundToInt()
                    val h = (slot.height * density).roundToInt()
                    view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                    view.layout(0, 0, w, h)
                    assertTrue("Widget opens its event", view.findViewById<View>(rootId).isClickable)
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    try {
                        view.draw(Canvas(bitmap))
                        File(evidence, "${slot.name}.png").outputStream().use {
                            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                    } finally { bitmap.recycle() }
                }
                File(evidence, "widgets.txt").appendText(
                    "${slot.name} id=$id event=${config.eventId} selection=${config.eventSelection} " +
                        "appearance=${config.appearance} background=${config.background} format=${config.timeFormat} " +
                        "size=${slot.width}x${slot.height} locale=${app.resources.configuration.locales[0]} " +
                        "fontScale=${app.resources.configuration.fontScale}\n")
            }
            checkUpcoming(requireNotNull(stage), evidence)
        } finally {
            instrumentation.runOnMainSync { host.stopListening() }
            if (stage == "after") {
                host.deleteHost()
                ids.filter { it != AppWidgetManager.INVALID_APPWIDGET_ID }.forEach(preferences::remove)
                UpcomingProvider.preferences(app).edit().remove(fixture.getInt("upcoming", 0).toString()).commit()
                fixture.edit().clear().commit()
                repository.importPayload(CountdownStorageCodec.encode(emptyList<CountdownEvent>()))
                shell("appwidget revokebind --package ${app.packageName} --user $user")
            }
        }
    }

    private fun checkUpcoming(stage: String, evidence: File) {
        val id = fixture.getInt("upcoming", AppWidgetManager.INVALID_APPWIDGET_ID)
        assertTrue(UpcomingProvider.owns(app, id))
        assertEquals(upcoming, UpcomingProvider.style(app, id))
        val options = manager.getAppWidgetOptions(id)
        assertEquals(240, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH))
        assertEquals(160, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))
        lateinit var view: View
        instrumentation.runOnMainSync {
            view = host.createView(app, id, requireNotNull(manager.getAppWidgetInfo(id)))
        }
        if (stage == "before") UpcomingProvider.refresh(app, CountdownTime.snapshot())
        // An unfiltered list would start with the earlier train trip.
        awaitTitle(view, R.id.upcomingTitle, "Anniversary")
        instrumentation.runOnMainSync {
            val density = app.resources.displayMetrics.density
            val w = (240 * density).roundToInt()
            val h = (160 * density).roundToInt()
            view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, w, h)
            assertEquals(1, view.findViewById<android.view.ViewGroup>(R.id.upcomingRows).childCount)
            assertTrue(view.findViewById<View>(R.id.upcomingRow).isClickable)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
                File(evidence, "upcoming.png").outputStream().use {
                    assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally { bitmap.recycle() }
        }
        // Bring the app to the foreground only after checking the replacement render.
        ActivityScenario.launch(MainActivity::class.java).use {
            val monitor = instrumentation.addMonitor(EditorActivity::class.java.name, null, false)
            try {
                instrumentation.runOnMainSync {
                    assertTrue(view.findViewById<View>(R.id.upcomingRow).performClick())
                }
                val editor = requireNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 5000L)) {
                    "Upcoming did not open the event editor"
                }
                instrumentation.runOnMainSync {
                    try {
                        assertEquals("repeat", editor.intent.getStringExtra(EditorActivity.EXTRA_EVENT_ID))
                    } finally { editor.finish() }
                }
            } finally { instrumentation.removeMonitor(monitor) }
        }
        File(evidence, "widgets.txt").appendText("upcoming id=$id filter=${tag.id} destination=repeat\n")
    }

    private fun upgradeDocument(anchor: LocalDate) = CountdownDocument(listOf(
        event("trip", "Train trip", anchor.plusDays(3), CountMode.COUNT_DOWN),
        event("elapsed", "Membership", anchor.minusDays(12), CountMode.COUNT_UP),
        CountdownEvent("repeat", "Anniversary", anchor.plusDays(30), EventType.EVENT,
            createdAt = Instant.EPOCH, repeatRule = RepeatRule.YEARLY, reminder = ReminderOption.ONE_DAY,
            tagIds = setOf(tag.id), note = "Privado · 東京"),
        CountdownEvent("goal", "Practice", anchor.minusDays(4), EventType.EVENT,
            createdAt = Instant.EPOCH, countMode = CountMode.COUNT_UP,
            progress = CountUpProgress(30, true, listOf(CompletedInterval(anchor.minusDays(12), anchor.minusDays(4))))),
    ), listOf(tag))

    private fun awaitCounter(view: View) {
        val deadline = SystemClock.uptimeMillis() + 10_000L
        do {
            var rendered = false
            instrumentation.runOnMainSync {
                val count = view.findViewById<TextView>(R.id.widgetCount)
                rendered = count != null && count.text.any { it.isDigit() } &&
                    view.findViewById<View>(R.id.widgetTitle) == null
            }
            if (rendered) return
            SystemClock.sleep(125)
        } while (SystemClock.uptimeMillis() < deadline)
        fail("Missing count-only widget content")
    }

    private fun awaitTitle(view: View, id: Int, expected: String) {
        val deadline = SystemClock.uptimeMillis() + 10_000L
        var title: String? = null
        do {
            instrumentation.runOnMainSync {
                title = view.findViewById<TextView>(id)?.text?.toString()
            }
            if (title?.replace(Regex("[\\s\\u00ad]+"), "") == expected.replace(" ", "")) return
            SystemClock.sleep(125)
        } while (SystemClock.uptimeMillis() < deadline)
        assertEquals("Bound widget content", expected, title)
    }

    private fun provider(slot: Slot): ComponentName = ComponentName(app,
        if (slot.timed) TimeWidgetProvider::class.java else CountdownWidgetProvider::class.java)

    private fun event(id: String, title: String, date: LocalDate, mode: CountMode) =
        CountdownEvent(id, title, date, EventType.EVENT, createdAt = Instant.EPOCH,
            eventTime = LocalTime.NOON, eventZone = zone, countMode = mode)

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)
    ).use { it.readBytes().toString(Charsets.UTF_8).trim() }
}
