package com.santiagorodriguez.countaway.ui

import android.app.AlertDialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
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
    private lateinit var current: TextView
    private lateinit var details: TextView
    private lateinit var meter: ProgressBar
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
        setContentView(R.layout.activity_progress)
        InsetUtils.applySystemBarPadding(findViewById(R.id.progressScroll))
        findViewById<TextView>(R.id.progressEventTitle).text = EventTransport.preview(event.title)
        current = findViewById(R.id.progressCurrent)
        details = findViewById(R.id.progressDetails)
        meter = findViewById(R.id.progressMeter)
        goal = findViewById<EditText>(R.id.progressGoalInput).apply {
            setText(pending?.getString("goal") ?: event.progress.goalDays?.toString().orEmpty())
        }
        for ((id, days) in listOf(
            R.id.progressPresetWeek to 7,
            R.id.progressPresetMonth to 30,
            R.id.progressPresetHundred to 100,
        )) {
            findViewById<Button>(id).apply {
                text = days.toString()
                contentDescription = dayCount(days.toLong())
                setOnClickListener { goal.setText(days.toString()) }
            }
        }
        recording = findViewById<CheckBox>(R.id.progressRecording).apply {
            isChecked = pending?.getBoolean("recording") ?: event.progress.recording
        }
        clearHistory = pending?.getBoolean("clear") ?: false
        history = findViewById(R.id.progressHistory)
        updateHistory()
        if (event.progress.history.isNotEmpty()) {
            findViewById<Button>(R.id.progressClear).apply {
                visibility = View.VISIBLE
                setOnClickListener {
                    AlertDialog.Builder(this@ProgressActivity).setMessage(R.string.progress_clear_warning)
                        .setNegativeButton(R.string.action_cancel, null)
                        .setPositiveButton(R.string.progress_clear) { _, _ ->
                            clearHistory = true
                            updateHistory()
                        }.show()
                }
            }
        }
        findViewById<Button>(R.id.progressSave).setOnClickListener { save() }
        findViewById<Button>(R.id.progressCancel).setOnClickListener { finish() }
        goal.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = updateSummary()
            override fun afterTextChanged(s: Editable?) {}
        })
        updateSummary()
    }

    private fun dayCount(days: Long) =
        resources.getQuantityString(R.plurals.progress_days, days.toInt(), days)

    private fun updateSummary() {
        if (!::goal.isInitialized) return
        val today = CountdownTime.snapshot().today
        val elapsed = ChronoUnit.DAYS.between(event.date, today)
        val days = goal.text.toString().toIntOrNull()
        val target = days?.takeIf { it in 1..CountUpProgress.MAX_GOAL_DAYS }
            ?.let { event.date.plusDays(it.toLong()) }?.takeIf(CountdownDateDomain::contains)
        current.text = when {
            elapsed < 0 -> getString(R.string.progress_future, dayCount(abs(elapsed)))
            target != null && days != null -> getString(R.string.progress_toward_goal, elapsed, days)
            else -> getString(R.string.progress_elapsed, dayCount(elapsed))
        }
        if (target == null || days == null) {
            meter.visibility = View.GONE
            details.visibility = View.GONE
            return
        }
        meter.max = days
        meter.progress = elapsed.coerceIn(0L, days.toLong()).toInt()
        meter.visibility = View.VISIBLE
        val left = ChronoUnit.DAYS.between(today, target)
        val status = if (left > 0) getString(R.string.progress_left, dayCount(left))
            else getString(R.string.progress_reached)
        val date = getString(R.string.progress_target_date, dateFormat.format(target))
        details.text = listOf(date, status).joinToString(" · ")
        details.visibility = View.VISIBLE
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
