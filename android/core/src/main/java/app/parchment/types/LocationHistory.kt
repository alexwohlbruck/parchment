package app.parchment.types

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Mirrors server/src/types/location-history.types.ts. Distances in metres, durations in seconds, times ISO 8601.

@Serializable
data class LocationHistoryStop(
    val id: String,
    val name: String? = null,
    val coordinate: Coordinates,
    val startTime: String,
    val endTime: String,
    val duration: Double,
    val category: String? = null,
    /** The user's saved place the stay was at. */
    val bookmarkId: String? = null,
)

@Serializable
data class LocationHistorySegment(
    val id: String,
    val mode: String,
    val startTime: String,
    val endTime: String,
    val duration: Double,
    val distance: Double,
    val geometry: List<Coordinates> = emptyList(),
    val fromStopId: String? = null,
    val toStopId: String? = null,
    /** Decoded by [LocationHistory.decode], one leg at a time. */
    @Transient val transitLegs: List<LocationHistoryTransitLeg> = emptyList(),
    /** Where a `flight` took off and landed. Decoded by [LocationHistory.decode]. */
    @Transient val flight: LocationHistoryFlight? = null,
)

/** An airport, or the city when no airport is near. */
@Serializable
data class LocationHistoryFlightEnd(
    val name: String,
    /** IATA code, else ICAO; null for a city. */
    val code: String? = null,
)

@Serializable
data class LocationHistoryFlight(val from: LocationHistoryFlightEnd? = null, val to: LocationHistoryFlightEnd? = null)

@Serializable
data class LocationHistoryTransitLine(
    /** Route short name ("R"), else its long name. */
    val name: String,
    /** GTFS hex, without '#'. */
    val color: String? = null,
    val textColor: String? = null,
    val routeType: String? = null,
)

@Serializable
data class LocationHistoryStation(val name: String, val coordinate: Coordinates)

@Serializable
data class LocationHistoryTransitLeg(
    val line: LocationHistoryTransitLine,
    val from: LocationHistoryStation,
    val to: LocationHistoryStation,
    val startTime: String,
    val endTime: String,
    val geometry: List<Coordinates> = emptyList(),
)

sealed interface LocationHistoryEntry {
    val key: String
    val startTime: String

    data class Stop(val stop: LocationHistoryStop) : LocationHistoryEntry {
        override val key get() = "stop:${stop.id}"
        override val startTime get() = stop.startTime
    }

    data class Segment(val segment: LocationHistorySegment) : LocationHistoryEntry {
        override val key get() = "segment:${segment.id}"
        override val startTime get() = segment.startTime
    }
}

@Serializable
data class LocationHistoryDailyStats(
    /** `YYYY-MM-DD`, in the zone the request named. */
    val date: String,
    val distance: Double,
    val duration: Double,
)

data class LocationHistory(val entries: List<LocationHistoryEntry>, val dailyStats: List<LocationHistoryDailyStats>) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

        /** Skips an entry whose `type` isn't known, or that doesn't read, rather than failing the whole range. */
        fun decode(text: String): LocationHistory {
            val root = json.parseToJsonElement(text) as? JsonObject ?: return LocationHistory(emptyList(), emptyList())
            val entries = (root["entries"] as? JsonArray).orEmpty().mapNotNull { element ->
                val type = ((element as? JsonObject)?.get("type") as? JsonPrimitive)?.content
                runCatching {
                    when (type) {
                        "stop" -> LocationHistoryEntry.Stop(json.decodeFromJsonElement(LocationHistoryStop.serializer(), element))
                        "segment" -> LocationHistoryEntry.Segment(segment(element as JsonObject))
                        else -> null
                    }
                }.getOrNull()
            }
            val stats = (root["dailyStats"] as? JsonArray).orEmpty().mapNotNull {
                runCatching { json.decodeFromJsonElement(LocationHistoryDailyStats.serializer(), it) }.getOrNull()
            }
            return LocationHistory(entries, stats)
        }

        /** A leg or flight that doesn't read is dropped; the trip keeps the rest. */
        private fun segment(element: JsonObject): LocationHistorySegment {
            val legs = (element["transitLegs"] as? JsonArray).orEmpty().mapNotNull {
                runCatching { json.decodeFromJsonElement(LocationHistoryTransitLeg.serializer(), it) }.getOrNull()
            }
            val flight = element["flight"]?.let {
                runCatching { json.decodeFromJsonElement(LocationHistoryFlight.serializer(), it) }.getOrNull()
            }
            return json.decodeFromJsonElement(LocationHistorySegment.serializer(), element).copy(transitLegs = legs, flight = flight)
        }
    }
}

@Serializable
data class PlaceVisitSummary(val id: String, val startTime: String, val endTime: String, val duration: Double? = null)

@Serializable
data class PlaceVisitHistory(
    val totalVisits: Int,
    val lastVisit: String? = null,
    val firstVisit: String? = null,
    val totalDuration: Double = 0.0,
    val recentVisits: List<PlaceVisitSummary> = emptyList(),
)
