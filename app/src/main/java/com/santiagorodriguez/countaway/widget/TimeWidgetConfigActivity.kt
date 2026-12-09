package com.santiagorodriguez.countaway.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownTimeSnapshot
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.data.CountdownDataProblem
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.data.EventTransport
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.ui.BaseActivity
import com.santiagorodriguez.countaway.ui.EditorActivity
import com.santiagorodriguez.countaway.ui.EventTimeText
import com.santiagorodriguez.countaway.ui.InsetUtils
import com.santiagorodriguez.countaway.ui.SimpleItemSelectedListener
import com.santiagorodriguez.countaway.ui.TemporalInvalidationController

/** Independent fixed-event configuration. Never offers classic widget NEXT semantics. */
class TimeWidgetConfigActivity : BaseActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private lateinit var repository: CountdownRepository
    private lateinit var formatSpinner: Spinner
    private lateinit var customizationEditor: WidgetCustomizationEditor
    private var formats = TimeWidgetFormat.selectable
    private lateinit var eventList: ListView
    private lateinit var header: View
    private lateinit var footer: View
    private lateinit var emptyState: TextView
    private lateinit var appearanceSpinner: Spinner
    private lateinit var backgroundSpinner: Spinner
    private lateinit var saveButton: Button
    private lateinit var preview: FrameLayout
    private lateinit var previewContainer: FrameLayout
    private lateinit var temporal: TemporalInvalidationController
    private var events: List<CountdownEvent> = emptyList()
    private var choices: List<TimeWidgetChoice> = emptyList()
    private var displayedSnapshot = CountdownTime.snapshot()
    private var selectedId: String? = null
    private var generation = 0
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val manager = AppWidgetManager.getInstance(applicationContext)
        if (!WidgetInstanceValidator.isOwnedBy(manager, widgetId,
                ComponentName(applicationContext, TimeWidgetProvider::class.java))) {
            finish()
            return
        }
        setContentView(R.layout.activity_widget_config)
        InsetUtils.applySystemBarPadding(findViewById(R.id.widgetConfigRoot))
        repository = CountdownRepository(this)
        temporal = TemporalInvalidationController(this) { reload() }
        temporal.setNextPresentationBoundary { snapshot ->
            TimeWidgetChoiceResolver.nextRecurringBoundary(choices, snapshot)
        }
        eventList = findViewById(R.id.widgetEventList)
        eventList.choiceMode = ListView.CHOICE_MODE_SINGLE
        header = layoutInflater.inflate(R.layout.time_widget_config_header, eventList, false)
        footer = layoutInflater.inflate(R.layout.widget_config_footer, eventList, false)
        eventList.addHeaderView(header, null, false)
        eventList.addFooterView(footer, null, false)
        emptyState = header.findViewById(R.id.widgetEmptyState)
        appearanceSpinner = footer.findViewById(R.id.widgetAppearanceSpinner)
        backgroundSpinner = footer.findViewById(R.id.widgetBackgroundSpinner)
        saveButton = footer.findViewById(R.id.widgetSaveButton)
        preview = footer.findViewById(R.id.widgetPreviewFrame)
        previewContainer = footer.findViewById(R.id.widgetPreviewContainer)
        appearanceSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item,
            WidgetAppearance.entries.map { getString(WidgetStyleLabels.appearance(it)) }).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
        backgroundSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item,
            WidgetBackground.entries.map { getString(WidgetStyleLabels.background(it)) }).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
        val saved = WidgetPreferences(applicationContext).get(widgetId)
        formatSpinner = header.findViewById(R.id.timeConfigFormat)
        val initialFormat = TimeWidgetFormat.fromKey(savedInstanceState?.getString(STATE_FORMAT))
            ?: saved?.timeFormat ?: TimeWidgetFormat.DAYS_HOURS
        // Existing installations may keep the time layout they already configured.
        if (saved?.timeFormat == TimeWidgetFormat.LEGACY) formats = formats + TimeWidgetFormat.LEGACY
        formatSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item,
            formats.map { getString(it.label) }).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
        formatSpinner.setSelection(formats.indexOf(initialFormat))
        formatSpinner.onItemSelectedListener = SimpleItemSelectedListener { refreshPreview() }
        val defaults = WidgetDefaultsPreferences(applicationContext).get()
        // The distinct time widget starts in its editorial Horizon treatment;
        // existing instances always restore their exact saved appearance/background.
        val style = saved?.let { WidgetStyleSelection(it.appearance, it.background, it.customization) }
            ?: WidgetStyleSelection(defaults.appearance, WidgetBackground.HORIZON)
        customizationEditor = WidgetCustomizationEditor(this, footer.findViewById(R.id.widgetCustomization),
            style.customization, savedInstanceState, ::refreshPreview)
        selectedId = savedInstanceState?.getString(STATE_EVENT_ID) ?: saved?.eventId
        appearanceSpinner.setSelection(savedInstanceState?.getInt(STATE_APPEARANCE)
            ?: WidgetAppearance.entries.indexOf(style.appearance))
        backgroundSpinner.setSelection(savedInstanceState?.getInt(STATE_BACKGROUND)
            ?: WidgetBackground.entries.indexOf(style.background))
        val listener = SimpleItemSelectedListener { refreshPreview() }
        appearanceSpinner.onItemSelectedListener = listener
        var previousPreset = backgroundSpinner.selectedItemPosition
        backgroundSpinner.onItemSelectedListener = SimpleItemSelectedListener { position ->
            val changed = position != previousPreset
            previousPreset = position
            if (!changed || !customizationEditor.selectPreset()) refreshPreview()
        }
        eventList.setOnItemClickListener { _, _, position, _ ->
            if (loading) return@setOnItemClickListener
            val index = position - eventList.headerViewsCount
            if (index !in events.indices) return@setOnItemClickListener
            selectedId = events[index].id
            saveButton.isEnabled = TimeWidgetChoiceResolver.selectedId(choices, selectedId) != null
            refreshPreview()
        }
        footer.findViewById<Button>(R.id.widgetCreateButton).apply {
            setText(R.string.time_widget_create_event_with_time)
            setOnClickListener {
                // The normal editor still requires the user to choose a time.
                startActivity(Intent(this@TimeWidgetConfigActivity, EditorActivity::class.java))
            }
        }
        saveButton.setOnClickListener { save() }
        saveButton.isEnabled = false
        refreshPreview()
    }

    override fun onResume() {
        super.onResume()
        if (::temporal.isInitialized) {
            val snapshot = CountdownTime.snapshot()
            temporal.start(snapshot)
            reload()
        }
    }

    override fun onPause() {
        if (::temporal.isInitialized) temporal.stop()
        generation++
        super.onPause()
    }

    override fun onDestroy() {
        if (::customizationEditor.isInitialized) customizationEditor.dismissPicker()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::appearanceSpinner.isInitialized) {
            customizationEditor.saveState(outState)
            outState.putString(STATE_EVENT_ID, selectedId?.let(EventTransport::wireId))
            outState.putString(STATE_FORMAT, selectedFormat().key)
            outState.putInt(STATE_APPEARANCE, appearanceSpinner.selectedItemPosition)
            outState.putInt(STATE_BACKGROUND, backgroundSpinner.selectedItemPosition)
        }
        super.onSaveInstanceState(outState)
    }

    private fun reload() {
        val current = ++generation
        loading = true
        saveButton.isEnabled = false
        CountdownIo.submit(
            task = { repository.loadResult() },
            onComplete = { result ->
                if (current != generation || isFinishing || isDestroyed) return@submit
                // One actual instant controls ordering, displayed occurrence and preview.
                val snapshot = CountdownTime.snapshot()
                showLoaded(
                    result.getOrElse { CountdownLoadResult.Failure(CountdownDataProblem.CORRUPT) },
                    snapshot,
                )
            },
        )
    }

    private fun showLoaded(load: CountdownLoadResult, snapshot: CountdownTimeSnapshot) {
        loading = false
        displayedSnapshot = snapshot
        if (load is CountdownLoadResult.Success) {
            choices = TimeWidgetChoiceResolver.choices(load.events, snapshot)
            events = choices.map { it.event }
            selectedId = TimeWidgetChoiceResolver.selectedId(choices, selectedId)
            val items = choices.map { choice ->
                val target = choice.target
                val ambiguous = target.zone.rules.getValidOffsets(target.toLocalDateTime()).size > 1
                val zone = if (target.zone != snapshot.zone || ambiguous) {
                    " · " + target.zone.id + (if (ambiguous) " (${target.offset})" else "")
                } else ""
                EventTransport.preview(choice.event.title) + " · " +
                    EventTimeText.dateTime(this, target) + zone
            }
            eventList.adapter = ArrayAdapter(this, R.layout.item_widget_event, android.R.id.text1, items)
            emptyState.visibility = if (events.isEmpty()) View.VISIBLE else View.GONE
            emptyState.setText(R.string.time_widget_no_events)
            val index = events.indexOfFirst { it.id == selectedId }
            eventList.clearChoices()
            if (index >= 0) eventList.setItemChecked(index + eventList.headerViewsCount, true)
            saveButton.isEnabled = index >= 0
        } else {
            val failure = load as CountdownLoadResult.Failure
            choices = emptyList()
            events = emptyList()
            emptyState.visibility = View.VISIBLE
            emptyState.setText(if (failure.problem == CountdownDataProblem.UNSUPPORTED_SCHEMA)
                R.string.widget_data_newer_version else R.string.widget_data_error)
            eventList.adapter = ArrayAdapter<String>(this, R.layout.item_widget_event,
                android.R.id.text1, emptyList())
            eventList.clearChoices()
            saveButton.isEnabled = false
        }
        temporal.reschedule(snapshot)
        refreshPreview()
    }

    private fun refreshPreview() {
        if (!::customizationEditor.isInitialized) return
        val appearance = WidgetAppearance.entries.getOrElse(appearanceSpinner.selectedItemPosition) {
            WidgetAppearance.SYSTEM
        }
        val background = WidgetBackground.entries.getOrElse(backgroundSpinner.selectedItemPosition) {
            WidgetBackground.HORIZON
        }
        val configuration = WidgetConfiguration(selectedId, appearance, background,
            timeFormat = selectedFormat(), customization = customizationEditor.value)
        customizationEditor.updateAppearance(appearance, background)
        val event = events.firstOrNull { it.id == selectedId }
        val dimensions = WidgetPreviewGeometry.dimensions(
            AppWidgetManager.getInstance(applicationContext).getAppWidgetOptions(widgetId),
            resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE,
            timed = true,
            density = resources.displayMetrics.density,
        )
        val views = TimeWidgetRenderer.render(
            this, this, widgetId, configuration, event, null, displayedSnapshot,
            dimensions.widthDp, dimensions.heightDp, hashMapOf(), interactive = false)
        runCatching {
            preview.removeAllViews()
            preview.addView(views.apply(this, preview))
            WidgetPreviewGeometry.fit(previewContainer, preview, dimensions)
        }.onFailure { android.util.Log.w("CountAwayTimeWidget", "Preview unavailable", it) }
        footer.findViewById<TextView>(R.id.widgetStyleSummary).text = getString(
            R.string.widget_style_summary,
            customizationEditor.backgroundLabel(background),
            getString(WidgetStyleLabels.appearance(appearance)))
    }

    private fun save() {
        if (loading || !saveButton.isEnabled) return
        val id = TimeWidgetChoiceResolver.selectedId(choices, selectedId) ?: return
        val manager = AppWidgetManager.getInstance(applicationContext)
        if (!WidgetInstanceValidator.isOwnedBy(manager, widgetId,
                ComponentName(applicationContext, TimeWidgetProvider::class.java))) {
            Toast.makeText(this, R.string.widget_instance_unavailable, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val appearance = WidgetAppearance.entries.getOrNull(appearanceSpinner.selectedItemPosition)
            ?: return
        val background = WidgetBackground.entries.getOrNull(backgroundSpinner.selectedItemPosition)
            ?: return
        WidgetPreferences(applicationContext).save(widgetId, id, appearance, background,
            WidgetEventSelection.FIXED, timeFormat = selectedFormat(), customization = customizationEditor.value)
        val appContext = applicationContext
        CountdownIo.execute {
            runCatching { TimeWidgetProvider.updateWidget(appContext, manager, widgetId) }
            runCatching { WidgetUpdateScheduler.ensureScheduled(appContext) }
        }
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }

    private fun selectedFormat() = formats.getOrElse(formatSpinner.selectedItemPosition) { formats.first() }

    private companion object {
        const val STATE_FORMAT = "time_widget_format"
        const val STATE_EVENT_ID = "time_widget_event"
        const val STATE_APPEARANCE = "time_widget_appearance"
        const val STATE_BACKGROUND = "time_widget_background"
    }
}
