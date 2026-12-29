package com.santiagorodriguez.countaway.ui

import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayingAtLeast
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask

/** Observe the real window transition, then inject one touchscreen gesture through Espresso. */
internal fun readyTap(label: String, traceTouch: Boolean = false) = object : ViewAction {
    override fun getConstraints() = isAssignableFrom(View::class.java)
    override fun getDescription() = "Tap $label once in a focused, laid-out window"

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun perform(controller: UiController, view: View) {
        val visible = isDisplayingAtLeast(90)
        val root = view.rootView
        fun state() = "$label root=${System.identityHashCode(root)} attached=${view.isAttachedToWindow} " +
            "windowFocus=${view.hasWindowFocus()} focus=${view.hasFocus()} shown=${view.isShown} " +
            "enabled=${view.isEnabled} pendingLayout=${view.isLayoutRequested}"
        // The tab can be enabled before the new window has submitted its first frame.
        if (traceTouch && Build.VERSION.SDK_INT >= 29 && root.isHardwareAccelerated) {
            val frame = CountDownLatch(1)
            root.viewTreeObserver.registerFrameCommitCallback { frame.countDown() }
            view.invalidate()
            val frameDeadline = SystemClock.uptimeMillis() + 3000L
            while (frame.count != 0L) {
                check(SystemClock.uptimeMillis() < frameDeadline) { "No committed frame: " + state() }
                controller.loopMainThreadForAtLeast(16L)
            }
        }
        val deadline = SystemClock.uptimeMillis() + 3000L
        while (!view.hasWindowFocus() || !view.isEnabled || !view.isLaidOut ||
            (traceTouch && root.isLayoutRequested) || view.isLayoutRequested || !visible.matches(view)) {
            check(view.isAttachedToWindow && SystemClock.uptimeMillis() < deadline) { state() }
            controller.loopMainThreadForAtLeast(16L)
        }
        Log.i("CountAwayDialogTest", "Before " + state())
        // Native dialogs can still move as the keyboard and window insets settle.
        fun bounds(): Rect {
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            return Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
        }
        var target = bounds()
        // An IME transition can leave the button stationary for several frames
        // before the window moves. Require a continuous quiet interval before DOWN.
        var stableSince = SystemClock.uptimeMillis()
        val quietMillis = if (label.startsWith("time-")) 500L else 48L
        while (true) {
            controller.loopMainThreadForAtLeast(16L)
            val current = bounds()
            val stable = current == target && !current.isEmpty && view.isEnabled && view.hasWindowFocus() &&
                !root.isLayoutRequested && !view.isLayoutRequested && visible.matches(view)
            if (!stable) stableSince = SystemClock.uptimeMillis()
            if (stable && SystemClock.uptimeMillis() - stableSince >= quietMillis) break
            check(view.isAttachedToWindow && SystemClock.uptimeMillis() < deadline) {
                "Unstable target $current: " + state()
            }
            target = current
        }
        // Only opt in on buttons with no app touch listener. Never consume or replay input.
        if (!traceTouch) {
            click().perform(controller, view)
            Log.i("CountAwayDialogTest", "After " + state())
            return
        }
        var downs = 0
        var ups = 0
        var cancels = 0
        var duration = -1L
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> downs++
                MotionEvent.ACTION_UP -> {
                    ups++
                    duration = event.eventTime - event.downTime
                }
                MotionEvent.ACTION_CANCEL -> cancels++
            }
            false
        }
        // Synchronize each native dialog input with Android's input dispatcher off the UI
        // thread. A successful batch injection alone does not prove delivery to this window.
        fun confirmDialog() {
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            val gesture = FutureTask<Unit> {
                val start = SystemClock.uptimeMillis()
                fun send(action: Int) {
                    val touch = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action,
                        target.exactCenterX(), target.exactCenterY(), 0)
                    try {
                        touch.source = InputDevice.SOURCE_TOUCHSCREEN
                        check(automation.injectInputEvent(touch, true)) { "Input rejected: $label action=$action" }
                    } finally {
                        touch.recycle()
                    }
                }
                send(MotionEvent.ACTION_DOWN)
                send(MotionEvent.ACTION_UP)
            }
            Thread(gesture, "dialog-input").start()
            val limit = SystemClock.uptimeMillis() + 5000L
            while (!gesture.isDone && SystemClock.uptimeMillis() < limit) {
                controller.loopMainThreadForAtLeast(16L)
            }
            check(gesture.isDone) { "Input timed out: " + state() }
            gesture.get()
        }
        val end = SystemClock.uptimeMillis()
        val start = end - 40L
        fun event(at: Long, action: Int) = MotionEvent.obtain(start, at, action,
            target.exactCenterX(), target.exactCenterY(), 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        val down = event(start, MotionEvent.ACTION_DOWN)
        val up = event(end, MotionEvent.ACTION_UP)
        try {
            if (label.startsWith("time-confirm")) confirmDialog()
            else check(controller.injectMotionEventSequence(listOf(down, up))) { "Injection failed: " + state() }
            val deliveryDeadline = SystemClock.uptimeMillis() + 3000L
            while (ups == 0 && cancels == 0 && SystemClock.uptimeMillis() < deliveryDeadline) {
                controller.loopMainThreadForAtLeast(16L)
            }
            controller.loopMainThreadUntilIdle()
        } finally {
            down.recycle()
            up.recycle()
            view.setOnTouchListener(null)
            Log.i("CountAwayDialogTest", "After " + state() +
                " bounds=$target afterBounds=${if (view.isAttachedToWindow) bounds() else null}" +
                " down=$downs up=$ups cancel=$cancels durationMs=$duration selected=${view.isSelected}")
        }
        check(downs == 1 && ups == 1 && cancels == 0) {
            "$label incomplete tap: down=$downs up=$ups cancel=$cancels"
        }
    }
}
