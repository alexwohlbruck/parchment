// 139 Rogers Ave, Brooklyn, and the church on the corner lot next door.

import type { Place } from '../../types/place.types'
import type { Coordinate } from '../../types/unified-routing.types'
import type { SavedPlace } from './stop-name'

type Box = { south: number; north: number; west: number; east: number }

function ring({ south, north, west, east }: Box): Coordinate[] {
  return [
    { lat: south, lng: west },
    { lat: south, lng: east },
    { lat: north, lng: east },
    { lat: north, lng: west },
    { lat: south, lng: west },
  ]
}

function attributed<T>(value: T) {
  return { value, sourceId: 'osm', timestamp: '' } as any
}

export function area(
  osmId: string,
  name: string | null,
  presetId: string,
  box: Box,
  address?: { street1?: string; locality?: string },
): Partial<Place> {
  return {
    externalIds: { osm: osmId },
    name: attributed(name),
    icon: { presetId } as any,
    address: address ? attributed(address) : null,
    geometry: attributed({
      type: 'polygon',
      center: { lat: (box.south + box.north) / 2, lng: (box.west + box.east) / 2 },
      rings: [ring(box)],
      bounds: { minLat: box.south, maxLat: box.north, minLng: box.west, maxLng: box.east },
    }),
  }
}

export function point(
  osmId: string,
  name: string | null,
  presetId: string | undefined,
  at: Coordinate,
  address?: { street1?: string; locality?: string },
): Partial<Place> {
  return {
    externalIds: { osm: osmId },
    name: attributed(name),
    icon: presetId ? ({ presetId } as any) : undefined,
    address: address ? attributed(address) : null,
    geometry: attributed({ type: 'point', center: at }),
  }
}

/** Where the phone sat overnight, inside the house. */
export const STAY = { lat: 40.6762, lng: -73.953 }

const HOUSE_ADDRESS = { street1: '139 Rogers Avenue', locality: 'Brooklyn' }

export const HOUSE = area(
  'way/1001',
  '139 Rogers Avenue',
  'building/house',
  { south: 40.67615, north: 40.67625, west: -73.95308, east: -73.95292 },
  HOUSE_ADDRESS,
)

export const CHURCH = area(
  'way/1002',
  'Judah International Christian Center',
  'amenity/place_of_worship/christian',
  { south: 40.67627, north: 40.67645, west: -73.95312, east: -73.95288 },
  { street1: '771 Park Place', locality: 'Brooklyn' },
)

/** The church's geocoder node, 12 m from the stay: nearer than any address point. */
export const CHURCH_NODE = point(
  'node/2002',
  'Judah International Christian Center',
  'amenity/place_of_worship/christian',
  { lat: 40.67631, lng: -73.953 },
  { street1: '771 Park Place', locality: 'Brooklyn' },
)

export const ADDRESS_POINT = point('oa/139', '139 Rogers Avenue', undefined, { lat: 40.6762, lng: -73.95318 }, HOUSE_ADDRESS)

/** Reverse geocoding at the stay, nearest first, as Barrelman returns it. */
export const PLACES_AT_STAY = [CHURCH_NODE, CHURCH, HOUSE, ADDRESS_POINT]

export const HOME: SavedPlace = {
  id: 'bm-home',
  name: '139 Rogers Ave',
  frequentType: 'home',
  lat: 40.67622,
  lng: -73.9531,
}
