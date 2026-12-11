package app.parchment.stores.library

import android.util.Log
import app.parchment.lib.layers.Layer
import app.parchment.lib.layers.LayerGroup
import app.parchment.lib.layers.LayerStoreItem
import app.parchment.lib.layers.LibraryItem
import app.parchment.lib.layers.UserLayer
import app.parchment.lib.layers.UserLayerGroup
import app.parchment.lib.layers.applyStatePatch
import app.parchment.lib.layers.buildLayerStoreItems
import app.parchment.lib.layers.collectGroupLayerTemplateIds
import app.parchment.lib.layers.collectGroupSubtree
import app.parchment.lib.layers.isTemplateId
import app.parchment.lib.layers.patch
import app.parchment.lib.layers.planReorder
import app.parchment.lib.layers.reorderBody
import app.parchment.lib.time.isoString
import app.parchment.services.layers.LayersService
import app.parchment.services.system.AppStrings
import app.parchment.stores.HistoryStore
import app.parchment.stores.LayersStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import app.parchment.lib.layers.LayerType
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** What the group form saves (`LayerGroupForm`). */
data class LayerGroupDraft(val name: String, val icon: String?, val visible: Boolean)

/**
 * The Layers tab's edits from the web's layers.store.ts: switches, archive, remove with undo, groups, the layer store
 * and drag reorders. Templates write their sidecar row (`default-state`); the user's own rows write themselves.
 * Writes are optimistic where the web's are, and a failed one reloads the library.
 */
class LayerEditsStore(
    private val layers: LayersStore,
    private val service: LayersService,
    private val history: HistoryStore,
    private val strings: AppStrings,
    private val onImageryCreated: (String) -> Unit = {},
) {
    private val adding = mutableSetOf<String>()

    /** The store catalogue against the current state. */
    fun storeItems(): List<LayerStoreItem> {
        val index = layers.stateRows.associateBy { it.templateId to it.type }
        val integrations = layers.configuredIntegrations
        return buildLayerStoreItems(
            layers.templates.groups, layers.templates.layers,
            { index[it to "group"] }, { index[it to "layer"] },
        ) { it == null || it.lowercase() in integrations }
    }

    /** `showInLayerSelector`: whether the row appears in the layers sheet, not whether it draws. */
    suspend fun setShowInSelector(item: LibraryItem, show: Boolean) = write("switch ${item.id}") { server ->
        if (isTemplateId(item.id)) {
            patchState(server, item.id, typeOf(item), buildJsonObject { put("showInLayerSelector", show) })
        } else if (item is Layer) {
            replaceLayer(service.updateLayer(server, item.id, buildJsonObject { put("showInLayerSelector", show) }))
        } else {
            replaceGroup(service.updateGroup(server, item.id, buildJsonObject { put("showInLayerSelector", show) }))
        }
    }

    suspend fun setArchived(item: LibraryItem, archived: Boolean) {
        val done = write("archive ${item.id}") { server -> applyArchived(server, item, archived) }
        if (!done) return history.error(strings.t("services.archive.error"))
        history.record(
            strings.t(if (archived) "services.archive.archived" else "services.archive.unarchived"),
            strings.t(if (archived) "services.archive.unarchived" else "services.archive.archived"),
            undo = { layers.accountServer?.let { applyArchived(it, item, !archived) } },
            redo = { layers.accountServer?.let { applyArchived(it, item, archived) } },
        )
    }

    private suspend fun applyArchived(server: String, item: LibraryItem, archived: Boolean) {
        if (isTemplateId(item.id)) {
            layers.upsertState(item.id, typeOf(item)) { it.copy(archivedAt = if (archived) isoString(System.currentTimeMillis()) else null) }
            service.patchDefaultState(server, item.id, typeOf(item), buildJsonObject { put("archived", archived) })
        } else if (item is Layer) {
            replaceLayer(service.updateLayer(server, item.id, buildJsonObject { put("archived", archived) }))
        } else {
            replaceGroup(service.updateGroup(server, item.id, buildJsonObject { put("archived", archived) }))
        }
    }

    /** A template is hidden and comes back with Undo; an own layer is deleted and Undo re-creates it from its fields. */
    suspend fun deleteLayer(layer: Layer) {
        val server = layers.accountServer ?: return
        val label = strings.t("history.deleted", mapOf("name" to layer.name))
        val undone = strings.t("history.restored", mapOf("name" to layer.name))
        if (isTemplateId(layer.id)) {
            if (!write("hide ${layer.id}") { patchState(it, layer.id, "layer", buildJsonObject { put("hidden", true) }) }) return
            history.record(
                label, undone,
                undo = { patchState(server, layer.id, "layer", buildJsonObject { put("hidden", false) }) },
                redo = { patchState(server, layer.id, "layer", buildJsonObject { put("hidden", true) }) },
            )
            return
        }
        val owned = layers.userLayers.firstOrNull { it.id == layer.id } ?: return
        if (!write("delete ${layer.id}") { service.deleteLayer(it, layer.id); layers.setUserLayers(layers.userLayers.filterNot { l -> l.id == layer.id }) }) return
        var current = owned.id
        history.record(
            label, undone,
            undo = { service.createLayer(server, newLayerOf(owned)).also { current = it.id }.let { layers.setUserLayers(layers.userLayers + it) } },
            redo = {
                service.deleteLayer(server, current)
                layers.setUserLayers(layers.userLayers.filterNot { it.id == current })
            },
        )
    }

    /** A template group is hidden, after moving the user's own rows inside it to the top; an own group is deleted, ungrouping its layers. */
    suspend fun deleteGroup(group: LayerGroup) {
        write("delete group ${group.id}") { server ->
            if (isTemplateId(group.id)) {
                layers.userLayers.filter { it.groupId == group.id }.forEach { replaceLayer(service.updateLayer(server, it.id, buildJsonObject { put("groupId", JsonNull) })) }
                layers.userGroups.filter { it.parentGroupId == group.id }.forEach { replaceGroup(service.updateGroup(server, it.id, buildJsonObject { put("parentGroupId", JsonNull) })) }
                patchState(server, group.id, "group", buildJsonObject { put("hidden", true) })
            } else {
                service.deleteGroup(server, group.id)
                val removed = descendants(group.id) + group.id
                layers.setUserGroups(layers.userGroups.filterNot { it.id in removed })
                layers.setUserLayers(layers.userLayers.map { if (it.groupId in removed) it.copy(groupId = null) else it })
            }
        }
    }

    /** `POST /library/layers/groups`, after the last top-level item. */
    /** The layer editor's Save: a new layer goes last in the library, and new imagery first in the imagery stack. */
    suspend fun save(fields: JsonObject, existing: UserLayer?): Boolean = write("save layer ${existing?.id ?: "new"}") { server ->
        if (existing != null) return@write replaceLayer(service.updateLayer(server, existing.id, fields))
        val created = service.createLayer(server, JsonObject(fields + mapOf("order" to JsonPrimitive(layers.library.value.layers.size), "groupId" to JsonNull)))
        layers.setUserLayers(layers.userLayers + created)
        if (created.type == LayerType.IMAGERY) onImageryCreated(created.id)
    }

    suspend fun createGroup(draft: LayerGroupDraft): Boolean = write("create group") { server ->
        val order = layers.library.value.mainItems.size
        val created = service.createGroup(server, buildJsonObject {
            put("name", draft.name)
            put("icon", draft.icon?.let(::JsonPrimitive) ?: JsonNull)
            put("showInLayerSelector", draft.visible)
            put("order", order)
        })
        layers.setUserGroups(layers.userGroups + created)
    }

    suspend fun updateGroup(group: LayerGroup, draft: LayerGroupDraft): Boolean = write("edit group ${group.id}") { server ->
        val patch = buildJsonObject {
            put("name", draft.name)
            put("icon", draft.icon?.let(::JsonPrimitive) ?: JsonNull)
            put("showInLayerSelector", draft.visible)
        }
        if (isTemplateId(group.id)) patchState(server, group.id, "group", buildJsonObject { put("showInLayerSelector", draft.visible) })
        else replaceGroup(service.updateGroup(server, group.id, patch))
    }

    /** Adds a bundle (`addStoreItem`): a second tap while it's adding does nothing. */
    suspend fun addStoreItem(item: LayerStoreItem) {
        if (!adding.add(item.templateId)) return
        try {
            val done = write("add ${item.templateId}") { server ->
                if (item.type == "layer") return@write patchState(server, item.templateId, "layer", buildJsonObject { put("hidden", false) })
                val index = layers.stateRows.associateBy { it.templateId to it.type }
                val groupIds = collectGroupSubtree(item.templateId, layers.templates.groups, { index[it to "group"] })
                val layerIds = collectGroupLayerTemplateIds(groupIds, layers.templates.layers) { index[it to "layer"] }
                patchState(server, item.templateId, "group", buildJsonObject { put("hidden", false) })
                val cleared = buildJsonObject { put("hidden", JsonNull) }
                coroutineScope {
                    groupIds.filter { it != item.templateId && index[it to "group"]?.hidden == true }.forEach { launch { patchState(server, it, "group", cleared) } }
                    layerIds.filter { index[it to "layer"]?.hidden == true }.forEach { launch { patchState(server, it, "layer", cleared) } }
                }
            }
            if (done) history.show(strings.t("layers.store.added", mapOf("name" to item.name)))
        } finally {
            adding -= item.templateId
        }
    }

    /** Siblings in their new order under [parentId] (`handleMixedGroupReorder`). */
    suspend fun reorder(parentId: String?, items: List<LibraryItem>) {
        val plan = planReorder(items, parentId)
        layers.setUserLayers(layers.userLayers.map { l -> plan.userUpdates.firstOrNull { it.id == l.id && it.isLayer }?.let { l.copy(order = it.order.toDouble(), groupId = parentId) } ?: l })
        layers.setUserGroups(layers.userGroups.map { g -> plan.userUpdates.firstOrNull { it.id == g.id && !it.isLayer }?.let { g.copy(order = it.order.toDouble(), parentGroupId = parentId) } ?: g })
        write("reorder") { server ->
            coroutineScope {
                if (plan.userUpdates.isNotEmpty()) launch { service.reorder(server, reorderBody(plan.userUpdates)) }
                plan.stateUpdates.forEach { u -> launch { patchState(server, u.templateId, u.type, u.patch()) } }
            }
        }
    }

    /** A row changing group (`handleLayerMove` / `handleGroupMove`). */
    suspend fun move(item: LibraryItem, parentId: String?, index: Int) {
        write("move ${item.id}") { server ->
            val type = typeOf(item)
            val key = if (type == "layer") "groupId" else "parentGroupId"
            if (isTemplateId(item.id)) return@write patchState(server, item.id, type, buildJsonObject {
                put(key, parentId?.let(::JsonPrimitive) ?: JsonNull)
                put("order", index)
            })
            if (item is Layer) {
                layers.setUserLayers(layers.userLayers.map { if (it.id == item.id) it.copy(groupId = parentId, order = index.toDouble()) else it })
                service.moveLayer(server, item.id, parentId, index)
            } else {
                layers.setUserGroups(layers.userGroups.map { if (it.id == item.id) it.copy(parentGroupId = parentId, order = index.toDouble()) else it })
                service.moveGroup(server, item.id, parentId, index)
            }
        }
    }

    /** Moves a grouped layer to the top level, after everything there. */
    suspend fun ungroup(layer: Layer) = move(layer, null, UNGROUP_INDEX)

    private suspend fun patchState(server: String, templateId: String, type: String, patch: JsonObject) {
        layers.upsertState(templateId, type) { row -> applyStatePatch(row, patch) }
        service.patchDefaultState(server, templateId, type, patch)
    }

    /** Runs [block] against the open account's server; a failure reloads the library and returns false. */
    private suspend fun write(what: String, block: suspend (String) -> Unit): Boolean {
        val server = layers.accountServer ?: return false
        return try {
            block(server)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't $what", e)
            layers.refreshSignedIn()
            false
        }
    }

    private fun replaceLayer(layer: UserLayer) = layers.setUserLayers(layers.userLayers.map { if (it.id == layer.id) layer else it })

    private fun replaceGroup(group: UserLayerGroup) = layers.setUserGroups(layers.userGroups.map { if (it.id == group.id) group else it })

    private fun descendants(id: String): Set<String> =
        layers.userGroups.filter { it.parentGroupId == id }.flatMap { descendants(it.id) + it.id }.toSet()

    private companion object {
        const val TAG = "LayerEditsStore"
        const val UNGROUP_INDEX = 999
        val json = Json { encodeDefaults = true }

        fun typeOf(item: LibraryItem) = if (item is Layer) "layer" else "group"

        /** An own layer's fields without its identity, to re-create it (`newLayerOf`). */
        fun newLayerOf(layer: UserLayer): JsonObject =
            JsonObject(json.encodeToJsonElement(UserLayer.serializer(), layer).jsonObject - setOf("id", "userId", "createdAt", "updatedAt", "archivedAt"))
    }
}
