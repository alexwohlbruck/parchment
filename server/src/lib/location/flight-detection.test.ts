import { describe, expect, test } from 'bun:test'
import { findFlights, flightArc, isFlightCandidate, splitFlights } from './flight-detection'
import { CLT, LGA, NYC_TO_CLT, acela, trip } from './flight-detection.fixtures'
import { isTransitCandidate } from './transit-trip-classifier'
import { metersBetween } from '../geo/distance'
import { TravelMode } from '../../types/unified-routing.types'

describe('findFlights', () => {
  test('finds the airplane-mode gap from LaGuardia to Charlotte', () => {
    expect(findFlights(NYC_TO_CLT)).toEqual([{ start: 5, end: 6 }])
  })

  test('never takes an Acela run for a flight', () => {
    const train = acela()
    expect(findFlights(train)).toEqual([])
    expect(splitFlights(trip(train), train)).toBeNull()
  })

  test('ignores a fix that jumps 150 km away and back', () => {
    const glitch = [
      { lat: 40.6762, lng: -73.953, time: 0 },
      { lat: 42.0, lng: -73.953, time: 10_000 },
      { lat: 40.6763, lng: -73.953, time: 20_000 },
    ]
    expect(findFlights(glitch)).toEqual([])
  })

  test('counts slower fixes at cruising altitude', () => {
    const climb = [
      { lat: 40.78, lng: -73.87, time: 0, altitude: 0 },
      { lat: 40.5, lng: -74.2, time: 600_000, altitude: 4_000 },
      { lat: 39.9, lng: -75.0, time: 2_400_000, altitude: 6_000 },
      { lat: 39.5, lng: -75.5, time: 4_200_000, altitude: 3_500 },
    ]
    expect(findFlights(climb)).toEqual([{ start: 0, end: 3 }])
  })
})

describe('splitFlights', () => {
  const pieces = splitFlights(trip(NYC_TO_CLT), NYC_TO_CLT)!

  test('splits the drive to the airport, the flight and the ride into town', () => {
    expect(pieces.map((p) => p.mode)).toEqual([TravelMode.DRIVING, TravelMode.FLIGHT, TravelMode.DRIVING])
    expect(pieces.map((p) => p.id)).toEqual(['dawarich-track-9-g0', 'dawarich-track-9-f0', 'dawarich-track-9-g1'])
    expect(pieces[0].fromStopId).toBe('dawarich-visit-1')
    expect(pieces[2].toStopId).toBe('dawarich-visit-2')
  })

  test('times the flight from the last fix at LaGuardia to the first at Charlotte', () => {
    const flight = pieces[1]
    expect(flight.startTime).toBe('2026-12-12T13:05:00.000Z')
    expect(flight.endTime).toBe('2026-12-12T15:15:00.000Z')
    expect(flight.duration).toBe(130 * 60)
    expect(flight.distance).toBeGreaterThan(850_000)
    expect(flight.distance).toBeLessThan(900_000)
  })

  test('draws the flight as an arc between its ends, never through the drive', () => {
    const { geometry } = pieces[1]
    expect(geometry.length).toBeGreaterThan(10)
    expect(metersBetween(geometry[0], LGA)).toBeLessThan(500)
    expect(metersBetween(geometry[geometry.length - 1], CLT)).toBeLessThan(500)
  })

  test('keeps flights out of transit matching', () => {
    expect(isFlightCandidate(pieces[1])).toBe(true)
    expect(isTransitCandidate(pieces[1])).toBe(false)
  })

  test('takes a fast, distant trip with no timed fixes as one flight', () => {
    const sparse = { ...trip(NYC_TO_CLT), geometry: [LGA, CLT], duration: 7800 }
    const [flight] = splitFlights(sparse, [])!
    expect(flight).toMatchObject({ id: 'dawarich-track-9', mode: TravelMode.FLIGHT, flight: { from: null, to: null } })
  })

  test('trusts a tracker that says it flew', () => {
    const flown = { ...trip(NYC_TO_CLT, TravelMode.FLIGHT), geometry: [LGA, CLT], duration: 50_000 }
    expect(splitFlights(flown, [])?.[0].mode).toBe(TravelMode.FLIGHT)
  })
})

describe('flightArc', () => {
  test('is a straight line for short hops', () => {
    expect(flightArc(LGA, { lat: 40.78, lng: -73.88 })).toHaveLength(2)
  })

  test('bows north of the straight line on a long east-west flight', () => {
    const arc = flightArc({ lat: 40.64, lng: -73.78 }, { lat: 51.47, lng: -0.45 })
    const middle = arc[Math.floor(arc.length / 2)]
    expect(middle.lat).toBeGreaterThan((40.64 + 51.47) / 2)
  })
})
