package app.parchment.types

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// Mirrors server/src/types/offline-package.types.ts: the per-area packages that answer search, departures and
// directions with no connection.

const val OFFLINE_PACKAGE_VERSION = 1

@Serializable
data class PackagePlace(
    val id: String,
    val name: String,
    val category: String? = null,
    val lng: Double,
    val lat: Double,
    val address: Address? = null,
    val hours: String? = null,
    val phone: String? = null,
    val website: String? = null,
    val transit: Transit? = null,
    val placeType: String? = null,
    val icon: String? = null,
    val iconPack: String? = null,
) {
    @Serializable
    data class Address(
        val housenumber: String? = null,
        val street: String? = null,
        val unit: String? = null,
        val city: String? = null,
        val state: String? = null,
        val postcode: String? = null,
    )

    @Serializable
    data class TransitRoute(val shortName: String, val color: String? = null, val type: Int)

    @Serializable
    data class Transit(val feedId: String, val stopId: String, val routes: List<TransitRoute> = emptyList())
}

@Serializable
data class PlacesPackage(val version: Int, val places: List<PackagePlace> = emptyList())

@Serializable
data class TimetablePackage(
    val version: Int,
    val bounds: List<Double> = emptyList(),
    val startDate: String = "",
    val days: Int = 0,
    val feeds: List<Feed> = emptyList(),
    val stops: List<Stop> = emptyList(),
    val routes: List<Route> = emptyList(),
    val patterns: List<Pattern> = emptyList(),
    val trips: List<Trip> = emptyList(),
    val transfers: List<List<Int>> = emptyList(),
) {
    @Serializable
    data class Feed(val id: String, val timezone: String)

    @Serializable
    data class Stop(val feed: Int, val stopId: String, val name: String, val lng: Double, val lat: Double, val parent: Int? = null)

    @Serializable
    data class Route(
        val feed: Int,
        val routeId: String,
        val shortName: String = "",
        val longName: String = "",
        val type: Int,
        val color: String? = null,
        val textColor: String? = null,
        val agency: String? = null,
    )

    @Serializable
    data class Pattern(val route: Int, val headsign: String = "", val directionId: Int? = null, val stops: List<Int>)

    @Serializable
    data class Trip(val pattern: Int, val tripId: String, val days: Long, val times: List<Int>)
}

@Serializable
data class StreetsPackage(
    val version: Int,
    val bounds: List<Double> = emptyList(),
    val nodes: List<Long> = emptyList(),
    val edges: List<Long> = emptyList(),
    val shapes: List<Long> = emptyList(),
    val names: List<String> = emptyList(),
    /** `driving` for a route corridor; absent for a saved area's walk and bike graph. */
    val profile: String? = null,
    /** Flat records of [StreetFlags.RESTRICTION_STRIDE]: from edge, to edge, kind (0 no, 1 only). */
    val restrictions: List<Int> = emptyList(),
    val structures: List<JsonObject>? = null,
)

object StreetFlags {
    const val FOOT = 1
    const val BIKE = 2
    const val BIKE_FORWARD_ONLY = 4
    const val BIKE_BACKWARD_ONLY = 8
    const val STEPS = 16
    const val BIKE_LANE = 32
    const val CAR_FREE = 64
    const val BUSY = 128
    const val CAR = 256
    const val CAR_FORWARD_ONLY = 512
    const val CAR_BACKWARD_ONLY = 1024
    const val ROAD_CLASS_SHIFT = 11
    const val ROAD_CLASS_MASK = 0xF
    const val MAXSPEED_SHIFT = 15
    const val MAXSPEED_MASK = 0xFF
    const val EDGE_STRIDE = 6
    const val RESTRICTION_STRIDE = 3
    const val RESTRICTION_NO = 0
    const val RESTRICTION_ONLY = 1
}

/** `STREET_FLAGS` road classes, in bits 11–14 of a driving edge's flags. */
object RoadClass {
    const val OTHER = 0
    const val MOTORWAY = 1
    const val TRUNK = 2
    const val PRIMARY = 3
    const val SECONDARY = 4
    const val TERTIARY = 5
    const val UNCLASSIFIED = 6
    const val RESIDENTIAL = 7
    const val LIVING_STREET = 8
    const val SERVICE = 9
    const val LINK = 10
}
