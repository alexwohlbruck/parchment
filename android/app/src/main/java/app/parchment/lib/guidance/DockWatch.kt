package app.parchment.lib.guidance

import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.max

// The web's lib/guidance/dock-watch.ts: is the bike share station a trip depends on likely to have a bike (or a free
// dock) when the rider gets there?

/** The server's lib/transit/dock-alternatives.ts `DockNeed`. */
enum class DockNeed(val id: String) { Dock("dock"), Bike("bike") }

/**
 * The server's lib/transit/dock-alternatives.ts `DockAlternative`. [fromOriginal] is metres from the station being
 * replaced, [toTarget] metres to where the traveller is ultimately going, when given.
 */
data class DockAlternative(
    val stationId: String,
    val name: String,
    val location: Coordinates,
    val available: Int,
    val fromOriginal: Double,
    val toTarget: Double? = null,
)

enum class DockRisk(val id: String) { Ok("ok"), AtRisk("at-risk"), Gone("gone") }

/** [t] is epoch ms. */
data class DockSample(val t: Double, val available: Int)

/** [boundary] is the segment ending at the station; it and the next are replanned on a switch. */
data class WatchedDock(val boundary: Int, val need: DockNeed, val location: Coordinates, val name: String? = null)

data class StationSwitch(val name: String, val location: Coordinates)

data class StationOption(val id: String, val name: String, val location: Coordinates, val available: Int, val walkSeconds: Double)

/** Fewer than this at arrival is cutting it close. */
const val DOCK_MIN = 3
private const val TREND_SAMPLES = 5
private const val NEAR_METERS = 1000.0
private const val NEAR_SECONDS = 300.0

/** How long the station picker waits for a tap before taking the best station. */
const val AUTO_PICK_SECONDS = 10

/** Streets add this much to the straight line between a station and where the rider walks. */
private const val WALK_DETOUR = 1.3

private fun isSharedRide(s: TimelineSegment?) = s != null && (s.mode == "cycling" || s.mode == "biking") && s.ownership == "shared"

private fun TimelineSegment.detail(key: String) = (sharedMobilityDetails?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

/** The station that matters from the segment the rider is on: the dock while riding, the bike while walking to it. */
fun watchedDock(segments: List<TimelineSegment>, current: Int): WatchedDock? {
    val here = segments.getOrNull(current) ?: return null
    val next = segments.getOrNull(current + 1)
    if (isSharedRide(here)) {
        val end = here.geometry.lastOrNull() ?: return null
        return WatchedDock(current, DockNeed.Dock, end, here.detail("toStationName"))
    }
    if (here.mode == "walking" && next != null && isSharedRide(next)) {
        val start = next.geometry.firstOrNull() ?: return null
        return WatchedDock(current, DockNeed.Bike, start, next.detail("stationName"))
    }
    return null
}

/** Availability at [atMs] from a least-squares line through the latest samples, never below zero. */
fun projectAvailability(samples: List<DockSample>, atMs: Double): Double {
    val recent = samples.takeLast(TREND_SAMPLES)
    val last = recent.lastOrNull() ?: return 0.0
    if (recent.size < 2) return last.available.toDouble()
    val meanT = recent.sumOf { it.t } / recent.size
    val meanN = recent.sumOf { it.available.toDouble() } / recent.size
    val sxx = recent.sumOf { (it.t - meanT) * (it.t - meanT) }
    val slope = if (sxx > 0) recent.sumOf { (it.t - meanT) * (it.available - meanN) } / sxx else 0.0
    return max(0.0, last.available + slope * (atMs - last.t))
}

fun dockRisk(samples: List<DockSample>, etaMs: Double): DockRisk {
    val last = samples.lastOrNull() ?: return DockRisk.Ok
    if (last.available == 0) return DockRisk.Gone
    return if (projectAvailability(samples, etaMs) < DOCK_MIN) DockRisk.AtRisk else DockRisk.Ok
}

/** Milliseconds between checks: more often once the station is close. */
fun dockPollInterval(distanceM: Double, etaSec: Double): Long = if (distanceM < NEAR_METERS || etaSec < NEAR_SECONDS) 30_000L else 60_000L

/**
 * The leg after switching stations: both segments meeting at the old one are replanned around the new, each with its
 * server segment ([intoStation], [outOfStation]) merged over it.
 */
fun switchStation(
    segments: List<TimelineSegment>,
    boundary: Int,
    intoStation: JsonObject,
    outOfStation: JsonObject,
    station: StationSwitch,
): List<TimelineSegment> {
    val before = segments.getOrNull(boundary) ?: return segments
    val after = segments.getOrNull(boundary + 1) ?: return segments
    fun replanned(segment: TimelineSegment, fresh: JsonObject, key: String): TimelineSegment {
        val merged = segment.patched(fresh)
        val details = segment.sharedMobilityDetails?.let { JsonObject(it + (key to JsonPrimitive(station.name))) }
        val raw = if (details != null) merged.raw + ("sharedMobilityDetails" to details) else merged.raw
        return merged.copy(sharedMobilityDetails = details, raw = JsonObject(raw))
    }
    return listOf(replanned(before, intoStation, "toStationName"), replanned(after, outOfStation, "stationName")) + segments.drop(boundary + 2)
}

/**
 * Stations to switch to, shortest walk first: from the dock on to where the leg goes when dropping off, from the rider
 * to the station when picking up.
 */
fun stationOptions(alternatives: List<DockAlternative>, need: DockNeed, rider: Coordinates?): List<StationOption> {
    val walkSpeed = modeProfile("walking").baseSpeed
    return alternatives
        .map { a ->
            val meters = when {
                need == DockNeed.Dock -> a.toTarget ?: a.fromOriginal
                rider != null -> distanceMeters(rider, a.location)
                else -> a.fromOriginal
            }
            StationOption(a.stationId, a.name, a.location, a.available, meters * WALK_DETOUR / walkSpeed)
        }
        .sortedBy { it.walkSeconds }
}
