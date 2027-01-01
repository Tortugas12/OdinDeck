package dev.odindeck.launcher.ui.input

import android.os.SystemClock
import android.view.KeyEvent

/**
 * Holds back buttons that arrive while a dialog is still opening. Until its window has the focus, they reach the
 * screen behind it: they would act on something the user no longer looks at, or close the dialog before Android has
 * finished showing it, which can block the app for seconds.
 */
class OpeningDialogGate(
    private val now: () -> Long = SystemClock::uptimeMillis,
) {
    private val openingSince = mutableMapOf<Any, Long>()
    private val heldKeys = mutableSetOf<Int>()

    fun onOpening(dialog: Any) {
        openingSince[dialog] = now()
    }

    fun onReady(dialog: Any) {
        openingSince.remove(dialog)
    }

    /** True if the screen behind must not see this key. A key it saw going down may always come up again. */
    fun holdsBack(
        keyCode: Int,
        action: Int,
        repeatCount: Int = 0,
    ): Boolean {
        if (action == KeyEvent.ACTION_UP) return heldKeys.remove(keyCode)
        if (keyCode in heldKeys && repeatCount > 0) return true
        heldKeys -= keyCode
        // A dialog on another display may never get the focus, so do not wait for ever.
        val isOpening = openingSince.values.any { now() - it < MAX_WAIT_MS }
        if (isOpening && repeatCount == 0) heldKeys += keyCode
        return isOpening
    }

    companion object {
        const val MAX_WAIT_MS = 1_500L

        /** One for the app: a dialog belongs to whichever screen opened it. */
        val shared = OpeningDialogGate()
    }
}
