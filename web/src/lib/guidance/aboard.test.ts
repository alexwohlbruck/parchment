import { describe, expect, it } from 'vitest'
import { aboardSegment, OUT_OF_SIGHT_MS, rideStart } from './aboard'
import type { RideStop, TransitStage } from './transit-progress'

const riding = { kind: 'riding', segmentIndex: 2 } as TransitStage
const missedStop: TransitStage = { kind: 'missed-stop', segmentIndex: 2, alight: 'Canal St' }
const missedVehicle: TransitStage = { kind: 'missed-vehicle', segmentIndex: 2, stop: 'Canal St', departureMs: 5000 }
const waiting: TransitStage = { kind: 'wait', segmentIndex: 2, stop: 'Canal St', departureMs: 5000 }

describe('aboardSegment', () => {
  it('is the ride while riding', () => {
    expect(aboardSegment(riding, null, null)).toBe(2)
  })

  it('is the ride past the stop only while the puck is still on it', () => {
    expect(aboardSegment(missedStop, 2, 0)).toBe(2)
    expect(aboardSegment(missedStop, 3, 0)).toBeNull()
  })

  it('assumes the rider left with the vehicle when there is no recent fix', () => {
    expect(aboardSegment(missedVehicle, 1, null)).toBe(2)
    expect(aboardSegment(missedVehicle, 1, OUT_OF_SIGHT_MS + 1)).toBe(2)
    expect(aboardSegment(missedVehicle, 1, OUT_OF_SIGHT_MS)).toBeNull()
  })

  it('is nothing while walking, waiting or off transit', () => {
    expect(aboardSegment(waiting, 2, 0)).toBeNull()
    expect(aboardSegment(null, 2, 0)).toBeNull()
  })
})

describe('rideStart', () => {
  const stops = [{ s: 400 }, { s: 900 }] as RideStop[]

  it('starts a ride seen boarding here and now', () => {
    expect(rideStart(riding, stops, 450, 9000)).toEqual({ s: 450, t: 9000 })
  })

  it('starts an unseen ride at its first stop when it was due to leave', () => {
    expect(rideStart(missedVehicle, stops, 380, 9000)).toEqual({ s: 400, t: 5000 })
  })
})
