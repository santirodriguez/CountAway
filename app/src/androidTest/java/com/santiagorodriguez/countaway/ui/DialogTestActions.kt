package com.santiagorodriguez.countaway.ui

import android.os.SystemClock
import android.util.Log
import android.view.View
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayingAtLeast

/** Observe the real window transition, then inject exactly one Espresso click. */
internal fun readyTap(label: String) = object : ViewAction {
    override fun getConstraints() = isAssignableFrom(View::class.java)
    override fun getDescription() = "Tap $label once in a focused, laid-out window"

    override fun perform(controller: UiController, view: View) {
        val visible = isDisplayingAtLeast(90)
        val root = view.rootView
        fun state() = "$label root=${System.identityHashCode(root)} attached=${view.isAttachedToWindow} " +
            "windowFocus=${view.hasWindowFocus()} focus=${view.hasFocus()} shown=${view.isShown} " +
            "enabled=${view.isEnabled} pendingLayout=${view.isLayoutRequested}"
        val deadline = SystemClock.uptimeMillis() + 3000L
        while (!view.hasWindowFocus() || !view.isEnabled || !view.isLaidOut ||
            view.isLayoutRequested || !visible.matches(view)) {
            check(view.isAttachedToWindow && SystemClock.uptimeMillis() < deadline) { state() }
            controller.loopMainThreadForAtLeast(16L)
        }
        Log.i("CountAwayDialogTest", "Before " + state())
        click().perform(controller, view)
        Log.i("CountAwayDialogTest", "After " + state())
    }
}
