package com.santiagorodriguez.countaway.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetCustomizationTest {
    @Test
    fun independentIconColorSurvivesPersistence() {
        val custom = WidgetCustomization(iconRgb = 0, titleRgb = 0xabcdef, showIcon = false)
        assertEquals(custom, WidgetCustomization.decode(custom.encode()))
        assertNull(WidgetCustomization.decode(",,,1,1,"))
        assertNull(WidgetCustomization.decode(",,,1,1,ffffff,0"))
        assertNull(WidgetCustomization.decode(",,,1,1,1000000"))
    }

    @Test
    fun automaticAndBlackHaveDifferentEncodings() {
        assertNull(WidgetCustomization.DEFAULT.encode())
        assertEquals(WidgetCustomization.DEFAULT, WidgetCustomization.decode(null))
        val custom = WidgetCustomization(countRgb = 0, solidRgb = 0, showTitle = false)
        assertEquals("0,,0,1,0", custom.encode())
        assertEquals(custom, WidgetCustomization.decode(custom.encode()))
    }

    @Test
    fun malformedOrOutOfRangeValuesAreRejected() {
        for (invalid in listOf("", "-1,,,1,1", "1000000,,,1,1", "a,,z,1,1", ",,,2,1", ",,,1,1,extra")) {
            assertNull(invalid, WidgetCustomization.decode(invalid))
        }
    }

    @Test
    fun selectionRestorationRetainsCustomization() {
        val custom = WidgetCustomization(titleRgb = 0xABCDEF, showIcon = false)
        val baseline = WidgetStyleSelection(customization = custom)
        val restored = WidgetStyleSelectionResolver.restore(baseline, "DARK", "HORIZON")
        assertEquals(WidgetStyleSelection(WidgetAppearance.DARK, WidgetBackground.HORIZON, custom), restored)
    }
}
