import { describe, expect, test } from 'vitest'
import { surfaceBreakdown } from './surface-breakdown'

describe('surfaceBreakdown', () => {
  test('groups surfaces into paved, unpaved and unknown by distance', () => {
    const shares = surfaceBreakdown([
      { startDistance: 0, endDistance: 500, surface: 'paved' },
      { startDistance: 500, endDistance: 700, surface: 'paved_rough' },
      { startDistance: 700, endDistance: 900, surface: 'gravel' },
      { startDistance: 900, endDistance: 950 },
    ], 1000)
    expect(shares).toEqual([
      { kind: 'paved', distance: 700, share: 0.7 },
      { kind: 'unpaved', distance: 200, share: 0.2 },
      { kind: 'unknown', distance: 100, share: 0.1 },
    ])
  })

  test('is empty without edges, so old routes show no bar', () => {
    expect(surfaceBreakdown([], 1000)).toEqual([])
  })
})
