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

/** Terminal B's frontage at LaGuardia, where the stay before the flight to Charlotte was. */
export const LGA_STAY = { lat: 40.7746, lng: -73.8716 }

export const LGA_AIRPORT = area('way/198597589', 'LaGuardia Airport', 'aeroway/aerodrome', {
  south: 40.766,
  north: 40.786,
  west: -73.89,
  east: -73.855,
})

export const LGA_TERMINAL_B = area('way/5001', 'Terminal B', 'aeroway/terminal', {
  south: 40.7735,
  north: 40.7756,
  west: -73.8735,
  east: -73.869,
})

/** The ATM in Terminal B, 5 m from the stay. */
export const LGA_ATM = point('node/11597487991', 'Bank of America', 'amenity/atm', { lat: 40.77464, lng: -73.87164 })

export const LGA_BRIDGE = {
  ...area('way/701356157', 'Terminal B West Pedestrian Bridge', 'aeroway/terminal', {
    south: 40.7743,
    north: 40.7748,
    west: -73.8719,
    east: -73.8713,
  }),
  tags: { aeroway: 'terminal', building: 'bridge', name: 'Terminal B West Pedestrian Bridge' },
}

/** Atlantic Terminal Mall, a few shops inside it. */
export const MALL_STAY = { lat: 40.6845, lng: -73.977 }
export const MALL = area('way/6001', 'Atlantic Terminal Mall', 'shop/mall', {
  south: 40.684,
  north: 40.685,
  west: -73.978,
  east: -73.976,
})
export const MALL_SHOPS = [
  point('node/6002', 'Target', 'shop/department_store', { lat: 40.68452, lng: -73.97702 }),
  point('node/6003', 'Chipotle', 'amenity/fast_food', { lat: 40.68448, lng: -73.97695 }),
  point('node/6004', 'Old Navy', 'shop/clothes', { lat: 40.68455, lng: -73.9771 }),
]

/** A café alone in an unnamed corner building. */
export const CAFE_STAY = { lat: 40.6801, lng: -73.9501 }
export const CORNER_BUILDING = area(
  'way/7001',
  null,
  'building/yes',
  { south: 40.68, north: 40.6802, west: -73.9503, east: -73.9499 },
  { street1: '1 Franklin Avenue', locality: 'Brooklyn' },
)
export const CAFE = point('node/7002', 'Little Roo', 'amenity/cafe', { lat: 40.68013, lng: -73.95008 })

/** Jamaica Station, with a ticket machine by the stay. */
export const STATION_STAY = { lat: 40.6997, lng: -73.8086 }
export const STATION = area('way/8001', 'Jamaica', 'public_transport/station', {
  south: 40.699,
  north: 40.7004,
  west: -73.81,
  east: -73.807,
})
export const TICKET_MACHINE = {
  ...point('node/8002', 'LIRR Ticket Machine', 'amenity/vending_machine', { lat: 40.69972, lng: -73.80862 }),
  tags: { amenity: 'vending_machine', vending: 'public_transport_tickets', name: 'LIRR Ticket Machine' },
}
