package app.parchment.services.layers

import app.parchment.lib.api.ApiClient
import app.parchment.lib.layers.UserLayer
import app.parchment.lib.layers.UserLayerGroup
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The layer templates, the user's state for them, the integrations that decide which show, and the user's own layers
 * and groups (`layer-crud.service.ts`). Template reads return the server's JSON as received, which the caches store.
 */
class LayersService(private val api: ApiClient) {
    /** Public: the server's integrations, plus the user's own when signed in. */
    suspend fun configuredIntegrations(server: String): String = api.send("GET", "integrations/configured", server = server)

    /** Public: signed out, only the imagery templates and their group. */
    suspend fun defaultTemplates(server: String): String = api.send("GET", "library/layers/defaults", server = server)

    suspend fun defaultState(server: String): String = api.send("GET", "library/layers/default-state", server = server)

    suspend fun userLayers(server: String): List<UserLayer> = api.get("library/layers", server)

    suspend fun userGroups(server: String): List<UserLayerGroup> = api.get("library/layers/groups", server)

    /** `PUT /library/layers/default-state { templateId, type, ...patch }`. */
    suspend fun patchDefaultState(server: String, templateId: String, type: String, patch: JsonObject) {
        api.send("PUT", "library/layers/default-state", JsonObject(mapOf("templateId" to JsonPrimitive(templateId), "type" to JsonPrimitive(type)) + patch).toString(), server)
    }

    suspend fun updateLayer(server: String, id: String, patch: JsonObject): UserLayer = api.put("library/layers/$id", patch.toString(), server)

    suspend fun createLayer(server: String, fields: JsonObject): UserLayer = api.post("library/layers", fields.toString(), server)

    suspend fun deleteLayer(server: String, id: String) {
        api.send("DELETE", "library/layers/$id", server = server)
    }

    suspend fun createGroup(server: String, fields: JsonObject): UserLayerGroup = api.post("library/layers/groups", fields.toString(), server)

    suspend fun updateGroup(server: String, id: String, patch: JsonObject): UserLayerGroup = api.put("library/layers/groups/$id", patch.toString(), server)

    suspend fun deleteGroup(server: String, id: String) {
        api.send("DELETE", "library/layers/groups/$id", server = server)
    }

    suspend fun reorder(server: String, body: JsonObject) {
        api.send("PUT", "library/layers/reorder", body.toString(), server)
    }

    suspend fun moveLayer(server: String, id: String, targetGroupId: String?, targetOrder: Int) {
        api.send("PUT", "library/layers/$id/move", buildJsonObject {
            put("targetGroupId", targetGroupId.json())
            put("targetOrder", targetOrder)
        }.toString(), server)
    }

    suspend fun moveGroup(server: String, id: String, targetParentGroupId: String?, targetOrder: Int) {
        api.send("PUT", "library/layers/groups/$id/move", buildJsonObject {
            put("targetOrder", targetOrder)
            put("targetParentGroupId", targetParentGroupId.json())
        }.toString(), server)
    }

    private fun String?.json(): JsonElement = this?.let(::JsonPrimitive) ?: JsonNull
}
