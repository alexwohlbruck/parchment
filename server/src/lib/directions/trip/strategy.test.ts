import { describe, test, expect } from 'bun:test'
import * as strategyModule from './strategy'
import { seg, trip, ride } from './trip-fixtures'

// Fixtures are partial trips and legs, so the functions are called untyped.
const { continuationNeeds, matchStrategy, strategyMode, tripStrategy, vehicleLeftInHand } = strategyModule as any

describe('tripStrategy', () => {
  function makeTripWithSegments(
    segments: Array<{ mode: string; duration: number }>,
  ) {
    return { segments: segments as any }
  }

  test('walking-only trip returns walking', () => {
    const trip = makeTripWithSegments([{ mode: 'walking', duration: 600 }])
    expect(tripStrategy(trip)).toBe('walking')
  })

  test('driving-only trip returns driving', () => {
    const trip = makeTripWithSegments([{ mode: 'driving', duration: 600 }])
    expect(tripStrategy(trip)).toBe('driving')
  })

  test('biking-only trip returns biking', () => {
    const trip = makeTripWithSegments([{ mode: 'biking', duration: 600 }])
    expect(tripStrategy(trip)).toBe('biking')
  })

  test('transit with walking access returns transit', () => {
    const trip = makeTripWithSegments([
      { mode: 'walking', duration: 300 },
      { mode: 'transit', duration: 1200 },
      { mode: 'walking', duration: 300 },
    ])
    expect(tripStrategy(trip)).toBe('transit')
  })

  test('transit with biking access is keyed as bike access', () => {
    const trip = makeTripWithSegments([
      { mode: 'walking', duration: 60 },
      { mode: 'biking', duration: 300 },
      { mode: 'transit', duration: 1200 },
      { mode: 'walking', duration: 300 },
    ])
    expect(tripStrategy(trip)).toBe('biking+transit:access')
  })

  test('transit with driving access is keyed as drive access', () => {
    const trip = makeTripWithSegments([
      { mode: 'walking', duration: 60 },
      { mode: 'driving', duration: 300 },
      { mode: 'transit', duration: 1200 },
      { mode: 'walking', duration: 300 },
    ])
    expect(tripStrategy(trip)).toBe('driving+transit:access')
  })

  test('mixed non-transit returns mode with longest duration', () => {
    const trip = makeTripWithSegments([
      { mode: 'walking', duration: 200 },
      { mode: 'driving', duration: 800 },
    ])
    expect(tripStrategy(trip)).toBe('driving')
  })

  test('direct shared rides get an operator-scoped slot', () => {
    const trip = {
      segments: [
        { mode: 'walking', duration: 120 },
        {
          mode: 'cycling',
          duration: 900,
          ownership: 'shared',
          details: {
            sharedMobilityDetails: { provider: 'Citi Bike', vehicleType: 'bike' },
          },
        },
        { mode: 'walking', duration: 60 },
      ] as any,
    }
    expect(tripStrategy(trip)).toBe('bikeshare:Citi Bike')

    const scooter = {
      segments: [
        {
          mode: 'cycling',
          duration: 600,
          ownership: 'shared',
          details: {
            sharedMobilityDetails: { provider: 'Lime', vehicleType: 'scooter' },
          },
        },
      ] as any,
    }
    expect(tripStrategy(scooter)).toBe('scootershare:Lime')
  })
})

// ── selectSharedRides ───────────────────────────────────────────────────────

test('strategyMode names the selection that can still produce a strategy', () => {
  expect(strategyMode('biking+transit:carry')).toBe('transit')
  expect(strategyMode('bikeshare:citi')).toBe('biking')
  expect(strategyMode('scootershare')).toBe('biking')
  expect(strategyMode('driving')).toBe('driving')
  expect(strategyMode('rideshare')).toBe('rideshare')
  expect(strategyMode('ferry')).toBeNull()
})

test('continuationNeeds surveys everything first, then only what the journey carries', () => {
  expect(continuationNeeds()).toEqual({
    car: true, bikeCarry: true, bikeAccess: true, walkDirect: true, rideshare: true,
  })
  expect(continuationNeeds({ strategy: 'driving+transit:access', carriesVehicle: true })).toEqual({
    car: true, bikeCarry: false, bikeAccess: false, walkDirect: false, rideshare: false,
  })
  expect(continuationNeeds({ strategy: 'driving+transit:access', carriesVehicle: false }).car).toBe(false)
  expect(continuationNeeds({ strategy: 'biking+transit:carry', carriesVehicle: true })).toEqual({
    car: false, bikeCarry: true, bikeAccess: false, walkDirect: false, rideshare: false,
  })
  expect(continuationNeeds({ strategy: 'biking+transit:access', carriesVehicle: true }).bikeAccess).toBe(true)
  expect(continuationNeeds({ strategy: 'rideshare', carriesVehicle: false }).rideshare).toBe(true)
})

test('vehicleLeftInHand keeps a ridden or parked vehicle and drops transit and shared ones', () => {
  expect(vehicleLeftInHand(trip([seg('biking'), ride(['a', 'b'], '2')]))).toBeNull()
  expect(vehicleLeftInHand(trip([seg('biking', { ownership: 'shared' })]))).toBeNull()
  expect(vehicleLeftInHand(trip([seg('walking')]))).toBeNull()
  expect(
    vehicleLeftInHand(trip([seg('driving', { vehicle: { id: 'car', type: 'car', location: { lat: 1, lng: 1 } } })])),
  ).toEqual({ mode: 'driving', vehicle: { id: 'car', type: 'car', location: undefined } })
  expect(vehicleLeftInHand(trip([seg('biking'), seg('walking')]))).toEqual({
    mode: 'biking',
    vehicle: { id: 'parked', type: 'bike', location: { lat: 40.01, lng: -74 } },
  })
})

test('matchStrategy prefers the same strategy, then one that keeps the carried vehicle', () => {
  const walk = { trip: trip([seg('walking')]) }
  const bike = { trip: trip([seg('biking')]) }
  expect(matchStrategy([walk, bike], 'biking', null)).toBe(bike.trip)
  expect(matchStrategy([walk, bike], 'driving', { mode: 'biking' })).toBe(bike.trip)
  expect(matchStrategy([walk], 'driving', { mode: 'biking' })).toBeNull()
  expect(matchStrategy([walk, bike], 'driving', null)).toBe(walk.trip)
  expect(matchStrategy([], 'driving', null)).toBeNull()
})
