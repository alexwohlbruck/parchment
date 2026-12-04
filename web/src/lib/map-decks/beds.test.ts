import { describe, expect, test } from 'vitest'
import { BED, bedTile, bedsOf } from './beds'
import { mercator, metresPerUnit } from './deck-geometry'
import { type Chain, type DeckSurface, type Point } from './deck.types'

describe('road beds', () => {
  // A deck running east whose east end, 3 m over flat ground at 100 m, meets a road on the ground.
  const end = mercator([-80.8, 35.06])
  const metre = 1 / metresPerUnit(end[1])
  const at = (east: number, north = 0): Point => [end[0] + east * metre, end[1] - north * metre]
  const points = [at(-60), at(-30), at(0)]
  const chain = { points, grounded: [false, true], layer: 1, width: 8, kind: 'road', edges: [4, 4] } as Chain
  const surface = { points, z: [109, 106, 103], d: [0, 30, 60], width: 8 } as DeckSurface
  const beds = bedsOf([{ chain, surface }], () => 100)

  test('carves a level road out from the deck end into a tile, and carving it again changes nothing more', () => {
    const dim = 256
    const pixels = new Float32Array((dim + 4) ** 2).fill(100)
    const index = (x: number, y: number) => (y + 2) * (dim + 4) + x + 2
    const tile = { dim, border: 2, get: (x: number, y: number) => pixels[index(x, y)], set: (x: number, y: number, v: number) => { pixels[index(x, y)] = v } }
    const z = 17
    const tileAt: [number, number, number] = [z, Math.floor(end[0] * 2 ** z), Math.floor(end[1] * 2 ** z)]
    expect(bedTile(tile, tileAt, beds[0].bounds, beds)).toBe(true)
    const pixel = ([x, y]: Point) => [Math.round((x * 2 ** z - tileAt[1]) * dim), Math.round((y * 2 ** z - tileAt[2]) * dim)] as const
    const height = (p: Point) => tile.get(...pixel(p))
    expect(height(at(10))).toBeCloseTo(103 - 10 * BED.grade, 1)
    expect(height(at(10, 4))).toBeCloseTo(height(at(10)), 1)
    expect(height(at(10, -4))).toBeCloseTo(height(at(10)), 1)
    const once = pixels.slice()
    expect(bedTile(tile, tileAt, beds[0].bounds, beds)).toBe(false)
    expect(pixels).toEqual(once)
  })

  test('a tile is carved the same whichever other beds are in view', () => {
    const dim = 256
    const z = 17
    const tileAt: [number, number, number] = [z, Math.floor(end[0] * 2 ** z), Math.floor(end[1] * 2 ** z)]
    const carved = (all: typeof beds) => {
      const pixels = new Float32Array((dim + 4) ** 2).fill(100)
      const index = (x: number, y: number) => (y + 2) * (dim + 4) + x + 2
      const tile = { dim, border: 2, get: (x: number, y: number) => pixels[index(x, y)], set: (x: number, y: number, v: number) => { pixels[index(x, y)] = v } }
      bedTile(tile, tileAt, beds[0].bounds, all)
      return pixels
    }
    // One bed crossing the first at an angle, whose banks reach into its pixels, and one a kilometre off.
    const slant = Math.SQRT1_2
    const crossing = { ...beds[0], key: 'crossing', at: at(20, -30), out: [slant, -slant] as Point, profile: beds[0].profile.map(h => h + 2) }
    const far = { ...beds[0], key: 'far', at: at(1000, 1000) }
    expect(carved([beds[0], far])).toEqual(carved(beds))
    expect(carved([beds[0], crossing])).not.toEqual(carved(beds))
    expect(carved([beds[0], crossing, far])).toEqual(carved([beds[0], crossing]))
  })

  test('lays no bed at an end a tile cut mid-span, which still carries the deck\'s grounded flag', () => {
    const cut = { ...surface, z: [80, 78, 76], ground: [-1, -1, -1] } as DeckSurface
    expect(bedsOf([{ chain, surface: cut }], () => -1)).toEqual([])
    expect(bedsOf([{ chain, surface: { ...surface, ground: [100, 100, 103] } as DeckSurface }], () => 100)).toHaveLength(1)
  })
})
