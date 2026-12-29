package com.santiagorodriguez.countaway.ui

import android.app.AlertDialog
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.Switch
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.LinearLayout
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
import com.santiagorodriguez.countaway.countdown.TimedProgress

internal fun android.app.Activity.bindTimedInfo(timed: Boolean) {
    findViewById<View>(R.id.timedProgressInfo).apply {
        visibility = if (timed) View.VISIBLE else View.GONE
        setOnClickListener {
            val dialog = AlertDialog.Builder(this@bindTimedInfo)
                .setTitle(R.string.timed_info_title)
                .setMessage(R.string.timed_info_body)
                .setPositiveButton(android.R.string.ok, null).show()
            DialogPresentation.polish(dialog)
        }
    }
}

class ProgressActivity : BaseActivity() {
    private lateinit var event: CountdownEvent
    private lateinit var goal: EditText
    private lateinit var recording: Switch
    private lateinit var current: TextView
    private lateinit var details: TextView
    private lateinit var meter: GoalRing
    private lateinit var history: LinearLayout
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
            if (found == null || found.countMode != CountMode.COUNT_UP ||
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
        bindTimedInfo(event.eventTime != null)
        if (event.eventTime != null) {
            clock.setNextPresentationBoundary { it.now.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1).toInstant() }
        }
        InsetUtils.applySystemBarPadding(findViewById(R.id.progressScroll))
        findViewById<TextView>(R.id.progressEventTitle).apply {
            text = EventTransport.preview(event.title)
            val glyph = if (event.date.isAfter(CountdownTime.snapshot().today)) R.drawable.ic_event_calendar
                else EventIconPresentation.drawableRes(event.icon)
            setCompoundDrawablesRelativeWithIntrinsicBounds(glyph, 0, 0, 0)
        }
        current = findViewById(R.id.progressCurrent)
        details = findViewById(R.id.progressDetails)
        meter = findViewById(R.id.progressMeter)
        goal = findViewById<EditText>(R.id.progressGoalInput).apply {
            setText(pending?.getString("goal") ?: event.progress.goalDays?.toString().orEmpty())
        }
        bindGoalControls(goal)
        val config = resources.configuration
        if (config.screenWidthDp < 380 || config.fontScale > 1.2f) {
            findViewById<LinearLayout>(R.id.progressSummary).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER_HORIZONTAL
            }
            meter.layoutParams = (meter.layoutParams as LinearLayout.LayoutParams).apply {
                marginEnd = 0
                bottomMargin = dp(10)
                width = dp((96 * config.fontScale).toInt().coerceIn(96, 196))
                height = width
            }
            current.gravity = android.view.Gravity.CENTER
            details.gravity = android.view.Gravity.CENTER
        }
        recording = findViewById<Switch>(R.id.progressRecording).apply {
            isChecked = pending?.getBoolean("recording") ?: event.progress.recording
        }
        clearHistory = pending?.getBoolean("clear") ?: false
        history = findViewById(R.id.progressHistory)
        updateHistory()
        if (event.progress.history.isNotEmpty()) {
            findViewById<Button>(R.id.progressClear).apply {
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

    private fun durationText(minutes: Long): String {
        val clockText = getString(R.string.timed_duration, minutes / 60 % 24, minutes % 60)
        return if (minutes < 1440) clockText else dayCount(minutes / 1440) + " · " + clockText
    }

    private fun updateTimedSummary() {
        val start = TimedProgress.start(event)
        val now = CountdownTime.snapshot().now.truncatedTo(ChronoUnit.MINUTES)
        val elapsed = ChronoUnit.MINUTES.between(start.toInstant(), now.toInstant())
        current.text = getString(if (elapsed < 0) R.string.progress_future else R.string.progress_elapsed,
            durationText(abs(elapsed)))
        val days = goal.text.toString().toIntOrNull()
        if (days == null || !TimedProgress.validGoal(event.date, event.eventTime, event.eventZone, days)) {
            meter.visibility = View.GONE
            details.visibility = View.GONE
            return
        }
        val total = days * 1440
        val target = start.plusMinutes(total.toLong())
        val left = total - elapsed
        meter.visibility = if (elapsed < 0) View.GONE else View.VISIBLE
        meter.bind(elapsed.coerceIn(0L, total.toLong()).toInt(), total)
        val status = if (left > 0) getString(R.string.progress_left, durationText(left))
            else getString(R.string.progress_reached)
        details.text = getString(R.string.progress_target_date, EventTimeText.agendaDateTime(this, target) + " " + target.zone.id) +
            "\n" + status
        details.visibility = View.VISIBLE
    }

    private fun updateSummary() {
        if (!::goal.isInitialized) return
        if (event.eventTime != null) {
            updateTimedSummary()
            return
        }
        val today = CountdownTime.snapshot().today
        val elapsed = ChronoUnit.DAYS.between(event.date, today)
        val days = goal.text.toString().toIntOrNull()
        val target = days?.takeIf { it in 1..CountUpProgress.MAX_GOAL_DAYS }
            ?.let { event.date.plusDays(it.toLong()) }?.takeIf(CountdownDateDomain::contains)
        current.text = when {
            elapsed < 0 -> getString(R.string.progress_future, dayCount(abs(elapsed)))
            target != null && days != null -> resources.getQuantityString(R.plurals.progress_toward_goal, days, elapsed, days)
            else -> getString(R.string.progress_elapsed, dayCount(elapsed))
        }
        if (target == null || days == null) {
            meter.visibility = View.GONE
            details.visibility = View.GONE
            return
        }
        meter.visibility = if (elapsed < 0) View.GONE else View.VISIBLE
        meter.bind(elapsed.toInt(), days)
        val left = ChronoUnit.DAYS.between(today, target)
        val status = if (left > 0) getString(R.string.progress_left, dayCount(left))
            else getString(R.string.progress_reached)
        details.setCompoundDrawablesRelativeWithIntrinsicBounds(
            if (left <= 0) R.drawable.ic_backup_check_circle else 0, 0, 0, 0,
        )
        details.compoundDrawablePadding = dp(6)
        val date = getString(R.string.progress_target_date, dateFormat.format(target))
        details.text = listOf(date, status).joinToString("\n")
        details.visibility = View.VISIBLE
    }

    private fun updateHistory() {
        history.removeAllViews()
        val periods = event.progress.history
        findViewById<Button>(R.id.progressClear).visibility =
            if (clearHistory || periods.isEmpty()) View.GONE else View.VISIBLE
        if (clearHistory || periods.isEmpty()) {
            history.addView(TextView(this).apply {
                setText(R.string.progress_empty)
                setTextColor(getColor(R.color.secondary_text))
                setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_action_reset_today, 0, 0, 0)
                compoundDrawableTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.accent_text))
                compoundDrawablePadding = dp(10)
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, dp(8))
            })
            return
        }
        val durations = periods.map { it.minutes.toInt() }
        val longest = durations.maxOrNull()!!.coerceAtLeast(1)
        periods.forEachIndexed { index, period ->
            val minutes = durations[index]
            val duration = if (period.timed != null) durationText(minutes.toLong()) else dayCount(period.minutes / 1440)
            val best = minutes == longest
            val ink = getColor(if (best) R.color.backup_success else R.color.accent_text)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            row.addView(TextView(this).apply {
                text = if (best) getString(R.string.progress_best) + "  ·  " + duration else duration
                setTextColor(ink)
                textSize = 16f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            row.addView(TextView(this).apply {
                text = period.timed?.let {
                    fun label(at: java.time.OffsetDateTime): String =
                        EventTimeText.agendaDateTime(this@ProgressActivity, at.toZonedDateTime()) +
                            if (it.start.offset == it.end.offset) "" else " ${at.offset}"
                    label(it.start) + " – " + label(it.end)
                } ?: (dateFormat.format(period.start) + " – " + dateFormat.format(period.end))
                setTextColor(getColor(R.color.secondary_text))
                textSize = 13f
            })
            row.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = longest
                progress = minutes
                progressTintList = android.content.res.ColorStateList.valueOf(ink)
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.outline))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(-1, dp(10)))
            val timeline = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(View(this@ProgressActivity).apply {
                    background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = dp(2).toFloat()
                        setColor(ink)
                    }
                }, LinearLayout.LayoutParams(dp(3), -1).apply {
                    marginEnd = dp(12)
                    topMargin = dp(9)
                    bottomMargin = dp(9)
                })
                addView(row, LinearLayout.LayoutParams(0, -2, 1f))
            }
            history.addView(timeline)
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun save() {
        if (saving) return
        val raw = goal.text.toString()
        val days = raw.toIntOrNull()
        if (raw.isNotEmpty() && (days == null || !TimedProgress.validGoal(
                event.date, event.eventTime, event.eventZone, days))) {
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
