package app.parchment.types

import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

// The server's Ask contract (`server/src/types/ask.types.ts`), and the web's `AskExchange`, `AskThread` and preferences.

@Serializable
data class AskQuota(val used: Int, val limit: Int, val remaining: Int = 0, val resetsAt: String = "")

sealed interface AskAccess {
    val allowed: Boolean get() = this is Own || this is System

    data object Own : AskAccess

    /** [quota] is null when the server's key has no monthly limit. */
    data class System(val quota: AskQuota?) : AskAccess
    data object NotConfigured : AskAccess
    data object NotPermitted : AskAccess
    data object TurnedOff : AskAccess
    data class QuotaExceeded(val limit: Int, val resetsAt: String) : AskAccess
}

@Serializable
data class AskCitation(val place: Place, val reason: String = "", val reviews: List<AttributedValue<Review>>? = null)

@Serializable
data class AskSource(val url: String, val title: String = "")

@Serializable
data class AskStep(
    val id: String,
    val tool: String = "",
    val label: String = "",
    val detail: String? = null,
    val status: String = RUNNING,
    val found: Int? = null,
) {
    companion object {
        const val RUNNING = "running"
        const val DONE = "done"
        const val FAILED = "failed"
    }
}

@Serializable
data class AskTurn(val role: String, val content: String)

@Serializable
data class AskPoint(val lat: Double, val lng: Double, val name: String? = null)

@Serializable
data class AskEndpoint(
    val lat: Double,
    val lng: Double,
    val name: String? = null,
    val placeId: String? = null,
    /** The user's own position, shown as their current location. */
    val here: Boolean? = null,
    /** A stop's stay, in minutes. */
    val minutes: Int? = null,
)

/** When a proposed trip leaves (`departAfter`) or must arrive (`arriveBy`). */
@Serializable
data class AskTripTime(val mode: String, val at: String)

/** A trip the answer recommends (`trip` event, 19c); [plan] is the planner's answer in `POST /directions/`'s shape. */
@Serializable
data class AskTrip(
    val from: AskEndpoint,
    val to: AskEndpoint,
    val kind: String,
    val stops: List<AskEndpoint>? = null,
    val time: AskTripTime? = null,
    val lines: List<String>? = null,
    val plan: JsonObject? = null,
    val tripIndex: Int? = null,
)

/** Directions' trips for the proposed trip and which one it is. */
sealed interface AskTripPlan {
    data object Planning : AskTripPlan
    data class Planned(val trips: TripsResponse, val tripId: String) : AskTripPlan
    data object Failed : AskTripPlan
}

/** A route or canvas a tool saved to the library. */
data class AskSaved(val id: String, val name: String)

/** One frame of `POST /ask`'s stream, by its `type`. */
sealed interface AskEvent {
    data class Step(val step: AskStep) : AskEvent
    data class Draft(val id: String, val place: Place?) : AskEvent
    data class Reach(val geometry: IsochroneGeometry) : AskEvent
    data class Answer(
        val text: String,
        val places: List<AskCitation>,
        val browse: QueryIntent?,
        val followUps: List<String>?,
        val sources: List<AskSource>?,
    ) : AskEvent
    data class Trip(val trip: AskTrip) : AskEvent
    data class Route(val saved: AskSaved) : AskEvent
    data class Canvas(val saved: AskSaved) : AskEvent
    data class Archived(val kind: String, val id: String, val archived: Boolean) : AskEvent
    data class Error(val message: String) : AskEvent
    data object Done : AskEvent
}

enum class AskStatus { Running, Done, Error }

/** One question and what came back. [drafts] are places a web lookup is still reading, by lookup id, in arrival order. */
data class AskExchange(
    val question: String,
    val startedAt: Long,
    val skill: String? = null,
    val placeId: String? = null,
    val point: AskPoint? = null,
    val id: String = UUID.randomUUID().toString(),
    val steps: List<AskStep> = emptyList(),
    val text: String = "",
    val places: List<AskCitation> = emptyList(),
    val drafts: List<Pair<String, Place>> = emptyList(),
    val reach: IsochroneGeometry? = null,
    val browse: QueryIntent? = null,
    val followUps: List<String>? = null,
    val sources: List<AskSource>? = null,
    val trip: AskTrip? = null,
    /** Null until a trip arrives. */
    val plan: AskTripPlan? = null,
    val route: AskSaved? = null,
    val canvas: AskSaved? = null,
    val finishedAt: Long? = null,
    val status: AskStatus = AskStatus.Running,
    val error: String? = null,
) {
    /** Finished with nothing to show. */
    val isEmpty: Boolean
        get() = status == AskStatus.Done && text.isEmpty() && places.isEmpty() && trip == null && route == null && canvas == null
}

/** Where the user is, sent with each question (`AskWhere`). */
data class AskWhere(
    val lat: Double? = null,
    val lng: Double? = null,
    val here: AskPoint? = null,
    val places: List<AskEndpoint> = emptyList(),
    val units: String? = null,
)

@Serializable
data class AskRequest(
    val question: String,
    val history: List<AskTurn>? = null,
    val skill: String? = null,
    val placeId: String? = null,
    val point: AskPoint? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val here: AskPoint? = null,
    val places: List<AskEndpoint>? = null,
    val units: String? = null,
)

/** The account's `ask` preferences (`ask-preferences.types.ts`). [keepDays] 0 keeps conversations forever. */
data class AskPreferences(
    val enabled: Boolean = true,
    val suggest: Boolean = true,
    val shareLocation: Boolean = true,
    val webSearch: Boolean = true,
    val saveHistory: Boolean = true,
    val keepDays: Int = 30,
)

/** A saved conversation (`AskThread`), kept as its JSON so fields the web adds survive a rewrite. Times are epoch ms. */
data class AskThread(val row: JsonObject) {
    val id: String get() = row.string("id").orEmpty()
    val title: String get() = row.string("title").orEmpty()
    val at: Long get() = (row["at"] as? JsonPrimitive)?.longOrNull ?: 0
    val createdAt: Long get() = (row["createdAt"] as? JsonPrimitive)?.longOrNull ?: at

    /** The last answer, for the list's second line. */
    val snippet: String get() = ((row["exchanges"] as? JsonArray)?.lastOrNull() as? JsonObject)?.string("text").orEmpty()

    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
}
