package app.parchment.lib.watch

import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates

/** A device that moved no more than this in the last [SETTLED_WINDOW_MS] has been left behind (31k *Hand-off*). */
const val SETTLED_RADIUS_M = 50.0
const val SETTLED_WINDOW_MS = 2 * 60_000L

data class TimedPosition(val atMs: Long, val position: Coordinates)

/** Whether the phone stayed put lately, so it yields guidance to the watch that walked off with it. */
fun stayedPut(positions: List<TimedPosition>, nowMs: Long): Boolean {
    val recent = positions.filter { nowMs - it.atMs <= SETTLED_WINDOW_MS }.map { it.position }
    return recent.all { a -> recent.all { b -> distanceMeters(a, b) <= SETTLED_RADIUS_M } }
}

/** Keeps [positions] to what [stayedPut] reads. */
fun recentPositions(positions: List<TimedPosition>, next: TimedPosition): List<TimedPosition> =
    (positions + next).filter { next.atMs - it.atMs <= SETTLED_WINDOW_MS }
