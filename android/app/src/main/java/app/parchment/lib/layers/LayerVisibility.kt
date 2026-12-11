package app.parchment.lib.layers

/** The overrides a group switch writes: the group, every descendant group, and every layer inside them. */
data class GroupVisibilityChange(val groupIds: Set<String>, val layerIds: List<String>)

/** As the web's `toggleLayerGroupVisibility` cascades. */
fun groupVisibilityChange(groupId: String, library: LayerLibrary): GroupVisibilityChange {
    val affected = linkedSetOf(groupId)
    fun collect(parentId: String) {
        for (group in library.groups) {
            if (group.parentGroupId == parentId && affected.add(group.id)) collect(group.id)
        }
    }
    collect(groupId)
    return GroupVisibilityChange(affected, library.layers.filter { it.groupId in affected }.map { it.id })
}

/** Each `layer-groups.json` basemap group, on while any visible group in the library draws with it. */
fun basemapGroupVisibility(library: LayerLibrary): Map<String, Boolean> =
    library.groups.mapNotNull { group -> group.basemapGroup?.let { it to group.visible } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, visible) -> visible.any { it } }
