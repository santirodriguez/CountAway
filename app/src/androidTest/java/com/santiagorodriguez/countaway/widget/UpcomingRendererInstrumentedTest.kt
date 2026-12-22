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
    @Test fun stackedClocksStayInsideTheSlotAndKeepAllThreeTargets() {
        val test = InstrumentationRegistry.getInstrumentation()
        val now = CountdownTimeSnapshot(ZonedDateTime.parse("2026-12-14T10:00:00Z"))
        val data = CountdownDocument(List(3) { index ->
            CountdownEvent("clock-$index", "東京 🌙 Evening concert in Buenos Aires $index", now.today,
                EventType.TRIP, createdAt = Instant.EPOCH, eventTime = java.time.LocalTime.of(11 + index, 30),
                eventZone = now.now.zone)
        })
        test.runOnMainSync {
            for (scale in listOf(1f, 1.3f, 2f)) {
                val base = test.targetContext
                val config = android.content.res.Configuration(base.resources.configuration).apply {
                    fontScale = scale
                    setLocale(if (scale == 1f) java.util.Locale.US else java.util.Locale.JAPAN)
                }
                val context = base.createConfigurationContext(config)
                fun exact(dp: Int) = View.MeasureSpec.makeMeasureSpec(
                    Math.round(dp * context.resources.displayMetrics.density), View.MeasureSpec.EXACTLY)
                for (design in UpcomingDesign.entries) for (roomy in listOf(false, true)) {
                    val width = if (roomy) 400 else 220
                    val height = if (roomy) 480 else kotlin.math.ceil(156 * scale).toInt()
                    val options = UpcomingOptions(design, date = roomy, comfortable = roomy)
                    val remote = UpcomingRenderer(context, 0, data, now, UpcomingStyle(layout = options))
                        .render(width, height)
                    val view = remote.apply(context, FrameLayout(context))
                    view.measure(exact(width), exact(height))
                    view.layout(0, 0, view.measuredWidth, view.measuredHeight)
                    val rows = view.findViewById<ViewGroup>(R.id.upcomingRows)
                    assertEquals(4, rows.childCount)
                    for (i in 1..3) {
                        val row = rows.getChildAt(i)
                        val title = row.findViewById<TextView>(R.id.upcomingTitle)
                        val detail = row.findViewById<TextView>(R.id.upcomingDetail)
                        assertEquals(data.events[i - 1].title, title.text.toString())
                        assertTrue(detail.visibility == View.VISIBLE && detail.text.isNotBlank())
                        assertTrue(title.width > 0 && detail.top >= title.bottom)
                        assertTrue(detail.bottom <= (detail.parent as View).height)
                        assertTrue(row.bottom <= rows.height - rows.paddingBottom)
                        if (!roomy) assertEquals(1, title.lineCount)
                    }
                }
            }
        }
    }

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
            val translucent = UpcomingStyle(custom = WidgetCustomization(opacity = 50))
            val sample = UpcomingRenderer(context, 0, data, now, translucent).render(220, 156)
                .apply(context, FrameLayout(context))
            assertEquals(128, sample.findViewById<android.widget.ImageView>(R.id.upcomingBackground).imageAlpha)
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
            val roomy = render(180, 480, UpcomingStyle(), "roomy")
            assertEquals(7, roomy.childCount)
            assertEquals(2, roomy.getChildAt(2).findViewById<TextView>(R.id.upcomingTitle).lineCount)
            val missing = render(280, 210, UpcomingStyle("missing"), "missing")
            assertEquals(1, missing.childCount)
            assertEquals(context.getString(R.string.upcoming_missing),
                missing.findViewById<TextView>(R.id.upcomingTitle).text.toString())
        }
    }
}
