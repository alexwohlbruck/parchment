package app.parchment.lib.layers

data class GroupTreeNode(val group: LayerGroup, val layers: List<Layer>, val children: List<GroupTreeNode>) {
    val id get() = group.id
}

private fun layersIn(layers: List<Layer>, groupId: String) = layers.filter { it.groupId == groupId }.sortedBy { it.order }

fun buildGroupTree(layers: List<Layer>, groups: List<LayerGroup>): List<GroupTreeNode> {
    fun node(group: LayerGroup): GroupTreeNode = GroupTreeNode(
        group = group,
        layers = layersIn(layers, group.id),
        children = groups.filter { it.parentGroupId == group.id }.sortedBy { it.order }.map(::node),
    )
    return groups.filter { it.parentGroupId == null }.sortedBy { it.order }.map(::node)
}

fun findGroupNode(id: String, tree: List<GroupTreeNode>): GroupTreeNode? {
    for (node in tree) {
        if (node.id == id) return node
        findGroupNode(id, node.children)?.let { return it }
    }
    return null
}

/** Total layers per group including descendants. Cyclic parentage contributes zero rather than recursing forever. */
fun buildGroupLayerCounts(layers: List<Layer>, groups: List<LayerGroup>): Map<String, Int> {
    val direct = layers.mapNotNull { it.groupId }.groupingBy { it }.eachCount()
    val childrenByParent = groups.filter { it.parentGroupId != null }.groupBy({ it.parentGroupId!! }, { it.id })
    val totals = mutableMapOf<String, Int>()
    val inProgress = mutableSetOf<String>()

    fun total(groupId: String): Int {
        totals[groupId]?.let { return it }
        if (!inProgress.add(groupId)) return 0
        val sum = (direct[groupId] ?: 0) + childrenByParent[groupId].orEmpty().sumOf(::total)
        inProgress -= groupId
        totals[groupId] = sum
        return sum
    }

    groups.forEach { total(it.id) }
    return totals
}

/** Top-level layers and groups interleaved by order. */
fun mainReorderableItems(layers: List<Layer>, groups: List<LayerGroup>): List<LibraryItem> =
    (layers.filter { it.groupId == null && !it.isSubLayer } + groups.filter { it.parentGroupId == null })
        .sortedBy { it.order }
