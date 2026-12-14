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
) {
    fun encode() = listOf(filter.orEmpty(), appearance.storageKey, background.storageKey,
        custom.encode().orEmpty()).joinToString("|")

    companion object {
        fun decode(value: String?): UpcomingStyle? {
            val parts = value?.split('|') ?: return null
            if (parts.size != 4) return null
            return UpcomingStyle(parts[0].ifEmpty { null }, WidgetAppearance.fromStorageKey(parts[1]),
                WidgetBackground.fromStorageKey(parts[2]),
                WidgetCustomization.decode(parts[3].ifEmpty { null }) ?: return null)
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
    private val options = style ?: UpcomingStyle()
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

    fun render(width: Int, height: Int): RemoteViews {
        val layout = UpcomingLayout.plan(width, height, context.resources.configuration.fontScale)
        val result = RemoteViews(context.packageName, R.layout.widget_upcoming)
        if (!WidgetBackgroundRenderer.applySolid(result, R.id.upcomingBackground, theme.solidColor)) {
            result.setImageViewBitmap(R.id.upcomingBackground, WidgetBackgroundRenderer.render(
                context.applicationContext, options.background, theme.dark, width, height))
        }
        result.removeAllViews(R.id.upcomingRows)
        val notice = if (layout.capacity == 0) R.string.upcoming_small else message
        if (notice != null) {
            val destination = when (notice) {
                R.string.widget_no_upcoming -> EditorActivity::class.java
                R.string.widget_data_error -> MainActivity::class.java
                else -> UpcomingConfigActivity::class.java
            }
            val intent = Intent(context, destination).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            result.addView(R.id.upcomingRows, row(context.getString(notice), "", null, intent, "state/$notice"))
        } else {
            for (item in items.take(layout.capacity)) {
                val event = item.event
                val days = ChronoUnit.DAYS.between(snapshot.today, item.target.toLocalDate())
                val count = when {
                    days == 0L -> context.getString(R.string.status_today)
                    days == 1L && !layout.compact -> context.getString(R.string.status_tomorrow)
                    else -> context.getString(R.string.widget_counter_days, days.toString())
                }
                val clock = if (event.eventTime != null && days <= 1)
                    android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date.from(item.target.toInstant()))
                    else null
                val wire = EventTransport.wireId(event.id)
                val intent = Intent(context, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_EVENT_ID, wire)
                result.addView(R.id.upcomingRows, row(EventTransport.preview(event.title),
                    listOfNotNull(count, clock).joinToString("\n"),
                    if (layout.icons && options.custom.showIcon) EventIconPresentation.drawableRes(event.icon) else null,
                    intent, "event/" + Uri.encode(wire)))
            }
        }
        return result
    }

    private fun row(title: String, count: String, icon: Int?, intent: Intent, key: String): RemoteViews {
        val row = RemoteViews(context.packageName, R.layout.widget_upcoming_row)
        row.setTextViewText(R.id.upcomingTitle, title)
        row.setTextColor(R.id.upcomingTitle, theme.primaryTextColor)
        row.setTextViewText(R.id.upcomingCount, count)
        row.setTextColor(R.id.upcomingCount, theme.countTextColor)
        row.setViewVisibility(R.id.upcomingIcon, if (icon == null) View.GONE else View.VISIBLE)
        if (icon != null) {
            row.setImageViewResource(R.id.upcomingIcon, icon)
            row.setInt(R.id.upcomingIcon, "setColorFilter", theme.iconColor)
        }
        row.setContentDescription(R.id.upcomingRow, listOf(title, count).filter { it.isNotEmpty() }.joinToString(", "))
        if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            intent.data = Uri.parse("countaway://upcoming/$id/$key")
            row.setOnClickPendingIntent(R.id.upcomingRow, PendingIntent.getActivity(context, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
        return row
    }
}
