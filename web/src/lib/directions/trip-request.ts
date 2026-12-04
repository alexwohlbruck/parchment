import type { Waypoint } from '@/types/map.types'
import type { Place } from '@/types/place.types'
import { getSearchResultName } from '@/lib/search/search-result'
import { constraintRequestFields } from '@/lib/directions/waypoint-time'
import { CURRENT_LOCATION_ID } from '@/lib/directions/current-location'

interface KeyInputs {
  mode: string
  sort: string
  excludedModes: string[]
  departureTime: string | null | undefined
  preferences: unknown
}

/** Identifies a search, so the same inputs are not planned twice. */
export function tripRequestKey(wps: Waypoint[], inputs: KeyInputs): string {
  const coords = wps
    .filter(wp => wp.lngLat)
    .map(wp => `${wp.lngLat!.lat},${wp.lngLat!.lng}`)
    .join(';')
  return `${coords}|${inputs.mode}|${inputs.sort}|${inputs.excludedModes.join(',')}|${inputs.departureTime || ''}|${JSON.stringify(inputs.preferences)}`
}

interface KnownVehicle {
  id: string
  type: string
  energyType?: string | null
  name?: string | null
  lastKnownLocation?: { lat: number; lng: number } | null
}

/** The vehicles with a known position, as the planner takes them. */
export function locatedVehicles<V extends KnownVehicle>(vehicles: V[]) {
  return vehicles
    .filter((v) => v.lastKnownLocation)
    .map((v) => ({
      id: v.id,
      type: v.type as V['type'],
      energyType: (v.energyType ?? undefined) as NonNullable<V['energyType']> | undefined,
      name: v.name ?? undefined,
      location: v.lastKnownLocation! as NonNullable<V['lastKnownLocation']>,
    }))
}

/** The address line the router snaps onto, so a building is reached from its own street. */
function waypointAddress(place?: Place) {
  const address = place?.address?.value
  return address?.street1 || address?.formatted || undefined
}

interface RequestInputs<M, V, P> {
  selectedMode: M
  sort: string
  excludedModes: string[]
  availableVehicles: V[]
  routingPreferences: P
  departureTime: string | null | undefined
  /** Heading and speed at the origin, sent when the trip starts from the current location. */
  originMotion: object | null | undefined | false
  requestId: string
}

/**
 * Build the API request for a run of waypoints.
 *
 * Uses getSearchResultName so reverse-geocoded map-clicks (which often have
 * no place.name but do have an address) still produce a useful label —
 * the same helper the waypoint input uses.
 */
export function tripRequest<M extends string, V, P>(
  wps: Waypoint[],
  inputs: RequestInputs<M, V, P>,
) {
  return {
    waypoints: wps.map((wp, i) => ({
      location: { lat: wp.lngLat!.lat, lng: wp.lngLat!.lng },
      type:
        i === 0
          ? 'origin'
          : i === wps.length - 1
            ? 'destination'
            : 'via',
      label: wp.place ? getSearchResultName(wp.place as Place) : '',
      address: waypointAddress(wp.place as Place | undefined),
      // Per-waypoint time constraints
      ...constraintRequestFields(wp.timeConstraint),
      ...(i === 0 && wp.place?.id === CURRENT_LOCATION_ID && inputs.originMotion),
    })),
    selectedMode: inputs.selectedMode,
    ...(inputs.sort !== 'balanced' && { sortPreference: inputs.sort }),
    excludedModes: inputs.excludedModes,
    availableVehicles: inputs.availableVehicles,
    routingPreferences: inputs.routingPreferences,
    ...(inputs.departureTime && { preferredDepartureTime: inputs.departureTime }),
    requestId: inputs.requestId,
  }
}
