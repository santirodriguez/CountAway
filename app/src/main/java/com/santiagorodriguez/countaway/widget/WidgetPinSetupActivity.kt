package com.santiagorodriguez.countaway.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.app.AlertDialog
import android.view.View
import android.widget.CheckBox
import com.santiagorodriguez.countaway.ui.EditorActivity
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownOccurrenceResolver
import com.santiagorodriguez.countaway.countdown.CountdownTimeSnapshot
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.data.EventTransport
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.ui.ChoiceAccessibility
import com.santiagorodriguez.countaway.ui.BaseActivity
import com.santiagorodriguez.countaway.ui.EventIconPresentation
import com.santiagorodriguez.countaway.ui.InsetUtils
import com.santiagorodriguez.countaway.ui.TemporalInvalidationController
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class WidgetPinSetupActivity : BaseActivity() {
    private lateinit var repository: CountdownRepository
    private lateinit var appearanceGroup: RadioGroup
    private lateinit var backgroundRows: LinearLayout
    private lateinit var customizationEditor: WidgetCustomizationEditor
    private lateinit var previewController: WidgetPreviewController
    private lateinit var addButton: Button
    private lateinit var eventId: String
    private var event: CountdownEvent? = null
    private var availableEvents = emptyList<CountdownEvent>()
    private var chooseInitialFamily = true
    private var timeFormat = TimeWidgetFormat.DAYS_HOURS
    private var orderedForTime: Boolean? = null
    private var family = WidgetFamily.DAYS
    private lateinit var familyGroup: RadioGroup
    private var selectedBackground = WidgetBackground.CLASSIC
    private var loadGeneration = 0
    private var eventLoading = true
    private lateinit var temporalInvalidation: TemporalInvalidationController

    private var pendingSnapshot: WidgetPinRequestSnapshot? = null
    private var baselineWidgetIds: Set<Int> = emptySet()
    private var awaitingPinResult = false
    private var pinUiWasShown = false
    private var reconcileGeneration = 0
    private var reconcileScheduled = false
    private var reconcileAttempt = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val requestedEventId = intent.getStringExtra(EXTRA_EVENT_ID)
        if (requestedEventId.isNullOrBlank()) {
            finish()
            return
        }
        eventId = requestedEventId

        setContentView(R.layout.activity_widget_pin_setup)
        InsetUtils.applySystemBarPadding(findViewById(R.id.widgetPinSetupRoot))

        repository = CountdownRepository(applicationContext)
        temporalInvalidation = TemporalInvalidationController(this) { snapshot ->
            updatePreview(snapshot)
            loadEvent(eventId)
        }
        appearanceGroup = findViewById(R.id.widgetPinSetupAppearanceGroup)
        // At large font sizes give every radio label a full-width touch target.
        if (resources.configuration.fontScale >= 1.5f) {
            appearanceGroup.orientation = LinearLayout.VERTICAL
            for (index in 0 until appearanceGroup.childCount) {
                val button = appearanceGroup.getChildAt(index)
                val params = button.layoutParams as RadioGroup.LayoutParams
                params.width = LinearLayout.LayoutParams.MATCH_PARENT
                params.weight = 0f
                button.layoutParams = params
            }
        }
        backgroundRows = findViewById(R.id.widgetPinSetupBackgroundRows)
        previewController = WidgetPreviewController(
            context = this,
            container = findViewById(R.id.widgetPinSetupPreviewContainer),
            frame = findViewById(R.id.widgetPinSetupPreviewFrame),
        )
        addButton = findViewById(R.id.widgetPinSetupAddButton)
        familyGroup = findViewById(R.id.widgetPinSetupFamily)
        family = WidgetFamily.fromKey(savedInstanceState?.getString(STATE_FAMILY)) ?: WidgetFamily.DAYS
        chooseInitialFamily = savedInstanceState?.getBoolean(STATE_CHOOSE_DEFAULT, false) ?: true
        timeFormat = TimeWidgetFormat.fromKey(savedInstanceState?.getString(STATE_TIME_FORMAT))
            ?: TimeWidgetFormat.DAYS_HOURS
        familyGroup.check(when {
            family == WidgetFamily.DAYS -> R.id.widgetPinSetupDays
            timeFormat == TimeWidgetFormat.HOURS -> R.id.widgetPinSetupHours
            timeFormat == TimeWidgetFormat.FULL_COUNTER -> R.id.widgetPinSetupCounter
            else -> R.id.widgetPinSetupTime
        })
        familyGroup.setOnCheckedChangeListener { _, checked ->
            if (checked == View.NO_ID) return@setOnCheckedChangeListener
            family = if (checked == R.id.widgetPinSetupDays) WidgetFamily.DAYS else WidgetFamily.TIME
            timeFormat = when (checked) {
                R.id.widgetPinSetupHours -> TimeWidgetFormat.HOURS
                R.id.widgetPinSetupCounter -> TimeWidgetFormat.FULL_COUNTER
                else -> TimeWidgetFormat.DAYS_HOURS
            }
            updatePreview()
        }
        findViewById<View>(R.id.widgetFormatInfo).setOnClickListener {
            val message = if (family == WidgetFamily.TIME) timeFormat.help else R.string.widget_days_info
            AlertDialog.Builder(this)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
        findViewById<CheckBox>(R.id.widgetPinSetupExpanded).setOnCheckedChangeListener { _, _ ->
            updatePreview()
        }
        findViewById<Button>(R.id.widgetPinSetupEditEvent).setOnClickListener {
            startActivity(Intent(this, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_EVENT_ID, eventId))
        }
        findViewById<Button>(R.id.widgetPinSetupEditExisting).setOnClickListener { editExisting() }

        val stored = WidgetDefaultsPreferences(applicationContext).get()
        val restored = WidgetStyleSelectionResolver.restore(
            baseline = stored,
            appearanceName = savedInstanceState?.getString(STATE_APPEARANCE),
            backgroundName = savedInstanceState?.getString(STATE_BACKGROUND),
        )
        customizationEditor = WidgetCustomizationEditor(this, findViewById(R.id.widgetCustomization),
            restored.customization, savedInstanceState, { updatePreview() })
        selectedBackground = restored.background
        applyAppearance(restored.appearance)

        awaitingPinResult = savedInstanceState?.getBoolean(STATE_AWAITING_PIN, false) == true
        pinUiWasShown = savedInstanceState?.getBoolean(STATE_PIN_UI_SHOWN, false) == true
        baselineWidgetIds = savedInstanceState
            ?.getIntArray(STATE_BASELINE_IDS)
            ?.toSet()
            .orEmpty()
        pendingSnapshot = restorePendingSnapshot(savedInstanceState)

        appearanceGroup.setOnCheckedChangeListener { _, _ ->
            renderBackgroundChoices()
            updatePreview()
        }

        findViewById<Button>(R.id.widgetPinSetupCancelButton).setOnClickListener { finish() }
        addButton.setOnClickListener { requestPin() }

        setAddEnabled(false)
        renderBackgroundChoices()
        setStyleEnabled(!awaitingPinResult)
    }

    override fun onResume() {
        super.onResume()
        if (!::eventId.isInitialized) return
        val snapshot = CountdownTime.snapshot()
        temporalInvalidation.start(snapshot)
        updatePreview(snapshot)
        loadEvent(eventId)
        if (awaitingPinResult && pinUiWasShown) {
            scheduleReconcile()
        }
    }

    override fun onPause() {
        if (::temporalInvalidation.isInitialized) temporalInvalidation.stop()
        if (awaitingPinResult) {
            pinUiWasShown = true
        }
        loadGeneration += 1
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!awaitingPinResult) return
        if (!hasFocus) {
            pinUiWasShown = true
        } else if (pinUiWasShown) {
            scheduleReconcile()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (!::customizationEditor.isInitialized) {
            super.onSaveInstanceState(outState)
            return
        }
        customizationEditor.saveState(outState)
        val selection = currentSelection()
        outState.putBoolean(STATE_CHOOSE_DEFAULT, chooseInitialFamily)
        outState.putString(STATE_TIME_FORMAT, timeFormat.key)
        outState.putString(STATE_FAMILY, family.key)
        outState.putString(STATE_APPEARANCE, selection.appearance.name)
        outState.putString(STATE_BACKGROUND, selection.background.name)
        outState.putBoolean(STATE_AWAITING_PIN, awaitingPinResult)
        outState.putBoolean(STATE_PIN_UI_SHOWN, pinUiWasShown)
        outState.putIntArray(STATE_BASELINE_IDS, baselineWidgetIds.toIntArray())
        pendingSnapshot?.let { snapshot ->
            outState.putString(STATE_REQUEST_SNAPSHOT, snapshot.callbackData())
        }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        if (::customizationEditor.isInitialized) customizationEditor.dismissPicker()
        if (::temporalInvalidation.isInitialized) temporalInvalidation.stop()
        loadGeneration += 1
        reconcileGeneration += 1
        super.onDestroy()
    }

    private fun loadEvent(eventId: String) {
        eventLoading = true
        val generation = ++loadGeneration
        val repository = repository
        setAddEnabled(false)
        CountdownIo.submit(
            task = { repository.loadResult() },
            onComplete = { result ->
                if (generation != loadGeneration || isFinishing || isDestroyed) return@submit
                availableEvents = (result.getOrNull() as? CountdownLoadResult.Success)?.events.orEmpty()
                val loaded = EventTransport.resolve(availableEvents, eventId)
                if (loaded == null) {
                    Toast.makeText(
                        this,
                        R.string.widget_pin_event_unavailable,
                        Toast.LENGTH_SHORT,
                    ).show()
                    finish()
                    return@submit
                }

                eventLoading = false
                event = loaded
                orderFormats(WidgetFamily.TIME.accepts(loaded))
                findViewById<ImageView>(R.id.widgetPinSetupEventIcon).apply {
                    setImageResource(EventIconPresentation.drawableRes(loaded.icon))
                    contentDescription = getString(EventIconPresentation.labelRes(loaded.icon))
                }
                findViewById<TextView>(R.id.widgetPinSetupEventTitle).text = EventTransport.preview(loaded.title)
                setAddEnabled(!awaitingPinResult)
                updatePreview(CountdownTime.snapshot())
            },
        )
    }

    private fun orderFormats(timed: Boolean) {
        if (orderedForTime == timed) return
        orderedForTime = timed
        val timeOptions = listOf(R.id.widgetPinSetupTime, R.id.widgetPinSetupHours, R.id.widgetPinSetupCounter)
        val order = if (timed) timeOptions + R.id.widgetPinSetupDays else listOf(R.id.widgetPinSetupDays) + timeOptions
        val selected = if (chooseInitialFamily) order.first() else familyGroup.checkedRadioButtonId
        chooseInitialFamily = false
        val buttons = order.map { familyGroup.findViewById<android.widget.RadioButton>(it) }
        familyGroup.clearCheck()
        familyGroup.removeAllViews()
        buttons.forEach {
            it.isChecked = false
            familyGroup.addView(it)
        }
        familyGroup.check(selected)
    }

    private fun requestPin() {
        if (awaitingPinResult || !addButton.isEnabled) return
        val currentEvent = event?.takeIf(family::accepts) ?: return
        val style = currentSelection()
        val snapshot = WidgetPinRequestSnapshot.create(currentEvent.id, style, family = family,
            timeFormat = if (family == WidgetFamily.TIME) timeFormat else TimeWidgetFormat.LEGACY)
        baselineWidgetIds = providerWidgetIds(snapshot.family)
        pendingSnapshot = snapshot
        awaitingPinResult = true
        pinUiWasShown = false
        reconcileAttempt = 0
        reconcileGeneration += 1
        setAddEnabled(false)
        setStyleEnabled(false)

        if (!WidgetPinning.request(this, currentEvent, snapshot)) {
            clearPendingPin()
            Toast.makeText(
                this,
                R.string.widget_pin_unavailable_guidance,
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun scheduleReconcile() {
        if (reconcileScheduled || !awaitingPinResult) return
        reconcileScheduled = true
        val generation = reconcileGeneration
        val delay = RECONCILE_DELAYS_MS.getOrElse(reconcileAttempt) { RECONCILE_DELAYS_MS.last() }
        window.decorView.postDelayed({
            reconcileScheduled = false
            if (
                generation == reconcileGeneration &&
                awaitingPinResult &&
                !isFinishing &&
                !isDestroyed
            ) {
                reconcilePinResult()
            }
        }, delay)
    }

    private fun reconcilePinResult() {
        val snapshot = pendingSnapshot ?: run {
            clearPendingPin()
            return
        }
        when (val outcome = WidgetPinFallbackResolver.resolve(
            baselineIds = baselineWidgetIds,
            currentIds = providerWidgetIds(snapshot.family),
        )) {
            WidgetPinFallbackOutcome.None -> {
                if (reconcileAttempt < RECONCILE_DELAYS_MS.lastIndex) {
                    reconcileAttempt += 1
                    scheduleReconcile()
                } else {
                    clearPendingPin()
                    Toast.makeText(
                        this,
                        R.string.widget_pin_not_added,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
            is WidgetPinFallbackOutcome.Multiple -> {
                clearPendingPin()
                Toast.makeText(
                    this,
                    R.string.widget_pin_multiple_detected,
                    Toast.LENGTH_LONG,
                ).show()
            }
            is WidgetPinFallbackOutcome.Single -> finalizePin(outcome.appWidgetId, snapshot)
        }
    }

    private fun finalizePin(
        appWidgetId: Int,
        snapshot: WidgetPinRequestSnapshot,
    ) {
        val generation = reconcileGeneration
        CountdownIo.submit(
            task = {
                WidgetPinFinalizer.finalize(
                    context = applicationContext,
                    appWidgetId = appWidgetId,
                    snapshot = snapshot,
                )
            },
            onComplete = { result ->
                if (generation != reconcileGeneration || isFinishing || isDestroyed) return@submit
                val finalized = result.getOrNull()
                if (
                    finalized == WidgetPinFinalizeResult.APPLIED ||
                    finalized == WidgetPinFinalizeResult.ALREADY_MATCHING
                ) {
                    clearPendingPin()
                    finish()
                } else {
                    clearPendingPin()
                    val message = when (finalized) {
                        WidgetPinFinalizeResult.EVENT_MISSING -> R.string.widget_pin_event_unavailable
                        WidgetPinFinalizeResult.CONFLICT -> R.string.widget_pin_conflict
                        else -> R.string.widget_pin_not_added
                    }
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            },
        )
    }

    private fun clearPendingPin() {
        awaitingPinResult = false
        pinUiWasShown = false
        pendingSnapshot = null
        baselineWidgetIds = emptySet()
        reconcileAttempt = 0
        reconcileGeneration += 1
        reconcileScheduled = false
        setAddEnabled(!eventLoading && event?.let(family::accepts) == true)
        setStyleEnabled(true)
    }

    private fun editExisting() {
        val manager = AppWidgetManager.getInstance(this)
        val preferences = WidgetPreferences(applicationContext)
        val choices = WidgetFamily.entries.flatMap { widgetFamily ->
            providerWidgetIds(widgetFamily).sorted().map { id -> widgetFamily to id }
        }.filter { (widgetFamily, id) ->
            WidgetInstanceValidator.isOwnedBy(manager, id, widgetFamily.provider(this))
        }
        if (choices.isEmpty()) {
            updatePreview()
            return
        }
        fun open(choice: Pair<WidgetFamily, Int>) {
            val (widgetFamily, id) = choice
            if (!WidgetInstanceValidator.isOwnedBy(manager, id, widgetFamily.provider(this))) {
                updatePreview()
                return
            }
            startActivity(Intent(this, widgetFamily.configClass)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        }
        if (choices.size == 1) {
            open(choices.single())
            return
        }
        val labels = choices.map { (widgetFamily, id) ->
            val config = preferences.get(id)
            val title = EventTransport.resolve(availableEvents, config?.eventId)?.title
            val familyLabel = getString(
                if (widgetFamily == WidgetFamily.TIME) (config?.timeFormat ?: TimeWidgetFormat.LEGACY).label
                else R.string.widget_home_days,
            )
            listOfNotNull(familyLabel, title?.let(EventTransport::preview),
                config?.background?.let { getString(backgroundLabel(it)) }, "#$id").joinToString(" · ")
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle(R.string.widget_home_edit_existing)
            .setItems(labels) { _, index -> open(choices[index]) }.show()
    }

    private fun providerWidgetIds(family: WidgetFamily): Set<Int> {
        val manager = AppWidgetManager.getInstance(applicationContext)
        val provider = family.provider(applicationContext)
        return runCatching { manager.getAppWidgetIds(provider).toSet() }.getOrDefault(emptySet())
    }

    private fun restorePendingSnapshot(state: Bundle?): WidgetPinRequestSnapshot? {
        if (state == null || !awaitingPinResult) return null
        state.getString(STATE_REQUEST_SNAPSHOT)?.let {
            return WidgetPinRequestSnapshot.fromCallbackData(it)
        }
        val token = state.getString(STATE_REQUEST_TOKEN)?.takeIf(String::isNotBlank) ?: return null
        val eventId = state.getString(STATE_REQUEST_EVENT_ID)?.takeIf(String::isNotBlank) ?: return null
        val appearance = WidgetAppearance.entries.firstOrNull {
            it.name == state.getString(STATE_REQUEST_APPEARANCE)
        } ?: return null
        val background = WidgetBackground.entries.firstOrNull {
            it.name == state.getString(STATE_REQUEST_BACKGROUND)
        } ?: return null
        return WidgetPinRequestSnapshot.create(
            eventId = eventId,
            style = WidgetStyleSelection(appearance, background),
            requestToken = token,
            timeFormat = TimeWidgetFormat.fromKey(state.getString(STATE_REQUEST_FORMAT)) ?: TimeWidgetFormat.LEGACY,
            family = WidgetFamily.fromKey(state.getString(STATE_REQUEST_FAMILY)) ?: return null,
        )
    }

    private fun currentSelection(): WidgetStyleSelection = WidgetStyleSelection(
        appearance = when (appearanceGroup.checkedRadioButtonId) {
            R.id.widgetPinSetupAppearanceLight -> WidgetAppearance.LIGHT
            R.id.widgetPinSetupAppearanceDark -> WidgetAppearance.DARK
            else -> WidgetAppearance.SYSTEM
        },
        background = selectedBackground,
        customization = customizationEditor.value,
    )

    private fun applyAppearance(appearance: WidgetAppearance) {
        appearanceGroup.check(
            when (appearance) {
                WidgetAppearance.SYSTEM -> R.id.widgetPinSetupAppearanceSystem
                WidgetAppearance.LIGHT -> R.id.widgetPinSetupAppearanceLight
                WidgetAppearance.DARK -> R.id.widgetPinSetupAppearanceDark
            },
        )
    }

    private fun renderBackgroundChoices() {
        backgroundRows.removeAllViews()
        val appearance = currentSelection().appearance
        val columns = if (resources.configuration.fontScale >= 1.3f ||
            resources.configuration.screenWidthDp < 360) 2 else 3
        WidgetBackground.entries.chunked(columns).forEach { backgrounds ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            backgrounds.forEach { background ->
                row.addView(
                    backgroundChoice(background, appearance),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(dp(4), dp(4), dp(4), dp(4))
                    },
                )
            }
            repeat(columns - backgrounds.size) {
                row.addView(
                    FrameLayout(this),
                    LinearLayout.LayoutParams(0, 1, 1f),
                )
            }
            backgroundRows.addView(row)
        }
    }

    private fun backgroundChoice(
        background: WidgetBackground,
        appearance: WidgetAppearance,
    ): LinearLayout {
        val selected = background == selectedBackground && customizationEditor.value.solidRgb == null
        val label = getString(backgroundLabel(background))
        val theme = WidgetThemeResolver.resolve(this, appearance, background)
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            tag = background
            isSelected = selected
            ChoiceAccessibility.apply(this)
            descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            isClickable = true
            isFocusable = true
            setPadding(dp(6), dp(6), dp(6), dp(7))
            setBackgroundResource(
                if (selected) R.drawable.language_chip_active else R.drawable.language_chip_inactive,
            )
            contentDescription = label
            setOnClickListener {
                selectedBackground = background
                if (!customizationEditor.selectPreset()) updatePreview()
            }

            addView(
                ImageView(this@WidgetPinSetupActivity).apply {
                    // Keep every 72x44 artwork swatch at its original ratio.
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setImageBitmap(
                        WidgetBackgroundRenderer.render(
                            context = applicationContext,
                            background = background,
                            dark = theme.dark,
                            widthDp = 72,
                            heightDp = 44,
                        ),
                    )
                    contentDescription = null
                    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                LinearLayout.LayoutParams(dp(72), dp(44)).apply {
                    gravity = Gravity.CENTER
                },
            )
            addView(
                TextView(this@WidgetPinSetupActivity).apply {
                    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    text = label
                    gravity = Gravity.CENTER
                    setTextColor(getColor(R.color.foreground))
                    textSize = 12f
                    maxLines = 3
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(5) },
            )
        }
    }

    private fun backgroundLabel(background: WidgetBackground): Int = when (background) {
        WidgetBackground.CLASSIC -> R.string.widget_background_classic
        WidgetBackground.MIST -> R.string.widget_background_mist
        WidgetBackground.HORIZON -> R.string.widget_background_horizon
        WidgetBackground.FOREST -> R.string.widget_background_forest
        WidgetBackground.SUNSET -> R.string.widget_background_sunset
        WidgetBackground.PULSE -> R.string.widget_background_pulse
        WidgetBackground.BREEZE -> R.string.widget_background_breeze
        WidgetBackground.EMBER -> R.string.widget_background_ember
        WidgetBackground.MONOGRAM -> R.string.widget_background_six
    }

    private fun updatePreview(snapshot: CountdownTimeSnapshot = CountdownTime.snapshot()) {
        if (!::customizationEditor.isInitialized) return
        val selection = currentSelection()
        customizationEditor.updateAppearance(selection.appearance, selection.background)
        updateBackgroundSelection(selection.customization.solidRgb == null)
        findViewById<TextView>(R.id.widgetPinSetupStyleSummary).text = getString(
            R.string.widget_style_summary,
            customizationEditor.backgroundLabel(selection.background),
            getString(appearanceLabel(selection.appearance)),
        )
        val currentEvent = event ?: return
        val eligible = family.accepts(currentEvent)
        setAddEnabled(eligible && !awaitingPinResult && !eventLoading)
        val needsTime = family == WidgetFamily.TIME && !eligible
        findViewById<Button>(R.id.widgetPinSetupEditEvent).visibility = if (needsTime) View.VISIBLE else View.GONE
        findViewById<Button>(R.id.widgetPinSetupEditExisting).visibility =
            if (WidgetFamily.entries.any { providerWidgetIds(it).isNotEmpty() }) View.VISIBLE else View.GONE
        val expanded = findViewById<CheckBox>(R.id.widgetPinSetupExpanded)
        expanded.visibility = if (eligible) View.VISIBLE else View.GONE
        val daysFrame = findViewById<FrameLayout>(R.id.widgetPinSetupPreviewFrame)
        val timeFrame = findViewById<FrameLayout>(R.id.widgetPinSetupTimeFrame)
        val previewContainer = findViewById<FrameLayout>(R.id.widgetPinSetupPreviewContainer)
        previewContainer.visibility = if (eligible) View.VISIBLE else View.GONE
        daysFrame.visibility = if (family == WidgetFamily.DAYS) View.VISIBLE else View.GONE
        timeFrame.visibility = if (family == WidgetFamily.TIME) View.VISIBLE else View.GONE
        timeFrame.removeAllViews()
        if (family == WidgetFamily.TIME && eligible) {
            val size = if (expanded.isChecked) WidgetPreviewDimensions(280, 210) else WidgetPreviewDimensions(150, 50)
            val views = TimeWidgetRenderer.render(this, this, AppWidgetManager.INVALID_APPWIDGET_ID,
                WidgetConfiguration(currentEvent.id, selection.appearance, selection.background,
                    timeFormat = timeFormat, customization = selection.customization),
                currentEvent, null, snapshot, size.widthDp, size.heightDp, mutableMapOf(), interactive = false)
            timeFrame.addView(views.apply(this, timeFrame))
            WidgetPreviewGeometry.fit(previewContainer, timeFrame, size)
        }
        val locale = resources.configuration.locales[0]
        val displayDate = CountdownOccurrenceResolver.displayDate(currentEvent, snapshot.today)
        findViewById<TextView>(R.id.widgetPinSetupEventDate).text = displayDate.format(
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale),
        )
        if (family != WidgetFamily.DAYS) return
        previewController.renderStyle(
            selection = selection,
            dimensions = if (expanded.isChecked) WidgetPreviewDimensions(240, 180) else WidgetPreviewSizing.defaultDays,
        )
        previewController.renderEvent(
            WidgetEventContentFactory.from(currentEvent.copy(title = EventTransport.preview(currentEvent.title)), snapshot.today),
        )
    }

    private fun updateBackgroundSelection(showPreset: Boolean) {
        for (i in 0 until backgroundRows.childCount) {
            val row = backgroundRows.getChildAt(i) as android.view.ViewGroup
            for (j in 0 until row.childCount) {
                val choice = row.getChildAt(j)
                if (choice.tag !is WidgetBackground) continue
                val selected = showPreset && choice.tag == selectedBackground
                if (selected == choice.isSelected) continue
                choice.isSelected = selected
                choice.setBackgroundResource(if (selected) R.drawable.language_chip_active else R.drawable.language_chip_inactive)
            }
        }
    }

    private fun appearanceLabel(appearance: WidgetAppearance): Int = when (appearance) {
        WidgetAppearance.SYSTEM -> R.string.widget_appearance_system
        WidgetAppearance.LIGHT -> R.string.widget_appearance_light
        WidgetAppearance.DARK -> R.string.widget_appearance_dark
    }

    private fun setStyleEnabled(enabled: Boolean) {
        fun enable(view: android.view.View) {
            view.isEnabled = enabled
            if (view is android.view.ViewGroup) {
                for (index in 0 until view.childCount) enable(view.getChildAt(index))
            }
        }
        enable(familyGroup)
        enable(findViewById(R.id.widgetPinSetupEditExisting))
        enable(appearanceGroup)
        enable(backgroundRows)
        customizationEditor.setEnabled(enabled)
    }

    private fun setAddEnabled(enabled: Boolean) {
        addButton.isEnabled = enabled
        addButton.alpha = if (enabled) 1f else 0.45f
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_EVENT_ID = "event_id"

        private const val STATE_CHOOSE_DEFAULT = "pin_setup_choose_default"
        private const val STATE_TIME_FORMAT = "pin_setup_time_format"
        private const val STATE_REQUEST_FORMAT = "pin_setup_request_format"
        private const val STATE_FAMILY = "pin_setup_family"
        private const val STATE_REQUEST_FAMILY = "pin_setup_request_family"
        private const val STATE_APPEARANCE = "pin_setup_appearance"
        private const val STATE_BACKGROUND = "pin_setup_background"
        private const val STATE_AWAITING_PIN = "pin_setup_awaiting_pin"
        private const val STATE_PIN_UI_SHOWN = "pin_setup_pin_ui_shown"
        private const val STATE_BASELINE_IDS = "pin_setup_baseline_ids"
        private const val STATE_REQUEST_SNAPSHOT = "pin_setup_request_snapshot"
        private const val STATE_REQUEST_TOKEN = "pin_setup_request_token"
        private const val STATE_REQUEST_EVENT_ID = "pin_setup_request_event_id"
        private const val STATE_REQUEST_APPEARANCE = "pin_setup_request_appearance"
        private const val STATE_REQUEST_BACKGROUND = "pin_setup_request_background"

        private val RECONCILE_DELAYS_MS = longArrayOf(250L, 700L, 1_400L)
    }
}
