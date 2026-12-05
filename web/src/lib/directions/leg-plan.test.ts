import { describe, it, expect } from 'vitest'
import {
  chosenJourney,
  legTiming,
  stitchLegs,
  stretchResponse,
  stretchStart,
  type LegPlan,
} from './leg-plan'
import type { TripOption, TripsResponse } from '@/types/directions.types'
import type { WaypointTimeConstraint } from '@/types/map.types'

const at = (time: string) => new Date(`2026-01-15T${time}:00Z`)
const iso = (time: string) => at(time).toISOString()

const idle = { departureTime: null, previousArrival: null, previousPending: false, leavingNow: false }
const leaveAfter = (time: string): WaypointTimeConstraint => ({ mode: 'departAfter', time: iso(time) })
const stay = (minutes: number): WaypointTimeConstraint => ({ mode: 'departAfter', dwellTime: minutes })
const arriveBy = (time: string): WaypointTimeConstraint => ({ mode: 'arriveBy', time: iso(time) })

function option(id: string, start: string, end: string, extra: Partial<TripOption> = {}): TripOption {
  return {
    id,
    mode: 'walking',
    summary: { totalDuration: 0, totalDistance: 1000 },
    segments: [{ id: 'segment-0', legIndex: 0, startTime: at(start), endTime: at(end) }],
    startTime: at(start),
    endTime: at(end),
    rank: 1,
    provider: 'multimodal',
    ...extra,
  } as unknown as TripOption
}

function response(from: string, to: string, ...trips: TripOption[]): TripsResponse {
  return {
    request: { waypoints: [{ id: 'wp-0', name: from }, { id: 'wp-1', name: to }] },
    trips,
    earliestStart: trips[0].startTime,
    latestEnd: trips[0].endTime,
    metadata: { providers: [], processingTime: 0 },
  } as unknown as TripsResponse
}

const ready = (res: TripsResponse, pickId = res.trips[0].id): LegPlan =>
  ({ key: 'k', status: 'ready', response: res, pickId })

describe('legTiming', () => {
  it('sets off the first leg at the trip departure', () => {
    expect(legTiming(0, [null, null], { ...idle, departureTime: iso('08:00') }))
      .toEqual({ departAt: iso('08:00') })
  })

  it('leaves the first leg leaving now when no departure is set', () => {
    expect(legTiming(0, [null, null], idle)).toEqual({})
  })

  it('waits for the rider at a stop with no time on it', () => {
    expect(legTiming(1, [null, null, null], { ...idle, previousArrival: at('08:30') })).toBe('waiting')
  })

  it('plans a stay from when the leg before arrives', () => {
    expect(legTiming(1, [null, stay(45), null], { ...idle, previousArrival: at('08:30') }))
      .toEqual({ departAt: iso('09:15') })
  })

  it('holds a stay until the leg before has been planned', () => {
    expect(legTiming(1, [null, stay(45), null], { ...idle, previousPending: true })).toBe('pending')
  })

  it('leaves at the time set on the stop', () => {
    expect(legTiming(1, [null, leaveAfter('10:00'), null], { ...idle, previousArrival: at('08:30') }))
      .toEqual({ departAt: iso('10:00') })
  })

  it('never leaves a stop before the rider can have reached it', () => {
    expect(legTiming(1, [null, leaveAfter('08:00'), null], { ...idle, previousArrival: at('08:30') }))
      .toEqual({ departAt: iso('08:30') })
  })

  it('plans backwards from a deadline at the far end', () => {
    expect(legTiming(1, [null, null, arriveBy('12:00')], idle)).toEqual({ arriveBy: iso('12:00') })
  })

  it('sets off now once the rider says they are leaving', () => {
    expect(legTiming(1, [null, null, null], { ...idle, leavingNow: true })).toEqual({})
  })
})

describe('stitchLegs', () => {
  const walk = option('a', '08:00', '08:20', { cost: { total: { currency: 'USD', amount: 2.9 } } })
  const ride = option('b', '09:00', '09:30', { cost: { total: { currency: 'USD', amount: 2.9 } } })

  it('numbers each leg and keeps every segment apart', () => {
    const trip = stitchLegs([walk, ride])
    expect(trip.segments.map(s => [s.id, s.legIndex])).toEqual([
      ['leg-0-segment-0', 0],
      ['leg-1-segment-0', 1],
    ])
  })

  it('spans from the first departure to the last arrival, stay included', () => {
    const trip = stitchLegs([walk, ride])
    expect(trip.summary.totalDuration).toBe(90 * 60)
    expect(trip.summary.totalDistance).toBe(2000)
    expect(trip.cost?.total?.amount).toBeCloseTo(5.8)
  })

  it('leaves a single leg as it is', () => {
    expect(stitchLegs([walk])).toBe(walk)
  })
})

describe('a stretch of legs', () => {
  const first = response('Home', 'Office', option('a1', '08:00', '08:20'), option('a2', '08:00', '08:40'))
  const second = response('Office', 'Bagels', option('b1', '09:00', '09:15'), option('b2', '09:00', '09:25'))

  it('shows the active leg carrying on from the leg chosen before it', () => {
    const plans = [ready(first, 'a2'), ready(second)]
    const stretch = stretchResponse(plans, stretchStart(plans, 1, []), 1)!

    expect(stretch.trips.map(trip => trip.id)).toEqual(['a2+b1', 'a2+b2'])
    expect(stretch.request.waypoints.map(wp => wp.name)).toEqual(['Home', 'Office', 'Bagels'])
  })

  it('starts afresh from a stop the rider set off from', () => {
    const plans = [ready(first), ready(second)]
    expect(stretchStart(plans, 1, [1])).toBe(1)
    expect(stretchResponse(plans, 1, 1)!.trips.map(trip => trip.id)).toEqual(['b1', 'b2'])
  })

  it('joins the legs chosen so far, up to the first not yet chosen', () => {
    const waiting: LegPlan = { key: '', status: 'waiting', response: null, pickId: null }
    expect(chosenJourney([ready(first), waiting])?.id).toBe('a1')
    expect(chosenJourney([ready(first), ready(second, 'b2')])?.id).toBe('a1+b2')
  })
})
