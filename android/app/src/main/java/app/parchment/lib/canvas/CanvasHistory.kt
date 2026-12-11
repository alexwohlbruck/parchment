package app.parchment.lib.canvas

import kotlinx.serialization.json.JsonObject

// The web's composables/canvas/useCanvasHistory.ts, over the body and the shape being drawn.

private const val IDLE_MS = 250L
private const val LIMIT = 100

/** The half-drawn shape: the armed tool and what's been placed for it. */
data class DrawingState(
    val tool: String? = null,
    val positions: List<Position> = emptyList(),
    val routed: JsonObject? = null,
    val isochrone: JsonObject? = null,
)

data class HistorySnapshot(val body: CanvasBody, val drawing: DrawingState)

/**
 * One history for the editor. A step closes [IDLE_MS] after the last change, so a drag is one step and two deliberate
 * taps are two. Bodies compare by identity (they're replaced, never changed), the small drawing state by value.
 */
class CanvasHistory(private val clock: () -> Long = System::currentTimeMillis) {
    private val past = ArrayDeque<HistorySnapshot>()
    private val future = ArrayDeque<HistorySnapshot>()
    private var current: HistorySnapshot? = null
    private var lastChangeAt = 0L

    /** While true (a doodle stroke in progress), nothing is recorded. */
    var busy = false

    /** Bumped on every change, for a UI to observe. */
    var version = 0
        private set

    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    private fun same(a: HistorySnapshot, b: HistorySnapshot) = a.body.json === b.body.json && a.drawing == b.drawing

    fun reset(body: CanvasBody, drawing: DrawingState) {
        past.clear()
        future.clear()
        current = HistorySnapshot(body, drawing)
        lastChangeAt = 0
        version++
    }

    fun record(body: CanvasBody, drawing: DrawingState) {
        if (busy) return
        val next = HistorySnapshot(body, drawing)
        val now = current ?: return reset(body, drawing)
        if (same(next, now)) return
        val at = clock()
        if (!(past.isNotEmpty() && at - lastChangeAt < IDLE_MS)) {
            past.addLast(now)
            while (past.size > LIMIT) past.removeFirst()
        }
        lastChangeAt = at
        current = next
        future.clear()
        version++
    }

    /** Closes the open step, so the next edit starts a new one. */
    fun checkpoint() {
        lastChangeAt = 0
    }

    fun undo(): HistorySnapshot? {
        checkpoint()
        val previous = past.removeLastOrNull() ?: return null
        current?.let(future::addLast)
        current = previous
        version++
        return previous
    }

    fun redo(): HistorySnapshot? {
        val next = future.removeLastOrNull() ?: return null
        current?.let(past::addLast)
        current = next
        lastChangeAt = 0
        version++
        return next
    }
}
