package app.parchment.types

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonObject

// Mirror server/src/schema/routes.schema.ts and the web's types/routes.types.ts. Dates are ISO strings.

object RouteMode {
    const val WALKING = "walking"
    const val CYCLING = "cycling"
    const val DRIVING = "driving"
}

/**
 * A saved route row. [body] is the server's JSON as received, so unknown fields survive; a private route's is
 * filled from `bodyEncrypted` once opened. The display fields are decrypted from `metadataEncrypted` and never sent.
 */
@Serializable
data class SavedRoute(
    val id: String,
    val userId: String = "",
    val mode: String = RouteMode.WALKING,
    val scheme: String = CollectionScheme.SERVER_KEY,
    val isPublic: Boolean = false,
    val publicToken: String? = null,
    val metadataEncrypted: String? = null,
    val body: JsonObject? = null,
    val distance: Double? = null,
    val duration: Double? = null,
    val elevationGain: Double? = null,
    val elevationLoss: Double? = null,
    val bodyEncrypted: String? = null,
    val archivedAt: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
    @Transient val name: String? = null,
    @Transient val description: String? = null,
    @Transient val icon: String? = null,
    @Transient val iconPack: String? = null,
    @Transient val iconColor: String? = null,
) {
    val isPrivate: Boolean get() = scheme == CollectionScheme.USER_E2EE
}

@Serializable
data class RouteWaypoint(val lat: Double, val lng: Double, val name: String? = null, val pathMode: String? = null)

/** Metres and seconds. */
@Serializable
data class RouteStats(val distance: Double = 0.0, val duration: Double = 0.0, val elevationGain: Double? = null, val elevationLoss: Double? = null)

/** What this phase reads of `RouteBody`; the row keeps the rest. */
@Serializable
data class RouteBody(
    val waypoints: List<RouteWaypoint> = emptyList(),
    val geometry: List<List<Double>> = emptyList(),
    val elevation: List<Double>? = null,
    val name: String? = null,
    val pathMode: String? = null,
    val stats: RouteStats? = null,
    /** The engine's legs, each with its `geometry`, `distance`, `edges` and `cues`. */
    val segments: List<JsonObject> = emptyList(),
)
