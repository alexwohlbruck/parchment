import { LngLat } from 'maplibre-gl'
import type { Waypoint } from '@/types/map.types'
import type { Place } from '@/types/place.types'

export const CURRENT_LOCATION_ID = 'current-location'

interface Fix {
  latitude: number | null
  longitude: number | null
}

/** Whether the geolocation reading is a real position: vueuse reports Infinity until the first fix. */
export function hasUsableFix(coords: Fix): coords is { latitude: number; longitude: number } {
  return !!coords.latitude && !!coords.longitude && coords.latitude !== Infinity && coords.longitude !== Infinity
}

/** The "Current location" waypoint at a position the caller already knows. */
export function currentLocationWaypoint(lat: number, lng: number): Waypoint {
  const place = {
    id: CURRENT_LOCATION_ID,
    name: { value: 'Current location' },
    geometry: { value: { type: 'point', center: { lat, lng } } },
    externalIds: {},
    address: null,
    placeType: { value: 'current_location' },
  } as Place
  return { lngLat: new LngLat(lng, lat), place }
}
