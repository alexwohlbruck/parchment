import { describe, expect, test } from 'vitest'
import type { RoutePath } from '@server/lib/directions/route-path'
import { joinPaths, pathRuns, straightPath } from './route-path-join'

const wp = (lng: number, pathMode?: 'straight') => ({ lat: 0, lng, ...(pathMode ? { pathMode } : {}) })

describe('pathRuns', () => {
  test('groups consecutive legs by mode', () => {
    expect(pathRuns([wp(0), wp(1), wp(2, 'straight'), wp(3, 'straight'), wp(4)])).toEqual([
      { pathMode: 'snap', from: 0, to: 1 },
      { pathMode: 'straight', from: 1, to: 3 },
      { pathMode: 'snap', from: 3, to: 4 },
    ])
  })

  test('a single point has no legs', () => {
    expect(pathRuns([wp(0)])).toEqual([])
  })
})

describe('straightPath', () => {
  test('one segment per leg, timed at the mode’s pace', () => {
    const path = straightPath([wp(0), wp(0.01)], 'walking')
    expect(path.segments).toHaveLength(1)
    expect(path.stats.distance).toBeCloseTo(1112, -1)
    expect(path.stats.duration).toBeCloseTo(path.stats.distance / 1.4, 3)
  })
})

describe('joinPaths', () => {
  const routed: RoutePath = {
    geometry: [[0, 0], [1, 0], [2, 0]],
    elevation: [10, 20, 30],
    segments: [{ mode: 'walking', geometry: [[0, 0], [2, 0]], distance: 200, duration: 100 }],
    stats: { distance: 200, duration: 100, elevationGain: 20 },
  }

  test('shares the joining vertex and sums totals', () => {
    const joined = joinPaths([routed, straightPath([{ lat: 0, lng: 2 }, { lat: 0, lng: 3 }], 'walking')])
    expect(joined.geometry).toEqual([[0, 0], [1, 0], [2, 0], [3, 0]])
    expect(joined.segments).toHaveLength(2)
    expect(joined.stats.distance).toBeGreaterThan(200)
  })

  test('a straight stretch between routed ones interpolates elevation', () => {
    const after: RoutePath = { ...routed, geometry: [[3, 0], [4, 0]], elevation: [50, 50], stats: { distance: 1, duration: 1 } }
    const joined = joinPaths([routed, straightPath([{ lat: 0, lng: 2 }, { lat: 0, lng: 3 }], 'walking'), after])
    expect(joined.elevation).toEqual([10, 20, 30, 50, 50])
    expect(joined.stats.elevationGain).toBe(40)
  })

  test('no elevation anywhere stays absent', () => {
    const joined = joinPaths([straightPath([wp(0), wp(1)], 'cycling'), straightPath([wp(1), wp(2)], 'cycling')])
    expect(joined.elevation).toBeUndefined()
    expect(joined.stats.elevationGain).toBeUndefined()
  })
})
