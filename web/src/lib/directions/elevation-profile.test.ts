import { describe, expect, test } from 'vitest'
import {
  coloredProfilePaths,
  elevationDomain,
  elevationProfile,
  edgesForProfile,
  elevationRange,
  findEdgeIndex,
  gradeStretches,
  maxGrade,
} from '@/lib/directions/elevation-profile'

describe('elevationProfile', () => {
  test('accumulates distance over every point but keeps only those with an elevation', () => {
    const profile = elevationProfile([
      { lat: 0, lng: 0, elevation: 10 },
      { lat: 0, lng: 0.001 },
      { lat: 0, lng: 0.002, elevation: 30 },
    ])
    expect(profile).toHaveLength(2)
    expect(profile[0]).toEqual({ distance: 0, elevation: 10 })
    expect(profile[1].distance).toBeGreaterThan(220)
    expect(profile[1].distance).toBeLessThan(224)
    expect(elevationProfile(undefined)).toEqual([])
  })
})

describe('elevationDomain', () => {
  test('pads the range by 12% and gives a flat profile a 20 m band', () => {
    expect(elevationDomain([{ distance: 0, elevation: 0 }, { distance: 1, elevation: 100 }])).toEqual([-12, 112])
    expect(elevationDomain([{ distance: 0, elevation: 50 }])).toEqual([50 - 2.4, 50 + 2.4])
    expect(elevationDomain([])).toEqual([0, 100])
  })
})

describe('findEdgeIndex', () => {
  const edges = [
    { startDistance: 0, endDistance: 10 },
    { startDistance: 10, endDistance: 25 },
  ]
  test('finds the half-open edge covering a distance', () => {
    expect(findEdgeIndex(edges, 0)).toBe(0)
    expect(findEdgeIndex(edges, 10)).toBe(1)
    expect(findEdgeIndex(edges, 25)).toBe(-1)
    expect(findEdgeIndex(undefined, 3)).toBe(-1)
  })
})

describe('coloredProfilePaths', () => {
  const data = [0, 5, 10, 15].map(distance => ({ distance, elevation: distance }))
  const scales = { x: (d: number) => d, y: (e: number) => 100 - e, height: 100, colorOf: (i: number) => `c${i}` }

  test('one path in the fallback colour when there are no edges', () => {
    expect(coloredProfilePaths(data, undefined, scales)).toEqual([
      {
        d: 'M0.0,100.0 L5.0,95.0 L10.0,90.0 L15.0,85.0',
        fillD: 'M0.0,100.0 L5.0,95.0 L10.0,90.0 L15.0,85.0 L15.0,100 L0.0,100 Z',
        color: 'c-1',
      },
    ])
  })

  test('one path per edge, each starting on the last point of the one before', () => {
    const paths = coloredProfilePaths(
      data,
      [{ startDistance: 0, endDistance: 10 }, { startDistance: 10, endDistance: 25 }],
      scales,
    )
    expect(paths.map(p => [p.color, p.d])).toEqual([
      ['c0', 'M0.0,100.0 L5.0,95.0'],
      ['c1', 'M5.0,95.0 L10.0,90.0 L15.0,85.0'],
    ])
  })

  test('fewer than two points draws nothing', () => {
    expect(coloredProfilePaths(data.slice(0, 1), undefined, scales)).toEqual([])
  })
})

describe('gradeStretches', () => {
  const ramp = Array.from({ length: 101 }, (_, i) => ({ distance: i * 10, elevation: i < 50 ? i * 0.5 : 25 }))

  test('reads 5% on the climb and flat after it', () => {
    const stretches = gradeStretches(ramp, 100)
    expect(stretches[1].grade).toBeCloseTo(5, 0)
    expect(stretches.at(-1)!.grade).toBeCloseTo(0, 1)
  })

  test('maxGrade finds the steepest 100 m', () => {
    expect(maxGrade(ramp)).toBeCloseTo(5, 0)
    expect(maxGrade([{ distance: 0, elevation: 0 }, { distance: 50, elevation: 10 }])).toBe(0)
  })

  test('elevationRange spans the lowest and highest points', () => {
    expect(elevationRange(ramp)).toEqual({ min: 0, max: 25 })
    expect(elevationRange([])).toBeNull()
  })
})

describe('edgesForProfile', () => {
  const ramp = Array.from({ length: 51 }, (_, i) => ({ distance: i * 10, elevation: i * 0.5 }))
  const edges = [{ startDistance: 0, endDistance: 500, surface: 'gravel' as const, averageSlope: 31 }]

  test('colours incline by the elevation rather than the engine slope', () => {
    const stretches = edgesForProfile('incline', edges, ramp)
    expect(stretches.length).toBeGreaterThan(1)
    expect(stretches[1].averageSlope).toBeCloseTo(5, 0)
  })

  test('passes the route edges through for other profiles', () => {
    expect(edgesForProfile('surface', edges, ramp)).toEqual(edges)
    expect(edgesForProfile('surface', undefined, ramp)).toEqual([])
  })
})
