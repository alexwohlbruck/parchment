import { LngLat } from 'maplibre-gl'
import type { Waypoint } from '@/types/map.types'
import type { Place } from '@/types/place.types'
import type { DirectionsUrlWaypoint } from '@/lib/directions/directions-url'

/**
 * Waypoints for a shared link. A link carries a label and, where the waypoint
 * had one, a place id: the stub renders at once and the id lets the real
 * record be fetched afterwards.
 */
export function sharedLinkWaypoints(shared: DirectionsUrlWaypoint[]): Waypoint[] {
  return shared.map((w, i) => ({
    lngLat: new LngLat(w.lng, w.lat),
    place: w.label || w.id
      ? ({
          id: w.id || `shared-wp-${i}`,
          name: { value: w.label ?? '' },
          geometry: {
            value: { type: 'point', center: { lat: w.lat, lng: w.lng } },
          },
          externalIds: {},
          address: null,
          placeType: { value: 'shared_location' },
        } as unknown as Place)
      : null,
  })) as Waypoint[]
}
