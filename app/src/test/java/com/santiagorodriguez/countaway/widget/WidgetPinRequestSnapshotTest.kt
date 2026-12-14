package com.santiagorodriguez.countaway.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetPinRequestSnapshotTest {
    @Test
    fun callbackDataRoundTripPreservesExactRequest() {
        val snapshot = WidgetPinRequestSnapshot.create(
            eventId = "trip / buenos aires?2026",
            style = WidgetStyleSelection(
                appearance = WidgetAppearance.DARK,
                background = WidgetBackground.MONOGRAM,
                customization = WidgetCustomization(countRgb = 0, titleRgb = 0xB0C0D0, solidRgb = 0, iconRgb = 0xff88cc, showIcon = false),
            ),
            requestToken = "request / token?one",
            family = WidgetFamily.TIME,
            timeFormat = TimeWidgetFormat.FULL_COUNTER,
        )

        assertTrue(snapshot.callbackData().contains("&format=live-counter"))
        assertEquals(
            snapshot,
            WidgetPinRequestSnapshot.fromCallbackData(snapshot.callbackData()),
        )
    }

    @Test
    fun oldCallbacksDefaultToDaysAndUnknownFamiliesAreRejected() {
        val old = "countaway://widget/pin/request?event=event-a&appearance=light&background=classic"
        assertEquals(WidgetFamily.DAYS, WidgetPinRequestSnapshot.fromCallbackData(old)?.family)
        assertEquals(WidgetCustomization.DEFAULT, WidgetPinRequestSnapshot.fromCallbackData(old)?.style?.customization)
        assertNull(WidgetPinRequestSnapshot.fromCallbackData("$old&customization=invalid"))
        assertNull(WidgetPinRequestSnapshot.fromCallbackData("$old&family=unknown"))
        assertEquals(TimeWidgetFormat.HOURS,
            WidgetPinRequestSnapshot.fromCallbackData("$old&family=time&hours=1")?.timeFormat)
        assertEquals(TimeWidgetFormat.DAYS_HOURS,
            WidgetPinRequestSnapshot.fromCallbackData("$old&family=time")?.timeFormat)
        assertNull(WidgetPinRequestSnapshot.fromCallbackData("$old&family=time&format=unknown"))
    }

    @Test
    fun differentRequestsRemainIsolated() {
        val first = WidgetPinRequestSnapshot.create(
            eventId = "event-a",
            style = WidgetStyleSelection(
                appearance = WidgetAppearance.LIGHT,
                background = WidgetBackground.FOREST,
            ),
            requestToken = "request-a",
        )
        val second = WidgetPinRequestSnapshot.create(
            eventId = "event-b",
            style = WidgetStyleSelection(
                appearance = WidgetAppearance.DARK,
                background = WidgetBackground.PULSE,
            ),
            requestToken = "request-b",
        )

        assertNotEquals(first.callbackData(), second.callbackData())
        assertEquals(first, WidgetPinRequestSnapshot.fromCallbackData(first.callbackData()))
        assertEquals(second, WidgetPinRequestSnapshot.fromCallbackData(second.callbackData()))
    }

    @Test
    fun historicalLongIdsStayOutOfCallbackUris() {
        val id = "legacy-" + "X".repeat(1_100_000)
        val snapshot = WidgetPinRequestSnapshot.create(id,
            WidgetStyleSelection(WidgetAppearance.DARK, WidgetBackground.FOREST))
        assertEquals(74, snapshot.eventId.length)
        assertEquals(snapshot, WidgetPinRequestSnapshot.fromCallbackData(snapshot.callbackData()))
        org.junit.Assert.assertTrue(snapshot.callbackData().length < 300)
        assertNotEquals(id, snapshot.eventId)
    }

    @Test
    fun malformedOrIncompleteCallbackDataIsRejected() {
        assertNull(WidgetPinRequestSnapshot.fromCallbackData(null))
        assertNull(WidgetPinRequestSnapshot.fromCallbackData(""))
        assertNull(WidgetPinRequestSnapshot.fromCallbackData("https://widget/pin/request"))
        assertNull(
            WidgetPinRequestSnapshot.fromCallbackData(
                "countaway://widget/pin/request?event=event-a&appearance=light",
            ),
        )
    }
}
