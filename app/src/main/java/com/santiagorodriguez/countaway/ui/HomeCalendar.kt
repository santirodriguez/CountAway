package com.santiagorodriguez.countaway.ui

import android.app.AlertDialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.ScrollView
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
    private var today = CountdownTime.snapshot().today
    var date = state?.getString("calendar_day")?.let { LocalDate.parse(it) } ?: boundedToday()
        private set
    private var querying = false
    private var emptyScope = R.string.month_empty
    var archiveSearch: Pair<String, () -> Unit>? = null
    private var openList: (() -> Unit)? = null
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

    fun show(filtered: List<CountdownEvent>, current: LocalDate, search: Boolean = querying,
        empty: Int = emptyScope, switchToList: (() -> Unit)? = openList) {
        querying = search
        emptyScope = empty
        openList = switchToList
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

    fun focusArchiveSearch() {
        header.findViewWithTag<View>("calendar-archive-search")?.requestFocus()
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

    private fun jumpToMonth() {
        val first = CountdownDateDomain.MIN_DATE.year
        val last = CountdownDateDomain.MAX_DATE.year
        var year = date.year
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(12))
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.month_jump)
            .setView(ScrollView(context).apply { addView(panel) })
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        val columns = if (context.resources.configuration.fontScale > 1.35f) 2 else 3
        val nav = LinearLayout(context)
        panel.addView(nav)
        val back = nav.cell("‹", 26f, 48)
        val title = nav.cell("", 18f)
        val forward = nav.cell("›", 26f, 48)
        val months = mutableListOf<TextView>()
        fun updateYear(value: Int) {
            year = value
            title.text = "$year  ▾"
            title.contentDescription = context.getString(R.string.month_year_select) + ", " + year
            back.isEnabled = year > first
            forward.isEnabled = year < last
            for (button in listOf(back, forward)) button.alpha = if (button.isEnabled) 1f else 0.35f
            months.forEachIndexed { index, button ->
                val chosen = year == date.year && index + 1 == date.monthValue
                button.isSelected = chosen
                button.background = android.graphics.drawable.InsetDrawable(
                    shape(if (chosen) R.color.accent else R.color.surface_secondary), dp(3),
                )
                button.setTextColor(color(if (chosen) R.color.on_accent else R.color.foreground))
            }
        }
        for (button in listOf(back, title, forward)) {
            button.minHeight = dp(48)
            button.isFocusable = true
            button.setTextColor(color(R.color.accent_text))
        }
        back.contentDescription = context.getString(R.string.month_year_back)
        forward.contentDescription = context.getString(R.string.month_year_forward)
        back.setOnClickListener { if (year > first) updateYear(year - 1) }
        forward.setOnClickListener { if (year < last) updateYear(year + 1) }
        title.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        title.setOnClickListener {
            val grid = GridView(context).apply {
                numColumns = columns
                setPadding(dp(12), dp(6), dp(12), dp(6))
                adapter = object : BaseAdapter() {
                    override fun getCount() = last - first + 1
                    override fun getItem(position: Int) = first + position
                    override fun getItemId(position: Int) = getItem(position).toLong()
                    override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
                        val cell = recycled as? TextView ?: TextView(context).apply {
                            gravity = Gravity.CENTER
                            minHeight = dp(48)
                            textSize = 16f
                        }
                        val current = getItem(position) == year
                        cell.text = getItem(position).toString()
                        cell.setTextColor(color(if (current) R.color.on_accent else R.color.foreground))
                        cell.background = if (current) shape(R.color.accent) else null
                        return cell
                    }
                }
            }
            val years = AlertDialog.Builder(context).setTitle(R.string.month_year_select)
                .setView(grid).setNegativeButton(R.string.action_cancel, null).show()
            grid.setOnItemClickListener { _, _, position, _ ->
                updateYear(first + position)
                years.dismiss()
            }
            grid.setSelection((year - first - 2 * columns).coerceAtLeast(0))
        }
        java.time.Month.values().toList().chunked(columns).forEach { group ->
            val row = LinearLayout(context)
            panel.addView(row)
            for (month in group) {
                val button = row.cell(month.getDisplayName(TextStyle.SHORT_STANDALONE, locale), 15f)
                months.add(button)
                button.minHeight = dp(48)
                button.contentDescription = month.getDisplayName(TextStyle.FULL_STANDALONE, locale)
                button.isFocusable = true
                button.setOnClickListener {
                    dialog.dismiss()
                    select(monthTarget(date, YearMonth.of(year, month)))
                }
            }
        }
        updateYear(year)
        dialog.show()
    }

    private fun drawHeader(requested: YearMonth) {
        header.removeAllViews()
        val nav = line()
        nav.cell("‹", 28f, 48).action(R.string.month_previous, date.minusMonths(1))
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "yMMMM")
        nav.cell(date.format(DateTimeFormatter.ofPattern(pattern, locale)), 17f).apply {
            contentDescription = "$text, " + context.getString(R.string.month_jump)
            text = "$text  ▾"
            minHeight = dp(48)
            isFocusable = true
            tooltipText = context.getString(R.string.month_jump)
            setOnClickListener { jumpToMonth() }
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
                val cell = CalendarDayView(context, marker)
                row.addView(cell, LinearLayout.LayoutParams(0, -1, 1f))
                cell.apply {
                    tag = day.toString()
                    text = number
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
                    if (YearMonth.from(day) != requested) setTypeface(null, Typeface.ITALIC)
                    if (isEnabled) setOnClickListener { select(day) }
                }
            }
        }
        line().cell(date.format(full), 15f).apply {
            setTypeface(null, Typeface.BOLD)
            minHeight = dp(40)
            gravity = Gravity.CENTER_VERTICAL
        }
        if (agenda.isEmpty()) {
            val message = when {
                !querying -> if (events.isEmpty()) emptyScope else R.string.month_empty
                events.isEmpty() -> R.string.home_search_empty
                entries.keys.none { YearMonth.from(it) == requested } -> R.string.month_search_elsewhere
                else -> R.string.month_search_day
            }
            val feedback = line()
            feedback.cell(context.getString(message), 14f).apply {
                setTextColor(color(R.color.secondary_text))
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            if (querying && events.isEmpty()) archiveSearch?.let { (label, open) ->
                line().cell(label, 14f).apply {
                    tag = "calendar-archive-search"
                    minHeight = dp(48)
                    setTextColor(color(R.color.accent_text))
                    setTypeface(null, Typeface.BOLD)
                    isFocusable = true
                    setOnClickListener { open() }
                }
            }
            if (querying && events.isNotEmpty()) {
                feedback.cell(context.getString(R.string.month_list), 14f, 80).apply {
                    minHeight = dp(48)
                    minWidth = dp(48)
                    setTextColor(color(R.color.accent_text))
                    setTypeface(null, Typeface.BOLD)
                    isFocusable = true
                    setOnClickListener { openList?.invoke() }
                }
            }
        }
    }

    private inner class AgendaAdapter : BaseAdapter() {
        override fun getCount() = agenda.size
        override fun getItem(position: Int) = agenda[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = getItem(position)
            val event = item.event
            val details = listOfNotNull(item.local?.let { EventTimeText.agendaClock(context, it) },
                item.original?.takeIf { it.zone != zone }?.let {
                    EventTimeText.agendaDateTime(context, it) + " " + it.zone.id
                },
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

internal fun monthTarget(date: LocalDate, month: YearMonth): LocalDate =
    month.atDay(minOf(date.dayOfMonth, month.lengthOfMonth()))

/** Keep the digit baseline independent of event markers and the selected background. */
internal class CalendarDayView(context: android.content.Context, private val marker: String) : TextView(context) {
    private val bounds = android.graphics.Rect()
    private val markerPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = android.graphics.Paint.Align.CENTER
        textSize = 10f * resources.displayMetrics.density
    }

    init {
        textSize = 16f
        gravity = Gravity.CENTER
        includeFontPadding = false
        maxLines = 1
        val density = resources.displayMetrics.density
        minHeight = maxOf((48 * density).toInt(), lineHeight + (30 * density).toInt())
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        val digits = text.toString()
        paint.getTextBounds(digits, 0, digits.length, bounds)
        val center = height / 2f
        val saved = canvas.save()
        canvas.translate(0f, center - baseline - bounds.exactCenterY())
        super.onDraw(canvas)
        canvas.restoreToCount(saved)
        if (marker.isNotEmpty()) {
            markerPaint.color = currentTextColor
            val bottom = height - 4f * resources.displayMetrics.density
            canvas.drawText(marker, width / 2f, bottom - markerPaint.descent(), markerPaint)
        }
    }
}
