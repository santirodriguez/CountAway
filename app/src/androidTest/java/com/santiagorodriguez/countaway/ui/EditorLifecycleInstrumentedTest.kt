package com.santiagorodriguez.countaway.ui

import android.content.Intent
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Button
import android.widget.EditText
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class EditorLifecycleInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val repository = CountdownRepository(context)

    @Test fun intervalFieldsReflowForLargeTextAndReturnToOneRow() = instrumentation.runOnMainSync {
        for (locale in listOf("en", "es", "ca", "ja", "zh-Hans")) {
            val config = Configuration(context.resources.configuration).apply {
                setLocale(java.util.Locale.forLanguageTag(locale))
                fontScale = 2f
            }
            val themed = ContextThemeWrapper(context.createConfigurationContext(config), R.style.Theme_CountAway)
            val amount = EditText(themed).apply { textSize = 18f; setText("365") }
            val units = Spinner(themed, Spinner.MODE_DROPDOWN).apply {
                adapter = ArrayAdapter(themed, R.layout.editor_spinner_item,
                    listOf(R.string.interval_days, R.string.interval_weeks, R.string.interval_months,
                        R.string.interval_years).map { themed.getString(it) })
            }
            val fields = IntervalFields(themed, amount, units)
            for (width in listOf(180, 480, 180)) {
                val px = (width * themed.resources.displayMetrics.density).toInt()
                fields.measure(View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                fields.layout(0, 0, px, fields.measuredHeight)
                val box = fields.getChildAt(1)
                assertEquals(locale, if (width == 180) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL,
                    fields.orientation)
                assertTrue(locale, box.top >= amount.bottom || box.left >= amount.right)
                assertTrue(locale, box.right <= px && box.bottom <= fields.height)
                assertTrue(locale, amount.width >= amount.paint.measureText("365"))
            }
        }
    }

    @Test fun customRepeatKeepsDraftAndDoesNotApplyCancelledEdits() = withFixture { original ->
        val event = fixture().copy(date = LocalDate.now().plusDays(1))
        repository.save(original + event)
        ActivityScenario.launch<EditorActivity>(Intent(context, EditorActivity::class.java)
            .putExtra(EditorActivity.EXTRA_EVENT_ID, event.id)).use { scenario ->
            fun openCustom() {
                scenario.onActivity {
                    val spinner = it.findViewById<android.widget.Spinner>(R.id.repeatSpinner)
                    spinner.setSelection(spinner.count - 1)
                }
                instrumentation.waitForIdleSync()
            }
            fun amount() = onView(withId(R.id.intervalNumber)).inRoot(isDialog())
            drain()
            openCustom()
            amount().perform(androidx.test.espresso.action.ViewActions.replaceText("4"))
            scenario.recreate()
            drain()
            amount().check(androidx.test.espresso.assertion.ViewAssertions.matches(
                androidx.test.espresso.matcher.ViewMatchers.withText("4")))
            lateinit var expected: String
            scenario.onActivity { activity ->
                val format = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
                    .withLocale(activity.resources.configuration.locales[0])
                val dates = listOf(0L, 28L, 56L).joinToString("\n") { event.date.plusDays(it).format(format) }
                expected = activity.getString(R.string.interval_preview,
                    activity.resources.getQuantityString(R.plurals.repeat_n_weeks, 4, 4), dates)
            }
            onView(androidx.test.espresso.matcher.ViewMatchers.withText(expected)).inRoot(isDialog())
                .check(androidx.test.espresso.assertion.ViewAssertions.matches(
                    androidx.test.espresso.matcher.ViewMatchers.isDisplayed()))
            DialogEvidenceCapture.save(instrumentation, "repeat-four-weeks")
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())
            instrumentation.waitForIdleSync()
            openCustom()
            amount().perform(androidx.test.espresso.action.ViewActions.replaceText("0"))
            onView(withId(android.R.id.button1)).inRoot(isDialog()).check(
                androidx.test.espresso.assertion.ViewAssertions.matches(
                    org.hamcrest.Matchers.not(androidx.test.espresso.matcher.ViewMatchers.isEnabled())))
            onView(withId(android.R.id.button2)).inRoot(isDialog()).perform(click())
            scenario.onActivity { it.findViewById<Button>(R.id.saveButton).performClick() }
            drain()
            assertEquals("weeks:4", events().single { it.id == event.id }.repeatRule.storageKey)
        }
    }

    @Test fun namedTagPrefillCanBeRemovedAndCancelDoesNotCommitStagedChoices() {
        val original = (repository.loadResult() as CountdownLoadResult.Success).document
        val tag = com.santiagorodriguez.countaway.model.EventTag(UUID.randomUUID().toString(), "Lunar test")
        val catalog = original.tags + tag
        repository.replaceCatalog(original, catalog)
        fun dialogClick(text: String) {
            onView(androidx.test.espresso.matcher.ViewMatchers.withText(text)).inRoot(isDialog()).perform(click())
        }
        try {
            val intent = Intent(context, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_INITIAL_TAG, tag.id)
            ActivityScenario.launch<EditorActivity>(intent).use { scenario ->
                drain()
                scenario.onActivity {
                    val tags = it.findViewById<Button>(R.id.editTags)
                    assertTrue(tags.text.contains(tag.name))
                    tags.performClick()
                }
                dialogClick(tag.name)
                dialogClick(context.getString(R.string.org_create))
                dialogClick(context.getString(R.string.action_cancel))
                dialogClick(context.getString(R.string.action_cancel))
                scenario.onActivity {
                    val tags = it.findViewById<Button>(R.id.editTags)
                    assertTrue(tags.text.contains(tag.name))
                    tags.performClick()
                }
                dialogClick(tag.name)
                dialogClick(context.getString(android.R.string.ok))
                scenario.recreate()
                drain()
                scenario.onActivity {
                    assertFalse(it.findViewById<Button>(R.id.editTags).text.contains(tag.name))
                }
            }
            assertEquals(original.copy(tags = catalog), (repository.loadResult() as CountdownLoadResult.Success).document)
        } finally {
            repository.replaceCatalog(original.copy(tags = catalog), original.tags)
            drain()
        }
    }

    @Test fun foldedNoteSurvivesRecreationAndOtherFieldEdits() {
        ActivityScenario.launch<EditorActivity>(Intent(context, EditorActivity::class.java)).use { scenario ->
            drain()
            val note = "Private\n東京 🌎"
            scenario.onActivity {
                it.findViewById<Button>(R.id.toggleNotes).performClick()
                val input = it.findViewById<EditText>(R.id.eventNote)
                input.setText(note)
                input.text.replace(0, input.length(), "🌎".repeat(1001))
                assertEquals(note, input.text.toString())
                input.text.replace(0, input.length(), "🌎".repeat(1000))
                assertEquals("🌎".repeat(1000), input.text.toString())
                input.setText(note)
                it.findViewById<Button>(R.id.toggleNotes).performClick()
                it.findViewById<EditText>(R.id.titleInput).setText("New title")
            }
            scenario.recreate()
            drain()
            scenario.onActivity {
                assertEquals(android.view.View.GONE, it.findViewById<EditText>(R.id.eventNote).visibility)
                it.findViewById<Button>(R.id.toggleNotes).performClick()
                assertEquals(note, it.findViewById<EditText>(R.id.eventNote).text.toString())
                assertEquals("New title", it.findViewById<EditText>(R.id.titleInput).text.toString())
            }
        }
    }

    @Test fun choiceSelectionKeepsKeyboardFocusAndExposesCheckedRole() {
        val scenario = ActivityScenario.launch<EditorActivity>(Intent(context, EditorActivity::class.java))
        try {
            drain()
            scenario.onActivity { activity ->
                activity.findViewById<Button>(R.id.typeSummary).performClick()
                val grid = activity.findViewById<android.widget.GridLayout>(R.id.typeGrid)
                val target = grid.getChildAt(grid.childCount - 1)
                target.isFocusableInTouchMode = true
                assertTrue(target.requestFocus())
                target.performClick()
                assertSame(target, grid.getChildAt(grid.childCount - 1))
                assertTrue(target.hasFocus())
                val node = target.createAccessibilityNodeInfo()
                assertEquals(android.widget.RadioButton::class.java.name, node.className)
                assertTrue(node.isCheckable)
                assertTrue(node.isChecked)
            }
        } finally { scenario.close() }
    }

    @Test fun newSaveHeldAcrossTwoRecreationsCreatesOnlyOneEvent() = withFixture { original ->
        val title = "Lifecycle-${UUID.randomUUID()}"
        val scenario = ActivityScenario.launch<EditorActivity>(Intent(context, EditorActivity::class.java))
        val release = CountDownLatch(1)
        try {
            drain()
            scenario.onActivity { it.findViewById<EditText>(R.id.titleInput).setText(title) }
            blockWorker(release)
            scenario.onActivity { it.findViewById<Button>(R.id.saveButton).performClick() }
            scenario.recreate()
            scenario.recreate()
            val awaitDestroyed = watchDestruction(scenario)
            release.countDown()
            drain()
            val created = events().filter { it.title == title }
            assertEquals(1, created.size)
            assertEquals(original.size + 1, events().size)
            awaitDestroyed()
        } finally {
            release.countDown()
            drain()
            scenario.close()
        }
    }

    @Test fun staleDraftKeepsItsOriginalRevisionAndReloadDiscardsIt() = withFixture { original ->
        val event = fixture()
        repository.save(original + event)
        val scenario = ActivityScenario.launch<EditorActivity>(Intent(context, EditorActivity::class.java)
            .putExtra(EditorActivity.EXTRA_EVENT_ID, event.id))
        try {
            drain()
            scenario.onActivity { it.findViewById<EditText>(R.id.titleInput).setText("Stale draft") }
            val newer = event.copy(title = "External edit")
            repository.save(original + newer)
            scenario.recreate()
            drain()
            scenario.onActivity { it.findViewById<Button>(R.id.saveButton).performClick() }
            clickDialog(R.string.data_conflict_keep_editing)
            scenario.recreate()
            drain()
            scenario.onActivity { it.findViewById<Button>(R.id.saveButton).performClick() }
            assertEquals(newer, events().single { it.id == event.id })
            clickDialog(R.string.data_conflict_reload)
            drain()
            scenario.onActivity {
                assertEquals(newer.title, it.findViewById<EditText>(R.id.titleInput).text.toString())
                it.findViewById<EditText>(R.id.titleInput).setText("After reload")
                it.findViewById<Button>(R.id.saveButton).performClick()
            }
            drain()
            assertEquals("After reload", events().single { it.id == event.id }.title)
        } finally { scenario.close() }
    }

    @Test fun deletedEventCannotBeResurrectedByRecreatedEditor() = withFixture { original ->
        val event = fixture()
        repository.save(original + event)
        val scenario = ActivityScenario.launch<EditorActivity>(Intent(context, EditorActivity::class.java)
            .putExtra(EditorActivity.EXTRA_EVENT_ID, event.id))
        val release = CountDownLatch(1)
        try {
            drain()
            scenario.onActivity { it.findViewById<EditText>(R.id.titleInput).setText("Stale") }
            repository.save(original)
            blockWorker(release)
            scenario.recreate()
            val awaitDestroyed = watchDestruction(scenario)
            release.countDown()
            drain()
            assertEquals(original, events())
            awaitDestroyed()
        } finally { release.countDown(); drain(); scenario.close() }
    }

    @Test fun editAndDeleteFinishTheirNotificationCleanupAfterRecreation() = withFixture { original ->
        for (delete in listOf(false, true)) {
            val event = fixture()
            repository.save(original + event)
            val delivery = com.santiagorodriguez.countaway.notification.ArrivalNotificationState(context)
            delivery.markDelivered(event, event.date)
            val scenario = ActivityScenario.launch<EditorActivity>(Intent(context, EditorActivity::class.java)
                .putExtra(EditorActivity.EXTRA_EVENT_ID, event.id))
            val release = CountDownLatch(1)
            try {
                drain()
                if (!delete) {
                    scenario.onActivity { it.findViewById<android.widget.Spinner>(R.id.repeatSpinner).setSelection(1) }
                    instrumentation.waitForIdleSync()
                }
                blockWorker(release)
                scenario.onActivity {
                    it.findViewById<Button>(if (delete) R.id.deleteButton else R.id.saveButton).performClick()
                }
                if (delete) clickDialog(R.string.action_delete)
                scenario.recreate()
                release.countDown()
                drain()
                assertNull(delivery.deliveredDate(event.id))
                if (delete) assertFalse(events().any { it.id == event.id })
                else assertNotEquals(event.repeatRule, events().single { it.id == event.id }.repeatRule)
            } finally {
                release.countDown()
                drain()
                scenario.close()
                delivery.remove(event.id)
            }
        }
    }

    private fun watchDestruction(scenario: ActivityScenario<EditorActivity>): () -> Unit {
        val destroyed = CountDownLatch(1)
        lateinit var target: EditorActivity
        val callback = ActivityLifecycleCallback { activity, stage ->
            if (activity === target && stage == Stage.DESTROYED) destroyed.countDown()
        }
        scenario.onActivity {
            target = it
            ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(callback)
        }
        return {
            try { assertTrue("Editor should finish after storage reconciliation", destroyed.await(15, TimeUnit.SECONDS)) }
            finally {
                instrumentation.runOnMainSync {
                    ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(callback)
                }
            }
        }
    }

    private fun clickDialog(text: Int) {
        val buttonId = if (text == R.string.data_conflict_keep_editing) android.R.id.button2 else android.R.id.button1
        onView(withId(buttonId)).inRoot(isDialog()).perform(click())
        instrumentation.waitForIdleSync()
    }

    private fun blockWorker(release: CountDownLatch) {
        val entered = CountDownLatch(1)
        CountdownIo.execute {
            entered.countDown()
            check(release.await(15, TimeUnit.SECONDS))
        }
        assertTrue(entered.await(15, TimeUnit.SECONDS))
    }

    private fun drain() {
        val completed = CountDownLatch(1)
        CountdownIo.submit({ Unit }) { completed.countDown() }
        assertTrue(completed.await(15, TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
    }

    private fun events() = (repository.loadResult() as CountdownLoadResult.Success).events
    private fun fixture() = CountdownEvent(UUID.randomUUID().toString(), "Original",
        LocalDate.of(2027, 1, 1), EventType.EVENT, createdAt = Instant.parse("2026-01-01T00:00:00Z"))

    // Real Activity handoff needs the target app's store. Preserve its complete original payload;
    // the CI instrumentation installation is disposable and every test restores its fixture.
    private fun withFixture(test: (List<CountdownEvent>) -> Unit) {
        drain()
        val original = events()
        try { test(original) } finally { drain(); repository.save(original) }
    }
}
