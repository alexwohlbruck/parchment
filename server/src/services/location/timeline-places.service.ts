import { MemoCache } from '../../lib/memo-cache'
import { metersBetween } from '../../lib/geo/distance'
import { boundsAround } from '../../lib/geo/flat-distance'
import type { Place } from '../../types/place.types'
import type { Coordinate } from '../../types/unified-routing.types'
import { containingAreas } from '../place/arrival-points.service'
import { reverseGeocode } from '../search/geocoding.service'
import { searchByCategory } from '../search/search.service'

const DAY = 24 * 60 * 60_000
const AIRPORT_REACH_M = 8_000

const placesCache = new MemoCache<Partial<Place>[]>({ max: 5000, ttlMs: 7 * DAY, keep: (v) => v.length > 0 })
const airportCache = new MemoCache<Partial<Place> | null>({ max: 2000, ttlMs: 30 * DAY })

const key = (at: Coordinate, digits: number) => `${at.lat.toFixed(digits)},${at.lng.toFixed(digits)}`

/** The places, buildings and addresses at a point, and the venues holding it, each with its geometry. */
export function placesAt(at: Coordinate): Promise<Partial<Place>[]> {
  return placesCache.get(key(at, 5), async () => {
    const [nearby, holding] = await Promise.all([
      reverseGeocode(at.lat, at.lng).then((r) => r.results ?? []),
      containingAreas(at.lat, at.lng).catch(() => []),
    ])
    const seen = new Set(nearby.map((p) => p.externalIds?.osm).filter(Boolean))
    return [...nearby, ...holding.filter((p) => !seen.has(p.externalIds?.osm))]
  })
}

/** The closest airport within a few kilometres. */
export function airportNear(at: Coordinate): Promise<Partial<Place> | null> {
  return airportCache.get(key(at, 2), async () => {
    const hits = await searchByCategory('aeroway/aerodrome', {
      bounds: boundsAround(at, AIRPORT_REACH_M),
      sort: 'distance',
      limit: 5,
    })
    return (
      hits
        .filter((p) => p.geometry?.value.center && metersBetween(at, p.geometry.value.center) <= AIRPORT_REACH_M)
        .sort((a, b) => Number(!!b.tags?.iata) - Number(!!a.tags?.iata))[0] ?? null
    )
  })
}
