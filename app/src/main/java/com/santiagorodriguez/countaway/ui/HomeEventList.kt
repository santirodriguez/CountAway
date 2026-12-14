package com.santiagorodriguez.countaway.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.ListView
import com.santiagorodriguez.countaway.model.CountdownEvent
import kotlin.math.abs

/** Keep the hold tied to the event even if a clock update rebinds its row. */
class HomeEventList(context: Context, attrs: AttributeSet) : ListView(context, attrs) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var down: MotionEvent? = null
    private var target: String? = null
    private var consumed = false

    private fun eventAt(position: Int) =
        if (position in 0 until count) getItemAtPosition(position) as? CountdownEvent else null

    private val hold = Runnable {
        val start = down ?: return@Runnable
        val position = pointToPosition(start.x.toInt(), start.y.toInt())
        val row = getChildAt(position - firstVisiblePosition)
        if (eventAt(position)?.id != target || !isEnabled || !hasWindowFocus()) {
            start.action = MotionEvent.ACTION_CANCEL
            cancelChild(start)
            consumed = true
        } else if (row != null && row.isLongClickable) {
            start.action = MotionEvent.ACTION_CANCEL
            cancelChild(start)
            consumed = true
            row.performLongClick()
        }
        clearHold()
    }

    private fun cancelChild(event: MotionEvent) = super.dispatchTouchEvent(event)

    fun clearHold() {
        removeCallbacks(hold)
        down?.recycle()
        down = null
        target = null
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            clearHold()
            consumed = false
            target = eventAt(pointToPosition(event.x.toInt(), event.y.toInt()))?.id
            if (isEnabled && target != null && event.pointerCount == 1) {
                down = MotionEvent.obtain(event)
                postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
        } else if (consumed) {
            return true
        } else {
            down?.let {
                if (event.actionMasked != MotionEvent.ACTION_MOVE || event.pointerCount != 1 ||
                    abs(event.x - it.x) > slop || abs(event.y - it.y) > slop) clearHold()
            }
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        if (!hasWindowFocus) clearHold()
        super.onWindowFocusChanged(hasWindowFocus)
    }

    override fun onDetachedFromWindow() {
        clearHold()
        super.onDetachedFromWindow()
    }
}
