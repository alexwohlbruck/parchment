package app.parchment.lib.library

import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.identity.SealedRecordKind
import app.parchment.types.CollectionScheme
import app.parchment.types.RouteBody
import app.parchment.types.RouteStats
import app.parchment.types.SavedRoute
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

// The web's services/library/route-envelope.ts (`hydrateRoute`) and the routes persistence rule (13a).

private val lenient = Json { ignoreUnknownKeys = true; coerceInputValues = true }

/**
 * Opens the metadata envelope (always present) and, for a private route, the body envelope. Either failing leaves
 * its fields empty; a name still missing falls back to `body.name`.
 */
fun hydrateRoute(route: SavedRoute, seed: ByteArray?, userId: String?): SavedRoute {
    var hydrated = route
    if (seed != null && userId != null) {
        route.metadataEncrypted?.let { envelope ->
            runCatching { LibraryCrypto.openRecord(SealedRecordKind.RouteMetadata, envelope, seed, userId, route.id).jsonObject }.getOrNull()?.let {
                hydrated = hydrated.copy(
                    name = it.text("name") ?: hydrated.name,
                    description = it.text("description") ?: hydrated.description,
                    icon = it.text("icon") ?: hydrated.icon,
                    iconPack = it.text("iconPack") ?: hydrated.iconPack,
                    iconColor = it.text("iconColor") ?: hydrated.iconColor,
                )
            }
        }
        if (route.isPrivate) {
            route.bodyEncrypted?.let { envelope ->
                runCatching { LibraryCrypto.openRecord(SealedRecordKind.RouteBody, envelope, seed, userId, route.id).jsonObject }.getOrNull()?.let {
                    hydrated = hydrated.copy(body = it)
                }
            }
        }
    }
    if (hydrated.name.isNullOrEmpty()) hydrated.body?.text("name")?.takeIf { it.isNotEmpty() }?.let { hydrated = hydrated.copy(name = it) }
    return hydrated
}

/** The route as it may be written to disk: a private route's opened body is dropped; the display fields never serialize. */
fun persistableRoute(route: SavedRoute): SavedRoute = if (route.isPrivate) route.copy(body = null) else route

/** The parts of the body this phase reads, or null when there's none or it won't decode. */
fun routeBody(route: SavedRoute): RouteBody? = route.body?.let { runCatching { lenient.decodeFromJsonElement(RouteBody.serializer(), it) }.getOrNull() }

/** The row's distance, else the body's. */
fun routeDistance(route: SavedRoute): Double? = route.distance ?: routeBody(route)?.stats?.distance

/** `body.stats` when present, else the row's columns (`RouteDetail.vue`'s `stats`). */
fun routeStats(route: SavedRoute, body: RouteBody? = routeBody(route)) = body?.stats
    ?: RouteStats(route.distance ?: 0.0, route.duration ?: 0.0, route.elevationGain, route.elevationLoss)

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/**
 * `buildContentPayload`: a shareable route's body and stat columns in the clear; a private one's body sealed by
 * [seal] with the columns nulled, in case the scheme flipped.
 */
fun routeContent(body: JsonObject, scheme: String, seal: () -> String): Map<String, JsonElement> {
    if (scheme == CollectionScheme.USER_E2EE) {
        return mapOf("bodyEncrypted" to JsonPrimitive(seal()), "body" to JsonNull, "distance" to JsonNull, "duration" to JsonNull,
            "elevationGain" to JsonNull, "elevationLoss" to JsonNull)
    }
    val stats = body["stats"] as? JsonObject
    return mapOf("body" to body) + listOf("distance", "duration", "elevationGain", "elevationLoss").associateWith { stats?.get(it) ?: JsonNull }
}
