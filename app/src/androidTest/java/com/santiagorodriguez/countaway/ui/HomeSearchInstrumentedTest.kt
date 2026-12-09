package com.santiagorodriguez.countaway.ui

import android.view.View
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

    private fun drain() {
        val done = CountDownLatch(1)
        CountdownIo.submit({ Unit }) { done.countDown() }
        assertTrue(done.await(15, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
    }
}
