package app.parchment.lib.directions

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The web's lib/directions/leg-stretches.ts: a street-level leg as the runs a traveller remembers, one street or path each,
// rather than the router's every turn.

/** Pieces shorter than this are a jog across a junction, folded into the stretch before them. */
const val JOG_METERS = 30.0

/** Pieces shorter than this are a connector between stretches rather than a stretch of their own. */
const val MIN_STRETCH_METERS = 75.0

/** An average grade this steep, held for this long, is worth naming on the stretch. */
private const val CLIMB_PERCENT = 4.0
private const val CLIMB_METERS = 100.0

enum class StretchSurface(val id: String) { Steps("steps"), Protected("protected"), Lane("lane"), Path("path"), Quiet("quiet"), Road("road"), Unknown("unknown") }

data class Stretch(
    /** The street or path's name, or null when the way has none. */
    val name: String?,
    /** Metres from the segment's start. */
    val from: Double,
    val to: Double,
    /** The router's instructions this stretch covers, by index. */
    val instructions: List<Int>,
    /** The maneuvers that leave this stretch for the next one, including any jogs folded in between. */
    val exits: List<RouteInstruction>,
    val surface: StretchSurface,
    /** Bike-friendliness, for cycling legs with priority data. */
    val quality: ProfileCategory?,
    /** Average uphill grade in percent, when the stretch holds a real climb. */
    val climb: Int?,
)

private data class Piece(
    val name: String?,
    val key: String?,
    val from: Double,
    val to: Double,
    val instructions: List<Int>,
    /** Leads of the short pieces folded onto this one's end: turns out of it. */
    val absorbed: List<Int>,
) {
    val length get() = to - from
}

private val DIRECTION_PREFIX = Regex("^(north|south|east|west|n|s|e|w)\\.?\\s+", RegexOption.IGNORE_CASE)

/** "South Davidson Street" and "North Davidson Street" are one street to someone riding it. */
fun streetKey(name: String): String = name.replace(DIRECTION_PREFIX, "").trim().lowercase()

private fun joined(a: Piece, b: Piece): Piece {
    val name = if (a.name != null && b.name != null && a.name != b.name) a.name.replace(DIRECTION_PREFIX, "") else a.name ?: b.name
    // Turns folded into `a` led back onto the same street, so they're a jog within it, not a way out.
    return Piece(name, a.key, a.from, b.to, a.instructions + b.instructions, b.absorbed)
}

private fun piecesOf(instructions: List<RouteInstruction>): List<Piece> {
    val pieces = mutableListOf<Piece>()
    var offset = 0.0
    instructions.forEachIndexed { index, instruction ->
        val distance = instruction.distance
        if (distance <= 0 && index == instructions.size - 1) return@forEachIndexed
        val name = instruction.streetName?.ifEmpty { null } ?: instruction.streetRef?.ifEmpty { null }
        pieces += Piece(name, name?.let(::streetKey), offset, offset + distance, listOf(index), emptyList())
        offset += distance
    }
    return pieces
}

private fun joinSameStreet(pieces: List<Piece>): List<Piece> {
    val out = mutableListOf<Piece>()
    for (piece in pieces) {
        val last = out.lastOrNull()
        if (last != null && last.key == piece.key) out[out.size - 1] = joined(last, piece) else out += piece
    }
    return out
}

/** Folds every piece shorter than [meters] into a neighbour, shortest first, rejoining same-street runs as it goes. */
private fun foldShort(pieces: List<Piece>, meters: Double): List<Piece> {
    var list = joinSameStreet(pieces)
    while (true) {
        var shortest = -1
        list.forEachIndexed { i, piece ->
            if (list.size > 1 && piece.length < meters && (shortest < 0 || piece.length < list[shortest].length)) shortest = i
        }
        if (shortest < 0) return list
        val next = list.toMutableList()
        val short = next[shortest]
        if (shortest == 0) {
            val after = next[1]
            next.subList(0, 2).clear()
            next.add(0, after.copy(from = short.from, instructions = short.instructions + after.instructions))
        } else {
            val before = next[shortest - 1]
            next.subList(shortest - 1, shortest + 1).clear()
            next.add(
                shortest - 1,
                before.copy(to = short.to, instructions = before.instructions + short.instructions, absorbed = before.absorbed + short.instructions[0] + short.absorbed),
            )
        }
        list = joinSameStreet(next)
    }
}

private val PATH_CLASSES = setOf("path", "footway", "pedestrian", "track", "bridleway")
private val QUIET_CLASSES = setOf("residential", "living_street", "service", "unclassified")
private val ROAD_CLASS = Regex("^(tertiary|secondary|primary|trunk|motorway)")

fun edgeSurface(edge: RouteEdgeSegment): StretchSurface {
    val road = edge.roadClass.orEmpty()
    return when {
        road == "steps" -> StretchSurface.Steps
        road == "cycleway" || edge.cycleway == "track" || edge.cycleway == "separate" -> StretchSurface.Protected
        edge.cycleway == "lane" || edge.cycleLane == "dedicated" -> StretchSurface.Lane
        road in PATH_CLASSES -> StretchSurface.Path
        road in QUIET_CLASSES -> StretchSurface.Quiet
        ROAD_CLASS.containsMatchIn(road) -> StretchSurface.Road
        else -> StretchSurface.Unknown
    }
}

private fun overlap(edge: RouteEdgeSegment, from: Double, to: Double) = max(0.0, min(edge.endDistance, to) - max(edge.startDistance, from))

private data class Description(val surface: StretchSurface, val quality: ProfileCategory?, val climb: Int?)

private fun describe(piece: Piece, edges: List<RouteEdgeSegment>, cycling: Boolean): Description {
    val bySurface = linkedMapOf<StretchSurface, Double>()
    var priority = 0.0
    var priorityLength = 0.0
    var rise = 0.0
    var length = 0.0
    for (edge in edges) {
        val meters = overlap(edge, piece.from, piece.to)
        if (meters == 0.0) continue
        val surface = edgeSurface(edge)
        bySurface[surface] = (bySurface[surface] ?: 0.0) + meters
        edge.bikePriority?.let {
            priority += (if (edge.getOffBike == true) 0.0 else it) * meters
            priorityLength += meters
        }
        edge.averageSlope?.let { rise += max(0.0, it) * meters }
        length += meters
    }
    val surface = bySurface.entries.sortedByDescending { it.value }.firstOrNull()?.key ?: StretchSurface.Unknown
    val grade = if (length >= CLIMB_METERS) rise / length else 0.0
    return Description(
        surface,
        if (cycling && priorityLength > 0) getStressCategory(priority / priorityLength, false) else null,
        if (grade >= CLIMB_PERCENT) kotlin.math.floor(grade + 0.5).roundToInt() else null,
    )
}

/** The stretch a traveller [offset] metres into the leg is on: the first ending past it, else the last. */
fun stretchAt(stretches: List<Stretch>, offset: Double): Int = stretches.indexOfFirst { offset < it.to }.takeIf { it >= 0 } ?: stretches.lastIndex

fun legStretches(mode: String, instructions: List<RouteInstruction>, edges: List<RouteEdgeSegment>): List<Stretch> {
    if (instructions.isEmpty()) return emptyList()
    val cycling = mode == "cycling" || mode == "biking"
    val folded = foldShort(foldShort(piecesOf(instructions), JOG_METERS), MIN_STRETCH_METERS)
    return folded.mapIndexed { i, piece ->
        val next = folded.getOrNull(i + 1)
        val exits = (piece.absorbed + listOfNotNull(next?.instructions?.first())).map { instructions[it] }
        val description = describe(piece, edges, cycling)
        Stretch(piece.name, piece.from, piece.to, piece.instructions, exits, description.surface, description.quality, description.climb)
    }
}

/** Share of a cycling leg's distance on ways rated comfortable or better, 0–1, or null without priority data. */
fun comfortableShare(edges: List<RouteEdgeSegment>): Double? {
    var comfortable = 0.0
    var total = 0.0
    for (edge in edges) {
        val priority = edge.bikePriority ?: continue
        val meters = edge.endDistance - edge.startDistance
        val group = getStressCategory(priority, edge.getOffBike).group
        if (group == "high" || group == "very_high") comfortable += meters
        total += meters
    }
    return if (total > 0) comfortable / total else null
}
