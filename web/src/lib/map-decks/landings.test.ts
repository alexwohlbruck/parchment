import { describe, expect, test } from 'vitest'
import { mercator, metresPerUnit, type Chain, type DeckSurface } from './decks'
import { landings } from './landings'

describe('landings', () => {
  // A deck running east, at grade at its west end, 7 m over the ground at its east end.
  const points = [0, 30, 60, 90].map(m => mercator([-80.8 + m / 91_200, 35.06]))
  const chain: Chain = { points, grounded: [true, false], layer: 1, width: 8, kind: 'road', edges: [4, 4] }
  const surface = { points, z: [100.4, 101, 104, 107], d: [0, 30, 60, 90], width: 9, ground: [100, 100, 100, 100] } as DeckSurface

  test('covers the road past each end that comes down to it', () => {
    const areas = [...landings([{ chain, surface }]).values()]
    expect(areas).toHaveLength(1)
    const reach = (areas[0].maxX - areas[0].minX) / 2
    expect(reach * metresPerUnit(points[0][1])).toBeCloseTo(20 + 4 + 4, 1)
    expect((areas[0].minX + areas[0].maxX) / 2).toBeCloseTo(points[0][0], 12)
  })

  test('leaves a deck high at both ends alone', () => {
    expect(landings([{ chain, surface: { ...surface, z: [110, 110, 110, 110] } }]).size).toBe(0)
  })
})
