package com.santiagorodriguez.countaway.ui

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import com.santiagorodriguez.countaway.R
import java.text.NumberFormat
import kotlin.math.floor

class GoalRing(context: Context, attrs: AttributeSet) : TextView(context, attrs) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 7f * resources.displayMetrics.density
    }
    private var sweep = 0f
    private var ringAnimator: ValueAnimator? = null
    var progress = 0
        private set
    var max = 1
        private set

    fun bind(completed: Int, total: Int) {
        progress = completed.coerceIn(0, total)
        max = total
        val ratio = progress.toDouble() / total
        val percent = NumberFormat.getPercentInstance(resources.configuration.locales[0])
        text = percent.format(floor(progress * 100.0 / total) / 100)
        setTextColor(context.getColor(if (progress == total) R.color.backup_success else R.color.accent_text))
        val end = (ratio * 360).toFloat()
        ringAnimator?.cancel()
        if (sweep != end && ValueAnimator.areAnimatorsEnabled()) {
            ringAnimator = ValueAnimator.ofFloat(sweep, end).apply {
                duration = 360
                addUpdateListener { sweep = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            sweep = end
            invalidate()
        }
    }

    override fun onDetachedFromWindow() {
        ringAnimator?.end()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val inset = stroke.strokeWidth
        stroke.color = context.getColor(R.color.outline)
        canvas.drawArc(inset, inset, width - inset, height - inset, 0f, 360f, false, stroke)
        stroke.color = currentTextColor
        canvas.drawArc(inset, inset, width - inset, height - inset, -90f, sweep, false, stroke)
        super.onDraw(canvas)
    }
}

internal fun Activity.bindGoalControls(input: EditText) {
    val presets = listOf(R.id.progressPresetWeek to 7, R.id.progressPresetMonth to 30,
        R.id.progressPresetHundred to 100).map { (id, days) ->
        findViewById<Button>(id).apply {
            text = days.toString()
            contentDescription = resources.getQuantityString(R.plurals.progress_days, days, days)
            setOnClickListener { input.setText(days.toString()); input.setSelection(input.length()) }
        }
    }
    val remove = findViewById<View>(R.id.removeGoal)
    remove.setOnClickListener { input.text.clear() }
    fun refresh() {
        remove.visibility = if (input.text.isEmpty()) View.GONE else View.VISIBLE
        presets.forEach { it.isSelected = input.text.toString().toIntOrNull() == it.text.toString().toInt() }
    }
    input.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = refresh()
        override fun afterTextChanged(s: Editable?) {}
    })
    refresh()
}
