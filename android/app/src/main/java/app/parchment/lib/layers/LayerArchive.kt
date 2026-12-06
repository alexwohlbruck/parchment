package app.parchment.lib.layers

/** [archived] is what the user archived, outermost only: a group stands for its contents. */
data class ArchivePartition(val layers: List<Layer>, val groups: List<LayerGroup>, val archived: List<LibraryItem>)

/** Splits off everything archived, including whatever sits inside an archived group. */
fun partitionArchived(layers: List<Layer>, groups: List<LayerGroup>): ArchivePartition {
    val byId = groups.associateBy { it.id }
    val memo = mutableMapOf<String, Boolean>()

    fun groupArchived(id: String?, seen: MutableSet<String> = mutableSetOf()): Boolean {
        if (id == null) return false
        memo[id]?.let { return it }
        val group = byId[id] ?: return false
        if (!seen.add(id)) return false
        val result = group.archivedAt != null || groupArchived(group.parentGroupId, seen)
        memo[id] = result
        return result
    }

    val archived = mutableListOf<LibraryItem>()
    val keptGroups = groups.filter { group ->
        if (!groupArchived(group.id)) return@filter true
        if (group.archivedAt != null && !groupArchived(group.parentGroupId)) archived += group
        false
    }
    val keptLayers = layers.filter { layer ->
        val inArchivedGroup = groupArchived(layer.groupId)
        if (layer.archivedAt == null && !inArchivedGroup) return@filter true
        if (!inArchivedGroup) archived += layer
        false
    }
    return ArchivePartition(keptLayers, keptGroups, archived)
}
