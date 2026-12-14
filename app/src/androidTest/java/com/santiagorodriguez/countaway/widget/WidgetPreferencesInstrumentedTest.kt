package com.santiagorodriguez.countaway.widget

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetPreferencesInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun hostRestoreRemapsConfigurationAndClearsOldId() {
        val preferences = WidgetPreferences(context)
        val oldId = 730_001
        val newId = 730_002
        preferences.remove(oldId)
        preferences.remove(newId)

        val custom = WidgetCustomization(countRgb = 0, solidRgb = 0, showIcon = false, showTitle = false)
        try {
            preferences.save(newId, "stale-event", WidgetAppearance.LIGHT, WidgetBackground.SUNSET,
                WidgetEventSelection.FIXED, TimeWidgetFormat.HOURS, WidgetCustomization(titleRgb = 0xFEDCBA))
            preferences.save(
                appWidgetId = oldId,
                eventId = "event-restored",
                appearance = WidgetAppearance.DARK,
                background = WidgetBackground.FOREST,
                eventSelection = WidgetEventSelection.FIXED,
                customization = custom,
            )

            assertEquals(custom, WidgetPreferences(context).get(oldId)?.customization)
            assertEquals(WidgetCustomization(titleRgb = 0xFEDCBA), preferences.get(newId)?.customization)
            preferences.remap(oldId, newId)

            assertNull(preferences.get(oldId))
            assertEquals(
                WidgetConfiguration(
                    eventId = "event-restored",
                    appearance = WidgetAppearance.DARK,
                    background = WidgetBackground.FOREST,
                    eventSelection = WidgetEventSelection.FIXED,
                    customization = custom,
                ),
                preferences.get(newId),
            )
        } finally {
            preferences.remove(oldId)
            preferences.remove(newId)
        }
    }

    @Test
    fun legacyFormatsAndCorruptCustomizationReadWithoutChangingStoredKeys() {
        val preferences = WidgetPreferences(context)
        val raw = context.getSharedPreferences("countaway_widgets", Context.MODE_PRIVATE)
        val id = 730_003
        preferences.remove(id)

        try {
            raw.edit()
                .putString("widget_${id}_event", "legacy")
                .putBoolean("widget_${id}_day_clock", true)
                .apply()
            assertEquals(TimeWidgetFormat.DAYS_HOURS, preferences.get(id)?.timeFormat)
            assertEquals(WidgetCustomization.DEFAULT, preferences.get(id)?.customization)
            raw.edit().putBoolean("widget_${id}_hours", true).apply()
            assertEquals(TimeWidgetFormat.HOURS, preferences.get(id)?.timeFormat)
            raw.edit()
                .putString("widget_${id}_time_format", "live-counter")
                .putInt("widget_${id}_customization", -1)
                .apply()
            assertEquals(TimeWidgetFormat.FULL_COUNTER, preferences.get(id)?.timeFormat)
            assertEquals(WidgetCustomization.DEFAULT, preferences.get(id)?.customization)
            assertEquals(-1, raw.getInt("widget_${id}_customization", 0))
            assertEquals(true, raw.getBoolean("widget_${id}_hours", false))

            preferences.save(id, null, WidgetAppearance.SYSTEM, WidgetBackground.CLASSIC,
                WidgetEventSelection.NEXT, customization = WidgetCustomization(titleRgb = 0))
            assertEquals(WidgetConfiguration(null, WidgetAppearance.SYSTEM,
                eventSelection = WidgetEventSelection.NEXT, customization = WidgetCustomization(titleRgb = 0)),
                preferences.get(id))
            preferences.remove(id)
            assertNull(preferences.get(id))
            assertEquals(false, raw.contains("widget_${id}_customization"))
        } finally {
            preferences.remove(id)
        }
    }
}
