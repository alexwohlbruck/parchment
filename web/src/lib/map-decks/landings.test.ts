import { describe, expect, test } from 'vitest'
import { mercator, metresPerUnit, type Chain, type DeckSurface, type Point } from './decks'
import { landTile, landingAt, landings } from './landings'

describe('landings', () => {
  // A deck running east, at grade for its first 30 m, then up to 7 m over the ground.
  const points = [0, 15, 30, 60, 90].map(m => mercator([-80.8 + m / 91_200, 35.06]))
  const chain: Chain = { points, grounded: [true, false], layer: 1, width: 8, kind: 'road', edges: [4, 4] }
  const surface = { points, z: [101.4, 101, 100.8, 104, 107], d: [0, 15, 30, 60, 90], width: 9, ground: [100, 100, 100, 100, 100] } as DeckSurface
  const [landing] = [...landings([{ chain, surface }]).values()]
  const metre = 1 / metresPerUnit(points[0][1])
  const east = (m: number, north = 0): Point => [points[0][0] + m * metre, points[0][1] - north * metre]

  test('levels only the stretch at grade, from the end that comes down', () => {
    expect(landings([{ chain, surface }]).size).toBe(1)
    expect(landing.z).toEqual([101.4, 101, 100.8, 104])
  })

  test('holds the ground just under the deck, easing back along the road past its end and off its sides', () => {
    expect(landingAt(landing, east(10))).toEqual({ z: expect.closeTo(101.4 - (0.4 * 10) / 15 - 0.3, 3), slack: 0 })
    expect(landingAt(landing, east(-20))!.slack).toBeCloseTo(20 * 0.08, 3)
    expect(landingAt(landing, east(10, 4 + 0.5 + 2))!.slack).toBeCloseTo(2 * 0.6, 3)
    expect(landingAt(landing, east(-41))).toBeNull()
    expect(landingAt(landing, east(10, 12))).toBeNull()
  })

  test('carving a tile again changes nothing more', () => {
    const dim = 64
    const pixels = new Float32Array((dim + 4) ** 2).fill(99)
    const tile = { dim, border: 2, get: (x: number, y: number) => pixels[(y + 2) * (dim + 4) + x + 2], set: (x: number, y: number, v: number) => { pixels[(y + 2) * (dim + 4) + x + 2] = v } }
    const z = 18
    const at: [number, number, number] = [z, Math.floor(points[0][0] * 2 ** z), Math.floor(points[0][1] * 2 ** z)]
    expect(landTile(tile, at, landing)).toBe(true)
    const once = pixels.slice()
    expect(landTile(tile, at, landing)).toBe(false)
    expect(pixels).toEqual(once)
  })

  test('leaves a deck high at both ends alone', () => {
    expect(landings([{ chain, surface: { ...surface, z: [110, 110, 110, 110, 110] } }]).size).toBe(0)
  })
})
