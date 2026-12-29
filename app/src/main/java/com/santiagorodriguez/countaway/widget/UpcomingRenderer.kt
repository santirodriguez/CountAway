package com.santiagorodriguez.countaway.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownTimeSnapshot
import com.santiagorodriguez.countaway.data.EventTransport
import com.santiagorodriguez.countaway.model.CountdownDocument
import com.santiagorodriguez.countaway.ui.EditorActivity
import com.santiagorodriguez.countaway.ui.EventIconPresentation
import com.santiagorodriguez.countaway.ui.MainActivity
import java.time.temporal.ChronoUnit

internal data class UpcomingStyle(
    val filter: String? = null,
    val appearance: WidgetAppearance = WidgetAppearance.SYSTEM,
    val background: WidgetBackground = WidgetBackground.CLASSIC,
    val custom: WidgetCustomization = WidgetCustomization.DEFAULT,
    val layout: UpcomingOptions = UpcomingOptions(),
) {
    fun encode() = listOf(filter.orEmpty(), appearance.storageKey, background.storageKey,
        custom.encode().orEmpty(), layout.design.name, layout.header.toString(),
        layout.date.toString(), layout.comfortable.toString()).joinToString("|")

    companion object {
        fun forNewWidget(context: Context): UpcomingStyle {
            val defaults = WidgetDefaultsPreferences(context.applicationContext).get()
            return UpcomingStyle(appearance = defaults.appearance, background = defaults.background)
        }

        fun decode(value: String?): UpcomingStyle? {
            val parts = value?.split('|') ?: return null
            if (parts.size != 4 && parts.size != 8) return null
            val options = if (parts.size == 4) UpcomingOptions() else UpcomingOptions(
                UpcomingDesign.entries.find { it.name == parts[4] } ?: return null,
                parts[5].toBooleanStrictOrNull() ?: return null,
                parts[6].toBooleanStrictOrNull() ?: return null,
                parts[7].toBooleanStrictOrNull() ?: return null,
            )
            return UpcomingStyle(parts[0].ifEmpty { null }, WidgetAppearance.fromStorageKey(parts[1]),
                WidgetBackground.fromStorageKey(parts[2]),
                WidgetCustomization.decode(parts[3].ifEmpty { null }) ?: return null, options)
        }
    }
}

internal class UpcomingRenderer(
    private val context: Context,
    private val id: Int,
    document: CountdownDocument?,
    private val snapshot: CountdownTimeSnapshot,
    style: UpcomingStyle?,
) {
    private val options = style ?: UpcomingStyle.forNewWidget(context)
    private val theme = WidgetThemeResolver.resolve(context, options.appearance, options.background, options.custom)
    private val missing = options.filter != null && options.filter != UpcomingSelection.UNTAGGED &&
        document?.tags?.none { it.id == options.filter } == true
    private val items = if (document == null || style == null || missing) emptyList()
        else UpcomingSelection.ordered(document.events, snapshot.now, style.filter)
    private val message = when {
        document == null -> R.string.widget_data_error
        style == null -> R.string.widget_tap_to_configure
        missing -> R.string.upcoming_missing
        items.isNotEmpty() -> null
        options.filter != null -> R.string.upcoming_filtered
        else -> R.string.widget_no_upcoming
    }

    private fun plan(width: Int, height: Int) =
        UpcomingLayout.plan(width, height, context.resources.configuration.fontScale, options.layout)

    private fun contentHeight(layout: UpcomingLayout, height: Int): Int {
        val rows = minOf(items.size, layout.capacity)
        val content = if (rows == 0) maxOf(48, layout.rowDp) else layout.headerDp + rows * layout.rowDp
        return minOf(height, content + 12)
    }

    fun render(width: Int, height: Int): RemoteViews {
        val layout = plan(width, height)
        val result = RemoteViews(context.packageName, R.layout.widget_upcoming)
        if (!WidgetBackgroundRenderer.applySolid(result, R.id.upcomingBackground, theme.solidColor)) {
            result.setImageViewBitmap(R.id.upcomingBackground, WidgetBackgroundRenderer.render(
                context.applicationContext, options.background, theme.dark, width, contentHeight(layout, height)))
        }
        result.setInt(R.id.upcomingBackground, "setImageAlpha", options.custom.backgroundAlpha)
        result.removeAllViews(R.id.upcomingRows)
        val notice = if (layout.capacity == 0) R.string.upcoming_small else message
        if (notice != null) {
            val destination = when (notice) {
                R.string.widget_no_upcoming -> EditorActivity::class.java
                R.string.widget_data_error -> MainActivity::class.java
                else -> UpcomingConfigActivity::class.java
            }
            val intent = Intent(context, destination).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            result.addView(R.id.upcomingRows, row(context.getString(notice), "", null, intent,
                "state/$notice", layout, 0, false, null))
        } else {
            if (layout.headerDp > 0) {
                val heading = RemoteViews(context.packageName, R.layout.widget_upcoming_header)
                // The launcher may inflate the layout in a different language.
                heading.setTextViewText(R.id.upcomingHeading, context.getString(R.string.upcoming_name))
                heading.setTextColor(R.id.upcomingHeading, theme.secondaryTextColor)
                heading.setViewPadding(R.id.upcomingHeadingSize, 0, px(layout.headerDp), 0, 0)
                result.addView(R.id.upcomingRows, heading)
            }
            val visible = items.take(layout.capacity)
            for ((index, item) in visible.withIndex()) {
                val event = item.event
                val days = ChronoUnit.DAYS.between(snapshot.today, item.target.toLocalDate())
                val count = when {
                    days == 0L -> context.getString(R.string.status_today)
                    else -> context.getString(R.string.widget_counter_days, days.toString())
                }
                val clock = if (event.eventTime != null && days <= 1)
                    android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date.from(item.target.toInstant()))
                    else null
                val wire = EventTransport.wireId(event.id)
                val intent = Intent(context, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_EVENT_ID, wire)
                val date = if (layout.date) item.target.format(java.time.format.DateTimeFormatter
                    .ofLocalizedDate(java.time.format.FormatStyle.SHORT)
                    .withLocale(context.resources.configuration.locales[0])) else null
                val detail = listOfNotNull(date, clock).joinToString(" · ").ifEmpty { null }
                result.addView(R.id.upcomingRows, row(EventTransport.preview(event.title), count,
                    if (layout.icons && options.custom.showIcon) EventIconPresentation.drawableRes(event.icon) else null,
                    intent, "event/" + Uri.encode(wire), layout, index, index < visible.lastIndex, detail,
                    layout.titleLines(height, visible.size, context.resources.configuration.fontScale, detail != null)))
            }
        }
        return result
    }

    private fun px(dp: Int) = (context.resources.displayMetrics.density * dp).toInt()

    private fun row(
        title: String, count: String, icon: Int?, intent: Intent, key: String,
        layout: UpcomingLayout, index: Int, divider: Boolean, detail: String?, titleLines: Int = 2,
    ): RemoteViews {
        val row = RemoteViews(context.packageName, R.layout.widget_upcoming_row)
        fun show(view: Int, visible: Boolean) =
            row.setViewVisibility(view, if (visible) View.VISIBLE else View.GONE)
        val event = count.isNotEmpty()
        val agenda = event && options.layout.design == UpcomingDesign.AGENDA
        val capsules = event && options.layout.design == UpcomingDesign.CAPSULES
        val accent = if (agenda && theme.solidColor == null) {
            val colors = if (theme.dark) DARK_ACCENTS else LIGHT_ACCENTS
            colors[index % colors.size]
        } else null
        row.setViewPadding(R.id.upcomingSize, 0, px(layout.rowDp), 0, 0)
        row.setTextViewText(R.id.upcomingTitle, title)
        row.setTextColor(R.id.upcomingTitle, theme.primaryTextColor)
        row.setInt(R.id.upcomingTitle, "setMaxLines", titleLines)
        show(R.id.upcomingDetail, detail != null)
        if (detail != null) {
            row.setTextViewText(R.id.upcomingDetail, detail)
            row.setTextColor(R.id.upcomingDetail, theme.secondaryTextColor)
        }
        show(R.id.upcomingLead, agenda)
        show(R.id.upcomingRule, agenda)
        show(R.id.upcomingCount, event && !agenda)
        show(R.id.upcomingDivider, capsules && divider)
        if (agenda) row.setInt(R.id.upcomingRule, "setBackgroundColor", theme.secondaryTextColor)
        if (capsules && divider) row.setInt(R.id.upcomingDivider, "setBackgroundColor", theme.secondaryTextColor)
        if (!capsules) row.setInt(R.id.upcomingCount, "setBackgroundColor", 0)
        val counter = if (agenda) R.id.upcomingLead else R.id.upcomingCount
        row.setTextViewText(counter, count)
        row.setTextColor(counter, if (accent != null && options.custom.countRgb == null) accent else theme.countTextColor)
        if (layout.compact && count.length > 4) {
            row.setTextViewTextSize(counter, android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        show(R.id.upcomingIcon, icon != null)
        if (icon != null) {
            row.setImageViewResource(R.id.upcomingIcon, icon)
            val tint = if (accent != null && options.custom.iconRgb == null) accent else theme.iconColor
            row.setInt(R.id.upcomingIcon, "setColorFilter", tint)
        }
        row.setContentDescription(R.id.upcomingRow,
            listOfNotNull(title, count, detail).filter { it.isNotEmpty() }.joinToString(", "))
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            intent.data = Uri.parse("countaway://upcoming/$id/$key")
            row.setOnClickPendingIntent(R.id.upcomingRow, PendingIntent.getActivity(context, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
        return row
    }

    private companion object {
        val DARK_ACCENTS = intArrayOf(0xFF8DECD6.toInt(), 0xFFFFC698.toInt(), 0xFFBEC8FF.toInt(), 0xFFFFB7DA.toInt())
        val LIGHT_ACCENTS = intArrayOf(0xFF085753.toInt(), 0xFF833A10.toInt(), 0xFF373D84.toInt(), 0xFF842451.toInt())
    }
}
