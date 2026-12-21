package com.santiagorodriguez.countaway.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import com.santiagorodriguez.countaway.R
import kotlin.math.roundToInt

/** Shared named colors and selection indicators for widget and tag editors. */
internal class ColorChoices(content: LinearLayout, choose: (Int) -> Unit) {
    private val context = content.context
    private val swatches = mutableMapOf<Int, Button>()

    init {
        val paletteColors = linkedMapOf(
            0 to R.string.widget_customize_black,
            0xFFFFFF to R.string.widget_customize_white,
            0x83E5DE to R.string.widget_color_turquoise,
            0xA6D0FF to R.string.widget_color_sky_blue,
            0xCDB6FF to R.string.widget_color_lavender,
            0xF3B9D6 to R.string.widget_color_pink,
            0xFFCB90 to R.string.widget_color_peach,
            0xB0DDAB to R.string.widget_color_mint,
        )
        val config = context.resources.configuration
        val columns = if (config.fontScale > 1.25f || config.screenWidthDp < 360) 1 else 2
        paletteColors.entries.chunked(columns).forEach { colors ->
            val row = LinearLayout(context)
            colors.forEach { (rgb, label) ->
                val button = Button(context, null, 0, R.style.Widget_CountAway_WidgetOption).apply {
                    setText(label)
                    contentDescription = context.getString(label)
                    setCompoundDrawablesRelative(swatch(rgb), null, null, null)
                    compoundDrawablePadding = dp(8)
                    setOnClickListener { choose(rgb) }
                }
                row.addView(button, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    setMargins(dp(3), dp(2), dp(3), dp(2))
                })
                swatches[rgb] = button
            }
            content.addView(row)
        }
    }

    fun contains(rgb: Int) = rgb in swatches

    fun mark(rgb: Int?) {
        swatches.forEach { (color, button) ->
            button.isSelected = rgb == color
            button.setCompoundDrawablesRelative(swatch(color), null,
                if (button.isSelected) checkIcon() else null, null)
            button.setBackgroundResource(if (button.isSelected) R.drawable.language_chip_active
                else R.drawable.language_chip_inactive)
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                button.stateDescription = if (button.isSelected)
                    context.getString(R.string.widget_customize_selected) else null
            }
        }
    }

    private fun checkIcon() = requireNotNull(context.getDrawable(R.drawable.ic_backup_check_circle)).mutate().apply {
        setTint(context.getColor(R.color.accent_text))
        setBounds(0, 0, dp(20), dp(20))
    }

    private fun swatch(rgb: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(rgb or Color.BLACK)
        setStroke(dp(1), context.getColor(R.color.outline))
        setBounds(0, 0, dp(18), dp(18))
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
}

internal class ColorTracks(context: Context) {
    private val density = context.resources.displayMetrics.density
    private val tracks = Array(3) {
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, spectrum()).apply {
            cornerRadius = 8 * density
            setSize((180 * density).roundToInt(), (12 * density).roundToInt())
        }
    }

    fun attach(slider: SeekBar, index: Int) {
        slider.progressDrawable = tracks[index]
        slider.progressTintList = null
    }

    fun update(hsv: FloatArray) {
        tracks[1].colors = intArrayOf(Color.WHITE, Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)))
        tracks[2].colors = intArrayOf(Color.BLACK, Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f)))
    }

    companion object {
        fun spectrum() = IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f)) }
    }
}
