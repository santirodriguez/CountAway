package com.santiagorodriguez.countaway.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetCustomizationEditorTest {
    @Test fun exactRgbAcceptsBlackAndMixedCase() {
        assertEquals(0, WidgetCustomizationEditor.parseHex("#000000"))
        assertEquals(0xB8C7D2, WidgetCustomizationEditor.parseHex(" b8C7d2 "))
    }

    @Test fun rgbRejectsPartialColorsAlphaAndOtherCharacters() {
        for (input in listOf("", "#fff", "#FFB8C7D2", "##B8C7D2", "#G8C7D2", "１２３４５６")) {
            assertNull(input, WidgetCustomizationEditor.parseHex(input))
        }
    }
}
