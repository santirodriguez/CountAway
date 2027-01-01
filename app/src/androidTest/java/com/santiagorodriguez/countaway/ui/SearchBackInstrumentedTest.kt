package com.santiagorodriguez.countaway.ui

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withId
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SearchBackInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val repository = CountdownRepository(instrumentation.targetContext)

    private val events = listOf("Trip To Paris", "Exam Math").mapIndexed { i, title ->
        CountdownEvent("back-$i", title, LocalDate.now().plusDays(10L + i), EventType.EVENT,
            createdAt = Instant.EPOCH)
    }
    private lateinit var before: List<CountdownEvent>

    @Before fun seed() {
        before = (repository.loadResult() as CountdownLoadResult.Success).events
        repository.save(events)
    }

    @After fun restore() {
        if (::before.isInitialized) repository.save(before)
        drain()
    }

    @Test fun noMatchesThenSystemBackRestoresVisibleHome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            drain()
            assertHome(scenario)
            // Ten system Back cycles, then the explicit close affordance.
            for (cycle in 0..10) {
                openEmptySearch(scenario, hideKeyboard = cycle % 2 == 1)
                if (cycle == 4) {
                    scenario.recreate()
                    drain()
                }
                await(scenario, "no matches, cycle $cycle") { activity ->
                    val title = activity.findViewById<TextView>(R.id.emptyTitle)
                    activity.hasWindowFocus() && title.isShown && title.height > 0 &&
                        title.text.toString() == activity.getString(R.string.home_search_empty)
                }
                if (cycle == 1) capture(scenario, "empty")
                if (cycle == 10) {
                    Espresso.onView(withId(R.id.homeSearchClose)).perform(click())
                } else {
                    // Establish the intended state before Back, even across recreation.
                    val keyboard = cycle % 2 == 0
                    if (cycle == 4) Espresso.onView(withId(R.id.homeSearchInput)).perform(click())
                    awaitKeyboard(scenario, keyboard, "cycle $cycle")
                    instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                    if (keyboard) {
                        await(scenario, "keyboard dismissed without losing the query") {
                            !it.imeVisible() && it.findViewById<View>(R.id.homeSearchRow).isShown &&
                                it.findViewById<EditText>(R.id.homeSearchInput).text.toString() == "zzz_none"
                        }
                        awaitKeyboard(scenario, false, "after first Back, cycle $cycle")
                        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                    }
                }
                assertHome(scenario)
                if (cycle == 1) capture(scenario, "restored")
            }
        }
        assertEquals(events, (repository.loadResult() as CountdownLoadResult.Success).events)
    }

    @Suppress("DEPRECATION")
    @Test fun legacyBackAlsoClosesSearchOnModernAndroid() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            drain()
            openEmptySearch(scenario)
            // A compatibility caller can still enter the Activity method on API 33+.
            scenario.onActivity { it.onBackPressed() }
            assertHome(scenario)
        }
    }

    @Test fun backPreservesScopeAndExitsArchiveOnlyOnTheNextPress() {
        repository.save(listOf(events.first(), events.last().copy(archived = true)))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            drain()
            for ((label, event) in listOf(R.string.org_untagged to events.first(),
                    R.string.org_archived to events.last())) {
                Espresso.onView(withId(R.id.homeFilter)).perform(click())
                Espresso.onView(withText(label)).inRoot(isDialog()).perform(click())
                openEmptySearch(scenario)
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                await(scenario, "scope retained") { activity ->
                    val scope = activity.findViewById<TextView>(R.id.homeScope)
                    val list = activity.findViewById<ListView>(R.id.countdownList)
                    scope.isShown && scope.text.toString() == activity.getString(label) &&
                        list.isShown && list.childCount == 1 && list.count == 1 &&
                        (list.getItemAtPosition(0) as CountdownEvent).id == event.id &&
                        activity.findViewById<View>(R.id.homeSearchButton).isShown
                }
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            await(scenario, "archive closed") { activity ->
                val list = activity.findViewById<ListView>(R.id.countdownList)
                !activity.findViewById<View>(R.id.homeScope).isShown && list.count == 1 &&
                    (list.getItemAtPosition(0) as CountdownEvent).id == events.first().id
            }
        }
    }

    @Test fun archivedMatchesRequireOptInAndBackRestoresTheOriginalSearch() {
        repository.save(listOf(events.first(), events.last().copy(title = "Ola", archived = true, note = "private")))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            drain()
            for (month in listOf(false, true)) {
                if (month) Espresso.onView(withId(R.id.viewCalendar)).perform(click())
                Espresso.onView(withId(R.id.homeSearchButton)).perform(readyTap("open-search", traceTouch = true))
                val field = Espresso.onView(withId(R.id.homeSearchInput))
                field.perform(replaceText("private"))
                scenario.onActivity { assertFalse(it.findViewById<View>(R.id.searchArchived).isShown) }
                field.perform(replaceText("ola"))
                awaitKeyboard(scenario, true, "archive shortcut")
                await(scenario, "archive action entirely above the keyboard") {
                    val button = it.findViewById<TextView>(R.id.searchArchived)
                    val visible = android.graphics.Rect()
                    val frame = android.graphics.Rect()
                    it.window.decorView.getWindowVisibleDisplayFrame(frame)
                    val xy = IntArray(2)
                    button.getLocationOnScreen(xy)
                    it.hasWindowFocus() && button.isShown && button.isLaidOut && !button.isLayoutRequested &&
                        button.getGlobalVisibleRect(visible) && visible.height() == button.height &&
                        visible.width() == button.width && xy[1] + button.height <= frame.bottom &&
                        button.text.toString() == it.getString(R.string.org_search_archived, 1) &&
                        it.imeVisible()
                }
                capture(scenario, if (month) "archive-month" else "archive-list")
                Espresso.onView(withId(R.id.searchArchived)).perform(click())
                await(scenario, "compact archive toolbar") {
                    val row = it.findViewById<View>(R.id.homeScopeRow)
                    !it.imeVisible() && row.isShown && row.isLaidOut &&
                        it.findViewById<View>(R.id.homeFilterSlot).parent === row &&
                        !it.findViewById<View>(R.id.homeNavigation).isShown &&
                        it.findViewById<ListView>(R.id.countdownList).childCount == 1
                }
                if (!month) capture(scenario, "archive-result")
                scenario.recreate()
                await(scenario, "archive after recreation") {
                    val list = it.findViewById<ListView>(R.id.countdownList)
                    it.hasWindowFocus() && list.isShown && list.count == 1 &&
                        (list.getItemAtPosition(0) as CountdownEvent).archived
                }
                scenario.onActivity { it.findViewById<EditText>(R.id.homeSearchInput).setText("changed") }
                hideKeyboardForSetup(scenario)
                if (month) Espresso.onView(withId(R.id.homeSearchClose)).perform(click())
                else instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                await(scenario, "original query and view") {
                    it.findViewById<EditText>(R.id.homeSearchInput).text.toString() == "ola" &&
                        it.findViewById<View>(R.id.searchArchived).isShown &&
                        it.findViewById<View>(if (month) R.id.viewCalendar else R.id.viewList).isSelected
                }
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                await(scenario, "original home") {
                    it.findViewById<View>(R.id.homeSearchButton).isShown &&
                        it.findViewById<View>(if (month) R.id.monthAgenda else R.id.countdownList).isShown
                }
            }
        }
    }

    @Test fun backRestoresSelectedCalendarDay() {
        val today = LocalDate.now()
        val selected = today.withDayOfMonth(if (today.dayOfMonth == 1) 2 else 1)
        repository.save(events.map { it.copy(date = selected) })
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            drain()
            // Home disables the tabs until its asynchronous load completes.
            await(scenario, "calendar tab available") { activity ->
                val list = activity.findViewById<ListView>(R.id.countdownList)
                activity.hasWindowFocus() && list.isShown && list.count == events.size &&
                    activity.findViewById<View>(R.id.viewCalendar).isEnabled
            }
            Espresso.onView(withId(R.id.viewCalendar)).perform(readyTap("calendar-tab", traceTouch = true))
            // The agenda header can attach after the calendar tab click returns.
            await(scenario, "calendar cell $selected ready") { activity ->
                val agenda = activity.findViewById<ListView>(R.id.monthAgenda)
                val cell = agenda.findViewWithTag<View>(selected.toString())
                if (!activity.hasWindowFocus() || cell == null || !cell.isShown || !cell.isEnabled ||
                    !cell.isClickable || !cell.isLaidOut || !cell.getGlobalVisibleRect(android.graphics.Rect())
                ) return@await false
                assertTrue("Select $selected", cell.performClick())
                true
            }
            fun selectedDayVisible(activity: MainActivity): Boolean {
                val agenda = activity.findViewById<ListView>(R.id.monthAgenda)
                return agenda.isShown && agenda.count == events.size + 1 &&
                    agenda.findViewWithTag<View>(selected.toString())?.isSelected == true &&
                    activity.findViewById<View>(R.id.homeSearchButton).isShown
            }
            await(scenario, "calendar day $selected selected", ::selectedDayVisible)
            openEmptySearch(scenario)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            await(scenario, "calendar day $selected restored", ::selectedDayVisible)
        }
    }

    @Test fun backAfterRotationKeepsTheOriginalScrollAnchor() {
        val rows = (0..29).map { i ->
            events.first().copy(id = "scroll-$i", date = LocalDate.now().plusDays(1L + i))
        }
        repository.save(rows)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            drain()
            scenario.onActivity { it.findViewById<ListView>(R.id.countdownList).setSelectionFromTop(12, 0) }
            await(scenario, "initial scroll") {
                it.findViewById<ListView>(R.id.countdownList).firstVisiblePosition == 12
            }
            openEmptySearch(scenario)
            scenario.onActivity {
                it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            await(scenario, "landscape search") {
                it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE &&
                    it.findViewById<EditText>(R.id.homeSearchInput).text.toString() == "zzz_none" &&
                    it.findViewById<View>(R.id.emptyTitle).isShown
            }
            // Rotation can post a deferred IME restore after the first landscape layout.
            // Start from a confirmed visible keyboard before requesting dismissal.
            Espresso.onView(withId(R.id.homeSearchInput)).perform(click())
            awaitKeyboard(scenario, true, "landscape search")
            hideKeyboardForSetup(scenario)
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            await(scenario, "original row") {
                val list = it.findViewById<ListView>(R.id.countdownList)
                list.isShown && list.childCount > 0 && list.firstVisiblePosition == 12 &&
                    (list.getItemAtPosition(12) as CountdownEvent).id == "scroll-12" &&
                    it.findViewById<View>(R.id.homeSearchButton).isShown
            }
        }
    }

    private fun openEmptySearch(scenario: ActivityScenario<MainActivity>, hideKeyboard: Boolean = true) {
        Espresso.onView(withId(R.id.homeSearchButton)).perform(readyTap("open-search", traceTouch = true))
        await(scenario, "search input laid out") {
            val input = it.findViewById<EditText>(R.id.homeSearchInput)
            input.isShown && input.isEnabled && input.isLaidOut && !input.isLayoutRequested &&
                input.getGlobalVisibleRect(android.graphics.Rect())
        }
        Espresso.onView(withId(R.id.homeSearchInput)).perform(replaceText("zzz_none"))
        awaitKeyboard(scenario, true, "opened search")
        if (hideKeyboard) hideKeyboardForSetup(scenario)
    }

    private fun hideKeyboardForSetup(scenario: ActivityScenario<MainActivity>) {
        // Use the search action, not Espresso's asynchronous IME result receiver.
        scenario.onActivity {
            it.findViewById<EditText>(R.id.homeSearchInput).onEditorAction(EditorInfo.IME_ACTION_SEARCH)
        }
        awaitKeyboard(scenario, false, "search action")
    }

    private fun awaitKeyboard(scenario: ActivityScenario<MainActivity>, visible: Boolean, phase: String) {
        await(scenario, "$phase: keyboard visible=$visible") {
            it.hasWindowFocus() && it.imeVisible() == visible
        }
        instrumentation.uiAutomation.waitForIdle(250L, 5_000L)
        instrumentation.waitForIdleSync()
        scenario.onActivity {
            assertEquals("$phase: keyboard changed while settling", visible, it.imeVisible())
        }
    }

    private fun MainActivity.imeVisible(): Boolean {
        val root = window.decorView
        if (Build.VERSION.SDK_INT >= 30) {
            return root.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
        }
        val frame = android.graphics.Rect()
        root.getWindowVisibleDisplayFrame(frame)
        // With adjustResize the decor itself may already be shorter than the display.
        val height = if (isInMultiWindowMode) root.height else resources.displayMetrics.heightPixels
        return height - frame.bottom > height / 5
    }

    private fun capture(scenario: ActivityScenario<MainActivity>, name: String) {
        scenario.onActivity { activity ->
            val root = activity.findViewById<View>(R.id.mainRoot)
            val bitmap = android.graphics.Bitmap.createBitmap(root.width, root.height,
                android.graphics.Bitmap.Config.ARGB_8888)
            try {
                root.draw(android.graphics.Canvas(bitmap))
                activity.openFileOutput("search-$name.png", android.content.Context.MODE_PRIVATE).use {
                    assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun assertHome(scenario: ActivityScenario<MainActivity>) {
        await(scenario, "visible Home") { activity ->
            val list = activity.findViewById<ListView>(R.id.countdownList)
            activity.hasWindowFocus() && list.isShown && list.childCount > 0 && list.height > 0 &&
                list.getChildAt(0).getGlobalVisibleRect(android.graphics.Rect()) &&
                list.count == events.size &&
                (0 until list.count).map { (list.adapter.getItem(it) as CountdownEvent).id } == events.map { it.id } &&
                activity.findViewById<View>(R.id.homeSearchButton).getGlobalVisibleRect(android.graphics.Rect()) &&
                !activity.findViewById<View>(R.id.homeSearchRow).isShown &&
                !activity.findViewById<View>(R.id.emptyState).isShown
        }
    }

    private fun await(scenario: ActivityScenario<MainActivity>, label: String, ready: (MainActivity) -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 5000
        do {
            var ok = false
            scenario.onActivity { ok = ready(it) }
            if (ok) return
            SystemClock.sleep(40)
        } while (SystemClock.uptimeMillis() < deadline)
        scenario.onActivity {
            val list = it.findViewById<ListView>(R.id.countdownList)
            val agenda = it.findViewById<ListView>(R.id.monthAgenda)
            fail("$label: agenda=${agenda.count} children=${agenda.childCount} visible=${agenda.isShown} " +
                "list: count=${list.count} children=${list.childCount} shown=${list.isShown} " +
                "search=${it.findViewById<View>(R.id.homeSearchRow).isShown} ime=${it.imeVisible()}")
        }
    }

    private fun drain() {
        val done = CountDownLatch(1)
        CountdownIo.submit({ Unit }) { done.countDown() }
        assertTrue(done.await(15, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
    }
}
