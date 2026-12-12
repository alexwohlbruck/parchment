import { describe, expect, mock, test } from 'bun:test'
import { IntegrationId } from '../../types/integration.enums'
import type { LocationHistory, LocationHistorySegment } from '../../types/location-history.types'
import { TravelMode, type Coordinate } from '../../types/unified-routing.types'
import { CLT, LGA, NYC_TO_CLT, acela, trip } from '../../lib/location/flight-detection.fixtures'
import { metersBetween } from '../../lib/geo/distance'

const airport = (name: string, iata: string, center: Coordinate) => ({
  name: { value: name },
  tags: { aeroway: 'aerodrome', iata },
  geometry: { value: { type: 'point', center } },
})
const AIRPORTS = [airport('LaGuardia Airport', 'LGA', LGA), airport('Charlotte Douglas International Airport', 'CLT', CLT)]

const searchByCategory = mock(async (_preset: string, { bounds }: any) =>
  AIRPORTS.filter(({ geometry: { value: { center } } }) =>
    center.lat <= bounds.north && center.lat >= bounds.south && center.lng <= bounds.east && center.lng >= bounds.west,
  ),
)
const reverseGeocode = mock(async () => ({ results: [{ address: { value: { locality: 'Raleigh' } } }], integrationId: 'barrelman' }))
mock.module('../search/search.service', () => ({ searchByCategory }))
mock.module('../search/geocoding.service', () => ({ reverseGeocode }))

const { labelFlights } = await import('./flights.service')

function history(segment: LocationHistorySegment): LocationHistory {
  return { range: { start: '', end: '' }, entries: [segment], dailyStats: [], source: { integrationId: IntegrationId.DAWARICH } }
}

describe('labelFlights', () => {
  test('names a New York to Charlotte flight by its airports', async () => {
    const { entries } = await labelFlights(history(trip(NYC_TO_CLT)), async () => NYC_TO_CLT)
    const flight = entries.find((e) => e.type === 'segment' && e.mode === TravelMode.FLIGHT) as LocationHistorySegment
    expect(entries).toHaveLength(3)
    expect(flight.flight).toEqual({
      from: { name: 'LaGuardia Airport', code: 'LGA' },
      to: { name: 'Charlotte Douglas International Airport', code: 'CLT' },
    })
  })

  test('falls back to the city when no airport is near an end', async () => {
    const field = { lat: 35.78, lng: -78.64 }
    const trace = [
      { ...LGA, time: 0 },
      { ...field, time: 5_400_000 },
    ]
    const { entries } = await labelFlights(history({ ...trip(trace), geometry: [LGA, field] }), async () => trace)
    expect((entries[0] as LocationHistorySegment).flight).toEqual({
      from: { name: 'LaGuardia Airport', code: 'LGA' },
      to: { name: 'Raleigh', code: null },
    })
  })

  test('leaves an Acela ride as it was', async () => {
    const train = acela()
    const segment = trip(train)
    const { entries } = await labelFlights(history(segment), async () => train)
    expect(entries).toEqual([segment])
  })

  test('skips trips too short to be flights without loading their fixes', async () => {
    const loadTrace = mock(async () => [])
    const short = { ...trip(NYC_TO_CLT), distance: metersBetween(LGA, { lat: 40.7, lng: -73.95 }) }
    await labelFlights(history(short), loadTrace)
    expect(loadTrace).not.toHaveBeenCalled()
  })
})
