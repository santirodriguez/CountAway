package com.santiagorodriguez.countaway.ui

import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.matcher.ViewMatchers.withId
import org.junit.After
import org.junit.Before
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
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
import org.junit.Assert.*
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
        repository.save(before)
        drain()
    }

    @Test fun noMatchesThenSystemBackRestoresVisibleHome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            drain()
            assertHome(scenario)
            repeat(11) { cycle ->
                Espresso.onView(withId(R.id.homeSearchButton)).perform(click())
                Espresso.onView(withId(R.id.homeSearchInput)).perform(replaceText("zzz_none"))
                if (cycle == 4) {
                    scenario.recreate()
                    drain()
                }
                if (cycle % 2 == 1) Espresso.closeSoftKeyboard()
                await(scenario, "no matches, cycle $cycle") { activity ->
                    val title = activity.findViewById<TextView>(R.id.emptyTitle)
                    title.isShown && title.height > 0 &&
                        title.text.toString() == activity.getString(R.string.home_search_empty)
                }
                if (cycle == 10) {
                    Espresso.onView(withId(R.id.homeSearchClose)).perform(click())
                } else {
                    val keyboard = imeVisible(scenario)
                    android.util.Log.i("SearchBack", "cycle=$cycle keyboard=$keyboard")
                    instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                    instrumentation.waitForIdleSync()
                    // Only allow an IME dismissal to consume the first Back.
                    var stillOpen = false
                    scenario.onActivity { stillOpen = it.findViewById<View>(R.id.homeSearchRow).isShown }
                    if (stillOpen && keyboard) {
                        await(scenario, "IME dismissal") { !it.imeVisible() }
                        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                    }
                }
                assertHome(scenario)
            }
        }
        assertEquals(events.map { it.id }.toSet(),
            (repository.loadResult() as CountdownLoadResult.Success).events.map { it.id }.toSet())
    }

    private fun MainActivity.imeVisible(): Boolean {
        val root = window.decorView
        if (Build.VERSION.SDK_INT >= 30) {
            return root.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
        }
        val frame = android.graphics.Rect()
        root.getWindowVisibleDisplayFrame(frame)
        return root.height - frame.bottom > root.height / 5
    }

    private fun imeVisible(scenario: ActivityScenario<MainActivity>): Boolean {
        var visible = false
        scenario.onActivity { visible = it.imeVisible() }
        return visible
    }

    private fun assertHome(scenario: ActivityScenario<MainActivity>) {
        await(scenario, "visible Home") { activity ->
            val list = activity.findViewById<ListView>(R.id.countdownList)
            list.isShown && list.childCount > 0 && list.height > 0 &&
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
            fail("$label: count=${list.count} children=${list.childCount} shown=${list.isShown} " +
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
