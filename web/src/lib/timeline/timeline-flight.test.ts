import { describe, expect, it } from 'vitest'
import type { LocationHistorySegment } from '@server/types/location-history.types'
import { TravelMode } from '@/types/directions.types'
import { flightSummary } from './timeline-flight'

const flight = (ends: LocationHistorySegment['flight']): LocationHistorySegment => ({
  type: 'segment',
  id: 'f',
  mode: TravelMode.FLIGHT,
  startTime: '2026-12-12T13:05:00Z',
  endTime: '2026-12-12T15:15:00Z',
  duration: 7800,
  distance: 870_000,
  geometry: [],
  flight: ends,
})

describe('flightSummary', () => {
  it('names the airports by code', () => {
    expect(
      flightSummary(
        flight({
          from: { name: 'LaGuardia Airport', code: 'LGA' },
          to: { name: 'Charlotte Douglas International Airport', code: 'CLT' },
        }),
      ),
    ).toEqual({ from: 'LGA', to: 'CLT' })
  })

  it('uses the city where there is no airport', () => {
    expect(
      flightSummary(flight({ from: { name: 'LaGuardia Airport', code: 'LGA' }, to: { name: 'Raleigh', code: null } })),
    ).toEqual({ from: 'LGA', to: 'Raleigh' })
  })

  it('is null when an end is unknown', () => {
    expect(flightSummary(flight({ from: { name: 'LaGuardia Airport', code: 'LGA' }, to: null }))).toBeNull()
    expect(flightSummary(flight(undefined))).toBeNull()
  })
})
