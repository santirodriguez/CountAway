package com.santiagorodriguez.countaway.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownTimeSnapshot
import com.santiagorodriguez.countaway.model.CountdownDocument
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import java.io.File
import java.time.Instant
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class UpcomingRendererInstrumentedTest {
    @Test fun rowsFitAndMissingFiltersHideAllEvents() {
        val test = InstrumentationRegistry.getInstrumentation()
        val context = test.targetContext
        val now = CountdownTimeSnapshot(ZonedDateTime.parse("2026-12-14T12:00:00Z"))
        val events = listOf("Lima", "Weekend in Buenos Aires", "Tokyo", "Barcelona", "Rome", "Kyoto").mapIndexed { i, title ->
            CountdownEvent("id-$i", title, now.today.plusDays(i.toLong()), EventType.TRIP, createdAt = Instant.EPOCH)
        }
        val data = CountdownDocument(events)
        test.runOnMainSync {
            fun render(width: Int, height: Int, style: UpcomingStyle, name: String): ViewGroup {
                val remote = UpcomingRenderer(context, 0, data, now, style).render(width, height)
                val root = remote.apply(context, FrameLayout(context))
                fun spec(dp: Int) = View.MeasureSpec.makeMeasureSpec(
                    (dp * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY)
                root.measure(spec(width), spec(height))
                root.layout(0, 0, root.measuredWidth, root.measuredHeight)
                val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                try {
                    root.draw(Canvas(bitmap))
                    val file = File(context.filesDir, "layout-evidence/upcoming-$name.png")
                    file.parentFile!!.mkdirs()
                    file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                } finally { bitmap.recycle() }
                return root.findViewById(R.id.upcomingRows)
            }
            val normal = render(280, 210, UpcomingStyle(), "default")
            assertEquals(6, normal.childCount)
            assertEquals(context.getString(R.string.upcoming_name),
                normal.getChildAt(0).findViewById<TextView>(R.id.upcomingHeading).text.toString())
            for (index in 1 until normal.childCount) {
                val row = normal.getChildAt(index)
                assertTrue(row.height > 0 && row.bottom <= normal.height)
                assertEquals(events[index - 1].title, row.findViewById<TextView>(R.id.upcomingTitle).text.toString())
            }
            val small = render(170, 110, UpcomingStyle(custom = WidgetCustomization(solidRgb = 0)), "black")
            assertEquals(3, small.childCount)
            assertEquals("Lima", small.getChildAt(1).findViewById<TextView>(R.id.upcomingTitle).text.toString())
            assertTrue(small.getChildAt(2).bottom <= small.height - small.paddingBottom)
            for (design in UpcomingDesign.entries) {
                val style = UpcomingStyle(layout = UpcomingOptions(design, header = false))
                val rows = render(220, 156, style, design.name.lowercase())
                assertEquals(4, rows.childCount)
                for (index in 0 until rows.childCount) {
                    val row = rows.getChildAt(index)
                    assertTrue(row.height > 0 && row.bottom <= rows.height - rows.paddingBottom)
                    val title = row.findViewById<TextView>(R.id.upcomingTitle)
                    assertEquals(events[index].title, title.text.toString())
                    assertTrue(title.width > 0 && title.lineCount == 1)
                    val counter = row.findViewById<TextView>(if (design == UpcomingDesign.AGENDA)
                        R.id.upcomingLead else R.id.upcomingCount)
                    assertEquals(View.VISIBLE, counter.visibility)
                    assertTrue(counter.width > 0 && counter.layout?.getEllipsisCount(0) == 0)
                }
            }
            val missing = render(280, 210, UpcomingStyle("missing"), "missing")
            assertEquals(1, missing.childCount)
            assertEquals(context.getString(R.string.upcoming_missing),
                missing.findViewById<TextView>(R.id.upcomingTitle).text.toString())
        }
    }
}
