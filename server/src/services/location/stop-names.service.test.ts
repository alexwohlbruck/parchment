import { beforeEach, describe, expect, mock, test } from 'bun:test'
import { IntegrationId } from '../../types/integration.enums'
import type { LocationHistory, LocationHistoryStop } from '../../types/location-history.types'
import { HOME, PLACES_AT_STAY, STAY } from '../../lib/location/stop-name.fixtures'

const getBookmarks = mock(async (): Promise<any[]> => [])
const reverseGeocode = mock(async () => ({ results: PLACES_AT_STAY, integrationId: 'barrelman' }))
mock.module('../library/bookmarks.service', () => ({ getBookmarks }))
mock.module('../search/geocoding.service', () => ({ reverseGeocode }))
mock.module('../place/arrival-points.service', () => ({ containingAreas: async () => [] }))
mock.module('../search/search.service', () => ({ searchByCategory: async () => [] }))

const { nameStops } = await import('./stop-names.service')

function overnight(lat = STAY.lat): LocationHistory {
  const stop: LocationHistoryStop = {
    type: 'stop',
    id: 'dawarich-visit-1',
    name: 'Judah International Christian Center',
    address: { formatted: 'New York' },
    coordinate: { lat, lng: STAY.lng },
    startTime: '2026-12-11T22:00:00Z',
    endTime: '2026-12-12T14:00:00Z',
    duration: 16 * 3600,
  }
  return { range: { start: '', end: '' }, entries: [stop], dailyStats: [], source: { integrationId: IntegrationId.DAWARICH } }
}

const LABELS = { home: 'Home', work: 'Work', school: 'School' }

describe('nameStops at 139 Rogers Ave, next door to a church', () => {
  beforeEach(() => {
    getBookmarks.mockClear()
    reverseGeocode.mockClear()
  })

  test('reads "Home" when Home is saved there, linked to the bookmark', async () => {
    getBookmarks.mockResolvedValueOnce([{ ...HOME, collectionIds: [] }])
    const [stop] = (await nameStops('u1', overnight(), LABELS)).entries as LocationHistoryStop[]
    expect(stop).toMatchObject({ name: 'Home', bookmarkId: 'bm-home' })
    expect(reverseGeocode).not.toHaveBeenCalled()
  })

  test('reads "139 Rogers Avenue" when nothing is saved', async () => {
    const [stop] = (await nameStops('u1', overnight(), LABELS)).entries as LocationHistoryStop[]
    expect(stop.name).toBe('139 Rogers Avenue')
    expect(stop.address).toEqual({ formatted: 'Brooklyn' })
    expect(stop.bookmarkId).toBeUndefined()
  })

  test('looks each place up once across requests', async () => {
    const lat = STAY.lat + 0.0002
    await nameStops('u1', overnight(lat), LABELS)
    await nameStops('u1', overnight(lat), LABELS)
    expect(reverseGeocode).toHaveBeenCalledTimes(1)
  })

  test('keeps the tracker’s name when nothing is found', async () => {
    reverseGeocode.mockResolvedValueOnce({ results: [], integrationId: 'barrelman' })
    const [stop] = (await nameStops('u1', overnight(STAY.lat + 0.01), LABELS)).entries as LocationHistoryStop[]
    expect(stop.name).toBe('Judah International Christian Center')
  })
})
