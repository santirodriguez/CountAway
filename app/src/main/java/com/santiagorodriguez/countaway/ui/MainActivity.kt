package com.santiagorodriguez.countaway.ui

import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.backup.AutoBackupScheduler
import com.santiagorodriguez.countaway.countdown.CountdownEventOrder
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.countdown.CountdownTimeSnapshot
import com.santiagorodriguez.countaway.data.CountdownDataProblem
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.data.EventTransport
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.notification.ArrivalNotificationScheduler
import com.santiagorodriguez.countaway.notification.ArrivalNotifier
import com.santiagorodriguez.countaway.widget.CountdownWidgetProvider
import com.santiagorodriguez.countaway.widget.TimeWidgetProvider
import com.santiagorodriguez.countaway.widget.WidgetPinSetupActivity
import com.santiagorodriguez.countaway.widget.WidgetUpdateScheduler
import java.time.LocalDate

class MainActivity : BaseActivity() {
    private lateinit var repository: CountdownRepository
    private lateinit var adapter: CountdownEventAdapter
    private lateinit var eventActions: HomeEventActions
    private lateinit var countdownList: ListView
    private lateinit var emptyState: View
    private lateinit var emptyStateIcon: View
    private lateinit var emptyTitle: TextView
    private lateinit var emptyDescription: TextView
    private lateinit var addCountdownButton: Button
    private lateinit var languageButton: Button
    private lateinit var languageChooser: LanguageChooser
    private lateinit var renderedLanguage: String
    private var restoreLanguageFocus = false
    private var restoreLanguageAccessibilityFocus = false
    private lateinit var temporalInvalidationController: TemporalInvalidationController
    private var loadGeneration = 0
    private var detachedListAnchor: HomeListAnchor? = null

    private data class HomeListAnchor(val eventId: String?, val position: Int, val offset: Int)
    private val clockHandler = Handler(Looper.getMainLooper())
    private var clockVisible = false
    private val clockTick = object : Runnable {
        override fun run() {
            if (!clockVisible || isFinishing || isDestroyed) return
            if (adapter.hasTimedEvents()) {
                adapter.tickVisible(countdownList, CountdownTime.snapshot().now)
                clockHandler.postDelayed(this, 1_000L)
            }
        }
    }

    private fun scheduleClockTick() {
        clockHandler.removeCallbacks(clockTick)
        if (clockVisible && adapter.hasTimedEvents()) {
            clockHandler.postDelayed(clockTick, 1_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        InsetUtils.applySystemBarPadding(findViewById(R.id.mainRoot))

        repository = CountdownRepository(this)
        eventActions = HomeEventActions(this,
            lastNonConfigurationInstance as? HomeEventActions.Session ?: HomeEventActions.Session(),
            ::openEditor, ::openWidgetPinSetup,
        ) { rebuildRows ->
            if (rebuildRows) detachHomeRows()
            refreshTemporalState(CountdownTime.snapshot())
        }
        adapter = CountdownEventAdapter(this, ::openWidgetPinSetup, ::openEditor, eventActions::show)
        countdownList = findViewById(R.id.countdownList)
        emptyState = findViewById(R.id.emptyState)
        emptyStateIcon = findViewById(R.id.emptyStateIcon)
        emptyTitle = findViewById(R.id.emptyTitle)
        emptyDescription = findViewById(R.id.emptyDescription)
        addCountdownButton = findViewById(R.id.addCountdownButton)
        languageButton = findViewById(R.id.languageButton)
        languageChooser = LanguageChooser(this, languageButton)
        renderedLanguage = LanguageManager.currentLanguageTag(this)
        restoreLanguageFocus = savedInstanceState?.getBoolean(STATE_LANGUAGE_FOCUS) ?: false
        restoreLanguageAccessibilityFocus = savedInstanceState?.getBoolean(STATE_LANGUAGE_ACCESSIBILITY_FOCUS) ?: false
        temporalInvalidationController = TemporalInvalidationController(this, ::refreshTemporalState)

        countdownList.adapter = adapter
        countdownList.emptyView = emptyState
        countdownList.setOnItemClickListener { _, _, position, _ -> openEditor(adapter.getItem(position)) }
        countdownList.setOnItemLongClickListener { _, _, position, _ ->
            openWidgetPinSetup(adapter.getItem(position))
            true
        }

        addCountdownButton.setOnClickListener {
            startActivity(Intent(this, EditorActivity::class.java))
        }
        findViewById<View>(R.id.themeButton).setOnClickListener { showThemePicker() }
        findViewById<View>(R.id.aboutButton).setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
    }

    override fun onRetainNonConfigurationInstance(): Any = eventActions.session

    override fun onResume() {
        super.onResume()
        clockVisible = true
        if (LanguageManager.currentLanguageTag(this) != renderedLanguage) {
            recreate()
            return
        }
        runCatching { AutoBackupScheduler.ensureScheduled(applicationContext) }
        val snapshot = CountdownTime.snapshot()
        temporalInvalidationController.start(snapshot)
        refreshTemporalState(snapshot)
        eventActions.resume()
        languageChooser.render()
        renderThemeButton()
        if (restoreLanguageFocus || restoreLanguageAccessibilityFocus) {
            languageButton.requestFocus()
            if (restoreLanguageAccessibilityFocus) {
                languageButton.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
            }
            restoreLanguageFocus = false
            restoreLanguageAccessibilityFocus = false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_LANGUAGE_FOCUS, languageButton.hasFocus())
        outState.putBoolean(STATE_LANGUAGE_ACCESSIBILITY_FOCUS, languageButton.isAccessibilityFocused)
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        clockVisible = false
        clockHandler.removeCallbacks(clockTick)
        eventActions.pause()
        temporalInvalidationController.stop()
        loadGeneration += 1
        super.onPause()
    }

    override fun onDestroy() {
        eventActions.close()
        languageChooser.dismiss()
        super.onDestroy()
    }

    private fun refreshTemporalState(snapshot: CountdownTimeSnapshot) {
        val generation = ++loadGeneration
        setAddEnabled(false)
        countdownList.isEnabled = false
        val context = applicationContext

        CountdownIo.submit(
            task = {
                val result = repository.loadResult()
                if (result is CountdownLoadResult.Success) {
                    ArrivalNotifier.reconcileVisibleNotifications(context, result.events, snapshot)
                }
                result
            },
            onComplete = { result ->
                if (generation != loadGeneration || isFinishing || isDestroyed) return@submit
                renderData(
                    result.getOrElse { CountdownLoadResult.Failure(CountdownDataProblem.CORRUPT) },
                    snapshot.today,
                )
            },
        )

        CountdownIo.execute {
            runCatching { CountdownWidgetProvider.updateAllWidgets(context, snapshot) }
            runCatching { TimeWidgetProvider.updateAllWidgets(context, snapshot) }
            runCatching { WidgetUpdateScheduler.ensureScheduled(context, snapshot) }
            runCatching { ArrivalNotificationScheduler.ensureScheduled(context, snapshot) }
        }
    }

    private fun detachHomeRows() {
        if (detachedListAnchor != null) return
        val position = countdownList.firstVisiblePosition
        val top = countdownList.getChildAt(0)?.top ?: countdownList.paddingTop
        val eventId = if (position in 0 until adapter.count) adapter.getItem(position).id else null
        detachedListAnchor = HomeListAnchor(eventId, position, top - countdownList.paddingTop)

        // Reset and Undo change the list and the height of its sibling notice.
        // Drop the old children before that layout instead of recycling them.
        clockHandler.removeCallbacks(clockTick)
        countdownList.emptyView = null
        countdownList.adapter = null
    }

    private fun submitHomeRows(events: List<CountdownEvent>, today: LocalDate) {
        adapter.submit(events, today)
        val anchor = detachedListAnchor ?: return
        detachedListAnchor = null
        countdownList.adapter = adapter
        countdownList.emptyView = emptyState
        if (adapter.count > 0) {
            val position = (0 until adapter.count).firstOrNull { adapter.getItem(it).id == anchor.eventId }
                ?: anchor.position.coerceIn(0, adapter.count - 1)
            countdownList.setSelectionFromTop(position, anchor.offset)
        }
    }

    private fun renderData(result: CountdownLoadResult, today: LocalDate) {
        when (result) {
            is CountdownLoadResult.Success -> {
                eventActions.reconcileUndo(result.events)
                submitHomeRows(CountdownEventOrder.sortedForDisplay(result.events, today), today)
                scheduleClockTick()
                emptyStateIcon.visibility = View.VISIBLE
                emptyTitle.setText(R.string.empty_title)
                emptyDescription.setText(R.string.empty_description)
                countdownList.isEnabled = true
                setAddEnabled(true)
            }
            is CountdownLoadResult.Failure -> {
                submitHomeRows(emptyList(), today)
                clockHandler.removeCallbacks(clockTick)
                emptyStateIcon.visibility = View.GONE
                if (result.problem == CountdownDataProblem.UNSUPPORTED_SCHEMA) {
                    emptyTitle.setText(R.string.data_newer_version_title)
                    emptyDescription.setText(R.string.data_newer_version_description)
                } else {
                    emptyTitle.setText(R.string.data_error_title)
                    emptyDescription.setText(R.string.data_error_description)
                }
                countdownList.isEnabled = false
                setAddEnabled(false)
            }
        }
    }

    private fun openEditor(event: CountdownEvent) {
        startActivity(Intent(this, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_EVENT_ID, EventTransport.wireId(event.id)))
    }

    private fun openWidgetPinSetup(event: CountdownEvent) {
        startActivity(
            Intent(this, WidgetPinSetupActivity::class.java)
                .putExtra(WidgetPinSetupActivity.EXTRA_EVENT_ID, EventTransport.wireId(event.id)),
        )
    }

    private fun setAddEnabled(enabled: Boolean) {
        addCountdownButton.isEnabled = enabled
        addCountdownButton.alpha = if (enabled) 1f else 0.45f
    }

    private fun showThemePicker() {
        val anchor = findViewById<View>(R.id.themeButton)
        val focus = EditorDialogFocus(this).apply { capture(anchor) }
        val themes = ThemeManager.AppTheme.entries
        // An explicit app theme overrides the Activity; the application keeps the system night mode.
        val systemIsDark = (applicationContext.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val systemMode = if (systemIsDark) R.string.widget_appearance_dark
            else R.string.widget_appearance_light
        val choices = listOf(
            DialogChoice(
                title = getString(R.string.widget_appearance_system),
                iconRes = R.drawable.ic_theme_device,
                subtitle = getString(R.string.theme_system_current, getString(systemMode)),
            ),
            DialogChoice(getString(R.string.widget_appearance_light), R.drawable.ic_theme_sun),
            DialogChoice(getString(R.string.widget_appearance_dark), R.drawable.ic_theme_moon),
        )
        val picker = AlertDialog.Builder(this)
            .setTitle(R.string.widget_appearance_label)
            .setSingleChoiceItems(DialogChoiceAdapter(this, choices), themes.indexOf(ThemeManager.currentTheme(this))) { dialog, which ->
                dialog.dismiss()
                ThemeManager.setTheme(this, themes[which])
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        picker.setOnDismissListener { focus.restore(anchor) }
        picker.show()
    }

    private fun renderThemeButton() {
        val button = findViewById<TextView>(R.id.themeButton)
        when (ThemeManager.currentTheme(this)) {
            ThemeManager.AppTheme.SYSTEM -> {
                button.text = "◐"
                button.contentDescription = getString(R.string.theme_follow_system)
            }
            ThemeManager.AppTheme.LIGHT -> {
                button.text = "☀"
                button.contentDescription = getString(R.string.widget_appearance_light)
            }
            ThemeManager.AppTheme.DARK -> {
                button.text = "☾"
                button.contentDescription = getString(R.string.widget_appearance_dark)
            }
        }
    }

    private companion object {
        const val STATE_LANGUAGE_FOCUS = "language_focus"
        const val STATE_LANGUAGE_ACCESSIBILITY_FOCUS = "language_accessibility_focus"
    }
}
