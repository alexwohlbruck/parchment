package app.parchment.lib.car

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.angleDelta
import app.parchment.lib.location.Road
import app.parchment.lib.location.RoadLanes
import app.parchment.lib.location.RoadSnap
import app.parchment.lib.location.TrackedPosition
import app.parchment.lib.location.isDrivableRoad
import app.parchment.types.Coordinates
import kotlin.math.abs
import kotlin.math.sin

/** A tagged vector road. Keep its original direction, including reverse one-ways. */
internal fun carRoad(points: List<Coordinates>, tags: Map<String, String>, divider: Boolean = true): Road? {
    val highway = tags["highway"] ?: return null
    val kind = when (highway) {
        "residential", "living_street", "unclassified" -> "minor"
        else -> highway.removeSuffix("_link")
    }
    if (points.size < 2 || !isDrivableRoad(kind, tags["service"]) || kind == "busway" || tags["area"] == "yes") return null
    val access = tags["motorcar"] ?: tags["motor_vehicle"] ?: tags["vehicle"] ?: tags["access"]
    if (access == "no" || access == "private") return null
    val one = when (tags["oneway"]) {
        "yes", "true", "1" -> 1
        "-1", "reverse" -> -1
        "no", "false", "0" -> 0
        null -> if (highway == "motorway" || tags["junction"] == "roundabout") 1 else 0
        else -> return null
    }
    return Road(points, one, roadLanes(points.first(), tags, highway, one, divider))
}

/** The earlier basemap centres the entire carriageway. Detailed streets anchor the directional divider. */
private fun roadLanes(at: Coordinates, tags: Map<String, String>, highway: String, one: Int, divider: Boolean): RoadLanes? {
    fun count(key: String) = tags[key]?.toIntOrNull()?.takeIf { it in 0..12 }
    val f = count("lanes:forward")
    val b = count("lanes:backward")
    if (("lanes:forward" in tags && f == null) || ("lanes:backward" in tags && b == null)) return null
    if ((tags["lanes:both_ways"] ?: "0") != "0" || tags.keys.any {
            it.startsWith("placement") || it.startsWith("busway") || it.startsWith("bus:lanes") ||
                it.startsWith("lanes:bus") || it.startsWith("psv:lanes") || it.startsWith("lanes:psv") ||
                it.startsWith("width:lanes") || it.startsWith("access:lanes")
        }) return null
    val n = if ("lanes" in tags) count("lanes") ?: return null else if (f != null && b != null) f + b else return null
    if (n !in 1..12) return null
    val forward = when {
        one > 0 -> n
        one < 0 -> 0
        f != null -> f
        b != null -> n - b
        n % 2 == 0 -> n / 2
        else -> return null
    }
    val backward = n - forward
    if (f != null && f != forward || b != null && b != backward || one == 0 && minOf(forward, backward) < 1) return null
    val widthTag = tags["width:carriageway"] ?: tags["width"]
    val width = if (widthTag != null) {
        // Total width that includes separate parking or cycle bands cannot be divided into motor lanes.
        if (tags.keys.any { it.startsWith("cycleway") || it.startsWith("parking:") }) return null
        val raw = widthTag.trim()
        val metres = raw.removeSuffix("ft").removeSuffix("m").trim().toDoubleOrNull() ?: return null
        metres * (if (raw.endsWith("ft")) 0.3048 else 1.0) / n
    } else when (highway) {
        "motorway", "trunk" -> 3.6
        "motorway_link", "trunk_link", "primary" -> 3.4
        "primary_link", "secondary", "secondary_link", "tertiary", "tertiary_link" -> 3.3
        "service" -> 2.8
        else -> 3.0
    }
    if (width !in 2.4..4.5) return null
    val side = if (one != 0) 1 else when (tags["driving_side"]) {
        "right" -> 1
        "left" -> -1
        null -> when {
            // Mainland North America including the US/Canada boundary. Never infer traffic from the phone locale.
            at.lat in 26.0..70.0 && at.lng in -168.0..-65.0 && (at.lat >= 30.0 || at.lng < -80.0) -> 1
            at.lat in 50.0..59.0 && at.lng in -10.6..1.8 && (at.lat > 51.2 || at.lng < 0.0) -> -1
            at.lat in -44.0..-12.0 && at.lng in 112.0..154.0 -> -1
            else -> return null
        }
        else -> return null
    }
    fun centers(count: Int): List<Double> {
        val start = when {
            one != 0 -> -n / 2.0
            divider -> 0.0
            else -> n / 2.0 - count
        }
        return List(count) { i -> (start + i + 0.5) * width * side }.sorted()
    }
    // OSM lists turn options from the left in each direction of travel. Shared through lanes remain usable.
    fun turnOnly(direction: String, size: Int): Set<Int> {
        val arrows = tags["turn:lanes:$direction"] ?: tags["turn:lanes"]?.takeIf { one != 0 } ?: return emptySet()
        val fields = arrows.split('|')
        if (fields.size != size) return emptySet()
        return fields.indices.filterTo(mutableSetOf()) { i ->
            fields[i].split(';').all { it.trim() in TURN_ARROWS }
        }
    }
    return RoadLanes(centers(forward), centers(backward), width, turnOnly("forward", forward), turnOnly("backward", backward))
}

private val TURN_ARROWS = setOf("left", "right", "slight_left", "slight_right", "sharp_left", "sharp_right", "reverse")

/** Draw only. The gate, the matcher and GPS-gap prediction always keep the unshifted road point. */
internal class RoamLaneCenter {
    private var previous: RoadSnap? = null
    private var group: String? = null
    private var lastTime = Double.NEGATIVE_INFINITY
    private var picked: LaneTarget? = null
    private var pickedAt = Double.NEGATIVE_INFINITY
    private var candidate: Int? = null
    private var count = 0

    fun reset() {
        previous = null
        picked = null
        candidate = null
        count = 0
        lastTime = Double.NEGATIVE_INFINITY
    }

    fun position(track: TrackedPosition, snap: RoadSnap?, motorLanes: List<MotorLane> = emptyList()): Coordinates {
        val point = snap?.position ?: track.position
        if (snap == null) {
            reset()
            return point
        }
        val heading = track.heading
        val moving = track.speed >= 3.0 && !track.estimated && heading != null
        val precise = moving && track.sigma in 0.01..1.5 && track.accuracy in 0.01..1.5
        val base = if (motorLanes.isEmpty()) snap.taggedRow() else motorLanes.across(snap)
        // A clipped basemap segment can end a few metres early and have a misleading final tangent.
        // A precise fix can establish a lane there, but only after repeated observations of the same
        // lane facing the measured course. Conflicting carriageways never override the road match.
        val station = if (precise && motorLanes.isNotEmpty() && snap.offset <= 15.0)
            snap.copy(position = track.position, bearing = heading) else null
        val observed = station?.let { motorLanes.across(it) }?.takeIf { row ->
            (base == null || row.group == base.group) && row.targets.any { abs(it.right) <= it.width * 0.35 }
        }
        val row = base ?: observed
        if (row == null) {
            reset()
            return point
        }

        val prior = previous
        if (prior != null) {
            val turn = abs(angleDelta(snap.bearing, prior.bearing))
            val shift = lateral(prior, point)
            if (track.t - lastTime !in 0.0..3.0 || turn > 45.0 || abs(shift) > 5.0) {
                reset()
            } else if (row.group != group || prior.lanes != snap.lanes || prior.forward != snap.forward) {
                // At a way boundary indices may change. Carry only a unique, physically continuous
                // through lane. Evidence from the previous way never counts toward a new choice.
                val old = picked
                picked = if (old == null || old.turnOnly || turn > 15.0 || abs(shift) > 2.0) null else
                    row.targets.singleOrNull { !it.turnOnly && abs(it.right + shift - old.right) < it.width * 0.35 }
                candidate = null
                count = 0
            }
        }
        if ((!moving && previous == null) || (moving && abs(angleDelta(snap.bearing, heading)) > 35.0)) {
            reset()
            return point
        }
        val fresh = track.t > lastTime
        lastTime = track.t
        previous = snap
        group = row.group
        val targets = observed?.targets ?: row.targets
        val right = if (observed != null) 0.0 else lateral(snap, track.position)
        val nearest = targets.minBy { abs(right - it.right) }.takeIf { precise && abs(right - it.right) <= it.width * 0.35 }
        if (fresh) {
            if (nearest == null || candidate != nearest.number) count = 0
            candidate = nearest?.number
            if (nearest != null && ++count >= 3) {
                picked = nearest
                pickedAt = track.t
            }
            // Brief uncertainty should not send the marker back to a dashed line between lanes.
            // Expire unsupported choices instead of carrying them across a prolonged GPS gap.
            if (track.t - pickedAt > 5.0) picked = null
            picked = picked?.let { old -> row.targets.find { it.number == old.number && it.turnOnly == old.turnOnly } }
        }
        // A lone through lane is deterministic. Otherwise centre the bank of through lanes unless
        // repeated accurate fixes distinguish one. No destination means no recommended turn lane.
        val confirmed = picked
        if (station != null && observed != null && confirmed != null && nearest?.number == confirmed.number) {
            return projectLatLng(station.position, nearest.right, station.bearing + 90.0, 1.0)
        }
        if (base == null) return point
        val offset = row.targets.find { it.number == confirmed?.number }?.right
            ?: row.targets.filterNot { it.turnOnly }.takeIf { it.isNotEmpty() }?.map { it.right }?.average()
            ?: return point
        return projectLatLng(point, offset, snap.bearing + 90.0, 1.0)
    }

    private fun RoadSnap.taggedRow(): LaneRow? {
        val data = lanes ?: return null
        val centers = if (forward) data.forward else data.backward
        if (centers.isEmpty()) return null
        val turnOnly = if (forward) data.forwardTurnOnly else data.backwardTurnOnly
        return LaneRow(null, centers.mapIndexed { index, right -> LaneTarget(index, right, data.width, index in turnOnly) })
    }

    private fun lateral(snap: RoadSnap, at: Coordinates): Double =
        distanceMeters(snap.position, at) * sin(Math.toRadians(bearingDeg(snap.position, at) - snap.bearing))
}
