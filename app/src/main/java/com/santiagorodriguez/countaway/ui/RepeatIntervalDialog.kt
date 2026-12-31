package com.santiagorodriguez.countaway.ui

import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.InputFilter
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownOccurrenceResolver
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.model.RepeatRule
import com.santiagorodriguez.countaway.model.RepeatUnit
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal fun Context.repeatLabel(rule: RepeatRule): String = when (rule) {
    RepeatRule.NONE -> getString(R.string.repeat_never)
    RepeatRule.WEEKLY -> getString(R.string.repeat_weekly)
    RepeatRule.MONTHLY -> getString(R.string.repeat_monthly)
    RepeatRule.YEARLY -> getString(R.string.repeat_yearly)
    else -> customIntervalLabel(rule)
}

private fun Context.customIntervalLabel(rule: RepeatRule): String {
    if (rule.unit == RepeatUnit.DAYS && rule.interval == 1) return getString(R.string.repeat_daily)
    return resources.getQuantityString(when (requireNotNull(rule.unit)) {
        RepeatUnit.DAYS -> R.plurals.repeat_n_days
        RepeatUnit.WEEKS -> R.plurals.repeat_n_weeks
        RepeatUnit.MONTHS -> R.plurals.repeat_n_months
        RepeatUnit.YEARS -> R.plurals.repeat_n_years
    }, rule.interval, rule.interval)
}

internal class RepeatIntervalDialog(
    context: Context, rule: RepeatRule, anchor: LocalDate, time: LocalTime?, zone: ZoneId?,
    state: Bundle?, onConfirm: (RepeatRule) -> Unit,
) {
    private val number = EditText(context)
    private val units = Spinner(context, Spinner.MODE_DROPDOWN)
    val dialog: AlertDialog

    init {
        fun dp(n: Int) = Math.round(n * context.resources.displayMetrics.density)
        val initial = rule.unit ?: RepeatUnit.WEEKS
        val labels = listOf(R.string.interval_days, R.string.interval_weeks,
            R.string.interval_months, R.string.interval_years).map { context.getString(it) }
        units.adapter = ArrayAdapter(context, R.layout.editor_spinner_item, labels).apply {
            setDropDownViewResource(R.layout.editor_spinner_dropdown_item)
        }
        units.setSelection(state?.getInt("unit") ?: initial.ordinal)
        units.setPopupBackgroundResource(R.color.surface)
        units.minimumHeight = dp(48)
        units.contentDescription = context.getString(R.string.interval_unit)
        number.id = R.id.intervalNumber
        number.inputType = InputType.TYPE_CLASS_NUMBER
        number.filters = arrayOf(InputFilter.LengthFilter(9))
        number.setTextColor(context.getColor(R.color.foreground))
        number.gravity = Gravity.CENTER
        number.minHeight = dp(48)
        number.contentDescription = context.getString(R.string.interval_every)
        number.setText(state?.getString("amount") ?: (if (rule == RepeatRule.NONE) 2 else rule.interval).toString())
        number.selectAll()
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            addView(number, LinearLayout.LayoutParams(dp(76), -2))
            addView(units, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val hint = TextView(context).apply {
            setTextColor(context.getColor(R.color.secondary_text))
            textSize = 14f
        }
        val preview = TextView(context).apply {
            setTextColor(context.getColor(R.color.foreground))
            setPadding(0, dp(14), 0, 0)
            setLineSpacing(dp(4).toFloat(), 1f)
            textSize = 16f
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val compatibility = TextView(context).apply {
            setTextColor(context.getColor(R.color.secondary_text))
            setPadding(0, dp(12), 0, 0)
            textSize = 13f
            setText(R.string.interval_backup)
        }
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
            addView(row)
            addView(hint)
            addView(preview)
            addView(compatibility)
        }
        fun unit() = RepeatUnit.entries[units.selectedItemPosition]
        fun selection(): RepeatRule? {
            val n = number.text.toString().toIntOrNull() ?: return null
            return if (n in 1..unit().limit) RepeatRule.every(n, unit()) else null
        }
        dialog = AlertDialog.Builder(context)
            .setTitle(R.string.interval_every)
            .setView(ScrollView(context).apply { addView(panel) })
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ -> selection()?.let(onConfirm) }
            .create()
        val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(context.resources.configuration.locales[0])
        fun render() {
            val choice = selection()
            compatibility.visibility = if (choice?.isCustom == true) View.VISIBLE else View.GONE
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = choice != null
            hint.text = context.getString(R.string.interval_range, unit().limit)
            if (choice == null) {
                preview.text = ""
                return
            }
            val first = EditorSchedulePolicy.nextOccurrenceDate(anchor, choice, time, zone, CountdownTime.snapshot().now)
            val dates = generateSequence(first) {
                CountdownOccurrenceResolver.nextOccurrenceOnOrAfter(anchor, choice, it.plusDays(1))
            }.take(3)
            preview.text = context.getString(R.string.interval_preview, context.repeatLabel(choice),
                dates.joinToString("\n") { it.format(format) })
        }
        number.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = render()
        })
        units.onItemSelectedListener = SimpleItemSelectedListener { render() }
        dialog.setOnShowListener { render() }
    }

    fun save() = Bundle().apply {
        putString("amount", number.text.toString())
        putInt("unit", units.selectedItemPosition)
    }
}
