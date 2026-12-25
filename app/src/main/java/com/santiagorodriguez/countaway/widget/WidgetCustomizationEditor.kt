package com.santiagorodriguez.countaway.widget

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.ui.ColorChoices
import com.santiagorodriguez.countaway.ui.ColorTracks
import java.util.Locale
import kotlin.math.roundToInt

internal class WidgetCustomizationEditor(
    private val activity: Activity,
    panel: View,
    initial: WidgetStyleSelection,
    state: Bundle?,
    private val onChange: () -> Unit,
) {
    var value: WidgetCustomization = if (state?.containsKey(STATE_VALUE) == true) {
        WidgetCustomization.decode(state.getString(STATE_VALUE)) ?: initial.customization
    } else initial.customization
        private set

    var background: WidgetBackground = initial.background
        private set

    private val styles = panel.findViewById<Button>(R.id.widgetCustomizeStyles)
    private val toggle = panel.findViewById<Button>(R.id.widgetCustomizeToggle)
    private val options = panel.findViewById<View>(R.id.widgetCustomizeOptions)
    private val showName = panel.findViewById<Switch>(R.id.widgetCustomizeShowName)
    private val showIcon = panel.findViewById<Switch>(R.id.widgetCustomizeShowIcon)
    private val contentHint = panel.findViewById<TextView>(R.id.widgetCountOnlyHint)
    private val numbers = panel.findViewById<Switch>(R.id.widgetNumbersOnly)
    private val opacity = panel.findViewById<SeekBar>(R.id.widgetOpacity)
    private val percent = panel.findViewById<TextView>(R.id.widgetOpacityPercent)
    private val hint = panel.findViewById<TextView>(R.id.widgetOpacityHint)
    private val fill = panel.findViewById<ImageView>(R.id.widgetOpacityFill)
    private val sampleCount = panel.findViewById<TextView>(R.id.widgetOpacityCount)
    private val percentFormat = java.text.NumberFormat.getPercentInstance(activity.resources.configuration.locales[0])
    private var daysMode = false
    private val warning = panel.findViewById<TextView>(R.id.widgetCustomizeContrast)
    private val reset = panel.findViewById<View>(R.id.widgetCustomizeReset)
    private var undo = state?.getString(STATE_UNDO)?.let { WidgetCustomization.decode(it) }
    private val colorButtons = ColorRole.entries.associateWith { panel.findViewById<Button>(it.button) }

    private var expanded = state?.getBoolean(STATE_EXPANDED) == true
    private var enabled = true
    private var rendering = false
    private var appearance = initial.appearance
    private var sampledPreset: Pair<Pair<WidgetBackground, Boolean>, List<Int>>? = null
    private var activeRole: ColorRole? = null
    private var hexInput: EditText? = null
    private var colorDialog: AlertDialog? = null
    private var styleDialog: Dialog? = null
    private var automaticDraft = false
    private var hexOptions: View? = null

    init {
        styles.setOnClickListener {
            if (styleDialog?.isShowing == true) return@setOnClickListener
            styleDialog = activity.showWidgetStylePicker(WidgetStyleSelection(appearance, background, value),
                selectSolid = { showColorPicker(ColorRole.BACKGROUND) }) { preset ->
                undo = null
                background = preset
                value = value.copy(solidRgb = null)
                render()
                onChange()
            }
        }
        toggle.setOnClickListener {
            expanded = !expanded
            render()
        }
        colorButtons.forEach { (role, button) ->
            button.isSaveEnabled = false
            button.setOnClickListener { showColorPicker(role) }
        }
        panel.findViewById<View>(R.id.widgetOpacitySample).background = GradientDrawable(
            GradientDrawable.Orientation.BL_TR, intArrayOf(0xff233853.toInt(), 0xff53899a.toInt(), 0xffeab884.toInt()),
        ).apply { cornerRadius = dp(12).toFloat() }
        opacity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            private var dragging = false

            override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }

            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser || !enabled || progress == value.opacity) return
                undo = null
                value = value.copy(opacity = progress)
                renderOpacity()
                // Update only the background while dragging. Do not rebuild RemoteViews or
                // allocate another full-size bitmap for each tick of the slider.
                for (id in intArrayOf(R.id.widgetBackground, R.id.timeWidgetBackground, R.id.upcomingBackground)) {
                    activity.findViewById<ImageView>(id)?.imageAlpha = value.backgroundAlpha
                }
                if (!dragging) finishOpacityChange()
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                dragging = false
                finishOpacityChange()
            }
        })
        numbers.setOnCheckedChangeListener { _, checked ->
            if (!rendering && daysMode) change(value.copy(numbersOnly = checked))
        }
        showName.setOnCheckedChangeListener { _, checked ->
            if (!rendering) change(value.copy(showTitle = checked))
        }
        showIcon.setOnCheckedChangeListener { _, checked ->
            if (!rendering) change(value.copy(showIcon = checked))
        }
        reset.setOnClickListener {
            val previous = value
            value = undo ?: WidgetCustomization.DEFAULT
            undo = previous.takeUnless { it == WidgetCustomization.DEFAULT }
            render()
            onChange()
        }
        render()

        val restoredRole = ColorRole.entries.firstOrNull { it.name == state?.getString(STATE_COLOR_ROLE) }
        if (restoredRole != null) {
            val draft = state?.getString(STATE_HEX)
            activity.window.decorView.post {
                if (!activity.isFinishing && !activity.isDestroyed && enabled) showColorPicker(
                    restoredRole, draft, state?.getBoolean(STATE_SHOW_HEX) == true, state?.getBoolean(STATE_AUTO),
                )
            }
        }
    }

    fun saveState(out: Bundle) {
        out.putString(STATE_UNDO, undo?.encode())
        out.putString(STATE_VALUE, value.encode())
        out.putBoolean(STATE_EXPANDED, expanded)
        out.putString(STATE_COLOR_ROLE, activeRole?.name)
        out.putString(STATE_HEX, hexInput?.text?.toString())
        out.putBoolean(STATE_AUTO, automaticDraft)
        out.putBoolean(STATE_SHOW_HEX, hexOptions?.visibility == View.VISIBLE)
    }

    fun dismissPicker() {
        styleDialog?.dismiss()
        styleDialog = null
        colorDialog?.dismiss()
    }

    fun setDaysMode(days: Boolean) {
        if (daysMode == days) return
        daysMode = days
        render()
    }

    private fun finishOpacityChange() {
        render()
        onChange()
    }

    private fun renderOpacity() {
        fill.imageAlpha = value.backgroundAlpha
        percent.text = percentFormat.format(value.opacity / 100.0)
        hint.visibility = if (value.opacity < 100) View.VISIBLE else View.GONE
    }

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        if (!enabled) dismissPicker()
        render()
    }

    fun updateAppearance(appearance: WidgetAppearance) {
        if (this.appearance == appearance) return
        this.appearance = appearance
        render()
    }

    fun backgroundLabel(background: WidgetBackground): String = value.solidRgb?.let {
        activity.getString(R.string.widget_customize_solid, formatHex(it))
    } ?: activity.getString(WidgetStyleLabels.background(background))

    private fun change(updated: WidgetCustomization) {
        if (!enabled || updated == value) return
        undo = null
        value = updated
        render()
        onChange()
    }

    private fun render() {
        toggle.setText(if (expanded) R.string.widget_customize_collapse else R.string.widget_customize)
        options.visibility = if (expanded) View.VISIBLE else View.GONE
        toggle.isEnabled = enabled
        styles.isEnabled = enabled
        styles.text = activity.getString(
            R.string.widget_customize_summary,
            activity.getString(R.string.widget_customize_styles),
            backgroundLabel(background),
        )
        val theme = WidgetThemeResolver.resolve(activity, appearance, background, value)
        val thumbnail = value.solidRgb?.let { swatch(it) } ?: BitmapDrawable(activity.resources,
            WidgetBackgroundRenderer.render(activity, background, theme.dark, 48, 32)).apply {
            setBounds(0, 0, dp(48), dp(32))
        }
        val plain = daysMode && value.numbersOnly
        opacity.isEnabled = enabled
        opacity.progress = value.opacity
        fill.setImageDrawable(theme.solidColor?.let { color ->
            GradientDrawable().apply { setColor(color); cornerRadius = dp(8).toFloat() }
        } ?: thumbnail.constantState?.newDrawable(activity.resources)?.mutate())
        sampleCount.setTextColor(theme.countTextColor)
        renderOpacity()
        styles.setCompoundDrawablesRelative(optionIcon(R.drawable.ic_widget_palette), null, thumbnail, null)
        styles.compoundDrawablePadding = dp(12)
        renderBackgroundMode(styles, value.solidRgb == null)
        colorButtons.getValue(ColorRole.BACKGROUND).visibility = if (value.solidRgb == null) View.GONE else View.VISIBLE
        renderBackgroundMode(colorButtons.getValue(ColorRole.BACKGROUND), value.solidRgb != null)
        colorButtons.forEach { (role, button) ->
            val rgb = role.read(value)
            val summary = rgb?.let(::formatHex)
                ?: activity.getString(role.defaultLabel).takeUnless { role == ColorRole.BACKGROUND }
            button.text = if (summary == null) activity.getString(role.label) else
                activity.getString(R.string.widget_customize_summary, activity.getString(role.label), summary)
            val previewColor = rgb ?: when (role) {
                ColorRole.COUNT -> theme.countTextColor
                ColorRole.TITLE -> theme.primaryTextColor
                ColorRole.ICON -> theme.iconColor
                ColorRole.BACKGROUND -> Color.WHITE
            }
            if (role == ColorRole.BACKGROUND) {
                button.setCompoundDrawablesRelative(optionIcon(R.drawable.ic_widget_palette), null,
                    rgb?.let(::swatch), null)
            } else {
                button.setCompoundDrawablesRelative(swatch(previewColor), null, null, null)
            }
            button.compoundDrawablePadding = dp(8)
            button.isEnabled = enabled && (role != ColorRole.TITLE || (!plain && value.showTitle)) &&
                (role != ColorRole.ICON || (!plain && value.showIcon))
            button.alpha = if (button.isEnabled) 1f else .52f
        }
        rendering = true
        numbers.visibility = if (daysMode) View.VISIBLE else View.GONE
        contentHint.setText(if (plain) R.string.widget_numbers_only_hint else R.string.widget_customize_count_only_hint)
        numbers.isChecked = plain
        numbers.isEnabled = enabled
        showName.isChecked = !plain && value.showTitle
        showIcon.isChecked = !plain && value.showIcon
        rendering = false
        showName.isEnabled = enabled && !plain
        showIcon.isEnabled = enabled && !plain
        reset.isEnabled = enabled
        reset.visibility = if (value != WidgetCustomization.DEFAULT || undo != null) View.VISIBLE else View.GONE
        reset.contentDescription = activity.getString(
            if (undo == null) R.string.widget_customize_reset else R.string.event_reset_undo_action)
        reset.scaleX = if (undo == null) 1f else -1f
        renderContrast()
    }

    private fun renderBackgroundMode(button: Button, selected: Boolean) {
        button.isSelected = selected
        button.setBackgroundResource(if (selected) R.drawable.language_chip_active else
            R.drawable.language_chip_inactive)
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            button.stateDescription = if (selected) activity.getString(R.string.widget_customize_selected) else null
        }
    }

    private fun renderContrast() {
        warning.visibility = if (expanded && lowContrast()) View.VISIBLE else View.GONE
    }

    private fun lowContrast(): Boolean {
        if (value.opacity == 0) return false
        val textColors = if (daysMode && value.numbersOnly) listOfNotNull(value.countRgb) else listOfNotNull(value.countRgb, value.titleRgb.takeIf { value.showTitle },
            value.iconRgb.takeIf { value.showIcon })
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

    private fun showColorPicker(
        role: ColorRole,
        draft: String? = null,
        showHex: Boolean = false,
        restoredAuto: Boolean? = null,
    ) {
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
        val theme = WidgetThemeResolver.resolve(activity, appearance, background, value)
        val initialColor = (role.read(value) ?: when (role) {
            ColorRole.COUNT -> theme.countTextColor
            ColorRole.TITLE -> theme.primaryTextColor
            ColorRole.ICON -> theme.iconColor
            ColorRole.BACKGROUND -> 0x000000
        }) and 0xFFFFFF
        val input = EditText(activity).apply {
            id = R.id.widgetCustomizeHexInput
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setHint(R.string.widget_customize_hex_hint)
            contentDescription = activity.getString(R.string.widget_customize_hex_hint)
            setText(draft ?: formatHex(initialColor))
        }
        val advanced = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (showHex) View.VISIBLE else View.GONE
            addView(input, LinearLayout.LayoutParams(-1, -2))
            addView(errorMessage, LinearLayout.LayoutParams(-1, -2))
        }
        automaticDraft = role != ColorRole.BACKGROUND && (restoredAuto ?: (role.read(value) == null))
        var acceptingAuto = false
        val automatic = if (role == ColorRole.BACKGROUND) null else {
            val defaults = WidgetThemeResolver.resolve(activity, appearance, background, role.write(value, null))
            val autoRgb = when (role) {
                ColorRole.COUNT -> defaults.countTextColor
                ColorRole.ICON -> defaults.iconColor
                else -> defaults.primaryTextColor
            }
            Button(activity, null, 0, R.style.Widget_CountAway_WidgetOption).apply {
                setText(role.defaultLabel)
                setOnClickListener {
                    acceptingAuto = true
                    input.setText(formatHex(autoRgb and 0xFFFFFF))
                    acceptingAuto = false
                }
                content.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            }
        }

        val sample = TextView(activity).apply {
            gravity = android.view.Gravity.CENTER
            textSize = 16f
            minHeight = dp(48)
            isFocusable = true
        }
        fun refreshSample(rgb: Int) {
            sample.text = formatHex(rgb)
            sample.background = GradientDrawable().apply {
                setColor(rgb or Color.BLACK)
                cornerRadius = dp(10).toFloat()
            }
            sample.setTextColor(if (WidgetThemeResolver.contrastRatio(rgb, 0) >= 4.5) Color.BLACK else Color.WHITE)
        }
        val tracks = ColorTracks(activity)
        val sliders = mutableListOf<SeekBar>()
        val hsv = FloatArray(3)
        var changingWithSlider = false
        fun moveSliders(rgb: Int) {
            Color.colorToHSV(rgb or Color.BLACK, hsv)
            tracks.update(hsv)
            sliders.forEachIndexed { index, slider ->
                slider.progress = (hsv[index] * if (index == 0) 1 else 100).roundToInt()
            }
            refreshSample(rgb)
        }
        val choices = ColorChoices(content) { input.setText(formatHex(it)) }
        fun markSwatch(rgb: Int?) {
            automatic?.apply {
                isSelected = automaticDraft
                setBackgroundResource(if (isSelected) R.drawable.language_chip_active else R.drawable.language_chip_inactive)
                setCompoundDrawablesRelative(null, null,
                    if (isSelected) optionIcon(R.drawable.ic_backup_check_circle) else null, null)
            }
            choices.mark(if (automaticDraft) null else rgb)
        }
        markSwatch(parseHex(input.text.toString()))
        content.addView(sample, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(12), 0, dp(8)) })
        listOf(R.string.widget_customize_hue, R.string.widget_customize_saturation,
            R.string.widget_customize_brightness).forEachIndexed { index, label ->
            advanced.addView(TextView(activity).apply {
                setText(label)
                setTextColor(activity.getColor(R.color.secondary_text))
            })
            val slider = SeekBar(activity).apply {
                tracks.attach(this, index)
                max = if (index == 0) 359 else 100
                minimumHeight = dp(48)
                contentDescription = activity.getString(label)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
                    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        hsv[index] = if (index == 0) progress.toFloat() else progress / 100f
                        tracks.update(hsv)
                        changingWithSlider = true
                        input.setText(formatHex(Color.HSVToColor(hsv) and 0xFFFFFF))
                        changingWithSlider = false
                    }
                })
            }
            sliders.add(slider)
            advanced.addView(slider, LinearLayout.LayoutParams(-1, -2))
        }
        parseHex(input.text.toString())?.let(::moveSliders)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(text: Editable?) {
                errorMessage.visibility = View.GONE
                val rgb = parseHex(text.toString())
                automaticDraft = acceptingAuto
                markSwatch(rgb)
                if (rgb == null) return
                if (changingWithSlider) refreshSample(rgb) else moveSliders(rgb)
            }
        })
        content.addView(Button(activity, null, 0, R.style.Widget_CountAway_WidgetOption).apply {
            setText(R.string.widget_customize_hex_advanced)
            setOnClickListener {
                advanced.visibility = if (advanced.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }, LinearLayout.LayoutParams(-1, -2))
        content.addView(advanced)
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
        hexOptions = advanced
        dialog.setOnDismissListener {
            if (colorDialog === dialog) clearPicker()
        }
        dialog.show()
        content.requestFocus()
        fun applyColor() {
            val rgb = parseHex(input.text.toString())
            if (rgb == null) {
                advanced.visibility = View.VISIBLE
                errorMessage.visibility = View.VISIBLE
                return
            }
            change(role.write(value, if (automaticDraft) null else rgb))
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
        hexOptions = null
        activeRole = null
    }

    private fun optionIcon(id: Int) = requireNotNull(activity.getDrawable(id)).mutate().apply {
        setTint(activity.getColor(R.color.accent_text))
        setBounds(0, 0, dp(20), dp(20))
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
        ICON(R.id.widgetCustomizeIconColor, R.string.widget_customize_icon_color, R.string.widget_customize_auto),
        TITLE(R.id.widgetCustomizeTitleColor, R.string.widget_customize_name, R.string.widget_customize_auto),
        BACKGROUND(R.id.widgetCustomizeBackgroundColor, R.string.widget_customize_solid_color, R.string.widget_customize_preset);

        fun read(value: WidgetCustomization): Int? = when (this) {
            COUNT -> value.countRgb
            ICON -> value.iconRgb
            TITLE -> value.titleRgb
            BACKGROUND -> value.solidRgb
        }

        fun write(value: WidgetCustomization, rgb: Int?): WidgetCustomization = when (this) {
            COUNT -> value.copy(countRgb = rgb)
            ICON -> value.copy(iconRgb = rgb)
            TITLE -> value.copy(titleRgb = rgb)
            BACKGROUND -> value.copy(solidRgb = rgb)
        }
    }

    companion object {
        private const val STATE_UNDO = "widget_reset_undo"
        private const val STATE_VALUE = "widget_customization_value"
        private const val STATE_EXPANDED = "widget_customization_expanded"
        private const val STATE_COLOR_ROLE = "widget_customization_color_role"
        private const val STATE_AUTO = "widget_customization_auto"
        private const val STATE_SHOW_HEX = "widget_customization_show_hex"
        private const val STATE_HEX = "widget_customization_hex"
        private val hexPattern = Regex("[0-9a-fA-F]{6}")

        internal fun parseHex(raw: String): Int? =
            raw.trim().removePrefix("#").takeIf(hexPattern::matches)?.toInt(16)

        private fun formatHex(rgb: Int): String = String.format(Locale.ROOT, "#%06X", rgb)
    }
}
