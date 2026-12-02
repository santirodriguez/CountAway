package com.santiagorodriguez.countaway.ui

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.widget.*
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownDateDomain
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.data.*
import com.santiagorodriguez.countaway.model.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import kotlin.math.abs

class ProgressActivity : BaseActivity() {
    private lateinit var event: CountdownEvent
    private lateinit var goal: EditText
    private lateinit var recording: CheckBox
    private lateinit var summary: TextView
    private lateinit var history: TextView
    private var clearHistory = false
    private var saving = false
    private var pending: Bundle? = null
    private val clock by lazy { TemporalInvalidationController(this) { updateSummary() } }
    private val dateFormat get() = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(resources.configuration.locales[0])

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pending = savedInstanceState
        val repo = CountdownRepository(applicationContext)
        CountdownIo.submit({ repo.loadResult() }) { result ->
            if (isDestroyed || isFinishing) return@submit
            val events = (result.getOrNull() as? CountdownLoadResult.Success)?.events
            val found = events?.let { EventTransport.resolve(it, intent.getStringExtra("event")) }
            if (found == null || found.countMode != CountMode.COUNT_UP || found.eventTime != null ||
                pending?.getString("revision")?.let { it != EventRevision.of(found) } == true) {
                failAndClose()
            } else {
                event = found
                showForm()
                pending = null
            }
        }
    }

    private fun showForm() {
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val gap = (20 * resources.displayMetrics.density).toInt()
            setPadding(gap, gap, gap, gap)
            isFocusableInTouchMode = true
        }
        scroll.addView(body)
        setContentView(scroll)
        InsetUtils.applySystemBarPadding(scroll)
        fun label(text: String, size: Float) = TextView(this).also {
            it.text = text
            it.textSize = size
            body.addView(it)
        }
        label(getString(R.string.progress_title), 24f)
        label(EventTransport.preview(event.title), 18f)
        summary = label("", 16f)
        val caption = label(getString(R.string.progress_goal), 16f)
        goal = EditText(this).apply {
            id = android.view.View.generateViewId()
            caption.labelFor = id
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(InputFilter.LengthFilter(5))
            setSingleLine(true)
            setText(pending?.getString("goal") ?: event.progress.goalDays?.toString().orEmpty())
        }
        body.addView(goal)
        val choices = LinearLayout(this)
        body.addView(choices)
        for (days in listOf(7, 30, 100)) {
            choices.addView(Button(this).apply {
                text = days.toString()
                contentDescription = dayCount(days.toLong())
                setOnClickListener { goal.setText(days.toString()) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        recording = CheckBox(this).apply {
            setText(R.string.progress_record)
            isChecked = pending?.getBoolean("recording") ?: event.progress.recording
        }
        body.addView(recording)
        label(getString(R.string.progress_privacy), 14f)
        clearHistory = pending?.getBoolean("clear") ?: false
        history = label("", 16f)
        updateHistory()
        if (event.progress.history.isNotEmpty()) body.addView(Button(this).apply {
            setText(R.string.progress_clear)
            setOnClickListener {
                AlertDialog.Builder(this@ProgressActivity).setMessage(R.string.progress_clear_warning)
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.progress_clear) { _, _ ->
                        clearHistory = true
                        updateHistory()
                    }.show()
            }
        })
        body.addView(Button(this).apply { setText(R.string.action_save); setOnClickListener { save() } })
        body.addView(Button(this).apply { setText(R.string.action_cancel); setOnClickListener { finish() } })
        goal.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = updateSummary()
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        updateSummary()
    }

    private fun dayCount(days: Long) =
        resources.getQuantityString(R.plurals.progress_days, days.toInt(), days)

    private fun updateSummary() {
        if (!::goal.isInitialized) return
        val today = CountdownTime.snapshot().today
        val elapsed = ChronoUnit.DAYS.between(event.date, today)
        val current = getString(if (elapsed < 0) R.string.progress_future else R.string.progress_elapsed,
            dayCount(abs(elapsed)))
        val days = goal.text.toString().toIntOrNull()
        val target = days?.takeIf { it in 1..CountUpProgress.MAX_GOAL_DAYS }
            ?.let { event.date.plusDays(it.toLong()) }?.takeIf(CountdownDateDomain::contains)
        summary.text = if (target == null) current else {
            val left = ChronoUnit.DAYS.between(today, target)
            val status = if (left > 0) getString(R.string.progress_left, dayCount(left))
                else getString(R.string.progress_reached)
            listOf(current, dateFormat.format(target), status).joinToString(" · ")
        }
    }

    private fun updateHistory() {
        history.text = if (clearHistory || event.progress.history.isEmpty()) getString(R.string.progress_empty)
        else event.progress.history.joinToString("\n") {
            "${dateFormat.format(it.start)} – ${dateFormat.format(it.end)} · ${dayCount(ChronoUnit.DAYS.between(it.start, it.end))}"
        }
    }

    private fun save() {
        if (saving) return
        val raw = goal.text.toString()
        val days = raw.toIntOrNull()
        if (raw.isNotEmpty() && (days == null || days !in 1..CountUpProgress.MAX_GOAL_DAYS ||
                !CountdownDateDomain.contains(event.date.plusDays(days.toLong())))) {
            goal.error = getString(R.string.progress_invalid)
            return
        }
        val updated = event.copy(progress = CountUpProgress(days, recording.isChecked,
            if (clearHistory) emptyList() else event.progress.history))
        if (updated == event) { finish(); return }
        saving = true
        val mutations = CountdownMutations(applicationContext)
        CountdownIo.submit({ mutations.save(EventRevision.of(event), event, updated) }) { result ->
            if (!isDestroyed && !isFinishing) {
                saving = false
                when (result.getOrNull()) {
                    CountdownMutationResult.APPLIED -> finish()
                    CountdownMutationResult.CONFLICT -> failAndClose()
                    null -> Toast.makeText(this, R.string.progress_save_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun failAndClose() {
        Toast.makeText(this, R.string.event_action_stale, Toast.LENGTH_LONG).show()
        finish()
    }

    override fun onResume() { super.onResume(); clock.start(); updateSummary() }
    override fun onPause() { clock.stop(); super.onPause() }
    override fun onSaveInstanceState(outState: Bundle) {
        pending?.let(outState::putAll)
        if (::goal.isInitialized) {
            outState.putString("revision", EventRevision.of(event))
            outState.putString("goal", goal.text.toString())
            outState.putBoolean("recording", recording.isChecked)
            outState.putBoolean("clear", clearHistory)
        }
        super.onSaveInstanceState(outState)
    }
}
