import { MemoCache } from '../../lib/memo-cache'
import type { Place } from '../../types/place.types'
import type { Coordinate } from '../../types/unified-routing.types'
import { reverseGeocode } from '../search/geocoding.service'

const DAY = 24 * 60 * 60_000

const placesCache = new MemoCache<Partial<Place>[]>({ max: 5000, ttlMs: 7 * DAY, keep: (v) => v.length > 0 })

const key = (at: Coordinate, digits: number) => `${at.lat.toFixed(digits)},${at.lng.toFixed(digits)}`

/** What reverse geocoding finds at a point: places, buildings and addresses, each with its geometry. */
export function placesAt(at: Coordinate): Promise<Partial<Place>[]> {
  return placesCache.get(key(at, 5), async () => (await reverseGeocode(at.lat, at.lng)).results ?? [])
}
