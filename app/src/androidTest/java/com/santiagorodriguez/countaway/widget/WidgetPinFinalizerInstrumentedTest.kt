package com.santiagorodriguez.countaway.widget

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WidgetPinFinalizerInstrumentedTest {
    @Test
    fun validSnapshotPersistsBeforeProviderVisibilityIsAvailable() {
        withIsolatedContext { context ->
            val appWidgetId = 841_001
            val repository = CountdownRepository(context)
            val widgetPreferences = WidgetPreferences(context)
            val defaultsPreferences = WidgetDefaultsPreferences(context)
            val originalDefaults = defaultsPreferences.get()
            val event = event("event-a")
            val style = WidgetStyleSelection(
                appearance = WidgetAppearance.DARK,
                background = WidgetBackground.PULSE,
                customization = WidgetCustomization(countRgb = 0, solidRgb = 0, showTitle = false),
            )
            repository.save(listOf(event))
            widgetPreferences.remove(appWidgetId)

            try {
                val snapshot = WidgetPinRequestSnapshot.create(
                    eventId = event.id,
                    style = style,
                    requestToken = "not-yet-visible-widget",
                )
                assertEquals(WidgetPinFinalizeResult.APPLIED, WidgetPinFinalizer.finalize(context, appWidgetId, snapshot))
                assertEquals(WidgetPinFinalizeResult.ALREADY_MATCHING, WidgetPinFinalizer.finalize(context, appWidgetId, snapshot))

                assertEquals(
                    WidgetConfiguration(
                        eventId = event.id,
                        appearance = style.appearance,
                        background = style.background,
                        eventSelection = WidgetEventSelection.FIXED,
                        customization = style.customization,
                    ),
                    widgetPreferences.get(appWidgetId),
                )
                assertEquals(style.copy(customization = WidgetCustomization.DEFAULT), defaultsPreferences.get())

                val newer = WidgetStyleSelection(WidgetAppearance.LIGHT, WidgetBackground.CLASSIC)
                defaultsPreferences.save(newer)
                assertEquals(WidgetPinFinalizeResult.ALREADY_MATCHING, WidgetPinFinalizer.finalize(context, appWidgetId, snapshot))
                assertEquals(newer, defaultsPreferences.get())

                val edited = style.customization.copy(showIcon = false)
                widgetPreferences.save(appWidgetId, event.id, style.appearance, style.background,
                    WidgetEventSelection.FIXED, customization = edited)
                assertEquals(WidgetPinFinalizeResult.CONFLICT, WidgetPinFinalizer.finalize(context, appWidgetId, snapshot))
                assertEquals(edited, widgetPreferences.get(appWidgetId)?.customization)
            } finally {
                widgetPreferences.remove(appWidgetId)
                defaultsPreferences.save(originalDefaults)
                WidgetUpdateScheduler.cancel(context)
            }
        }
    }

    @Test
    fun archivedEventRejectsLatePinWithoutChangingExistingWidgetsOrDefaults() {
        withIsolatedContext { context ->
            val id = 841_004
            val item = event("archived").copy(archived = true)
            CountdownRepository(context).save(listOf(item))
            val prefs = WidgetPreferences(context)
            val defaults = WidgetDefaultsPreferences(context)
            val before = defaults.get()
            val request = WidgetPinRequestSnapshot.create(item.id, WidgetStyleSelection(background = WidgetBackground.PULSE))
            prefs.remove(id)
            try {
                assertEquals(WidgetPinFinalizeResult.EVENT_MISSING, WidgetPinFinalizer.finalize(context, id, request))
                assertNull(prefs.get(id))
                prefs.save(id, item.id, WidgetAppearance.LIGHT, WidgetBackground.CLASSIC, WidgetEventSelection.FIXED)
                val existing = prefs.get(id)
                WidgetPinFinalizer.finalize(context, id, request)
                assertEquals(existing, prefs.get(id))
                assertEquals(before, defaults.get())
            } finally {
                prefs.remove(id)
            }
        }
    }

    @Test
    fun deletedEventDoesNotCreateWidgetConfigurationOrChangeLastUsedStyle() {
        withIsolatedContext { context ->
            val appWidgetId = 841_002
            val widgetPreferences = WidgetPreferences(context)
            val defaultsPreferences = WidgetDefaultsPreferences(context)
            val originalDefaults = defaultsPreferences.get()
            widgetPreferences.remove(appWidgetId)

            try {
                assertEquals(
                    WidgetPinFinalizeResult.EVENT_MISSING,
                    WidgetPinFinalizer.finalize(
                        context = context,
                        appWidgetId = appWidgetId,
                        snapshot = WidgetPinRequestSnapshot.create(
                            eventId = "missing-event",
                            style = WidgetStyleSelection(
                                appearance = WidgetAppearance.LIGHT,
                                background = WidgetBackground.FOREST,
                            ),
                            requestToken = "deleted-event",
                        ),
                    ),
                )

                assertNull(widgetPreferences.get(appWidgetId))
                assertEquals(originalDefaults, defaultsPreferences.get())
            } finally {
                widgetPreferences.remove(appWidgetId)
                defaultsPreferences.save(originalDefaults)
                WidgetUpdateScheduler.cancel(context)
            }
        }
    }

    @Test
    fun timeRemovedWhilePinIsPendingDoesNotWriteWidgetPreferences() {
        withIsolatedContext { context ->
            val id = 841_003
            val event = event("untimed-event")
            CountdownRepository(context).save(listOf(event))
            val preferences = WidgetPreferences(context)
            preferences.remove(id)
            val snapshot = WidgetPinRequestSnapshot.create(event.id,
                WidgetStyleSelection(WidgetAppearance.DARK, WidgetBackground.PULSE),
                family = WidgetFamily.TIME)

            assertEquals(WidgetPinFinalizeResult.EVENT_MISSING,
                WidgetPinFinalizer.finalize(context, id, snapshot))
            assertNull(preferences.get(id))
        }
    }

    private fun withIsolatedContext(block: (Context) -> Unit) {
        val targetContext = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedFilesDir = File(
            targetContext.cacheDir,
            "widget-pin-finalizer-" + UUID.randomUUID(),
        )
        val context = object : ContextWrapper(targetContext) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = isolatedFilesDir
        }

        try {
            block(context)
        } finally {
            isolatedFilesDir.deleteRecursively()
        }
    }

    private fun event(id: String): CountdownEvent = CountdownEvent(
        id = id,
        title = "Pinned countdown",
        date = LocalDate.of(2026, 12, 24),
        type = EventType.EVENT,
        createdAt = Instant.parse("2026-09-23T00:00:00Z"),
    )
}
