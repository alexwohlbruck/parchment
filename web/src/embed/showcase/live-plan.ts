/**
 * The reader's city, as the host page has planned it, for the showcases
 * about getting around.
 *
 * The host (the landing page) asks the API itself, the moment it loads,
 * for the one city its whole story is told in: the trip the Directions
 * chapter lists, the trip the Transit chapter's meter walks, and what Search
 * finds for each amenity. It hands that here (`live-data`) once the frame is
 * ready. The frames never ask the API themselves, and never pick a city of
 * their own: every chapter shows the one the host chose. (Its data is the
 * planner's own answer, or, when the city could not be planned, the host's
 * recording of New York — and then the host tells the whole story there.)
 *
 * Here it is mapped into what the app's own components take, exactly as the
 * app maps it (`mapCandidate`, the curated line colours).
 *
 * With no `near` in the frame's address there is no host story: a showcase
 * shows its own fixture, as before.
 */
import type { TripOption, TripsResponse } from '@/types/directions.types'
import { WaypointType } from '@/types/directions.types'
import type { Place as AppPlace } from '@/types/place.types'
import { mapCandidate } from '@/lib/directions/trip-response'
import { withCuratedTripColors } from '@/services/transit/portolan/portolan-bullets.service'
import type { EmbedLivePlans } from '../protocol'
import { onHostCommand } from '../host'

export interface Place {
  name: string
  lat: number
  lng: number
}

export interface CityPair {
  city: string
  origin: Place
  destination: Place
}

/** Whether the host is telling a story in a city of its own (`near` in the address). */
export function hostCity(): boolean {
  return new URLSearchParams(location.search).has('near')
}

/** The host's plans for its city, as they arrive (and again if it re-plans). */
export function onLiveData(handler: (plans: EmbedLivePlans) => void) {
  return onHostCommand(cmd => {
    if (cmd.type === 'live-data') handler(cmd.plans)
  })
}

export function metres(a: { lat: number; lng: number }, b: { lat: number; lng: number }) {
  const k = Math.cos((((a.lat + b.lat) / 2) * Math.PI) / 180)
  return Math.hypot((b.lng - a.lng) * k, b.lat - a.lat) * 111_320
}

/** Resolves with `fallback` if `promise` has not settled in `ms`. */
function within<T>(promise: Promise<T>, ms: number, fallback: T): Promise<T> {
  return Promise.race([promise, new Promise<T>(resolve => setTimeout(() => resolve(fallback), ms))])
}

/**
 * The planner's answer between the pair's ends, as the app's list holds it,
 * or null when it has none. A fixed plan (`request.departureTime`), so the
 * list counts down rather than re-planning.
 */
export async function fromPlanner(data: unknown, pair: CityPair): Promise<TripsResponse | null> {
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const res = data as any
  if (!res?.trips?.length) return null
  try {
    const now = new Date(res.request?.timestamp ?? Date.now())
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    const mapped = res.trips.map((c: any, i: number) => mapCandidate(c, i)) as TripOption[]
    // The curated colours want the transit indexes; a slow index should not hold the list up.
    const trips = await within(withCuratedTripColors(mapped).catch(() => mapped), 4_000, mapped)
    return {
      request: {
        waypoints: [pair.origin, pair.destination].map((p, i) => ({
          id: `wp-${i}`,
          coordinate: { lat: p.lat, lng: p.lng },
          type: WaypointType.STOP,
          name: p.name,
        })),
        departureTime: now,
      },
      trips,
      earliestStart: res.trips[0]?.trip.earliestStartTime ?? now.toISOString(),
      latestEnd: res.trips[0]?.trip.latestEndTime ?? new Date(now.getTime() + 3_600_000).toISOString(),
      metadata: res.metadata,
    } as unknown as TripsResponse
  } catch {
    return null
  }
}

/** The places a search found, as the result rows take them. */
export function placesFrom(found: EmbedLivePlans['places'][string] | undefined) {
  return (found ?? []) as unknown as { place: AppPlace; meters: number }[]
}

/** The plan's middle, [lng, lat]: where a map should start. */
export function planCenter(plan: TripsResponse): [number, number] {
  const pts = plan.request.waypoints.map(w => w.coordinate)
  const lng = pts.reduce((s, p) => s + p.lng, 0) / pts.length
  const lat = pts.reduce((s, p) => s + p.lat, 0) / pts.length
  return [lng, lat]
}

/**
 * The plan as a message can carry it: plain data, and only what a map draws —
 * the lines, the modes and colours, the stops.
 */
export function forMap(plan: TripsResponse): TripsResponse {
  const DROP = new Set(['laneGeometry', 'lanePlan', 'edgeSegments', 'structures', 'hazards'])
  return JSON.parse(
    JSON.stringify(plan, (key, value) => (DROP.has(key) ? undefined : value)),
  ) as TripsResponse
}

/** The recommended trip, as the app shows first. */
export function recommended(plan: TripsResponse): TripOption | undefined {
  return plan.trips.find(t => t.isRecommended) ?? plan.trips[0]
}
