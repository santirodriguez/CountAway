package com.santiagorodriguez.countaway.widget

import android.content.Context
import com.santiagorodriguez.countaway.ui.ThemeManager

data class WidgetStyleSelection(
    val appearance: WidgetAppearance = WidgetAppearance.SYSTEM,
    val background: WidgetBackground = WidgetBackground.MONOGRAM,
    val customization: WidgetCustomization = WidgetCustomization.DEFAULT,
) {
    companion object {
        val FACTORY = WidgetStyleSelection()
    }
}

internal object WidgetStyleSelectionResolver {
    inline fun initial(existing: WidgetConfiguration?, defaults: () -> WidgetStyleSelection): WidgetStyleSelection =
        if (existing == null) defaults()
        else WidgetStyleSelection(existing.appearance, existing.background, existing.customization)

    fun restore(
        baseline: WidgetStyleSelection,
        appearanceName: String?,
        backgroundName: String?,
    ): WidgetStyleSelection = baseline.copy(
        appearance = WidgetAppearance.entries.firstOrNull { it.name == appearanceName }
            ?: baseline.appearance,
        background = WidgetBackground.entries.firstOrNull { it.name == backgroundName }
            ?: baseline.background,
    )
}

internal fun WidgetConfiguration?.styleOrDefaults(context: Context): WidgetStyleSelection =
    WidgetStyleSelectionResolver.initial(this) { WidgetDefaultsPreferences(context).get() }

class WidgetDefaultsPreferences(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(
        FILE_NAME,
        Context.MODE_PRIVATE,
    )

    // Only new instances inherit the app choice. A stored SYSTEM follows the device.
    fun get(): WidgetStyleSelection {
        val appearance = preferences.getString(KEY_APPEARANCE, null)
        val background = preferences.getString(KEY_BACKGROUND, null)
        return WidgetStyleSelection(
            appearance = if (appearance != null) WidgetAppearance.fromStorageKey(appearance)
                else when (ThemeManager.savedTheme(appContext)) {
                    ThemeManager.AppTheme.DARK -> WidgetAppearance.DARK
                    ThemeManager.AppTheme.LIGHT -> WidgetAppearance.LIGHT
                    ThemeManager.AppTheme.SYSTEM, null -> WidgetAppearance.SYSTEM
                },
            background = if (background == null) WidgetStyleSelection.FACTORY.background
                else WidgetBackground.fromStorageKey(background),
        )
    }

    fun save(selection: WidgetStyleSelection) {
        preferences.edit()
            .putString(KEY_APPEARANCE, selection.appearance.storageKey)
            .putString(KEY_BACKGROUND, selection.background.storageKey)
            .apply()
    }

    private companion object {
        const val FILE_NAME = "countaway_widget_defaults"
        const val KEY_APPEARANCE = "appearance"
        const val KEY_BACKGROUND = "background"
    }
}
