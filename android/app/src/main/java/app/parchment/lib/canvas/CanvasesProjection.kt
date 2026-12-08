package app.parchment.lib.canvas

import app.parchment.types.SavedCanvas

// The web's lib/canvas/canvas-layers.ts: the layers sheet's Canvases tab, rebuilt on every read so a private name
// never becomes a stored layer row.

const val CANVASES_GROUP_ID = "virtual:canvases"

/** One canvas's row: its switch reads and writes the switched-on list, the same state as the Library's. */
data class CanvasSelectorRow(val canvas: SavedCanvas, val active: Boolean, val count: Int)

/** The master switch, the rows newest first, and the canvases the map draws in activation order. */
data class CanvasesProjection(val groupVisible: Boolean, val rows: List<CanvasSelectorRow>, val visibleIds: List<String>) {
    val total get() = rows.sumOf { it.count }
}

/** How much is behind a canvas's switch: its layers plus its marks. */
fun canvasSize(canvas: SavedCanvas): Int {
    val body = canvas.body ?: return 0
    val open = CanvasBody(body)
    return open.layers.size + open.annotations.size
}

/** Switched on, still there, unarchived and drawable, minus the one in the editor, in activation order. */
fun activeCanvases(canvases: List<SavedCanvas>, activeIds: List<String>, editingId: String?): List<SavedCanvas> {
    val byId = canvases.associateBy { it.id }
    return activeIds.filter { it != editingId }.mapNotNull { byId[it] }.filter { it.archivedAt == null && !it.undecryptable }
}

/** Null with no unarchived canvas: an empty folder is worse than none. */
fun buildCanvasesProjection(
    canvases: List<SavedCanvas>,
    activeIds: List<String>,
    editingId: String?,
    groupOverrides: Map<String, Boolean>,
): CanvasesProjection? {
    val live = canvases.filter { it.archivedAt == null }
    if (live.isEmpty()) return null
    val groupVisible = groupOverrides[CANVASES_GROUP_ID] ?: true
    val active = activeIds.toSet()
    val rows = live.sortedByDescending { it.updatedAt }.map { CanvasSelectorRow(it, it.id in active && !it.undecryptable, canvasSize(it)) }
    val visible = if (groupVisible) activeCanvases(live, activeIds, editingId).map { it.id } else emptyList()
    return CanvasesProjection(groupVisible, rows, visible)
}
