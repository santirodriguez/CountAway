package com.santiagorodriguez.countaway.ui

import java.time.LocalTime

/** Validate before native focus changes can overwrite the selected time. */
internal object TimePickerCommitPolicy {
    fun parseMinute(input: String): Int? {
        if (input.length !in 1..2 || input.any { Character.digit(it, 10) < 0 }) return null
        val minute = input.fold(0) { value, digit -> value * 10 + Character.digit(digit, 10) }
        return minute.takeIf { it in 0..59 }
    }

    fun canAccept(
        proposed: LocalTime,
        starting: LocalTime,
        initiallyValid: Boolean,
        validBeforeFocusLoss: Boolean,
        validAfterFocusLoss: Boolean,
        textEdited: Boolean,
    ): Boolean {
        // Reject an invalid edited field, even if native focus loss restores
        // a previously valid hour underneath the dialog.
        if (textEdited && !validAfterFocusLoss) return false
        return validBeforeFocusLoss ||
            (initiallyValid && !textEdited && proposed == starting)
    }
}
