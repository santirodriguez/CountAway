package com.santiagorodriguez.countaway.ui

import android.app.LocaleManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.LocaleList
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.Switch
import android.widget.EditText
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.data.EventRevision
import com.santiagorodriguez.countaway.model.CompletedInterval
import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountUpProgress
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import com.santiagorodriguez.countaway.model.RepeatRule
import com.santiagorodriguez.countaway.widget.TimeWidgetFormat
import com.santiagorodriguez.countaway.widget.TimeWidgetProvider
import com.santiagorodriguez.countaway.widget.WidgetPinning
import com.santiagorodriguez.countaway.widget.WidgetAppearance
import com.santiagorodriguez.countaway.widget.WidgetBackground
import com.santiagorodriguez.countaway.widget.WidgetCustomization
import com.santiagorodriguez.countaway.widget.WidgetDefaultsPreferences
import com.santiagorodriguez.countaway.widget.WidgetEventSelection
import com.santiagorodriguez.countaway.widget.UpcomingPinActivity
import com.santiagorodriguez.countaway.widget.UpcomingProvider
import com.santiagorodriguez.countaway.widget.UpcomingRenderer
import com.santiagorodriguez.countaway.widget.UpcomingStyle
import com.santiagorodriguez.countaway.widget.WidgetPreferences
import com.santiagorodriguez.countaway.widget.WidgetStyleSelection
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Full-screen, unmodified Android UI screenshots for visual review only.
 * Uses the same six review roles across the store locales. Never changes Fastlane
 * assets; slot six always comes from the native launcher.
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class IsolatedStoreScreenshot

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 36)
class ReleaseScreenshotReviewInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val repository = CountdownRepository(app)
    private val prefs = app.getSharedPreferences("countaway_ui", Context.MODE_PRIVATE)
    private val widgets = WidgetPreferences(app)
    private val defaults = WidgetDefaultsPreferences(app)
    private val zone = ZoneId.of("America/Argentina/Buenos_Aires")
    private val visibilityFindings = mutableListOf<String>()
    private val screenshotLocale: String by lazy {
        val value = InstrumentationRegistry.getArguments()
            .getString("countawayScreenshotLocale") ?: "en-US"
        require(LanguageManager.supportedLanguages(app).languages.any { it.fdroidLocale == value }) { "Unsupported capture locale: $value" }
        value
    }
    private fun androidLanguage(): String = LanguageManager.supportedLanguages(app).languages
        .single { it.fdroidLocale == screenshotLocale }.tag

    private data class DemoLabels(
        val match: String, val birthday: String, val smoke: String,
        val born: String, val trip: String, val concert: String, val beach: String,
        val reading: String,
    )
    private fun demoLabels(): DemoLabels = when (screenshotLocale) {
        "en-US" -> DemoLabels("Vélez plays", "Sophia's birthday", "Smoke-free",
            "I was born", "Trip to Barcelona", "Concert night", "Beach weekend", "Reading habit")
        "es" -> DemoLabels("Juega Vélez", "Cumpleaños de Sofía", "Sin fumar",
            "Nací", "Viaje a Barcelona", "Noche de concierto", "Fin de semana en la playa", "Hábito de lectura")
        "ca" -> DemoLabels("Juga el Vélez", "Aniversari de la Sofia", "Sense fumar",
            "Vaig néixer", "Viatge a Barcelona", "Nit de concert", "Cap de setmana a la platja", "Hàbit de lectura")
        "zh-CN" -> DemoLabels("萨斯菲尔德的比赛", "索菲娅的生日", "戒烟",
            "我的出生日期", "去巴塞罗那旅行", "音乐会之夜", "海边周末", "每日阅读")
        "ja" -> DemoLabels("ベレスの試合", "ソフィアの誕生日", "禁煙",
            "生まれた日", "バルセロナ旅行", "コンサートの夜", "海辺で過ごす週末", "毎日の読書")
        else -> error("Unexpected screenshot locale")
    }
    private fun captureHome(shot: String, expectedNightMode: Int) {
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use { scenario ->
            drain()
            scenario.onActivity { activity ->
                assertEquals("Home screenshot theme", expectedNightMode,
                    activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)
                assertEntirelyVisible(activity.findViewById(R.id.languageButton), "Home language selector")
                val list = activity.findViewById<ListView>(R.id.countdownList)
                // A ListView's retained selector can look like a grey
                // Upcoming tab overlay. This removes only capture focus.
                list.selector = ColorDrawable(Color.TRANSPARENT)
                list.clearChoices()
                list.isPressed = false
                for (index in 0 until list.childCount) {
                    list.getChildAt(index).isPressed = false
                    list.getChildAt(index).isActivated = false
                }
                val language = activity.findViewById<View>(R.id.languageButton)
                language.clearFocus()
                activity.window.decorView.isFocusableInTouchMode = true
                activity.window.decorView.requestFocus()
                prepare(activity.window.decorView)
            }
            capture(shot)
            // Keep measured layout probes separate from unmodified store screenshots.
            scenario.onActivity { verifyHomeSpace(it) }
        }
    }

    private fun verifyHomeSpace(activity: MainActivity, empty: Boolean = false) {
        val root = activity.findViewById<View>(R.id.mainRoot)
        val logo = activity.findViewById<View>(R.id.homeBrandLogo)
        val list = activity.findViewById<ListView>(R.id.countdownList)
        val density = activity.resources.displayMetrics.density
        fun dp(n: Int) = Math.round(n * density)
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(dp(n), View.MeasureSpec.EXACTLY)
        // Reuse the same Activity so a compact header cannot leak into a tall window.
        for ((w, h) in listOf(320 to 568, 640 to 360, 854 to 384, 732 to 360, 720 to 360, 900 to 410, 393 to 800)) {
            repeat(3) {
                root.dispatchApplyWindowInsets(android.view.WindowInsets.Builder()
                    .setInsets(android.view.WindowInsets.Type.systemBars(),
                        android.graphics.Insets.of(0, dp(24), 0, dp(24))).build())
                root.forceLayout()
                root.measure(exact(w), exact(h))
                root.layout(0, 0, root.measuredWidth, root.measuredHeight)
            }
            val unified = w >= 732
            val actions = activity.findViewById<View>(R.id.homeActions)
            assertEquals(dp(if (unified) 176 else 206), logo.width)
            assertEquals(dp(if (unified) 66 else if (w > h) 48 else 120), logo.height)
            val row = activity.findViewById<View>(R.id.homeNavigationRow)
            val add = activity.findViewById<View>(R.id.addCountdownButton)
            val pane = activity.findViewById<View>(R.id.homeListPane)
            if (unified) {
                assertSame(actions, add.parent)
                assertEquals(activity.getString(R.string.action_add_countdown), add.contentDescription)
                val controls = listOf(R.id.languageButton, R.id.themeButton, R.id.homeBrandLogo,
                    R.id.homeNavigationRow, R.id.homeSearchButton, R.id.aboutButton, R.id.addCountdownButton)
                    .map { activity.findViewById<View>(it) }
                for (control in controls) {
                    assertSame(actions, control.parent)
                    assertTrue(control.left >= 0 && control.right <= actions.width)
                    assertTrue(control.top >= 0 && control.bottom <= actions.height)
                    assertTrue(control.width >= dp(48) && control.height >= dp(48))
                }
                assertTrue(controls.zipWithNext().all { (left, right) -> left.right < right.left })
                for (id in listOf(R.id.viewList, R.id.viewCalendar, R.id.homeFilter, R.id.homeWidgets)) {
                    val target = activity.findViewById<View>(id)
                    assertTrue("Small navigation target: $id", target.width >= dp(48) && target.height >= dp(48))
                }
                assertTrue("Expected more room for events", pane.height >= dp(h - 145))
            } else {
                assertEquals(activity.getString(R.string.action_add_countdown), (add as android.widget.Button).text.toString())
                assertTrue(logo.bottom <= row.top)
                if (logo.top < actions.bottom) {
                    assertTrue(actions.left + activity.findViewById<View>(R.id.themeButton).right < logo.left)
                    assertTrue(actions.left + activity.findViewById<View>(R.id.homeSearchButton).left > logo.right)
                }
            }
            if (w > h) {
                if (!unified) {
                    assertSame(row, add.parent)
                    assertTrue(add.left >= activity.findViewById<View>(R.id.homeNavigation).right + dp(10))
                }
                assertTrue(add.height >= dp(48))
                assertTrue("Only ${pane.height}px for Home at ${w}x$h", pane.height >= dp(h / 2))
                if (empty) {
                    val scroll = activity.findViewById<View>(R.id.emptyState)
                    assertEquals(View.VISIBLE, scroll.visibility)
                    assertTrue(activity.findViewById<View>(R.id.emptyDescription).bottom <= scroll.height)
                }
            } else {
                assertSame(root, add.parent)
                assertTrue(add.top >= pane.bottom)
            }
            if (w > h && !empty) {
                val first = requireNotNull(list.getChildAt(0))
                assertEquals(0, list.firstVisiblePosition)
                assertTrue("First card clipped in $screenshotLocale: ${first.top}..${first.bottom} of ${list.height}",
                    first.height > 0 && first.top >= 0 && first.bottom <= list.height)
            }
            // Original vertical budget excludes the weighted list itself.
            val original = dp(h) - dp(48) - dp(24) - actions.height - dp(124) - dp(52) - dp(8) -
                dp(12) - activity.findViewById<View>(R.id.addCountdownButton).height
            if (h < 640 && (!empty || w > h)) {
                assertTrue("List height ${list.height} vs $original", pane.height >= original + dp(24))
            } else {
                assertTrue("Unexpected spacing after landscape", kotlin.math.abs(pane.height - original) <= dp(3))
                assertTrue(logo.top >= actions.bottom)
            }
            assertTrue(pane.height >= dp(48))
            val bitmap = android.graphics.Bitmap.createBitmap(root.width, root.height,
                android.graphics.Bitmap.Config.ARGB_8888)
            try {
                root.draw(android.graphics.Canvas(bitmap))
                val prefix = if (empty) "empty" else "compact"
                val output = File(app.filesDir, "layout-evidence/$prefix-$screenshotLocale-${w}x$h.png")
                output.outputStream().use { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun reviewFile(name: String): File =
        File(app.filesDir, "layout-evidence/release-review/$screenshotLocale/$name")

    /**
     * Best-effort extra review evidence from the emulator's actual home screen.
     * A widget preview inside this app is never labelled as a launcher screenshot.
     * This diagnostic is deliberately non-gating: unsupported launchers leave an
     * explicit NOT_CAPTURED receipt instead of substituting rendered artwork.
     */
    @Test fun attemptRealLauncherWidgetCaptureForHumanReview() {
        // Pinning changes launcher state and must not contaminate behavioral tests.
        // Opt in with: -e countawayLauncherReview true
        assumeTrue(
            "Launcher screenshot capture is separate from the standard test suite",
            InstrumentationRegistry.getArguments().getString("countawayLauncherReview") == "true",
        )
        val file = reviewFile("LAUNCHER_CAPTURE.txt")
        checkNotNull(file.parentFile).mkdirs()
        val notes = mutableListOf("source=Android API36 native launcher; locale=$screenshotLocale; review only")
        val previous = (repository.loadResult() as CountdownLoadResult.Success).events
        val previousTheme = prefs.getString("theme", null)
        val hadTheme = prefs.contains("theme")
        val locale = app.getSystemService(LocaleManager::class.java)
        val oldLocales = locale.applicationLocales
        val densityBefore = shell("wm density")
        val densityOverride = Regex("Override density: ([0-9]+)")
            .find(densityBefore)?.groupValues?.get(1)
        val oldDefaults = defaults.get()
        val manager = AppWidgetManager.getInstance(app)
        var verifiedLauncherPackage: String? = null
        try {
            if (!manager.isRequestPinAppWidgetSupported) {
                notes += "status=NOT_CAPTURED; reason=launcher_pin_request_unsupported"
                return
            }
            // Fit two timed widgets around a centered one-cell day count.
            shell("wm density 340")
            val wallpaper = shell(
                "am broadcast --user current --include-stopped-packages --receiver-foreground " +
                    "-a countaway.REVIEW_SLED -n ${instrumentation.context.packageName}/" +
                    "com.santiagorodriguez.countaway.ui.ReviewWallpaperReceiver"
            )
            notes += "wallpaper=$wallpaper"
            check("sled-installed-" in wallpaper) { "Review wallpaper was not installed" }
            locale.applicationLocales = LocaleList.forLanguageTags(androidLanguage())
            prefs.edit().putString("theme", "DARK").remove("language").commit()
            val today = LocalDate.now(zone)
            val labels = demoLabels()
            val day = event("launcher-day", labels.trip, today.plusDays(12), EventType.TRIP)
            val weekend = event("launcher-weekend", labels.beach, today.plusDays(3), EventType.TRIP)
                .copy(eventTime = LocalTime.NOON, eventZone = zone)
            // Stable historical date used for a real count-up (not a countdown).
            val born = event("launcher-born", labels.born, LocalDate.of(1969, 12, 28), EventType.BIRTHDAY)
                .copy(countMode = CountMode.COUNT_UP, eventTime = LocalTime.NOON, eventZone = zone)
            val concertTitle = if (screenshotLocale == "es") "Concierto" else labels.concert
            val timed = event("launcher-time", concertTitle, today.plusDays(8), EventType.CONCERT)
                .copy(eventTime = LocalTime.of(18, 30), eventZone = ZoneId.of("Europe/Madrid"), repeatRule = RepeatRule.WEEKLY)
            val match = event("launcher-match", labels.match, CountdownTime.snapshot().today, EventType.EVENT)
            val birthday = event("launcher-birthday", labels.birthday, today.plusDays(5), EventType.BIRTHDAY)
            repository.save(listOf(day, weekend, born, timed, match, birthday))
            drain()

            shell("input keyevent KEYCODE_HOME")
            // Density changes can make Launcher3 migrate its grid. A foreground
            // window alone does not mean the launcher has finished pruning old IDs.
            SystemClock.sleep(5_000)
            verifiedLauncherPackage = instrumentation.uiAutomation.rootInActiveWindow
                ?.packageName?.toString()
                ?.takeIf { it in setOf("com.google.android.apps.nexuslauncher", "com.android.launcher3") }
            if (verifiedLauncherPackage == null) {
                notes += "status=NOT_CAPTURED; reason=launcher_not_foreground"
                return
            }
            val classicProvider = ComponentName(app,
                com.santiagorodriguez.countaway.widget.CountdownWidgetProvider::class.java)
            val timeProvider = ComponentName(app, TimeWidgetProvider::class.java)
            fun pinTime(sample: CountdownEvent, format: TimeWidgetFormat, background: WidgetBackground,
                        appearance: WidgetAppearance): Int {
                val id = requireNotNull(requestLauncherWidget(timeProvider, notes) {
                    manager.requestPinAppWidget(timeProvider, null, null)
                }) { "Launcher did not bind ${format.key}" }
                val customization = if (format == TimeWidgetFormat.HOURS) {
                    WidgetCustomization(countRgb = 0x12334A, solidRgb = 0xFFF6DF, showIcon = false, showTitle = false, opacity = 88)
                } else WidgetCustomization.DEFAULT
                widgets.save(id, sample.id, appearance, background, WidgetEventSelection.FIXED,
                    format, customization)
                TimeWidgetProvider.updateWidget(app, manager, id)
                val configured = requireNotNull(widgets.get(id))
                check(configured.timeFormat == format && configured.eventId == sample.id &&
                    configured.customization == customization)
                notes += "widget_id=$id format=${format.key} opacity=${customization.opacity}"
                return id
            }
            val concertId = pinTime(timed, TimeWidgetFormat.DAYS_HOURS, WidgetBackground.MONOGRAM, WidgetAppearance.DARK)
            val digits = WidgetCustomization(countRgb = 0xFFFFFF, opacity = 0, numbersOnly = true)
            val dayId = requireNotNull(requestLauncherWidget(classicProvider, notes) { activity ->
                WidgetPinning.request(activity, day, WidgetStyleSelection(WidgetAppearance.LIGHT, WidgetBackground.MONOGRAM, digits))
            })
            widgets.save(dayId, day.id, WidgetAppearance.LIGHT, WidgetBackground.MONOGRAM,
                WidgetEventSelection.FIXED, customization = digits)
            check(widgets.get(dayId)?.customization == digits)
            notes += "widget_id=$dayId format=days numbers_only=true opacity=0"
            com.santiagorodriguez.countaway.widget.CountdownWidgetProvider.updateWidget(app, manager, dayId)
            val timedIds = listOf(
                concertId,
                pinTime(weekend, TimeWidgetFormat.HOURS, WidgetBackground.SUNSET, WidgetAppearance.LIGHT),
                pinTime(born, TimeWidgetFormat.FULL_COUNTER, WidgetBackground.FOREST, WidgetAppearance.DARK),
            )
            // Use the public pin flow and wait for its callback before capturing the launcher.
            val provider = ComponentName(app, UpcomingProvider::class.java)
            val style = UpcomingStyle(appearance = WidgetAppearance.LIGHT)
            val document = (repository.loadResult() as CountdownLoadResult.Success).document
            val upcomingId = requireNotNull(requestLauncherWidget(provider, notes) { activity ->
                val preview = UpcomingRenderer(activity, AppWidgetManager.INVALID_APPWIDGET_ID,
                    document, CountdownTime.snapshot(), style).render(280, 210)
                WidgetPinning.requestUpcoming(activity, style, preview)
            })
            val deadline = SystemClock.elapsedRealtime() + 5_000L
            while (UpcomingProvider.style(app, upcomingId) == null && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(100)
            }
            drain()
            check(upcomingId in manager.getAppWidgetIds(provider) && UpcomingProvider.style(app, upcomingId) == style)
            notes += "widget_id=$upcomingId format=upcoming"
            shell("input keyevent KEYCODE_HOME")
            SystemClock.sleep(1_800)
            val foreground = instrumentation.uiAutomation.rootInActiveWindow
                ?.packageName?.toString()
            notes += "foreground_package=$foreground"
            if (foreground != verifiedLauncherPackage) {
                notes += "status=NOT_CAPTURED; reason=launcher_not_foreground"
                return
            }
            val missing = buildList {
                if (dayId !in manager.getAppWidgetIds(classicProvider)) add(dayId)
                val liveTimes = manager.getAppWidgetIds(timeProvider)
                addAll(timedIds.filterNot { it in liveTimes })
                if (upcomingId !in manager.getAppWidgetIds(provider)) add(upcomingId)
            }
            if (missing.isNotEmpty()) {
                notes += "launcher_lost_bound_ids=${missing.joinToString(",")}"
                notes += "status=NOT_CAPTURED; reason=launcher_lost_bound_ids"
                return
            }
            notes += "native_configuration_verified=true"
            val launcherTree = instrumentation.uiAutomation.rootInActiveWindow
            val classicVisible = launcherTree?.findAccessibilityNodeInfosByText(day.title)
                ?.any { it.isVisibleToUser } == true
            val timedVisible = launcherTree?.findAccessibilityNodeInfosByText(timed.title)
                ?.any { it.isVisibleToUser } == true
            notes += "classic_title_visible=$classicVisible"
            notes += "timed_title_visible=$timedVisible"
            // The Pixel launcher places new widgets on its second page.
            // Preserve a native before/after record, never compose app previews.
            capture("7-launcher-page-0-review-only")
            shell("input swipe 840 880 160 880 460")
            SystemClock.sleep(950)
            capture("7-launcher-page-1-before-setup-review-only")
            capture("7-launcher-review-only")
            // Slot six is a full-screen capture of real Android launcher widgets;
            // the in-app preview can never be substituted for this screenshot.
            capture("6-home-widgets")
            notes += "status=CAPTURED_REVIEW_ONLY; native_pin_and_widget_config=true"
            notes += "accessibility_observation=classic:$classicVisible,timed:$timedVisible"
            notes += "required=human_pixel_review_for_all_five_widgets"
        } catch (failure: Exception) {
            notes += "status=NOT_CAPTURED; reason=${failure.javaClass.simpleName}"
            notes += "detail=${failure.message.orEmpty().replace('\n', ' ').take(180)}"
        } finally {
            // The launcher exists only in the disposable CI emulator. Do not
            // alter any user's real device or the canonical store screenshots.
            verifiedLauncherPackage?.let { launcher ->
                val cleanup = runCatching { shell("pm clear $launcher") }.getOrDefault("failed")
                notes += "launcher_cleanup=$cleanup"
            }
            repository.save(previous)
            prefs.edit().apply {
                if (hadTheme) putString("theme", previousTheme) else remove("theme")
            }.commit()
            defaults.save(oldDefaults)
            locale.applicationLocales = oldLocales
            runCatching {
                shell(if (densityOverride != null) "wm density $densityOverride" else "wm density reset")
            }
            file.writeText(notes.joinToString("\n", postfix = "\n"))
        }
    }

    private fun requestLauncherWidget(
        provider: ComponentName, notes: MutableList<String>,
        request: (MainActivity) -> Boolean,
    ): Int? {
        val manager = AppWidgetManager.getInstance(app)
        val existing = manager.getAppWidgetIds(provider).toSet()
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use { scenario ->
            drain()
            var requested = false
            scenario.onActivity { activity ->
                requested = request(activity)
            }
            notes += "pin_requested_${provider.shortClassName}=$requested"
            if (!requested) return null
            val approved = clickLauncherLabel(
                listOf("add", "add automatically", "add to home screen", "add widget"),
                exact = true, notes = notes,
            )
            notes += "pin_approved_${provider.shortClassName}=$approved"
            if (!approved) return null
            // Keep the requesting activity alive until the asynchronous launcher bind completes.
            repeat(40) {
                val added = manager.getAppWidgetIds(provider).firstOrNull { it !in existing }
                if (added != null) return added
                SystemClock.sleep(450)
            }
        }
        notes += "pin_bound_timeout_${provider.shortClassName}"
        return null
    }

    private fun clickLauncherLabel(
        wanted: List<String>, exact: Boolean, notes: MutableList<String>
    ): Boolean {
        var observed: List<String> = emptyList()
        repeat(14) {
            SystemClock.sleep(450)
            val root = instrumentation.uiAutomation.rootInActiveWindow ?: return@repeat
            val queue = java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>()
            queue.add(root)
            val labels = mutableListOf<String>()
            while (!queue.isEmpty()) {
                val node = queue.removeFirst()
                val label = (node.text ?: node.contentDescription)?.toString()?.trim().orEmpty()
                if (label.isNotBlank()) labels += label
                if (wanted.any { expected ->
                        if (exact) label.equals(expected, ignoreCase = true)
                        else label.contains(expected, ignoreCase = true)
                    }) {
                    var clickable: android.view.accessibility.AccessibilityNodeInfo? = node
                    while (clickable != null && !clickable.isClickable) clickable = clickable.parent
                    if (clickable != null && clickable.performAction(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) return true
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.addLast(it) }
                }
            }
            observed = labels.take(25)
        }
        notes += "unmatched_ui_labels=${observed.joinToString(" | ").take(360)}"
        return false
    }

    @IsolatedStoreScreenshot
    @Test fun captureSixCandidateViewsForHumanReview() {
        assumeTrue(
            "Store captures are isolated from behavioral instrumentation",
            InstrumentationRegistry.getArguments().getString("countawayScreenshotReview") == "true",
        )
        val candidatePackage = app.packageManager.getPackageInfo(app.packageName, 0)
        val candidateVersion = requireNotNull(candidatePackage.versionName) {
            "Installed candidate has no versionName"
        }
        val candidateVersionCode = candidatePackage.longVersionCode
        val previous = (repository.loadResult() as CountdownLoadResult.Success).events
        val oldDefaults = defaults.get()
        val oldTheme = prefs.getString("theme", null)
        val hadTheme = prefs.contains("theme")
        val oldLanguage = prefs.getString("language", null)
        val hadLanguage = prefs.contains("language")
        val locale = app.getSystemService(LocaleManager::class.java)
        val oldLocales = locale.applicationLocales
        val originalDensity = shell("wm density")
        val densityOverride = Regex("Override density: ([0-9]+)")
            .find(originalDensity)?.groupValues?.get(1)
        try {
            // Use a more legible full-screen display density for genuine review
            // captures. This changes emulator settings, never screenshot pixels.
            // The original density is restored in finally.
            shell("wm density 280")
            SystemClock.sleep(500)
            locale.applicationLocales = LocaleList.forLanguageTags(androidLanguage())
            prefs.edit().putString("theme", "DARK").remove("language").commit()
            defaults.save(WidgetStyleSelection(WidgetAppearance.DARK, WidgetBackground.MONOGRAM))

            val today = LocalDate.now(zone)
            // Match the balanced public v1.2.4 Home: 2 upcoming, 2 count-up,
            // 1 past. Avoid the crowded four-upcoming list from the first take.
            val labels = demoLabels()
            val match = event("match", labels.match, today.plusDays(12), EventType.EVENT)
            val birthday = event("birthday", labels.birthday, today.plusDays(65), EventType.BIRTHDAY)
            val smokeFree = event("smoke", labels.smoke, today.minusDays(6315), EventType.CUSTOM)
                .copy(countMode = CountMode.COUNT_UP)
            val born = event("born", labels.born, LocalDate.of(1969, 12, 28), EventType.BIRTHDAY)
                .copy(countMode = CountMode.COUNT_UP)
            val trip = event("trip", labels.trip, today.minusDays(68), EventType.TRIP)
            val homeEvents = listOf(match, birthday, smokeFree, born, trip)
            val concert = event("concert", labels.concert, today.plusDays(12), EventType.CONCERT)
                .copy(eventTime = LocalTime.of(18, 30), eventZone = zone, repeatRule = RepeatRule.WEEKLY)
            repository.save(homeEvents)
            drain()

            // Launcher cleanup and locale changes can leave the first window without
            // navigation insets. Let Android finish that launch before opening Home again.
            ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use {
                drain()
                SystemClock.sleep(650)
            }
            captureHome("1-home-dark", Configuration.UI_MODE_NIGHT_YES)
            repository.save(emptyList())
            ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use { scenario ->
                drain()
                scenario.onActivity { verifyHomeSpace(it, empty = true) }
            }
            prefs.edit().putString("theme", "LIGHT").commit()
            // Use the same local day as Home, even when the demo concert is in another zone.
            val clock = CountdownTime.snapshot()
            val localDay = clock.today
            repository.save(listOf(
                match.copy(date = localDay.minusWeeks(4), repeatRule = RepeatRule.WEEKLY),
                concert.copy(date = localDay, eventZone = clock.zone, repeatRule = RepeatRule.NONE),
                birthday.copy(date = localDay.withDayOfMonth(if (localDay.dayOfMonth == 8) 9 else 8)),
                trip.copy(date = localDay.withDayOfMonth(if (localDay.dayOfMonth == 23) 24 else 23)),
            ))
            drain()
            ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java)).use { scenario ->
                drain()
                scenario.onActivity { activity ->
                    assertEquals(Configuration.UI_MODE_NIGHT_NO,
                        activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)
                    assertTrue(activity.findViewById<View>(R.id.viewCalendar).performClick())
                }
                // Let the view switch animation and the agenda layout finish.
                SystemClock.sleep(500)
                drain()
                scenario.onActivity { activity ->
                    val agenda = activity.findViewById<ListView>(R.id.monthAgenda)
                    assertTrue(agenda.isShown)
                    assertEquals(2, agenda.count - agenda.headerViewsCount)
                    for ((index, title) in listOf(labels.match, labels.concert).withIndex()) {
                        val row = agenda.getChildAt(agenda.headerViewsCount + index) as TextView
                        assertEquals(title, row.text.toString().substringBefore('\n'))
                        assertEntirelyVisible(row, "Calendar event $index")
                    }
                    prepare(activity.window.decorView)
                }
                capture("5-calendar-light")
            }
            prefs.edit().putString("theme", "DARK").commit()

            // The timed-event editor uses real release-candidate data and a
            // neutral focus state; no input caret or soft keyboard on screenshots.
            repository.save(homeEvents + concert)
            drain()
            ActivityScenario.launch<EditorActivity>(
                Intent(app, EditorActivity::class.java)
                    .putExtra(EditorActivity.EXTRA_DUPLICATE_EVENT_ID, concert.id)
                    .putExtra(EditorActivity.EXTRA_SOURCE_REVISION, EventRevision.of(concert))
            ).use { scenario ->
                drain()
                scenario.onActivity { activity ->
                    val input = activity.findViewById<EditText>(R.id.titleInput)
                    input.isCursorVisible = false
                    input.clearFocus()
                    activity.window.decorView.isFocusableInTouchMode = true
                    activity.window.decorView.requestFocus()
                    (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                        .hideSoftInputFromWindow(input.windowToken, 0)
                    prepare(activity.window.decorView)
                    // Keep the heading and optional-time control fully in the
                    // native viewport. The ScrollView has 20dp of top padding,
                    // so a tiny natural scroll does not cut off the heading.
                    // This affects only the temporary review screenshot.
                    val scroll = activity.findViewById<ScrollView>(R.id.editorRoot)
                    scroll.scrollTo(0, (12 * activity.resources.displayMetrics.density).toInt())
                    val timeButton = activity.findViewById<View>(R.id.timeButton)
                    // Request natural Android scrolling to the actual control,
                    // rather than assuming a fixed offset works on every density.
                    timeButton.requestRectangleOnScreen(
                        Rect(0, 0, timeButton.width, timeButton.height), true
                    )
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    assertEntirelyVisible(activity.findViewById(R.id.editorHeading),
                        "Editor heading")
                    assertEntirelyVisible(activity.findViewById(R.id.timeButton),
                        "Editor optional time")
                    assertEquals(View.GONE, activity.findViewById<View>(R.id.deleteButton).visibility)
                    assertEntirelyVisible(activity.findViewById(R.id.saveButton),
                        "Editor draft save")
                }
                capture("2-editor-timed")
            }
            repository.save(homeEvents)
            drain()

            // Capture the About screen before entering widget setup so no
            // transient platform window layer from the chooser affects its colors.
            ActivityScenario.launch<AboutActivity>(Intent(app, AboutActivity::class.java)).use { scenario ->
                drain()
                scenario.onActivity { activity ->
                    val version = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
                    assertEquals(candidateVersion, version)
                    assertEquals(
                        activity.getString(R.string.about_version_compact, candidateVersion),
                        activity.findViewById<android.widget.TextView>(R.id.versionText).text.toString(),
                    )
                    prepare(activity.window.decorView)
                    assertEntirelyVisible(activity.findViewById(R.id.aboutAuthorCredit),
                        "About author/footer")
                    assertEntirelyVisible(activity.findViewById(R.id.privacyButton),
                        "About privacy link")
                }
                SystemClock.sleep(3_000)
                capture("4-about")
            }

            // Increase native display density for the compact setup screen only.
            shell("wm density 400")
            SystemClock.sleep(500)
            val start = CountdownTime.snapshot().today
            val upcoming = listOf(
                match.copy(date = start),
                concert.copy(date = start.plusDays(1), eventTime = null, eventZone = null, repeatRule = RepeatRule.NONE),
                trip.copy(date = start.plusDays(5)),
                birthday.copy(date = start.plusDays(12)),
            )
            repository.save(upcoming)
            drain()
            ActivityScenario.launch<UpcomingPinActivity>(
                Intent(app, UpcomingPinActivity::class.java)
            ).use { scenario ->
                drain()
                SystemClock.sleep(500)
                scenario.onActivity { activity ->
                    prepare(activity.window.decorView)
                    val rows = activity.findViewById<ViewGroup>(R.id.upcomingRows)
                    // The default 220 × 156 dp preview fits a heading and three events.
                    // Keep the fourth fixture to verify overflow and chronological ordering.
                    val visible = upcoming.take(3)
                    assertEquals(1 + visible.size, rows.childCount)
                    val heading = requireNotNull(rows.getChildAt(0).findViewById<TextView>(R.id.upcomingHeading))
                    assertEquals(activity.getString(R.string.upcoming_name), heading.text.toString())
                    visible.forEachIndexed { index, event ->
                        val row = rows.getChildAt(index + 1)
                        assertEquals(R.id.upcomingRow, row.id)
                        assertTrue(row.height > 0 && row.bottom <= rows.height - rows.paddingBottom)
                        assertEquals(event.title, row.findViewById<TextView>(R.id.upcomingTitle).text.toString())
                        assertTrue(row.findViewById<TextView>(R.id.upcomingCount).text.isNotBlank())
                    }
                    assertEntirelyVisible(activity.findViewById(R.id.widgetPreviewContainer), "Upcoming preview")
                    val pin = activity.findViewById<Button>(R.id.widgetSaveButton)
                    assertTrue(pin.isEnabled)
                    assertEntirelyVisible(pin, "Upcoming pin action")
                }
                capture("3-upcoming-setup")
            }

            shell("wm density 280")
            SystemClock.sleep(500)
            // Keep slot 3 intact and offer an additional native customization view for review.
            ActivityScenario.launch<UpcomingPinActivity>(
                Intent(app, UpcomingPinActivity::class.java)
            ).use { scenario ->
                drain()
                scenario.onActivity { activity ->
                    activity.findViewById<View>(R.id.widgetCustomizeToggle).performClick()
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val slider = activity.findViewById<android.widget.SeekBar>(R.id.widgetOpacity)
                    val action = android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS
                    assertTrue(slider.performAccessibilityAction(action.id, Bundle().apply {
                        putFloat(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 70f)
                    }))
                    assertEquals(70, slider.progress)
                    prepare(activity.window.decorView)
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    assertEntirelyVisible(activity.findViewById(R.id.widgetOpacity), "Background opacity")
                    assertEntirelyVisible(activity.findViewById(R.id.widgetPreviewContainer), "Upcoming preview")
                }
                capture("8-upcoming-opacity-review-only")
            }
            val progressStart = CountdownTime.snapshot().today.minusDays(12)
            val reading = event("reading", labels.reading, progressStart, EventType.CUSTOM).copy(
                countMode = CountMode.COUNT_UP,
                progress = CountUpProgress(
                    goalDays = 30,
                    recording = true,
                    history = listOf(
                        CompletedInterval(progressStart.minusDays(21), progressStart),
                        CompletedInterval(progressStart.minusDays(35), progressStart.minusDays(21)),
                    ),
                ),
            )
            repository.save(homeEvents + reading)
            drain()
            for ((theme, shot) in listOf("LIGHT" to "progress-light-review-only", "DARK" to "progress-dark-review-only")) {
                prefs.edit().putString("theme", theme).commit()
                ActivityScenario.launch<ProgressActivity>(
                    Intent(app, ProgressActivity::class.java).putExtra("event", reading.id)
                ).use { scenario ->
                    drain()
                    scenario.onActivity { activity -> prepare(activity.window.decorView) }
                    capture(shot)
                    scenario.onActivity { activity ->
                        val expectedNightMode = if (theme == "DARK") {
                            Configuration.UI_MODE_NIGHT_YES
                        } else {
                            Configuration.UI_MODE_NIGHT_NO
                        }
                        assertEquals(
                            "Progress screenshot theme",
                            expectedNightMode,
                            activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK,
                        )
                        val title = activity.findViewById<TextView>(R.id.progressEventTitle)
                        val goal = activity.findViewById<EditText>(R.id.progressGoalInput)
                        val recording = activity.findViewById<Switch>(R.id.progressRecording)
                        val current = activity.findViewById<TextView>(R.id.progressCurrent)
                        val details = activity.findViewById<TextView>(R.id.progressDetails)
                        val meter = activity.findViewById<com.santiagorodriguez.countaway.ui.GoalRing>(R.id.progressMeter)
                        val history = activity.findViewById<android.widget.LinearLayout>(R.id.progressHistory)
                        val daysLeft = activity.resources.getQuantityString(R.plurals.progress_days, 18, 18)
                        assertEquals(labels.reading, title.text.toString())
                        assertEquals("30", goal.text.toString())
                        assertTrue(recording.isChecked)
                        assertEquals(activity.resources.getQuantityString(R.plurals.progress_toward_goal, 30, 12, 30), current.text.toString())
                        assertTrue(details.text.endsWith(activity.getString(R.string.progress_left, daysLeft)))
                        assertEquals(30, meter.max)
                        assertEquals(12, meter.progress)
                        val percent = java.text.NumberFormat.getPercentInstance(activity.resources.configuration.locales[0])
                        assertEquals(percent.format(0.4), meter.text.toString())
                        assertEntirelyVisible(meter, "Progress goal ring ($theme)")
                        for (days in listOf(21, 14)) {
                            val length = activity.resources.getQuantityString(R.plurals.progress_days, days, days)
                            assertTrue((0 until history.childCount).any { index ->
                                val timeline = history.getChildAt(index) as android.widget.LinearLayout
                                val row = timeline.getChildAt(1) as android.widget.LinearLayout
                                (row.getChildAt(0) as TextView).text.endsWith(length)
                            })
                        }
                        assertEntirelyVisible(title, "Progress event title ($theme)")
                        assertEntirelyVisible(current, "Progress elapsed and goal ($theme)")
                        assertEntirelyVisible(details, "Progress date and remaining days ($theme)")
                        assertEntirelyVisible(goal, "Progress goal input ($theme)")
                        assertEntirelyVisible(history, "Both completed periods ($theme)")
                        assertEntirelyVisible(activity.findViewById(R.id.progressSave), "Progress save ($theme)")
                        assertEntirelyVisible(activity.findViewById(R.id.progressCancel), "Progress cancel ($theme)")
                    }
                }
            }

            reviewFile("REVIEW_ONLY.txt").writeText(
                "versionName=$candidateVersion\nversionCode=$candidateVersionCode\n" +
                "locale=$screenshotLocale\n" +
                "source=real Android API36 UI at 1080x1920, density=280 (Upcoming setup: 400)\n" +
                "status=UNAPPROVED; no cropping, editing, or pixel reconstruction\n" +
                "slots=1 dark Home; 2 unsaved timed-event copy draft; 3 Upcoming setup; " +
                "4 About; 5 light calendar and agenda; 6 native launcher from the launcher capture test\n" +
                "No canonical Fastlane screenshot was replaced. Human review required.\n"
            )
            val geometryReport = reviewFile("VISIBILITY_FINDINGS.txt")
            geometryReport.writeText(
                if (visibilityFindings.isEmpty()) "PASS: all checked controls fully visible\n"
                else visibilityFindings.joinToString(separator = "\n", postfix = "\n")
            )
            // Retain all five in-app review PNGs and their detailed geometry
            // even when a UI is clipped. The overall test still fails closed.
            assertTrue(
                "Review capture has clipped controls: " + visibilityFindings.joinToString(" | "),
                visibilityFindings.isEmpty(),
            )
        } finally {
            repository.save(previous)
            defaults.save(oldDefaults)
            prefs.edit().apply {
                if (hadTheme) putString("theme", oldTheme) else remove("theme")
                if (hadLanguage) putString("language", oldLanguage) else remove("language")
            }.commit()
            locale.applicationLocales = oldLocales
            shell(if (densityOverride != null) "wm density $densityOverride" else "wm density reset")
            drain()
        }
    }

    private fun event(id: String, title: String, date: LocalDate, type: EventType) = CountdownEvent(
        id = "release-review-$id", title = title, date = date,
        type = type, createdAt = Instant.EPOCH,
    )

    private fun prepare(root: View) {
        // Remove scrollbar chrome and overscroll glow only in this test's
        // resumed Activity. The shipping layouts remain unchanged.
        root.isVerticalScrollBarEnabled = false
        root.isHorizontalScrollBarEnabled = false
        root.overScrollMode = View.OVER_SCROLL_NEVER
        root.isPressed = false
        if (root is ViewGroup) for (i in 0 until root.childCount) prepare(root.getChildAt(i))
    }

    private fun assertEntirelyVisible(view: View, label: String) {
        val visibleBounds = Rect()
        val hasVisibleRect = view.getGlobalVisibleRect(visibleBounds)
        // Widget previews are scaled to fit their host. Compare in rendered pixels.
        val rendered = android.graphics.RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
        view.matrix.mapRect(rendered)
        if (hasVisibleRect && view.width > 0 && view.height > 0 &&
            kotlin.math.abs(visibleBounds.width() - rendered.width()) <= 1f &&
            kotlin.math.abs(visibleBounds.height() - rendered.height()) <= 1f
        ) return
        val origin = IntArray(2)
        view.getLocationOnScreen(origin)
        val parentFrames = mutableListOf<String>()
        var ancestor = view.parent
        for (level in 0 until 4) {
            val parentView = ancestor as? View ?: break
            val bounds = Rect()
            parentView.getGlobalVisibleRect(bounds)
            parentFrames +=
                "${parentView.javaClass.simpleName}(height=${parentView.height},visible=${bounds.height()},top=${bounds.top},bottom=${bounds.bottom})"
            ancestor = parentView.parent
        }
        visibilityFindings +=
            "$label: measured=${view.width}x${view.height}, visible=" +
                "${visibleBounds.width()}x${visibleBounds.height()}, " +
                "origin=(${origin[0]},${origin[1]}), " +
                "visibleBounds=$visibleBounds; parents=${parentFrames.joinToString(" > ")}"
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(command)
        ).use { it.readBytes().toString(Charsets.UTF_8).trim() }

    private fun drain() {
        val latch = CountDownLatch(1)
        CountdownIo.submit({ Unit }) { latch.countDown() }
        assertTrue(latch.await(15, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
    }

    private fun capture(name: String) {
        instrumentation.waitForIdleSync()
        SystemClock.sleep(650)
        val deadline = SystemClock.elapsedRealtime() + 8000
        var attempt = 0
        while (true) {
            val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot()) {
                "Android screenshot unavailable: $name"
            }
            try {
                assertEquals("Full 9:16 width", 1080, bitmap.width)
                assertEquals("Full 9:16 height", 1920, bitmap.height)
                val ready = hasVisibleContent(bitmap) && (name != "1-home-dark" ||
                    (bitmap.getPixel(10, 700) == Color.rgb(6, 17, 38) &&
                        hasGestureHandle(bitmap)))
                val file = reviewFile(if (ready) "$name.png" else "$name-rejected-${++attempt}.png")
                checkNotNull(file.parentFile).mkdirs()
                file.outputStream().use { stream ->
                    assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream))
                }
                if (ready) {
                    verifyBackdrop(name, bitmap)
                    return
                }
                check(SystemClock.elapsedRealtime() < deadline) {
                    "$name did not settle in $screenshotLocale. Inspect rejected native frames."
                }
            } finally {
                bitmap.recycle()
            }
            SystemClock.sleep(350)
            instrumentation.waitForIdleSync()
        }
    }

    // This API 36 fixture uses gesture navigation. Wait for the light handle
    // on the dark Home background, not a button drawn under a transient bar.
    private fun hasGestureHandle(bitmap: android.graphics.Bitmap): Boolean =
        (1870 until 1910).any { y ->
            val pixel = bitmap.getPixel(bitmap.width / 2, y)
            Color.red(pixel) > 180 && Color.green(pixel) > 180 && Color.blue(pixel) > 180
        }

    // Exclude system bars so a clock over a black transition frame cannot pass.
    private fun hasVisibleContent(bitmap: android.graphics.Bitmap): Boolean {
        var bright = 0
        var dark = 0
        for (y in 112 until 1824 step 16) {
            for (x in 16 until 1080 step 16) {
                val pixel = bitmap.getPixel(x, y)
                val peak = maxOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
                if (peak >= 175) bright++
                if (peak < 100) dark++
                if (bright >= 10 && dark >= 10) return true
            }
        }
        return false
    }

    private fun verifyBackdrop(name: String, bitmap: android.graphics.Bitmap) {
        // Preserve original failing evidence before enforcing color fidelity.
        if (name == "3-upcoming-setup" || name == "4-about") {
            val actual = bitmap.getPixel(10, 700)
            val expected = Color.rgb(6, 17, 38)
            reviewFile("DARK_CAPTURE_BACKDROP.txt")
                .appendText("$name actual=${Integer.toHexString(actual)} expected=${Integer.toHexString(expected)}\n")
            assertEquals("$name has an unexpected window tint", expected, actual)
        }
    }
}
