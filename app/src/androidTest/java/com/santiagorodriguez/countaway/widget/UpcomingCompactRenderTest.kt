package com.santiagorodriguez.countaway.widget

import android.appwidget.AppWidgetManager
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.model.CountdownDocument
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpcomingCompactRenderTest {
    @Test fun sparseWidgetsKeepRowsTogetherInEveryDesign() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val now = CountdownTime.snapshot()
        val events = listOf("Madrid", "Birthday ".repeat(12)).mapIndexed { index, title ->
            CountdownEvent("event-$index", title, now.today.plusDays(index + 2L), EventType.TRIP,
                createdAt = Instant.EPOCH)
        }
        val density = context.resources.displayMetrics.density
        fun exact(dp: Int) = View.MeasureSpec.makeMeasureSpec((dp * density).toInt(), View.MeasureSpec.EXACTLY)
        instrumentation.runOnMainSync {
            for (design in UpcomingDesign.entries) {
                val style = UpcomingStyle(layout = UpcomingOptions(design, header = true, date = true))
                val remote = UpcomingRenderer(context, AppWidgetManager.INVALID_APPWIDGET_ID,
                    CountdownDocument(events), now, style).render(400, 480)
                val view = remote.apply(context, FrameLayout(context))
                view.measure(exact(400), exact(480))
                view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                val rows = view.findViewById<LinearLayout>(R.id.upcomingRows)
                assertEquals(3, rows.childCount)
                val first = rows.getChildAt(1)
                val second = rows.getChildAt(2)
                assertTrue(first.height > 0 && rows.height < view.height * 0.75)
                assertEquals(rows.height, view.findViewById<View>(R.id.upcomingBackground).height)
                assertEquals(rows.height - rows.paddingBottom, second.bottom)
                assertEquals(first.bottom, second.top)
                assertEquals(design == UpcomingDesign.AGENDA,
                    first.findViewById<View>(R.id.upcomingLead).visibility == View.VISIBLE)
                assertEquals(design == UpcomingDesign.CAPSULES,
                    first.findViewById<View>(R.id.upcomingDivider).visibility == View.VISIBLE)
                assertEquals(View.GONE, second.findViewById<View>(R.id.upcomingDivider).visibility)
            }
        }
    }
}
