package com.santiagorodriguez.countaway.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.santiagorodriguez.countaway.R
import java.util.Locale
import kotlin.math.roundToInt

/** The draft belongs to the tag dialog. Only its Save action touches the catalog. */
internal class TagPalette(context: Context, initial: String?, private val onPreview: (String?) -> Unit) : LinearLayout(context) {
    var selection: String? = initial
        private set
    private val presets = linkedMapOf(
        "#38BDB7" to R.string.org_teal, "#5596E6" to R.string.org_blue,
        "#9970DC" to R.string.org_violet, "#D55D88" to R.string.org_pink,
        "#E09438" to R.string.org_orange, "#71A649" to R.string.org_green,
    )
    private val swatches = mutableMapOf<String, TextView>()
    private val reset = action(R.string.org_default)
    private val custom = action(R.string.org_custom)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private fun action(label: Int) = TextView(context).apply {
        setText(label)
        textSize = 14f
        setTextColor(context.getColor(R.color.accent_text))
        gravity = Gravity.CENTER
        minHeight = dp(48)
        isFocusable = true
        setPadding(dp(8), dp(4), dp(8), dp(4))
    }

    init {
        orientation = VERTICAL
        val heading = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        heading.addView(TextView(context).apply {
            setText(R.string.org_color)
            setTextColor(context.getColor(R.color.foreground))
            textSize = 15f
        }, LayoutParams(0, -2, 1f))
        reset.setOnClickListener { choose(null) }
        heading.addView(reset, LayoutParams(0, -2, 2f))
        addView(heading)
        val columns = if (resources.configuration.screenWidthDp >= 440) 6 else 3
        presets.entries.chunked(columns).forEach { entries ->
            val row = LinearLayout(context)
            for ((code, label) in entries) {
                val swatch = TextView(context).apply {
                    gravity = Gravity.CENTER
                    contentDescription = context.getString(label)
                    tooltipText = contentDescription
                    isFocusable = true
                    textSize = 18f
                    setTextColor(Color.BLACK)
                    setOnClickListener { choose(code) }
                }
                val box = android.widget.FrameLayout(context)
                box.addView(swatch, android.widget.FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
                row.addView(box, LayoutParams(0, dp(48), 1f))
                swatches[code] = swatch
            }
            addView(row)
        }
        custom.setBackgroundResource(R.drawable.button_secondary)
        custom.compoundDrawablePadding = dp(10)
        custom.setOnClickListener {
            context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(windowToken, 0)
            openMixer()
        }
        addView(custom, LayoutParams(-1, -2).apply { topMargin = dp(8) })
        choose(initial)
    }

    private fun choose(code: String?) {
        selection = code
        onPreview(code)
        reset.isSelected = code == null
        reset.text = (if (code == null) "✓  " else "") + context.getString(R.string.org_default)
        swatches.forEach { (value, swatch) ->
            val selected = value == code
            swatch.isSelected = selected
            swatch.text = if (selected) "✓" else ""
            swatch.background = InsetDrawable(GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(value))
                if (selected) setStroke(dp(2), context.getColor(R.color.foreground))
            }, dp(6))
        }
        val mixed = code != null && code !in presets
        custom.isSelected = mixed
        custom.text = (if (mixed) "✓  " else "") + context.getString(R.string.org_custom)
        val sample = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            if (mixed) setColor(Color.parseColor(code!!)) else colors = spectrum()
            setStroke(dp(1), context.getColor(R.color.outline))
            setSize(dp(24), dp(24))
        }
        custom.setCompoundDrawablesRelativeWithIntrinsicBounds(sample, null, null, null)
    }

    private fun spectrum() = IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f)) }

    private fun openMixer() {
        val hsv = FloatArray(3)
        val start = selection ?: presets.keys.first()
        Color.colorToHSV(Color.parseColor(start), hsv)
        val body = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val preview = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), context.getColor(R.color.outline))
        }
        body.addView(View(context).apply { background = preview }, LayoutParams(-1, dp(56)).apply {
            bottomMargin = dp(14)
        })
        val tracks = Array(3) {
            GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, spectrum()).apply {
                cornerRadius = dp(8).toFloat()
                setSize(dp(180), dp(12))
            }
        }
        fun refresh() {
            preview.setColor(Color.HSVToColor(hsv))
            tracks[1].colors = intArrayOf(Color.WHITE, Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)))
            tracks[2].colors = intArrayOf(Color.BLACK, Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f)))
        }
        refresh()
        listOf(R.string.org_hue, R.string.org_saturation, R.string.org_brightness).forEachIndexed { i, label ->
            body.addView(TextView(context).apply {
                setText(label)
                setTextColor(context.getColor(R.color.foreground))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            body.addView(SeekBar(context).apply {
                contentDescription = context.getString(label)
                max = if (i == 0) 359 else 100
                progressDrawable = tracks[i]
                progressTintList = null
                progress = (if (i == 0) hsv[i] else hsv[i] * 100).roundToInt().coerceIn(0, max)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        hsv[i] = if (i == 0) value.toFloat() else value / 100f
                        refresh()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar) = Unit
                })
            }, LayoutParams(-1, dp(48)))
        }
        AlertDialog.Builder(context).setTitle(R.string.org_custom)
            .setView(ScrollView(context).apply { addView(body) })
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                choose(String.format(Locale.ROOT, "#%06X", Color.HSVToColor(hsv) and 0xFFFFFF))
            }.show()
    }
}
