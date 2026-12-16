package com.santiagorodriguez.countaway.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarDigitAlignmentTest {
    @Test fun dayInkStaysCenteredWithAndWithoutMarkers() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val density = context.resources.displayMetrics.density
        val size = (56 * density).toInt()
        val spec = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
        instrumentation.runOnMainSync {
            for (day in listOf("1", "16", "19", "20", "23")) {
                for (marker in listOf("", "●", "▲●", "12")) {
                    val label = CalendarDayView(context, marker).apply {
                        text = day
                        setTextColor(Color.BLACK)
                        isSelected = true
                        measure(spec, spec)
                        layout(0, 0, size, size)
                    }
                    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                    try {
                        label.draw(Canvas(bitmap))
                        val ink = (0 until (size * 0.72f).toInt()).filter { y ->
                            (0 until size).any { x -> Color.alpha(bitmap.getPixel(x, y)) > 96 }
                        }
                        assertTrue(ink.isNotEmpty())
                        val middle = (ink.first() + ink.last() + 1) / 2f
                        assertTrue("Day $day with $marker at $middle / $size",
                            kotlin.math.abs(middle - size / 2f) <= 1.5f * density)
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        }
    }
}
