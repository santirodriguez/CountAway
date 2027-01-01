package com.santiagorodriguez.countaway.ui

import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.InputFilter
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.BulletSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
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
        number.minHeight = dp(52)
        number.setBackgroundResource(R.drawable.interval_amount)
        number.setPadding(dp(8), dp(6), dp(8), dp(6))
        number.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL))
        number.textSize = 18f
        number.contentDescription = context.getString(R.string.interval_every)
        number.setText(state?.getString("amount") ?: (if (rule == RepeatRule.NONE) 2 else rule.interval).toString())
        number.selectAll()
        val row = IntervalFields(context, number, units)
        val hint = TextView(context).apply {
            setTextColor(context.getColor(R.color.secondary_text))
            setPadding(0, dp(6), 0, 0)
            textSize = 13f
        }
        val preview = TextView(context).apply {
            setTextColor(context.getColor(R.color.foreground))
            setBackgroundResource(R.drawable.interval_preview_surface)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            fontFeatureSettings = "tnum"
            setLineSpacing(dp(4).toFloat(), 1f)
            textSize = 15f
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
            addView(preview, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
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
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
                isEnabled = choice != null
                alpha = if (isEnabled) 1f else 0.45f
            }
            hint.text = context.getString(R.string.interval_range, unit().limit)
            preview.visibility = if (choice == null) View.GONE else View.VISIBLE
            hint.setTextColor(context.getColor(if (choice == null) R.color.danger else R.color.secondary_text))
            if (choice == null) {
                preview.text = ""
                return
            }
            val first = EditorSchedulePolicy.nextOccurrenceDate(anchor, choice, time, zone, CountdownTime.snapshot().now)
            val dates = generateSequence(first) {
                CountdownOccurrenceResolver.nextOccurrenceOnOrAfter(anchor, choice, it.plusDays(1))
            }.take(3)
            val summary = context.getString(R.string.interval_preview, context.repeatLabel(choice),
                dates.joinToString("\n") { it.format(format) })
            val accent = context.getColor(R.color.accent_text)
            preview.text = SpannableString(summary).apply {
                val end = summary.indexOf('\n').let { if (it < 0) length else it }
                setSpan(ForegroundColorSpan(accent), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(StyleSpan(android.graphics.Typeface.BOLD), 0, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                var start = end + 1
                while (start < length) {
                    val next = summary.indexOf('\n', start).let { if (it < 0) length else it + 1 }
                    setSpan(BulletSpan(dp(10), accent), start, next, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    start = next
                }
            }
        }
        number.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = render()
        })
        units.onItemSelectedListener = SimpleItemSelectedListener { render() }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
                setBackgroundResource(R.drawable.interval_confirm)
                setTextColor(context.getColor(R.color.on_accent))
                minWidth = dp(72)
            }
            render()
        }
    }

    fun save() = Bundle().apply {
        putString("amount", number.text.toString())
        putInt("unit", units.selectedItemPosition)
    }
}

// Keep the native dropdown affordance and measure the widest translated option, not just the selection.
internal class IntervalFields(context: Context, private val amount: EditText, spinner: Spinner) :
    LinearLayout(context) {
    private fun dp(value: Int) = Math.round(value * resources.displayMetrics.density)
    private val amountWidth = maxOf(dp(72), kotlin.math.ceil(amount.paint.measureText("888")).toInt() + dp(24))
    private val field = FrameLayout(context).apply {
        setBackgroundResource(R.drawable.control_surface)
        addView(spinner, FrameLayout.LayoutParams(-1, -2))
    }
    private val unitWidth = (0 until spinner.adapter.count).maxOf { index ->
        val item = spinner.adapter.getView(index, null, spinner)
        val free = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        item.measure(free, free)
        item.measuredWidth
    } + maxOf(dp(40), spinner.paddingLeft + spinner.paddingRight)

    init {
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        addView(amount, LayoutParams(amountWidth, LayoutParams.WRAP_CONTENT))
        addView(field, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val stack = View.MeasureSpec.getSize(widthMeasureSpec) < amountWidth + dp(8) + unitWidth
        orientation = if (stack) VERTICAL else HORIZONTAL
        (amount.layoutParams as LayoutParams).width = if (stack) LayoutParams.MATCH_PARENT else amountWidth
        (field.layoutParams as LayoutParams).apply {
            width = if (stack) LayoutParams.MATCH_PARENT else 0
            weight = if (stack) 0f else 1f
            marginStart = if (stack) 0 else dp(8)
            resolveLayoutDirection(this@IntervalFields.layoutDirection)
            topMargin = if (stack) dp(8) else 0
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
