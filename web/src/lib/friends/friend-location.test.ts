import { describe, expect, test } from 'vitest'
import {
  LOCATION_STALE_AFTER_MS,
  isLocationStale,
  isNewerSample,
  isValidLocationData,
  visibleOnMap,
} from './friend-location'

describe('isLocationStale', () => {
  const now = Date.parse('2026-11-24T12:00:00Z')

  test('a sample within the stale window is fresh', () => {
    expect(isLocationStale(new Date(now - LOCATION_STALE_AFTER_MS + 1), now)).toBe(false)
  })

  test('an old sample is stale', () => {
    expect(isLocationStale(new Date(now - LOCATION_STALE_AFTER_MS - 1), now)).toBe(true)
  })
})

describe('isValidLocationData', () => {
  const base = { lat: 35.2, lng: -80.8, timestamp: 1 }

  test('accepts a real coordinate', () => {
    expect(isValidLocationData(base)).toBe(true)
  })

  test.each([
    { ...base, lat: 91 },
    { ...base, lng: -181 },
    { ...base, lat: Number.NaN },
    { ...base, lng: '12' },
    { lat: 1, lng: 1 },
    null,
  ])('rejects %o', (v) => {
    expect(isValidLocationData(v)).toBe(false)
  })
})

describe('isNewerSample', () => {
  const t = new Date('2026-11-24T12:00:00Z')

  test('first sample always applies', () => {
    expect(isNewerSample(undefined, t)).toBe(true)
  })

  test('an older row never replaces a newer one', () => {
    expect(isNewerSample(t, new Date(t.getTime() - 1))).toBe(false)
    expect(isNewerSample(t, new Date(t.getTime() + 1))).toBe(true)
  })

  test('an unparseable timestamp is ignored', () => {
    expect(isNewerSample(t, new Date('nope'))).toBe(false)
  })
})

describe('visibleOnMap', () => {
  const locations = [{ friendHandle: 'Ann@x' }, { friendHandle: 'bob@x' }]
  const onRequest = new Set(['ann@x'])

  test('hides friends who share only on request', () => {
    expect(visibleOnMap(locations, onRequest, null).map((l) => l.friendHandle)).toEqual(['bob@x'])
  })

  test('shows the one whose page is open', () => {
    expect(visibleOnMap(locations, onRequest, 'ann@X')).toHaveLength(2)
  })
})
