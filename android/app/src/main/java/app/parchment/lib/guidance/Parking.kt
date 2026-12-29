package app.parchment.lib.guidance

import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.TimelineSegment
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The web's lib/guidance/parking.ts, with the server's lib/directions/parking-access.ts it imports.

/**
 * [offerMeters]: close enough to the door that it's time to think about where to leave it. [searchMeters]: how far
 * from the destination a spot is still worth walking from.
 */
enum class ParkedVehicle(val id: String, val presetId: String, val offerMeters: Double, val searchMeters: Double, val rideMode: String) {
    Car("car", "amenity/parking", 1500.0, 600.0, "driving"),
    Bike("bike", "amenity/bicycle_parking", 500.0, 300.0, "cycling"),
}

enum class ParkingKind(val id: String) {
    Aisle("aisle"), Garage("garage"), Underground("underground"), Street("street"), Lot("lot"), Rack("rack"), Lockers("lockers"), Shelter("shelter"),
}

/** [category] is the place category, for the map badge. */
data class ParkingOption(
    val id: String,
    val name: String?,
    val address: String?,
    val kind: ParkingKind,
    val location: Coordinates,
    val walkSeconds: Double,
    val paid: Boolean?,
    val category: String,
)

data class ParkingDestination(val location: Coordinates, val label: String?, val vehicle: ParkedVehicle)

private const val MAX_OPTIONS = 6

/** Streets add this much to the straight line between a lot and the door. */
private const val WALK_DETOUR = 1.3

/** OSM access values that mean the public can't just park there. */
private val NOT_PUBLIC = setOf(
    "private", "no", "permit", "permit_holders", "residents", "resident",
    "employees", "staff", "military", "agricultural", "forestry", "delivery",
)

fun isPublicParking(tags: Map<String, String>?): Boolean =
    listOf("access", "vehicle", "motor_vehicle", "motorcar").none { tags?.get(it)?.lowercase() in NOT_PUBLIC }

fun parkingKind(tags: Map<String, String>?): ParkingKind {
    if (tags?.get("service") == "parking_aisle") return ParkingKind.Aisle
    if (tags?.get("amenity") == "bicycle_parking") return bikeParkingKind(tags)
    return when (tags?.get("parking")) {
        "multi-storey", "rooftop" -> ParkingKind.Garage
        "underground" -> ParkingKind.Underground
        "street_side", "lane", "on_kerb", "half_on_kerb" -> ParkingKind.Street
        else -> ParkingKind.Lot
    }
}

private fun bikeParkingKind(tags: Map<String, String>): ParkingKind = when (tags["bicycle_parking"]) {
    "lockers" -> ParkingKind.Lockers
    "shed", "building" -> ParkingKind.Shelter
    else -> if (tags["covered"] == "yes") ParkingKind.Shelter else ParkingKind.Rack
}

/** The vehicle a rider would park at the end of [segment], if it's theirs to leave anywhere. */
fun parkedVehicle(segment: TimelineSegment?): ParkedVehicle? = when {
    segment?.mode == "driving" -> ParkedVehicle.Car
    (segment?.mode == "cycling" || segment?.mode == "biking") && segment.ownership != "shared" -> ParkedVehicle.Bike
    else -> null
}

private fun paid(tags: Map<String, String>?): Boolean? = when (tags?.get("fee")) {
    "yes" -> true
    "no" -> false
    else -> null
}

/** Public spots within walking distance of [destination], shortest walk first. */
fun parkingOptions(places: List<Place>, destination: Coordinates, vehicle: ParkedVehicle = ParkedVehicle.Car): List<ParkingOption> {
    val walkSpeed = modeProfile("walking").baseSpeed
    return places
        .mapNotNull { place ->
            val center = place.geometry?.value?.center ?: return@mapNotNull null
            if (!isPublicParking(place.tags)) return@mapNotNull null
            val meters = distanceMeters(center, destination)
            if (meters > vehicle.searchMeters) return@mapNotNull null
            ParkingOption(
                id = place.id,
                name = place.name?.value?.ifEmpty { null } ?: place.tags?.get("operator")?.ifEmpty { null },
                address = place.address?.value?.street1?.ifEmpty { null },
                kind = parkingKind(place.tags),
                location = center,
                walkSeconds = meters * WALK_DETOUR / walkSpeed,
                paid = paid(place.tags),
                category = place.icon?.category ?: "default",
            )
        }
        .sortedBy { it.walkSeconds }
        .take(MAX_OPTIONS)
}

/** Only actual mapped service aisles close to the door. Never substitute an arbitrary service road. */
fun parkingAisles(places: List<Place>, destination: Coordinates): List<Place> = places.filter { place ->
    val tags = place.tags
    val at = place.geometry?.value?.center
    tags?.get("highway") == "service" && tags["service"] == "parking_aisle" &&
        isPublicParking(tags) && at != null && distanceMeters(at, destination) <= 200.0
}

/** Where the walk from a spot should lead, while riding segment [index]: the end of the walk that already follows it, or the ride's own end. */
fun parkingDestination(segments: List<TimelineSegment>, index: Int): ParkingDestination? {
    val ride = segments.getOrNull(index)
    val vehicle = parkedVehicle(ride) ?: return null
    val next = segments.getOrNull(index + 1)
    val target = if (next?.mode == "walking") next else ride!!
    val end = target.end ?: target.raw["end"] as? JsonObject
    val location = endLocation(end) ?: target.geometry.lastOrNull() ?: return null
    return ParkingDestination(location, (end?.get("label") as? JsonPrimitive)?.takeIf { it.isString }?.content, vehicle)
}

/** Whether to offer parking unprompted: the ride ends at the door, and the door is near. */
fun offersParking(segments: List<TimelineSegment>, index: Int, metersLeft: Double): Boolean {
    val vehicle = parkedVehicle(segments.getOrNull(index)) ?: return false
    return index == segments.size - 1 && metersLeft <= vehicle.offerMeters
}

private fun endLocation(end: JsonObject?): Coordinates? {
    val location = end?.get("location") as? JsonObject ?: return null
    val lat = (location["lat"] as? JsonPrimitive)?.doubleOrNull ?: return null
    val lng = (location["lng"] as? JsonPrimitive)?.doubleOrNull ?: return null
    return Coordinates(lat, lng)
}
