package app.parchment.lib.ask

import app.parchment.types.AskCitation
import app.parchment.types.AskExchange
import app.parchment.types.AskPoint
import app.parchment.types.AskSaved
import app.parchment.types.AskSource
import app.parchment.types.AskStatus
import app.parchment.types.AskStep
import app.parchment.types.AskThread
import app.parchment.types.AskTrip
import app.parchment.types.AskTripPlan
import app.parchment.types.ContactInfo
import app.parchment.types.Place
import app.parchment.types.QueryIntent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

// Port of the web's lib/ask/ask-threads.ts: conversations as history keeps them, in the web's JSON so both read the same
// `ask-threads` blob.

const val ASK_THREADS_BLOB = "ask-threads"
val ASK_KEEP_DAYS_OPTIONS = listOf(1, 7, 30, 90, 365, 0)
private const val DAY_MS = 86_400_000L

enum class AskThreadGroup(val key: String) { Today("today"), Yesterday("yesterday"), Week("week"), Month("month"), Older("older") }

private val threadJson = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

private fun <T> encode(serializer: KSerializer<T>, value: T?): JsonElement? = value?.let { threadJson.encodeToJsonElement(serializer, it) }

private fun <T> decode(serializer: KSerializer<T>, json: JsonElement?): T? =
    json?.takeIf { it !is JsonNull }?.let { runCatching { threadJson.decodeFromJsonElement(serializer, it) }.getOrNull() }

/** What a place card needs, without reviews, photos and widgets. */
fun compactPlace(place: Place) = Place(
    id = place.id,
    externalIds = place.externalIds,
    name = place.name,
    placeType = place.placeType,
    icon = place.icon,
    geometry = place.geometry,
    address = place.address,
    contactInfo = ContactInfo(phone = place.contactInfo.phone, website = place.contactInfo.website),
    openingHours = place.openingHours,
    ratings = place.ratings,
    summary = place.summary,
    timezone = place.timezone,
    sources = place.sources,
    lastUpdated = place.lastUpdated,
    createdAt = place.createdAt,
)

/** An answered exchange as history keeps it; a trip's plan goes stale, so only its ends are kept. */
fun savedExchange(exchange: AskExchange): JsonObject = buildJsonObject {
    put("question", exchange.question)
    put("text", exchange.text)
    put("status", "done")
    put("steps", encode(ListSerializer(AskStep.serializer()), exchange.steps)!!)
    put("startedAt", exchange.startedAt)
    put("places", JsonArray(exchange.places.map { citation ->
        buildJsonObject {
            put("place", encode(Place.serializer(), compactPlace(citation.place))!!)
            put("reason", citation.reason)
        }
    }))
    exchange.skill?.let { put("skill", it) }
    exchange.placeId?.let { put("placeId", it) }
    encode(AskPoint.serializer(), exchange.point)?.let { put("point", it) }
    encode(QueryIntent.serializer(), exchange.browse)?.let { put("browse", it) }
    exchange.followUps?.let { put("followUps", JsonArray(it.map(::JsonPrimitive))) }
    encode(ListSerializer(AskSource.serializer()), exchange.sources)?.let { put("sources", it) }
    exchange.finishedAt?.let { put("finishedAt", it) }
    exchange.route?.let { route -> put("route", buildJsonObject { put("id", route.id); put("name", route.name) }) }
    exchange.canvas?.let { canvas -> put("canvas", buildJsonObject { put("id", canvas.id); put("name", canvas.name) }) }
    exchange.trip?.let { trip ->
        put("trip", encode(AskTrip.serializer(), trip.copy(plan = null, tripIndex = null))!!)
        put("plan", JsonNull)
    }
}

/** `savedThread`: the answered exchanges, titled by the first question; null with none answered. */
fun savedThread(id: String, createdAt: Long, exchanges: List<AskExchange>, now: Long): AskThread? {
    val answered = exchanges.filter { it.status == AskStatus.Done }
    val first = answered.firstOrNull() ?: return null
    return AskThread(buildJsonObject {
        put("id", id)
        put("title", first.question)
        put("createdAt", createdAt)
        put("at", now)
        put("exchanges", JsonArray(answered.map(::savedExchange)))
    })
}

/** A saved thread's exchanges as the conversation shows them; they never run again. */
fun threadExchanges(thread: AskThread): List<AskExchange> =
    (thread.row["exchanges"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::savedExchangeToExchange) }

private fun savedExchangeToExchange(json: JsonObject): AskExchange? {
    fun string(key: String) = (json[key] as? JsonPrimitive)?.contentOrNull
    fun time(key: String) = (json[key] as? JsonPrimitive)?.longOrNull
    val question = string("question") ?: return null
    val trip = decode(AskTrip.serializer(), json["trip"])
    return AskExchange(
        question = question,
        startedAt = time("startedAt") ?: System.currentTimeMillis(),
        skill = string("skill"),
        placeId = string("placeId"),
        point = decode(AskPoint.serializer(), json["point"]),
        steps = (json["steps"] as? JsonArray).orEmpty().mapNotNull { decode(AskStep.serializer(), it) },
        text = string("text").orEmpty(),
        places = (json["places"] as? JsonArray).orEmpty().mapNotNull { decode(AskCitation.serializer(), it) },
        browse = decode(QueryIntent.serializer(), json["browse"]),
        followUps = decode(ListSerializer(String.serializer()), json["followUps"]),
        sources = decode(ListSerializer(AskSource.serializer()), json["sources"]),
        trip = trip,
        plan = if (trip == null) null else AskTripPlan.Planning,
        route = saved(json["route"]),
        canvas = saved(json["canvas"]),
        finishedAt = time("finishedAt"),
        status = AskStatus.Done,
    )
}

private fun saved(json: JsonElement?): AskSaved? {
    val o = json as? JsonObject ?: return null
    val id = (o["id"] as? JsonPrimitive)?.contentOrNull ?: return null
    return AskSaved(id, (o["name"] as? JsonPrimitive)?.contentOrNull.orEmpty())
}

/** Past the history length; 0 keeps it forever. */
fun isThreadExpired(thread: AskThread, keepDays: Int, now: Long) = keepDays > 0 && now - thread.at > keepDays * DAY_MS

/** `threadGroups`: by how long ago each was last used, in local calendar days, newest first. */
fun threadGroups(threads: List<AskThread>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<AskThreadGroup, List<AskThread>>> {
    val today = LocalDate.ofInstant(Instant.ofEpochMilli(now), zone).atStartOfDay(zone).toInstant().toEpochMilli()
    fun group(at: Long) = when {
        at >= today -> AskThreadGroup.Today
        at >= today - DAY_MS -> AskThreadGroup.Yesterday
        at >= today - 6 * DAY_MS -> AskThreadGroup.Week
        at >= today - 29 * DAY_MS -> AskThreadGroup.Month
        else -> AskThreadGroup.Older
    }
    return threads.sortedByDescending { it.at }.groupBy { group(it.at) }.toList()
}
