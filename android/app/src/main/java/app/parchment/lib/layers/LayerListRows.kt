package app.parchment.lib.layers

// The Layers tab's tree as the rows a lazy list draws, and where a dragged row lands (`LayerList` / `LayerGroupItem`).

/** One visible row: an item at [depth] under [parentId] (null at the top level). */
data class LayerListRow(val item: LibraryItem, val depth: Int, val parentId: String?) {
    val key: String get() = item.id
}

/** A group's children as the web mixes them: its layers and its subgroups, by order. Sub-layers stay with their parent. */
fun groupChildren(node: GroupTreeNode): List<Pair<LibraryItem, GroupTreeNode?>> =
    (node.layers.filterNot { it.isSubLayer }.map { it to null } + node.children.map { it.group to it }).sortedBy { it.first.order }

/**
 * The rows to draw: top-level items by order, each expanded group followed by its children. While [query] is set,
 * rows that don't match are left out and every group is open. [collapsed] hides one group's children, for the drag.
 */
fun layerListRows(library: LayerLibrary, expanded: Set<String>, query: String = "", collapsed: String? = null): List<LayerListRow> {
    val searching = query.isNotEmpty()
    val rows = mutableListOf<LayerListRow>()
    fun matches(item: LibraryItem, node: GroupTreeNode?) = !searching || if (node != null) groupSubtreeMatches(node, query) else matchesQuery(item.name, query)

    fun addGroup(node: GroupTreeNode, depth: Int, parentId: String?) {
        if (!matches(node.group, node)) return
        rows += LayerListRow(node.group, depth, parentId)
        if (node.id == collapsed || !(searching || node.id in expanded)) return
        for ((item, child) in groupChildren(node)) {
            if (child != null) addGroup(child, depth + 1, node.id)
            else if (matches(item, null)) rows += LayerListRow(item, depth + 1, node.id)
        }
    }

    for (item in library.mainItems) {
        if (isVirtualLayerId(item.id)) continue
        val node = (item as? LayerGroup)?.let { findGroupNode(it.id, library.tree) }
        if (node != null) addGroup(node, 0, null) else if (matches(item, null)) rows += LayerListRow(item, 0, null)
    }
    return rows
}

/** Where a row dropped at [index] of [rows] belongs: its new parent and its siblings there, in order, itself included. */
data class LayerDrop(val parentId: String?, val siblings: List<LibraryItem>) {
    fun indexOf(id: String) = siblings.indexOfFirst { it.id == id }
}

/**
 * The row above decides: an open group takes it as its first child; anything else makes it that row's sibling.
 * The top of the list is the top level.
 */
fun resolveLayerDrop(rows: List<LayerListRow>, index: Int, expanded: Set<String>): LayerDrop {
    val dragged = rows[index]
    val above = rows.getOrNull(index - 1)
    val parentId = when {
        above == null -> null
        above.item is LayerGroup && above.item.id in expanded -> above.item.id
        else -> above.parentId
    }
    val siblings = rows.filterIndexed { i, row -> i == index || (row.parentId == parentId && row.key != dragged.key) }.map { it.item }
    return LayerDrop(parentId, siblings)
}
