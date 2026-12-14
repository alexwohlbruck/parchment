// Names a stay by where the user was: a saved place, the place they were inside, or the address.

import * as turf from '@turf/turf'
import { metersBetween } from '../geo/distance'
import { SOURCE } from '../../constants/sources'
import type { FrequentType } from '../../schema/library.schema'
import type {
  LocationHistoryEntry,
  LocationHistoryFlightEnd,
  LocationHistorySegment,
  LocationHistoryStop,
} from '../../types/location-history.types'
import type { Place } from '../../types/place.types'
import { TravelMode, type Coordinate } from '../../types/unified-routing.types'
import { isDestinationPoint, isFixture, tagsOf, venueKind } from './venue-category'

export const STOP_NAME_THRESHOLDS = {
  frequentRadiusM: 50,
  bookmarkRadiusM: 25,
  /** A point place this close counts only when it shares the stay's building. */
  pointPlaceReachM: 15,
  /** A long stay this close to a business is at it, even in a building it shares. */
  pointPlaceSureM: 8,
  longStaySec: 20 * 60,
  /** Shorter stays are too rough to pick one business out of a building. */
  shortStaySec: 10 * 60,
  addressReachM: 40,
  /** Wider named areas (parks are fine, districts aren't) say where, not what. */
  maxAreaSpanM: 2_000,
  /** Airports, campuses and parks name a stay anywhere inside them up to this size. */
  maxVenueSpanM: 12_000,
  /** A stay this close to where a flight took off or landed, with no more than a walk between, was at that airport. */
  airportStayReachM: 3_000,
  airportWalkM: 1_000,
} as const

/** Joins a venue and the part of it the stay was in: "LaGuardia Airport · Terminal B". */
export const VENUE_PART_SEPARATOR = ' · '

const N = STOP_NAME_THRESHOLDS

export interface SavedPlace {
  id: string
  name: string
  frequentType: FrequentType | null
  lat: number
  lng: number
  externalIds?: Record<string, string> | null
}

export type StopLabel =
  | { kind: 'saved'; place: SavedPlace }
  | { kind: 'place' | 'address'; name: string; locality: string | null }

const FREQUENT_RANK: Record<string, number> = { home: 0, work: 1, school: 2 }
const NOT_A_PLACE = /^(address|area|boundary|place|landuse|natural|highway|railway|waterway|route)(\/|$)/

function polygonsOf(place: Partial<Place>): Coordinate[][][] {
  const g = place.geometry?.value
  if (!g) return []
  if (g.type === 'multipolygon') return g.polygons ?? []
  if (g.type === 'polygon') return g.rings?.length ? [g.rings] : g.nodes?.length ? [[g.nodes]] : []
  return []
}

export function placeContains(place: Partial<Place>, at: Coordinate): boolean {
  return polygonsOf(place).some((rings) => {
    const closed = rings
      .filter((ring) => ring.length >= 3)
      .map((ring) => {
        const coords = ring.map((c) => [c.lng, c.lat])
        const [first, last] = [coords[0], coords[coords.length - 1]]
        return first[0] === last[0] && first[1] === last[1] ? coords : [...coords, first]
      })
    return closed.length > 0 && closed[0].length >= 4 && turf.booleanPointInPolygon([at.lng, at.lat], turf.polygon(closed))
  })
}

function spanMeters(place: Partial<Place>): number {
  const b = place.geometry?.value.bounds
  if (!b) return 0
  return metersBetween({ lat: b.minLat, lng: b.minLng }, { lat: b.maxLat, lng: b.maxLng })
}

function presetOf(place: Partial<Place>): string {
  return place.icon?.presetId ?? ''
}

function isBuilding(place: Partial<Place>): boolean {
  const preset = presetOf(place)
  return preset === 'building' || preset.startsWith('building/')
}

function streetAddress(place: Partial<Place>): string | null {
  const street = place.address?.value?.street1?.trim()
  return street && /\d/.test(street) ? street : null
}

/** A named place someone goes to, as opposed to an address, street or region. Unnamed buildings borrow their address as a name. */
function isVisitable(place: Partial<Place>): boolean {
  const preset = presetOf(place)
  const name = place.name?.value
  if (!name || name === streetAddress(place) || !preset || NOT_A_PLACE.test(preset)) return false
  return place.geometry?.value.type !== 'linestring'
}

function localityOf(place: Partial<Place>): string | null {
  return place.address?.value?.locality?.trim() || null
}

function radiusFor(saved: SavedPlace): number {
  return saved.frequentType && saved.frequentType in FREQUENT_RANK ? N.frequentRadiusM : N.bookmarkRadiusM
}

function rank(saved: SavedPlace): number {
  return saved.frequentType ? (FREQUENT_RANK[saved.frequentType] ?? 3) : 4
}

/**
 * The saved place the stay was at: one whose mapped footprint holds it, else the closest
 * within its radius (relative to that radius), Home before Work before other bookmarks on a tie.
 */
export function matchSavedPlace(at: Coordinate, saved: SavedPlace[], places: Partial<Place>[] = []): SavedPlace | null {
  const containing = new Set(
    places.filter((p) => placeContains(p, at)).map((p) => p.externalIds?.[SOURCE.OSM]).filter(Boolean),
  )
  const inside = saved.find((s) => s.externalIds?.[SOURCE.OSM] && containing.has(s.externalIds[SOURCE.OSM]))
  if (inside) return inside

  let best: { saved: SavedPlace; score: number } | null = null
  for (const s of saved) {
    const score = metersBetween(at, s) / radiusFor(s)
    if (score > 1) continue
    if (!best || score < best.score || (score === best.score && rank(s) < rank(best.saved))) best = { saved: s, score }
  }
  return best?.saved ?? null
}

function isPolygon(place: Partial<Place>): boolean {
  return polygonsOf(place).length > 0
}

/** Named areas holding the stay that name it, smallest first. */
function containingVenues(at: Coordinate, places: Partial<Place>[]): Partial<Place>[] {
  return places
    .filter((p) => {
      if (!isVisitable(p) || !isPolygon(p)) return false
      const tags = tagsOf(p)
      const kind = venueKind(tags)
      if (!kind && (isFixture(tags) || !(isBuilding(p) || isDestinationPoint(tags)))) return false
      return spanMeters(p) <= (kind ? N.maxVenueSpanM : N.maxAreaSpanM) && placeContains(p, at)
    })
    .sort((a, b) => spanMeters(a) - spanMeters(b))
}

/** The venue a stay names: the smallest one holding it, or an airport with the terminal inside it. */
function venueName(venues: Partial<Place>[]): Partial<Place> & { label: string } | null {
  const airport = venues.find((v) => venueKind(tagsOf(v)) === 'airport')
  if (airport) {
    const name = airport.name!.value!
    const terminal = venues.find((v) => venueKind(tagsOf(v)) === 'terminal')
    const part = terminal?.name?.value
    const label = !part ? name : part.includes(name) ? part : `${name}${VENUE_PART_SEPARATOR}${part}`
    return { ...airport, label }
  }
  const smallest = venues[0]
  return smallest ? { ...smallest, label: smallest.name!.value! } : null
}

export interface StayContext {
  /** Seconds. Short stays never pick one business out of a shared building. */
  duration?: number
}

/** A business in the stay's building that is clearly where they went. */
function destinationPoint(at: Coordinate, places: Partial<Place>[], buildings: Partial<Place>[], stay: StayContext) {
  const named = places.filter(
    (p) => isVisitable(p) && !isBuilding(p) && p.geometry?.value.type === 'point' && isDestinationPoint(tagsOf(p)),
  )
  const short = (stay.duration ?? 0) < N.shortStaySec
  const long = (stay.duration ?? 0) >= N.longStaySec
  for (const p of named) {
    const center = p.geometry!.value.center
    const meters = metersBetween(at, center)
    if (meters > N.pointPlaceReachM) continue
    const building = buildings.find((b) => placeContains(b, center))
    if (!building) continue
    const neighbours = named.filter((o) => o !== p && placeContains(building, o.geometry!.value.center))
    if (neighbours.length === 0) return p
    if (!short && long && meters <= N.pointPlaceSureM) return p
  }
  return null
}

/**
 * The place a person would say they were at: the named venue or building holding the stay
 * (airport, terminal, mall, station, campus, park…), else a business that is alone in its
 * building or plainly the one visited, else the street address. Fixtures such as ATMs and
 * ticket machines never name a stay, and neither does the place next door.
 */
export function labelFromPlaces(at: Coordinate, places: Partial<Place>[], stay: StayContext = {}): StopLabel | null {
  const buildings = places
    .filter((p) => isBuilding(p) && spanMeters(p) <= N.maxAreaSpanM && placeContains(p, at))
    .sort((a, b) => spanMeters(a) - spanMeters(b))

  const venue = venueName(containingVenues(at, places))
  if (venue) return { kind: 'place', name: venue.label, locality: localityOf(venue) }

  const point = destinationPoint(at, places, buildings, stay)
  if (point) return { kind: 'place', name: point.name!.value!, locality: localityOf(point) }

  const addressed = places
    .filter((p) => streetAddress(p) && !isVisitable(p))
    .map((p) => ({ p, d: placeContains(p, at) ? 0 : metersBetween(at, p.geometry!.value.center) }))
    .filter(({ d }) => d <= N.addressReachM)
    .sort((a, b) => a.d - b.d)
  const home = buildings.find(streetAddress) ?? addressed[0]?.p
  if (home) return { kind: 'address', name: streetAddress(home)!, locality: localityOf(home) }
  return null
}

function renameAtAirport(stop: LocationHistoryStop | undefined, airport: LocationHistoryFlightEnd | null, at: Coordinate | undefined) {
  if (!stop || stop.bookmarkId || !airport?.code || !at) return
  if (metersBetween(stop.coordinate, at) > N.airportStayReachM || stop.name?.startsWith(airport.name)) return
  stop.name = airport.name
}

/** The first stay in `entries`, unless more than a walk lies between. */
function adjacentStay(entries: LocationHistoryEntry[]): LocationHistoryStop | undefined {
  let moved = 0
  for (const e of entries) {
    if (e.type === 'stop') return e
    moved += e.distance
    if (e.mode === TravelMode.FLIGHT || moved > N.airportWalkM) return undefined
  }
  return undefined
}

/** The stays right before and after a flight name the airport it left from or landed at. */
export function nameAirportStays(entries: LocationHistoryEntry[]): void {
  entries.forEach((e, i) => {
    if (e.type !== 'segment' || !e.flight) return
    const flight: LocationHistorySegment = e
    const before = adjacentStay(entries.slice(0, i).reverse())
    const after = adjacentStay(entries.slice(i + 1))
    renameAtAirport(before, flight.flight!.from, flight.geometry[0])
    renameAtAirport(after, flight.flight!.to, flight.geometry.length > 1 ? flight.geometry[flight.geometry.length - 1] : undefined)
  })
}

/** Stays at one saved place with nothing in between read as one stay. */
export function mergeSavedStays(entries: LocationHistoryEntry[]): LocationHistoryEntry[] {
  const out: LocationHistoryEntry[] = []
  for (const e of entries) {
    const last = out[out.length - 1]
    if (e.type === 'stop' && last?.type === 'stop' && e.bookmarkId && e.bookmarkId === last.bookmarkId) {
      const end = Math.max(Date.parse(last.endTime), Date.parse(e.endTime))
      last.endTime = new Date(end).toISOString()
      last.duration = Math.round((end - Date.parse(last.startTime)) / 1000)
      for (const s of entries) if (s.type === 'segment' && s.fromStopId === e.id) s.fromStopId = last.id
    } else {
      out.push(e)
    }
  }
  return out
}
