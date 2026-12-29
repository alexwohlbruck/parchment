package app.parchment.lib.directions

import kotlinx.serialization.Serializable
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// The parts of a segment the trip page reads, decoded from its raw object: server/src/types/unified-routing.types.ts
// `RouteInstruction`, `RouteEdgeSegment` and `RouteHazard`, and trip.types.ts `SharedMobilityDetails` and `TransitDetails`.

@Serializable
data class RouteInstruction(
    val type: String,
    val text: String,
    val coordinate: Coordinates? = null,
    /** Metres to the next instruction. */
    val distance: Double = 0.0,
    val streetName: String? = null,
    val streetRef: String? = null,
    val modifier: String? = null,
    val exitNumber: Int? = null,
    /** Seconds to the next instruction. */
    val duration: Double = 0.0,
    val heading: Double? = null,
    /** `tag` or `geometry` when [streetName] is the street beside an unnamed sidewalk. */
    val streetNameSource: String? = null,
    val exitRef: String? = null,
    val destination: String? = null,
    val roadClass: String? = null,
)

/** A station entrance an edge starts at. */
@Serializable
data class RouteEntrance(val name: String? = null, val ref: String? = null)

@Serializable
data class RouteEdgeSegment(
    val startDistance: Double,
    val endDistance: Double,
    val surface: String? = null,
    val roadClass: String? = null,
    val cycleway: String? = null,
    val cycleLane: String? = null,
    val averageSlope: Double? = null,
    val bikePriority: Double? = null,
    val bikeSuitability: Double? = null,
    val bikeFacility: String? = null,
    val getOffBike: Boolean? = null,
    val roadEnvironment: String? = null,
    val roadAccess: String? = null,
    val cyclewaySide: String? = null,
    val averageSpeed: Double? = null,
    /** km/h. */
    val speedLimit: Double? = null,
    val crossing: String? = null,
    val crossingName: String? = null,
    val crossingIsland: Boolean? = null,
    val buttonOperated: Boolean? = null,
    val crossingDiagonal: Boolean? = null,
    val streetName: String? = null,
    val streetNameSource: String? = null,
    val overpass: String? = null,
    val country: String? = null,
    val state: String? = null,
    val inPark: Boolean? = null,
    val parkName: String? = null,
    val plaza: Boolean? = null,
    /** `building`, `arcade` or `indoor`. */
    val passage: String? = null,
    val entrance: RouteEntrance? = null,
    val level: String? = null,
    val conveying: Boolean? = null,
    val elevator: Boolean? = null,
)

@Serializable
data class RouteHazard(
    val kind: String,
    /** `low`, `medium` or `high`. */
    val severity: String,
    val startDistance: Double,
    val endDistance: Double? = null,
    val coordinate: Coordinates? = null,
    val variant: String? = null,
    val premium: Boolean = false,
)

@Serializable
enum class DrivingSide(val id: String) {
    Left("left"), Right("right");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id }
    }
}

/** [arrows] are `left`, `slight-left`, `through`, `slight-right`, `right` or `uturn`. */
@Serializable
data class Lane(val arrows: List<String>, val valid: Boolean, val recommended: Boolean)

/** The approach lanes at a maneuver, left to right as the driver sees them. */
data class LanePlan(val lanes: List<Lane>)

/** A lane plan for one of a segment's instructions. */
@Serializable
data class InstructionLanePlan(val instruction: Int, val lanes: List<Lane>)

/** A driven route drawn in its lanes; `measures[i]` is the distance along the segment's geometry that coordinate stands for. */
@Serializable
data class LaneGeometry(
    val coordinates: List<Coordinates>,
    val measures: List<Double>,
    /** Same measures on HD streets whose way follows the directional divider. */
    val dividerCoordinates: List<Coordinates>? = null,
)

data class RentalPricing(val currency: String, val unlockPrice: Double, val perMinuteRate: Double, val estimatedCost: Double)

data class SharedMobility(
    val provider: String,
    val stationName: String? = null,
    val toStationName: String? = null,
    val vehicleType: String? = null,
    val propulsionType: String? = null,
    val availableVehicles: Int? = null,
    val unlockUri: String? = null,
    val pricing: RentalPricing? = null,
)

data class TransitStop(val name: String, val platformCode: String? = null, val arrivalTime: Instant? = null)

data class TransitAlert(val severity: String?, val headerText: String?, val descriptionText: String?)

data class RouteOption(val shortName: String?, val color: String?, val textColor: String?, val shape: String? = null)

/** Where a segment ends, with the place there when the planner knows it. */
data class SegmentEnd(val location: Coordinates? = null, val label: String? = null, val place: JsonObject? = null)

/** One segment as the trip page reads it. */
data class LegDetail(
    val instructions: List<RouteInstruction> = emptyList(),
    val edges: List<RouteEdgeSegment> = emptyList(),
    val hazards: List<RouteHazard> = emptyList(),
    /** Elevation per geometry vertex, where known. */
    val elevations: List<Double?> = emptyList(),
    val totalElevationGain: Double? = null,
    val vehicleName: String? = null,
    val startLabel: String? = null,
    val end: SegmentEnd? = null,
    val carryingVehicle: Boolean = false,
    val shared: SharedMobility? = null,
    val departureStop: TransitStop? = null,
    val arrivalStop: TransitStop? = null,
    val intermediateStops: List<TransitStop> = emptyList(),
    val routeOptions: List<RouteOption> = emptyList(),
    val tripShortName: String? = null,
    val agencyName: String? = null,
    val alerts: List<TransitAlert> = emptyList(),
    val drivingSide: DrivingSide? = null,
    val laneGeometry: LaneGeometry? = null,
    val lanePlan: List<InstructionLanePlan> = emptyList(),
)

private fun JsonObject.obj(key: String) = this[key] as? JsonObject

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.ifEmpty { null }

private fun JsonObject.num(key: String) = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull

private fun JsonObject.bool(key: String) = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

private fun JsonObject.objects(key: String) = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

private fun JsonObject.instant(key: String) = str(key)?.let { runCatching { Instant.parse(it) }.getOrNull() }

private fun point(value: JsonElement?): Coordinates? {
    val o = value as? JsonObject ?: return null
    return Coordinates(o.num("lat") ?: return null, o.num("lng") ?: return null)
}

/** One planner instruction as the app reads it. */
fun instruction(o: JsonObject) = RouteInstruction(
    type = o.str("type") ?: "continue",
    text = o.str("text").orEmpty(),
    coordinate = point(o["coordinate"]),
    distance = o.num("distance") ?: 0.0,
    streetName = o.str("streetName"),
    streetRef = o.str("streetRef"),
    modifier = o.str("modifier"),
    exitNumber = o.num("exitNumber")?.toInt(),
    duration = o.num("duration") ?: 0.0,
    heading = o.num("heading"),
    streetNameSource = o.str("streetNameSource"),
    exitRef = o.str("exitRef"),
    destination = o.str("destination"),
    roadClass = o.str("roadClass"),
)

fun edge(o: JsonObject) = RouteEdgeSegment(
    startDistance = o.num("startDistance") ?: 0.0,
    endDistance = o.num("endDistance") ?: 0.0,
    surface = o.str("surface"),
    roadClass = o.str("roadClass"),
    cycleway = o.str("cycleway"),
    cycleLane = o.str("cycleLane"),
    averageSlope = o.num("averageSlope"),
    bikePriority = o.num("bikePriority"),
    bikeSuitability = o.num("bikeSuitability"),
    bikeFacility = o.str("bikeFacility"),
    getOffBike = o.bool("getOffBike"),
    roadEnvironment = o.str("roadEnvironment"),
    roadAccess = o.str("roadAccess"),
    cyclewaySide = o.str("cyclewaySide"),
    averageSpeed = o.num("averageSpeed"),
    speedLimit = o.num("speedLimit"),
    crossing = o.str("crossing"),
    crossingName = o.str("crossingName"),
    crossingIsland = o.bool("crossingIsland"),
    buttonOperated = o.bool("buttonOperated"),
    crossingDiagonal = o.bool("crossingDiagonal"),
    streetName = o.str("streetName"),
    streetNameSource = o.str("streetNameSource"),
    overpass = o.str("overpass"),
    country = o.str("country"),
    state = o.str("state"),
    inPark = o.bool("inPark"),
    parkName = o.str("parkName"),
    plaza = o.bool("plaza"),
    passage = o.str("passage"),
    entrance = o.obj("entrance")?.let { RouteEntrance(it.str("name"), it.str("ref")) },
    level = o.str("level"),
    conveying = o.bool("conveying"),
    elevator = o.bool("elevator"),
)

private fun hazard(o: JsonObject): RouteHazard? = RouteHazard(
    kind = o.str("kind") ?: return null,
    severity = o.str("severity") ?: "medium",
    startDistance = o.num("startDistance") ?: 0.0,
    endDistance = o.num("endDistance"),
    coordinate = point(o["coordinate"]),
    variant = o.str("variant"),
    premium = o.bool("premium") == true,
)

private fun lane(o: JsonObject) = Lane(
    arrows = (o["arrows"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
    valid = o.bool("valid") == true,
    recommended = o.bool("recommended") == true,
)

private fun lanePlan(o: JsonObject): InstructionLanePlan? =
    InstructionLanePlan(o.num("instruction")?.toInt() ?: return null, o.objects("lanes").map(::lane))

private fun laneGeometry(o: JsonObject): LaneGeometry {
    val coordinates = (o["coordinates"] as? JsonArray).orEmpty().mapNotNull { pair ->
        val lngLat = (pair as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull } ?: return@mapNotNull null
        if (lngLat.size < 2) null else Coordinates(lngLat[1], lngLat[0])
    }
    val measures = (o["measures"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }
    val divider = (o["dividerCoordinates"] as? JsonArray)?.takeIf { it.size == coordinates.size }?.mapNotNull { pair ->
        val xy = pair as? JsonArray ?: return@mapNotNull null
        val lng = (xy.getOrNull(0) as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
        val lat = (xy.getOrNull(1) as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
        if (lat in -90.0..90.0 && lng in -180.0..180.0) Coordinates(lat, lng) else null
    }?.takeIf { it.size == coordinates.size }
    return LaneGeometry(coordinates, measures, divider)
}

private fun shared(o: JsonObject): SharedMobility = SharedMobility(
    provider = o.str("provider").orEmpty(),
    stationName = o.str("stationName"),
    toStationName = o.str("toStationName"),
    vehicleType = o.str("vehicleType"),
    propulsionType = o.str("propulsionType"),
    availableVehicles = o.num("availableVehicles")?.toInt(),
    unlockUri = o.str("unlockUri"),
    pricing = o.obj("pricing")?.let { p ->
        RentalPricing(p.str("currency") ?: "USD", p.num("unlockPrice") ?: 0.0, p.num("perMinuteRate") ?: 0.0, p.num("estimatedCost") ?: 0.0)
    },
)

private fun stop(o: JsonObject?): TransitStop? = o?.str("name")?.let { TransitStop(it, o.str("platformCode"), o.instant("arrivalTime")) }

/** Decodes [segment]'s raw object, which holds the planner's fields whether it came from a plan or a stored trip. */
fun legDetail(segment: TimelineSegment): LegDetail {
    val raw = segment.raw
    val td = segment.transitDetails
    val end = segment.end ?: raw.obj("end")
    return LegDetail(
        instructions = raw.objects("instructions").map(::instruction),
        edges = raw.objects("edgeSegments").map(::edge),
        hazards = raw.objects("hazards").mapNotNull(::hazard),
        elevations = (raw["geometry"] as? JsonArray).orEmpty().map { (it as? JsonObject)?.num("elevation") },
        totalElevationGain = raw.num("totalElevationGain"),
        vehicleName = raw.obj("vehicle")?.str("name"),
        startLabel = raw.obj("start")?.str("label"),
        end = end?.let { SegmentEnd(point(it["location"]), it.str("label"), it.obj("place")) },
        carryingVehicle = raw.bool("carryingVehicle") == true,
        shared = segment.sharedMobilityDetails?.let(::shared),
        departureStop = stop(td?.obj("departureStop")),
        arrivalStop = stop(td?.obj("arrivalStop")),
        intermediateStops = td?.objects("stops")?.let { stops -> stops.drop(1).dropLast(1).mapNotNull(::stop) }.orEmpty(),
        routeOptions = td?.objects("routeOptions").orEmpty().map { RouteOption(it.str("shortName"), it.str("color"), it.str("textColor"), it.str("shape")) },
        tripShortName = td?.obj("trip")?.str("shortName"),
        agencyName = td?.obj("route")?.obj("agency")?.str("name"),
        alerts = td?.objects("alerts").orEmpty().map { TransitAlert(it.str("severity"), it.str("headerText"), it.str("descriptionText")) },
        drivingSide = DrivingSide.of(raw.str("drivingSide")),
        laneGeometry = raw.obj("laneGeometry")?.let(::laneGeometry)?.takeIf { it.coordinates.size == it.measures.size },
        lanePlan = raw.objects("lanePlan").mapNotNull(::lanePlan),
    )
}
