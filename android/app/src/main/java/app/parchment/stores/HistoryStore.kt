package app.parchment.stores

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A second action on a notice, such as View. */
class NoticeAction(val label: String, val run: () -> Unit)

/** One snackbar: a message, an optional Undo and an optional second action. */
class Notice(val message: String, val undo: (suspend () -> Unit)? = null, val action: NoticeAction? = null, val error: Boolean = false) {
    val id = nextId++

    private companion object {
        var nextId = 0L
    }
}

/**
 * The web's history store and toasts, as the apps show them: the latest change with Undo, or an error.
 * Undo runs the change back and confirms with [Notice]'s undone label, or `history.undoFailed`.
 */
class HistoryStore(private val scope: CoroutineScope, private val undoFailed: () -> String) {
    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice.asStateFlow()

    fun record(label: String, undoneLabel: String, undo: suspend () -> Unit, action: NoticeAction? = null) {
        _notice.value = Notice(label, undo = {
            try {
                undo()
                show(undoneLabel)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Undo failed", e)
                error(undoFailed())
            }
        }, action = action)
    }

    fun show(message: String, action: NoticeAction? = null) {
        _notice.value = Notice(message, action = action)
    }

    fun error(message: String) {
        _notice.value = Notice(message, error = true)
    }

    fun undo(notice: Notice) {
        dismiss(notice)
        notice.undo?.let { scope.launch { it() } }
    }

    fun dismiss(notice: Notice) {
        if (_notice.value?.id == notice.id) _notice.value = null
    }

    private companion object {
        const val TAG = "HistoryStore"
    }
}
