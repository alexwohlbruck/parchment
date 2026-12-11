package app.parchment.lib.dataexport

import app.parchment.types.Bookmark
import app.parchment.types.Collection
import app.parchment.types.CollectionScheme
import app.parchment.types.DecryptedPoint
import app.parchment.types.SavedCanvas
import app.parchment.types.SavedRoute
import app.parchment.types.User
import app.parchment.lib.layers.ConfiguredIntegration
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/data-export/export-documents.ts: the records the app holds turned into the export's shapes, decrypted
// fields kept, ciphertext, share tokens and credentials left out.

/** Something this device couldn't decrypt: `locked` was left out, `nameLocked` was exported without its name. */
data class ExportIssue(val kind: Kind, val id: String, val reason: Reason) {
    enum class Kind(val id: String) { Collection("collection"), Canvas("canvas"), Route("route") }
    enum class Reason(val id: String) { Locked("locked"), NameLocked("nameLocked") }

    fun toJson() = JsonObject(linkedMapOf("kind" to JsonPrimitive(kind.id), "id" to JsonPrimitive(id), "reason" to JsonPrimitive(reason.id)))
}

private fun text(value: String?): JsonElement = value?.let(::JsonPrimitive) ?: JsonNull

private fun strings(values: List<String>) = JsonArray(values.map(::JsonPrimitive))

private fun display(name: String?, description: String?, icon: String?, iconPack: String?, iconColor: String?) = linkedMapOf(
    "name" to text(name), "description" to text(description), "icon" to text(icon), "iconPack" to text(iconPack), "iconColor" to text(iconColor),
)

private fun timestamps(createdAt: String, updatedAt: String, archivedAt: String?) =
    linkedMapOf("createdAt" to JsonPrimitive(createdAt), "updatedAt" to JsonPrimitive(updatedAt), "archivedAt" to text(archivedAt))

/** A private collection's places live with it rather than as bookmarks. */
fun exportCollection(collection: Collection, points: List<DecryptedPoint>? = null): JsonObject {
    val out = linkedMapOf<String, JsonElement>(
        "id" to JsonPrimitive(collection.id),
        "scheme" to JsonPrimitive(collection.scheme),
        "isPublic" to JsonPrimitive(collection.isPublic),
        "resharingPolicy" to text(collection.resharingPolicy),
    )
    out += display(collection.name, collection.description, collection.icon, collection.iconPack, collection.iconColor)
    out += timestamps(collection.createdAt, collection.updatedAt, collection.archivedAt)
    if (collection.isPrivate) out["points"] = JsonArray(points.orEmpty().map(::exportPoint))
    return JsonObject(out)
}

/** The web's `DecryptedPoint`. */
fun exportPoint(point: DecryptedPoint) = JsonObject(
    linkedMapOf(
        "id" to JsonPrimitive(point.id),
        "externalIds" to JsonObject(point.externalIds.mapValues { JsonPrimitive(it.value) }),
        "name" to JsonPrimitive(point.name),
        "address" to text(point.address),
        "lat" to JsonPrimitive(point.lat),
        "lng" to JsonPrimitive(point.lng),
        "icon" to JsonPrimitive(point.icon),
        "iconPack" to JsonPrimitive(point.iconPack),
        "iconColor" to JsonPrimitive(point.iconColor),
        "frequentType" to text(point.frequentType),
        "createdAt" to text(point.createdAt),
        "updatedAt" to text(point.updatedAt?.takeIf { it.isNotEmpty() } ?: point.createdAt),
    ),
)

/** A saved place without its owner; `collectionIds` most recently filed first, kept to [keeping] when given. */
fun exportBookmark(bookmark: Bookmark, keeping: Set<String>? = null): JsonObject {
    val out = linkedMapOf<String, JsonElement>(
        "id" to JsonPrimitive(bookmark.id),
        "externalIds" to JsonObject(bookmark.externalIds.mapValues { JsonPrimitive(it.value) }),
        "name" to JsonPrimitive(bookmark.name),
    )
    bookmark.address?.let { out["address"] = JsonPrimitive(it) }
    out["lat"] = JsonPrimitive(bookmark.lat)
    out["lng"] = JsonPrimitive(bookmark.lng)
    out["icon"] = JsonPrimitive(bookmark.icon)
    out["iconPack"] = JsonPrimitive(bookmark.iconPack)
    out["iconColor"] = JsonPrimitive(bookmark.iconColor)
    bookmark.frequentType?.let { out["frequentType"] = JsonPrimitive(it) }
    out["createdAt"] = JsonPrimitive(bookmark.createdAt)
    out["updatedAt"] = JsonPrimitive(bookmark.updatedAt)
    out["collectionIds"] = strings(bookmark.collectionIds.orEmpty().filter { keeping?.contains(it) ?: true })
    return JsonObject(out)
}

fun exportCanvas(canvas: SavedCanvas, iconPack: String? = null): JsonObject {
    val out = linkedMapOf<String, JsonElement>(
        "id" to JsonPrimitive(canvas.id),
        "scheme" to JsonPrimitive(canvas.scheme),
        "isPublic" to JsonPrimitive(canvas.isPublic),
    )
    out += display(canvas.name, canvas.description, canvas.icon, iconPack, canvas.iconColor)
    out += timestamps(canvas.createdAt, canvas.updatedAt, canvas.archivedAt)
    out["body"] = canvas.body ?: JsonNull
    return JsonObject(out)
}

fun exportRoute(route: SavedRoute, body: JsonObject): JsonObject {
    val out = linkedMapOf<String, JsonElement>(
        "id" to JsonPrimitive(route.id),
        "scheme" to JsonPrimitive(route.scheme),
        "mode" to JsonPrimitive(route.mode),
        "isPublic" to JsonPrimitive(route.isPublic),
    )
    out += display(route.name, route.description, route.icon, route.iconPack, route.iconColor)
    out += timestamps(route.createdAt, route.updatedAt, route.archivedAt)
    out["body"] = body
    return JsonObject(out)
}

fun isCanvasLocked(canvas: SavedCanvas) = canvas.undecryptable || (canvas.isPrivate && canvas.body == null)

/** Needs the user's own key to read: an end-to-end encrypted record, or one with a sealed name. */
fun isPrivateRecord(scheme: String?, metadataEncrypted: String?) = scheme == CollectionScheme.USER_E2EE || metadataEncrypted != null

fun isNameLocked(metadataEncrypted: String?, name: String?) = metadataEncrypted != null && name == null

private val CREDENTIAL_KEY = Regex("secret|token|password|passphrase|api.?key|credential|private.?key|auth", RegexOption.IGNORE_CASE)

/** A config with every credential-like field removed, however deep. */
fun withoutCredentials(value: JsonElement): JsonElement = when (value) {
    is JsonArray -> JsonArray(value.map(::withoutCredentials))
    is JsonObject -> JsonObject(value.filterKeys { !CREDENTIAL_KEY.containsMatchIn(it) }.mapValues { withoutCredentials(it.value) })
    else -> value
}

/** A configured integration; [config] is its sealed config once opened. */
fun exportIntegration(record: ConfiguredIntegration, config: JsonObject? = null) = JsonObject(
    linkedMapOf(
        "id" to text(record.id),
        "integrationId" to JsonPrimitive(record.integrationId),
        "scheme" to text(record.scheme),
        "config" to withoutCredentials(config ?: record.config ?: JsonObject(emptyMap())),
        "capabilities" to JsonArray(record.capabilities.orEmpty().map {
            JsonObject(linkedMapOf("id" to JsonPrimitive(it.id), "active" to JsonPrimitive(it.active == true)))
        }),
    ),
)

fun exportAccount(user: User) = JsonObject(
    linkedMapOf(
        "id" to JsonPrimitive(user.id),
        "email" to JsonPrimitive(user.email),
        "firstName" to text(user.firstName),
        "lastName" to text(user.lastName),
        "alias" to text(user.alias),
        "picture" to text(user.picture),
    ),
)
