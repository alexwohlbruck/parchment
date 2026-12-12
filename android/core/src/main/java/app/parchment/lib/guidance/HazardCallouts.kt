package app.parchment.lib.guidance

import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade
import kotlin.math.abs
import kotlin.math.max

// The web's lib/guidance/hazard-callouts.ts: how hazards ahead show on the map. Lights, stops and rail crossings are
// plain signs on the route, the other alertable kinds bubbles, both clear of the next turn's.

/** Colours as ARGB. */
enum class HazardTone(val background: Long, val foreground: Long) {
    Caution(PaletteHue.Amber.shade(400), PaletteHue.Amber.shade(950)),
    Danger(PaletteHue.Compass.shade(500), 0xFFFFFFFFL),
}

enum class HazardSignKind(val id: String) {
    TrafficSignals("traffic_signals"), RailCrossing("rail_crossing"), Stop("stop"), GiveWay("give_way");

    companion object {
        fun of(kind: String) = entries.firstOrNull { it.id == kind }
    }
}

/** [compact] is icon only: every bubble but the nearest. */
data class HazardCallout(val hazard: NavHazard, val tone: HazardTone, val compact: Boolean)

private val DANGER_KINDS = setOf("ford", "flood_prone", "icy_bridge", "low_clearance", "tram_crossing")
private const val MAX_CALLOUTS = 3

/** Bounds the markers a long route's overview mounts. */
private const val MAX_ROUTE_CALLOUTS = 60
private const val MIN_RANGE_METERS = 250.0
private const val RANGE_SEC = 30.0

/** Nearer the next turn than this, a bubble would sit on the turn's. */
private const val TURN_CLEARANCE_METERS = 25.0

/** A sign this close to the turn is under the turn bubble's tail. */
const val SIGN_TURN_CLEARANCE_METERS = 12.0

/** A sign goes this far before the puck reaches it, so it never draws over the puck. */
const val SIGN_PASS_METERS = 5.0

/** Hazards closer together than this would stack into one blob; a sign wins over a bubble. */
private const val SPACING_METERS = 20.0

fun isHazardSign(kind: String): Boolean = HazardSignKind.of(kind) != null

fun hazardTone(kind: String): HazardTone = if (kind in DANGER_KINDS) HazardTone.Danger else HazardTone.Caution

/** Alertable hazards ahead of [s] that aren't signs, nearest first, within a speed-scaled range. */
fun hazardCallouts(route: NavRoute, s: Double, speed: Double, turnAt: Double?): List<HazardCallout> {
    val range = max(MIN_RANGE_METERS, speed * RANGE_SEC)
    return bubbleHazards(route, s, turnAt)
        .takeWhile { it.startDistance - s <= range }
        .take(MAX_CALLOUTS)
        .mapIndexed { i, hazard -> HazardCallout(hazard, hazardTone(hazard.kind), compact = i > 0) }
        .toList()
}

/** Every bubble along the rest of the route, icon only, for browsing it zoomed out. */
fun routeHazardCallouts(route: NavRoute, s: Double, turnAt: Double?): List<HazardCallout> =
    bubbleHazards(route, s, turnAt).take(MAX_ROUTE_CALLOUTS).map { HazardCallout(it, hazardTone(it.kind), compact = true) }.toList()

private fun bubbleHazards(route: NavRoute, s: Double, turnAt: Double?): Sequence<NavHazard> = sequence {
    val signs = route.hazards.filter { isHazardSign(it.kind) }.map { it.startDistance }
    var sign = 0
    var last = Double.NEGATIVE_INFINITY
    for (hazard in route.hazards) {
        val at = hazard.startDistance
        if (at < s) continue
        if (!isAlertable(hazard.hazard) || isHazardSign(hazard.kind) || isAtTurn(route, hazard)) continue
        if (turnAt != null && abs(at - turnAt) < TURN_CLEARANCE_METERS) continue
        while (sign < signs.size && signs[sign] <= at - SPACING_METERS) sign++
        val nearSign = sign < signs.size && signs[sign] - at < SPACING_METERS
        if (at - last < SPACING_METERS || nearSign) continue
        last = at
        yield(hazard)
    }
}
