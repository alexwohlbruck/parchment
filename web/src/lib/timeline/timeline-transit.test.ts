import { describe, expect, it } from 'vitest'
import { rideSummary, transitLegFeatures } from './timeline-transit'
import type {
  LocationHistorySegment,
  LocationHistoryTransitLeg,
} from '@server/types/location-history.types'

const leg = (name: string, from: string, to: string, color: string | null): LocationHistoryTransitLeg => ({
  line: { name, color, textColor: null, routeType: 'subway' },
  from: { name: from, coordinate: { lat: 40.68, lng: -73.97 } },
  to: { name: to, coordinate: { lat: 40.66, lng: -73.99 } },
  startTime: '2026-12-11T21:38:00Z',
  endTime: '2026-12-11T21:46:00Z',
  geometry: [
    { lat: 40.68, lng: -73.97 },
    { lat: 40.66, lng: -73.99 },
  ],
})

const segment = (transitLegs?: LocationHistoryTransitLeg[]) =>
  ({ type: 'segment', id: 's', mode: 'transit', transitLegs, geometry: [] }) as unknown as LocationHistorySegment

describe('rideSummary', () => {
  it('runs from the first boarding to the last alighting', () => {
    expect(
      rideSummary(segment([leg('2', 'Franklin Av', 'Atlantic Av-Barclays Ctr', 'EE352E'), leg('R', 'Atlantic Av-Barclays Ctr', '25 St', 'FCCC0A')])),
    ).toMatchObject({ lines: '2, R', from: 'Franklin Av', to: '25 St' })
  })

  it('is null for a trip with no lines', () => {
    expect(rideSummary(segment())).toBeNull()
    expect(rideSummary(segment([]))).toBeNull()
  })
})

describe('transitLegFeatures', () => {
  it('colours each leg by its line, else the fallback', () => {
    const features = transitLegFeatures([segment([leg('R', 'a', 'b', 'FCCC0A'), leg('B63', 'c', 'd', null)])], '#888')
    expect(features.map((f) => f.properties.color)).toEqual(['#FCCC0A', '#888'])
    expect(features[0].geometry.coordinates[0]).toEqual([-73.97, 40.68])
  })
})
