package com.santiagorodriguez.countaway.widget

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class WidgetPaletteTest {
    @Test
    fun everyTextRoleClearsFourPointFiveAgainstStyleStops() {
        WidgetBackground.entries.forEach { background ->
            listOf(false, true).forEach { dark ->
                val palette = WidgetPaletteResolver.resolve(background, dark)
                val foregrounds = listOf(
                    palette.primaryTextColor,
                    palette.secondaryTextColor,
                    palette.accentTextColor,
                )
                backgroundStops(background, dark).forEach { stop ->
                    foregrounds.forEach { foreground ->
                        val ratio = contrast(foreground, stop)
                        assertTrue(
                            "$background dark=$dark contrast=$ratio",
                            ratio >= 4.5,
                        )
                    }
                }
            }
        }
    }

    private fun backgroundStops(background: WidgetBackground, dark: Boolean): List<Int> =
        if (dark) {
            when (background) {
                WidgetBackground.CLASSIC,
                WidgetBackground.MONOGRAM,
                -> colors(0x07162F)
                WidgetBackground.MIST -> colors(0x09182B, 0x18334B)
                WidgetBackground.HORIZON -> colors(0x051126, 0x0A2730, 0x153752)
                WidgetBackground.FOREST -> colors(0x071A18, 0x16362F)
                WidgetBackground.SUNSET -> colors(0x1B1022, 0x3C2231)
                WidgetBackground.PULSE -> colors(0x100F32, 0x231A46, 0x301940)
                WidgetBackground.BREEZE -> colors(0x071D36, 0x0A314A, 0x0C4055)
                WidgetBackground.EMBER -> colors(0x231629, 0x412033, 0x5B2929)
            }
        } else {
            when (background) {
                WidgetBackground.CLASSIC -> colors(0xFFFDFD)
                WidgetBackground.MIST -> colors(0xE7F0F7, 0xC5D7E6)
                WidgetBackground.HORIZON -> colors(0xF1E4CB, 0xD4E7E2, 0xC1DDF2)
                WidgetBackground.FOREST -> colors(0xD9EADF, 0xBBD9C9)
                WidgetBackground.SUNSET -> colors(0xF6DFC9, 0xE9C2CE)
                WidgetBackground.PULSE -> colors(0xE2E5FF, 0xF7EFFF, 0xFFE4F3)
                WidgetBackground.BREEZE -> colors(0xE6FAFE, 0xF1FFFC, 0xC1EFEF)
                WidgetBackground.EMBER -> colors(0xFFF3DD, 0xFFE6C9, 0xFFCE9A)
                WidgetBackground.MONOGRAM -> colors(0xF8FBFF)
            }
        }

    private fun colors(vararg rgb: Int): List<Int> =
        rgb.map { value -> (0xFF000000L or value.toLong()).toInt() }

    private fun contrast(first: Int, second: Int): Double {
        val firstLuminance = luminance(first)
        val secondLuminance = luminance(second)
        return (max(firstLuminance, secondLuminance) + 0.05) /
            (min(firstLuminance, secondLuminance) + 0.05)
    }

    private fun luminance(color: Int): Double {
        fun channel(shift: Int): Double {
            val value = ((color shr shift) and 0xFF) / 255.0
            return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }

        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
}
