// What kind of place an OSM feature is, for naming a stay: a venue people go to, a business, or a fixture.

import type { Place } from '../../types/place.types'

type Tags = Record<string, string>

export type VenueKind = 'airport' | 'terminal' | 'venue'

/** Areas big enough to name a stay anywhere inside them. */
const DESTINATION_AREAS: Record<string, ReadonlySet<string> | '*'> = {
  aeroway: new Set(['aerodrome', 'terminal']),
  shop: new Set(['mall', 'department_store']),
  railway: new Set(['station']),
  public_transport: new Set(['station']),
  amenity: new Set(['university', 'college', 'school', 'hospital', 'bus_station', 'ferry_terminal']),
  leisure: new Set(['stadium', 'sports_centre', 'park', 'water_park', 'golf_course']),
  tourism: new Set(['museum', 'zoo', 'theme_park', 'aquarium']),
}

/** Things inside a place, never the place itself. */
const FIXTURES: Record<string, ReadonlySet<string> | '*'> = {
  amenity: new Set([
    'atm',
    'vending_machine',
    'toilets',
    'charging_station',
    'bicycle_parking',
    'bicycle_rental',
    'parking',
    'parking_space',
    'parking_entrance',
    'post_box',
    'drinking_water',
    'bench',
    'waste_basket',
    'waste_disposal',
    'recycling',
    'telephone',
    'ticket_validator',
    'luggage_locker',
    'locker',
    'shelter',
    'clock',
    'fountain',
    'payment_terminal',
    'information',
  ]),
  aeroway: new Set(['gate', 'jet_bridge', 'parking_position', 'holding_position']),
  tourism: new Set(['information']),
  railway: new Set(['platform', 'subway_entrance', 'train_station_entrance', 'stop', 'halt']),
  public_transport: new Set(['platform', 'stop_position', 'stop_area']),
  highway: new Set(['bus_stop', 'elevator', 'steps', 'crossing']),
  vending: '*',
  entrance: '*',
  door: '*',
  man_made: new Set(['bridge', 'surveillance', 'mast', 'tower']),
  building: new Set(['bridge', 'roof', 'carport', 'garage', 'garages', 'parking']),
}

/** Businesses and destinations a stay can be named by. */
const DESTINATION_POINTS: Record<string, ReadonlySet<string> | '*'> = {
  shop: '*',
  office: '*',
  craft: '*',
  healthcare: '*',
  leisure: '*',
  club: '*',
  amenity: new Set([
    'restaurant',
    'cafe',
    'bar',
    'pub',
    'biergarten',
    'fast_food',
    'food_court',
    'ice_cream',
    'nightclub',
    'cinema',
    'theatre',
    'arts_centre',
    'community_centre',
    'library',
    'place_of_worship',
    'bank',
    'pharmacy',
    'clinic',
    'doctors',
    'dentist',
    'veterinary',
    'hospital',
    'post_office',
    'townhall',
    'courthouse',
    'police',
    'fire_station',
    'gym',
    'kindergarten',
    'childcare',
    'school',
    'college',
    'university',
    'marketplace',
    'coworking_space',
    'events_venue',
    'conference_centre',
  ]),
  tourism: new Set(['hotel', 'motel', 'hostel', 'guest_house', 'museum', 'gallery', 'attraction', 'zoo', 'aquarium', 'theme_park']),
  railway: new Set(['station']),
  public_transport: new Set(['station']),
}

function matches(tags: Tags, policy: Record<string, ReadonlySet<string> | '*'>): boolean {
  return Object.entries(policy).some(([key, values]) => {
    const value = tags[key]
    if (!value || value === 'no') return false
    return values === '*' || values.has(value)
  })
}

/** The place's OSM tags, else the one tag its preset stands for (`amenity/atm`). */
export function tagsOf(place: Partial<Place>): Tags {
  if (place.tags && Object.keys(place.tags).length > 0) return place.tags
  const [key, value] = (place.icon?.presetId ?? '').split('/')
  return key && value ? { [key]: value } : {}
}

export function isFixture(tags: Tags): boolean {
  return matches(tags, FIXTURES)
}

/** A destination-scale area: an airport, terminal, mall, station, campus, hospital, stadium, park or museum. */
export function venueKind(tags: Tags): VenueKind | null {
  if (isFixture(tags)) return null
  if (tags.aeroway === 'aerodrome') return 'airport'
  if (tags.aeroway === 'terminal') return 'terminal'
  return matches(tags, DESTINATION_AREAS) ? 'venue' : null
}

/** A point someone goes to on purpose: a shop, somewhere to eat or drink, an office, a clinic. */
export function isDestinationPoint(tags: Tags): boolean {
  return !isFixture(tags) && matches(tags, DESTINATION_POINTS)
}
