package app.parchment.lib.canvas

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

// The web's lib/canvas/canvas-stack.ts: `order` interleaves layers and marks by id, bottom first; groups nest.

sealed interface StackEntry {
    val id: String
}

sealed interface StackItem : StackEntry

data class StackLayer(val layer: CanvasLayer) : StackItem {
    override val id get() = layer.id
}

data class StackAnnotation(val annotation: CanvasAnnotation) : StackItem {
    override val id get() = annotation.id
}

data class StackGroup(val group: CanvasGroup, val children: List<StackEntry>) : StackEntry {
    override val id get() = group.id
}

data class DrawnItem(val item: StackItem, val visible: Boolean)

data class GroupOption(val id: String, val name: String, val depth: Int)

/** Bottom first throughout. A body with no `order` reads as every group nobody holds, every layer, then every mark. */
fun canvasStack(body: CanvasBody): List<StackEntry> {
    val layers = body.layers.associateBy { it.id }
    val annotations = body.annotations.associateBy { it.id }
    val groupList = body.groups
    val groups = groupList.associateBy { it.id }
    val placed = mutableSetOf<String>()
    val parentOf = mutableMapOf<String, String>()
    for (group in groupList) for (child in group.children) parentOf.putIfAbsent(child, group.id)

    fun item(id: String): StackItem? {
        if (id in placed) return null
        layers[id]?.let { placed += id; return StackLayer(it) }
        annotations[id]?.let { placed += id; return StackAnnotation(it) }
        return null
    }

    lateinit var entries: (List<String>) -> List<StackEntry>
    fun group(id: String): StackGroup? {
        val group = groups[id] ?: return null
        if (id in placed) return null
        placed += id
        return StackGroup(group, entries(group.children))
    }
    entries = { ids -> ids.mapNotNull { group(it) ?: item(it) } }

    val stack = entries(body.order.orEmpty()).toMutableList()
    for (candidate in groupList) {
        val parent = parentOf[candidate.id]
        if (parent != null && parent in groups) continue
        group(candidate.id)?.let(stack::add)
    }
    for (candidate in groupList) group(candidate.id)?.let(stack::add)
    for (layer in layers.values) item(layer.id)?.let(stack::add)
    for (annotation in annotations.values) item(annotation.id)?.let(stack::add)
    return stack
}

/** Everything that draws, in draw order; a group switched off hides what's in it. */
fun stackDrawOrder(entries: List<StackEntry>, inherited: Boolean = true): List<DrawnItem> = entries.flatMap { entry ->
    when (entry) {
        is StackGroup -> stackDrawOrder(entry.children, inherited && entry.group.visible)
        is StackLayer -> listOf(DrawnItem(entry, inherited && entry.layer.visible))
        is StackAnnotation -> listOf(DrawnItem(entry, inherited))
    }
}

fun groupOptions(entries: List<StackEntry>, depth: Int = 0): List<GroupOption> = entries.flatMap { entry ->
    if (entry is StackGroup) listOf(GroupOption(entry.id, entry.group.name, depth)) + groupOptions(entry.children, depth + 1) else emptyList()
}

private fun descendantGroups(body: CanvasBody, id: String): Set<String> {
    val groups = body.groups.associateBy { it.id }
    val found = mutableSetOf<String>()
    fun walk(groupId: String) {
        for (child in groups[groupId]?.children.orEmpty()) {
            if (child !in groups || child in found) continue
            found += child
            walk(child)
        }
    }
    walk(id)
    return found
}

private fun CanvasBody.withStack(order: List<String>?, groups: List<JsonObject>): CanvasBody {
    var next = json
    if (order != null) next = next.with("order", strings(order))
    next = next.with("groups", JsonArray(groups))
    return CanvasBody(next)
}

private fun JsonObject.withChildren(children: List<String>) = with("children", strings(children))

/** One item moved to one place. A group can't go inside itself or anything it holds. */
fun moveInStack(body: CanvasBody, id: String, groupId: String?, index: Int): CanvasBody {
    if (groupId != null && (groupId == id || groupId in descendantGroups(body, id))) return body
    val order = canvasStack(body).map { it.id }.filter { it != id }.toMutableList()
    val groups = body.groups.map { CanvasGroup(it.json.withChildren(it.children.filter { child -> child != id })) }
    fun into(list: MutableList<String>, at: Int) = list.apply { add(at.coerceIn(0, size), id) }
    if (groupId == null) return body.withStack(into(order, index), groups.map { it.json })
    val target = groups.firstOrNull { it.id == groupId } ?: return body.withStack(into(order, order.size), groups.map { it.json })
    val children = into(target.children.toMutableList(), index)
    return body.withStack(order, groups.map { if (it.id == groupId) it.json.withChildren(children) else it.json })
}

fun appendToStack(body: CanvasBody, id: String): List<String> {
    val order = canvasStack(body).map { it.id }
    return if (id in order) order else order + id
}

fun addToStack(body: CanvasBody, id: String, groupId: String? = null): CanvasBody {
    val group = body.groups.firstOrNull { it.id == groupId } ?: return body.with("order", strings(appendToStack(body, id)))
    return body.withStack(null, body.groups.map { if (it.id == group.id) it.json.withChildren(it.children + id) else it.json })
}

fun removeFromStack(body: CanvasBody, id: String): CanvasBody = body.withStack(
    body.order.orEmpty().filter { it != id },
    body.groups.map { if (id in it.children) it.json.withChildren(it.children.filter { child -> child != id }) else it.json },
)

fun groupContents(body: CanvasBody, groupId: String): List<String> = body.groups.firstOrNull { it.id == groupId }?.children.orEmpty()

fun parentGroupId(body: CanvasBody, id: String): String? = body.groups.firstOrNull { id in it.children }?.id

/** Ungrouping: the folder goes and its contents take its place, in order. */
fun dissolveGroup(body: CanvasBody, id: String): CanvasBody {
    val contents = groupContents(body, id)
    fun splice(list: List<String>) = list.flatMap { if (it == id) contents else listOf(it) }
    return body.withStack(
        splice(body.order ?: canvasStack(body).map { it.id }),
        body.groups.filter { it.id != id }.map { it.json.withChildren(splice(it.children)) },
    )
}

/** The group and every group above it, so selecting something inside opens its folders. */
fun ancestorGroups(body: CanvasBody, id: String): List<String> {
    val chain = mutableListOf<String>()
    var current = parentGroupId(body, id)
    while (current != null && current !in chain) {
        chain += current
        current = parentGroupId(body, current)
    }
    return chain
}
