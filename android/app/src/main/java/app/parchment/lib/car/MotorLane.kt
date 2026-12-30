package app.parchment.lib.car

import app.parchment.lib.location.Road
import app.parchment.lib.location.RoadSnap
import app.parchment.lib.location.metresBetween
import app.parchment.types.Coordinates
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** From the rendered street. Coordinates run in the allowed direction, including reverse one-ways. */
internal data class MotorLane(val group: String, val lane: Int, val width: Double, val turnOnly: Boolean, val points: List<Coordinates>)
internal data class RoamRoads(val roads: List<Road> = emptyList(), val lanes: List<MotorLane> = emptyList())

internal data class LaneTarget(val number: Int, val right: Double, val width: Double, val turnOnly: Boolean = false)
internal data class LaneRow(val group: String?, val targets: List<LaneTarget>)

/**
 * Intersect each lane with a short cross section through the *road* snap. A nearest-point search
 * could pull a stopped marker ahead into a turn pocket or onto the continuation across an intersection.
 */
internal fun List<MotorLane>.across(snap: RoadSnap): LaneRow? {
    val radians = Math.toRadians(snap.bearing)
    val east = sin(radians)
    val north = cos(radians)
    val groups = mutableMapOf<String, MutableMap<Int, LaneTarget>>()
    for (line in this) {
        if (line.points.size < 2) continue
        val (x, y) = metresBetween(snap.position, line.points.first())
        var along = x * east + y * north
        var right = x * north - y * east
        for (i in 1 until line.points.size) {
            val (dx, dy) = metresBetween(snap.position, line.points[i])
            val next = dx * east + dy * north
            val side = dx * north - dy * east
            // Travel must face the car's direction, within 25 degrees, and cross the current station.
            if (along <= 0.0 && next >= 0.0 && next > along && abs(side - right) <= (next - along) * 0.4663) {
                val offset = right - along * (side - right) / (next - along)
                if (abs(offset) <= 24.0) {
                    val lanes = groups.getOrPut(line.group) { mutableMapOf() }
                    val old = lanes[line.lane]
                    if (old == null || abs(offset) < abs(old.right)) {
                        lanes[line.lane] = LaneTarget(line.lane, offset, line.width, line.turnOnly)
                    }
                }
            }
            along = next
            right = side
        }
    }
    val nearby = groups.mapValues { (_, lanes) -> lanes.values.minOf { abs(it.right) } }.filterValues { it <= 5.0 }
    val best = nearby.minByOrNull { it.value } ?: return null
    if (nearby.any { it.key != best.key && it.value <= best.value + 2.0 }) return null
    return LaneRow(best.key, groups.getValue(best.key).values.sortedBy { it.number })
}
