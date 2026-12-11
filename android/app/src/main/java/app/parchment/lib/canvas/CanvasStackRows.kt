package app.parchment.lib.canvas

// The canvas stack as the flat list the panel draws and drags, with the 13f layers list's drop rule.

data class StackRow(val entry: StackEntry, val depth: Int, val parentId: String?) {
    val key: String get() = entry.id
}

/** Rows in draw order; a folded group's contents are left out, and so is [collapsed] (the row being dragged). */
fun stackRows(entries: List<StackEntry>, collapsed: String? = null, depth: Int = 0, parentId: String? = null): List<StackRow> = entries.flatMap { entry ->
    val row = StackRow(entry, depth, parentId)
    if (entry is StackGroup && !entry.group.collapsed && entry.id != collapsed) listOf(row) + stackRows(entry.children, collapsed, depth + 1, entry.id)
    else listOf(row)
}

/** Where the row at [index] of a reordered list lands: inside an open group just above it, else beside the row above. */
fun resolveStackDrop(rows: List<StackRow>, index: Int): Pair<String?, Int> {
    val dragged = rows[index]
    val above = rows.getOrNull(index - 1)
    val parentId = when {
        above == null -> null
        above.entry is StackGroup && !above.entry.group.collapsed && above.key != dragged.key -> above.key
        else -> above.parentId
    }
    val position = rows.filterIndexed { i, row -> i == index || (row.parentId == parentId && row.key != dragged.key) }.indexOfFirst { it.key == dragged.key }
    return parentId to position
}
