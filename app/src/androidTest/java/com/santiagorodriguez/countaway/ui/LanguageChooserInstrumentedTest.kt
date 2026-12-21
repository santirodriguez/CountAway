package com.santiagorodriguez.countaway.ui

import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Button
import android.widget.CheckedTextView
import android.widget.TextView
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.onData
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.pressKey
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.hasFocus
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isChecked
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.data.BackupFlow
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownMutationResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.model.CompletedInterval
import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountUpProgress
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import org.hamcrest.Matchers.startsWith
import org.hamcrest.Matchers.anything
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class LanguageChooserInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val preferences = context.getSharedPreferences("countaway_ui", Context.MODE_PRIVATE)

    @Test
    fun platformChoiceConsumesLegacyBeforeSystemReset() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        withLanguageState {
            val manager = context.getSystemService(LocaleManager::class.java)
            preferences.edit().putString("language", "en").commit()
            manager.applicationLocales = LocaleList.forLanguageTags("es")
            LanguageManager.syncPlatformLocale(context)
            assertEquals("es", LanguageManager.currentLanguageTag(context))
            assertFalse(preferences.contains("language"))
            manager.applicationLocales = LocaleList.getEmptyLocaleList()
            LanguageManager.syncPlatformLocale(context)
            assertTrue(manager.applicationLocales.isEmpty)
            assertTrue(LanguageManager.isFollowingSystem(context))
            assertEquals(LanguageManager.systemLanguageTag(context), LanguageManager.currentLanguageTag(context))
        }
    }

    @Test
    fun legacyChoiceMigratesOnceAndRegionalPlatformChoiceIsPreserved() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        withLanguageState {
            val manager = context.getSystemService(LocaleManager::class.java)
            manager.applicationLocales = LocaleList.getEmptyLocaleList()
            preferences.edit().putString("language", "ca-ES").commit()
            LanguageManager.syncPlatformLocale(context)
            assertEquals("ca", manager.applicationLocales.toLanguageTags())
            assertFalse(preferences.contains("language"))
            preferences.edit().putString("language", "en").commit()
            manager.applicationLocales = LocaleList.forLanguageTags("es-AR")
            LanguageManager.syncPlatformLocale(context)
            assertEquals("es", manager.applicationLocales.toLanguageTags())
            assertFalse(preferences.contains("language"))
        }
    }

    @Test
    fun systemChoiceIgnoresAnAppLocalizedContext() {
        val expected = LanguageManager.systemLanguageTag(context)
        val config = Configuration(context.resources.configuration).apply { setLocale(Locale("ca")) }
        val wrapped = context.createConfigurationContext(config)
        assertEquals(expected, LanguageManager.systemLanguageTag(wrapped))
    }

    @Test
    fun languageTooltipAndClickAndKeyboardChooserPreservePreferencesOnCancel() = withLanguageState {
        selectEnglish()
        val before = preferences.all.toMap()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val button = activity.findViewById<Button>(R.id.languageButton)
                assertEquals(1, button.compoundDrawablesRelative.count { it != null })
                assertEquals(activity.getString(R.string.language_choose), button.tooltipText)
                button.performClick()
            }
            onView(withText("Choose language")).inRoot(isDialog()).check(matches(isDisplayed()))
            DialogEvidenceCapture.save(instrumentation, "language-en-dark")
            onView(withText("Español")).inRoot(isDialog()).check(matches(isDisplayed()))
            onView(withText("Català")).inRoot(isDialog()).check(matches(isDisplayed()))
            pressBack()
            waitForLanguageButtonFocus(scenario)
            onView(withId(R.id.languageButton)).perform(readyTap("language-reopen"))
            onView(withText("Choose language")).inRoot(isDialog()).check(matches(isDisplayed()))
            pressBack()
            waitForLanguageButtonFocus(scenario)
            // Enter real keyboard-navigation mode only after the dismiss callback restored focus.
            instrumentation.setInTouchMode(false)
            instrumentation.waitForIdleSync()
            onView(withId(R.id.languageButton)).check(matches(hasFocus()))
            onView(withId(R.id.languageButton)).perform(pressKey(KeyEvent.KEYCODE_DPAD_CENTER))
            onView(withText("Choose language")).inRoot(isDialog()).check(matches(isDisplayed()))
            pressBack()
            waitForLanguageButtonFocus(scenario)
            scenario.onActivity {
                assertEquals("en", LanguageManager.currentLanguageTag(it))
                assertFalse(LanguageManager.isFollowingSystem(it))
            }
        }
        assertEquals(before, preferences.all)
    }

    @Test
    fun explicitSameLanguageIsNoOpAndAllLanguagesAndSystemAreReachable() = withLanguageState {
        selectEnglish()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var original: MainActivity? = null
            scenario.onActivity { original = it }
            onView(withId(R.id.languageButton)).perform(click())
            onView(withText("English")).inRoot(isDialog()).perform(click())
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                assertSame(original, it)
                assertFalse(LanguageManager.isFollowingSystem(it))
            }
            for ((name, tag) in listOf("Español" to "es", "Català" to "ca",
                "简体中文" to "zh-Hans", "日本語" to "ja", "English" to "en")) {
                onView(withId(R.id.languageButton)).perform(click())
                onData(anything()).inRoot(isDialog()).atPosition(
                    listOf("English", "Español", "Català", "简体中文", "日本語").indexOf(name) + 1,
                ).check(matches(withText(name))).perform(click())
                instrumentation.waitForIdleSync()
                scenario.onActivity {
                    assertEquals(tag, LanguageManager.currentLanguageTag(it))
                    when (tag) {
                        "zh-Hans" -> {
                            assertEquals("光阴计", it.getString(R.string.app_name))
                            assertEquals("还剩 2 天", it.resources.getQuantityString(R.plurals.share_days_left, 2, 2))
                        }
                        "ja" -> {
                            assertEquals("時かぞえ", it.getString(R.string.app_name))
                            assertEquals("あと 2 日", it.resources.getQuantityString(R.plurals.share_days_left, 2, 2))
                        }
                        else -> Unit
                    }
                }
            }
            onView(withId(R.id.languageButton)).perform(click())
            onView(withText(startsWith("Use system language"))).inRoot(isDialog()).perform(click())
            instrumentation.waitForIdleSync()
            scenario.onActivity { assertTrue(LanguageManager.isFollowingSystem(it)) }
        }
    }

    @Test
    fun chooserShowsFixedOrderFlagsAndCheckedState() = withLanguageState {
        selectEnglish()
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.languageButton)).perform(click())
            onData(anything()).inRoot(isDialog()).atPosition(0)
                .check(matches(withText(startsWith("Use system language"))))
            for ((index, name) in listOf("English", "Español", "Català", "简体中文", "日本語").withIndex()) {
                onData(anything()).inRoot(isDialog()).atPosition(index + 1)
                    .check(matches(withText(name)))
                onData(anything()).inRoot(isDialog()).atPosition(index + 1).check { view, error ->
                    if (error != null) throw error
                    val row = view as CheckedTextView
                    assertTrue(row.compoundDrawablesRelative[0] != null)
                    assertTrue(row.compoundDrawablesRelative[0]!!.bounds.width() > 0)
                    assertEquals(index == 0, row.isChecked)
                }
            }
            onView(withText("English · In use")).inRoot(isDialog()).check(doesNotExist())
            pressBack()
        }
    }

    @Test
    fun cjkProgressAndImportConfirmationRenderWhileBackupsStayLocaleIndependent() = withLanguageState {
        val today = CountdownTime.snapshot().today
        val event = CountdownEvent(
            id = java.util.UUID.randomUUID().toString(),
            title = "散步・散歩",
            date = today.minusDays(3),
            type = EventType.EVENT,
            createdAt = Instant.EPOCH,
            countMode = CountMode.COUNT_UP,
            progress = CountUpProgress(
                goalDays = 30,
                recording = true,
                history = listOf(
                    CompletedInterval(today.minusDays(10), today.minusDays(3)),
                    CompletedInterval(today.minusDays(18), today.minusDays(10)),
                ),
            ),
        )
        val repo = CountdownRepository(context)
        val testDirectory = File(context.cacheDir, "cjk-language-contract").apply { mkdirs() }
        val backup = File(testDirectory, "restore.json")
        val legacyBackup = File(testDirectory, "legacy.json")
        val previous = repo.exportPayload()
        assertEquals(CountdownMutationResult.APPLIED, repo.saveEvent(null, event))
        val baseline = repo.exportPayload()
        try {
            for (tag in listOf("zh-Hans", "ja")) {
                selectLanguageForTest(tag)
                val chinese = tag == "zh-Hans"
                // A separate repository exercises production import/export without replacing app data.
                val localized = LanguageManager.localizedContext(context)
                assertEquals(tag, localized.resources.configuration.locales[0].toLanguageTag())
                val isolated = CountdownRepository(object : ContextWrapper(localized) {
                    override fun getFilesDir(): File = testDirectory
                })
                val legacy = """
                    {"schemaVersion":8,"events":[{"id":"legacy-128","title":"散歩・旅行",
                    "date":"2027-06-17","type":"event","iconKey":"calendar","reminderKey":"off",
                    "repeatRule":"none","countMode":"count_down","createdAt":"2026-10-30T12:00:00Z"}]}
                """.trimIndent()
                if (chinese) {
                    assertEquals(1, isolated.importPayload(legacy))
                    val legacyEvent = (isolated.loadResult() as CountdownLoadResult.Success).events.single()
                    assertEquals("散歩・旅行", legacyEvent.title)
                    assertTrue(isolated.exportPayload().contains("\"schemaVersion\":8"))
                    legacyBackup.writeText(isolated.exportPayload())
                    isolated.save(listOf(legacyEvent, event))
                    backup.writeText(isolated.exportPayload())
                } else {
                    assertEquals(1, isolated.importPayload(legacyBackup.readText()))
                    assertEquals(legacyBackup.readText(), isolated.exportPayload())
                    assertEquals(2, isolated.importPayload(backup.readText()))
                    assertEquals(backup.readText(), isolated.exportPayload())
                    val restored = (isolated.loadResult() as CountdownLoadResult.Success).events
                    assertEquals(event, restored.single { it.id == event.id })
                    assertEquals("散歩・旅行", restored.single { it.id == "legacy-128" }.title)
                }
                val progressIntent = Intent(context, ProgressActivity::class.java).putExtra("event", event.id)
                ActivityScenario.launch<ProgressActivity>(progressIntent).use { scenario ->
                    drainLocalizationIo()
                    scenario.onActivity { activity ->
                        assertEquals(if (chinese) "进度" else "進捗", activity.getString(R.string.progress_title))
                        val summary = activity.findViewById<TextView>(R.id.progressDetails).text.toString()
                        assertTrue(summary, summary.contains(if (chinese) "还剩 27 天" else "残り 27 日"))
                        // Capture the actual laid-out form. API 26 can return the
                        // activity's blank opening frame from UiAutomation here.
                        captureLaidOutView(activity.window.decorView, "progress-$tag")
                        val widget = activity.layoutInflater.inflate(R.layout.widget_time_preview, null)
                        assertEquals(if (chinese) "3 天 · 04:15" else "3 日 · 04:15",
                            widget.findViewById<TextView>(R.id.timeWidgetPickerPreviewCount).text.toString())
                        val density = activity.resources.displayMetrics.density
                        val width = (150 * density).toInt()
                        val height = (50 * density).toInt()
                        widget.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                        widget.layout(0, 0, width, height)
                        captureLaidOutView(widget, "time-widget-preview-$tag")
                    }
                }
                ActivityScenario.launch(AboutActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        val flow = activity.onRetainNonConfigurationInstance() as BackupFlow
                        flow.pickImport()
                        flow.pickerResult(Uri.fromFile(backup))
                    }
                    val deadline = SystemClock.uptimeMillis() + 10_000L
                    var confirmationReady = false
                    do {
                        scenario.onActivity { activity ->
                            val flow = activity.onRetainNonConfigurationInstance() as BackupFlow
                            confirmationReady = flow.stage == BackupFlow.Stage.CONFIRM
                        }
                        if (!confirmationReady) SystemClock.sleep(50)
                    } while (!confirmationReady && SystemClock.uptimeMillis() < deadline)
                    assertTrue("Localized import confirmation did not open", confirmationReady)
                    onView(withText(if (chinese) "导入备份？" else "バックアップを読み込みますか？"))
                        .inRoot(isDialog()).check(matches(isDisplayed()))
                    captureLanguageScreen("import-confirmation-$tag")
                    onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(click())
                }
                assertEquals("Language switching and cancelled import must preserve events", baseline, repo.exportPayload())
            }
        } finally {
            repo.deleteEvent(event)
            testDirectory.deleteRecursively()
        }
        assertEquals(previous, repo.exportPayload())
    }

    private fun drainLocalizationIo() {
        val done = CountDownLatch(1)
        CountdownIo.submit({ Unit }) { done.countDown() }
        assertTrue(done.await(15, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
    }

    private fun captureLaidOutView(view: View, name: String) {
        assertTrue("Capture view has no layout: $name", view.width > 0 && view.height > 0)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            view.draw(Canvas(bitmap))
            saveLanguageCapture(bitmap, name)
        } finally {
            bitmap.recycle()
        }
    }

    private fun captureLanguageScreen(name: String) {
        val screenshot = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            saveLanguageCapture(screenshot, name)
        } finally {
            screenshot.recycle()
        }
    }

    private fun saveLanguageCapture(bitmap: Bitmap, name: String) {
        File(context.filesDir, "layout-evidence/$name.png").apply {
            parentFile!!.mkdirs()
            outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        }
    }

    private fun waitForLanguageButtonFocus(scenario: ActivityScenario<MainActivity>) {
        val deadline = SystemClock.uptimeMillis() + 2_000L
        var focused = false
        while (!focused && SystemClock.uptimeMillis() < deadline) {
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                val button = it.findViewById<Button>(R.id.languageButton)
                focused = button.hasFocus() && button.hasWindowFocus() && button.isShown &&
                    button.isEnabled && button.isLaidOut && !button.isLayoutRequested
            }
            if (!focused) SystemClock.sleep(50L)
        }
        assertTrue("Language button did not regain view and window focus", focused)
    }

    private fun selectEnglish() = selectLanguageForTest("en")

    private fun selectLanguageForTest(tag: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            preferences.edit().remove("language").commit()
            context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag)
        } else {
            preferences.edit().putString("language", tag).commit()
        }
    }

    private fun withLanguageState(block: () -> Unit) {
        val hadLanguage = preferences.contains("language")
        val originalLanguage = preferences.getString("language", null)
        val originalLocales = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales
        } else null
        try {
            block()
        } finally {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && originalLocales != null) {
                context.getSystemService(LocaleManager::class.java).applicationLocales = originalLocales
            }
            preferences.edit().apply {
                if (hadLanguage) putString("language", originalLanguage) else remove("language")
            }.commit()
        }
    }
}
