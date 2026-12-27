package com.santiagorodriguez.countaway.widget

import android.content.res.Configuration
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetBackgroundGeometryInstrumentedTest {
    @Test fun illustratedPresetsKeepDefaultTextReadableAcrossHostSizes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val sizes = listOf(64 to 64, 90 to 90, 80 to 180, 140 to 56, 240 to 160,
            320 to 72, 360 to 240, 480 to 320)
        for (style in listOf(WidgetBackground.BREEZE, WidgetBackground.EMBER, WidgetBackground.PULSE)) {
            for (dark in listOf(false, true)) {
                val palette = WidgetPaletteResolver.resolve(style, dark)
                val inks = intArrayOf(palette.primaryTextColor, palette.secondaryTextColor, palette.accentTextColor)
                for ((width, height) in sizes) {
                    val bitmap = WidgetBackgroundRenderer.render(context, style, dark, width, height)
                    try {
                        val pixels = IntArray(bitmap.width * bitmap.height)
                        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                        // Exclude only the transparent, antialiased perimeter. Test the
                        // illustration as well as the quiet center, before user opacity.
                        val colors = pixels.filterTo(HashSet<Int>()) { Color.alpha(it) == 255 }
                        assertTrue("Missing artwork for $style", colors.size > 16)
                        for (ink in inks) {
                            val worst = colors.minOf { WidgetThemeResolver.contrastRatio(ink, it) }
                            assertTrue("$style dark=$dark ${width}x$height ink=$ink contrast=$worst", worst >= 4.5)
                        }
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        }
    }

    @Test fun cappedBitmapKeepsRoundedCornersInLogicalDp() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val config = Configuration(target.resources.configuration).apply { densityDpi = 480 }
        val context = target.createConfigurationContext(config)
        for (background in listOf(WidgetBackground.CLASSIC, WidgetBackground.HORIZON,
                WidgetBackground.MONOGRAM, WidgetBackground.BREEZE, WidgetBackground.EMBER, WidgetBackground.PULSE)) {
            for (dark in listOf(false, true)) {
                val bitmap = WidgetBackgroundRenderer.render(
                    context, background, dark, 240, 160,
                )
                assertEquals(360, bitmap.width)
                assertEquals(240, bitmap.height)
                val firstSolidX = (0 until bitmap.width).firstOrNull {
                    Color.alpha(bitmap.getPixel(it, 2)) >= 128
                } ?: throw AssertionError("No visible outline for $background dark=$dark")
                // 20dp at 3x downsampled to 1.5x: corner radius about 30px.
                // The old unscaled drawable used a radius near 60px here.
                assertTrue("$background dark=$dark corner starts at $firstSolidX",
                    firstSolidX in 12..35)
                bitmap.recycle()
            }
        }
    }
}
