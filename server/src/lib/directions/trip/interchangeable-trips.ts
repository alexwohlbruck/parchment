import type { SortPreference, TransitRoute, TransitRouteType, TripResponse } from '../../../types/trip.types'
import { SORT_METRICS } from './ranking'

/**
 * Collapse trips that are identical except for an interchangeable transit
 * route — same board→…→alight stop sequence and direction, different route
 * id (the 4 and the 5 sharing express tracks). The survivor is the one
 * scoreAndOrder would rank first, and gains `routeOptions` on each merged
 * transit leg; the trip-detail board later unions their schedules.
 *
 * Trips merge only when EVERY corresponding segment matches: non-transit
 * legs by mode + endpoints + distance (so genuinely different drives/walks
 * never collapse), transit legs by exact stop sequence (so an express never
 * merges with a local, and routes sharing track merge only on the segment
 * before they branch — past the divergence the sequences differ). The
 * express→local-transfer case falls out for free: each leg is keyed
 * independently, so the express legs merge and the local leg stays put.
 */
export function mergeInterchangeableTrips(
  trips: TripResponse[],
  sortPreference?: SortPreference,
  arriveBy = false,
): TripResponse[] {
  const groups = new Map<string, TripResponse[]>()
  for (const trip of trips) {
    const sig = tripMergeSignature(trip)
    const existing = groups.get(sig)
    if (existing) existing.push(trip)
    else groups.set(sig, [trip])
  }
  const out: TripResponse[] = []
  for (const group of groups.values()) {
    out.push(group.length === 1 ? group[0] : mergeTripGroup(group, sortPreference, arriveBy))
  }
  return out
}

/**
 * Route-agnostic trip signature: two trips share it iff they are the same
 * journey up to interchangeable transit routes. Transit legs contribute
 * their full stop-id sequence (+ direction) but NOT the route; non-transit
 * legs contribute mode + rounded endpoints + distance so different paths stay
 * distinct while the identical access/egress walks of two interchangeable
 * transit trips collapse together.
 */
export function tripMergeSignature(trip: TripResponse): string {
  return trip.segments
    .map((seg) => {
      if (seg.mode === 'transit') {
        const td = seg.details?.transitDetails
        const stops = td?.stops?.length
          ? td.stops.map((s) => s.id).join('>')
          : `${td?.departureStop?.id ?? ''}>${td?.arrivalStop?.id ?? ''}`
        return `T:${stops}|d${td?.trip?.direction ?? ''}`
      }
      const a = seg.start?.location
      const b = seg.end?.location
      const r = (n?: number) => (n == null ? '' : n.toFixed(4))
      return `${seg.mode}:${r(a?.lat)},${r(a?.lng)}>${r(b?.lat)},${r(b?.lng)}:${Math.round(seg.distance ?? 0)}`
    })
    .join('|')
}

/**
 * Merge a group of interchangeable trips into its best departure,
 * annotating each transit leg with the full set of routes that serve it.
 * Also de-duplicates repeated departures of the same route, since those
 * share the signature too.
 */
export function mergeTripGroup(
  group: TripResponse[],
  sortPreference?: SortPreference,
  arriveBy = false,
): TripResponse {
  const survivor = group.reduce((a, b) =>
    betterDeparture(a, b, sortPreference, arriveBy))
  survivor.segments = survivor.segments.map((seg, idx) => {
    if (seg.mode !== 'transit' || !seg.details?.transitDetails) return seg
    if (!offersRouteOptions(seg.details.transitDetails.route.type)) return seg
    const byKey = new Map<string, TransitRoute>()
    // Dedupe by shortName, NOT id: the GTFS-derived set carries raw route ids
    // ("2") while a MOTIS leg's route id is feed-prefixed ("5_2"), so keying
    // by id would list the same line twice. shortName is also what the board
    // renders and filters by.
    const keyOf = (r: TransitRoute) => r.shortName || r.id || ''
    // Seed with the GTFS-derived interchangeable set barrelman attached, so a
    // line MOTIS never returned is still offered as a fallback.
    for (const r of seg.details.transitDetails.routeOptions ?? []) {
      byKey.set(keyOf(r), r)
    }
    for (const trip of group) {
      const route = trip.segments[idx]?.details?.transitDetails?.route
      if (route) byKey.set(keyOf(route), route)
    }
    if (byKey.size <= 1) return seg
    const routeOptions = [...byKey.values()].sort((x, y) =>
      (x.shortName ?? '').localeCompare(y.shortName ?? '', undefined, {
        numeric: true,
      }),
    )
    return {
      ...seg,
      details: {
        ...seg.details,
        transitDetails: { ...seg.details.transitDetails, routeOptions },
      },
    }
  })
  return survivor
}

/**
 * The better of two departures of one journey, by the keys scoreAndOrder
 * ranks on: the named sort's metric, then for an unsorted arrive-by the
 * latest departure, otherwise the earliest arrival, then the shorter ride.
 */
export function betterDeparture(
  a: TripResponse,
  b: TripResponse,
  sortPreference: SortPreference | undefined,
  arriveBy: boolean,
): TripResponse {
  const ms = (iso: string) => new Date(iso).getTime()
  const keys: Array<(t: TripResponse) => number> = [
    (t) => (sortPreference ? SORT_METRICS[sortPreference]({ trip: t }) : 0),
    arriveBy && !sortPreference
      ? (t) => -ms(t.earliestStartTime)
      : (t) => ms(t.latestEndTime),
    (t) => t.tripStats.totalDuration,
  ]
  for (const key of keys) {
    const d = key(a) - key(b)
    if (d < 0) return a
    if (d > 0) return b
  }
  return a
}

/**
 * Commuter rail branches share a trunk but not a destination, and their
 * short names are train numbers, so a rail leg names the one train boarded.
 */
export function offersRouteOptions(type: TransitRouteType | undefined): boolean {
  return type !== 'rail'
}
