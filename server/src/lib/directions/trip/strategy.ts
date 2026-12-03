import type { Mode, SelectedMode, TripCandidate, TripResponse, Vehicle } from '../../../types/trip.types'

/** A leg that carries an already-chosen journey on to the next stop. */
export interface Continuation {
  strategy: string
  /** Whether the rider still holds the car or bike the strategy names. */
  carriesVehicle: boolean
}

/** A personal vehicle the rider still has with them between legs. */
export interface CarriedVehicle {
  mode: SelectedMode
  vehicle?: Vehicle
}

/** Distinct ways of making the first leg, each worth a whole journey. */
export function seedStrategies(candidates: TripCandidate[]): TripCandidate[] {
  const seen = new Set<string>()
  const seeds: TripCandidate[] = []
  for (const candidate of candidates) {
    const strategy = tripStrategy(candidate.trip)
    if (seen.has(strategy)) continue
    seen.add(strategy)
    seeds.push(candidate)
    if (seeds.length >= MAX_MULTI_STOP_STRATEGIES) break
  }
  return seeds
}

/**
 * The leg option that continues a journey planned this way.
 *
 * An exact strategy match is the journey carrying on unchanged. Failing
 * that, a leg holding a vehicle must keep using it — a two-block hop where
 * transit makes no sense is still ridden, not walked away from. Only a leg
 * that leaves the rider empty-handed may fall back to its own best.
 */
export function matchStrategy(
  candidates: TripCandidate[],
  strategy: string,
  carried: CarriedVehicle | null,
): TripResponse | null {
  const exact = candidates.find((c) => tripStrategy(c.trip) === strategy)
  if (exact) return exact.trip

  if (carried) {
    const keeps = candidates.find((c) =>
      c.trip.segments.some((s) => s.mode === carried.mode && s.ownership !== 'shared'),
    )
    return keeps?.trip ?? null
  }

  return candidates[0]?.trip ?? null
}

/**
 * Which access queries a leg still needs, given the journey it continues.
 *
 * The first leg surveys everything, because that survey is what offers the
 * rider their choices. Every leg after it is carrying one of those choices
 * forward, and each query it doesn't need is a MOTIS round trip saved —
 * multiplied by the strategies in flight and the stops still to come.
 */
export function continuationNeeds(continuation?: Continuation) {
  if (!continuation) {
    return { car: true, bikeCarry: true, bikeAccess: true, walkDirect: true, rideshare: true }
  }
  const { strategy, carriesVehicle } = continuation
  return {
    // Driving to a station and parking needs a car to drive; a journey
    // that already left one at the first station hasn't got it any more.
    car: carriesVehicle && strategy.startsWith('driving+transit'),
    bikeCarry: strategy === 'biking+transit:carry',
    bikeAccess: carriesVehicle
      && strategy.startsWith('biking+transit:')
      && strategy !== 'biking+transit:carry',
    walkDirect: false,
    rideshare: strategy.startsWith('rideshare'),
  }
}

/** The mode selection that can still produce a given strategy. */
export function strategyMode(strategy: string): SelectedMode | null {
  if (strategy.includes('transit')) return 'transit'
  if (strategy.startsWith('bikeshare') || strategy.startsWith('scootershare')) {
    return 'biking'
  }
  const modes: Record<string, SelectedMode> = {
    walking: 'walking', biking: 'biking', driving: 'driving',
    rideshare: 'rideshare',
  }
  return modes[strategy] ?? null
}

/**
 * The personal vehicle a trip leaves the rider holding, if any.
 *
 * A vehicle ridden to the end is still in hand. One parked near the stop
 * and walked away from is still the rider's, waiting where it was left, so
 * the next leg starts by walking back to it. One left at a station is
 * behind them, as is a shared bike, which ends docked.
 */
export function vehicleLeftInHand(
  trip: TripResponse,
): CarriedVehicle | null {
  if (trip.segments.some((s) => s.mode === 'transit')) return null
  const last = trip.segments.findLast((s) => s.mode !== 'walking')
  if (!last || last.ownership === 'shared') return null
  if (last.mode !== 'driving' && last.mode !== 'biking') return null

  const parked = last !== trip.segments[trip.segments.length - 1]
  if (!parked) {
    return {
      mode: last.mode,
      ...(last.vehicle && { vehicle: { ...last.vehicle, location: undefined } }),
    }
  }
  return {
    mode: last.mode,
    vehicle: {
      id: 'parked',
      type: last.mode === 'driving' ? 'car' : 'bike',
      ...last.vehicle,
      location: last.end.location,
    },
  }
}

/** Whole journeys a multi-stop trip offers. Each one costs a full plan per
 *  remaining stop, so this bounds the fan-out as stops are added. */
export const MAX_MULTI_STOP_STRATEGIES = 5

/**
 * Determine the dominant mode of a trip for quality filtering.
 *
 * Transit trips are sub-typed by access mode so that walk+transit,
 * bike+transit, and car+transit are counted separately in the per-mode
 * cap — they represent genuinely different travel strategies.
 *
 * Non-transit trips return their longest-duration mode.
 */
export function tripStrategy(trip: TripResponse): string {
  const hasTransit = trip.segments.some((s) => s.mode === 'transit')
  if (hasTransit) {
    const vehicleIndex = trip.segments.findIndex(
      (s) => s.mode !== 'walking' && s.mode !== 'transit',
    )
    if (vehicleIndex === -1) return 'transit'

    // Riding to the station, riding away from it, riding between legs and
    // carrying the bike through are four different trips, and a dock bike is
    // not your own bike.
    const vehicle = trip.segments[vehicleIndex]
    const lastVehicleIndex = trip.segments.findLastIndex(
      (s) => s.mode !== 'walking' && s.mode !== 'transit',
    )
    const firstTransit = trip.segments.findIndex((s) => s.mode === 'transit')
    const lastTransit = trip.segments.findLastIndex((s) => s.mode === 'transit')
    const ridesBefore = vehicleIndex < firstTransit
    const ridesAfter = lastVehicleIndex > lastTransit
    const leg =
      ridesBefore && ridesAfter
        ? 'carry'
        : ridesBefore
          ? 'access'
          : ridesAfter
            ? 'egress'
            : 'transfer'
    const owner = vehicle.ownership === 'shared' ? '-shared' : ''
    return `${vehicle.mode}${owner}+transit:${leg}`
  }

  // Shared bike/scooter is its own strategy — a vehicle you fetch from a
  // dock, distinct from a personal bike. Scope the slot by operator so a
  // shared ride is never dropped as a near-duplicate of cycling, and two
  // operators' offers (different pricing) are shown side by side.
  const shared = trip.segments.find((s) => s.ownership === 'shared')
  if (shared) {
    const det = shared.details?.sharedMobilityDetails
    const kind = det?.vehicleType === 'scooter' ? 'scootershare' : 'bikeshare'
    return det?.provider ? `${kind}:${det.provider}` : kind
  }

  const durations: Partial<Record<Mode, number>> = {}
  for (const seg of trip.segments) {
    durations[seg.mode] = (durations[seg.mode] || 0) + seg.duration
  }

  let best: Mode = trip.segments[0]?.mode || 'walking'
  let max = 0
  for (const [mode, dur] of Object.entries(durations)) {
    if (dur! > max) {
      max = dur!
      best = mode as Mode
    }
  }
  return best
}

/**
 * A trip's distinct-routing key: the access mode (when not walking) plus
 * the ordered transit line names — e.g. "3", "2>F", "bike:A". Two trips
 * with the same signature are the same "way" (different departures); the
 * filter keeps only the best-ranked one.
 */
export function transitSignature(trip: TripResponse): string {
  const lines = trip.segments
    .filter((s) => s.mode === 'transit')
    .map((s) => {
      const td = s.details?.transitDetails
      return td?.shortName || td?.route?.shortName || td?.route?.id || '?'
    })
  const access = trip.segments.find(
    (s) => s.mode !== 'walking' && s.mode !== 'transit',
  )?.mode
  return (access ? `${access}:` : '') + lines.join('>')
}
