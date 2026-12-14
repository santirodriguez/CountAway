package com.santiagorodriguez.countaway.ui

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CalendarEntry
import com.santiagorodriguez.countaway.countdown.CalendarOccurrences
import com.santiagorodriguez.countaway.countdown.CountdownDateDomain
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.data.EventTransport
import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.RepeatRule
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/** The month scrolls with the agenda, leaving every day reachable on short screens. */
internal class HomeCalendar(
    private val list: ListView,
    state: Bundle?,
    private val open: (CountdownEvent) -> Unit,
    private val widget: (CountdownEvent) -> Unit,
) {
    private val context = list.context
    private val locale = context.resources.configuration.locales[0]
    private val full = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
    private val clock = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
    private val originalTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale)
    private var today = CountdownTime.snapshot().today
    var date = state?.getString("calendar_day")?.let { LocalDate.parse(it) } ?: boundedToday()
        private set
    private var events = emptyList<CountdownEvent>()
    private var month: YearMonth? = null
    private var zone: ZoneId? = null
    private var days = emptyList<LocalDate>()
    private var entries = emptyMap<LocalDate, List<CalendarEntry>>()
    private var agenda = emptyList<CalendarEntry>()
    private val header = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val rows = AgendaAdapter()
    private var pendingPosition = state?.getInt("calendar_position") ?: 0
    private var pendingTop = state?.getInt("calendar_offset") ?: 0

    init {
        list.addHeaderView(header, null, false)
        list.setItemsCanFocus(true)
        list.adapter = rows
        list.isSaveEnabled = false
    }

    private fun boundedToday() = today.coerceIn(CountdownDateDomain.MIN_DATE, CountdownDateDomain.MAX_DATE)
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density + 0.5f).toInt()
    private fun color(res: Int) = context.getColor(res)
    private fun shape(fill: Int, border: Boolean = false) = GradientDrawable().apply {
        cornerRadius = dp(13).toFloat()
        setColor(color(fill))
        if (border) setStroke(dp(2), color(R.color.accent_text))
    }

    fun save(out: Bundle) {
        out.putString("calendar_day", date.toString())
        out.putInt("calendar_position", list.firstVisiblePosition)
        out.putInt("calendar_offset", list.getChildAt(0)?.top ?: 0)
    }

    fun show(filtered: List<CountdownEvent>, current: LocalDate) {
        today = current
        val device = CountdownTime.snapshot().zone
        val requested = YearMonth.from(date)
        if (month != requested || zone != device || events != filtered) {
            days = CalendarOccurrences.grid(requested, locale)
            entries = CalendarOccurrences.resolve(filtered, days, device)
            events = filtered
            month = requested
            zone = device
        }
        agenda = entries[date].orEmpty()
        drawHeader(requested)
        rows.notifyDataSetChanged()
        if (pendingPosition > 0 || pendingTop != 0) {
            list.setSelectionFromTop(pendingPosition.coerceAtMost(agenda.size), pendingTop)
            pendingPosition = 0
            pendingTop = 0
        }
    }

    private fun select(next: LocalDate) {
        if (!CountdownDateDomain.contains(next)) return
        date = next
        show(events, today)
        list.setSelectionFromTop(0, 0)
    }

    private fun line() = LinearLayout(context).also {
        it.gravity = Gravity.CENTER_VERTICAL
        header.addView(it, LinearLayout.LayoutParams(-1, -2))
    }

    private fun LinearLayout.cell(value: String, size: Float, width: Int = 0): TextView {
        val label = TextView(context).apply {
            text = value
            textSize = size
            gravity = Gravity.CENTER
            setTextColor(color(R.color.foreground))
        }
        addView(label, LinearLayout.LayoutParams(dp(width), -2, if (width == 0) 1f else 0f))
        return label
    }

    private fun TextView.action(label: Int, next: LocalDate) {
        minHeight = dp(48)
        contentDescription = context.getString(label)
        isEnabled = CountdownDateDomain.contains(next)
        isFocusable = true
        alpha = if (isEnabled) 1f else 0.35f
        setTextColor(color(R.color.accent_text))
        setOnClickListener { select(next) }
    }

    private fun drawHeader(requested: YearMonth) {
        header.removeAllViews()
        val nav = line()
        nav.cell("‹", 28f, 48).action(R.string.month_previous, date.minusMonths(1))
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "yMMMM")
        nav.cell(date.format(DateTimeFormatter.ofPattern(pattern, locale)), 17f).apply {
            setTypeface(null, Typeface.BOLD)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        nav.cell("›", 28f, 48).action(R.string.month_next, date.plusMonths(1))
        nav.cell(context.getString(R.string.month_today), 14f, 60).action(R.string.month_today, boundedToday())
        val week = line()
        days.take(7).forEach {
            week.cell(it.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, locale), 12f)
                .setTextColor(color(R.color.secondary_text))
        }
        for (weekDays in days.chunked(7)) {
            val row = line()
            for (day in weekDays) {
                val items = entries[day].orEmpty()
                val selected = day == date
                val current = day == today
                val marker = when {
                    items.isEmpty() -> ""
                    items.size > 2 -> if (items.size > 99) "99+" else items.size.toString()
                    else -> items.joinToString("") { if (it.event.countMode == CountMode.COUNT_UP) "▲" else "●" }
                }
                val number = day.dayOfMonth.toString()
                val caption = android.text.SpannableString("$number\n" + marker.ifEmpty { "\u00A0" })
                caption.setSpan(android.text.style.RelativeSizeSpan(0.64f), number.length + 1,
                    caption.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                row.cell(number, 16f).apply {
                    tag = day.toString()
                    text = caption
                    minHeight = dp(48)
                    isSelected = selected
                    isEnabled = CountdownDateDomain.contains(day)
                    isFocusable = isEnabled
                    contentDescription = listOfNotNull(day.format(full),
                        context.getString(R.string.month_today).takeIf { current },
                        context.getString(R.string.month_count, items.size)).joinToString(", ")
                    if (selected || current) {
                        background = android.graphics.drawable.InsetDrawable(
                            shape(if (selected) R.color.accent else R.color.surface, current), dp(2),
                        )
                        setPadding(0, 0, 0, 0)
                    }
                    setTextColor(color(when {
                        selected -> R.color.on_accent
                        YearMonth.from(day) != requested -> R.color.secondary_text
                        items.isNotEmpty() -> R.color.accent_text
                        else -> R.color.foreground
                    }))
                    if (YearMonth.from(day) != requested) alpha = 0.65f
                    if (isEnabled) setOnClickListener { select(day) }
                }
            }
        }
        line().cell(date.format(full), 15f).apply {
            setTypeface(null, Typeface.BOLD)
            minHeight = dp(40)
            gravity = Gravity.CENTER_VERTICAL
        }
        if (agenda.isEmpty()) line().cell(context.getString(R.string.month_empty), 14f)
            .setTextColor(color(R.color.secondary_text))
    }

    private inner class AgendaAdapter : BaseAdapter() {
        override fun getCount() = agenda.size
        override fun getItem(position: Int) = agenda[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = getItem(position)
            val event = item.event
            val details = listOfNotNull(item.local?.format(clock),
                item.original?.takeIf { it.zone != zone }?.let { it.format(originalTime) + " " + it.zone.id },
                context.getString(EventTypePresentation.labelRes(event.type)),
                context.getString(R.string.month_series).takeIf { event.repeatRule != RepeatRule.NONE })
            val title = EventTransport.preview(event.title)
            return ((convertView as? TextView) ?: TextView(context)).apply {
                val caption = android.text.SpannableStringBuilder(title)
                caption.setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, caption.length,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                caption.append("\n").append(details.joinToString(" · "))
                caption.setSpan(android.text.style.ForegroundColorSpan(color(R.color.secondary_text)),
                    title.length + 1, caption.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text = caption
                textSize = 15f
                minHeight = dp(60)
                setTextColor(color(R.color.foreground))
                background = shape(R.color.surface)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                compoundDrawablePadding = dp(10)
                val icon = context.getDrawable(EventIconPresentation.drawableRes(event.icon))?.mutate()
                icon?.setBounds(0, 0, dp(24), dp(24))
                icon?.setTint(color(R.color.accent_text))
                setCompoundDrawablesRelative(icon, null, null, null)
                isFocusable = true
                setOnClickListener { open(event) }
                setOnLongClickListener { widget(event); true }
                accessibilityDelegate = object : View.AccessibilityDelegate() {
                    override fun onInitializeAccessibilityNodeInfo(host: View,
                        info: android.view.accessibility.AccessibilityNodeInfo) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK,
                            context.getString(R.string.widget_add_accessibility_action)))
                    }
                }
            }
        }
    }
}
