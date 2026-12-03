import { tileRange } from '@/lib/offline/tile-math'
import { pointAt, type MeasuredLine } from './nav-route'
import { METERS_PER_DEGREE } from '@/lib/geo/earth'

export interface TileId {
  z: number
  x: number
  y: number
}

/** The route is sampled this often, well under a tile's width at any zoom worth fetching ahead. */
const SAMPLE_METERS = 150

/** The tiles at zoom `z` within `reach` metres of the route between `from` and `to`, in travel order. */
export function routeTiles(route: MeasuredLine, from: number, to: number, z: number, reach: number): TileId[] {
  const tiles: TileId[] = []
  const seen = new Set<number>()
  const size = 2 ** z
  const end = Math.min(route.length, to)
  for (let s = Math.max(0, from); ; s = Math.min(end, s + SAMPLE_METERS)) {
    const { lng, lat } = pointAt(route, s)
    const dLat = reach / METERS_PER_DEGREE
    const dLng = dLat / Math.max(0.01, Math.cos((lat * Math.PI) / 180))
    const range = tileRange([lng - dLng, lat - dLat, lng + dLng, lat + dLat], z)
    for (let x = range.minX; x <= range.maxX; x++) {
      for (let y = range.minY; y <= range.maxY; y++) {
        const key = y * size + x
        if (seen.has(key)) continue
        seen.add(key)
        tiles.push({ z, x, y })
      }
    }
    if (s >= end) break
  }
  return tiles
}

/** A tile's URL from an `{z}/{x}/{y}` template, or null where the template wants something else. */
export function tileUrl(template: string, { z, x, y }: TileId): string | null {
  const url = template.replace('{z}', String(z)).replace('{x}', String(x)).replace('{y}', String(y))
  return url.includes('{') ? null : url
}
