import { describe, expect, it } from 'vitest'
import { lngToTileX, latToTileY } from '@/lib/offline/tile-math'
import { routeTiles, tileUrl } from './route-tiles'
import type { MeasuredLine } from './nav-route'

/** A straight line heading east from Charlotte, `km` long. */
function eastward(km: number): MeasuredLine {
  const lat = 35.2271
  const lng = -80.8431
  const perKm = 1 / (111.32 * Math.cos((lat * Math.PI) / 180))
  return {
    points: [{ lat, lng }, { lat, lng: lng + km * perKm }],
    cumulative: Float64Array.from([0, km * 1000]),
    length: km * 1000,
  }
}

describe('routeTiles', () => {
  it('lists each tile the stretch crosses once, in travel order', () => {
    const route = eastward(10)
    const tiles = routeTiles(route, 0, 10_000, 14, 0)
    const first = lngToTileX(route.points[0].lng, 14)
    const last = lngToTileX(route.points[1].lng, 14)
    expect(tiles.map(t => t.x)).toEqual(Array.from({ length: last - first + 1 }, (_, i) => first + i))
    expect(new Set(tiles.map(t => t.y))).toEqual(new Set([latToTileY(35.2271, 14)]))
  })

  it('only covers the stretch asked for', () => {
    const route = eastward(10)
    expect(routeTiles(route, 0, 2000, 14, 0).length).toBeLessThan(routeTiles(route, 0, 10_000, 14, 0).length)
    expect(routeTiles(route, 50_000, 60_000, 14, 0)).toHaveLength(1)
  })

  it('takes in the tiles within reach of the line', () => {
    const route = eastward(1)
    const rows = (reach: number) => new Set(routeTiles(route, 0, 1000, 16, reach).map(t => t.y)).size
    expect(rows(0)).toBe(1)
    expect(rows(600)).toBeGreaterThan(1)
  })
})

describe('tileUrl', () => {
  it('fills an xyz template', () => {
    expect(tileUrl('https://t/{z}/{x}/{y}.pbf?token=a', { z: 14, x: 3, y: 9 })).toBe('https://t/14/3/9.pbf?token=a')
  })

  it('refuses a template it cannot fill', () => {
    expect(tileUrl('https://t/{quadkey}', { z: 1, x: 0, y: 0 })).toBeNull()
  })
})
