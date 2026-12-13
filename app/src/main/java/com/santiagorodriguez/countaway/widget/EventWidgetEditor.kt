package com.santiagorodriguez.countaway.widget

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.widget.LinearLayout
import android.widget.ScrollView
import com.santiagorodriguez.countaway.R

internal class EventWidgetEditor(private val activity: Activity, private val eventId: String) {
    private val manager = AppWidgetManager.getInstance(activity)
    private val preferences = WidgetPreferences(activity.applicationContext)

    private fun matches(family: WidgetFamily, id: Int) =
        preferences.get(id)?.eventId == eventId &&
            WidgetInstanceValidator.isOwnedBy(manager, id, family.provider(activity))

    private fun choices() = WidgetFamily.entries.flatMap { family ->
        runCatching { manager.getAppWidgetIds(family.provider(activity)) }.getOrDefault(intArrayOf())
            .filter { matches(family, it) }.sorted().map { family to it }
    }

    fun hasWidgets() = choices().isNotEmpty()

    private fun open(family: WidgetFamily, id: Int) {
        if (matches(family, id)) activity.startActivity(Intent(activity, family.configClass)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
    }

    fun show() {
        val items = choices()
        if (items.isEmpty()) return
        if (items.size == 1) return open(items.first().first, items.first().second)
        val rows = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val dialog = AlertDialog.Builder(activity).setTitle(R.string.widget_home_edit_existing)
            .setView(ScrollView(activity).apply { addView(rows) })
            .setNegativeButton(android.R.string.cancel, null).create()
        val gap = (8 * activity.resources.displayMetrics.density).toInt()
        rows.setPadding(gap, gap, gap, gap)
        for ((family, id) in items) {
            val config = preferences.get(id) ?: continue
            val format = if (family == WidgetFamily.TIME) config.timeFormat.label else R.string.widget_home_days
            val style = if (config.customization.solidRgb == null) WidgetStyleLabels.background(config.background)
                else R.string.widget_customize_solid_color
            val label = listOf(activity.getString(format), activity.getString(style), "#$id").joinToString(" · ")
            val selection = WidgetStyleSelection(config.appearance, config.background, config.customization)
            rows.addView(activity.widgetStyleCard(selection, config.background, false,
                config.customization.solidRgb, label) {
                dialog.dismiss()
                open(family, id)
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = gap })
        }
        dialog.show()
    }
}
