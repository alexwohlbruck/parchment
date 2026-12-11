package app.parchment.components.library.canvas.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.parchment.lib.canvas.CanvasBody
import app.parchment.lib.canvas.CanvasHistory
import app.parchment.lib.canvas.DrawingState
import app.parchment.stores.library.BodySave
import app.parchment.stores.library.CanvasesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The header badge: saving or waiting on the debounce, kept on this device for later, or saved. */
enum class SaveStatus { Saving, SavedLocally, Saved }

private const val SAVE_DEBOUNCE_MS = 900L

/**
 * The editor's working copy (`CanvasEditor.vue`'s state): the body, what was last sent, the selection, and autosave.
 * Dirty means [body] isn't the very object last sent, so undoing back to it reads as saved.
 */
@Stable
class CanvasEditorModel(val id: String, initial: CanvasBody, private val store: CanvasesStore, private val scope: CoroutineScope, private val onFailed: () -> Unit) {
    var body by mutableStateOf(initial)
        private set
    private var saved: CanvasBody = initial
    var status by mutableStateOf(SaveStatus.Saved)
        private set
    var selectedId by mutableStateOf<String?>(null)
    var freshId by mutableStateOf<String?>(null)
    var drawing by mutableStateOf(DrawingState())

    /** Each tool's style for the next mark (`useCanvasDrawStyle`), for the editor's lifetime. */
    var styles by mutableStateOf<Map<String, Map<String, kotlinx.serialization.json.JsonElement>>>(emptyMap())
    val history = CanvasHistory()

    /** Mirrors [CanvasHistory.version], so Undo and Redo recompose. */
    var historyVersion by mutableIntStateOf(0)
        private set

    private var pending: Job? = null
    private var inFlight: Job? = null

    init {
        history.reset(initial, DrawingState())
    }

    val dirty get() = body.json !== saved.json

    /** Every edit goes through here: one new body, recorded for undo, saved after the debounce. */
    fun edit(next: CanvasBody) {
        if (next.json === body.json) return
        body = next
        history.record(next, drawing)
        historyVersion = history.version
        schedule()
    }

    /** Puts a body back without recording it, as undo and redo do. */
    fun undo() = history.undo()?.let { restore(it.body, it.drawing) }

    fun redo() = history.redo()?.let { restore(it.body, it.drawing) }

    private fun restore(next: CanvasBody, nextDrawing: DrawingState) {
        body = next
        drawing = nextDrawing
        historyVersion = history.version
        schedule()
    }

    fun setDrawingState(next: DrawingState, record: Boolean = true) {
        drawing = next
        if (record) history.record(body, next)
        historyVersion = history.version
    }

    private fun schedule() {
        if (!dirty) {
            pending?.cancel()
            if (inFlight?.isActive != true) status = SaveStatus.Saved
            return
        }
        status = SaveStatus.Saving
        pending?.cancel()
        pending = scope.launch {
            delay(SAVE_DEBOUNCE_MS)
            save()
        }
    }

    private suspend fun save() {
        inFlight?.join()
        if (!dirty) return
        val sending = body
        var failed = false
        inFlight = scope.launch {
            val result = store.saveBody(id, sending.json)
            if (result == BodySave.Failed) {
                failed = true
                onFailed()
                return@launch
            }
            saved = sending
            status = when {
                dirty -> SaveStatus.Saving
                result == BodySave.SavedLocally -> SaveStatus.SavedLocally
                else -> SaveStatus.Saved
            }
        }
        inFlight?.join()
        if (!failed && dirty && pending?.isActive != true) schedule()
    }

    /** Leaving the editor sends a pending save at once, in [outlive] so it finishes after the editor goes. */
    fun flush(outlive: CoroutineScope) {
        if (!dirty) return
        pending?.cancel()
        val sending = body
        outlive.launch {
            inFlight?.join()
            store.saveBody(id, sending.json)
        }
    }
}

/** What the editor sheet shows: the stack, or a page pushed over it. */
sealed interface EditorPage {
    data object Stack : EditorPage
    data class Mark(val id: String, val focusName: Boolean = false) : EditorPage
    data class LayerSettings(val id: String) : EditorPage
    data class Table(val id: String) : EditorPage
    data class Picker(val kind: String) : EditorPage
    data object Sources : EditorPage

    val depth: Int get() = if (this == Stack) 0 else 1
}
