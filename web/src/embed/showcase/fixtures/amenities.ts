/**
 * Small things along the Embarcadero, from the Ferry Building down to Rincon
 * Park in San Francisco, one list per amenity search.
 *
 * The categories are the server's own presets (`categoryService`), copied with
 * the icon and colour family it resolves for them, so the chips and the result
 * icons are the ones a real search shows. The places are OSM-shaped: most are
 * unnamed, so the card titles them by type, as it does in the app.
 */
import type { NearbyCategory, Place, PlaceCategory } from '@/types/place.types'
import type { IconPack } from '@/types/icon.types'

export interface AmenityPlace {
  place: Place
  /** Straight-line distance from the Ferry Building, in metres. */
  meters: number
}

export interface AmenitySearch {
  category: NearbyCategory & { icon: string; iconPack: IconPack; iconCategory: PlaceCategory }
  /** What someone might type for it — a subset of the preset's own aliases. */
  aliases: string[]
  results: AmenityPlace[]
}

const OSM = 'osm'
const at = <T>(value: T) => ({ value, sourceId: OSM })

let seq = 0

function poi(
  category: AmenitySearch['category'],
  fields: {
    name?: string
    type: string
    street?: string
    neighborhood?: string
    lat: number
    lng: number
    summary?: string
    open24?: boolean
    /** The place's own preset, when it is not the amenity itself (a café with free WiFi). */
    own?: AmenitySearch['category']
  },
): Place {
  const preset = fields.own ?? category
  seq += 1
  return {
    id: `osm:node:${9_100_000_000 + seq}`,
    externalIds: { osm: `node/${9_100_000_000 + seq}` },
    name: at(fields.name ?? null),
    description: null,
    placeType: at(fields.type),
    geometry: at({ type: 'point', center: { lat: fields.lat, lng: fields.lng } }),
    photos: [],
    address: at({
      street1: fields.street,
      neighborhood: fields.neighborhood ?? 'Embarcadero',
      locality: 'San Francisco',
      region: 'CA',
    }),
    contactInfo: { phone: null, email: null, website: null, socials: {} },
    openingHours: fields.open24
      ? at({ regularHours: [], isOpen24_7: true, isPermanentlyClosed: false, isTemporarilyClosed: false })
      : null,
    amenities: {},
    summary: fields.summary ?? null,
    icon: {
      category: preset.iconCategory,
      icon: preset.icon,
      iconPack: preset.iconPack,
      presetId: preset.presetId,
    },
    timezone: 'America/Los_Angeles',
    sources: [{ id: OSM, name: 'OpenStreetMap' }],
    lastUpdated: '2026-11-01T00:00:00Z',
    createdAt: '2026-11-01T00:00:00Z',
  }
}

const water: AmenitySearch['category'] = {
  presetId: 'amenity/drinking_water',
  name: 'Drinking Water',
  icon: 'drinking-water',
  iconPack: 'maki',
  iconCategory: 'park',
}
const bikes: AmenitySearch['category'] = {
  presetId: 'amenity/bicycle_parking',
  name: 'Bicycle Parking',
  icon: 'bicycle',
  iconPack: 'maki',
  iconCategory: 'sport_and_leisure',
}
const toilets: AmenitySearch['category'] = {
  presetId: 'amenity/toilets',
  name: 'Restroom',
  icon: 'toilet',
  iconPack: 'maki',
  iconCategory: 'commercial_services',
}
// The app's own group (server/src/lib/category/place-groups.ts): benches, picnic
// tables, outdoor seating and the rest, under one name and icon.
const seating: AmenitySearch['category'] = {
  presetId: 'group/seating',
  name: 'Seating',
  icon: 'Armchair',
  iconPack: 'lucide',
  iconCategory: 'park',
}
// As the app's common categories have it (web/src/lib/place/common-categories.ts).
const atm: AmenitySearch['category'] = {
  presetId: 'amenity/atm',
  name: 'ATM',
  icon: 'Banknote',
  iconPack: 'lucide',
  iconCategory: 'commercial_services',
}
// The preset a seat really is.
const bench: AmenitySearch['category'] = {
  presetId: 'amenity/bench',
  name: 'Bench',
  icon: 'picnic-site',
  iconPack: 'maki',
  iconCategory: 'park',
}
const wifi: AmenitySearch['category'] = {
  presetId: 'internet_access:fee/no',
  name: 'Free WiFi',
  icon: 'Wifi',
  iconPack: 'lucide',
  iconCategory: 'commercial_services',
}

// The presets a few WiFi results really are.
const bikeShare: AmenitySearch['category'] = {
  presetId: 'amenity/bicycle_rental',
  name: 'Bicycle Rental',
  icon: 'bicycle-share',
  iconPack: 'maki',
  iconCategory: 'sport_and_leisure',
}
const cafe: AmenitySearch['category'] = {
  presetId: 'amenity/cafe',
  name: 'Cafe',
  icon: 'cafe',
  iconPack: 'maki',
  iconCategory: 'food_and_drink',
}

const RINCON = 'Rincon Park'
const FERRY = '1 Ferry Building'
/** Short hops are measured in feet here, so they read as round numbers. */
const ft = (feet: number) => feet * 0.3048

export const AMENITY_SEARCHES: AmenitySearch[] = [
  {
    category: water,
    aliases: ['water fountain', 'drinking fountain', 'bubbler', 'water', 'refill'],
    results: [
      { meters: ft(190), place: poi(water, { type: 'drinking water', street: 'Ferry Building Plaza', lat: 37.7951, lng: -122.3941, summary: 'Bottle filler · Dog bowl' }) },
      { meters: 160, place: poi(water, { type: 'drinking water', street: 'Embarcadero Plaza', lat: 37.7952, lng: -122.3955, summary: 'Bottle filler · Wheelchair accessible' }) },
      { meters: 390, place: poi(water, { type: 'drinking water', street: 'Pier 14', lat: 37.7929, lng: -122.3908, summary: 'Bottle filler' }) },
      { meters: 650, place: poi(water, { type: 'drinking water', street: 'The Embarcadero', neighborhood: RINCON, lat: 37.7905, lng: -122.3898, summary: 'By Cupid’s Span' }) },
    ],
  },
  {
    category: bikes,
    aliases: ['bike rack', 'bike parking', 'bike', 'cycle parking'],
    results: [
      { meters: ft(190), place: poi(bikes, { type: 'bicycle parking', street: 'The Embarcadero', lat: 37.7950, lng: -122.3935, summary: '16 bicycles · Stands' }) },
      { meters: 190, place: poi(bikes, { name: 'Bay Wheels: The Embarcadero at Steuart St', type: 'bicycle rental', street: 'The Embarcadero', lat: 37.7941, lng: -122.3925, summary: '27 docks · E-bikes', own: bikeShare }) },
      { meters: 210, place: poi(bikes, { type: 'bicycle parking', street: 'Market Street', neighborhood: 'Financial District', lat: 37.7943, lng: -122.3956, summary: '10 bicycles · Stands' }) },
      { meters: 580, place: poi(bikes, { type: 'bicycle parking', street: 'Steuart Street', neighborhood: RINCON, lat: 37.7909, lng: -122.3906, summary: '12 bicycles · Stands' }) },
    ],
  },
  {
    category: toilets,
    aliases: ['bathroom', 'toilet', 'restroom', 'wc', 'washroom'],
    results: [
      { meters: ft(90), place: poi(toilets, { name: 'Ferry Building Restrooms', type: 'restroom', street: FERRY, lat: 37.7954, lng: -122.3934, summary: 'Free · Wheelchair accessible · Changing table' }) },
      { meters: 230, place: poi(toilets, { name: 'Pit Stop', type: 'restroom', street: 'Embarcadero Plaza', lat: 37.7956, lng: -122.3963, summary: 'Free · Staffed · Wheelchair accessible', open24: true }) },
      { meters: 730, place: poi(toilets, { type: 'restroom', street: 'The Embarcadero', neighborhood: RINCON, lat: 37.7899, lng: -122.3893, summary: 'Free · Unisex' }) },
    ],
  },
  {
    category: seating,
    aliases: ['seating', 'seat', 'sit', 'bench', 'place to sit', 'picnic'],
    results: [
      { meters: ft(230), place: poi(seating, { own: bench, type: 'bench', street: 'Ferry Building Promenade', lat: 37.7956, lng: -122.3929, summary: 'Backrest · Faces the Bay Bridge' }) },
      { meters: ft(410), place: poi(seating, { own: bench, type: 'bench', street: 'Embarcadero Plaza', lat: 37.7953, lng: -122.3951, summary: 'Backrest · Shaded' }) },
      { meters: 400, place: poi(seating, { own: bench, type: 'bench', street: 'Pier 14', lat: 37.7932, lng: -122.3902, summary: 'End of the pier · Faces the bay' }) },
      { meters: 690, place: poi(seating, { own: bench, type: 'bench', street: 'The Embarcadero', neighborhood: RINCON, lat: 37.7903, lng: -122.3895, summary: 'Backrest · On the lawn' }) },
    ],
  },
  {
    category: atm,
    aliases: ['atm', 'cash', 'cash machine', 'bank'],
    results: [
      { meters: ft(60), place: poi(atm, { type: 'ATM', street: FERRY, lat: 37.7954, lng: -122.3934, summary: 'In the marketplace · No surcharge' }) },
      { meters: 260, place: poi(atm, { type: 'ATM', street: '1 Market Street', neighborhood: 'Financial District', lat: 37.7937, lng: -122.3955, summary: 'Lobby · Open 24 hours', open24: true }) },
      { meters: 420, place: poi(atm, { type: 'ATM', street: '4 Embarcadero Center', neighborhood: 'Financial District', lat: 37.7948, lng: -122.3976, summary: 'Street level' }) },
    ],
  },
  {
    category: wifi,
    aliases: ['wifi', 'wi-fi', 'internet', 'hotspot'],
    results: [
      { meters: ft(30), place: poi(wifi, { name: 'Ferry Building', type: 'Wi-Fi hotspot', street: FERRY, lat: 37.7955, lng: -122.3936, summary: 'Free · No sign-in' }) },
      { meters: ft(90), place: poi(wifi, { name: 'Blue Bottle Coffee', type: 'cafe', street: FERRY, lat: 37.7957, lng: -122.3939, summary: 'Free WiFi', own: cafe }) },
      { meters: 250, place: poi(wifi, { name: '#SFWiFi', type: 'Wi-Fi hotspot', street: 'Market Street', neighborhood: 'Financial District', lat: 37.7942, lng: -122.3960, summary: 'Free · City network', open24: true }) },
    ],
  },
]
