package com.santiagorodriguez.countaway.ui

import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.os.LocaleList
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Switch
import android.widget.EditText
import android.widget.Button
import android.widget.GridLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.pressKey
import androidx.test.espresso.action.ViewActions.swipeUp
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.hasFocus
import androidx.test.espresso.matcher.ViewMatchers.isCompletelyDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class EditorPolishLayoutInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun editorProgressHeadingStaysInsideItsRowWithAndWithoutTime() = instrumentation.runOnMainSync {
        for (language in listOf("en", "es", "ca", "zh-Hans", "ja")) {
            for (scale in listOf(1f, 1.3f, 2f)) {
                val config = Configuration(context.resources.configuration).apply {
                    setLocale(java.util.Locale.forLanguageTag(language))
                    fontScale = scale
                }
                val themed = ContextThemeWrapper(context.createConfigurationContext(config), R.style.Theme_CountAway)
                val editor = LayoutInflater.from(themed).inflate(R.layout.activity_editor, android.widget.FrameLayout(themed), false)
                val card = editor.findViewById<ViewGroup>(R.id.editorProgressSection)
                card.visibility = View.VISIBLE
                val info = card.findViewById<View>(R.id.timedProgressInfo)
                for (timed in listOf(false, true)) {
                    info.visibility = if (timed) View.VISIBLE else View.GONE
                    // Subtract the editor's 20dp padding on both sides.
                    for (width in listOf(320, 411)) {
                        val spec = View.MeasureSpec.makeMeasureSpec(dp(themed, width - 40), View.MeasureSpec.EXACTLY)
                        card.measure(spec, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                        card.layout(0, 0, card.measuredWidth, card.measuredHeight)
                        assertProgressHeading(card)
                        if (width == 320 && (scale == 1f || scale == 2f)) {
                            capture(card, "editor-progress-$language-$scale-$timed")
                        }
                    }
                }
            }
        }
    }

    private fun assertProgressHeading(card: ViewGroup) {
        val heading = card.findViewById<TextView>(R.id.editorProgressTitle)
        val row = heading.parent as ViewGroup
        val goal = card.findViewById<TextView>(R.id.editorProgressGoalLabel)
        val info = card.findViewById<View>(R.id.timedProgressInfo)
        assertTextFits(heading)
        assertTextFits(goal)
        // A label can fit its own TextView yet be clipped by the horizontal row.
        assertTrue("Progress heading clipped by row", heading.top >= 0 && heading.bottom <= row.height)
        assertTrue("Progress heading overlaps goal", row.bottom <= goal.top)
        if (info.visibility == View.VISIBLE) {
            assertTrue("Progress heading overlaps help", heading.right <= info.left || info.right <= heading.left)
        }
    }

    @Test fun progressExposesItsGoalAndRecordingControlsAtDoubleFontScale() {
        val repository = CountdownRepository(context)
        val event = CountdownEvent(id = java.util.UUID.randomUUID().toString(), title = "Morning walk",
            date = java.time.LocalDate.now().minusDays(3), type = EventType.EVENT,
            createdAt = java.time.Instant.now(), countMode = CountMode.COUNT_UP)
        val original = Settings.System.getString(context.contentResolver, Settings.System.FONT_SCALE)
        val effective = context.resources.configuration.fontScale
        repository.saveEvent(null, event)
        try {
            val intent = Intent(context, ProgressActivity::class.java).putExtra("event", event.id)
            ActivityScenario.launch<ProgressActivity>(intent).use { scenario ->
                // Observe the configuration of the visible screen across system-driven recreation.
                shell("settings put system font_scale 2.0")
                val deadline = SystemClock.uptimeMillis() + 15_000
                var actualScale = 0f
                do {
                    instrumentation.waitForIdleSync()
                    scenario.onActivity { actualScale = it.resources.configuration.fontScale }
                    if (abs(actualScale - 2f) < 0.01f) break
                    SystemClock.sleep(50)
                } while (SystemClock.uptimeMillis() < deadline)
                assertEquals("Progress screen font scale", 2f, actualScale, 0.01f)
                drain()
                scenario.onActivity { activity ->
                    val form = activity.findViewById<ViewGroup>(R.id.progressForm)
                    val goal = activity.findViewById<EditText>(R.id.progressGoalInput)
                    val label = activity.findViewById<TextView>(R.id.progressGoalLabel)
                    assertEquals(goal.id, label.labelFor)
                    assertEquals(activity.getString(R.string.progress_goal), label.text.toString())
                    val recording = activity.findViewById<Switch>(R.id.progressRecording)
                    val node = recording.createAccessibilityNodeInfo()
                    assertTrue(node.isCheckable && node.isEnabled)
                    assertTrue(node.text.toString().startsWith(activity.getString(R.string.progress_record)))
                    activity.findViewById<Button>(R.id.progressPresetMonth).performClick()
                    assertEquals("30", goal.text.toString())
                    assertTrue(activity.findViewById<Button>(R.id.progressPresetMonth).isSelected)
                    activity.findViewById<android.view.View>(R.id.removeGoal).performClick()
                    assertTrue(goal.text.isEmpty())
                    assertEquals(android.view.View.GONE, activity.findViewById<GoalRing>(R.id.progressMeter).visibility)
                    val presets = activity.findViewById<ViewGroup>(R.id.progressPresets)
                    for (i in 0 until presets.childCount) {
                        val button = presets.getChildAt(i) as Button
                        assertTrue(button.isFocusable && button.isClickable)
                        assertEquals(activity.resources.getQuantityString(R.plurals.progress_days,
                            button.text.toString().toInt(), button.text.toString().toInt()), button.contentDescription)
                        val layout = requireNotNull(button.layout)
                        assertTrue(layout.height <= button.height - button.compoundPaddingTop - button.compoundPaddingBottom)
                    }
                    capture(form, "progress-large-text")
                }
                onView(withId(R.id.progressScroll)).perform(swipeUp(), swipeUp())
                onView(withId(R.id.progressCancel)).check(matches(isCompletelyDisplayed())).perform(click())
            }
        } finally {
            repository.deleteEvent(event)
            if (original == null) shell("settings delete system font_scale")
            else shell("settings put system font_scale $original")
            waitForFontScale(effective)
        }
    }

    @Test fun actualControlsFitNarrowWidthAndLargeTextInEveryLanguage() {
        val preferences = context.getSharedPreferences("countaway_ui", Context.MODE_PRIVATE)
        val original = listOf("language", "theme").associateWith {
            preferences.contains(it) to preferences.getString(it, null)
        }
        val originalLocales = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales
        } else null
        val originalScale = Settings.System.getString(context.contentResolver, Settings.System.FONT_SCALE)
        val effectiveScale = context.resources.configuration.fontScale
        val problems = mutableListOf<String>()
        var captures = 0
        try {
            for (scale in listOf(1f, 1.3f, 2f)) {
                shell("settings put system font_scale $scale")
                waitForFontScale(scale)
                for (language in listOf("en", "es", "ca")) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        preferences.edit().remove("language").commit()
                        context.getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(language)
                    } else {
                        preferences.edit().putString("language", language).commit()
                    }
                    for (theme in listOf("LIGHT", "DARK", "SYSTEM")) {
                        preferences.edit().putString("theme", theme).commit()
                        ActivityScenario.launch<EditorActivity>(Intent(context, EditorActivity::class.java)).use { scenario ->
                            drain()
                            for (up in listOf(false, true)) {
                                if (up) EditorTestActions.chooseMode(scenario, true)
                                scenario.onActivity { activity ->
                                    assertEquals(scale, activity.resources.configuration.fontScale, 0.01f)
                                    assertEquals(language, activity.resources.configuration.locales[0].language)
                                    if (theme != "SYSTEM") assertEquals(
                                        if (theme == "DARK") Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO,
                                        activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)
                                    if (!up) {
                                        assertEquals(View.GONE, activity.findViewById<View>(R.id.typeGrid).visibility)
                                        activity.findViewById<Button>(R.id.typeSummary).performClick()
                                    }
                                    if (up) {
                                        val grid = activity.findViewById<GridLayout>(R.id.typeGrid)
                                        (0 until grid.childCount).map(grid::getChildAt)
                                            .single { it.tag == "up:TRAINING" }.performClick()
                                    }
                                    val root = activity.findViewById<ScrollView>(R.id.editorRoot)
                                    for (width in listOf(320, 360, 393, 411)) {
                                        measure(activity, root, width)
                                        val case = "editor-$language-$scale-$theme-$width-$up"
                                        if (width == 393 || (width == 320 && theme != "SYSTEM")) {
                                            capture(root.getChildAt(0), case)
                                            captures++
                                        }
                                        try {
                                            verifyEditor(activity, width, scale, up)
                                        } catch (error: AssertionError) {
                                            capture(root.getChildAt(0), "failure-$case")
                                            problems += "$case: ${error.message}"
                                        }
                                    }
                                    // Exercise a narrow/wide reflow without replacing the focused view.
                                    val grid = activity.findViewById<GridLayout>(R.id.typeGrid)
                                    val focused = grid.getChildAt(0)
                                    focused.requestFocusFromTouch()
                                    measure(activity, root, 230)
                                    measure(activity, root, 411)
                                    assertSame(focused, grid.getChildAt(0))
                                    assertTrue(focused.hasFocus())
                                    // A shorter viewport models keyboard/landscape constraints: actions remain scrollable.
                                    measure(activity, root, 640, 360)
                                    root.scrollTo(0, root.getChildAt(0).height)
                                    assertTrue(root.scrollY + root.height >= root.getChildAt(0).height - root.paddingBottom)
                                }
                            }
                        }
                        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                            drain()
                            scenario.onActivity { activity ->
                                val root = activity.findViewById<View>(R.id.mainRoot)
                                measure(activity, root, 320)
                                val case = "editor-header-$language-$scale-$theme"
                                capture(root, case)
                                captures++
                                val button = activity.findViewById<Button>(R.id.languageButton)
                                assertEquals("", button.text.toString())
                                assertEquals(1, button.compoundDrawablesRelative.count { it != null })
                                assertTrue(button.contentDescription.isNotBlank())
                                assertEquals(activity.getString(R.string.language_choose), button.tooltipText)
                                assertEquals(dp(activity, 48), button.width)
                                assertEquals(dp(activity, 48), button.height)
                                val flag = button.compoundDrawablesRelative[0]!!
                                assertTrue(flag.bounds.width() <= button.width - button.paddingLeft - button.paddingRight)
                                assertTrue(flag.bounds.height() <= button.height - button.paddingTop - button.paddingBottom)
                                assertTrue(button.right < activity.findViewById<View>(R.id.themeButton).left)
                                val empty = activity.findViewById<ScrollView>(R.id.emptyState)
                                if (empty.visibility == View.VISIBLE) {
                                    try {
                                        assertTextFits(activity.findViewById(R.id.emptyDescription))
                                    } catch (error: AssertionError) {
                                        problems += "$case: ${error.message}"
                                    }
                                    val content = empty.getChildAt(0)
                                    empty.scrollTo(0, content.height)
                                    assertTrue(empty.scrollY + empty.height >= content.height - content.paddingBottom)
                                    empty.scrollTo(0, 0)
                                }
                            }
                        }
                    }
                }
            }
            File(context.filesDir, "layout-evidence/editor-matrix.txt").apply {
                parentFile!!.mkdirs()
                writeText("captures=$captures\nexpected=117\nfailures=${problems.size}\n" + problems.joinToString("\n"))
            }
            assertEquals(117, captures)
            assertTrue(problems.joinToString("\n"), problems.isEmpty())
        } finally {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && originalLocales != null) {
                context.getSystemService(LocaleManager::class.java).applicationLocales = originalLocales
            }
            preferences.edit().apply {
                original.forEach { (key, state) -> if (state.first) putString(key, state.second) else remove(key) }
            }.commit()
            if (originalScale == null) shell("settings delete system font_scale")
            else shell("settings put system font_scale $originalScale")
            waitForFontScale(effectiveScale)
        }
    }

    @Test fun modePickerCancellationRestoresItsLauncherWithoutChangingTheDraft() {
        ActivityScenario.launch<EditorActivity>(Intent(context, EditorActivity::class.java)).use { scenario ->
            drain()
            var before = ""
            scenario.onActivity {
                val button = it.findViewById<Button>(R.id.modeButton)
                before = button.text.toString()
                button.requestFocusFromTouch()
                button.performClick()
            }
            // Synchronize with the dialog that owns focus before delivering Back to that window.
            onView(isRoot()).inRoot(isDialog()).perform(pressKey(KeyEvent.KEYCODE_BACK))
            onView(withId(R.id.modeButton)).check(matches(hasFocus()))
            scenario.onActivity { assertEquals(before, it.findViewById<Button>(R.id.modeButton).text.toString()) }
        }
    }

    @Test fun textFitChecksIgnoreTrailingWhitespaceButRejectVisibleOverflow() = instrumentation.runOnMainSync {
        fun fixture(text: String) = TextView(context).apply {
            this.text = text
            textSize = 16f
            setPadding(0, 0, 0, 0)
        }
        fun layout(view: TextView, width: Int, height: Int? = null) {
            view.forceLayout()
            view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height ?: 0,
                    if (height == null) View.MeasureSpec.UNSPECIFIED else View.MeasureSpec.EXACTLY))
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        }
        fun rejects(view: TextView, message: String) {
            val failure = runCatching { assertTextFits(view) }.exceptionOrNull()
            assertTrue("Expected $message, got $failure", failure is AssertionError &&
                failure.message.orEmpty().contains(message))
        }
        // Exercise whitespace at an automatic wrap, as in the actual Home paragraph.
        // An explicit newline has different line-end measurement semantics on older Android.
        val wrapped = fixture("Visible Next")
        val width = ceil(wrapped.paint.measureText("Visible")).toInt() + 2
        layout(wrapped, width)
        assertTrue("Fixture must expose the old trailing-whitespace false positive",
            (0 until wrapped.layout.lineCount).any { wrapped.layout.getLineWidth(it) > wrapped.layout.width + 1 })
        assertTextFits(wrapped)

        val overflow = fixture("Visible content must not escape its viewport").apply { setHorizontallyScrolling(true) }
        layout(overflow, width)
        rejects(overflow, "Clipped text width")
        val ellipsized = fixture("Visible content must not be replaced with dots").apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        layout(ellipsized, width)
        rejects(ellipsized, "Ellipsized text")
        val clippedHeight = fixture("Visible\nNext")
        layout(clippedHeight, width, 1)
        rejects(clippedHeight, "Clipped text height")
    }

    private fun verifyEditor(activity: EditorActivity, width: Int, scale: Float, up: Boolean) {
        val grid = activity.findViewById<GridLayout>(R.id.typeGrid)
        assertEquals(9, grid.childCount)
        assertTrue(grid.columnCount == 3 || grid.columnCount == 1)
        if (scale == 1f && width >= 360) assertEquals(3, grid.columnCount)
        if (scale == 2f && width == 320) assertEquals(1, grid.columnCount)
        val cards = (0 until grid.childCount).map { grid.getChildAt(it) as TextView }
        for (card in cards) {
            assertTextFits(card)
            assertWholeWordsFit(card)
            assertGlyphTint(card)
            assertTrue(card.width >= dp(activity, 48))
            assertTrue(card.height >= dp(activity, 48))
            val node = card.createAccessibilityNodeInfo()
            assertTrue(node.isCheckable)
            assertEquals(card.isSelected, node.isChecked)
        }
        assertTrue(cards.maxOf { it.width } - cards.minOf { it.width } <= 1)
        if (grid.columnCount == 3) {
            assertEquals(3, cards.map { it.top }.distinct().size)
            cards.chunked(3).forEach { row ->
                assertEquals(1, row.map { it.top }.distinct().size)
                assertEquals(1, row.map { it.bottom }.distinct().size)
            }
            assertTrue(grid.height <= dp(activity, if (scale == 1f) 290 else 350))
        }
        val title = activity.findViewById<View>(R.id.titleInput)
        val mode = activity.findViewById<Button>(R.id.modeButton)
        val date = activity.findViewById<Button>(R.id.dateButton)
        assertTrue(date.bottom < activity.findViewById<Button>(R.id.typeSummary).top)
        assertEquals(View.VISIBLE, grid.visibility)
        assertTrue(grid.top > date.bottom)
        assertTrue(title.bottom < mode.top)
        assertTrue(mode.bottom < date.top)
        for (view in listOf(mode, date)) {
            assertTextFits(view)
            assertWholeWordsFit(view)
            assertTrue(view.height >= dp(activity, 48))
            assertEquals(2, view.compoundDrawablesRelative.count { it != null })
        }
        if (up) {
            assertEquals(View.GONE, activity.findViewById<View>(R.id.repeatSection).visibility)
            assertEquals(View.GONE, activity.findViewById<View>(R.id.reminderSection).visibility)
            assertProgressHeading(activity.findViewById(R.id.editorProgressSection))
            assertTextFits(activity.findViewById(R.id.editorScheduleSummary))
            assertTextFits(activity.findViewById(R.id.iconButton))
        } else {
            for (id in listOf(R.id.repeatSpinner, R.id.reminderSpinner)) {
                val spinner = activity.findViewById<Spinner>(id)
                val selected = spinner.selectedView as TextView
                assertTextFits(selected)
                assertWholeWordsFit(selected)
                assertTrue(spinner.height >= dp(activity, 48))
                assertEquals(2, selected.compoundDrawablesRelative.count { it != null })
            }
        }
    }

    private fun assertTextFits(view: TextView) {
        val layout = checkNotNull(view.layout) { "Unmeasured text: ${view.text}" }
        assertTrue("Clipped text height: ${view.text}",
            layout.height <= view.height - view.compoundPaddingTop - view.compoundPaddingBottom + 1)
        val visibleWidth = minOf(layout.width, view.width - view.compoundPaddingLeft - view.compoundPaddingRight)
        for (line in 0 until layout.lineCount) {
            assertEquals("Ellipsized text: ${view.text}", 0, layout.getEllipsisCount(line))
            // getLineWidth includes invisible trailing spaces; getLineMax measures the visible extent.
            assertTrue("Clipped text width: ${view.text}; line=$line visible=${layout.getLineMax(line)} " +
                "includingWhitespace=${layout.getLineWidth(line)} available=$visibleWidth",
                layout.getLineMax(line) <= visibleWidth + 1)
        }
    }

    private fun assertGlyphTint(view: TextView) {
        val glyph = view.compoundDrawablesRelative.filterNotNull().single()
        val bitmap = Bitmap.createBitmap(glyph.bounds.width(), glyph.bounds.height(), Bitmap.Config.ARGB_8888)
        try {
            glyph.draw(Canvas(bitmap))
            val expected = view.context.getColor(R.color.accent_text) and 0x00ffffff
            var opaquePixels = 0
            for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                if (Color.alpha(pixel) == 255) {
                    opaquePixels++
                    assertEquals("Untinted catalog glyph: ${view.text}", expected, pixel and 0x00ffffff)
                }
            }
            assertTrue("Catalog glyph must have visible pixels: ${view.text}", opaquePixels > 0)
        } finally { bitmap.recycle() }
    }

    private fun assertWholeWordsFit(view: TextView) {
        val layout = checkNotNull(view.layout)
        for (line in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(line)
            if (end > 0 && end < view.text.length) assertFalse("Word split inside ${view.text}",
                view.text[end - 1].isLetter() && view.text[end].isLetter())
        }
    }

    private fun measure(context: Context, root: View, width: Int, height: Int = 800) {
        repeat(3) {
            forceLayoutTree(root)
            root.measure(View.MeasureSpec.makeMeasureSpec(dp(context, width), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dp(context, height), View.MeasureSpec.EXACTLY))
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
    }

    private fun forceLayoutTree(view: View) {
        view.forceLayout()
        if (view is ViewGroup) for (index in 0 until view.childCount) forceLayoutTree(view.getChildAt(index))
    }

    private fun capture(view: View, name: String) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(view.context.getColor(R.color.background))
            view.draw(canvas)
            File(context.filesDir, "layout-evidence/$name.png").apply {
                parentFile!!.mkdirs()
                outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        } finally { bitmap.recycle() }
    }

    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
    }

    private fun waitForFontScale(expected: Float) {
        val deadline = SystemClock.uptimeMillis() + 5_000L
        while (SystemClock.uptimeMillis() < deadline) {
            instrumentation.waitForIdleSync()
            if (abs(context.resources.configuration.fontScale - expected) < 0.01f) return
            SystemClock.sleep(50)
        }
        assertEquals(expected, context.resources.configuration.fontScale, 0.01f)
    }

    private fun drain() {
        val done = CountDownLatch(1)
        CountdownIo.submit({ Unit }) { done.countDown() }
        assertTrue(done.await(15, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
    }

    private fun dp(context: Context, value: Int): Int = (value * context.resources.displayMetrics.density).roundToInt()
}
