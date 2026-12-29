package com.santiagorodriguez.countaway.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownTimeSnapshot
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import java.io.File
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

class WidgetCustomizationRenderingInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val day = Instant.now().atZone(ZoneOffset.UTC).toLocalDate()
    private val snapshot = CountdownTimeSnapshot(day.atStartOfDay(ZoneOffset.UTC).plusHours(12))
    private val event = CountdownEvent(
        id = "custom-colors", title = "Night train", date = day.plusDays(7), type = EventType.EVENT,
        eventTime = LocalTime.of(23, 41), eventZone = ZoneOffset.UTC, createdAt = snapshot.now.toInstant(),
    )
    private val black = WidgetCustomization(countRgb = 0xB8C7D2, titleRgb = 0xE4A978,
        solidRgb = 0, showIcon = false, showTitle = false)

    @Test fun bareDaysMatchThePreviewAndKeepAccessibleContext() = instrumentation.runOnMainSync {
        val context = english()
        val dimensions = WidgetPreviewDimensions(80, 72)
        val parent = FrameLayout(context)
        val frame = FrameLayout(context)
        val preview = WidgetPreviewController(context, parent, frame)
        for (offset in listOf(-7L, 0L, 7L)) {
            val item = event.copy(date = day.plusDays(offset), eventTime = null, eventZone = null)
            val content = WidgetEventContentFactory.from(item, day)
            val style = WidgetStyleSelection(customization = WidgetCustomization(numbersOnly = true, opacity = 0))
            preview.renderStyle(style, dimensions)
            preview.renderEvent(content)
            val root = WidgetPreviewFactory.remoteViews(context, item, style, day, dimensions).apply(context, parent)
            for (view in listOf(root, frame)) {
                assertEquals(kotlin.math.abs(offset).toString(), view.findViewById<TextView>(R.id.widgetCount).text.toString())
                assertNull(view.findViewById<View>(R.id.widgetTitle))
                assertEquals(0, view.findViewById<android.widget.ImageView>(R.id.widgetBackground).imageAlpha)
                assertEquals(content.description(context), view.findViewById<View>(R.id.widgetRoot).contentDescription)
            }
        }
        val elapsed = event.copy(date = day.minusDays(7), eventTime = null, eventZone = null,
            countMode = com.santiagorodriguez.countaway.model.CountMode.COUNT_UP)
        val content = WidgetEventContentFactory.from(elapsed, day)
        assertEquals("+7d", content.countOnlyText(context))
        assertEquals("7", content.countOnlyText(context, true))
    }

    @Test fun daysPreviewAndRemoteViewsUseTheSameCenteredReadingInBothThemes() = instrumentation.runOnMainSync {
        val context = english()
        val dimensions = WidgetPreviewDimensions(80, 72)
        val content = WidgetEventContentFactory.from(event, day)
        for (appearance in listOf(WidgetAppearance.LIGHT, WidgetAppearance.DARK)) {
            val style = WidgetStyleSelection(appearance, WidgetBackground.MONOGRAM, black)
            val frame = FrameLayout(context)
            val preview = WidgetPreviewController(context, FrameLayout(context), frame)
            preview.renderStyle(style, dimensions)
            preview.renderEvent(content)
            val remote = WidgetPreviewFactory.remoteViews(context, event, style, day, dimensions)
                .apply(context, FrameLayout(context))
            layout(frame, dimensions.widthDp, dimensions.heightDp)
            layout(remote, dimensions.widthDp, dimensions.heightDp)

            val reading = remote.findViewById<TextView>(R.id.widgetCount)
            val previewReading = frame.findViewById<TextView>(R.id.widgetCount)
            assertEquals(content.countOnlyText(context), reading.text.toString())
            assertEquals(previewReading.text.toString(), reading.text.toString())
            assertEquals(previewReading.textSize, reading.textSize, 0.01f)
            assertEquals(0xFFB8C7D2.toInt(), reading.currentTextColor)
            assertNull(remote.findViewById<View>(R.id.widgetTitle))
            assertTrue(remote.contentDescription.contains(event.title))
            verifyFill(remote, Color.BLACK, "days-count-only-${appearance.storageKey}")

            preview.renderPlaceholder("Choose an event", "Tap to configure")
            assertNotNull(frame.findViewById<View>(R.id.widgetTitle))
            assertEquals("Choose an event", frame.findViewById<TextView>(R.id.widgetTitle).text.toString())
        }
    }

    @Test fun timedFormatsKeepTheirReadingAndEachFillWhenSharingABackgroundCache() = instrumentation.runOnMainSync {
        val context = english()
        val sharedBackgrounds = hashMapOf<TimeWidgetBackgroundKey, Bitmap>()
        for (format in TimeWidgetFormat.entries) {
            for ((width, height) in listOf(150 to 50, 240 to 170)) {
                val target = if (format == TimeWidgetFormat.FULL_COUNTER) {
                    event.copy(date = day.plusYears(2).plusMonths(3).plusDays(5))
                } else event
                val configuration = WidgetConfiguration(target.id, WidgetAppearance.LIGHT, WidgetBackground.HORIZON,
                    timeFormat = format, customization = black)
                fun render(config: WidgetConfiguration) = TimeWidgetRenderer.render(context, context,
                    AppWidgetManager.INVALID_APPWIDGET_ID, config, target, null, snapshot, width, height,
                    sharedBackgrounds, interactive = false).apply(context, FrameLayout(context)).also {
                    layout(it, width, height)
                }

                val root = render(configuration)
                val translucent = render(configuration.copy(customization = black.copy(opacity = 50)))
                assertEquals(128, translucent.findViewById<android.widget.ImageView>(R.id.timeWidgetBackground).imageAlpha)
                val alternate = render(configuration.copy(customization = black.copy(solidRgb = 0x13263B)))
                assertNull(root.findViewById<View>(R.id.timeWidgetDate))
                assertNull(root.findViewById<View>(R.id.timeWidgetAccentLine))
                assertTrue(root.contentDescription.contains(target.title))
                val mainId = if (format == TimeWidgetFormat.HOURS || format == TimeWidgetFormat.LEGACY)
                    R.id.timeWidgetClock else R.id.timeWidgetLongDays
                val reading = root.findViewById<TextView>(mainId)
                assertEquals(View.VISIBLE, reading.visibility)
                assertTrue(reading.text.isNotBlank())
                assertEquals(0xFFB8C7D2.toInt(), reading.currentTextColor)
                val readings = mutableListOf(reading)
                if (format == TimeWidgetFormat.FULL_COUNTER && height >= 110) {
                    val second = root.findViewById<TextView>(R.id.timeWidgetSubday)
                    assertEquals(View.VISIBLE, second.visibility)
                    assertEquals(reading.currentTextColor, second.currentTextColor)
                    readings += second
                }
                verifyFill(root, Color.BLACK, "${format.key}-${width}x$height", readings)
                verifyFill(alternate, 0xFF13263B.toInt())
            }
        }
        assertTrue(sharedBackgrounds.isEmpty())
    }

    @Test fun reapplyRestoresNamedBackgroundAndIndependentTextAndIconState() = instrumentation.runOnMainSync {
        val context = english()
        val dimensions = WidgetPreviewDimensions(156, 51)
        val baseline = WidgetStyleSelection(WidgetAppearance.LIGHT, WidgetBackground.FOREST)
        fun views(customization: WidgetCustomization) = WidgetPreviewFactory.remoteViews(
            context, event, baseline.copy(customization = customization), day, dimensions)
        val parent = FrameLayout(context)
        val untouched = views(WidgetCustomization.DEFAULT).apply(context, parent)
        val root = views(black.copy(showIcon = false, showTitle = true)).apply(context, parent)
        val title = root.findViewById<TextView>(R.id.widgetTitle)
        val count = root.findViewById<TextView>(R.id.widgetCount)
        val icon = root.findViewById<View>(R.id.widgetIcon)
        assertEquals(0xFFE4A978.toInt(), title.currentTextColor)
        assertEquals(0xFFB8C7D2.toInt(), count.currentTextColor)
        assertEquals(View.GONE, icon.visibility)

        views(black.copy(showIcon = true, showTitle = false)).reapply(context, root)
        assertEquals(View.GONE, title.visibility)
        assertEquals(View.VISIBLE, icon.visibility)

        views(black.copy(showTitle = true, opacity = 25)).reapply(context, root)
        val background = root.findViewById<android.widget.ImageView>(R.id.widgetBackground)
        assertEquals(64, background.imageAlpha)
        views(WidgetCustomization.DEFAULT).reapply(context, root)
        assertEquals(255, background.imageAlpha)
        assertEquals(View.VISIBLE, title.visibility)
        assertEquals(untouched.findViewById<TextView>(R.id.widgetTitle).currentTextColor, title.currentTextColor)
        assertEquals(untouched.findViewById<TextView>(R.id.widgetCount).currentTextColor, count.currentTextColor)
        layout(root, dimensions.widthDp, dimensions.heightDp)
        layout(untouched, dimensions.widthDp, dimensions.heightDp)
        val actual = bitmap(root)
        val expected = bitmap(untouched)
        try {
            assertTrue(expected.sameAs(actual))
        } finally {
            expected.recycle()
            actual.recycle()
        }
    }

    private fun verifyFill(
        root: View, color: Int, evidence: String? = null, readings: List<TextView> = emptyList(),
    ) {
        val image = bitmap(root)
        try {
            val inset = (5 * root.resources.displayMetrics.density).roundToInt()
            for (y in listOf(root.height / 4, root.height / 2, 3 * root.height / 4)) {
                assertEquals(color, image.getPixel(inset, y))
                assertEquals(color, image.getPixel(root.width - inset - 1, y))
            }
            if (evidence != null) {
                val file = File(app.filesDir, "layout-evidence/widget-customization/$evidence.png")
                file.parentFile?.mkdirs()
                file.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            }
            for (reading in readings) {
                val bounds = Rect(0, 0, reading.width, reading.height)
                (root as FrameLayout).offsetDescendantRectToMyCoords(reading, bounds)
                assertTrue("$evidence: reading outside the widget: $bounds",
                    bounds.width() > 0 && bounds.height() > 0 &&
                        bounds.left >= 0 && bounds.top >= 0 && bounds.right <= image.width && bounds.bottom <= image.height)
                var ink = 0
                for (y in bounds.top until bounds.bottom) {
                    for (x in bounds.left until bounds.right) {
                        if (image.getPixel(x, y) == reading.currentTextColor) ink++
                    }
                }
                assertTrue("$evidence: missing visible digits for ${reading.text} at $bounds, " +
                    "size ${reading.textSize}, layout width ${reading.layout?.width}, scroll ${reading.scrollX}", ink >= 20)
            }
        } finally {
            image.recycle()
        }
    }

    private fun bitmap(root: View): Bitmap =
        Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }

    private fun english(): Context = app.createConfigurationContext(
        Configuration(app.resources.configuration).apply { fontScale = 1f; setLocale(Locale.US) })

    private fun layout(root: View, widthDp: Int, heightDp: Int) {
        val density = root.resources.displayMetrics.density
        val width = (widthDp * density).roundToInt()
        val height = (heightDp * density).roundToInt()
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, width, height)
    }
}
