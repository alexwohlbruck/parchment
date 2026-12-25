import { describe, expect, test } from 'vitest'
import { pickRouteToken } from './expressions'
import { distanceToRibbon, routeTokenCandidates } from './route-token'

const line = (routes: string, coordinates: [number, number][]) => ({
  properties: { routes },
  geometry: { type: 'LineString', coordinates },
})

const SUBWAY: [number, number][] = [[-73.99, 40.75], [-73.99, 40.76]]
const UPSTATE: [number, number][] = [[-73.5, 41.5], [-73.4, 41.6]]

describe('distanceToRibbon', () => {
  test('measures to the line, not only to its corners', () => {
    expect(distanceToRibbon(line('2', SUBWAY), [-73.99, 40.755])).toBeCloseTo(0)
  })

  test('reads every part of a multi-line', () => {
    const multi = { properties: {}, geometry: { type: 'MultiLineString', coordinates: [SUBWAY, UPSTATE] } }
    expect(distanceToRibbon(multi, UPSTATE[1])).toBeCloseTo(0)
  })

  test('is endless without geometry', () => {
    expect(distanceToRibbon({ properties: {} }, SUBWAY[0])).toBe(Infinity)
  })
})

describe('routeTokenCandidates', () => {
  const ribbons = [line('2,3', SUBWAY), line('f3:2', UPSTATE), line('12', SUBWAY), line('2', [SUBWAY[0]])]

  test('finds the bare id and its feed-prefixed forms, never a longer id ending the same', () => {
    expect(routeTokenCandidates(ribbons, '2', []).map(c => c.token).sort()).toEqual(['2', 'f3:2'])
  })

  test('counts each point of the path once', () => {
    expect(routeTokenCandidates(ribbons, '2', SUBWAY)).toEqual([
      { token: '2', exact: true, covered: 2 },
      { token: 'f3:2', exact: false, covered: 0 },
    ])
  })

  test('lets the path choose between feeds that share an id', () => {
    expect(pickRouteToken(routeTokenCandidates(ribbons, '2', SUBWAY))).toBe('2')
    expect(pickRouteToken(routeTokenCandidates(ribbons, '2', UPSTATE))).toBe('f3:2')
  })

  test('takes the line the path lies on over one in many pieces beside it', () => {
    const beside: [number, number][] = SUBWAY.map(([lng, lat]) => [lng + 0.005, lat])
    const railway = Array.from({ length: 9 }, () => line('f1:7', beside))
    expect(pickRouteToken(routeTokenCandidates([...railway, line('f3:7', SUBWAY)], '7', SUBWAY))).toBe('f3:7')
  })

  test('ignores ribbons nowhere near the path', () => {
    expect(pickRouteToken(routeTokenCandidates([line('f1:7', UPSTATE), line('f2:7', UPSTATE)], '7', SUBWAY))).toBeNull()
  })

  test('has no candidates for a route no ribbon carries', () => {
    expect(routeTokenCandidates(ribbons, 'Z', SUBWAY)).toEqual([])
  })
})
