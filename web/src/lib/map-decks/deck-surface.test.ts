import { describe, test, expect } from 'vitest'
import {
  standing,
  underWay,
  runsWith,
  UNDER_SLACK,
  onOwnDeck,
} from './deck-surface'
import { parseLine, parseProfile } from './deck-tile-parse'
import {
  beside,
  boundsOf,
  densify,
  along,
  mercator,
  unmercator,
} from './deck-geometry'
import { type Chain, type Point } from './deck.types'

// About a metre in mercator units at Charlotte's latitude.
const M = 1 / 32780000
const y0 = 0.4012
const line = (...xs: number[]): Point[] => xs.map(x => [0.2789 + x * M, y0])
const chain = (points: Point[], grounded: [boolean, boolean], layer = 1): Chain =>
  ({ points, grounded, layer, width: 10, kind: 'road', edges: [5, 5] })
/** A line parallel to `line`, `metres` to the side the mesh calls left. */
const offset = (metres: number, ...xs: number[]): Point[] => line(...xs).map(([x, y]) => [x, y + metres * M])

describe('paint where decks cross', () => {
  const at = (...xy: Array<[number, number]>): Point[] => xy.map(([x, y]) => [0.2789 + x * M, y0 + y * M])
  const surface = (points: Point[], height: number, width: number) => ({ points: densify(points, 6), z: densify(points, 6).map(() => height), d: along(densify(points, 6)), width })
  const fdr = surface(line(0, 200), 8, 20)
  const bridge = surface(at([100, -60], [100, 60]), 16, 30)
  const levels = (lines: Point[][], decks: ReturnType<typeof surface>[], across = false, rings: Point[][] = []) => {
    const orders = [decks, [...decks].reverse()].map(order => {
      const { lines: z, rings: zr } = onOwnDeck(lines.map(l => densify(l, 3)), rings, order, { across })
      return [...new Set([...z, ...zr].flat().map(v => v?.toFixed(2)))]
    })
    expect(orders[0]).toEqual(orders[1])
    return orders[0]
  }

  test('the lower road keeps its paint under the deck that crosses it', () => {
    const lane = offset(6, 0, 200)
    expect(levels([lane], [fdr, bridge])).toEqual(['8.00'])
  })

  test('the upper deck keeps its paint over the road beneath', () => {
    const edge = at([112, -60], [112, 60])
    expect(levels([edge], [fdr, bridge])).toEqual(['16.00'])
  })

  test('a stop line across the lower road stays on it, drawn or filled', () => {
    expect(levels([at([100, -4], [100, 4])], [fdr, bridge], true)).toEqual(['8.00'])
    expect(levels([], [fdr, bridge], true, [at([99.8, -4], [99.8, 4], [100.2, 4], [100.2, -4], [99.8, -4])])).toEqual(['8.00'])
  })

  test('a short piece of lane stays on its road under a shallow crossing', () => {
    const shallow = surface(at([100 - 60 * Math.cos(0.35), -60 * Math.sin(0.35)], [100 + 60 * Math.cos(0.35), 60 * Math.sin(0.35)]), 16, 20)
    expect(levels([offset(6, 90, 110)], [fdr, shallow])).toEqual(['8.00'])
  })

  test('a route mostly over the bridge stays on the road where it passes under', () => {
    const route = at([100, 60], [100, 15], [80, 0], [150, 0])
    const under = onOwnDeck([densify(route, 3)], [], [fdr, bridge], { centred: true }).lines[0].filter((_, i, all) => i > all.length - 15)
    expect(new Set(under)).toEqual(new Set([8]))
  })

  test('a route turning onto a climbing ramp follows the ramp up without a step', () => {
    const turn = 0.07
    const ramp = densify(at([200, 0], [200 + 200 * Math.cos(turn), 200 * Math.sin(turn)]), 6)
    const climbing = { points: ramp, z: along(ramp).map(d => 8 + (8 * d) / along(ramp).at(-1)!), d: along(ramp), width: 10 }
    const main = surface(line(-600, 600), 8, 20)
    const route = densify([...line(-600, 200), ramp.at(-1)!], 3)
    const z = onOwnDeck([route], [], [main, climbing], { centred: true }).lines[0] as number[]
    const steps = z.slice(1).map((v, i) => Math.abs(v - z[i]))
    expect(Math.max(...steps)).toBeLessThan(0.5)
    expect(z.at(-1)).toBeCloseTo(16, 0)
  })

  test('a wide twin deck overlapping a road does not take its paint', () => {
    expect(levels([offset(3, 0, 200)], [surface(offset(-10, 0, 200), 13, 31), surface(line(0, 200), 9, 12)])).toEqual(['9.00'])
  })

  test('paint on one of two stacked decks stays on its own level', () => {
    const upper = surface(line(100, 300), 16, 20)
    expect(levels([offset(3, 0, 190)], [fdr, upper])).toEqual(['8.00'])
    expect(levels([offset(3, 110, 300)], [fdr, upper])).toEqual(['16.00'])
  })

  test('paint leading in from a joined deck keeps to its level ahead of the deck that wins it', () => {
    const joined = surface(offset(0, -40, 0), 8, 12)
    const stacked = surface(offset(6, -40, -10), 16, 12)
    expect(levels([offset(6, -38, 200)], [fdr, joined, stacked])).toEqual(['8.00'])
  })
})

describe('deck width', () => {
  test('a point beside a deck reads as on the side the mesh calls left', () => {
    expect(beside(line(0, 100), offset(6, 50)[0])).toMatchObject({ left: true, alongside: true })
    expect(beside(line(0, 100), offset(-6, 50)[0]).left).toBe(false)
    expect(beside(line(0, 100), line(130)[0]).alongside).toBe(false)
  })
})

describe('deck profile', () => {
  test('a long span is sampled often enough to follow the ground under it', () => {
    const points = densify(line(0, 100), 6)
    expect(points.length).toBe(18)
    const d = along(points)
    for (let i = 1; i < d.length; i++) expect(d[i] - d[i - 1]).toBeLessThanOrEqual(6.01)
  })
})

describe('served profiles', () => {
  test('decimetres to metres', () => {
    expect(parseProfile('2054,2061,-5')).toEqual([205.4, 206.1, -0.5])
    expect(parseProfile(undefined)).toEqual([])
  })

  test('exact samples from lng,lat and steps in 1e-7 degrees', () => {
    expect(parseLine('-808469645,352217126;-182,187')).toEqual([[-80.8469645, 35.2217126], [-80.8469827, 35.2217313]])
  })
})

describe('standing on decks', () => {
  const deck = chain(line(0, 50, 100), [true, true])
  const surface = { points: deck.points, z: [100, 107, 100], d: along(deck.points), width: 11, bounds: boundsOf(deck.points, 6), ground: [100, 100, 100] }
  const decks = [{ chain: deck, surface }]

  test('an object on a deck stands at its surface, one off it on the ground', () => {
    expect(standing(decks, line(50)[0])).toEqual({ z: 107, height: 7, lift: 107 })
    expect(standing(decks, offset(9, 50)[0])).toBeNull()
  })

  test('a deck baked with lifts reports the ground it rises with, so it is drawn at its true height over the exaggerated ground', () => {
    expect(standing([{ chain: deck, surface: { ...surface, lift: [100, 102, 100] } }], line(50)[0])?.lift).toBe(102)
  })

  test('a wire stands on a deck it runs with, not one it passes under', () => {
    expect(standing(decks, line(50)[0], [1, 0])?.z).toBe(107)
    expect(standing(decks, line(50)[0], [0, 1])).toBeNull()
  })
})

describe('ways under a deck', () => {
  const road = { points: line(0, 100), half: 5, bounds: boundsOf(line(0, 100), 5 + UNDER_SLACK) }

  test('a lamp beside a road under a deck is the road\'s; one over the road is the deck\'s', () => {
    expect(underWay([road], offset(6.5, 50)[0])).toBe(true)
    expect(underWay([road], offset(2, 50)[0])).toBe(false)
    expect(underWay([road], offset(5 + UNDER_SLACK + 1, 50)[0])).toBe(false)
  })

  test('a wire running with a road under a deck is the road\'s, one crossing it is not', () => {
    expect(underWay([road], offset(1, 50)[0], [1, 0])).toBe(true)
    expect(underWay([road], offset(1, 50)[0], [0, 1])).toBe(false)
  })

  test('a wire runs with the track it hangs over', () => {
    const track = { points: line(0, 100), half: 1, bounds: boundsOf(line(0, 100), 3) }
    expect(runsWith([track], offset(0.5, 50)[0], [1, 0], 1)).toBe(true)
    expect(runsWith([track], offset(4, 50)[0], [1, 0], 1)).toBe(false)
  })
})

test('unmercator inverts mercator', () => {
  const [lng, lat] = unmercator(mercator([-73.9969, 40.7061]))
  expect(lng).toBeCloseTo(-73.9969, 9)
  expect(lat).toBeCloseTo(40.7061, 9)
})
