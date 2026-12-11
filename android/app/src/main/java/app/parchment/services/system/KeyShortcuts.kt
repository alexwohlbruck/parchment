package app.parchment.services.system

import android.view.KeyEvent

/**
 * Hardware-keyboard shortcuts for whatever is on screen, seen before the focused view. The newest handler is asked first.
 * While a text field takes input, only handlers registered [whileTyping] are asked, and they're told so.
 */
class KeyShortcuts {
    private class Handler(val whileTyping: Boolean, val handle: (KeyEvent, Boolean) -> Boolean)

    private val handlers = mutableListOf<Handler>()

    /** Adds [handler], asked only while no text field takes input, and returns what removes it. */
    fun register(handler: (KeyEvent) -> Boolean): () -> Unit = add(Handler(false) { event, _ -> handler(event) })

    /** Adds [handler], also asked while typing with whether a field takes input, and returns what removes it. */
    fun registerWhileTyping(handler: (event: KeyEvent, typing: Boolean) -> Boolean): () -> Unit = add(Handler(true, handler))

    fun dispatch(event: KeyEvent, typing: Boolean): Boolean =
        handlers.toList().asReversed().any { (!typing || it.whileTyping) && it.handle(event, typing) }

    private fun add(handler: Handler): () -> Unit {
        handlers += handler
        return { handlers -= handler }
    }
}
