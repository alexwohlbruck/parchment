import { describe, expect, test } from 'vitest'
import { pickRouteToken } from './expressions'
import { pointsCovered, routeTokenCandidates } from './route-token'

const line = (routes: string, coordinates: [number, number][]) => ({
  properties: { routes },
  geometry: { type: 'LineString', coordinates },
})

const SUBWAY: [number, number][] = [[-73.99, 40.75], [-73.99, 40.76]]
const UPSTATE: [number, number][] = [[-73.5, 41.5], [-73.4, 41.6]]

describe('pointsCovered', () => {
  test('counts the points that have a ribbon vertex within about a station of them', () => {
    expect(pointsCovered(line('2', SUBWAY), [[-73.991, 40.751], [-73.5, 41.5]])).toBe(1)
  })

  test('reads every part of a multi-line', () => {
    const multi = { properties: {}, geometry: { type: 'MultiLineString', coordinates: [SUBWAY, UPSTATE] } }
    expect(pointsCovered(multi, [SUBWAY[0], UPSTATE[1]])).toBe(2)
  })

  test('covers nothing without points or geometry', () => {
    expect(pointsCovered(line('2', SUBWAY), [])).toBe(0)
    expect(pointsCovered({ properties: {} }, [SUBWAY[0]])).toBe(0)
  })
})

describe('routeTokenCandidates', () => {
  const ribbons = [line('2,3', SUBWAY), line('f3:2', UPSTATE), line('12', SUBWAY), line('2', [SUBWAY[0]])]

  test('finds the bare id and its feed-prefixed forms, never a longer id ending the same', () => {
    expect(routeTokenCandidates(ribbons, '2', []).map(c => c.token).sort()).toEqual(['2', 'f3:2'])
  })

  test('adds up coverage across a token\'s ribbons', () => {
    expect(routeTokenCandidates(ribbons, '2', SUBWAY)).toEqual([
      { token: '2', exact: true, covered: 4 },
      { token: 'f3:2', exact: false, covered: 0 },
    ])
  })

  test('lets the path choose between feeds that share an id', () => {
    expect(pickRouteToken(routeTokenCandidates(ribbons, '2', SUBWAY))).toBe('2')
    expect(pickRouteToken(routeTokenCandidates(ribbons, '2', UPSTATE))).toBe('f3:2')
  })

  test('has no candidates for a route no ribbon carries', () => {
    expect(routeTokenCandidates(ribbons, 'Z', SUBWAY)).toEqual([])
  })
})
