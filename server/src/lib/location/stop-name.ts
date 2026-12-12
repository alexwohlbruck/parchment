// Names a stay by where the user was: a saved place, the place they were inside, or the address.

import * as turf from '@turf/turf'
import { metersBetween } from '../geo/distance'
import { SOURCE } from '../../constants/sources'
import type { FrequentType } from '../../schema/library.schema'
import type { LocationHistoryEntry } from '../../types/location-history.types'
import type { Place } from '../../types/place.types'
import type { Coordinate } from '../../types/unified-routing.types'

export const STOP_NAME_THRESHOLDS = {
  frequentRadiusM: 50,
  bookmarkRadiusM: 25,
  /** A point place this close counts only when it shares the stay's building. */
  pointPlaceReachM: 15,
  addressReachM: 40,
  /** Wider areas (parks are fine, districts aren't) say where, not what. */
  maxAreaSpanM: 2_000,
} as const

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

/**
 * The place the stay was inside (the smallest area holding it, or a point place in the same
 * building), else the street address of the building or the nearest address point.
 * Never a neighbouring place: the nearest point of interest is often next door.
 */
export function labelFromPlaces(at: Coordinate, places: Partial<Place>[]): StopLabel | null {
  const buildings = places.filter((p) => isBuilding(p) && placeContains(p, at))

  const areas = places
    .filter((p) => isVisitable(p) && polygonsOf(p).length > 0 && spanMeters(p) <= N.maxAreaSpanM && placeContains(p, at))
    .sort((a, b) => spanMeters(a) - spanMeters(b))
  const points = places.filter(
    (p) =>
      isVisitable(p) &&
      !isBuilding(p) &&
      p.geometry?.value.type === 'point' &&
      metersBetween(at, p.geometry.value.center) <= N.pointPlaceReachM &&
      buildings.some((b) => placeContains(b, p.geometry!.value.center)),
  )
  const visited = areas[0] ?? points[0]
  if (visited) return { kind: 'place', name: visited.name!.value!, locality: localityOf(visited) }

  const addressed = places
    .filter((p) => streetAddress(p) && !isVisitable(p))
    .map((p) => ({ p, d: placeContains(p, at) ? 0 : metersBetween(at, p.geometry!.value.center) }))
    .filter(({ d }) => d <= N.addressReachM)
    .sort((a, b) => a.d - b.d)
  const home = buildings.find(streetAddress) ?? addressed[0]?.p
  if (home) return { kind: 'address', name: streetAddress(home)!, locality: localityOf(home) }
  return null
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
