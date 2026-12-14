package com.santiagorodriguez.countaway.widget

import android.app.Activity
import android.app.Dialog
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownTimeSnapshot
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import com.santiagorodriguez.countaway.ui.ChoiceAccessibility
import java.time.LocalDate
import kotlin.math.roundToInt

internal fun Spinner.useWidgetOptions(labels: List<String>, appearanceIcons: Boolean = false) {
    val spinner = this
    fun TextView.decorate(position: Int, checked: Boolean) {
        if (!appearanceIcons) return
        val icon = when (WidgetAppearance.entries[position]) {
            WidgetAppearance.SYSTEM -> R.drawable.ic_theme_device
            WidgetAppearance.LIGHT -> R.drawable.ic_theme_sun
            WidgetAppearance.DARK -> R.drawable.ic_theme_moon
        }
        setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0,
            if (checked) R.drawable.ic_backup_check_circle else 0, 0)
        compoundDrawablePadding = dp(12)
    }
    adapter = object : ArrayAdapter<String>(context, android.R.layout.simple_spinner_item, labels) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
            (super.getView(position, convertView, parent) as TextView).apply {
                setTextColor(context.getColor(R.color.foreground))
                textSize = 16f
                decorate(position, false)
            }

        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
            ((convertView as? TextView) ?: TextView(context)).apply {
                val selected = position == spinner.selectedItemPosition
                text = getItem(position)
                textSize = 16f
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(48)
                setPaddingRelative(dp(14), dp(8), dp(14), dp(8))
                setTextColor(context.getColor(R.color.foreground))
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                decorate(position, selected)
                if (appearanceIcons) {
                    setBackgroundColor(context.getColor(if (selected) R.color.accent_soft else R.color.surface))
                } else setBackgroundResource(if (selected) R.drawable.language_chip_active else R.drawable.language_chip_inactive)
                isSelected = selected
            }
    }
}

internal fun Activity.showWidgetStylePicker(
    selection: WidgetStyleSelection,
    selectSolid: () -> Unit,
    select: (WidgetBackground) -> Unit,
): Dialog {
    val dialog = Dialog(this)
    dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
    dialog.setTitle(R.string.widget_customize_styles)
    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(12))
        setBackgroundResource(R.drawable.control_surface)
    }
    val heading = TextView(this).apply {
        setText(R.string.widget_customize_styles)
        textSize = 21f
        setTypeface(null, Typeface.BOLD)
        setTextColor(getColor(R.color.foreground))
        if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }
    panel.addView(heading, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    val choices = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val scroll = ScrollView(this).apply {
        clipToPadding = false
        addView(choices)
    }
    panel.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    val first = listOf(WidgetBackground.CLASSIC, WidgetBackground.MONOGRAM)
    (first + WidgetBackground.entries.filterNot { it in first }).forEach { style ->
        val selected = style == selection.background && selection.customization.solidRgb == null
        choices.addView(widgetStyleCard(selection, style, selected) {
            dialog.dismiss()
            select(style)
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
    }
    choices.addView(View(this).apply { setBackgroundColor(getColor(R.color.outline)) },
        LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(4); bottomMargin = dp(12) })
    choices.addView(widgetStyleCard(selection, selection.background, selection.customization.solidRgb != null,
        solidRgb = selection.customization.solidRgb ?: 0) {
        dialog.dismiss()
        selectSolid()
    })
    panel.addView(Button(this, null, 0, R.style.Widget_CountAway_Button_Secondary).apply {
        setText(android.R.string.cancel)
        setOnClickListener { dialog.dismiss() }
    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
    dialog.setContentView(panel)
    dialog.show()
    dialog.window?.apply {
        setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        val metrics = resources.displayMetrics
        setLayout(minOf(metrics.widthPixels, dp(520)), (metrics.heightPixels * 0.8f).roundToInt())
    }
    return dialog
}

internal fun Activity.widgetStyleCard(
    selection: WidgetStyleSelection,
    style: WidgetBackground,
    selected: Boolean,
    solidRgb: Int? = null,
    description: String? = null,
    onClick: () -> Unit,
): LinearLayout {
    val label = description ?: getString(if (solidRgb == null) WidgetStyleLabels.background(style)
        else R.string.widget_customize_solid_color)
    val theme = WidgetThemeResolver.resolve(this, selection.appearance, style,
        selection.customization.copy(solidRgb = solidRgb))
    val preview = FrameLayout(this).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            if (solidRgb != null) background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(requireNotNull(theme.solidColor))
            } else setImageBitmap(WidgetBackgroundRenderer.render(applicationContext, style, theme.dark, 112, 58))
        }, FrameLayout.LayoutParams(-1, -1))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), 0)
            if (selection.customization.showTitle) {
                addView(TextView(context).apply {
                    setText(R.string.time_widget_preview_title)
                    setTextColor(theme.primaryTextColor)
                    setTypeface(null, Typeface.BOLD)
                    setSingleLine(true)
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 11f)
                }, LinearLayout.LayoutParams(-2, -2))
            }
            addView(TextView(context).apply {
                setText(R.string.widget_preview_sample_count)
                setTextColor(theme.countTextColor)
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 24f)
            }, LinearLayout.LayoutParams(-1, -2))
        }, FrameLayout.LayoutParams(-1, -1))
    }
    return LinearLayout(this).apply {
        tag = if (solidRgb == null) style else "solid"
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(dp(10), dp(6), dp(12), dp(6))
        setBackgroundResource(if (selected) R.drawable.language_chip_active else R.drawable.language_chip_inactive)
        isSelected = selected
        isFocusable = true
        contentDescription = label
        ChoiceAccessibility.apply(this)
        setOnClickListener { onClick() }
        addView(preview, LinearLayout.LayoutParams(dp(112), dp(58)))
        addView(TextView(context).apply {
            text = label
            if (solidRgb != null && description == null) {
                setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_widget_palette, 0, 0, 0)
                compoundDrawablePadding = dp(6)
            }
            textSize = 16f
            setTextColor(context.getColor(R.color.foreground))
            if (selected) {
                setTypeface(null, Typeface.BOLD)
                setCompoundDrawablesRelativeWithIntrinsicBounds(compoundDrawablesRelative[0], null,
                    context.getDrawable(R.drawable.ic_backup_check_circle), null)
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
    }
}

private fun Activity.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
private fun View.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

internal fun widgetEditorSampleEvent(
    snapshot: CountdownTimeSnapshot,
    title: String,
    today: LocalDate = snapshot.today,
): CountdownEvent {
    val target = snapshot.now.plusDays(12)
    return CountdownEvent(
        id = "widget-editor-example",
        title = title,
        date = today.plusDays(12),
        type = EventType.EVENT,
        createdAt = snapshot.now.toInstant(),
        eventTime = target.toLocalTime(),
        eventZone = target.zone,
    )
}
