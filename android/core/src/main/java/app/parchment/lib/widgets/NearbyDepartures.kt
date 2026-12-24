package app.parchment.lib.widgets

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.transit.alertsFor
import app.parchment.lib.transit.departureInstant
import app.parchment.lib.transit.groupDepartures
import app.parchment.lib.transit.isInEffect
import app.parchment.types.Coordinates
import app.parchment.types.ServiceAlert
import app.parchment.types.TransitDeparture
import app.parchment.types.TransitRoute
import java.net.URLEncoder
import java.text.Normalizer
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** One stop's board from `GET /transit/departures` near a point. */
data class NearbyBoard(
    val name: String,
    val lat: Double,
    val lng: Double,
    val feedId: String? = null,
    /** Metres from the point asked about. */
    val distance: Double? = null,
    val departures: List<TransitDeparture>,
)

/** One line and direction at a nearby station, with its next runs. */
@Serializable
data class NearbyLine(
    val routeKey: String,
    val routeId: String,
    val bullet: WidgetBullet,
    val headsign: String,
    val departuresMs: List<Long>,
    val realtime: Boolean,
    /** An alert about the line is in effect. */
    val alert: Boolean = false,
)

/** A station near the user. */
@Serializable
data class NearbyStation(
    val name: String,
    val lat: Double,
    val lng: Double,
    val feedId: String? = null,
    val distance: Double,
    val lines: List<NearbyLine>,
) {
    val path get() = "/place/location/${URLEncoder.encode(name, Charsets.UTF_8.name()).replace("+", "%20")}/$lat/$lng"
}

/** A fix older than this gives way to the saved stops. */
const val NEARBY_STALE_FIX_MS = 30 * 60_000L

private val lenient = Json { ignoreUnknownKeys = true; coerceInputValues = true }

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.ifEmpty { null }

/** The boards in a `/transit/departures` answer; a run's ISO `departureTime` is read as its absolute time. */
fun nearbyBoards(json: JsonElement): List<NearbyBoard> = (json as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { board ->
    val stop = board["stop"] as? JsonObject ?: return@mapNotNull null
    val lat = (stop["lat"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
    val lng = (stop["lng"] as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
    val departures = (board["departures"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { row ->
        if ((row["cancelled"] as? JsonPrimitive)?.booleanOrNull == true) return@mapNotNull null
        runCatching { lenient.decodeFromJsonElement(TransitDeparture.serializer(), row) }.getOrNull()
            ?.let { it.copy(departureAt = it.departureAt ?: row.str("departureTime")?.takeIf { time -> time.contains('T') }) }
    }
    NearbyBoard(stop.str("name") ?: return@mapNotNull null, lat, lng, stop.str("feedId"), (stop["distance"] as? JsonPrimitive)?.doubleOrNull, departures)
}

/** The name a station's platforms share: case, accents and punctuation aside. */
internal fun foldStationName(name: String) =
    Normalizer.normalize(name.lowercase(), Normalizer.Form.NFD).filter { it.isLetterOrDigit() }

/**
 * The one or two nearest stations to [here], platforms of one station merged by name, each line and direction one row
 * with its next [runs] runs, soonest first.
 */
fun nearbyStations(
    boards: List<NearbyBoard>,
    here: Coordinates,
    nowMs: Long,
    unknownDirection: String,
    maxStations: Int = 2,
    runs: Int = 3,
    bullet: (TransitRoute, Coordinates) -> WidgetBullet,
): List<NearbyStation> {
    val now = Instant.ofEpochMilli(nowMs)
    return boards.groupBy { foldStationName(it.name) }.values.mapNotNull { group ->
        val first = group.first()
        val point = Coordinates(first.lat, first.lng)
        val lines = groupDepartures(group.flatMap { it.departures }, now, unknownDirection).flatMap { route ->
            route.directions.mapNotNull { direction ->
                val upcoming = direction.departures.mapNotNull { board -> departureInstant(board.departure)?.takeIf { it.isAfter(now) }?.let { it to board.departure } }
                val next = upcoming.firstOrNull() ?: return@mapNotNull null
                NearbyLine(route.routeKey, route.route.id, bullet(route.route, point), direction.headsign, upcoming.take(runs).map { it.first.toEpochMilli() }, next.second.realTime == true)
            }
        }.sortedBy { it.departuresMs.first() }
        if (lines.isEmpty()) return@mapNotNull null
        val distance = group.minOf { it.distance ?: distanceMeters(Coordinates(it.lat, it.lng), here) }
        NearbyStation(first.name, first.lat, first.lng, first.feedId, distance, lines)
    }.sortedBy { it.distance }.take(maxStations)
}

/** Lines with an alert in effect marked, by route id. */
fun markAlerts(stations: List<NearbyStation>, alerts: List<ServiceAlert>, nowMs: Long): List<NearbyStation> {
    val live = alerts.filter { isInEffect(it, Instant.ofEpochMilli(nowMs)) }
    return stations.map { station -> station.copy(lines = station.lines.map { it.copy(alert = alertsFor(live, routeId = it.routeId).isNotEmpty()) }) }
}

/** The stations as of a later moment: runs gone by dropped, lines left with none dropped, re-sorted. */
fun nearbyAt(nowMs: Long, stations: List<NearbyStation>): List<NearbyStation> = stations.map { station ->
    station.copy(lines = station.lines.mapNotNull { line -> line.copy(departuresMs = line.departuresMs.filter { it > nowMs }).takeIf { it.departuresMs.isNotEmpty() } }
        .sortedBy { it.departuresMs.first() })
}.filter { it.lines.isNotEmpty() }

/** When to fetch again: once the second run across the stations has left, never within 10 minutes. */
fun nearbyReloadDelayMs(stations: List<NearbyStation>, nowMs: Long): Long? =
    stations.flatMap { station -> station.lines.flatMap { it.departuresMs } }.filter { it > nowMs }.distinct().sorted().getOrNull(1)
        ?.let { (it - nowMs).coerceAtLeast(MIN_DEPARTURES_RELOAD_MS) }
