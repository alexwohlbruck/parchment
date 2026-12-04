import type { SortPreference, TripResponse, TripScore } from '../../../types/trip.types'
import { transitSignature, tripStrategy } from './strategy'

/** A farther dock must save at least this much total time to displace
 *  the closest one — walking past a perfectly good bike needs a payoff. */
export const SHARED_WALK_TRADE_SEC = 180

/**
 * Reduce direct shared-vehicle candidates to one ride per operator product.
 *
 * Drops the transit itineraries the direct query returns as a side effect,
 * then groups pure shared rides by operator + vehicle kind: several dock
 * pairings of the same system are near-duplicates to a rider. Within a
 * group, the closest dock (least walking) wins by default; a farther dock
 * displaces it only when it actually saves meaningful total time — e.g.
 * the extra walk is toward the destination and the ride nets out faster.
 * Distinct operators each keep their best ride — different pricing is
 * worth comparing.
 *
 * MOTIS only generates candidates from docks with GBFS-reported available
 * vehicles, so "closest" here already means closest *usable* dock.
 */
export function selectSharedRides(trips: TripResponse[]): TripResponse[] {
  const pure = trips.filter(
    (t) =>
      t.segments.some((s) => s.ownership === 'shared') &&
      !t.segments.some((s) => s.mode === 'transit'),
  )

  const walkSec = (t: TripResponse) =>
    t.segments.reduce(
      (sum, s) => (s.mode === 'walking' ? sum + s.duration : sum),
      0,
    )

  const groups = new Map<string, TripResponse[]>()
  for (const trip of pure) {
    const det = trip.segments.find((s) => s.details?.sharedMobilityDetails)
      ?.details?.sharedMobilityDetails
    const key = `${det?.provider ?? 'unknown'}:${det?.vehicleType ?? 'vehicle'}`
    groups.set(key, [...(groups.get(key) ?? []), trip])
  }

  const selected: TripResponse[] = []
  for (const candidates of groups.values()) {
    const leastWalk = candidates.reduce((a, b) =>
      walkSec(b) < walkSec(a) ||
      (walkSec(b) === walkSec(a) &&
        b.tripStats.totalDuration < a.tripStats.totalDuration)
        ? b
        : a,
    )
    // A farther-walk candidate wins only by beating the closest dock's
    // total time by the trade threshold; among those, fastest wins.
    const fasterTrade = candidates
      .filter(
        (c) =>
          c.tripStats.totalDuration <=
          leastWalk.tripStats.totalDuration - SHARED_WALK_TRADE_SEC,
      )
      .sort((a, b) => a.tripStats.totalDuration - b.tripStats.totalDuration)[0]
    selected.push(fasterTrade ?? leastWalk)
  }
  return selected
}

export const MAX_TRIPS = 18

/**
 * Filter to quality trips only. Keeps up to MAX_TRIPS, dropping trips that
 * are clearly worse than the best option in every meaningful way.
 *
 * Rules:
 * 1. Quality floor — drop trips >4× the fastest AND >60 min
 * 2. Transit — one trip per access strategy, then the best-ranked trip
 *    per distinct line signature (e.g. "3", "2>F", "bike:A"). A dense
 *    network has many real alternatives; show them rather than two.
 * 3. Non-transit — max MAX_PER_MODE per mode + near-duplicate removal.
 */
export const QUALITY_FLOOR_SECONDS = 60 * 60 // 60 minutes

export const MAX_PER_MODE = 2

/** Distinct transit routings (by line signature) to surface. */
export const MAX_TRANSIT_OPTIONS = 8

/** Walk+transit routings kept however many other strategies took a slot.
 *  Most riders walk to transit, so most of the shortlist stays theirs. */
export const MIN_WALK_TRANSIT_OPTIONS = 5

export function filterQualityTrips(
  sorted: Array<{ trip: TripResponse; score: TripScore; rank: number }>,
  sortPreference?: SortPreference,
  oneOfEachStrategy = false,
): Array<{ trip: TripResponse; score: TripScore; rank: number }> {
  if (sorted.length <= 2) return sorted

  const shortestDuration = Math.min(
    ...sorted.map((c) => c.trip.tripStats.totalDuration),
  )

  // Transit: keep the best-ranked trip per distinct line signature, so a
  // dense network surfaces its many real alternatives (3 vs 4 vs A→D vs
  // F…) instead of two near-identical departures. `sorted` is already in
  // the active ranking order (balanced score, or the named sort), so the
  // first trip seen for a signature is its best representative.
  const transitPreferred = new Set<typeof sorted[number]>()
  const seenSignatures = new Set<string>()

  // Strategies first: one slot for each way of reaching transit, before any
  // are spent on alternatives within a strategy. Walk+transit dominates the
  // ranking in a dense network and would otherwise take every slot, hiding
  // park-and-ride and bike-to-station entirely.
  const seenStrategies = new Set<string>()
  for (const c of sorted) {
    const strategy = tripStrategy(c.trip)
    if (!strategy.includes('transit')) continue
    if (seenStrategies.has(strategy)) continue
    seenStrategies.add(strategy)
    seenSignatures.add(transitSignature(c.trip))
    transitPreferred.add(c)
  }

  // Multi is a survey of what's possible, so it stops at one per strategy.
  // A transit-only search is a shortlist of departures, and there the
  // remaining slots go to genuinely different lines — walk+transit's first,
  // so the strategy representatives can't crowd its lines out.
  if (!oneOfEachStrategy) {
    const walkTransitCount = () =>
      [...transitPreferred].filter((c) => tripStrategy(c.trip) === 'transit').length
    const addDistinct = (accepts: (strategy: string) => boolean, full: () => boolean) => {
      for (const c of sorted) {
        if (full()) return
        const strategy = tripStrategy(c.trip)
        if (!strategy.includes('transit') || !accepts(strategy)) continue
        const sig = transitSignature(c.trip)
        if (seenSignatures.has(sig)) continue
        seenSignatures.add(sig)
        transitPreferred.add(c)
      }
    }
    addDistinct(
      (strategy) => strategy === 'transit',
      () => walkTransitCount() >= MIN_WALK_TRANSIT_OPTIONS,
    )
    addDistinct(
      () => true,
      () => transitPreferred.size >= MAX_TRANSIT_OPTIONS,
    )
  }

  // Pre-select the best trip per mode so we always show at least one
  // representative for each mode, even if it's much slower than driving.
  const bestPerMode = new Set<typeof sorted[number]>()
  const seenModes = new Set<string>()
  for (const c of sorted) {
    const mode = tripStrategy(c.trip)
    if (!seenModes.has(mode)) {
      seenModes.add(mode)
      bestPerMode.add(c)
    }
  }

  const kept: typeof sorted = []
  const modeCounts: Record<string, number> = {}

  for (const c of sorted) {
    const dur = c.trip.tripStats.totalDuration
    const mode = tripStrategy(c.trip)

    // Trips under 1 hour are always reasonable — never filter them.
    // Long trips are filtered if they're > 4× the fastest option,
    // UNLESS they're the best trip for their mode — always keep one
    // representative per mode so users see all their options.
    if (
      dur > QUALITY_FLOOR_SECONDS &&
      dur > shortestDuration * 4 &&
      !bestPerMode.has(c)
    ) {
      continue
    }

    if (mode.includes('transit')) {
      // Transit variety is governed by line-signature dedup above.
      if (!transitPreferred.has(c)) continue
    } else {
      // Non-transit: cap per mode and drop near-duplicates (same mode,
      // duration within 5%).
      if ((modeCounts[mode] || 0) >= MAX_PER_MODE) continue
      const dominated = kept.some((k) => {
        if (tripStrategy(k.trip) !== mode) return false
        const durRatio = dur / Math.max(k.trip.tripStats.totalDuration, 1)
        return durRatio > 0.95 && durRatio < 1.05
      })
      if (dominated) continue
    }

    kept.push(c)
    modeCounts[mode] = (modeCounts[mode] || 0) + 1
    if (kept.length >= MAX_TRIPS) break
  }

  return kept
}
