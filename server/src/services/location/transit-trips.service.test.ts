import { beforeEach, describe, expect, mock, test } from 'bun:test'
import { TravelMode } from '../../types/unified-routing.types'
import { IntegrationId } from '../../types/integration.enums'
import type { LocationHistory, LocationHistorySegment } from '../../types/location-history.types'

const getIntermodalRoute = mock(async (): Promise<any> => ({ itineraries: [] }))
mock.module('../directions/transit-routing.service', () => ({
  transitRoutingService: { getIntermodalRoute },
}))

const { labelTransitTrips } = await import('./transit-trips.service')

const ATLANTIC = { lat: 40.6838, lng: -73.9787 }
const UNION = { lat: 40.6773, lng: -73.9831 }
const NINTH = { lat: 40.6706, lng: -73.9881 }
const ST25 = { lat: 40.6604, lng: -73.998 }
const t = (hhmm: string) => Date.parse(`2026-12-11T${hhmm}:00-05:00`)

const rRide = {
  legs: [
    {
      mode: 'SUBWAY',
      transitLeg: true,
      from: { name: 'Atlantic Av-Barclays Ctr', ...ATLANTIC },
      to: { name: '25 St', ...ST25 },
      startTime: new Date(t('16:50')).toISOString(),
      endTime: new Date(t('16:58')).toISOString(),
      geometry: { type: 'LineString', coordinates: [ATLANTIC, UNION, NINTH, ST25].map((p) => [p.lng, p.lat]) },
      intermediateStops: [],
      routeShortName: 'R',
      routeColor: 'FCCC0A',
      routeTextColor: '000000',
    },
  ],
}

function history(id: string, mode = TravelMode.DRIVING): LocationHistory {
  const segment: LocationHistorySegment = {
    type: 'segment',
    id,
    mode,
    startTime: new Date(t('16:49')).toISOString(),
    endTime: new Date(t('16:59')).toISOString(),
    duration: 600,
    distance: 3_300,
    geometry: [ATLANTIC, ST25],
  }
  return {
    range: { start: '', end: '' },
    entries: [segment],
    dailyStats: [],
    source: { integrationId: IntegrationId.DAWARICH },
  }
}

// One fix boarding, one fix out at 25 St: the ride in between was underground.
const trace = async () => [
  { ...ATLANTIC, time: t('16:49') },
  { ...ATLANTIC, time: t('16:49') + 30_000 },
  { ...ST25, time: t('16:58') + 30_000 },
  { ...ST25, time: t('16:59') },
]

describe('labelTransitTrips', () => {
  beforeEach(() => getIntermodalRoute.mockReset())

  test('relabels a drive the timetable and the fixes explain, with its line', async () => {
    getIntermodalRoute.mockResolvedValue({ itineraries: [rRide] })
    const out = await labelTransitTrips('user', history('a'), trace, t('20:00'))
    const segment = out.entries[0] as LocationHistorySegment
    expect(segment.mode).toBe(TravelMode.TRANSIT)
    expect(segment.transitLegs?.[0].line.name).toBe('R')
    expect(segment.geometry).toContainEqual(UNION)
  })

  test('keeps the mode when the transit router fails', async () => {
    getIntermodalRoute.mockRejectedValue(new Error('no transit routing'))
    const out = await labelTransitTrips('user', history('b'), trace, t('20:00'))
    expect((out.entries[0] as LocationHistorySegment).mode).toBe(TravelMode.DRIVING)
    expect((out.entries[0] as LocationHistorySegment).transitLegs).toBeUndefined()
  })

  test('asks about an old trip in the coming week and shifts the answer back', async () => {
    const week = 7 * 86_400_000
    const shifted = {
      legs: rRide.legs.map((leg) => ({
        ...leg,
        startTime: new Date(Date.parse(leg.startTime) + 2 * week).toISOString(),
        endTime: new Date(Date.parse(leg.endTime) + 2 * week).toISOString(),
      })),
    }
    getIntermodalRoute.mockResolvedValue({ itineraries: [shifted] })
    const out = await labelTransitTrips('user', history('c'), trace, t('20:00') + 10 * 86_400_000)
    expect(Date.parse((getIntermodalRoute.mock.calls[0] as any)[0].time)).toBe(t('16:49') + 2 * week)
    expect((out.entries[0] as LocationHistorySegment).transitLegs?.[0].startTime).toBe(rRide.legs[0].startTime)
  })

  test('falls back to the track shape when the fixes cannot be read', async () => {
    getIntermodalRoute.mockResolvedValue({ itineraries: [rRide] })
    await labelTransitTrips('user', history('d'), () => Promise.reject(new Error('401')), t('20:00'))
    expect((getIntermodalRoute.mock.calls[0] as any)[0].from).toEqual(ATLANTIC)
  })

  test('leaves walks and bike rides alone without asking', async () => {
    await labelTransitTrips('user', history('e', TravelMode.CYCLING), trace, t('20:00'))
    expect(getIntermodalRoute).not.toHaveBeenCalled()
  })
})
