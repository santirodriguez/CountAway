package com.santiagorodriguez.countaway.widget

import android.content.Context
import android.content.res.Configuration
import kotlin.math.pow

internal data class WidgetTheme(
    val dark: Boolean,
    val primaryTextColor: Int,
    val secondaryTextColor: Int,
    val accentTextColor: Int,
    val countTextColor: Int = accentTextColor,
    val solidColor: Int? = null,
    val iconColor: Int = accentTextColor,
)

internal data class WidgetPalette(
    val primaryTextColor: Int,
    val secondaryTextColor: Int,
    val accentTextColor: Int,
)

internal object WidgetPaletteResolver {
    fun resolve(background: WidgetBackground, dark: Boolean): WidgetPalette =
        if (dark) darkPalette(background) else lightPalette(background)

    private fun lightPalette(background: WidgetBackground): WidgetPalette = when (background) {
        WidgetBackground.CLASSIC -> palette(0x0C1830, 0x48566B, 0x0B5F5C)
        WidgetBackground.MIST -> palette(0x102A43, 0x334E68, 0x0B4F6C)
        WidgetBackground.HORIZON -> palette(0x102A43, 0x334E68, 0x075E68)
        WidgetBackground.FOREST -> palette(0x102A2A, 0x203E36, 0x064331)
        WidgetBackground.SUNSET -> palette(0x3B1F2A, 0x5A3443, 0x6F2344)
        WidgetBackground.PULSE -> palette(0x251B35, 0x4B3A55, 0x55245E)
        WidgetBackground.BREEZE -> palette(0x16324F, 0x334E68, 0x075875)
        WidgetBackground.EMBER -> palette(0x3A2412, 0x5C3A20, 0x633800)
        WidgetBackground.MONOGRAM -> palette(0x0E2A52, 0x345070, 0x143F7C)
    }

    private fun darkPalette(background: WidgetBackground): WidgetPalette = when (background) {
        WidgetBackground.CLASSIC -> palette(0xF7FAFF, 0xD0DBE8, 0x9AF1ED)
        WidgetBackground.MIST -> palette(0xF7FAFF, 0xD0DBE8, 0x9DD8FF)
        WidgetBackground.HORIZON -> palette(0xF7FAFF, 0xD0DBE8, 0x8FE3E0)
        WidgetBackground.FOREST -> palette(0xF7FAFF, 0xD0DBE8, 0xA8E6C4)
        WidgetBackground.SUNSET -> palette(0xFFF7FA, 0xE6D3DC, 0xFFB7D0)
        WidgetBackground.PULSE -> palette(0xFFF7FA, 0xE5D6E8, 0xE9C5FF)
        WidgetBackground.BREEZE -> palette(0xF7FAFF, 0xD0DBE8, 0xA9E7FF)
        WidgetBackground.EMBER -> palette(0xFFF9F0, 0xF0DDC8, 0xFFD9A0)
        WidgetBackground.MONOGRAM -> palette(0xF8FBFF, 0xDCE7F5, 0xFFFFFF)
    }

    private fun palette(primary: Int, secondary: Int, accent: Int): WidgetPalette = WidgetPalette(
        primaryTextColor = opaque(primary),
        secondaryTextColor = opaque(secondary),
        accentTextColor = opaque(accent),
    )

    private fun opaque(rgb: Int): Int = (0xFF000000L or rgb.toLong()).toInt()
}

internal object WidgetThemeResolver {
    fun resolve(
        context: Context,
        appearance: WidgetAppearance,
        background: WidgetBackground = WidgetBackground.CLASSIC,
        customization: WidgetCustomization = WidgetCustomization.DEFAULT,
    ): WidgetTheme {
        val systemContext = context.applicationContext
        val systemDark = systemContext.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val dark = appearance.resolveDark(systemDark)
        return resolve(background, dark, customization)
    }

    internal fun resolve(
        background: WidgetBackground,
        dark: Boolean,
        customization: WidgetCustomization,
    ): WidgetTheme {
        val palette = WidgetPaletteResolver.resolve(background, dark)
        val solid = customization.solidRgb?.let(::opaque)
        val solidInk = solid?.let(::contrastInk)
        return WidgetTheme(
            dark = dark,
            primaryTextColor = customization.titleRgb?.let(::opaque) ?: solidInk ?: palette.primaryTextColor,
            secondaryTextColor = solidInk ?: palette.secondaryTextColor,
            accentTextColor = solidInk ?: palette.accentTextColor,
            countTextColor = customization.countRgb?.let(::opaque) ?: solidInk ?: palette.accentTextColor,
            solidColor = solid,
            iconColor = customization.iconRgb?.let(::opaque) ?: solidInk ?: palette.accentTextColor,
        )
    }

    private fun opaque(rgb: Int) = rgb or 0xFF000000.toInt()

    private fun contrastInk(color: Int): Int =
        if (contrastRatio(opaque(0xFFFFFF), color) >= contrastRatio(opaque(0), color)) opaque(0xFFFFFF)
        else opaque(0)

    internal fun contrastRatio(first: Int, second: Int): Double {
        val a = luminance(first)
        val b = luminance(second)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    private fun luminance(color: Int): Double {
        fun linear(shift: Int): Double {
            val channel = ((color shr shift) and 0xFF) / 255.0
            return if (channel <= 0.04045) channel / 12.92
            else ((channel + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
    }
}
