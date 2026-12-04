import type { LocationQuery } from 'vue-router'
import { parseDirectionsQuery } from '@/lib/directions/directions-url'
import { tripSignature } from '@/lib/directions/trip-signature'
import type { TripRequestQuery } from '@/types/saved-trip.types'

/** Query keys that address one stored copy of a trip rather than describe it. */
const COPY_KEYS = new Set(['pt', 'st'])

/** The planning inputs from a trip URL, without any stored copy's address. */
export function tripRequestQuery(query: LocationQuery): TripRequestQuery {
  const request: TripRequestQuery = {}
  for (const [key, value] of Object.entries(query)) {
    if (COPY_KEYS.has(key) || value == null) continue
    const values = (Array.isArray(value) ? value : [value]).filter((v): v is string => v != null)
    request[key] = Array.isArray(value) ? values : values[0]
  }
  return request
}

interface KeyedTrip {
  segments?: Parameters<typeof tripSignature>[0]
  startTime: string | Date
}

/** The same way to go, between the same places, leaving at the same time. */
export function savedTripKey(request: TripRequestQuery, trip: KeyedTrip): string {
  const waypoints = [request.wp ?? []].flat().join('|')
  return [waypoints, tripSignature(trip.segments), new Date(trip.startTime).getTime()].join('#')
}

/** First and last waypoint labels, for naming a trip. */
export function tripEndpoints(request: TripRequestQuery): { from?: string; to?: string } {
  const waypoints = parseDirectionsQuery(request)?.waypoints ?? []
  return { from: waypoints[0]?.label, to: waypoints.at(-1)?.label }
}
