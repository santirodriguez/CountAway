package com.santiagorodriguez.countaway.widget

import android.app.Activity
import android.app.AlertDialog
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.santiagorodriguez.countaway.R
import java.util.Locale
import kotlin.math.roundToInt

internal class WidgetCustomizationEditor(
    private val activity: Activity,
    panel: View,
    initial: WidgetCustomization,
    state: Bundle?,
    private val onChange: () -> Unit,
) {
    var value: WidgetCustomization = if (state?.containsKey(STATE_VALUE) == true) {
        WidgetCustomization.decode(state.getString(STATE_VALUE)) ?: initial
    } else initial
        private set

    private val toggle = panel.findViewById<Button>(R.id.widgetCustomizeToggle)
    private val options = panel.findViewById<View>(R.id.widgetCustomizeOptions)
    private val showName = panel.findViewById<Switch>(R.id.widgetCustomizeShowName)
    private val showIcon = panel.findViewById<Switch>(R.id.widgetCustomizeShowIcon)
    private val warning = panel.findViewById<TextView>(R.id.widgetCustomizeContrast)
    private val reset = panel.findViewById<Button>(R.id.widgetCustomizeReset)
    private val colorButtons = ColorRole.entries.associateWith { panel.findViewById<Button>(it.button) }

    private var expanded = state?.getBoolean(STATE_EXPANDED) == true
    private var enabled = true
    private var rendering = false
    private var appearance = WidgetAppearance.SYSTEM
    private var background = WidgetBackground.CLASSIC
    private var sampledPreset: Pair<Pair<WidgetBackground, Boolean>, List<Int>>? = null
    private var activeRole: ColorRole? = null
    private var hexInput: EditText? = null
    private var colorDialog: AlertDialog? = null

    init {
        toggle.setOnClickListener {
            expanded = !expanded
            render()
        }
        colorButtons.forEach { (role, button) ->
            button.isSaveEnabled = false
            button.setOnClickListener { showColorPicker(role) }
        }
        showName.setOnCheckedChangeListener { _, checked ->
            if (!rendering) change(value.copy(showTitle = checked))
        }
        showIcon.setOnCheckedChangeListener { _, checked ->
            if (!rendering) change(value.copy(showIcon = checked))
        }
        reset.setOnClickListener { change(WidgetCustomization.DEFAULT) }
        render()

        val restoredRole = ColorRole.entries.firstOrNull { it.name == state?.getString(STATE_COLOR_ROLE) }
        if (restoredRole != null) {
            val draft = state?.getString(STATE_HEX)
            activity.window.decorView.post {
                if (!activity.isFinishing && !activity.isDestroyed && enabled) showColorPicker(restoredRole, draft)
            }
        }
    }

    fun saveState(out: Bundle) {
        out.putString(STATE_VALUE, value.encode())
        out.putBoolean(STATE_EXPANDED, expanded)
        out.putString(STATE_COLOR_ROLE, activeRole?.name)
        out.putString(STATE_HEX, hexInput?.text?.toString())
    }

    fun dismissPicker() {
        colorDialog?.dismiss()
    }

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        if (!enabled) dismissPicker()
        render()
    }

    fun updateAppearance(appearance: WidgetAppearance, background: WidgetBackground) {
        if (this.appearance == appearance && this.background == background) return
        this.appearance = appearance
        this.background = background
        renderContrast()
    }

    fun selectPreset(): Boolean {
        if (!enabled || value.solidRgb == null) return false
        change(value.copy(solidRgb = null))
        return true
    }

    fun backgroundLabel(background: WidgetBackground): String = value.solidRgb?.let {
        activity.getString(R.string.widget_customize_solid, formatHex(it))
    } ?: activity.getString(WidgetStyleLabels.background(background))

    private fun change(updated: WidgetCustomization) {
        if (!enabled || updated == value) return
        value = updated
        render()
        onChange()
    }

    private fun render() {
        toggle.setText(if (expanded) R.string.widget_customize_collapse else R.string.widget_customize)
        options.visibility = if (expanded) View.VISIBLE else View.GONE
        toggle.isEnabled = enabled
        colorButtons.forEach { (role, button) ->
            val rgb = role.read(value)
            val summary = rgb?.let(::formatHex) ?: activity.getString(role.defaultLabel)
            button.text = activity.getString(R.string.widget_customize_summary, activity.getString(role.label), summary)
            button.setCompoundDrawablesRelative(rgb?.let(::swatch), null, null, null)
            button.compoundDrawablePadding = dp(8)
            button.isEnabled = enabled
        }
        rendering = true
        showName.isChecked = value.showTitle
        showIcon.isChecked = value.showIcon
        rendering = false
        showName.isEnabled = enabled
        showIcon.isEnabled = enabled
        reset.isEnabled = enabled && value != WidgetCustomization.DEFAULT
        renderContrast()
    }

    private fun renderContrast() {
        warning.visibility = if (expanded && lowContrast()) View.VISIBLE else View.GONE
    }

    private fun lowContrast(): Boolean {
        val textColors = listOfNotNull(value.countRgb, value.titleRgb.takeIf { value.showTitle })
        if (textColors.isEmpty()) return false
        val theme = WidgetThemeResolver.resolve(activity, appearance, background, value)
        val solid = theme.solidColor
        val samples = if (solid != null) listOf(solid) else samplePreset(theme.dark)
        return textColors.any { text -> samples.any { WidgetThemeResolver.contrastRatio(text, it) < 4.5 } }
    }

    private fun samplePreset(dark: Boolean): List<Int> {
        val key = background to dark
        sampledPreset?.takeIf { it.first == key }?.let { return it.second }
        val bitmap = WidgetBackgroundRenderer.render(activity.applicationContext, background, dark, 96, 72)
        val samples = try {
            (1..3).flatMap { row -> (1..3).map { column ->
                bitmap.getPixel(bitmap.width * column / 4, bitmap.height * row / 4)
            } }
        } finally {
            bitmap.recycle()
        }
        sampledPreset = key to samples
        return samples
    }

    private fun showColorPicker(role: ColorRole, draft: String? = null) {
        if (!enabled || colorDialog != null) return
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val errorMessage = TextView(activity).apply {
            id = R.id.widgetCustomizeHexError
            setText(R.string.widget_customize_invalid_hex)
            setTextColor(activity.getColor(R.color.danger))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            visibility = View.GONE
        }
        val input = EditText(activity).apply {
            id = R.id.widgetCustomizeHexInput
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setHint(R.string.widget_customize_hex_hint)
            contentDescription = activity.getString(R.string.widget_customize_hex_hint)
            setText(draft ?: role.read(value)?.let(::formatHex).orEmpty())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(text: Editable?) {
                    errorMessage.visibility = View.GONE
                }
            })
        }
        val label = TextView(activity).apply {
            setText(R.string.widget_customize_hex)
            labelFor = input.id
            setPadding(0, dp(12), 0, 0)
        }
        fun choice(labelId: Int, rgb: Int?) {
            val button = Button(activity, null, 0, R.style.Widget_CountAway_Button_Secondary)
            button.setText(labelId)
            button.setCompoundDrawablesRelative(rgb?.let(::swatch), null, null, null)
            button.compoundDrawablePadding = dp(8)
            content.addView(button, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
            button.setOnClickListener {
                change(role.write(value, rgb))
                colorDialog?.dismiss()
            }
        }
        choice(role.defaultLabel, null)
        choice(R.string.widget_customize_black, 0)
        choice(R.string.widget_customize_white, 0xFFFFFF)
        content.addView(label)
        content.addView(input, LinearLayout.LayoutParams(-1, -2))
        content.addView(errorMessage, LinearLayout.LayoutParams(-1, -2))
        content.isFocusableInTouchMode = true
        val scroll = ScrollView(activity).apply { addView(content) }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(role.label)
            .setView(scroll)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.widget_customize_apply, null)
            .create()
        activeRole = role
        colorDialog = dialog
        hexInput = input
        dialog.setOnDismissListener {
            if (colorDialog === dialog) clearPicker()
        }
        dialog.show()
        content.requestFocus()
        fun applyColor() {
            val rgb = parseHex(input.text.toString())
            if (rgb == null) {
                errorMessage.visibility = View.VISIBLE
                return
            }
            change(role.write(value, rgb))
            clearPicker()
            dialog.dismiss()
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { applyColor() }
        input.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
            applyColor()
            true
        }
    }

    private fun clearPicker() {
        colorDialog = null
        hexInput = null
        activeRole = null
    }

    private fun swatch(rgb: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(rgb or 0xFF000000.toInt())
        setStroke(dp(1), activity.getColor(R.color.outline))
        setBounds(0, 0, dp(18), dp(18))
    }

    private fun dp(value: Int): Int = (value * activity.resources.displayMetrics.density).roundToInt()

    private enum class ColorRole(val button: Int, val label: Int, val defaultLabel: Int) {
        COUNT(R.id.widgetCustomizeCountColor, R.string.widget_customize_count, R.string.widget_customize_auto),
        TITLE(R.id.widgetCustomizeTitleColor, R.string.widget_customize_name, R.string.widget_customize_auto),
        BACKGROUND(R.id.widgetCustomizeBackgroundColor, R.string.widget_background_label, R.string.widget_customize_preset);

        fun read(value: WidgetCustomization): Int? = when (this) {
            COUNT -> value.countRgb
            TITLE -> value.titleRgb
            BACKGROUND -> value.solidRgb
        }

        fun write(value: WidgetCustomization, rgb: Int?): WidgetCustomization = when (this) {
            COUNT -> value.copy(countRgb = rgb)
            TITLE -> value.copy(titleRgb = rgb)
            BACKGROUND -> value.copy(solidRgb = rgb)
        }
    }

    companion object {
        private const val STATE_VALUE = "widget_customization_value"
        private const val STATE_EXPANDED = "widget_customization_expanded"
        private const val STATE_COLOR_ROLE = "widget_customization_color_role"
        private const val STATE_HEX = "widget_customization_hex"
        private val hexPattern = Regex("[0-9a-fA-F]{6}")

        internal fun parseHex(raw: String): Int? =
            raw.trim().removePrefix("#").takeIf(hexPattern::matches)?.toInt(16)

        private fun formatHex(rgb: Int): String = String.format(Locale.ROOT, "#%06X", rgb)
    }
}
