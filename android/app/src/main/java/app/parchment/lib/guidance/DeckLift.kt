package app.parchment.lib.guidance

import app.parchment.types.Coordinates
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// From the web's lib/guidance/deck-lift.ts: how far above the ground the route runs where it crosses a 3D bridge
// deck, sampled once along the route so the puck can read it every frame.

/** Deck height under a point, in the terrain's metres; [along] (mercator x east, y south) picks the deck running that way. */
typealias DeckHeight = (point: Coordinates, along: Pair<Double, Double>?) -> Double?
typealias GroundHeight = (point: Coordinates) -> Double?

class DeckProfile(val step: Double, val lift: FloatArray)

const val DECK_STEP = 5.0
/** Metres past each end of a bridge the route reports that its deck may still carry it, as deck ends run on past the way. */
private const val BRIDGE_SLACK = 20.0

/**
 * Where the route may ride a deck: on the bridges it reports, and anywhere along a
 * segment whose edges say nothing of bridges, so a route under a deck stays down.
 */
fun bridgeSpans(route: NavRoute): List<RouteSpan> {
    val spans = mutableListOf<RouteSpan>()
    fun add(start: Double, end: Double) {
        val last = spans.lastOrNull()
        if (last != null && start <= last.end) spans[spans.lastIndex] = last.copy(end = max(last.end, end))
        else spans += RouteSpan(start, end)
    }
    for (segment in route.segments) {
        val edges = route.edges.filter { it.segmentIndex == segment.index }
        if (edges.none { it.roadEnvironment != null }) add(segment.startDistance, segment.endDistance)
        else for (e in edges) if (e.roadEnvironment == "bridge") add(e.startDistance - BRIDGE_SLACK, e.endDistance + BRIDGE_SLACK)
    }
    return spans
}

fun ridesAt(spans: List<RouteSpan>, s: Double): Boolean = spans.any { s >= it.start && s <= it.end }

fun deckProfile(route: NavRoute, deckAt: DeckHeight, groundAt: GroundHeight, step: Double = DECK_STEP): DeckProfile {
    val n = max(1, ceil(route.length / step).toInt() + 1)
    val lift = FloatArray(n)
    val spans = bridgeSpans(route)
    for (i in 0 until n) {
        val s = min(route.length, i * step)
        if (!ridesAt(spans, s)) continue
        val p = pointAt(route, s)
        val rad = Math.toRadians(bearingAt(route, s))
        val deck = deckAt(p, sin(rad) to -cos(rad)) ?: continue
        lift[i] = max(0.0, deck - (groundAt(p) ?: 0.0)).toFloat()
    }
    return DeckProfile(step, lift)
}

fun liftAt(profile: DeckProfile?, s: Double): Double {
    if (profile == null || profile.lift.isEmpty()) return 0.0
    val x = max(0.0, s / profile.step)
    val i = min(profile.lift.lastIndex, floor(x).toInt())
    val j = min(profile.lift.lastIndex, i + 1)
    val t = x - i
    return profile.lift[i] * (1 - t) + profile.lift[j] * t
}

/** Screen pixels a height [metres] tall appears at the puck, for a camera [pitchDeg] from straight down. */
fun liftPixels(metres: Double, metresPerPixel: Double, pitchDeg: Double): Double {
    if (metres <= 0 || metresPerPixel <= 0) return 0.0
    return metres / metresPerPixel * sin(Math.toRadians(pitchDeg))
}
