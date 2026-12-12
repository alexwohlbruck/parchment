import { describe, expect, test } from 'bun:test'
import {
  PACK_MAX_TILES,
  areaKm2,
  boundsCover,
  corridorCover,
  coverTileCount,
  estimatePackBytes,
  planPack,
} from './raster-pack'

const UPTOWN = { west: -80.855, south: 35.21, east: -80.83, north: 35.24 }

describe('boundsCover', () => {
  test('snaps out to whole z12 tiles, so overlapping areas share a pack', () => {
    const a = boundsCover(UPTOWN, 12, 14)
    const b = boundsCover({ west: -80.85, south: 35.212, east: -80.832, north: 35.238 }, 12, 14)
    expect(a).toEqual(b)
    const z12 = a[0]
    const z14 = a[2]
    expect(z14.rows[0][1]).toBe(z12.rows[0][1] * 4)
    expect(z14.rows.at(-1)![2]).toBe(z12.rows[0][2] * 4 + 3)
    expect(z14.rows.length).toBe(z12.rows.length * 4)
  })

  test('levels under z12 take the tiles holding the snapped area', () => {
    const [z10] = boundsCover(UPTOWN, 10, 10)
    const [z12] = boundsCover(UPTOWN, 12, 12)
    expect(z10.rows[0][1]).toBe(Math.floor(z12.rows[0][1] / 4))
    expect(coverTileCount([z10])).toBeLessThanOrEqual(coverTileCount([z12]))
  })
})

describe('corridorCover', () => {
  const walk: [number, number][] = [[-80.8431, 35.2271], [-80.8331, 35.2371]]

  test('covers every tile the line passes through, and none far from it', () => {
    const [z16] = corridorCover(walk, 50, 16, 16)!
    const tiles = new Set(z16.rows.flatMap(([y, x0, x1]) => Array.from({ length: x1 - x0 + 1 }, (_, i) => `${x0 + i}/${y}`)))
    for (let t = 0; t <= 1; t += 0.01) {
      const lng = walk[0][0] + (walk[1][0] - walk[0][0]) * t
      const lat = walk[0][1] + (walk[1][1] - walk[0][1]) * t
      const x = Math.floor(((lng + 180) / 360) * 2 ** 16)
      const s = Math.sin((lat * Math.PI) / 180)
      const y = Math.floor((0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI)) * 2 ** 16)
      expect(tiles.has(`${x}/${y}`)).toBe(true)
    }
    const bounding = boundsCover({ west: -80.8431, south: 35.2271, east: -80.8331, north: 35.2371 }, 16, 16)
    expect(tiles.size).toBeLessThan(coverTileCount(bounding))
  })

  test('a wider buffer takes more tiles', () => {
    expect(coverTileCount(corridorCover(walk, 1_000, 15, 15)!)).toBeGreaterThan(coverTileCount(corridorCover(walk, 50, 15, 15)!))
  })

  test('stops once over the limit', () => {
    expect(corridorCover([[-120, 35], [-75, 40]], 5_000, 16, 18, 1_000)).toBeNull()
  })
})

describe('planPack', () => {
  test('defaults to z10–z16, and z17 for an area under 4 km²', () => {
    const city = planPack({ shape: { kind: 'bounds', bounds: { west: -80.9, south: 35.17, east: -80.79, north: 35.26 } }, scale: 2, format: 'webp' })
    expect(city.ok && [city.minZoom, city.maxZoom]).toEqual([10, 16])
    const park = { west: -80.845, south: 35.225, east: -80.835, north: 35.232 }
    expect(areaKm2(park)).toBeLessThan(4)
    const small = planPack({ shape: { kind: 'bounds', bounds: park }, scale: 2, format: 'webp' })
    expect(small.ok && small.maxZoom).toBe(17)
  })

  test('counts tiles and estimates bytes from the format and scale', () => {
    const plan = planPack({ shape: { kind: 'bounds', bounds: UPTOWN }, scale: 2, format: 'webp', minZoom: 12, maxZoom: 14 })
    expect(plan.ok).toBe(true)
    if (!plan.ok) return
    expect(plan.tileCount).toBe(coverTileCount(plan.cover))
    expect(plan.estimatedBytes).toBe(estimatePackBytes(plan.tileCount, 'webp', 2))
    expect(estimatePackBytes(10, 'png', 2)).toBeGreaterThan(estimatePackBytes(10, 'webp', 2))
  })

  test('refuses a pack over the tile cap', () => {
    const plan = planPack({ shape: { kind: 'bounds', bounds: { west: -81.5, south: 34.8, east: -80.2, north: 35.7 } }, scale: 2, format: 'webp', maxZoom: 17 })
    expect(plan.ok).toBe(false)
    expect(!plan.ok && plan.reason).toBe('tooLarge')
    expect(!plan.ok && plan.tileCount).toBeGreaterThan(PACK_MAX_TILES)
  })

  test('refuses bad bounds, zooms and corridors', () => {
    const bad = [
      planPack({ shape: { kind: 'bounds', bounds: { west: -80, south: 35, east: -81, north: 36 } }, scale: 2, format: 'webp' }),
      planPack({ shape: { kind: 'bounds', bounds: UPTOWN }, scale: 2, format: 'webp', minZoom: 14, maxZoom: 12 }),
      planPack({ shape: { kind: 'bounds', bounds: UPTOWN }, scale: 2, format: 'webp', maxZoom: 19 }),
      planPack({ shape: { kind: 'corridor', line: [[-80.8, 35.2]], bufferMetres: 300 }, scale: 2, format: 'webp' }),
      planPack({ shape: { kind: 'corridor', line: [[-80.8, 35.2], [-80.7, 35.3]], bufferMetres: 0 }, scale: 2, format: 'webp' }),
      planPack({ shape: { kind: 'corridor', line: [[-80.8, 35.2], [-80.7, 95]], bufferMetres: 300 }, scale: 2, format: 'webp' }),
    ]
    for (const plan of bad) expect(plan).toEqual({ ok: false, reason: 'invalid' })
  })

  test('a corridor defaults to z12–z16', () => {
    const plan = planPack({ shape: { kind: 'corridor', line: [[-80.8431, 35.2271], [-80.8331, 35.2371]], bufferMetres: 300 }, scale: 2, format: 'webp' })
    expect(plan.ok && [plan.minZoom, plan.maxZoom]).toEqual([12, 16])
  })
})
