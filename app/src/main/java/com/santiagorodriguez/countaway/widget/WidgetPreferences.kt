package com.santiagorodriguez.countaway.widget

import android.content.Context
import android.content.SharedPreferences

data class WidgetConfiguration(
    val eventId: String?,
    val appearance: WidgetAppearance,
    val background: WidgetBackground = WidgetBackground.CLASSIC,
    val eventSelection: WidgetEventSelection = WidgetEventSelection.FIXED,
    val timeFormat: TimeWidgetFormat = TimeWidgetFormat.LEGACY,
    val customization: WidgetCustomization = WidgetCustomization.DEFAULT,
)

class WidgetPreferences(context: Context) {
    private val preferences = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun get(appWidgetId: Int): WidgetConfiguration? = synchronized(preferences) {
        val eventSelection = WidgetEventSelection.fromStorageKey(
            preferences.getString(selectionKey(appWidgetId), null),
        )
        val eventId = preferences.getString(eventKey(appWidgetId), null)
        if (eventSelection == WidgetEventSelection.FIXED && eventId == null) return@synchronized null

        WidgetConfiguration(
            eventId = eventId,
            appearance = WidgetAppearance.fromStorageKey(preferences.getString(appearanceKey(appWidgetId), null)),
            background = WidgetBackground.fromStorageKey(preferences.getString(backgroundKey(appWidgetId), null)),
            eventSelection = eventSelection,
            timeFormat = TimeWidgetFormat.fromKey(preferences.getString(formatKey(appWidgetId), null))
                ?: when {
                    preferences.getBoolean(hoursKey(appWidgetId), false) -> TimeWidgetFormat.HOURS
                    preferences.getBoolean(dayKey(appWidgetId), false) -> TimeWidgetFormat.DAYS_HOURS
                    else -> TimeWidgetFormat.LEGACY
                },
            customization = WidgetCustomization.decode(
                runCatching { preferences.getString(customizationKey(appWidgetId), null) }.getOrNull(),
            ) ?: WidgetCustomization.DEFAULT,
        )
    }

    fun save(
        appWidgetId: Int,
        eventId: String?,
        appearance: WidgetAppearance,
        background: WidgetBackground,
        eventSelection: WidgetEventSelection,
        timeFormat: TimeWidgetFormat = TimeWidgetFormat.LEGACY,
        customization: WidgetCustomization = WidgetCustomization.DEFAULT,
    ) {
        synchronized(preferences) {
            preferences.edit().write(appWidgetId, WidgetConfiguration(
                eventId, appearance, background, eventSelection, timeFormat, customization,
            )).apply()
        }
    }

    /** Returns the existing configuration if another path already configured this ID. */
    internal fun saveIfAbsent(appWidgetId: Int, configuration: WidgetConfiguration): WidgetConfiguration? =
        synchronized(preferences) {
            val existing = get(appWidgetId)
            if (existing == null) preferences.edit().write(appWidgetId, configuration).apply()
            existing
        }

    fun remap(oldAppWidgetId: Int, newAppWidgetId: Int) {
        if (oldAppWidgetId == newAppWidgetId) return
        synchronized(preferences) {
            val configuration = get(oldAppWidgetId)
            val editor = preferences.edit().clearWidget(oldAppWidgetId)
            if (configuration == null) editor.clearWidget(newAppWidgetId)
            else editor.write(newAppWidgetId, configuration)
            editor.apply()
        }
    }

    fun remove(appWidgetId: Int) {
        synchronized(preferences) {
            preferences.edit().clearWidget(appWidgetId).apply()
        }
    }

    private fun SharedPreferences.Editor.write(id: Int, configuration: WidgetConfiguration) =
        putString(formatKey(id), configuration.timeFormat.key)
            .remove(dayKey(id))
            .remove(hoursKey(id))
            .putString(eventKey(id), configuration.eventId)
            .putString(appearanceKey(id), configuration.appearance.storageKey)
            .putString(backgroundKey(id), configuration.background.storageKey)
            .putString(selectionKey(id), configuration.eventSelection.storageKey)
            .putString(customizationKey(id), configuration.customization.encode())

    private fun SharedPreferences.Editor.clearWidget(id: Int) =
        remove(formatKey(id))
            .remove(dayKey(id))
            .remove(hoursKey(id))
            .remove(eventKey(id))
            .remove(appearanceKey(id))
            .remove(backgroundKey(id))
            .remove(selectionKey(id))
            .remove(customizationKey(id))

    private fun customizationKey(id: Int) = "widget_${id}_customization"
    private fun formatKey(id: Int) = "widget_${id}_time_format"
    private fun dayKey(id: Int) = "widget_${id}_day_clock"
    private fun hoursKey(id: Int) = "widget_${id}_hours"
    private fun eventKey(appWidgetId: Int) = "widget_${appWidgetId}_event"
    private fun appearanceKey(appWidgetId: Int) = "widget_${appWidgetId}_appearance"
    private fun backgroundKey(appWidgetId: Int) = "widget_${appWidgetId}_background"
    private fun selectionKey(appWidgetId: Int) = "widget_${appWidgetId}_selection"

    private companion object {
        const val FILE_NAME = "countaway_widgets"
    }
}
