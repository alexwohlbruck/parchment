package app.parchment.stores

import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A button on a notice: Undo, Redo, or a change's own action such as View. */
class NoticeAction(val label: String, val run: () -> Unit)

/** One snackbar: a message, Undo or Redo ([step]), an optional second action, or an error. */
class Notice(val message: String, val step: NoticeAction? = null, val action: NoticeAction? = null, val error: Boolean = false) {
    val id = nextId++

    private companion object {
        var nextId = 0L
    }
}

/** A change that can be taken back; both sides may reach the server. A null [redo] can be undone but not put again. */
class HistoryEntry(val label: String, val undoneLabel: String?, val undo: suspend () -> Unit, val redo: (suspend () -> Unit)?)

/** A view with an undo stack of its own; [allowInInput] lets the keys reach it while a text field has focus. */
class HistoryScope(val undo: () -> Unit, val redo: () -> Unit, val allowInInput: Boolean = false)

/**
 * Port of `history.store.ts`: app-wide undo and redo for changes to the user's library, the newest 50, with the snackbar
 * that offers Undo after a change and Redo after an undo. Views that edit in place claim a scope for the keys.
 */
class HistoryStore(private val scope: CoroutineScope, private val t: (String) -> String) : AccountScoped {
    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice.asStateFlow()

    private val past = ArrayDeque<HistoryEntry>()
    private val future = ArrayDeque<HistoryEntry>()
    private val scopes = mutableListOf<HistoryScope>()
    private var replaying = false

    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    /** Remembers a change and offers Undo beside its own [action]. A [quiet] change shows nothing. Ignored while replaying. */
    fun record(
        label: String,
        undoneLabel: String?,
        undo: suspend () -> Unit,
        redo: (suspend () -> Unit)? = null,
        action: NoticeAction? = null,
        quiet: Boolean = false,
    ) {
        if (replaying) return
        past.addLast(HistoryEntry(label, undoneLabel, undo, redo))
        while (past.size > LIMIT) past.removeFirst()
        future.clear()
        if (!quiet) _notice.value = Notice(label, step = undoAction(), action = action)
    }

    suspend fun undo() = step(redoing = false)

    suspend fun redo() = step(redoing = true)

    /** Routes the keys to [scope] until the returned function runs. */
    fun claim(scope: HistoryScope): () -> Unit {
        scopes += scope
        return { scopes.remove(scope) }
    }

    /** What the undo key does now: the newest scope, else the library. False hands the key back to a focused field. */
    fun undoKey(inTextField: Boolean = false) = key(inTextField, { it.undo() }) { scope.launch { undo() } }

    fun redoKey(inTextField: Boolean = false) = key(inTextField, { it.redo() }) { scope.launch { redo() } }

    fun show(message: String, action: NoticeAction? = null) {
        _notice.value = Notice(message, action = action)
    }

    fun error(message: String) {
        _notice.value = Notice(message, error = true)
    }

    fun dismiss(notice: Notice) {
        if (_notice.value?.id == notice.id) _notice.value = null
    }

    fun clear() {
        past.clear()
        future.clear()
    }

    override suspend fun open(account: AccountSession) {}

    override fun close() = clear()

    private fun key(inTextField: Boolean, scoped: (HistoryScope) -> Unit, library: () -> Unit): Boolean {
        val newest = scopes.lastOrNull()
        if (inTextField && newest?.allowInInput != true) return false
        if (newest != null) scoped(newest) else library()
        return true
    }

    private fun undoAction() = NoticeAction(t("general.undo")) { scope.launch { undo() } }

    private fun redoAction() = NoticeAction(t("general.redo")) { scope.launch { redo() } }

    private suspend fun step(redoing: Boolean) {
        if (replaying) return
        val entry = (if (redoing) future.removeLastOrNull() else past.removeLastOrNull()) ?: return
        replaying = true
        try {
            if (redoing) {
                entry.redo?.invoke()
                past.addLast(entry)
                _notice.value = Notice(entry.label, step = undoAction())
            } else {
                entry.undo()
                if (entry.redo != null) future.addLast(entry)
                _notice.value = Notice(entry.undoneLabel ?: t("history.undone"), step = entry.redo?.let { redoAction() })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error(t(if (redoing) "history.redoFailed" else "history.undoFailed"))
        } finally {
            replaying = false
        }
    }

    companion object {
        const val LIMIT = 50
    }
}
