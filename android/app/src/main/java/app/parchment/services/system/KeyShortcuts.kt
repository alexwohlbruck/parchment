package app.parchment.services.system

import android.view.KeyEvent

/**
 * Hardware-keyboard shortcuts for whatever is on screen, seen before the focused view. The newest handler is asked first;
 * the activity skips them all while a text field is taking input.
 */
class KeyShortcuts {
    private val handlers = mutableListOf<(KeyEvent) -> Boolean>()

    /** Adds [handler] and returns what removes it. */
    fun register(handler: (KeyEvent) -> Boolean): () -> Unit {
        handlers += handler
        return { handlers -= handler }
    }

    fun dispatch(event: KeyEvent): Boolean = handlers.asReversed().any { it(event) }
}
