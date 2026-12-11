package app.parchment.lib.layers

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The web's lib/layers/layer-reorder.ts and layer-search.ts.

/** One owned row's new place, for `PUT /library/layers/reorder`; [groupId] only for layers. */
data class ReorderUpdate(val id: String, val order: Int, val groupId: String? = null, val isLayer: Boolean)

/** A template's new place, for `PUT /library/layers/default-state`. */
data class ReorderStateUpdate(val templateId: String, val type: String, val order: Int, val parentId: String?)

data class ReorderPlan(val userUpdates: List<ReorderUpdate>, val stateUpdates: List<ReorderStateUpdate>)

/** Each sibling in its new order under [parentGroupId]: owned rows go to `reorder`, templates to their state rows. */
fun planReorder(items: List<LibraryItem>, parentGroupId: String?): ReorderPlan {
    val user = mutableListOf<ReorderUpdate>()
    val state = mutableListOf<ReorderStateUpdate>()
    items.forEachIndexed { index, item ->
        if (isVirtualLayerId(item.id)) return@forEachIndexed
        val isLayer = item is Layer
        if (isTemplateId(item.id)) state += ReorderStateUpdate(item.id, if (isLayer) "layer" else "group", index, parentGroupId)
        else user += ReorderUpdate(item.id, index, if (isLayer) parentGroupId else null, isLayer)
    }
    return ReorderPlan(user, state)
}

/** `{ items: [{ id, order, groupId? }] }`; a layer always carries its group, null at the top level. */
fun reorderBody(updates: List<ReorderUpdate>): JsonObject = buildJsonObject {
    put("items", buildJsonArray {
        updates.forEach { u ->
            add(buildJsonObject {
                put("id", u.id)
                put("order", u.order)
                if (u.isLayer) put("groupId", u.groupId?.let(::JsonPrimitive) ?: JsonNull)
            })
        }
    })
}

/** The state patch a template's move writes: its order and its group (layers) or parent group (groups). */
fun ReorderStateUpdate.patch(): JsonObject = buildJsonObject {
    put("order", order)
    put(if (type == "layer") "groupId" else "parentGroupId", parentId?.let(::JsonPrimitive) ?: JsonNull)
}

fun matchesQuery(name: String, query: String) = name.lowercase().contains(query)

/** A group shows while searching when it, a layer in it, or a group below it matches. */
fun groupSubtreeMatches(node: GroupTreeNode, query: String): Boolean =
    matchesQuery(node.group.name, query) || node.layers.any { matchesQuery(it.name, query) } || node.children.any { groupSubtreeMatches(it, query) }
