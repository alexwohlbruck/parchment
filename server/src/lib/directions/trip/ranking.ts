import type { SortPreference, TripRequest, TripResponse, TripScore } from '../../../types/trip.types'
import { arrivalCostSec, computeOverallScore, missPenaltySec, scoreTrip } from './scoring'

/**
 * Primary metric per named sort preference. Lower is better for every
 * metric (rankByMetric normalizes accordingly).
 */
export const SORT_METRICS: Record<
  SortPreference,
  (c: { trip: TripResponse }) => number
> = {
  earliest_arrival: (c) =>
    c.trip.segments.length
      ? new Date(c.trip.segments[c.trip.segments.length - 1].endTime).getTime()
      : Infinity,
  shortest: (c) => c.trip.tripStats.totalDuration + (missPenaltySec.get(c.trip) ?? 0),
  cheapest: (c) => c.trip.tripStats.totalCost?.value ?? 0,
  greenest: (c) => c.trip.tripStats.totalCo2 ?? 0,
  fewest_transfers: (c) => c.trip.tripStats.totalTransfers ?? 0,
  least_walking: (c) => c.trip.tripStats.totalWalkingDistance ?? 0,
}

/**
 * Score every candidate and put the best first.
 *
 * The reference time is when the rider wants to set off, so a transit trip
 * that doesn't leave for six hours scores worse than an immediate drive.
 */
export function scoreAndOrder(
  request: TripRequest,
  trips: TripResponse[],
  /**
   * Set when these candidates were planned backwards onto a deadline, so
   * they all land near it and the best is whichever leaves latest. A chain
   * is planned forwards from the departure instead — its journeys all leave
   * at once, so ranking them that way would say nothing.
   */
  arrivalTarget: string | null = null,
): Array<{ trip: TripResponse; score: TripScore; rank: number }> {
  const referenceTime =
    request.preferredDepartureTime || new Date().toISOString()

  const scored = trips.map((trip) => {
    const score = scoreTrip(trip, referenceTime)
    return {
      trip,
      score: { ...score, overall: computeOverallScore(score) },
      rank: 0,
    }
  })

  // All named sort preferences use direct ranking — the primary metric
  // determines order, with balanced score as a tiebreaker. Only the
  // default "balanced" mode uses the weighted scoring system.
  if (request.sortPreference) {
    rankByMetric(scored, SORT_METRICS[request.sortPreference])
  } else if (arrivalTarget) {
    // Arrive-by with no explicit sort: all candidates land near the
    // target, so prefer the one that lets the user leave latest.
    rankByMetric(scored, (c) =>
      c.trip.segments.length
        ? -new Date(c.trip.segments[0].startTime).getTime()
        : Infinity,
    )
  } else {
    // Balanced mode: a trip several times slower than the best option is
    // dominated no matter how cheap or green it is — a 100-min walk must
    // not outrank a 20-min drive on perfect cost/CO2 sub-scores.
    applyDurationDominance(scored, referenceTime)
  }

  return scored.sort((a, b) => b.score.overall - a.score.overall)
}

/**
 * Direct ranking: overwrite each candidate's overall score with its
 * min-max-normalized primary metric (lower metric = higher score), plus
 * the balanced weighted score scaled down to a pure tiebreaker.
 * Non-finite metric values rank last.
 */
export function rankByMetric(
  candidates: Array<{ trip: TripResponse; score: TripScore }>,
  metric: (c: { trip: TripResponse; score: TripScore }) => number,
): void {
  if (candidates.length === 0) return

  const values = candidates.map(metric)
  const finite = values.filter((v) => Number.isFinite(v))
  if (finite.length === 0) return

  const min = Math.min(...finite)
  const max = Math.max(...finite)
  const range = max - min

  candidates.forEach((c, i) => {
    const v = values[i]
    const primary = !Number.isFinite(v)
      ? 0
      : range === 0
        ? 1
        : 1 - (v - min) / range
    c.score.overall = primary + computeOverallScore(c.score) * 0.001
  })
}

/** Duration ratio (vs the fastest candidate) tolerated before a trip's
 *  balanced score starts shrinking. ~50% slower is a fair trade for a
 *  cheaper or greener trip; beyond that, slowness dominates. */
export const DURATION_DOMINANCE_GRACE = 1.5

/**
 * Scale balanced scores by relative duration. Non-time dimensions (cost,
 * CO2, comfort) are absolute, so a very slow trip can hoard near-perfect
 * sub-scores — a 100-minute walk scores 1.0 on cost/CO2/comfort and ends
 * up ranked above a 20-minute drive. Dividing by how far a trip exceeds
 * 1.5× the fastest option restores time dominance while leaving close
 * calls (within ~50%) to the weighted trade-off.
 *
 * Durations count from the reference time, so a short ride that leaves in
 * two hours is the slow option, not the yardstick.
 */
export function applyDurationDominance(
  scored: Array<{ trip: TripResponse; score: TripScore }>,
  referenceTime?: string,
): void {
  if (scored.length < 2) return
  const cost = (c: { trip: TripResponse }) => arrivalCostSec(c.trip, referenceTime)
  const fastest = Math.min(...scored.map(cost))
  if (!Number.isFinite(fastest) || fastest <= 0) return
  for (const c of scored) {
    const ratio = cost(c) / fastest
    if (ratio > DURATION_DOMINANCE_GRACE) {
      c.score.overall *= DURATION_DOMINANCE_GRACE / ratio
    }
  }
}
