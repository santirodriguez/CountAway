package com.santiagorodriguez.countaway.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Switch
import android.widget.EditText
import android.widget.GridLayout
import android.widget.Spinner
import android.widget.TimePicker
import android.widget.TextView
import android.widget.Toast
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownDateDomain
import com.santiagorodriguez.countaway.countdown.CountdownOccurrenceResolver
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.countdown.CountdownTimeSnapshot
import com.santiagorodriguez.countaway.data.CountdownDataProblem
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownMutationResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.data.CountdownValidation
import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountUpProgress
import com.santiagorodriguez.countaway.model.CountUpPreset
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventIcon
import com.santiagorodriguez.countaway.model.EventType
import com.santiagorodriguez.countaway.model.ReminderOption
import com.santiagorodriguez.countaway.model.RepeatRule
import com.santiagorodriguez.countaway.model.RepeatUnit
import com.santiagorodriguez.countaway.notification.ArrivalNotificationPolicy
import com.santiagorodriguez.countaway.notification.ArrivalNotificationScheduler
import com.santiagorodriguez.countaway.share.EventShareLauncher
import com.santiagorodriguez.countaway.data.CountdownMutations
import com.santiagorodriguez.countaway.data.EventRevision
import com.santiagorodriguez.countaway.data.EventTransport
import com.santiagorodriguez.countaway.data.RetainedOperation
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

class EditorActivity : BaseActivity() {
    private val eventTypes = EventType.entries.toList()
    private val customIcons = EventIcon.customChoices
    private var reminderOptions: List<ReminderOption> = emptyList()
    private lateinit var repository: CountdownRepository
    private lateinit var editorRoot: View
    private lateinit var titleInput: EditText
    private lateinit var oversizedTitleNotice: TextView
    private lateinit var replaceOversizedTitleButton: Button
    private var preservedLargeTitle: String? = null
    private lateinit var document: com.santiagorodriguez.countaway.model.CountdownDocument
    private lateinit var typeGrid: GridLayout
    private lateinit var choiceLayout: EditorChoiceLayout
    private lateinit var customIconSection: View
    private lateinit var iconButton: Button
    private lateinit var dateButton: Button
    private lateinit var timeButton: Button
    private lateinit var removeTimeButton: Button
    private lateinit var modeButton: Button
    private var tagDialogs: TagDialogs? = null
    private lateinit var dialogFocus: EditorDialogFocus
    private lateinit var saveButton: Button
    private lateinit var shareButton: Button
    private lateinit var deleteButton: Button
    private lateinit var repeatSpinner: Spinner
    private lateinit var reminderSpinner: Spinner
    private lateinit var scheduleSummary: TextView
    private lateinit var temporalInvalidationController: TemporalInvalidationController
    private lateinit var progressSection: View
    private lateinit var goalInput: EditText
    private lateinit var recordResets: Switch
    private var existingEvent: CountdownEvent? = null
    private var selectedDate: LocalDate = CountdownTime.snapshot().today.plusDays(1)
    private var selectedTime: LocalTime? = null
    private var selectedTimeZone: ZoneId? = null
    private var selectedType: EventType = EventType.TRIP
    private var selectedIcon: EventIcon = EventIcon.defaultFor(EventType.TRIP)
    private var selectedRepeatRule: RepeatRule = RepeatRule.NONE
    private var selectedReminder: ReminderOption = ReminderOption.OFF
    private var selectedCountMode: CountMode = CountMode.COUNT_DOWN
    private var selectedPreset: CountUpPreset? = null
    private var autoSuggestedTitle: String? = null
    private var changingSuggestedTitle = false
    private var dateChosen = false
    private var typeChosen = false
    private var pendingCountUpConfirmation = false
    private var modeDialog: AlertDialog? = null
    private var iconDialog: AlertDialog? = null
    private var dateDialog: DatePickerDialog? = null
    private var timeDialog: TimePickerDialog? = null
    private var intervalPicker: RepeatIntervalDialog? = null
    private var suppressReminderSelection = false
    private var editorInitialized = false
    private var editorBusy = true
    private lateinit var session: EditorSession
    private var backCallback: OnBackInvokedCallback? = null
    private var loadGeneration = 0
    private var pendingEditorState: Bundle? = null
    private var largeTitleToken: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)
        editorRoot = findViewById(R.id.editorRoot)
        InsetUtils.applySystemBarPadding(editorRoot)

        repository = CountdownRepository(applicationContext)
        session = lastNonConfigurationInstance as? EditorSession ?: EditorSession(savedInstanceState)
        session.operation.onChanged = { consumeOperation() }
        titleInput = findViewById(R.id.titleInput)
        oversizedTitleNotice = findViewById(R.id.oversizedTitleNotice)
        replaceOversizedTitleButton = findViewById(R.id.replaceOversizedTitleButton)
        replaceOversizedTitleButton.setOnClickListener {
            if (editorBusy || preservedLargeTitle == null) return@setOnClickListener
            preservedLargeTitle = null
            titleInput.setText("")
            renderOversizedTitleState()
            titleInput.requestFocus()
        }
        titleInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                // Once edited, even text equal to the former suggestion belongs to the user.
                if (editorInitialized && !changingSuggestedTitle) autoSuggestedTitle = null
            }
        })
        typeGrid = findViewById(R.id.typeGrid)
        choiceLayout = EditorChoiceLayout(typeGrid)
        typeGrid.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (editorInitialized && right > left && right - left != oldRight - oldLeft) renderTypeGrid()
        }
        customIconSection = findViewById(R.id.customIconSection)
        iconButton = findViewById(R.id.iconButton)
        dateButton = findViewById(R.id.dateButton)
        timeButton = findViewById(R.id.timeButton)
        removeTimeButton = findViewById(R.id.removeTimeButton)
        modeButton = findViewById(R.id.modeButton)
        dialogFocus = EditorDialogFocus(this)
        saveButton = findViewById(R.id.saveButton)
        shareButton = findViewById(R.id.shareButton)
        deleteButton = findViewById(R.id.deleteButton)
        repeatSpinner = findViewById(R.id.repeatSpinner)
        repeatSpinner.isSaveEnabled = false
        reminderSpinner = findViewById(R.id.reminderSpinner)
        scheduleSummary = findViewById(R.id.editorScheduleSummary)
        progressSection = findViewById(R.id.editorProgressSection)
        goalInput = findViewById(R.id.progressGoalInput)
        bindGoalControls(goalInput)
        recordResets = findViewById(R.id.editorRecordResets)
        registerBackCallback()
        temporalInvalidationController = TemporalInvalidationController(this) { snapshot ->
            if (editorInitialized) {
                renderTime()
                refreshReminderSpinner(reminderToday(snapshot.now), snapshot)
            }
        }
        temporalInvalidationController.setNextPresentationBoundary { snapshot ->
            if (!editorInitialized || selectedCountMode != CountMode.COUNT_DOWN) null
            else EditorSchedulePolicy.nextRefreshBoundary(
                selectedDate, selectedRepeatRule, selectedTime, selectedTimeZone, snapshot.now,
            )
        }

        pendingEditorState = savedInstanceState
        largeTitleToken = savedInstanceState?.getString(STATE_TITLE_FILE)
        setEditorBusy(true)
        loadEditorData(savedInstanceState)
    }

    private fun loadEditorData(savedInstanceState: Bundle?) {
        val generation = ++loadGeneration
        val repository = repository
        CountdownIo.submit(
            task = { repository.loadResult() },
            onComplete = { result ->
                if (generation != loadGeneration || isFinishing || isDestroyed) return@submit
                when (val loaded = result.getOrElse {
                    CountdownLoadResult.Failure(CountdownDataProblem.CORRUPT)
                }) {
                    is CountdownLoadResult.Success -> {
                        document = loaded.document
                        initializeEditor(loaded.events, savedInstanceState)
                    }
                    is CountdownLoadResult.Failure -> {
                        val message = if (loaded.problem == CountdownDataProblem.UNSUPPORTED_SCHEMA) {
                            R.string.data_newer_version_edit_blocked
                        } else {
                            R.string.data_error_edit_blocked
                        }
                        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                        finish()
                    }
                }
            },
        )
    }

    private fun initializeEditor(loadedEvents: List<CountdownEvent>, savedInstanceState: Bundle?) {
        val requestedEventId = intent.getStringExtra(EXTRA_EVENT_ID)
        val duplicateEventId = intent.getStringExtra(EXTRA_DUPLICATE_EVENT_ID)
        if (requestedEventId != null && duplicateEventId != null) {
            finish()
            return
        }
        if (requestedEventId == null && loadedEvents.any { it.id == session.id }) {
            finish()
            return
        }
        existingEvent = EventTransport.resolve(loadedEvents, requestedEventId)
        if (requestedEventId != null && existingEvent == null) {
            finish()
            return
        }
        // Validate the selected saved snapshot once. A restored copy owns its own draft.
        val copy = if (duplicateEventId != null && !session.initialized) {
            val source = EventTransport.resolve(loadedEvents, duplicateEventId)
            if (source == null || EventRevision.of(source) != intent.getStringExtra(EXTRA_SOURCE_REVISION)) {
                Toast.makeText(this, R.string.copy_source_changed, Toast.LENGTH_LONG).show()
                finish()
                return
            }
            EventCopyDraft.create(source, session.id, session.createdAt)
        } else null
        val initialProgress = (existingEvent ?: copy)?.progress
        goalInput.setText(initialProgress?.goalDays?.toString().orEmpty())
        recordResets.isChecked = initialProgress?.recording == true
        findViewById<TextView>(R.id.editorHeading).setText(
            when {
                existingEvent != null -> R.string.event_edit_title
                duplicateEventId != null -> R.string.event_copy_title
                else -> R.string.event_new_title
            },
        )
        dateChosen = existingEvent != null || duplicateEventId != null
        typeChosen = existingEvent != null || duplicateEventId != null
        if (!dateChosen && !session.initialized) {
            intent.getStringExtra(EXTRA_INITIAL_DATE)?.let { raw ->
                runCatching { LocalDate.parse(raw) }.getOrNull()?.takeIf(CountdownDateDomain::contains)?.let {
                    selectedDate = it
                    dateChosen = true
                }
            }
        }
        selectedPreset = null
        autoSuggestedTitle = null
        (existingEvent ?: copy)?.let { event ->
            setEditorTitle(event.title)
            selectedDate = event.date
            selectedTime = event.eventTime
            selectedTimeZone = event.eventZone
            selectedType = event.type
            selectedIcon = event.icon
            selectedRepeatRule = event.repeatRule
            selectedReminder = event.reminder
            selectedCountMode = event.countMode
        }
        if (selectedCountMode == CountMode.COUNT_UP) selectedPreset = CountUpPreset.forStoredType(selectedType)
        if (!session.initialized) {
            session.note = (existingEvent ?: copy)?.note
            session.tagIds = (existingEvent ?: copy)?.tagIds ?: run {
                val initial = intent.getStringExtra(EXTRA_INITIAL_TAG)
                if (initial != null && document.tags.any { it.id == initial }) setOf(initial) else emptySet()
            }
            session.originalRevision = existingEvent?.let(EventRevision::of)
            // An unsaved copy is already meaningful content, even before the first edit.
            session.baselineRevision = if (duplicateEventId == null) currentDraft().revision() else null
            session.initialized = true
        }
        savedInstanceState?.let(::restoreEditorState)
        titleInput.filters = titleInput.filters + InputFilter.LengthFilter(CountdownValidation.MAX_TITLE_LENGTH)

        renderTypeGrid()
        renderIconControl()
        renderTitleHint()
        renderMode()
        renderDate()
        renderTime()
        configureRepeatSpinner()
        configureReminderSpinner()
        setupOrganization(savedInstanceState)
        modeButton.setOnClickListener { showModePicker() }
        iconButton.setOnClickListener { showIconPicker() }
        dateButton.setOnClickListener { showDatePicker() }
        timeButton.setOnClickListener { showTimePicker() }
        removeTimeButton.setOnClickListener {
            selectedTime = null
            selectedTimeZone = null
            renderTime()
            refreshReminderSpinner(CountdownTime.snapshot().today)
        }
        saveButton.setOnClickListener { save() }
        shareButton.setOnClickListener { share() }
        deleteButton.visibility = if (existingEvent == null) View.GONE else View.VISIBLE
        deleteButton.setOnClickListener { confirmDelete() }
        pendingEditorState = null
        editorInitialized = true
        temporalInvalidationController.reschedule()
        consumeOperation()
        savedInstanceState?.getBundle("intervalDraft")?.let { showIntervalPicker(it) }
        if (pendingCountUpConfirmation && !editorBusy) {
            dialogFocus.capture(modeButton)
            showCountUpConfirmation()
        }
    }

    override fun onRetainNonConfigurationInstance(): Any = session

    override fun onResume() {
        super.onResume()
        val snapshot = CountdownTime.snapshot()
        temporalInvalidationController.start(snapshot)
        if (editorInitialized) {
            renderTime()
            refreshReminderSpinner(reminderToday(snapshot.now), snapshot)
        }
    }

    override fun onPause() {
        temporalInvalidationController.stop()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (!editorInitialized) pendingEditorState?.let { pending ->
            // Also migrate a large state restored from an earlier app version.
            val carried = Bundle(pending)
            val inherited = carried.getString(STATE_TITLE)
            if (inherited != null && inherited.length > EditorDraftStore.INLINE_CHAR_LIMIT) {
                val token = EditorDraftStore.save(this, largeTitleToken, inherited)
                largeTitleToken = token
                carried.remove(STATE_TITLE)
                carried.putString(STATE_TITLE_FILE, token)
            }
            outState.putAll(carried)
        }
        if (editorInitialized) {
            val draftTitle = fullEditorTitle()
            if (draftTitle.length > EditorDraftStore.INLINE_CHAR_LIMIT) {
                val token = EditorDraftStore.save(this, largeTitleToken, draftTitle)
                largeTitleToken = token
                outState.putString(STATE_TITLE_FILE, token)
            } else {
                outState.putString(STATE_TITLE, draftTitle)
                EditorDraftStore.delete(this, largeTitleToken)
                largeTitleToken = null
            }
            outState.putInt(STATE_TITLE_SELECTION_START, titleInput.selectionStart)
            outState.putInt(STATE_TITLE_SELECTION_END, titleInput.selectionEnd)
            outState.putString(STATE_DATE, selectedDate.toString())
            outState.putString(STATE_TIME, selectedTime?.toString())
            outState.putString(STATE_TIME_ZONE, selectedTimeZone?.id)
            outState.putString(STATE_TYPE, selectedType.name)
            outState.putString(STATE_ICON, selectedIcon.name)
            outState.putString(STATE_REPEAT_RULE, selectedRepeatRule.storageKey)
            intervalPicker?.let { outState.putBundle("intervalDraft", it.save()) }
            outState.putString(STATE_REMINDER, selectedReminder.name)
            outState.putString(STATE_COUNT_MODE, selectedCountMode.name)
            outState.putString(STATE_PRESET, selectedPreset?.name)
            outState.putString(STATE_AUTO_SUGGESTED_TITLE, autoSuggestedTitle)
            outState.putBoolean(STATE_DATE_CHOSEN, dateChosen)
            outState.putBoolean(STATE_TYPE_CHOSEN, typeChosen)
            outState.putBoolean(STATE_MODE_CONFIRMATION, pendingCountUpConfirmation)
            outState.putBoolean("types_open", typeGrid.visibility == View.VISIBLE)
            outState.putBoolean("notes_open", findViewById<View>(R.id.eventNote).visibility == View.VISIBLE)
            outState.putString(STATE_PROGRESS_GOAL, goalInput.text.toString())
            outState.putBoolean(STATE_PROGRESS_RECORDING, recordResets.isChecked)
        }
        session.writeState(outState)
        super.onSaveInstanceState(outState)
    }

    @SuppressLint("GestureBackNavigation")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) super.onBackPressed() else handleBackRequest()
    }

    override fun onDestroy() {
        listOfNotNull(modeDialog, iconDialog, dateDialog, timeDialog, intervalPicker?.dialog).forEach {
            it.setOnDismissListener(null)
            it.dismiss()
        }
        intervalPicker = null
        modeDialog = null
        iconDialog = null
        dateDialog = null
        timeDialog = null
        tagDialogs?.dismiss()
        dialogFocus.clear()
        session.operation.onChanged = null
        if (isFinishing) EditorDraftStore.delete(this, largeTitleToken)
        temporalInvalidationController.stop()
        unregisterBackCallback()
        loadGeneration += 1
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_NOTIFICATIONS || selectedCountMode == CountMode.COUNT_UP) return
        val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            selectedReminder = ReminderOption.OFF
            refreshReminderSpinner(CountdownTime.snapshot().today)
            Toast.makeText(this, R.string.notification_permission_denied, Toast.LENGTH_SHORT).show()
        } else {
            warnIfNotificationsBlocked(CountdownTime.snapshot().today)
        }
    }

    private fun renderMode() {
        modeButton.setText(EventCountText.modeLabel(selectedCountMode))
        modeButton.contentDescription = getString(R.string.count_mode_label) + ": " + modeButton.text
        EditorControlIcons.apply(modeButton, if (selectedCountMode == CountMode.COUNT_UP)
            R.drawable.editor_count_up else R.drawable.editor_count_down)
        findViewById<TextView>(R.id.dateLabel).setText(
            if (selectedCountMode == CountMode.COUNT_UP) R.string.count_up_start_date else R.string.field_date,
        )
        val visibility = if (selectedCountMode == CountMode.COUNT_UP) View.GONE else View.VISIBLE
        findViewById<View>(R.id.repeatSection).visibility = visibility
        findViewById<View>(R.id.reminderSection).visibility = visibility
        renderProgressOptions()
    }

    private fun supportsProgress(): Boolean =
        selectedCountMode == CountMode.COUNT_UP

    private fun renderProgressOptions() {
        bindTimedInfo(selectedTime != null)
        progressSection.visibility = if (supportsProgress()) View.VISIBLE else View.GONE
    }

    private fun showModePicker() {
        if (editorBusy || modeDialog?.isShowing == true) return
        dialogFocus.capture(modeButton)
        val modes = CountMode.entries
        var choice: CountMode? = null
        val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_single_choice,
            modes.map { getString(EventCountText.modeLabel(it)) }) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                (super.getView(position, convertView, parent) as TextView).also {
                    EditorControlIcons.apply(it, if (modes[position] == CountMode.COUNT_UP)
                        R.drawable.editor_count_up else R.drawable.editor_count_down, false)
                }
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.count_mode_label)
            .setSingleChoiceItems(adapter, modes.indexOf(selectedCountMode)) { picker, which ->
                choice = modes[which]
                picker.dismiss()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        modeDialog = dialog
        dialog.setOnDismissListener {
            if (modeDialog === dialog) modeDialog = null
            if (isFinishing || isDestroyed) return@setOnDismissListener
            choice?.let(::selectCountMode)
            if (!pendingCountUpConfirmation) dialogFocus.restore(modeButton)
        }
        dialog.show()
    }

    private fun selectCountMode(next: CountMode) {
        if (editorBusy || modeDialog?.isShowing == true || next == selectedCountMode) return
        if (next == CountMode.COUNT_UP &&
            (selectedRepeatRule != RepeatRule.NONE || selectedReminder != ReminderOption.OFF)) {
            pendingCountUpConfirmation = true
            showCountUpConfirmation()
        } else {
            applyCountMode(next)
        }
    }

    private fun showCountUpConfirmation() {
        if (selectedCountMode == CountMode.COUNT_UP) {
            pendingCountUpConfirmation = false
            return
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.count_mode_confirm_title)
            .setMessage(R.string.count_mode_confirm_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.count_mode_confirm_action) { _, _ -> applyCountMode(CountMode.COUNT_UP) }
            .create()
        modeDialog = dialog
        dialog.setOnDismissListener {
            pendingCountUpConfirmation = false
            if (modeDialog === dialog) modeDialog = null
            dialogFocus.restore(modeButton)
        }
        dialog.show()
        DialogPresentation.polish(dialog)
    }

    private fun applyCountMode(mode: CountMode) {
        val snapshot = CountdownTime.snapshot()
        val nextType = EventCreationDefaults.typeForMode(selectedType, mode, existingEvent == null, typeChosen)
        if (nextType != selectedType) {
            selectedType = nextType
            selectedIcon = EventIcon.defaultFor(nextType)
        }
        selectedDate = EventCreationDefaults.dateForMode(selectedDate, mode, snapshot.today,
            existingEvent == null, dateChosen)
        selectedCountMode = mode
        if (mode == CountMode.COUNT_UP && selectedPreset?.type != selectedType) {
            selectedPreset = CountUpPreset.forStoredType(selectedType)
        }
        pendingCountUpConfirmation = false
        if (mode == CountMode.COUNT_UP) {
            selectedRepeatRule = RepeatRule.NONE
            selectedReminder = ReminderOption.OFF
            configureRepeatSpinner()
        }
        renderMode()
        renderTypeGrid()
        renderIconControl()
        renderTitleHint()
        renderDate()
        refreshReminderSpinner(reminderToday(snapshot.now))
    }

    private fun configureRepeatSpinner() {
        val options = RepeatRule.entries + listOfNotNull(selectedRepeatRule.takeIf { it.isCustom })
        val labels = options.map { repeatLabel(it) } + getString(R.string.repeat_custom)
        repeatSpinner.onItemSelectedListener = null
        repeatSpinner.adapter = EditorOptionAdapter(this, labels, R.drawable.editor_repeat)
        repeatSpinner.setSelection(options.indexOf(selectedRepeatRule))
        repeatSpinner.onItemSelectedListener = SimpleItemSelectedListener { position ->
            if (selectedCountMode == CountMode.COUNT_UP || position != repeatSpinner.selectedItemPosition) {
                return@SimpleItemSelectedListener
            }
            if (position == options.size) {
                // Custom is an action. Keep the last confirmed value on cancel or rotation.
                repeatSpinner.setSelection(options.indexOf(selectedRepeatRule))
                showIntervalPicker(null)
            } else options.getOrNull(position)?.let(::selectRepeatRule)
        }
    }

    private fun showIntervalPicker(state: Bundle?) {
        if (editorBusy || intervalPicker != null || selectedCountMode == CountMode.COUNT_UP) return
        dialogFocus.capture(repeatSpinner)
        val picker = RepeatIntervalDialog(this, selectedRepeatRule, selectedDate, selectedTime,
            selectedTimeZone, state, ::selectRepeatRule)
        intervalPicker = picker
        picker.dialog.setOnDismissListener {
            intervalPicker = null
            if (!isFinishing && !isDestroyed) dialogFocus.restore(repeatSpinner)
        }
        picker.dialog.show()
    }

    private fun selectRepeatRule(next: RepeatRule) {
        if (next == selectedRepeatRule) return
        val rebuild = next.isCustom || selectedRepeatRule.isCustom || repeatSpinner.selectedItemPosition != RepeatRule.entries.indexOf(next)
        selectedRepeatRule = next
        if (rebuild) configureRepeatSpinner()
        val today = reminderToday(CountdownTime.snapshot().now)
        refreshReminderSpinner(today)
        handleReminderSelectionEffect(ReminderEditorPolicy.repeatChangeEffect(
            existingEvent = existingEvent, selectedDate = selectedDate, selectedReminder = selectedReminder,
            selectedRepeatRule = selectedRepeatRule, today = today,
        ), today)
    }

    private fun configureReminderSpinner() {
        refreshReminderSpinner(reminderToday(CountdownTime.snapshot().now))
        reminderSpinner.onItemSelectedListener = SimpleItemSelectedListener { position ->
            if (!suppressReminderSelection && selectedCountMode == CountMode.COUNT_DOWN) {
                val next = reminderOptions.getOrNull(position) ?: return@SimpleItemSelectedListener
                val today = reminderToday(CountdownTime.snapshot().now)
                val effect = ReminderEditorPolicy.selectionEffect(
                    currentReminder = selectedReminder, nextReminder = next, existingEvent = existingEvent,
                    selectedDate = selectedDate, today = today, selectedRepeatRule = selectedRepeatRule,
                )
                selectedReminder = next
                refreshReminderSpinner(today)
                handleReminderSelectionEffect(effect, today)
            }
        }
    }

    private fun refreshReminderSpinner(
        today: LocalDate,
        snapshot: CountdownTimeSnapshot = CountdownTime.snapshot(),
    ) {
        val nextOptions = if (selectedCountMode == CountMode.COUNT_UP) listOf(ReminderOption.OFF) else
            ReminderEditorPolicy.availableOptions(existingEvent, selectedDate, selectedReminder, today, selectedRepeatRule)
        val optionsChanged = nextOptions != reminderOptions
        reminderOptions = nextOptions
        suppressReminderSelection = true
        if (optionsChanged || reminderSpinner.adapter == null) {
            reminderSpinner.adapter = EditorOptionAdapter(this, reminderOptions.map(::reminderLabel), R.drawable.editor_reminder)
        }
        reminderSpinner.setSelection(reminderOptions.indexOf(selectedReminder).coerceAtLeast(0))
        suppressReminderSelection = false
        renderScheduleSummary(snapshot)
        temporalInvalidationController.reschedule(snapshot)
    }

    private fun reminderToday(now: ZonedDateTime): LocalDate =
        selectedTimeZone?.takeIf { selectedTime != null }
            ?.let { now.withZoneSameInstant(it).toLocalDate() } ?: now.toLocalDate()

    private fun reminderLabel(reminder: ReminderOption): String = when (reminder) {
        ReminderOption.OFF -> getString(R.string.reminder_off)
        ReminderOption.ON_DAY -> getString(R.string.reminder_on_day)
        ReminderOption.ONE_DAY -> getString(R.string.reminder_one_day)
        ReminderOption.THREE_DAYS -> getString(R.string.reminder_three_days)
        ReminderOption.SEVEN_DAYS -> getString(R.string.reminder_seven_days)
    }

    private data class PresetChoice(
        val key: String, val type: EventType, val icon: EventIcon, val labelRes: Int,
        val glyphRes: Int, val preset: CountUpPreset? = null,
    )

    private fun presetChoices(): List<PresetChoice> = if (selectedCountMode == CountMode.COUNT_UP) {
        CountUpPreset.entries.map { preset ->
            PresetChoice("up:${preset.name}", preset.type, preset.icon,
                CountUpPresetPresentation.labelRes(preset), CountUpPresetPresentation.glyphRes(preset), preset)
        }
    } else {
        eventTypes.map { type ->
            PresetChoice("down:${type.name}", type, EventIcon.defaultFor(type), EventTypePresentation.labelRes(type),
                if (type == EventType.CUSTOM) R.drawable.editor_customize
                else EventIconPresentation.drawableRes(EventIcon.defaultFor(type)))
        }
    }

    private fun setupOrganization(state: Bundle?) {
        typeGrid.visibility = if (state?.getBoolean("types_open") == true) View.VISIBLE else View.GONE
        findViewById<Button>(R.id.typeSummary).setOnClickListener {
            typeGrid.visibility = if (typeGrid.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        val tags = findViewById<Button>(R.id.editTags)
        fun renderTags() {
            val selected = session.tagIds.mapNotNull { id -> document.tags.find { it.id == id } }
            tags.text = if (selected.isEmpty()) getString(R.string.org_tags)
                else android.text.SpannableStringBuilder(getString(R.string.org_tags)).append("  ·  ").append(tagLabel(selected))
        }
        // Catalog writes and editor loads share the serial queue. After recreation,
        // reconcile the exact saved ID against the fresh catalog, never replay the write.
        session.pendingTag?.let { id ->
            if (document.tags.any { it.id == id }) {
                session.tagIds = session.stagedTags.orEmpty() + id
                session.stagedTags = null
            } else {
                Toast.makeText(this, R.string.org_save_error, Toast.LENGTH_LONG).show()
            }
            session.pendingTag = null
        }
        renderTags()
        fun assign(staged: MutableSet<String>) {
            session.stagedTags = staged
            val dialogs = TagDialogs(this, document) { document = it }
            tagDialogs = dialogs
            dialogs.assign(staged, { session.pendingTag = it }) {
                tagDialogs = null
                session.pendingTag = null
                session.stagedTags = null
                if (it != null) {
                    session.tagIds = it
                    renderTags()
                }
            }
        }
        tags.setOnClickListener { assign(session.tagIds.toMutableSet()) }
        session.stagedTags?.let { assign(it) }
        val note = findViewById<EditText>(R.id.eventNote)
        val toggle = findViewById<Button>(R.id.toggleNotes)
        // Reject an oversized paste as a unit. Never truncate a selection or put an
        // unbounded draft into saved instance state.
        note.filters = note.filters + InputFilter { source, start, end, dest, from, to ->
            val remaining = CountdownValidation.MAX_NOTE_LENGTH -
                Character.codePointCount(dest, 0, from) - Character.codePointCount(dest, to, dest.length)
            if (end - start <= remaining * 2 && Character.codePointCount(source, start, end) <= remaining) null
            else {
                val original = dest.toString()
                note.post { if (note.text.toString() == original) note.error = getString(R.string.org_long_note) }
                dest.subSequence(from, to)
            }
        }
        note.setText(session.note)
        note.visibility = if (state?.getBoolean("notes_open") == true) View.VISIBLE else View.GONE
        fun renderNote() {
            val size = session.note?.let { it.codePointCount(0, it.length) } ?: 0
            val label = getString(R.string.org_notes) + when {
                size >= 900 -> "  ·  $size / 1000"
                size > 0 -> "  •"
                else -> ""
            }
            if (size <= CountdownValidation.MAX_NOTE_LENGTH) note.error = null
            val expanded = note.visibility == View.VISIBLE
            if (toggle.text == label && toggle.isActivated == expanded && toggle.compoundDrawablesRelative[2] != null) return
            toggle.text = label
            toggle.isActivated = expanded
            toggle.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0,
                if (expanded) R.drawable.editor_collapse else R.drawable.editor_expand, 0)
            toggle.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.accent_text))
            val description = getString(if (expanded) R.string.notes_expanded else R.string.notes_collapsed)
            if (android.os.Build.VERSION.SDK_INT >= 30) toggle.stateDescription = description
            else toggle.contentDescription = "${toggle.text}, $description"
        }
        renderNote()
        note.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                session.note = s?.toString()?.takeIf { it.isNotEmpty() }
                renderNote()
            }
        })
        toggle.setOnClickListener {
            note.visibility = if (note.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            renderNote()
            if (note.visibility == View.VISIBLE) note.requestFocus()
        }
        val archive = findViewById<Button>(R.id.editorArchive)
        val event = existingEvent
        archive.visibility = if (event == null) View.GONE else View.VISIBLE
        if (event != null) {
            archive.setText(if (event.archived) R.string.org_restore else R.string.org_archive)
            archive.setOnClickListener {
                if (currentDraft().revision() != session.baselineRevision) {
                    Toast.makeText(this, R.string.org_save_first, Toast.LENGTH_LONG).show()
                } else if (event.archived) persistEvent(event.copy(archived = false))
                else AlertDialog.Builder(this).setTitle(R.string.org_archive).setMessage(archiveMessage(event))
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.org_archive) { _, _ -> persistEvent(event.copy(archived = true)) }.show()
            }
        }
    }

    private fun renderTypeGrid() {
        val choices = presetChoices()
        val selectedKey = if (selectedCountMode == CountMode.COUNT_UP) {
            (selectedPreset ?: CountUpPreset.forStoredType(selectedType))?.let { "up:${it.name}" }
        } else "down:${selectedType.name}"
        val selected = choices.firstOrNull { it.key == selectedKey }
        findViewById<Button>(R.id.typeSummary).apply {
            text = getString(selected?.labelRes ?: EventTypePresentation.labelRes(selectedType))
            EditorControlIcons.apply(this, selected?.glyphRes ?: EventIconPresentation.drawableRes(selectedIcon))
        }
        val notice = findViewById<TextView>(R.id.presetPreservedNotice)
        notice.visibility = if (selectedCountMode == CountMode.COUNT_UP && selectedKey == null) View.VISIBLE else View.GONE
        if (notice.visibility == View.VISIBLE) {
            notice.text = getString(R.string.preset_preserved_type, getString(EventTypePresentation.labelRes(selectedType)))
        }
        choiceLayout.render(choices.map {
            EditorChoiceLayout.Choice(it.key, getString(it.labelRes), it.glyphRes)
        }, selectedKey, !editorBusy) { key ->
            choices.firstOrNull { it.key == key }?.let(::selectPresetChoice)
        }
    }

    private fun setSuggestedTitle(value: String) {
        changingSuggestedTitle = true
        try {
            titleInput.setText(value)
            titleInput.setSelection(titleInput.text.length)
        } finally { changingSuggestedTitle = false }
    }

    private fun selectPresetChoice(choice: PresetChoice) {
        if (editorBusy) return
        typeChosen = true
        selectedType = choice.type
        selectedPreset = choice.preset
        selectedIcon = if (choice.type == EventType.CUSTOM &&
            (choice.preset == null || choice.preset == CountUpPreset.CUSTOM)) {
            selectedIcon.takeIf { it in customIcons } ?: EventIcon.STAR
        } else choice.icon
        val currentTitle = titleInput.text.toString()
        val mayReplaceSuggestion = currentTitle.isBlank() || currentTitle == autoSuggestedTitle
        if (choice.preset?.suggestsTitle == true) {
            if (mayReplaceSuggestion) {
                val suggested = getString(choice.labelRes)
                setSuggestedTitle(suggested)
                autoSuggestedTitle = suggested
            } else {
                autoSuggestedTitle = null
            }
        } else {
            if (currentTitle == autoSuggestedTitle) setSuggestedTitle("")
            autoSuggestedTitle = null
        }
        renderTypeGrid()
        renderIconControl()
        renderTitleHint()
    }

    private fun renderIconControl() {
        customIconSection.visibility = if (selectedType == EventType.CUSTOM) View.VISIBLE else View.GONE
        if (selectedType != EventType.CUSTOM) return
        iconButton.text = getString(R.string.editor_change_icon, getString(EventIconPresentation.labelRes(selectedIcon)))
        EditorControlIcons.apply(iconButton, EventIconPresentation.drawableRes(selectedIcon))
    }

    private fun showIconPicker() {
        if (editorBusy || iconDialog?.isShowing == true || selectedType != EventType.CUSTOM) return
        dialogFocus.capture(iconButton)
        val icons = if (selectedIcon in customIcons) customIcons else listOf(selectedIcon) + customIcons
        val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_list_item_single_choice,
            icons.map { getString(EventIconPresentation.labelRes(it)) }) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                (super.getView(position, convertView, parent) as TextView).also {
                    EditorControlIcons.apply(it, EventIconPresentation.drawableRes(icons[position]), false)
                }
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.field_icon)
            .setSingleChoiceItems(adapter, icons.indexOf(selectedIcon)) { picker, position ->
                val icon = icons[position]
                if (icon != selectedIcon) {
                    selectedIcon = icon
                    typeChosen = true
                    selectedPreset = CountUpPreset.CUSTOM
                    renderTypeGrid()
                    renderIconControl()
                    renderTitleHint()
                }
                picker.dismiss()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        iconDialog = dialog
        dialog.setOnDismissListener {
            if (iconDialog === dialog) iconDialog = null
            dialogFocus.restore(iconButton)
        }
        dialog.show()
    }

    private fun renderTitleHint() {
        val preset = selectedPreset.takeIf { selectedCountMode == CountMode.COUNT_UP }
        titleInput.hint = getString(preset?.let(CountUpPresetPresentation::labelRes)
            ?: EventTypePresentation.labelRes(selectedType))
    }

    private fun showDatePicker() {
        if (editorBusy || dateDialog?.isShowing == true) return
        dialogFocus.capture(dateButton)
        val pickerSnapshot = CountdownTime.snapshot()
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(dateButton.windowToken, 0)
        val dialog = DatePickerDialog(this, R.style.Theme_CountAway_EditorDate, { _, year, month, dayOfMonth ->
            val previousDate = selectedDate
            selectedDate = LocalDate.of(year, month + 1, dayOfMonth)
            dateChosen = true
            renderDate()
            if (selectedDate != previousDate) {
                val today = reminderToday(CountdownTime.snapshot().now)
                refreshReminderSpinner(today)
                if (selectedCountMode == CountMode.COUNT_DOWN) handleReminderSelectionEffect(
                    ReminderEditorPolicy.dateChangeEffect(existingEvent, selectedDate, selectedReminder,
                        today, selectedRepeatRule), today,
                )
            }
        }, selectedDate.year, selectedDate.monthValue - 1, selectedDate.dayOfMonth)
        dateDialog = dialog
        dialog.setOnDismissListener {
            if (dateDialog === dialog) dateDialog = null
            dialogFocus.restore(dateButton)
        }
        dialog.datePicker.minDate = CountdownDateDomain.MIN_DATE.atStartOfDay(pickerSnapshot.zone).toInstant().toEpochMilli()
        dialog.datePicker.maxDate = CountdownDateDomain.MAX_DATE.atStartOfDay(pickerSnapshot.zone).toInstant().toEpochMilli()
        // Some platforms measure the calendar narrower than the alert's content panel.
        // Center its fixed-width child without touching the platform's day or year controls.
        val picker = dialog.datePicker
        for (index in 0 until picker.childCount) {
            val child = picker.getChildAt(index)
            val params = child.layoutParams as? android.widget.FrameLayout.LayoutParams ?: continue
            params.gravity = android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL
            child.layoutParams = params
        }
        dialog.show()
    }

    private fun renderDate() {
        val locale = resources.configuration.locales[0]
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        dateButton.text = selectedDate.format(formatter)
        val fullDate = selectedDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
        dateButton.contentDescription = getString(if (selectedCountMode == CountMode.COUNT_UP)
            R.string.count_up_start_date else R.string.field_date) + ": " + fullDate
        EditorControlIcons.apply(dateButton, EventIconPresentation.drawableRes(EventIcon.CALENDAR))
    }

    private fun showTimePicker() {
        if (editorBusy || timeDialog?.isShowing == true) return
        dialogFocus.capture(timeButton)
        val now = CountdownTime.snapshot()
        val starting = (selectedTime ?: now.now.toLocalTime()).withSecond(0).withNano(0)
        fun accept(hour: Int, minute: Int) {
            selectedTime = LocalTime.of(hour, minute)
            selectedTimeZone = selectedTimeZone ?: now.zone
            renderTime()
            refreshReminderSpinner(reminderToday(CountdownTime.snapshot().now))
        }
        val dialog = TimePickerDialog(this, { _, hour, minute ->
            accept(hour, minute)
        }, starting.hour, starting.minute,
            android.text.format.DateFormat.is24HourFormat(this))
        timeDialog = dialog
        dialog.setOnDismissListener {
            if (timeDialog === dialog) timeDialog = null
            dialogFocus.restore(timeButton)
        }
        dialog.show()

        // Both new and existing times need the same native AM/PM confirmation path.
        val picker = dialog.window?.decorView?.let(::findTimePicker)
        if (picker != null) {
            val positiveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            // The hour header can commit a 12-hour label when focus changes.
            // Move focus to OK, then restore the complete hour before confirmation.
            positiveButton?.isFocusableInTouchMode = true
            positiveButton?.requestFocus()
            dialog.updateTime(starting.hour, starting.minute)
            // The platform's validation state can change after restoring an
            // initial 12-hour display (notably at midnight). Never force-enable
            // a genuinely invalid time, but honor a valid restored selection.
            val validatedInitialTime = picker.validateInput()
            positiveButton?.isEnabled = validatedInitialTime
            // A few native 12-hour pickers transiently report invalid after
            // focus moves to OK, despite a valid, untouched initial selection.
            // Track actual text edits so invalid manual input cannot use this
            // narrow fallback to commit an old time.
            var textEdited = false
            val minuteInputId = picker.resources.getIdentifier("input_minute", "id", "android")
            var minuteDraft: String? = null
            fun watchTimeInput(view: View) {
                if (view is EditText) {
                    view.addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(
                            text: CharSequence?, start: Int, count: Int, after: Int,
                        ) = Unit
                        override fun onTextChanged(
                            text: CharSequence?, start: Int, before: Int, count: Int,
                        ) {
                            if (view.hasFocus()) {
                                textEdited = true
                                // Ignore native rebinds after focus moves to OK.
                                if (view.id == minuteInputId && view.isShown) minuteDraft = text?.toString()
                            }
                        }
                        override fun afterTextChanged(text: Editable?) = Unit
                    })
                } else if (view is ViewGroup) {
                    for (index in 0 until view.childCount) {
                        watchTimeInput(view.getChildAt(index))
                    }
                }
            }
            watchTimeInput(picker)
            val minuteInput = picker.findViewById<EditText>(minuteInputId)
            // A return to the dial discards the keyboard draft.
            picker.viewTreeObserver.addOnGlobalLayoutListener {
                if (minuteInput?.isShown != true) minuteDraft = null
            }
            // Initial touch focus on OK stabilized the restored 12-hour clock.
            // Restore normal button touch behavior before editing: touching OK
            // must not steal focus from typed input before validation runs.
            positiveButton?.isFocusableInTouchMode = false
            positiveButton?.setOnClickListener {
                // The native 12-hour picker may restore its previous hour when
                // the focused field loses focus. Save the validated selection
                // before that transition rather than reading a reverted value.
                // Validation commits typed input to the native picker; read the
                // resulting time before focus loss can restore an older value.
                // The clock delegate validates the hour first, which can refresh
                // the minute field. Preserve a pending keyboard edit before that.
                val keyboardVisible = minuteInput?.isShown == true
                // A validated, untouched clock already contains the time shown to the user.
                if (!keyboardVisible && !textEdited && validatedInitialTime &&
                    picker.hour == starting.hour && picker.minute == starting.minute
                ) {
                    accept(starting.hour, starting.minute)
                    dialog.dismiss()
                    return@setOnClickListener
                }
                val minuteText = if (keyboardVisible) minuteDraft ?: minuteInput?.text?.toString() else null
                if (minuteDraft == "") return@setOnClickListener
                val minute = minuteText?.takeIf(String::isNotEmpty)?.let(TimePickerCommitPolicy::parseMinute)
                val validBeforeFocusLoss = picker.validateInput()
                if (!minuteText.isNullOrEmpty() && minute == null) return@setOnClickListener
                val proposed = LocalTime.of(picker.hour, minute ?: picker.minute)
                // In keyboard mode validate the visible draft once. Clearing focus
                // rebinds the clock delegate and can discard the confirmed minute.
                if (keyboardVisible) {
                    if (!validBeforeFocusLoss) return@setOnClickListener
                    accept(proposed.hour, proposed.minute)
                    dialog.dismiss()
                    return@setOnClickListener
                }
                if (picker.findFocus() is EditText) picker.clearFocus()
                val validAfterFocusLoss = picker.validateInput()
                if (!TimePickerCommitPolicy.canAccept(
                        proposed = proposed,
                        starting = starting,
                        initiallyValid = validatedInitialTime,
                        validBeforeFocusLoss = validBeforeFocusLoss,
                        validAfterFocusLoss = validAfterFocusLoss,
                        textEdited = textEdited,
                    )
                ) return@setOnClickListener
                accept(proposed.hour, proposed.minute)
                dialog.dismiss()
            }
        }
    }

    private fun findTimePicker(view: View): TimePicker? {
        if (view is TimePicker) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findTimePicker(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun renderTime() {
        renderProgressOptions()
        val value = selectedTime
        if (value == null) {
            timeButton.setText(R.string.editor_add_time)
            timeButton.contentDescription = getString(R.string.editor_add_time)
            removeTimeButton.visibility = View.GONE
            return
        }
        val formatted = EventTimeText.time(this, value)
        timeButton.text = getString(R.string.editor_selected_time, formatted)
        val zone = selectedTimeZone
        val currentZone = CountdownTime.snapshot().zone
        timeButton.contentDescription = if (zone != null && zone != currentZone) {
            getString(R.string.editor_time_zone, formatted, zone.id)
        } else getString(R.string.editor_selected_time, formatted)
        removeTimeButton.visibility = View.VISIBLE
    }

    private fun share() {
        val time = selectedTime
        val zone = selectedTimeZone
        if (time != null && zone != null &&
            !CountdownValidation.isSelectableTimedOccurrence(selectedDate, time, zone)) {
            Toast.makeText(this, R.string.editor_time_dst_gap, Toast.LENGTH_LONG).show()
            return
        }
        val title = fullEditorTitle().trim()
        if (title.isEmpty()) {
            titleInput.error = getString(R.string.title_required)
            return
        }
        shareButton.isEnabled = false
        EventShareLauncher.share(
            activity = this, title = title, date = selectedDate, icon = selectedIcon,
            repeatRule = selectedRepeatRule, countMode = selectedCountMode,
            eventTime = time, eventZone = zone,
            onFinished = { shareButton.isEnabled = true },
        )
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }
    }

    private fun handleReminderSelectionEffect(effect: ReminderSelectionEffect, today: LocalDate) {
        when (effect) {
            ReminderSelectionEffect.NONE -> Unit
            ReminderSelectionEffect.SHOW_SCHEDULE_UNAVAILABLE ->
                Toast.makeText(this, R.string.reminder_schedule_unavailable, Toast.LENGTH_LONG).show()
            ReminderSelectionEffect.CHECK_NOTIFICATIONS -> {
                if (existingEvent?.archived == true) return
                if (!ArrivalNotificationScheduler.hasNotificationPermission(this)) requestNotificationPermission()
                else warnIfNotificationsBlocked(today)
            }
        }
    }

    private fun canSaveSelectedReminder(today: LocalDate): Boolean =
        if (selectedCountMode == CountMode.COUNT_UP) {
            selectedReminder == ReminderOption.OFF && selectedRepeatRule == RepeatRule.NONE
        } else {
            ReminderEditorPolicy.canSave(existingEvent, selectedDate, selectedReminder, today, selectedRepeatRule)
        }

    private fun warnIfNotificationsBlocked(today: LocalDate) {
        if (existingEvent?.archived == true) return
        if (selectedCountMode == CountMode.COUNT_UP || selectedReminder == ReminderOption.OFF ||
            !ArrivalNotificationPolicy.isSchedulePossible(selectedDate, selectedReminder, selectedRepeatRule, today) ||
            !ArrivalNotificationScheduler.hasNotificationPermission(this) ||
            ArrivalNotificationScheduler.canPostNotifications(this)) return
        AlertDialog.Builder(this)
            .setTitle(R.string.notification_blocked_title)
            .setMessage(R.string.notification_blocked_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.notification_open_settings) { _, _ -> openNotificationSettings() }
            .show().also { DialogPresentation.polish(it) }
    }

    private fun openNotificationSettings() {
        val notificationManager = getSystemService(NotificationManager::class.java)
        val channelExists = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            notificationManager.getNotificationChannel(ArrivalNotificationScheduler.CHANNEL_ID) != null
        val intent = if (channelExists) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, ArrivalNotificationScheduler.CHANNEL_ID)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.parse("package:$packageName"))) }.onFailure {
                Toast.makeText(this, R.string.external_action_unavailable, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun save() {
        if (editorBusy || pendingCountUpConfirmation) return
        if (existingEvent?.let(EventRevision::of) != session.originalRevision) {
            showDataConflict()
            return
        }
        val snapshot = CountdownTime.snapshot()
        // Preserve every character of an untouched historical title, including whitespace.
        val title = preservedLargeTitle ?: fullEditorTitle().trim()
        if (title.isEmpty()) {
            titleInput.error = getString(R.string.title_required)
            return
        }
        val note = session.note
        if (note != null && note.codePointCount(0, note.length) > CountdownValidation.MAX_NOTE_LENGTH) {
            findViewById<EditText>(R.id.eventNote).apply {
                visibility = View.VISIBLE
                requestFocus()
                error = getString(R.string.org_long_note)
            }
            return
        }
        val previousTitle = existingEvent?.title?.trim()
        if (!CountdownValidation.isTitleWithinLimit(title) && title != previousTitle &&
            title != preservedLargeTitle?.trim()) {
            titleInput.error = getString(R.string.title_too_long, CountdownValidation.MAX_TITLE_LENGTH)
            return
        }
        val chosenTime = selectedTime
        val chosenZone = selectedTimeZone
        if (chosenTime != null && chosenZone != null &&
            !CountdownValidation.isSelectableTimedOccurrence(selectedDate, chosenTime, chosenZone)) {
            Toast.makeText(this, R.string.editor_time_dst_gap, Toast.LENGTH_LONG).show()
            return
        }
        if (!canSaveSelectedReminder(reminderToday(snapshot.now))) {
            Toast.makeText(this, R.string.reminder_schedule_unavailable, Toast.LENGTH_LONG).show()
            return
        }
        val rawGoal = goalInput.text.toString()
        val goalDays = rawGoal.toIntOrNull()
        val allowProgress = supportsProgress()
        if (allowProgress && rawGoal.isNotEmpty() && (goalDays == null ||
                !com.santiagorodriguez.countaway.countdown.TimedProgress.validGoal(
                    selectedDate, chosenTime, chosenZone, goalDays))) {
            goalInput.error = getString(R.string.progress_invalid)
            goalInput.requestFocus()
            return
        }
        val progress = CountUpProgress(
            goalDays = goalDays,
            recording = recordResets.isChecked,
            history = existingEvent?.progress?.history.orEmpty(),
        )
        val event = CountdownEvent(
            id = existingEvent?.id ?: session.id,
            tagIds = session.tagIds,
            note = session.note,
            skippedReminderDate = existingEvent?.skippedReminderDate,
            archived = existingEvent?.archived ?: false,
            progress = if (allowProgress) progress else CountUpProgress(),
            title = title,
            date = selectedDate,
            type = selectedType,
            icon = selectedIcon,
            reminder = selectedReminder,
            createdAt = existingEvent?.createdAt ?: session.createdAt,
            repeatRule = selectedRepeatRule,
            countMode = selectedCountMode,
            eventTime = selectedTime,
            eventZone = selectedTimeZone,
        )
        if (!allowProgress && (rawGoal.isNotEmpty() || progress.hasData ||
                existingEvent?.progress?.hasData == true)) {
            AlertDialog.Builder(this).setMessage(R.string.progress_remove_warning)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save) { _, _ -> persistEvent(event) }
                .show()
        } else persistEvent(event)
    }

    private fun persistEvent(event: CountdownEvent) {
        val previous = existingEvent
        val revision = session.originalRevision
        val mutations = CountdownMutations(applicationContext)
        session.archiving = previous?.archived == false && event.archived
        session.deleting = false
        setEditorBusy(true)
        session.operation.start { mutations.save(revision, previous, event) }
    }

    private fun confirmDelete() {
        if (editorBusy) return
        val event = existingEvent ?: return
        val revision = session.originalRevision ?: return
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.delete_message, event.title))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                val mutations = CountdownMutations(applicationContext)
                session.deleting = true
                setEditorBusy(true)
                session.operation.start { mutations.delete(event.id, revision) }
            }
            .show().also { DialogPresentation.polish(it, DialogPresentation.PositiveTone.DANGER) }
    }

    private fun consumeOperation() {
        if (!editorInitialized || isFinishing || isDestroyed) return
        setEditorBusy(session.operation.running)
        val result = session.operation.takeResult() ?: return
        result.onSuccess { mutation ->
            when (mutation) {
                CountdownMutationResult.APPLIED -> {
                    if (session.archiving && !session.deleting) existingEvent?.let {
                        setResult(RESULT_OK, Intent().putExtra("archived_revision", EventRevision.of(it.copy(archived = true))))
                    }
                    finish()
                }
                CountdownMutationResult.CONFLICT -> showDataConflict()
            }
        }.onFailure {
            Toast.makeText(this, if (session.deleting) R.string.data_delete_failed else R.string.org_save_error,
                Toast.LENGTH_LONG).show()
        }
    }

    private fun restoreEditorState(state: Bundle) {
        val title = state.getString(STATE_TITLE)
            ?: EditorDraftStore.read(this, state.getString(STATE_TITLE_FILE))
        title?.let(::setEditorTitle)
        if (title == null && state.containsKey(STATE_TITLE_FILE)) {
            Toast.makeText(this, R.string.data_error_title, Toast.LENGTH_LONG).show()
        }
        if (state.containsKey(STATE_TITLE_SELECTION_START)) {
            titleInput.setSelection(state.getInt(STATE_TITLE_SELECTION_START).coerceIn(0, titleInput.length()),
                state.getInt(STATE_TITLE_SELECTION_END).coerceIn(0, titleInput.length()))
        }
        state.getString(STATE_DATE)?.let { raw ->
            runCatching { LocalDate.parse(raw) }.getOrNull()?.let { selectedDate = it }
        }
        selectedTime = state.getString(STATE_TIME)?.let { value ->
            runCatching { LocalTime.parse(value) }.getOrNull()
        }
        selectedTimeZone = state.getString(STATE_TIME_ZONE)?.let { value ->
            runCatching { ZoneId.of(value) }.getOrNull()
        }
        if (selectedTime == null || selectedTimeZone == null) {
            selectedTime = null
            selectedTimeZone = null
        }
        renderTime()
        state.getString(STATE_TYPE)?.let { raw ->
            EventType.entries.firstOrNull { it.name == raw }?.let { selectedType = it }
        }
        state.getString(STATE_ICON)?.let { raw ->
            EventIcon.entries.firstOrNull { it.name == raw }?.let { selectedIcon = it }
        }
        state.getString(STATE_REPEAT_RULE)?.let { raw ->
            RepeatRule.fromStorageKey(raw.lowercase())?.let { selectedRepeatRule = it }
        }
        state.getString(STATE_REMINDER)?.let { raw ->
            ReminderOption.entries.firstOrNull { it.name == raw }?.let { selectedReminder = it }
        }
        state.getString(STATE_COUNT_MODE)?.let { raw ->
            CountMode.entries.firstOrNull { it.name == raw }?.let { selectedCountMode = it }
        }
        selectedPreset = state.getString(STATE_PRESET)?.let { raw ->
            CountUpPreset.entries.firstOrNull { it.name == raw && it.type == selectedType }
        } ?: CountUpPreset.forStoredType(selectedType)
        autoSuggestedTitle = state.getString(STATE_AUTO_SUGGESTED_TITLE)
            ?.takeIf { it == titleInput.text.toString() }
        dateChosen = state.getBoolean(STATE_DATE_CHOSEN, state.containsKey(STATE_DATE))
        typeChosen = state.getBoolean(STATE_TYPE_CHOSEN, state.containsKey(STATE_TYPE))
        pendingCountUpConfirmation = state.getBoolean(STATE_MODE_CONFIRMATION)
        state.getString(STATE_PROGRESS_GOAL)?.let(goalInput::setText)
        recordResets.isChecked = state.getBoolean(STATE_PROGRESS_RECORDING, recordResets.isChecked)
    }

    private fun showDataConflict() {
        AlertDialog.Builder(this)
            .setTitle(R.string.data_conflict_title)
            .setMessage(R.string.data_conflict_message)
            .setNegativeButton(R.string.data_conflict_keep_editing, null)
            .setPositiveButton(R.string.data_conflict_reload) { _, _ ->
                pendingEditorState = null
                pendingCountUpConfirmation = false
                session.initialized = false
                editorInitialized = false
                titleInput.filters = emptyArray()
                setEditorBusy(true)
                loadEditorData(null)
            }
            .show().also { DialogPresentation.polish(it) }
    }

    /**
     * Android text layout cannot safely render historical megabyte-scale titles.
     * Keep the original outside EditText and make replacement an explicit action.
     */
    internal fun setEditorTitle(value: String) {
        preservedLargeTitle = value.takeIf { it.length > EditorDraftStore.INLINE_CHAR_LIMIT }
        titleInput.setText(
            if (preservedLargeTitle != null) EventTransport.preview(value, minOf(160, CountdownValidation.MAX_TITLE_LENGTH))
            else value,
        )
        renderOversizedTitleState()
    }

    internal fun fullEditorTitle(): String = preservedLargeTitle ?: titleInput.text.toString()

    private fun renderOversizedTitleState() {
        if (!::oversizedTitleNotice.isInitialized || !::replaceOversizedTitleButton.isInitialized) return
        val isOversized = preservedLargeTitle != null
        oversizedTitleNotice.visibility = if (isOversized) View.VISIBLE else View.GONE
        replaceOversizedTitleButton.visibility = if (isOversized) View.VISIBLE else View.GONE
        titleInput.isEnabled = !editorBusy && !isOversized
        replaceOversizedTitleButton.isEnabled = !editorBusy
    }

    private fun setEditorBusy(busy: Boolean) {
        editorBusy = busy
        setViewTreeEnabled(editorRoot, !busy)
        if (::titleInput.isInitialized) renderOversizedTitleState()
    }

    private fun setViewTreeEnabled(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) setViewTreeEnabled(view.getChildAt(index), enabled)
        }
    }

    private fun renderScheduleSummary(snapshot: CountdownTimeSnapshot) {
        if (selectedCountMode == CountMode.COUNT_UP) {
            scheduleSummary.setText(R.string.count_up_explanation)
            scheduleSummary.visibility = View.VISIBLE
            return
        }
        val lines = mutableListOf<String>()
        val locale = resources.configuration.locales[0]
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        if (selectedRepeatRule != RepeatRule.NONE) {
            val occurrence = EditorSchedulePolicy.nextOccurrenceDate(
                selectedDate, selectedRepeatRule, selectedTime, selectedTimeZone, snapshot.now,
            )
            lines += getString(R.string.schedule_next_occurrence, occurrence.format(formatter),
                repeatLabel(selectedRepeatRule).lowercase(locale))
        }
        val time = selectedTime
        val zone = selectedTimeZone
        if (existingEvent?.archived == true && selectedReminder != ReminderOption.OFF) {
            lines += getString(R.string.org_reminder_paused)
        } else if (selectedReminder != ReminderOption.OFF && time != null && zone != null) {
            // A draft does not know delivery history, catch-up or retry state.
            // Describe the configured reminder rather than promising a pending delivery.
            lines += getString(R.string.schedule_reminder_rule_timed,
                reminderLabel(selectedReminder), EventTimeText.time(this, time), zone.id)
        } else {
            val today = reminderToday(snapshot.now)
            ArrivalNotificationPolicy.scheduledDate(
                selectedDate, selectedRepeatRule, selectedReminder, today,
            )?.let { date ->
                lines += getString(R.string.schedule_next_reminder, date.format(formatter))
            }
        }
        if (selectedRepeatRule.unit == RepeatUnit.MONTHS && selectedDate.dayOfMonth >= 29) {
            lines += getString(R.string.schedule_month_end_note)
        }
        if (selectedRepeatRule.unit == RepeatUnit.YEARS && selectedDate.monthValue == 2 && selectedDate.dayOfMonth == 29) {
            lines += getString(R.string.schedule_leap_day_note)
        }
        scheduleSummary.text = lines.joinToString("\n")
        scheduleSummary.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun registerBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || backCallback != null) return
        val callback = OnBackInvokedCallback { handleBackRequest() }
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        backCallback = callback
    }

    private fun unregisterBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        backCallback?.let(onBackInvokedDispatcher::unregisterOnBackInvokedCallback)
        backCallback = null
    }

    private fun handleBackRequest() {
        if (editorBusy) return
        if (!editorInitialized || session.baselineRevision == currentDraft().revision()) {
            finish()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.unsaved_changes_title)
            .setMessage(R.string.unsaved_changes_message)
            .setNegativeButton(R.string.data_conflict_keep_editing, null)
            .setPositiveButton(R.string.unsaved_changes_discard) { _, _ -> finish() }
            .show().also { DialogPresentation.polish(it, DialogPresentation.PositiveTone.DANGER) }
    }

    private fun currentDraft(): EditorDraft = EditorDraft(
        title = fullEditorTitle(), date = selectedDate, type = selectedType, icon = selectedIcon,
        repeatRule = selectedRepeatRule, reminder = selectedReminder, countMode = selectedCountMode,
        time = selectedTime, zone = selectedTimeZone,
        goal = goalInput.text.toString(), recording = recordResets.isChecked,
        note = session.note, tagIds = session.tagIds,
    )

    private data class EditorDraft(
        val title: String, val date: LocalDate, val type: EventType, val icon: EventIcon,
        val repeatRule: RepeatRule, val reminder: ReminderOption, val countMode: CountMode,
        val time: LocalTime?, val zone: ZoneId?, val goal: String, val recording: Boolean,
        val note: String?, val tagIds: Set<String>,
    ) {
        fun revision(): String = EventRevision.ofFields(title, date.toString(), type.name,
            icon.name, repeatRule.name, reminder.name, countMode.name,
            time?.toString() ?: "", zone?.id ?: "", goal, recording.toString(),
            (note != null).toString(), note.orEmpty(), *tagIds.sorted().toTypedArray())
    }

    private class EditorSession(state: Bundle?) {
        val id: String = state?.getString("draft_id") ?: UUID.randomUUID().toString()
        val createdAt: Instant = state?.getString("draft_created")?.let(Instant::parse) ?: Instant.now()
        var initialized = state?.getBoolean("basis_initialized") ?: false
        var note = state?.getString("draft_note")
        var tagIds = state?.getStringArrayList("draft_tags")?.toSet().orEmpty()
        var stagedTags = state?.getStringArrayList("staged_tags")?.toMutableSet()
        var pendingTag = state?.getString("pending_tag")
        var originalRevision = state?.getString("original_revision")
        var baselineRevision = state?.getString("baseline_revision")
        var archiving = state?.getBoolean("archiving") ?: false
        var deleting = state?.getBoolean("deleting") ?: false
        val operation = RetainedOperation<CountdownMutationResult>()
        fun writeState(state: Bundle) {
            state.putString("draft_id", id)
            state.putString("draft_created", createdAt.toString())
            state.putBoolean("basis_initialized", initialized)
            state.putString("draft_note", note)
            state.putStringArrayList("draft_tags", ArrayList(tagIds))
            stagedTags?.let { state.putStringArrayList("staged_tags", ArrayList(it)) }
            state.putString("pending_tag", pendingTag)
            state.putString("original_revision", originalRevision)
            state.putString("baseline_revision", baselineRevision)
            state.putBoolean("archiving", archiving)
            state.putBoolean("deleting", deleting)
        }
    }

    companion object {
        const val EXTRA_INITIAL_TAG = "initial_tag"
        const val EXTRA_INITIAL_DATE = "initial_date"
        const val EXTRA_EVENT_ID = "event_id"
        const val EXTRA_DUPLICATE_EVENT_ID = "duplicate_event_id"
        const val EXTRA_SOURCE_REVISION = "source_revision"
        private const val REQUEST_NOTIFICATIONS = 2401
        private const val STATE_TITLE = "editor_title"
        private const val STATE_TITLE_FILE = "editor_title_file"
        private const val STATE_TITLE_SELECTION_START = "editor_title_selection_start"
        private const val STATE_TITLE_SELECTION_END = "editor_title_selection_end"
        private const val STATE_DATE = "editor_date"
        private const val STATE_TIME = "editor_time"
        private const val STATE_TIME_ZONE = "editor_time_zone"
        private const val STATE_TYPE = "editor_type"
        private const val STATE_ICON = "editor_icon"
        private const val STATE_REPEAT_RULE = "editor_repeat_rule"
        private const val STATE_REMINDER = "editor_reminder"
        private const val STATE_COUNT_MODE = "editor_count_mode"
        private const val STATE_PRESET = "editor_creation_preset"
        private const val STATE_AUTO_SUGGESTED_TITLE = "editor_auto_suggested_title"
        private const val STATE_DATE_CHOSEN = "editor_date_chosen"
        private const val STATE_TYPE_CHOSEN = "editor_type_chosen"
        private const val STATE_MODE_CONFIRMATION = "editor_mode_confirmation"
        private const val STATE_PROGRESS_GOAL = "editor_progress_goal"
        private const val STATE_PROGRESS_RECORDING = "editor_progress_recording"
    }
}
