package com.santiagorodriguez.countaway.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.WindowInsetsController
import android.net.Uri
import androidx.test.filters.SdkSuppress
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withId
import com.santiagorodriguez.countaway.backup.AutoBackupEngine
import com.santiagorodriguez.countaway.backup.AutoBackupFiles
import com.santiagorodriguez.countaway.backup.AutoBackupScheduler
import com.santiagorodriguez.countaway.backup.AutoBackupStore
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.widget.ScrollView
import java.io.File
import java.util.Locale
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AutoBackupSettingsInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun backupSummaryExplainsRetentionAndFlexibleTimingInAllLanguages() {
        for (language in listOf("en", "es", "ca", "ja", "zh-Hans")) {
            val configuration = Configuration(context.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(language))
            }
            val localized = context.createConfigurationContext(configuration)
            val summary = localized.getString(R.string.auto_backup_description)
            val help = localized.getString(R.string.auto_backup_privacy)
            for (label in listOf(R.string.action_about, R.string.backup_import_short)) {
                assertTrue("$language: restore instructions must match the UI", help.contains(localized.getString(label)))
            }
            assertTrue("$language: verified copy target missing", summary.contains("7"))
            assertTrue("$language: Android scheduling caveat missing", summary.contains("Android"))
        }
    }

    @Test fun settingsRemainScrollableWithLargeTextInAllLanguagesAndThemes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val scales = listOf(1.3f, 2f)
            for (language in listOf("en", "es", "ca", "ja", "zh-Hans")) for (dark in listOf(false, true)) {
                for (scale in scales) for (widthDp in listOf(320, 390)) {
                    val config = Configuration(context.resources.configuration).apply {
                        setLocale(Locale.forLanguageTag(language))
                        fontScale = scale
                        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                            if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                    }
                    val themed = ContextThemeWrapper(
                        context.createConfigurationContext(config), context.applicationInfo.theme)
                    val root = LayoutInflater.from(themed)
                        .inflate(R.layout.activity_auto_backup_settings, null) as ScrollView
                    val density = themed.resources.displayMetrics.density
                    val w = (widthDp * density).toInt()
                    val h = (520 * density).toInt()
                    root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                    root.layout(0, 0, w, h)
                    val child = root.getChildAt(0)
                    assertTrue("Settings content wider than viewport", child.measuredWidth <= w)
                    for (id in listOf(R.id.autoBackupDefault, R.id.autoBackupChoose)) {
                        val button = root.findViewById<Button>(id)
                        assertTrue("Target too short for touch", button.height >= (48 * density).toInt())
                        assertTrue("Target exceeds viewport width", button.width <= w - (40 * density).toInt())
                    }
                    assertTrue("Privacy notes must be scrollable", child.height > root.height)
                    val back = root.findViewById<android.widget.ImageButton>(R.id.autoBackupBack)
                    assertTrue(back.width >= (48 * density).toInt() && back.height >= (48 * density).toInt())
                    assertTrue(back.isFocusable && !back.contentDescription.isNullOrBlank())
                    val icon = requireNotNull(back.drawable)
                    assertTrue(icon.intrinsicHeight <= back.height - back.paddingTop - back.paddingBottom)
                    assertTrue(icon.intrinsicWidth <= back.width - back.paddingLeft - back.paddingRight)
                    val privacy = root.findViewById<TextView>(R.id.autoBackupPrivacy)
                    assertEquals(themed.getString(R.string.auto_backup_privacy), privacy.text.toString())
                    val end = child.height - h
                    val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    try {
                        for (offset in listOf(0, end)) {
                            root.scrollTo(0, offset)
                            assertEquals(offset, root.scrollY)
                            val canvas = Canvas(image)
                            canvas.drawColor(themed.getColor(R.color.background))
                            // Detached roots have no parent to apply their scroll transform.
                            canvas.translate(0f, -root.scrollY.toFloat())
                            child.draw(canvas)
                            val edge = if (offset == 0) "" else "-bottom"
                            val name = "auto-backup-$language-$dark-$scale-$widthDp$edge.png"
                            val file = File(context.filesDir, "layout-evidence/$name")
                            file.parentFile!!.mkdirs()
                            file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                        }
                    } finally { image.recycle() }
                }
            }
        }
    }

    @Test fun actualSettingsWindowRendersReadableInLightAndDarkThemes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val appearance = context.getSharedPreferences("countaway_ui", Context.MODE_PRIVATE)
        val originalTheme = appearance.getString("theme", null)
        val folder = context.getSharedPreferences("countaway_auto_backups", Context.MODE_PRIVATE)
        val originalBackup = folder.getString("configuration_v1", null)
        try {
            folder.edit().remove("configuration_v1").commit()
            // On Oreo a toast from the preceding import can outlive its Activity
            // and obscure the privacy text in every capture of this short test.
            if (Build.VERSION.SDK_INT <= 27) Thread.sleep(4000)
            for (name in listOf("DARK", "LIGHT")) {
                appearance.edit().putString("theme", name).commit()
                ActivityScenario.launch<AutoBackupSettingsActivity>(
                    Intent(context, AutoBackupSettingsActivity::class.java)
                ).use { scenario ->
                    scenario.onActivity { screen ->
                        val expectsLightIcons = name == "DARK"
                        val lightStatusBar = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val flag = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            (requireNotNull(screen.window.insetsController).systemBarsAppearance
                                and flag) != 0
                        } else {
                            @Suppress("DEPRECATION")
                            val flag = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                            @Suppress("DEPRECATION")
                            (screen.window.decorView.systemUiVisibility and flag) != 0
                        }
                        assertEquals("System bar icon contrast must match app theme",
                            !expectsLightIcons, lightStatusBar)
                        @Suppress("DEPRECATION")
                        val legacyLightIcons =
                            (screen.window.decorView.systemUiVisibility and
                                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) != 0
                        assertEquals("Legacy icon mode must agree with actual theme",
                            !expectsLightIcons, legacyLightIcons)
                        assertEquals(screen.getString(R.string.auto_backup_off),
                            screen.findViewById<TextView>(R.id.autoBackupStatus).text.toString())
                        assertTrue(screen.findViewById<View>(R.id.autoBackupDefault).isShown)
                        assertTrue(screen.findViewById<View>(R.id.autoBackupChoose).isShown ||
                            screen.findViewById<ScrollView>(R.id.autoBackupRoot).getChildAt(0)
                                .height > screen.findViewById<ScrollView>(R.id.autoBackupRoot).height)
                    }
                    instrumentation.waitForIdleSync()
                    saveActualWindow(instrumentation, scenario, "auto-backup-window-$name-top.png", name == "DARK")
                    saveActualWindow(instrumentation, scenario, "auto-backup-window-$name-bottom.png", name == "DARK", bottom = true)
                }
            }
        } finally {
            val restoreTheme = appearance.edit()
            if (originalTheme == null) restoreTheme.remove("theme")
            else restoreTheme.putString("theme", originalTheme)
            restoreTheme.commit()
            val restoreFolder = folder.edit()
            if (originalBackup == null) restoreFolder.remove("configuration_v1")
            else restoreFolder.putString("configuration_v1", originalBackup)
            restoreFolder.commit()
        }
    }

    private fun saveActualWindow(
        instrumentation: android.app.Instrumentation,
        scenario: ActivityScenario<AutoBackupSettingsActivity>,
        name: String,
        expectDark: Boolean,
        bottom: Boolean = false,
    ) {
        // RESUMED can precede the first frame and the SystemUI appearance
        // transition. Verify actual icon pixels, not only an Activity flag.
        val evidence = File(context.filesDir, "layout-evidence")
        evidence.mkdirs()
        var lastColors = 0
        var lastIconPixels = 0
        repeat(8) { attempt ->
            instrumentation.waitForIdleSync()
            // Keep navigation synchronous and reject captures during Activity transitions.
            var ready = false
            val anchor = android.graphics.Rect()
            var ink = 0
            var background = 0
            scenario.onActivity { screen ->
                val root = screen.findViewById<ScrollView>(R.id.autoBackupRoot)
                if (!root.hasWindowFocus() || !root.isLaidOut || root.isLayoutRequested) return@onActivity
                val end = (root.getChildAt(0).height + root.paddingTop + root.paddingBottom - root.height)
                    .coerceAtLeast(0)
                val target = if (bottom) end else 0
                if (root.scrollY != target) {
                    root.scrollTo(0, target)
                    return@onActivity
                }
                background = screen.getColor(R.color.background)
                val marker = root.findViewById<View>(
                    if (bottom) R.id.autoBackupPrivacy else R.id.autoBackupBack)
                val xy = IntArray(2)
                marker.getLocationOnScreen(xy)
                anchor.set(xy[0], xy[1], xy[0] + marker.width, xy[1] + marker.height)
                if (marker is TextView) {
                    anchor.top = maxOf(anchor.top, anchor.bottom - marker.lineHeight * 2)
                    ink = marker.currentTextColor
                } else {
                    anchor.inset(marker.width / 4, marker.height / 4)
                    ink = screen.getColor(R.color.foreground)
                }
                ready = marker.isShown && !anchor.isEmpty && !root.canScrollVertically(if (bottom) 1 else -1)
            }
            if (!ready) {
                Thread.sleep(100)
                return@repeat
            }
            val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot()) {
                "Cannot capture actual Android settings window"
            }
            try {
                val colors = HashSet<Int>()
                for (y in bitmap.height / 5 until bitmap.height * 17 / 20
                    step maxOf(1, bitmap.height / 35)) {
                    for (x in bitmap.width / 10 until bitmap.width * 9 / 10
                        step maxOf(1, bitmap.width / 35)) {
                        colors += bitmap.getPixel(x, y) and 0x00ffffff
                    }
                }
                lastColors = colors.size
                val iconContrast = if (Build.VERSION.SDK_INT >= 35) {
                    lastIconPixels = visibleStatusIconPixels(bitmap, expectDark)
                    lastIconPixels >= 18
                } else true
                // Check the rendered icon or final lines, not just the app's view hierarchy.
                val correctWindow = instrumentation.uiAutomation.rootInActiveWindow?.packageName?.toString() ==
                    context.packageName &&
                    bitmap.getPixel(bitmap.width / 50, bitmap.height / 2) == background &&
                    hasInk(bitmap, anchor, ink)
                val usable = lastColors >= 8 && iconContrast && correctWindow
                val diagnostic = when {
                    lastColors < 8 -> "blank"
                    !correctWindow -> "wrong-window-or-position"
                    else -> "status-contrast"
                }
                val file = File(evidence,
                    if (usable) name else "$name.$diagnostic-attempt-${attempt + 1}.png")
                file.outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                if (usable) return
            } finally {
                bitmap.recycle()
            }
            Thread.sleep(160)
        }
        fail("Native window failed visual verification: $name; " +
            "distinct colors=$lastColors, contrasting status pixels=$lastIconPixels")
    }

    private fun hasInk(bitmap: Bitmap, area: android.graphics.Rect, color: Int): Boolean {
        if (!android.graphics.Rect(0, 0, bitmap.width, bitmap.height).contains(area)) return false
        var hits = 0
        var other = 0
        for (y in area.top until area.bottom) for (x in area.left until area.right) {
            val pixel = bitmap.getPixel(x, y)
            fun close(shift: Int) = kotlin.math.abs(
                ((pixel shr shift) and 255) - ((color shr shift) and 255)) <= 12
            if (close(16) && close(8) && close(0)) {
                hits++
            } else {
                other++
            }
            if (hits >= 8 && other >= 8) return true
        }
        return false
    }

    private fun visibleStatusIconPixels(bitmap: Bitmap, expectDark: Boolean): Int {
        // Emulators are rendered at 1080 px width; scale the bounded status-time
        // region to device width and avoid unrelated light app content.
        val scale = bitmap.width / 1080f
        fun coord(px: Int) = (px * scale).toInt()
        var matching = 0
        for (y in coord(25) until minOf(bitmap.height, coord(115))
            step maxOf(1, coord(3))) {
            for (x in coord(20) until minOf(bitmap.width, coord(310))
                step maxOf(1, coord(3))) {
                val rgb = bitmap.getPixel(x, y)
                val r = (rgb shr 16) and 255
                val g = (rgb shr 8) and 255
                val b = rgb and 255
                if (if (expectDark) minOf(r, g, b) > 180
                    else maxOf(r, g, b) < 120) matching++
            }
        }
        return matching
    }

    @SdkSuppress(minSdkVersion = 29)
    @Test fun verifiedOptInShowsEnabledStateAndDisableKeepsTheActualBackup() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val preferences = context.getSharedPreferences("countaway_auto_backups", Context.MODE_PRIVATE)
        val original = preferences.getString("configuration_v1", null)
        val appearance = context.getSharedPreferences("countaway_ui", Context.MODE_PRIVATE)
        val originalTheme = appearance.getString("theme", null)
        val repository = CountdownRepository(context)
        val initialEvents = (repository.loadResult() as CountdownLoadResult.Success).events
        var savedUri: Uri? = null
        try {
            AutoBackupScheduler.cancel(context)
            preferences.edit().remove("configuration_v1").commit()
            appearance.edit().putString("theme", "DARK").commit()
            repository.save(emptyList())
            AutoBackupEngine.enable(context,
                AutoBackupStore.Destination(AutoBackupStore.Kind.DEFAULT_DOWNLOADS))
            val copy = AutoBackupStore.read(context).owned.single()
            savedUri = Uri.parse(copy.uri)
            assertTrue(AutoBackupFiles.verify(context, requireNotNull(savedUri), copy.sha256))
            ActivityScenario.launch<AutoBackupSettingsActivity>(
                Intent(context, AutoBackupSettingsActivity::class.java)
            ).use { scenario ->
                scenario.onActivity { activity ->
                    assertEquals(activity.getString(R.string.auto_backup_on),
                        activity.findViewById<TextView>(R.id.autoBackupStatus).text.toString())
                    assertEquals(View.VISIBLE,
                        activity.findViewById<View>(R.id.autoBackupNow).visibility)
                    assertEquals(View.VISIBLE,
                        activity.findViewById<View>(R.id.autoBackupDisable).visibility)
                    assertTrue(activity.findViewById<TextView>(R.id.autoBackupDestination)
                        .text.toString().contains("Downloads/CountAway"))
                }
                instrumentation.waitForIdleSync()
                saveActualWindow(instrumentation, scenario, "auto-backup-window-verified-DARK.png", true)
                scenario.onActivity { activity ->
                    activity.findViewById<Button>(R.id.autoBackupDisable).performClick()
                }
                onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
                scenario.onActivity { activity ->
                    assertEquals(activity.getString(R.string.auto_backup_off),
                        activity.findViewById<TextView>(R.id.autoBackupStatus).text.toString())
                }
            }
            assertFalse(AutoBackupStore.read(context).enabled)
            assertTrue("Opting out must preserve the latest verified file",
                AutoBackupFiles.verify(context, requireNotNull(savedUri), copy.sha256))
        } finally {
            AutoBackupScheduler.cancel(context)
            savedUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            repository.save(initialEvents)
            val edit = preferences.edit()
            if (original == null) edit.remove("configuration_v1")
            else edit.putString("configuration_v1", original)
            edit.commit()
            val appearanceEdit = appearance.edit()
            if (originalTheme == null) appearanceEdit.remove("theme")
            else appearanceEdit.putString("theme", originalTheme)
            appearanceEdit.commit()
        }
    }

    @SdkSuppress(maxSdkVersion = 28)
    @Test fun legacyDefaultRequiresExplicitPickerAndCancelKeepsBackupsOff() {
        val preferences = context.getSharedPreferences("countaway_auto_backups", Context.MODE_PRIVATE)
        val old = preferences.getString("configuration_v1", null)
        try {
            preferences.edit().remove("configuration_v1").commit()
            ActivityScenario.launch<AutoBackupSettingsActivity>(
                Intent(context, AutoBackupSettingsActivity::class.java)
            ).use { scenario ->
                scenario.onActivity { screen ->
                    screen.findViewById<Button>(R.id.autoBackupDefault).performClick()
                }
                onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(click())
                scenario.onActivity { screen ->
                    assertEquals(screen.getString(R.string.auto_backup_off),
                        screen.findViewById<TextView>(R.id.autoBackupStatus).text.toString())
                }
                assertFalse(AutoBackupStore.read(context).enabled)
            }
        } finally {
            val edit = preferences.edit()
            if (old == null) edit.remove("configuration_v1")
            else edit.putString("configuration_v1", old)
            edit.commit()
        }
    }

    @Test fun settingsExposeBothDestinationsButStayOffUntilUserOptsIn() {
        val prefs = context.getSharedPreferences("countaway_auto_backups", Context.MODE_PRIVATE)
        val original = prefs.getString("configuration_v1", null)
        prefs.edit().remove("configuration_v1").commit()
        try {
            ActivityScenario.launch<AutoBackupSettingsActivity>(
                Intent(context, AutoBackupSettingsActivity::class.java)
            ).use { scenario ->
                scenario.onActivity { screen ->
                    assertEquals(screen.getString(R.string.auto_backup_off),
                        screen.findViewById<TextView>(R.id.autoBackupStatus).text.toString())
                    assertTrue(screen.findViewById<Button>(R.id.autoBackupDefault).isEnabled)
                    assertTrue(screen.findViewById<Button>(R.id.autoBackupChoose).isEnabled)
                    assertEquals(View.GONE, screen.findViewById<View>(R.id.autoBackupNow).visibility)
                    assertEquals(View.GONE, screen.findViewById<View>(R.id.autoBackupDisable).visibility)
                    assertNotNull(screen.findViewById<View>(R.id.autoBackupBack).contentDescription)
                }
            }
        } finally {
            val edit = prefs.edit()
            if (original == null) edit.remove("configuration_v1")
            else edit.putString("configuration_v1", original)
            edit.commit()
        }
    }
}
