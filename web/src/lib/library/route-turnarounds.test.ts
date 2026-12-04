import { describe, expect, test } from 'vitest'
import type { RouteWaypoint } from '@/types/routes.types'
import { routeTurnarounds } from './route-turnarounds'

const at = (lat: number, lng: number) => ({ lat, lng }) as RouteWaypoint

describe('routeTurnarounds', () => {
  test('marks the apex of an out-and-back', () => {
    const out = routeTurnarounds([at(40, -74), at(40.01, -74), at(40, -74)])
    expect(out).toEqual([{ lat: 40.01, lng: -74, index: 1 }])
  })

  test('ignores a right-angle turn and a straight line', () => {
    expect(
      routeTurnarounds([at(40, -74), at(40.01, -74), at(40.01, -73.99)]),
    ).toEqual([])
    expect(
      routeTurnarounds([at(40, -74), at(40.01, -74), at(40.02, -74)]),
    ).toEqual([])
  })

  test('ignores a repeated point and routes too short to turn', () => {
    expect(
      routeTurnarounds([at(40, -74), at(40, -74), at(40.01, -74)]),
    ).toEqual([])
    expect(routeTurnarounds([at(40, -74), at(40.01, -74)])).toEqual([])
  })
})
