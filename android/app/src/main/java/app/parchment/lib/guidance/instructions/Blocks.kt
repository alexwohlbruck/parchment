package app.parchment.lib.guidance.instructions

import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavStep
import app.parchment.lib.guidance.crossingsWithin
import app.parchment.lib.guidance.road
import app.parchment.lib.guidance.sameStreet

// The web's lib/guidance/instructions/blocks.ts: the blocks to a maneuver on foot, counted from the cross streets the
// route crosses, where the grid is regular enough that a junction the walker doesn't cross can't hide between them.

/** Crossings this close are one junction: a diagonal corner, a parkway's service roads. */
private const val JUNCTION_METERS = 40.0
private const val MIN_BLOCK_METERS = 40.0
private const val MAX_BLOCK_METERS = 320.0

/** The longest block may be this many times the shortest. */
private const val MAX_SPREAD = 1.8
private const val MIN_BLOCKS = 2
private const val MAX_BLOCKS = 12

/** The way to the first corner, part of a block, can't be much longer than a whole one. */
private const val FIRST_BLOCK_SLACK = 1.25

/** A crossing this close before the maneuver is its own corner's. */
private const val CORNER_METERS = 25.0

private class Junction(val start: Double, var end: Double, val name: String)

/** Blocks from [from] to [step], or null where they can't be counted with confidence. */
fun blocksTo(route: NavRoute, from: Double, step: NavStep): Int? {
    val along = route.steps.getOrNull(step.index - 1)?.instruction?.road.orEmpty()
    val junctions = mutableListOf<Junction>()
    for (crossing in crossingsWithin(route.edges, from, step.startDistance - CORNER_METERS)) {
        val name = crossing.names.firstOrNull()
        if (name.isNullOrEmpty() || (along.isNotEmpty() && sameStreet(name, along))) continue
        val last = junctions.lastOrNull()
        if (last != null && (crossing.start - last.end <= JUNCTION_METERS || sameStreet(name, last.name))) last.end = crossing.end
        else junctions += Junction(crossing.start, crossing.end, name)
    }
    val blocks = junctions.size + 1
    if (blocks < MIN_BLOCKS || blocks > MAX_BLOCKS) return null
    val lengths = junctions.mapIndexed { i, j -> (junctions.getOrNull(i + 1)?.start ?: step.startDistance) - j.end }
    val shortest = lengths.min()
    val longest = lengths.max()
    val first = junctions[0].start - from
    if (shortest < MIN_BLOCK_METERS || longest > MAX_BLOCK_METERS || longest > shortest * MAX_SPREAD) return null
    return if (first <= longest * FIRST_BLOCK_SLACK) blocks else null
}
