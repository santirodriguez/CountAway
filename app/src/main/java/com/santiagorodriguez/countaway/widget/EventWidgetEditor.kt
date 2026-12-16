package com.santiagorodriguez.countaway.widget

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.data.EventTransport
import com.santiagorodriguez.countaway.model.CountdownDocument
import com.santiagorodriguez.countaway.ui.DialogChoice
import com.santiagorodriguez.countaway.ui.DialogChoiceAdapter
import com.santiagorodriguez.countaway.ui.EventIconPresentation

/** List installed instances, including automatic countdowns and filtered Upcoming lists. */
internal class EventWidgetEditor(private val activity: Activity, private val document: CountdownDocument) {
    private val manager = AppWidgetManager.getInstance(activity)
    private val preferences = WidgetPreferences(activity.applicationContext)
    private data class Entry(val id: Int, val provider: ComponentName, val config: Class<*>, val choice: DialogChoice)

    private fun ids(provider: ComponentName) =
        runCatching { manager.getAppWidgetIds(provider) }.getOrDefault(intArrayOf()).sorted()
            .filter { WidgetInstanceValidator.isOwnedBy(manager, it, provider) }

    private val entries by lazy {
        buildList {
            for (family in WidgetFamily.entries) {
                val provider = family.provider(activity)
                for (id in ids(provider)) {
                    val config = preferences.get(id) ?: continue
                    val event = EventTransport.resolve(document.events, config.eventId)
                    val title = when {
                        config.eventSelection == WidgetEventSelection.NEXT -> activity.getString(R.string.widget_next_countdown)
                        event != null -> EventTransport.preview(event.title).toString()
                        else -> activity.getString(R.string.widget_select_event)
                    }
                    val format = if (family == WidgetFamily.TIME) config.timeFormat.label else R.string.widget_home_days
                    val style = if (config.customization.solidRgb == null) WidgetStyleLabels.background(config.background)
                        else R.string.widget_customize_solid_color
                    val detail = listOf(activity.getString(format), activity.getString(style), "#$id").joinToString(" · ")
                    val icon = event?.let { EventIconPresentation.drawableRes(it.icon) } ?: R.drawable.ic_home_calendar
                    add(Entry(id, provider, family.configClass, DialogChoice(title, icon, detail)))
                }
            }
            val provider = ComponentName(activity, UpcomingProvider::class.java)
            for (id in ids(provider)) {
                val style = UpcomingProvider.style(activity, id) ?: continue
                val filter = when (style.filter) {
                    null -> activity.getString(R.string.upcoming_all)
                    UpcomingSelection.UNTAGGED -> activity.getString(R.string.org_untagged)
                    else -> document.tags.find { it.id == style.filter }?.name ?: activity.getString(R.string.upcoming_missing)
                }
                val design = activity.getString(when (style.layout.design) {
                    UpcomingDesign.CAPSULES -> R.string.upcoming_capsules
                    UpcomingDesign.AGENDA -> R.string.upcoming_agenda
                    UpcomingDesign.ESSENTIAL -> R.string.upcoming_essential
                })
                add(Entry(id, provider, UpcomingConfigActivity::class.java, DialogChoice(
                    activity.getString(R.string.upcoming_name), R.drawable.ic_home_list, "$filter · $design · #$id")))
            }
        }
    }

    fun hasWidgets() = entries.isNotEmpty()

    fun show() {
        AlertDialog.Builder(activity).setTitle(R.string.widget_home_edit_existing)
            .setAdapter(DialogChoiceAdapter(activity, entries.map { it.choice }, checkable = false)) { _, index ->
                val item = entries[index]
                if (WidgetInstanceValidator.isOwnedBy(manager, item.id, item.provider)) {
                    activity.startActivity(Intent(activity, item.config)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, item.id))
                }
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }
}
