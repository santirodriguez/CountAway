package com.santiagorodriguez.countaway.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetStyleSelectionTest {
    @Test
    fun factoryStyleIsRidgeSystem() {
        assertEquals(WidgetAppearance.SYSTEM, WidgetStyleSelection.FACTORY.appearance)
        assertEquals(WidgetBackground.MONOGRAM, WidgetStyleSelection.FACTORY.background)
    }

    @Test
    fun newConfigurationUsesSavedDefaults() {
        val defaults = WidgetStyleSelection(
            appearance = WidgetAppearance.LIGHT,
            background = WidgetBackground.MONOGRAM,
        )

        assertEquals(defaults, WidgetStyleSelectionResolver.initial(null) { defaults })
    }

    @Test
    fun existingConfigurationWinsOverCurrentDefaults() {
        val custom = WidgetCustomization(solidRgb = 0, opacity = 50, numbersOnly = true)
        val existing = WidgetConfiguration("event", WidgetAppearance.DARK,
            WidgetBackground.CLASSIC, customization = custom)

        assertEquals(WidgetStyleSelection(WidgetAppearance.DARK, WidgetBackground.CLASSIC, custom),
            WidgetStyleSelectionResolver.initial(existing) { error("Existing widgets must not read defaults") })
    }

    @Test
    fun restoredDraftWinsOverExistingConfiguration() {
        val existing = WidgetStyleSelection(
            appearance = WidgetAppearance.DARK,
            background = WidgetBackground.FOREST,
        )
        val restored = WidgetStyleSelectionResolver.restore(
            baseline = existing,
            appearanceName = WidgetAppearance.LIGHT.name,
            backgroundName = WidgetBackground.MONOGRAM.name,
        )

        assertEquals(WidgetAppearance.LIGHT, restored.appearance)
        assertEquals(WidgetBackground.MONOGRAM, restored.background)
    }

    @Test
    fun invalidRestoredFieldsFallBackIndependentlyToBaseline() {
        val baseline = WidgetStyleSelection(
            appearance = WidgetAppearance.DARK,
            background = WidgetBackground.FOREST,
        )

        assertEquals(
            WidgetStyleSelection(
                appearance = WidgetAppearance.DARK,
                background = WidgetBackground.MONOGRAM,
            ),
            WidgetStyleSelectionResolver.restore(
                baseline = baseline,
                appearanceName = "future_appearance",
                backgroundName = WidgetBackground.MONOGRAM.name,
            ),
        )
        assertEquals(
            WidgetStyleSelection(
                appearance = WidgetAppearance.LIGHT,
                background = WidgetBackground.FOREST,
            ),
            WidgetStyleSelectionResolver.restore(
                baseline = baseline,
                appearanceName = WidgetAppearance.LIGHT.name,
                backgroundName = null,
            ),
        )
    }
}
