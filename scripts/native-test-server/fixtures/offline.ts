import {
  OFFLINE_PACKAGE_VERSION,
  STREET_FLAGS,
  type PackageBounds,
  type PackagePlace,
  type PlacesPackage,
  type StreetsPackage,
  type TimetablePackage,
  type TimetableTrip,
} from '../../../server/src/types/offline-package.types'
import { allPlaces, placeCenter } from './places'

/** The LYNX Blue Line from NoDa to uptown, the streets between its stations, and the recorded places beside it. */
const FEED = 'lynx'
const ZONE = 'America/New_York'
const LINE = { shortName: 'Blue', longName: 'LYNX Blue Line', color: '0076BF', type: 0 }
const STATIONS = [
  { stopId: '36th', name: '36th Street', lng: -80.8107, lat: 35.2474 },
  { stopId: 'parkwood', name: 'Parkwood', lng: -80.8198, lat: 35.2393 },
  { stopId: '9th', name: '9th Street', lng: -80.8345, lat: 35.2295 },
  { stopId: '7th', name: '7th Street', lng: -80.8375, lat: 35.2275 },
]
const HOP_SECONDS = [240, 360, 120]
const FIRST_RUN = 5 * 3600
const LAST_RUN = 24 * 3600
const HEADWAY = 10 * 60
const DEFAULT_DAYS = 14

const BOTH = STREET_FLAGS.FOOT | STREET_FLAGS.BIKE
const STREET_NODES: [number, number][] = [
  [-80.80793, 35.25166],
  [-80.8107, 35.2474],
  [-80.8198, 35.2393],
  [-80.82736, 35.23436],
  [-80.8345, 35.2295],
  [-80.8375, 35.2275],
  [-80.84099, 35.22958],
]
const STREET_EDGES: [number, number, string][] = [
  [0, 1, 'East 36th Street'],
  [1, 2, 'North Davidson Street'],
  [2, 3, 'North Brevard Street'],
  [3, 4, 'North Brevard Street'],
  [4, 5, 'North Brevard Street'],
  [5, 6, 'East 7th Street'],
]

const header = (bounds: PackageBounds) => ({ version: OFFLINE_PACKAGE_VERSION as typeof OFFLINE_PACKAGE_VERSION, bounds, generatedAt: new Date().toISOString() })

const inside = ([west, south, east, north]: PackageBounds, lng: number, lat: number) =>
  lng >= west && lng <= east && lat >= south && lat <= north

const round6 = (n: number) => Math.round(n * 1e6) / 1e6

function recordedPackagePlace(place: ReturnType<typeof allPlaces>[number]): PackagePlace {
  const tags = (place.tags ?? {}) as Record<string, string>
  const key = ['amenity', 'shop', 'tourism', 'leisure'].find((k) => tags[k])
  const { lat, lng } = placeCenter(place)
  return {
    id: place.id.replace(/^osm\//, ''),
    name: place.name.value ?? '',
    category: key ? `${key}/${tags[key]}` : null,
    lng: round6(lng),
    lat: round6(lat),
    address: {
      housenumber: tags['addr:housenumber'],
      street: tags['addr:street'],
      city: tags['addr:city'],
      state: tags['addr:state'],
      postcode: tags['addr:postcode'],
    },
    ...(tags.opening_hours && { hours: tags.opening_hours }),
    ...(tags.phone && { phone: tags.phone }),
    ...(tags.website && { website: tags.website }),
  }
}

const stationPlace = (station: (typeof STATIONS)[number]): PackagePlace => ({
  id: `stop/${FEED}/${station.stopId}`,
  name: station.name,
  category: 'railway/station',
  lng: station.lng,
  lat: station.lat,
  transit: { feedId: FEED, stopId: station.stopId, routes: [{ shortName: LINE.shortName, color: LINE.color, type: LINE.type }] },
})

/** The recorded places and the line's stations inside the box. */
export function placesPackage(bounds: PackageBounds): PlacesPackage {
  const places = [...allPlaces().map(recordedPackagePlace), ...STATIONS.map(stationPlace)]
  return { ...header(bounds), places: places.filter((place) => inside(bounds, place.lng, place.lat)) }
}

/** `YYYYMMDD` for today in Charlotte. */
function serviceDate(now: Date): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: ZONE, year: 'numeric', month: '2-digit', day: '2-digit' }).format(now).replaceAll('-', '')
}

const deltaEncode = (values: number[]) => values.map((value, i) => (i ? value - values[i - 1] : value))

function runs(pattern: number, hops: number[], days: number): TimetableTrip[] {
  const trips: TimetableTrip[] = []
  for (let start = FIRST_RUN; start < LAST_RUN; start += HEADWAY) {
    const calls = [start]
    for (const hop of hops) calls.push(calls[calls.length - 1] + hop)
    trips.push({ pattern, tripId: `${pattern ? 'south' : 'north'}-${start}`, days: 2 ** days - 1, times: deltaEncode(calls.flatMap((t) => [t, t])) })
  }
  return trips
}

/** The Blue Line both ways every 10 minutes from 5 am to midnight, every day from today. */
export function timetablePackage(bounds: PackageBounds, days = DEFAULT_DAYS, now = new Date()): TimetablePackage {
  const order = STATIONS.map((_, i) => i)
  return {
    ...header(bounds),
    startDate: serviceDate(now),
    days,
    feeds: [{ id: FEED, timezone: ZONE }],
    stops: STATIONS.map(({ stopId, name, lng, lat }) => ({ feed: 0, stopId, name, lng, lat })),
    routes: [{ feed: 0, routeId: 'BLUE', ...LINE, textColor: 'FFFFFF', agency: 'CATS' }],
    patterns: [
      { route: 0, headsign: STATIONS[STATIONS.length - 1].name, directionId: 0, stops: order },
      { route: 0, headsign: STATIONS[0].name, directionId: 1, stops: [...order].reverse() },
    ],
    trips: [...runs(0, HOP_SECONDS, days), ...runs(1, [...HOP_SECONDS].reverse(), days)],
    transfers: [],
  }
}

const metres = ([lng1, lat1]: [number, number], [lng2, lat2]: [number, number]) =>
  Math.hypot((lng2 - lng1) * 111_320 * Math.cos((lat1 * Math.PI) / 180), (lat2 - lat1) * 110_574)

/** One walking and cycling street from Amélie's in NoDa, past each station, to Discovery Place uptown. */
export function streetsPackage(bounds: PackageBounds): StreetsPackage {
  const names: string[] = []
  const nameIndex = (name: string) => (names.includes(name) ? names.indexOf(name) : names.push(name) - 1)
  const scaled = STREET_NODES.map(([lng, lat]) => [Math.round(lng * 1e6), Math.round(lat * 1e6)])
  const nodes = scaled.flatMap(([x, y], i) => (i ? [x - scaled[i - 1][0], y - scaled[i - 1][1]] : [x, y]))
  const edges = STREET_EDGES.flatMap(([from, to, name]) => [
    from, to, Math.round(metres(STREET_NODES[from], STREET_NODES[to]) * 10), BOTH, nameIndex(name), 0,
  ])
  return { ...header(bounds), nodes, edges, shapes: [], names }
}
