package com.santiagorodriguez.countaway.ui

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class HomeSearchInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val repository = CountdownRepository(instrumentation.targetContext)

    @Test fun searchesAndRestoresTheHomeListAfterRecreation() {
        val before = (repository.loadResult() as CountdownLoadResult.Success).events
        val events = listOf("Viaje a Roma", "Cumpleaños", "Viaje a Lima").mapIndexed { i, name ->
            CountdownEvent("search-$i", name, LocalDate.now().plusDays(10L + i), EventType.EVENT,
                createdAt = Instant.EPOCH)
        }
        repository.save(events)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                drain()
                scenario.onActivity { activity ->
                    val list = activity.findViewById<ListView>(R.id.countdownList)
                    assertEquals(3, list.count)
                    activity.findViewById<View>(R.id.homeSearchButton).performClick()
                    assertEquals(View.GONE, activity.findViewById<View>(R.id.homeBrandLogo).visibility)
                    val field = activity.findViewById<EditText>(R.id.homeSearchInput)
                    field.setText("missing")
                    assertEquals(0, list.count)
                    assertEquals(activity.getString(R.string.home_search_empty),
                        activity.findViewById<TextView>(R.id.emptyTitle).text.toString())
                    field.setText("cumpleanos")
                    assertEquals("search-1", (list.adapter.getItem(0) as CountdownEvent).id)
                }
                scenario.recreate()
                drain()
                scenario.onActivity { activity ->
                    val list = activity.findViewById<ListView>(R.id.countdownList)
                    assertEquals("cumpleanos", activity.findViewById<EditText>(R.id.homeSearchInput).text.toString())
                    assertEquals(1, list.count)
                    activity.findViewById<View>(R.id.homeSearchClear).performClick()
                    assertEquals(3, list.count)
                    activity.findViewById<View>(R.id.homeSearchClose).performClick()
                    assertEquals(View.GONE, activity.findViewById<View>(R.id.homeSearchRow).visibility)
                    assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.homeBrandLogo).visibility)
                    assertEquals(3, list.count)
                }
            }
        } finally {
            repository.save(before)
            drain()
        }
    }

    @Test fun calendarSharesSearchAndKeepsSelectedDateOnRecreation() {
        val before = (repository.loadResult() as CountdownLoadResult.Success).events
        val today = LocalDate.now()
        val target = today.withDayOfMonth(if (today.dayOfMonth == 1) 2 else 1)
        val events = listOf("Roma", "Lima").map {
            CountdownEvent(it, it, target, EventType.EVENT, createdAt = Instant.EPOCH)
        }
        repository.save(events)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                drain()
                scenario.onActivity {
                    it.findViewById<View>(R.id.viewCalendar).performClick()
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity {
                    val agenda = it.findViewById<ListView>(R.id.monthAgenda)
                    agenda.findViewWithTag<View>(target.toString()).performClick()
                    assertEquals(3, agenda.count) // Month header plus both events.
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity {
                    val agenda = it.findViewById<ListView>(R.id.monthAgenda)
                    assertTrue(agenda.findViewWithTag<View>(target.toString()).isSelected)
                    val root = it.findViewById<View>(R.id.mainRoot)
                    val image = android.graphics.Bitmap.createBitmap(root.width, root.height,
                        android.graphics.Bitmap.Config.ARGB_8888)
                    try {
                        root.draw(android.graphics.Canvas(image))
                        val output = java.io.File(it.filesDir, "layout-evidence/home-month.png")
                        output.parentFile!!.mkdirs()
                        output.outputStream().use { stream ->
                            assertTrue(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream))
                        }
                    } finally {
                        image.recycle()
                    }
                    it.findViewById<View>(R.id.homeSearchButton).performClick()
                    it.findViewById<EditText>(R.id.homeSearchInput).setText("Roma")
                    assertEquals(2, agenda.count)
                }
                scenario.recreate()
                drain()
                scenario.onActivity {
                    val agenda = it.findViewById<ListView>(R.id.monthAgenda)
                    assertEquals(View.VISIBLE, agenda.visibility)
                    assertEquals(2, agenda.count)
                    it.findViewById<View>(R.id.viewList).performClick()
                    assertEquals(1, it.findViewById<ListView>(R.id.countdownList).count)
                }
            }
        } finally {
            repository.save(before)
            drain()
        }
    }

    @Test fun calendarFeedbackDistinguishesAdjacentDatesAndKeepsSelection() {
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val list = ListView(context)
            val date = LocalDate.of(2026, 12, 15)
            val state = android.os.Bundle().apply { putString("calendar_day", date.toString()) }
            val calendar = HomeCalendar(list, state, {}, {})
            var opened = false
            val root = list.adapter.getView(0, null, list)
            fun find(label: String, view: View = root): TextView? {
                if (view is TextView && view.text.toString() == label) return view
                if (view is ViewGroup) for (i in 0 until view.childCount) {
                    find(label, view.getChildAt(i))?.let { return it }
                }
                return null
            }
            fun message(id: Int) {
                assertNotNull(context.getString(id), find(context.getString(id)))
                assertEquals(date, calendar.date)
            }
            calendar.show(emptyList(), date, true, R.string.org_empty) { opened = true }
            message(R.string.home_search_empty)
            val event = CountdownEvent("a", "A", LocalDate.of(2026, 11, 30), EventType.EVENT,
                createdAt = Instant.EPOCH)
            calendar.show(listOf(event), date)
            message(R.string.month_search_elsewhere)
            requireNotNull(find(context.getString(R.string.month_list))).performClick()
            assertTrue(opened)
            calendar.show(listOf(event.copy(date = date.plusDays(1))), date)
            message(R.string.month_search_day)
            calendar.show(emptyList(), date, false)
            message(R.string.org_empty)
        }
    }

    @Test fun untaggedFilterIsCompactAndClearsInOneTap() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            drain()
            scenario.onActivity { activity ->
                val controls = listOf(R.id.languageButton, R.id.themeButton, R.id.homeSearchButton,
                    R.id.aboutButton, R.id.viewList, R.id.viewCalendar, R.id.homeFilter)
                for (id in controls) {
                    val control = activity.findViewById<View>(id)
                    assertFalse(control.tooltipText.isNullOrBlank())
                    assertFalse(control.contentDescription.isNullOrBlank())
                }
                val list = activity.findViewById<View>(R.id.viewList)
                val month = activity.findViewById<View>(R.id.viewCalendar)
                val filter = activity.findViewById<View>(R.id.homeFilter)
                assertTrue(list.isSelected)
                assertTrue(kotlin.math.abs(list.width - month.width) <= 1)
                assertTrue(kotlin.math.abs(list.width - filter.width) <= 1)
                filter.performClick()
            }
            onView(withText(R.string.org_untagged)).inRoot(isDialog()).perform(click())
            drain()
            scenario.onActivity {
                val scope = it.findViewById<TextView>(R.id.homeScope)
                assertEquals(View.VISIBLE, scope.visibility)
                assertEquals(it.getString(R.string.org_untagged), scope.text.toString())
                assertNotNull(scope.compoundDrawablesRelative[2])
                assertTrue(scope.width < it.findViewById<View>(R.id.homeActions).width)
                assertTrue(scope.height >= (48 * it.resources.displayMetrics.density).toInt())
                assertTrue(it.findViewById<View>(R.id.homeFilterDot).isShown)
                it.findViewById<View>(R.id.viewCalendar).performClick()
                assertEquals(it.getString(R.string.month_calendar),
                    it.findViewById<TextView>(R.id.homeScopeTitle).text.toString())
                scope.performClick()
                assertFalse(it.findViewById<View>(R.id.homeFilterDot).isShown)
                assertEquals(View.GONE, scope.visibility)
            }
        }
    }

    @Test fun monthJumpKeepsTheDayOrUsesTheLastValidDay() {
        val start = LocalDate.of(2026, 12, 31)
        assertEquals(LocalDate.of(2024, 2, 29), monthTarget(start, YearMonth.of(2024, 2)))
        assertEquals(LocalDate.of(1900, 2, 28), monthTarget(start, YearMonth.of(1900, 2)))
        assertEquals(LocalDate.of(2100, 12, 31), monthTarget(start, YearMonth.of(2100, 12)))
        assertEquals(LocalDate.of(2000, 3, 14), monthTarget(start.withDayOfMonth(14), YearMonth.of(2000, 3)))
    }

    @Test fun palettePreservesExistingColorsAndPreviewsPresetAndReset() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            drain()
            scenario.onActivity { activity ->
                val changes = mutableListOf<String?>()
                val palette = TagPalette(activity, "#ABCDEF") { changes.add(it) }
                assertEquals("#ABCDEF", palette.selection)
                fun find(root: View, label: String): View? {
                    if (root.contentDescription == label || (root as? TextView)?.text == label) return root
                    if (root is ViewGroup) for (i in 0 until root.childCount) {
                        find(root.getChildAt(i), label)?.let { return it }
                    }
                    return null
                }
                val blue = checkNotNull(find(palette, activity.getString(R.string.widget_color_sky_blue)))
                blue.performClick()
                assertTrue(blue.isSelected)
                assertEquals("#A6D0FF", palette.selection)
                checkNotNull(find(palette, activity.getString(R.string.org_default))).performClick()
                assertFalse(blue.isSelected)
                assertNull(palette.selection)
                assertEquals(listOf("#ABCDEF", "#A6D0FF", null), changes)
            }
        }
    }

    private fun drain() {
        val done = CountDownLatch(1)
        CountdownIo.submit({ Unit }) { done.countDown() }
        assertTrue(done.await(15, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
    }
}
