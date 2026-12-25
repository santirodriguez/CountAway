package com.santiagorodriguez.countaway.ui

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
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
import java.time.ZonedDateTime
import java.util.Locale
import java.io.File

@RunWith(AndroidJUnit4::class)
class OptionalTimeHomeInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val base = CountdownEvent(
        id = "date-only", title = "A very long event title about an upcoming trip with more words",
        date = LocalDate.of(2026, 10, 18), type = EventType.TRIP,
        createdAt = Instant.parse("2026-01-01T00:00:00Z"))

    @Test fun timedBoundaryMatchesFreshOrderingAndClearsCachedFlag() {
        val now = ZonedDateTime.parse("2026-10-18T11:59:59Z")
        val later = now.plusSeconds(2)
        val timed = base.copy(eventTime = LocalTime.NOON, eventZone = now.zone)
        for (size in listOf(0, 1, 1000, 10000)) {
            val events = List(size) { i -> (if (i % 4 == 0) timed else base).copy(id = "e$i") }
            val expected = com.santiagorodriguez.countaway.countdown.CountdownEventOrder
                .sortedForDisplay(events, later.toLocalDate(), later)
            instrumentation.runOnMainSync {
                val adapter = CountdownEventAdapter(context)
                adapter.submit(events, now.toLocalDate(), now)
                assertEquals(size > 0, adapter.hasTimedEvents())
                adapter.tickVisible(android.widget.ListView(context), later)
                assertEquals(expected, List(adapter.count) { adapter.getItem(it) })
                adapter.submit(listOf(base), now.toLocalDate(), later)
                assertFalse(adapter.hasTimedEvents())
            }
        }
    }

    @Test fun recurringDstGapMetadataUsesResolvedTargetTime() =
        instrumentation.runOnMainSync {
            val zone = ZoneId.of("America/New_York")
            val now = ZonedDateTime.of(2026, 3, 7, 12, 0, 0, 0, zone)
            val recurring = base.copy(
                id = "dst-gap-home",
                title = "Weekly recurrence",
                date = LocalDate.of(2026, 3, 1),
                eventTime = LocalTime.of(2, 30),
                eventZone = zone,
                repeatRule = RepeatRule.WEEKLY,
            )
            val configured = context.createConfigurationContext(
                Configuration(context.resources.configuration).apply { setLocale(Locale.US) })
            val adapter = CountdownEventAdapter(configured)
            adapter.submit(listOf(recurring), now.toLocalDate(), now)
            val row = adapter.getView(0, null, FrameLayout(configured)) as HomeEventRow
            val meta = row.findViewById<TextView>(R.id.eventMeta).text.toString()
            assertTrue("Expected resolved 03:30 after DST gap, got: $meta",
                meta.contains("3:30"))
            assertFalse("Home must not show the nonexistent 02:30 local time: $meta",
                meta.contains("2:30"))
        }

    @Test fun timedRowsKeepEntireClockVisibleWithLargeFonts() =
        instrumentation.runOnMainSync {
            val timed = base.copy(id = "accessibility-timed",
                eventTime = LocalTime.of(16, 30),
                eventZone = ZoneId.of("America/Argentina/Buenos_Aires"))
            for (scale in listOf(1f, 1.3f, 2f)) {
                val configured = context.createConfigurationContext(
                    Configuration(context.resources.configuration).apply { fontScale = scale })
                for (widthDp in listOf(320, 411)) {
                    val adapter = CountdownEventAdapter(configured)
                    adapter.submit(listOf(timed), LocalDate.of(2026, 10, 14))
                    val row = adapter.getView(0, null, FrameLayout(configured)) as HomeEventRow
                    val width = (widthDp * configured.resources.displayMetrics.density).toInt()
                    row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    row.layout(0, 0, width, row.measuredHeight)
                    capture(row, "timed-home-${widthDp}dp-font${(scale * 100).toInt()}")
                    val detail = row.findViewById<TextView>(R.id.eventTimeDetail)
                    val measured = detail.layout
                    assertNotNull("No timed text layout: $scale/$widthDp", measured)
                    assertEquals("Wrapped timed units: $scale/$widthDp", 1, measured!!.lineCount)
                    assertEquals("Timed units cut: $scale/$widthDp", 0, measured.getEllipsisCount(0))
                    assertTrue("Seconds must be last: $scale/$widthDp",
                        detail.text.toString().endsWith("s"))
                    val title = row.findViewById<TextView>(R.id.eventTitle)
                    val meta = row.findViewById<TextView>(R.id.eventMeta)
                    val tile = row.findViewById<View>(R.id.eventCountTile)
                    if (scale >= 1.6f && widthDp in listOf(320, 411)) {
                        val daysLabel = row.findViewById<HomeCountTextView>(R.id.eventStatus)
                        val daysLayout = daysLabel.layout
                        assertNotNull("No day tile text layout", daysLayout)
                        assertEquals("Days and unit should each have one line",
                            2, daysLayout!!.lineCount)
                        assertTrue("Day tile clips its two styled lines",
                            daysLayout.getLineBottom(1) <= daysLabel.height)
                        assertTrue("Timed metadata must use the available width",
                            meta.width > title.width)
                        assertTrue("Metadata overlaps title at large text",
                            meta.top >= title.bottom)
                        assertTrue("Metadata overlaps count tile at large text",
                            meta.top >= tile.bottom)
                        assertTrue("Timed units overlap metadata at large text",
                            detail.top >= meta.bottom)
                        assertTrue("Timed units escape card bounds",
                            detail.right <= row.width && detail.bottom <= row.height)
                    }
                    val maxHeight = (225f * configured.resources.displayMetrics.density).toInt()
                    assertTrue("Timed row too tall: $scale/$widthDp; height=" +
                        row.height + "px, max=" + maxHeight + "px, title=" +
                        title.height + "px, metadata=" + meta.height + "px, clock=" +
                        detail.height + "px",
                        row.height <= maxHeight)
                }
            }
        }

    private fun capture(row: View, name: String) {
        val bitmap = Bitmap.createBitmap(row.width, row.height, Bitmap.Config.ARGB_8888)
        try {
            row.draw(Canvas(bitmap))
            File(context.filesDir, "layout-evidence/stage-b/$name.png").apply {
                parentFile?.mkdirs()
                outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            File(context.filesDir, "layout-evidence/stage-b/home-density.txt").apply {
                parentFile?.mkdirs()
                appendText("$name width=${row.width}px height=${row.height}px\\n")
            }
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun concertClockAlignsWithDateInsteadOfSittingUnderMusicIcon() =
        instrumentation.runOnMainSync {
            val concert = base.copy(id = "concert-time", title = "Concert",
                type = EventType.CONCERT,
                eventTime = LocalTime.of(19, 30),
                eventZone = ZoneId.of("America/Argentina/Buenos_Aires"))
            for (scale in listOf(1f, 1.3f)) {
                val configured = context.createConfigurationContext(
                    Configuration(context.resources.configuration).apply { fontScale = scale })
                val adapter = CountdownEventAdapter(configured)
                adapter.submit(listOf(concert), LocalDate.of(2026, 10, 14))
                for (widthDp in listOf(320, 411)) {
                    val row = adapter.getView(0, null, FrameLayout(configured)) as HomeEventRow
                    val width = (widthDp * configured.resources.displayMetrics.density).toInt()
                    row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    row.layout(0, 0, row.measuredWidth, row.measuredHeight)
                    val icon = row.findViewById<View>(R.id.eventIcon)
                    val title = row.findViewById<TextView>(R.id.eventTitle)
                    val meta = row.findViewById<TextView>(R.id.eventMeta)
                    val detail = row.findViewById<TextView>(R.id.eventTimeDetail)
                    val tile = row.findViewById<View>(R.id.eventCountTile)
                    assertEquals("Clock should share the title/date column: $scale/$widthDp",
                        title.left, detail.left)
                    assertTrue("Clock should not sit under the icon: $scale/$widthDp",
                        detail.left >= icon.right)
                    assertTrue("Clock should follow event date: $scale/$widthDp",
                        detail.top >= meta.bottom)
                    assertTrue("Clock must clear day tile: $scale/$widthDp",
                        detail.right <= tile.left)
                    assertEquals("Clock must remain on one line: $scale/$widthDp",
                        1, requireNotNull(detail.layout).lineCount)
                    assertEquals("Clock must remain complete: $scale/$widthDp",
                        0, requireNotNull(detail.layout).getEllipsisCount(0))
                    capture(row, "concert-timed-home-${widthDp}dp-font${(scale * 100).toInt()}")
                }
            }
        }

    @Test fun timedRowIsCompactAndRecycledDateOnlyRowDoesNotGainTime() =
        instrumentation.runOnMainSync {
            val timed = base.copy(
                id = "timed", eventTime = LocalTime.of(16, 30),
                eventZone = ZoneId.of("America/Argentina/Buenos_Aires"))
            val adapter = CountdownEventAdapter(context)
            adapter.submit(listOf(timed, base), LocalDate.of(2026, 10, 14))
            val parent = FrameLayout(context)
            val timedIndex = (0 until adapter.count).single { adapter.getItem(it).id == timed.id }
            val dateOnlyIndex = (0 until adapter.count).single { adapter.getItem(it).id == base.id }
            val row = adapter.getView(timedIndex, null, parent) as HomeEventRow
            val detail = row.findViewById<TextView>(R.id.eventTimeDetail)
            assertEquals(View.VISIBLE, detail.visibility)
            assertTrue(detail.text.toString().contains("h"))
            assertTrue(detail.text.toString().contains("m"))
            assertTrue(detail.text.toString().contains("s"))
            val width = (320f * context.resources.displayMetrics.density).toInt()
            row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            row.layout(0, 0, width, row.measuredHeight)
            assertTrue("Timed row unexpectedly tall", row.height <=
                (175f * context.resources.displayMetrics.density).toInt())
            assertTrue(row.findViewById<View>(R.id.eventCountTile).width > 0)
            adapter.getView(dateOnlyIndex, row, parent)
            assertEquals(View.GONE, row.findViewById<View>(R.id.eventTimeDetail).visibility)
        }
}
