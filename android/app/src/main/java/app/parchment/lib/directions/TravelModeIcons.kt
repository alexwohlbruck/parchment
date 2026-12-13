package app.parchment.lib.directions

// The web's components/directions/travel-mode-icons.ts as Lucide names, which draw through the Lucide font.

/** The mode picker's icons. */
val MODE_ICONS = mapOf(
    "multi" to "Shuffle",
    "walking" to "Footprints",
    "biking" to "Bike",
    "transit" to "Train",
    "driving" to "CarFront",
    "rideshare" to "CarTaxiFront",
)

private val TRANSIT_ROUTE_TYPE_ICONS = mapOf(
    "rail" to "TrainFront",
    "subway" to "TrainFrontTunnel",
    "tram" to "TramFront",
    "bus" to "BusFront",
    "trolleybus" to "BusFront",
    "ferry" to "Ship",
    "cable_tram" to "CableCar",
    "aerial_lift" to "CableCar",
    "funicular" to "CableCar",
    "monorail" to "TrainFront",
)

private val SEGMENT_MODE_ICONS = mapOf(
    "walking" to "Footprints",
    "driving" to "CarFront",
    "cycling" to "Bike",
    "biking" to "Bike",
    "bikeshare" to "SquareParking",
    "transit" to "TrainFront",
    "motorcycle" to "CarFront",
    "truck" to "Truck",
    "rideshare" to "CarTaxiFront",
    "flight" to "Plane",
    "unknown" to "Route",
)

fun getModeIcon(mode: String): String = SEGMENT_MODE_ICONS[mode] ?: "Footprints"

/** A transit segment's icon by its route type; any other segment's by its mode. */
fun getSegmentIcon(mode: String, routeType: String? = null): String =
    if (mode == "transit") TRANSIT_ROUTE_TYPE_ICONS[routeType] ?: "TrainFront" else getModeIcon(mode)

/** A trip type's icon: its main transit vehicle, or its mode. */
fun getTripTypeIcon(segments: List<TripTypeSegment>): String {
    val type = tripType(segments)
    if (type.iconMode != "transit") return getModeIcon(type.iconMode)
    return getSegmentIcon("transit", longestTransitSegment(segments)?.routeType)
}

/** A live vehicle's glyph by its GTFS `route_type` (`getGtfsVehicleIcon`). */
fun gtfsVehicleIcon(routeType: Int?): String = when (routeType) {
    0 -> "TramFront"
    1, 2 -> "TrainFront"
    4 -> "Ship"
    else -> "BusFront"
}
