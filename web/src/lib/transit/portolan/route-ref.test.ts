import { describe, expect, test } from 'vitest'
import { bareRouteId, routeRefFor } from './route-ref'

const CAT = { route: '2', mode: 'metro', _feed: 'mta-subway' }
const POINT = [-73.99, 40.75]

describe('reading the route off a bullet', () => {
  test('carries the id, the mode and the bullet’s own point', () => {
    expect(routeRefFor(CAT, POINT)).toMatchObject({
      routeId: '2',
      mode: 'metro',
      lat: 40.75,
      lng: -73.99,
    })
  })

  test('a group pyramid’s prefix is not part of the id', () => {
    expect(bareRouteId('f3:2')).toBe('2')
    expect(routeRefFor({ ...CAT, route: 'f3:2' }, POINT)?.routeId).toBe('2')
  })

  test('a colon the feed put there survives', () => {
    expect(bareRouteId('SEPTA:BSL')).toBe('SEPTA:BSL')
  })

  test('a feature with no route is not a link', () => {
    expect(routeRefFor({ ftype: 'station', name: 'Canal St' }, POINT)).toBeNull()
  })

  test('nor is one with no usable point', () => {
    expect(routeRefFor(CAT, undefined)).toBeNull()
    expect(routeRefFor(CAT, ['x', 'y'])).toBeNull()
  })
})
