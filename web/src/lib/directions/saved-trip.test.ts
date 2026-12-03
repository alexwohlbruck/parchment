import { describe, expect, test } from 'vitest'
import { savedTripKey, tripEndpoints, tripRequestQuery } from './saved-trip'

const request = {
  wp: ['40.7,-74.0,Home', '40.8,-73.9,Work, Floor 3'],
  mode: 'multi',
  sig: 'a',
}

describe('tripRequestQuery', () => {
  test('drops the snapshot and saved-trip addresses but keeps the inputs', () => {
    expect(tripRequestQuery({ ...request, pt: 'abc', st: 'def' })).toEqual(request)
  })

  test('keeps a single waypoint list a list', () => {
    expect(tripRequestQuery({ wp: ['1,2'] }).wp).toEqual(['1,2'])
  })
})

describe('savedTripKey', () => {
  const trip = {
    startTime: '2026-12-02T15:00:00Z',
    segments: [{ mode: 'walking' }, { mode: 'transit', lineName: 'A' }],
  }

  test('matches the same itinerary at the same time', () => {
    expect(savedTripKey(request, trip)).toBe(savedTripKey(request, { ...trip }))
  })

  test('tells a later departure apart', () => {
    expect(savedTripKey(request, trip)).not.toBe(
      savedTripKey(request, { ...trip, startTime: '2026-12-02T15:10:00Z' }),
    )
  })

  test('tells another line apart', () => {
    const other = { ...trip, segments: [{ mode: 'transit', lineName: 'C' }] }
    expect(savedTripKey(request, trip)).not.toBe(savedTripKey(request, other))
  })
})

test('tripEndpoints reads the first and last labels', () => {
  expect(tripEndpoints(request)).toEqual({ from: 'Home', to: 'Work, Floor 3' })
})
