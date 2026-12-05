import type { TripResponse, TripScore } from '../../../types/trip.types'
import type { SurfaceCategory } from '../../../types/unified-routing.types'

/** Expected seconds lost to missed connections, set once a trip's departure profile is built. */
export const missPenaltySec = new WeakMap<TripResponse, number>()

/** What leaving the paid area costs a transfer, as time: a second fare
 *  at the value of time plus finding the other station's entrance. */
export const STREET_TRANSFER_PENALTY_SEC = 600

/**
 * Score a trip across multiple dimensions.
 * Each dimension is normalized to 0-1 where 1 is best.
 *
 * @param referenceTime - when the user wants to depart (ISO string).
 *   Used to compute arrival offset so transit trips that don't depart
 *   for hours are scored worse than immediate-departure modes.
 */
export function scoreTrip(trip: TripResponse, referenceTime: string): TripScore {
  return {
    overall: 0, // computed later by computeOverallScore
    time: scoreTime(trip, referenceTime),
    cost: scoreCost(trip),
    comfort: scoreComfort(trip),
    environmental: scoreEnvironmental(trip),
    safety: scoreSafety(trip),
  }
}

/** Value of time for generalized cost: 200 s/$ ≈ $18/hour. A paid trip
 *  must save about 3.3 minutes per dollar to beat a free alternative. */
export const VALUE_OF_TIME_SEC_PER_DOLLAR = 200

/**
 * Trip duration with monetary cost folded in as equivalent seconds
 * (generalized cost). This is what balanced ranking should compare:
 * paying $7.86 for a shared bike to arrive 5 minutes earlier is a bad
 * trade at any reasonable value of time, even though both raw dimensions
 * ("faster" and "only ~$8") look acceptable in isolation.
 */
export function generalizedDurationSec(trip: TripResponse): number {
  return trip.tripStats.totalDuration + costPenaltySec(trip)
}

/** Money, the extra fare a street transfer implies, and likely missed connections, as equivalent seconds. */
export function costPenaltySec(trip: TripResponse): number {
  const streetTransfers = trip.segments.filter((s) => s.streetTransfer).length
  return (
    (trip.tripStats.totalCost?.value ?? 0) * VALUE_OF_TIME_SEC_PER_DOLLAR +
    streetTransfers * STREET_TRANSFER_PENALTY_SEC +
    (missPenaltySec.get(trip) ?? 0)
  )
}

/**
 * Time score: based on arrival offset from the requested departure time,
 * rather than raw duration, so trips with long waits (transit not leaving
 * for six hours) are penalized. For street modes the two are about equal.
 */
export function scoreTime(trip: TripResponse, referenceTime: string): number {
  const refMs = new Date(referenceTime).getTime()
  const arrMs = new Date(trip.latestEndTime).getTime()
  const arrivalOffset = (arrMs - refMs) / 1000

  // Use the greater of arrival offset and duration. Arrival offset is
  // normally ≥ duration, but if clocks or planning times are slightly
  // off we never want the score to be *better* than raw duration implies.
  // Monetary cost is added as equivalent time (generalized cost).
  const effective =
    Math.max(arrivalOffset, trip.tripStats.totalDuration) +
    costPenaltySec(trip)
  if (effective <= 0) return 1

  // Ratio-preserving: trips ≤10 min all score 1.0. Longer trips scale
  // linearly — a 20 min trip scores 0.5, a 54 min trip scores 0.185.
  // This preserves real-world duration ratios (5.4× slower → 5.4× lower
  // score) so fast modes always outrank slow ones in balanced mode.
  return 600 / Math.max(600, effective)
}

/** Cost score: inverse of monetary cost. Free trips → 1.0 */
export function scoreCost(trip: TripResponse): number {
  const cost = trip.tripStats.totalCost?.value ?? 0
  if (cost <= 0) return 1
  // $2 → 0.83, $5 → 0.67, $10 → 0.50, $20 → 0.33
  return 10 / (10 + cost)
}

/**
 * Comfort score: penalizes long walks, many transfers, and climbs.
 * - Walking > 500m starts penalizing (transit access/egress context)
 * - Each transfer beyond 1 penalizes
 * - Elevation gain on the walking portions penalizes (hauling up hills
 *   to a stop is the discomfort, so only walk segments count)
 * - Pure walking/cycling trips get full comfort score — the penalties
 *   only apply when walking is an inconvenient part of a multimodal
 *   trip, not when it IS the mode.
 */
export function scoreComfort(trip: TripResponse): number {
  const isPureWalkOrBike =
    trip.segments.length > 0 &&
    trip.segments.every((s) => s.mode === 'walking' || s.mode === 'biking')
  if (isPureWalkOrBike) return 1

  const walkDist = trip.tripStats.totalWalkingDistance ?? 0
  const transfers = trip.tripStats.totalTransfers ?? 0
  const walkClimb = trip.segments.reduce(
    (sum, s) => sum + (s.mode === 'walking' ? s.totalElevationGain ?? 0 : 0),
    0,
  )

  // Walk penalty: 0m → 1.0, 500m → 0.5, 1500m → 0.25
  const walkScore = 500 / (500 + walkDist)

  // Transfer penalty: 0 → 1.0, 1 → 0.67, 2 → 0.5, 3 → 0.4
  const transferScore = 1 / (1 + transfers * 0.5)

  // Climb penalty: 0m gain → 1.0, 30m → 0.625, 100m → 0.33
  const climbScore = 50 / (50 + walkClimb)

  return walkScore * 0.5 + transferScore * 0.3 + climbScore * 0.2
}

/**
 * Environmental score: based on CO2 emissions.
 * Walking/biking → 1.0, transit → ~0.7, driving → ~0.3
 */
export function scoreEnvironmental(trip: TripResponse): number {
  const totalCo2 = trip.tripStats.totalCo2 ?? 0
  if (totalCo2 <= 0) return 1
  // 0kg → 1.0, 0.25kg → 0.5 (≈1km driving), 1kg → 0.2
  return 0.25 / (0.25 + totalCo2)
}

/**
 * Safety score derived from GraphHopper edge segment data.
 *
 * Computes a distance-weighted average across all edge segments in
 * the trip. Each edge is scored 0-1 based on:
 *   - Road class (dedicated paths > residential > arterials > highways)
 *   - Surface quality (paved > gravel > dirt)
 *   - Bike infrastructure (bike network membership, bike priority)
 *   - Road environment (bridges/tunnels penalized slightly)
 *
 * Transit segments are scored as 1.0 (inherently safe). Segments
 * without edge data fall back to mode-based defaults:
 *   walking → 0.7, biking → 0.5, driving → 0.6, transit → 1.0
 */
export function scoreSafety(trip: TripResponse): number {
  let totalWeightedScore = 0
  let totalDistance = 0

  for (const segment of trip.segments) {
    // Transit is inherently safe — no road interaction
    if (segment.mode === 'transit') {
      totalWeightedScore += segment.distance * 1.0
      totalDistance += segment.distance
      continue
    }

    const edges = segment.edgeSegments
    if (!edges || edges.length === 0) {
      // No edge data — use mode-based default
      const defaultScore = MODE_SAFETY_DEFAULTS[segment.mode] ?? 0.5
      totalWeightedScore += segment.distance * defaultScore
      totalDistance += segment.distance
      continue
    }

    // Score each edge and weight by distance
    for (const edge of edges) {
      const edgeLength = (edge.endDistance ?? 0) - (edge.startDistance ?? 0)
      if (edgeLength <= 0) continue

      let edgeScore = 0.5 // baseline

      // Road class scoring
      edgeScore += ROAD_CLASS_SAFETY[edge.roadClass ?? ''] ?? 0

      // Surface scoring — paved is safe, unpaved less so
      edgeScore += (edge.surface && SURFACE_SAFETY[edge.surface]) || 0

      // Bike infrastructure bonus (for biking/walking modes)
      if (segment.mode === 'biking' || segment.mode === 'walking') {
        if (edge.bikeNetwork) edgeScore += 0.1
        if (edge.bikePriority != null && edge.bikePriority > 0.5) edgeScore += 0.1
      }

      // Road environment penalty
      if (edge.roadEnvironment === 'tunnel') edgeScore -= 0.1
      if (edge.roadEnvironment === 'ferry') edgeScore -= 0.05

      // Smoothness penalty for walking/cycling
      if (segment.mode !== 'driving') {
        edgeScore += SMOOTHNESS_SAFETY[edge.smoothness ?? ''] ?? 0
      }

      // Clamp to [0, 1]
      edgeScore = Math.max(0, Math.min(1, edgeScore))

      totalWeightedScore += edgeLength * edgeScore
      totalDistance += edgeLength
    }
  }

  if (totalDistance <= 0) return 0.5
  return totalWeightedScore / totalDistance
}

/** Default safety scores by mode when no edge data is available. */
export const MODE_SAFETY_DEFAULTS: Record<string, number> = {
  walking: 0.7,
  biking: 0.5,
  driving: 0.6,
  transit: 1.0,
}

/** Safety deltas by road class (added to 0.5 baseline). */
export const ROAD_CLASS_SAFETY: Record<string, number> = {
  // Dedicated paths — safest
  cycleway: 0.4,
  footway: 0.4,
  path: 0.3,
  pedestrian: 0.4,
  living_street: 0.3,
  // Residential — mostly safe
  residential: 0.2,
  service: 0.15,
  // Minor roads
  unclassified: 0.1,
  tertiary: 0.05,
  tertiary_link: 0.05,
  // Arterials — less safe for pedestrians/cyclists
  secondary: -0.05,
  secondary_link: -0.05,
  primary: -0.1,
  primary_link: -0.1,
  // High-speed roads — dangerous for non-motorized
  trunk: -0.2,
  trunk_link: -0.15,
  motorway: -0.3,
  motorway_link: -0.25,
  // Stairs — risky for wheels
  steps: -0.1,
  track: 0.0,
}

/** Safety deltas by surface category. */
export const SURFACE_SAFETY: Record<SurfaceCategory, number> = {
  paved_smooth: 0.1,
  paved: 0.05,
  paved_rough: -0.05,
  compacted: 0.0,
  gravel: -0.05,
  dirt: -0.1,
  path: -0.1,
  unknown: 0,
}

/** Safety deltas by smoothness. */
export const SMOOTHNESS_SAFETY: Record<string, number> = {
  excellent: 0.1,
  good: 0.05,
  intermediate: 0.0,
  bad: -0.1,
  very_bad: -0.15,
  horrible: -0.2,
}

/**
 * Compute the overall score as a weighted combination of dimensions.
 * Used for balanced mode and as tiebreaker in direct-ranking sorts.
 */
export function computeOverallScore(score: TripScore): number {
  const weights = getScoreWeights()
  return (
    score.time * weights.time +
    score.cost * weights.cost +
    score.comfort * weights.comfort +
    score.environmental * weights.environmental +
    score.safety * weights.safety
  )
}

/**
 * Balanced weight distribution for overall scoring.
 *
 * All named sort preferences (shortest, cheapest, greenest, etc.) use
 * direct ranking methods — they don't go through the weight system.
 * These weights are used only for balanced/default mode and as the
 * tiebreaker in direct-ranking sorts.
 *
 * Time is weighted highest so faster trips win in balanced mode.
 * The ratio-preserving time formula ensures a 10-min drive always
 * outranks a 54-min bike ride, while still allowing a slightly slower
 * but greener/cheaper trip to win when durations are close (~30%).
 */
export function getScoreWeights(): Record<
  keyof Omit<TripScore, 'overall'>,
  number
> {
  return {
    time: 0.45,
    cost: 0.10,
    comfort: 0.15,
    environmental: 0.15,
    safety: 0.15,
  }
}
